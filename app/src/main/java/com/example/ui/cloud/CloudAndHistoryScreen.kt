package com.example.ui.cloud

import android.app.Activity
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.core.sync.NetworkStatus
import com.example.core.util.Formatters
import com.example.data.local.MediaItemEntity
import com.example.data.local.MediaStatus
import com.example.data.local.TransferHistoryEntity
import com.example.data.local.TransferStatus
import com.example.data.remote.GooglePhotosCloudItem
import com.example.data.remote.GooglePhotosSession
import com.example.data.remote.GooglePhotosTokenManager
import com.example.data.remote.PhotosTokenState
import com.example.ui.auth.GoogleSignInHelper
import com.example.ui.components.ManualGooglePhotosDialog
import com.example.ui.theme.AmberMetric
import com.example.ui.theme.CoralDelete
import com.example.ui.theme.ElectricBlueCloud
import com.example.ui.theme.EmeraldKeep
import com.example.ui.viewmodel.SyncBannerState
import com.google.android.gms.auth.api.identity.Identity
import kotlinx.coroutines.launch

@Composable
fun CloudAndHistoryScreen(
    isCloudAuthenticated: Boolean,
    cloudItems: List<GooglePhotosCloudItem>,
    gpSession: GooglePhotosSession?,
    gpBusy: Boolean,
    transfers: List<TransferHistoryEntity>,
    networkStatus: NetworkStatus,
    syncState: SyncBannerState,
    lastSyncMs: Long,
    encryptionEnabled: Boolean,
    onConnectGoogle: () -> Unit,
    onSyncNow: () -> Unit,
    onStartGpPicker: (accessToken: String, onUriReady: (String) -> Unit) -> Unit,
    onPollGpSession: (accessToken: String, sessionId: String) -> Unit,
    onDownloadSelectedGp: (accessToken: String, List<GooglePhotosCloudItem>) -> Unit,
    onDeleteTransfer: (TransferHistoryEntity, deleteLocal: Boolean) -> Unit,
    onOpenViewer: (MediaItemEntity) -> Unit,
    onInspectError: (title: String, trace: String) -> Unit,
    isManualPhotosMode: Boolean = false,
    gpTokenState: PhotosTokenState = PhotosTokenState.Unconfigured,
    managedAccessToken: String? = null,
    onDirectOAuthToken: suspend (String) -> Result<Unit> = {
        Result.failure(IllegalStateException("Servicio manual no disponible"))
    },
    onValidateManualToken: suspend (String) -> Result<Unit> = {
        Result.failure(IllegalStateException("Servicio manual no disponible"))
    },
    onDisconnectManualToken: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var subTab by remember { mutableIntStateOf(0) } // 0 = Google Fotos, 1 = Historial
    var cachedAccessToken by remember { mutableStateOf<String?>(null) }
    var selectedCloudIds by remember { mutableStateOf(emptySet<String>()) }
    var historyStatusFilter by remember { mutableStateOf("ALL") }
    var showTokenRenewalDialog by remember { mutableStateOf(false) }

    val effectiveAccessToken = managedAccessToken?.takeIf { it.isNotBlank() } ?: cachedAccessToken
    val hasGooglePhotosAccess = isCloudAuthenticated ||
        isManualPhotosMode ||
        gpTokenState is PhotosTokenState.Valid ||
        gpTokenState is PhotosTokenState.Expired

    val authResolutionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            runCatching {
                val authResult = Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(result.data)
                val token = authResult.accessToken
                if (!token.isNullOrBlank()) {
                    cachedAccessToken = token
                    onStartGpPicker(token) { pickerUri ->
                        CustomTabsIntent.Builder().build().launchUrl(context, Uri.parse(pickerUri))
                    }
                }
            }.onFailure { err ->
                onInspectError(
                    "Autorización Google Fotos",
                    Formatters.buildDiagnosticLog("Error en callback OAuth", err.stackTraceToString())
                )
            }
        }
    }

    fun launchGooglePhotosFlow() {
        val activity = context as? Activity ?: return
        scope.launch {
            try {
                val authResult = GoogleSignInHelper.authorizeGooglePhotosPicker(activity)
                if (authResult.hasResolution()) {
                    authResult.pendingIntent?.intentSender?.let { sender ->
                        authResolutionLauncher.launch(IntentSenderRequest.Builder(sender).build())
                    }
                } else {
                    val token = authResult.accessToken
                    if (!token.isNullOrBlank()) {
                        cachedAccessToken = token
                        onStartGpPicker(token) { pickerUri ->
                            CustomTabsIntent.Builder().build().launchUrl(context, Uri.parse(pickerUri))
                        }
                    } else {
                        onInspectError(
                            "Token de Google Fotos no disponible",
                            Formatters.buildDiagnosticLog(
                                "OAuth AccessToken vacío",
                                "No se recibió un token válido para el alcance photospicker.mediaitems.readonly."
                            )
                        )
                    }
                }
            } catch (e: Exception) {
                onInspectError(
                    "Conexión con Google Fotos",
                    Formatters.buildDiagnosticLog(
                        "Error al autorizar Google Photos Picker API",
                        e.stackTraceToString(),
                        mapOf("Scope" to GoogleSignInHelper.PHOTOS_PICKER_SCOPE)
                    )
                )
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Header & Sub-tab Switcher
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Nube & Google Fotos", style = MaterialTheme.typography.headlineMedium)

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = subTab == 0,
                    onClick = { subTab = 0 },
                    shape = SegmentedButtonDefaults.itemShape(0, 2),
                    icon = { Icon(Icons.Rounded.CloudSync, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("subtab_google_photos")
                ) {
                    Text("Google Fotos")
                }
                SegmentedButton(
                    selected = subTab == 1,
                    onClick = { subTab = 1 },
                    shape = SegmentedButtonDefaults.itemShape(1, 2),
                    icon = { Icon(Icons.Rounded.History, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("subtab_history")
                ) {
                    Text("Historial (${transfers.size})")
                }
            }
        }

        if (gpBusy || syncState is SyncBannerState.Syncing) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
                color = ElectricBlueCloud
            )
        }

        if (subTab == 0) {
            // --- GOOGLE PHOTOS & CLOUD SYNC TAB ---
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (!hasGooglePhotosAccess) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            shape = RoundedCornerShape(22.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp))
                        ) {
                            Column(
                                modifier = Modifier.padding(22.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Smartphone,
                                    contentDescription = null,
                                    tint = EmeraldKeep,
                                    modifier = Modifier.size(44.dp)
                                )
                                Text("Modo Solo Local Activo", style = MaterialTheme.typography.titleLarge)
                                Text(
                                    text = "Estás usando Kuro Galería únicamente con las fotos y videos de tu dispositivo, sin sincronización con Google Fotos ni subida a la nube.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Button(
                                    onClick = onConnectGoogle,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("connect_google_from_cloud_button")
                                ) {
                                    Icon(Icons.Rounded.CloudSync, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Conectar cuenta Google (Opcional)")
                                }
                            }
                        }
                    }
                } else {
                if (isCloudAuthenticated) {
                    // Cloud Sync Card
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CloudDone,
                                        contentDescription = null,
                                        tint = if (networkStatus.connected) EmeraldKeep else AmberMetric
                                    )
                                    Column {
                                        Text(
                                            text = if (networkStatus.connected) "Sincronización en Tiempo Real" else "Modo Offline Activo",
                                            style = MaterialTheme.typography.titleSmall
                                        )
                                        Text(
                                            text = if (lastSyncMs > 0L) "Última: ${Formatters.formatTimestamp(lastSyncMs)}" else "Respaldo automático al conectar",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                OutlinedButton(
                                    onClick = onSyncNow,
                                    modifier = Modifier.testTag("cloud_sync_now_button")
                                ) {
                                    Text("Sincronizar")
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = null,
                                    tint = EmeraldKeep,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = if (encryptionEnabled) "Cifrado E2E AES-256-GCM activo para metadatos en la nube"
                                    else "Cifrado E2E pausado",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                if (isManualPhotosMode || gpTokenState !is PhotosTokenState.Unconfigured) {
                    PlanBTokenStatusCard(
                        tokenState = gpTokenState,
                        onRenew = { showTokenRenewalDialog = true },
                        onDisconnect = {
                            cachedAccessToken = null
                            selectedCloudIds = emptySet()
                            onDisconnectManualToken()
                        }
                    )
                }

                // Google Photos Picker Toolbar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            val tokenToUse = effectiveAccessToken
                            when {
                                gpTokenState is PhotosTokenState.Expired -> showTokenRenewalDialog = true
                                !tokenToUse.isNullOrBlank() -> {
                                    onStartGpPicker(tokenToUse) { pickerUri ->
                                        CustomTabsIntent.Builder().build().launchUrl(context, Uri.parse(pickerUri))
                                    }
                                }
                                isManualPhotosMode -> showTokenRenewalDialog = true
                                else -> launchGooglePhotosFlow()
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("connect_google_photos_button")
                    ) {
                        Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (gpTokenState is PhotosTokenState.Expired) "Renovar y elegir fotos"
                            else "Elegir en Google Fotos"
                        )
                    }

                    if (gpSession != null && !effectiveAccessToken.isNullOrBlank()) {
                        OutlinedButton(
                            onClick = { onPollGpSession(effectiveAccessToken, gpSession.id) },
                            modifier = Modifier.height(48.dp)
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Actualizar selección")
                        }
                    }
                }

                if (cloudItems.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CloudDownload,
                                    contentDescription = null,
                                    tint = ElectricBlueCloud,
                                    modifier = Modifier.size(40.dp)
                                )
                                Text("Google Fotos Original", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "Toca \"Elegir en Google Fotos\" para cargar tus fotos y videos. Verificaremos si ya existen en el teléfono antes de descargar y transferiremos los originales sin comprimir.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    val downloadableSelected = cloudItems.filter { it.id in selectedCloudIds && !it.alreadyOnDevice }
                    if (downloadableSelected.isNotEmpty() && !effectiveAccessToken.isNullOrBlank()) {
                        Button(
                            onClick = {
                                onDownloadSelectedGp(effectiveAccessToken, downloadableSelected)
                                selectedCloudIds = emptySet()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("download_selected_gp_button")
                        ) {
                            Icon(Icons.Rounded.CloudDownload, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Descargar ${downloadableSelected.size} en calidad original")
                        }
                    }

                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 114.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 16.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        items(cloudItems, key = { it.id }) { gpItem ->
                            val isSelected = gpItem.id in selectedCloudIds
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(126.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainer)
                                        .border(
                                            width = if (isSelected) 2.5.dp else 1.dp,
                                            color = when {
                                                gpItem.alreadyOnDevice -> EmeraldKeep
                                                isSelected -> ElectricBlueCloud
                                                else -> MaterialTheme.colorScheme.outlineVariant
                                            },
                                            shape = RoundedCornerShape(12.dp)
                                        )
                                        .clickable {
                                            if (!gpItem.alreadyOnDevice) {
                                                selectedCloudIds = if (isSelected) selectedCloudIds - gpItem.id
                                                else selectedCloudIds + gpItem.id
                                            }
                                        }
                                ) {
                                    AsyncImage(
                                        model = ImageRequest.Builder(context)
                                            .data("${gpItem.baseUrl}=w360-h360")
                                            .apply {
                                                if (!effectiveAccessToken.isNullOrBlank()) {
                                                    addHeader("Authorization", "Bearer $effectiveAccessToken")
                                                }
                                            }
                                            .crossfade(true)
                                            .build(),
                                        contentDescription = gpItem.fileName,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )

                                    if (gpItem.alreadyOnDevice) {
                                        // Hide download button; show clear verification badge
                                        Surface(
                                            color = EmeraldKeep,
                                            shape = RoundedCornerShape(999.dp),
                                            modifier = Modifier
                                                .align(Alignment.TopStart)
                                                .padding(6.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.CheckCircle,
                                                    contentDescription = "Ya existe en el dispositivo",
                                                    tint = Color.Black,
                                                    modifier = Modifier.size(12.dp)
                                                )
                                                Text(
                                                    text = "En dispositivo",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = Color.Black,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    } else {
                                        Surface(
                                            color = if (isSelected) ElectricBlueCloud else Color.Black.copy(alpha = 0.6f),
                                            shape = CircleShape,
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(6.dp)
                                                .size(26.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = if (isSelected) Icons.Rounded.CheckCircle else Icons.Rounded.CloudDownload,
                                                    contentDescription = "Disponible para descarga original",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(15.dp)
                                                )
                                            }
                                        }
                                    }

                                    if (gpItem.estimatedBytes > 0L) {
                                        Surface(
                                            color = Color.Black.copy(alpha = 0.68f),
                                            shape = RoundedCornerShape(topEnd = 8.dp),
                                            modifier = Modifier.align(Alignment.BottomStart)
                                        ) {
                                            Text(
                                                text = Formatters.formatFileSize(gpItem.estimatedBytes),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = Color.White,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = gpItem.fileName,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
                }
            }
        } else {
            // --- TRANSFER & MANAGEMENT HISTORY TAB ---
            val filters = listOf(
                "ALL" to "Todos",
                TransferStatus.COMPLETED.name to "Completados",
                TransferStatus.ALREADY_ON_DEVICE.name to "En dispositivo",
                TransferStatus.FAILED.name to "Fallidos"
            )
            val filteredTransfers = remember(transfers, historyStatusFilter) {
                if (historyStatusFilter == "ALL") transfers
                else transfers.filter { it.status == historyStatusFilter }
            }
            val grouped = remember(filteredTransfers) {
                filteredTransfers.groupBy { Formatters.formatDateGroup(it.createdAtMs) }
            }

            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    filters.forEach { (key, label) ->
                        FilterChip(
                            selected = historyStatusFilter == key,
                            onClick = { historyStatusFilter = key },
                            label = { Text(label) }
                        )
                    }
                }

                if (grouped.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Sin transferencias registradas para este filtro.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        grouped.forEach { (dateLabel, list) ->
                            item(key = "hdr_$dateLabel") {
                                Text(
                                    text = dateLabel,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                            }
                            items(list, key = { it.id }) { record ->
                                TransferHistoryCard(
                                    record = record,
                                    onView = {
                                        if (record.localUri.isNotBlank()) {
                                            onOpenViewer(
                                                MediaItemEntity(
                                                    id = record.id,
                                                    uri = record.localUri,
                                                    displayName = record.fileName,
                                                    sizeBytes = record.originalBytes,
                                                    locationPath = "Descargas Originales",
                                                    mimeType = if (record.fileName.endsWith(".mp4", true)) "video/mp4" else "image/jpeg",
                                                    isVideo = record.fileName.endsWith(".mp4", true) || record.fileName.endsWith(".mov", true),
                                                    durationMs = 0L,
                                                    dateTakenMs = record.createdAtMs,
                                                    sha256Signature = record.mediaSignature,
                                                    status = MediaStatus.ACTIVE.name
                                                )
                                            )
                                        }
                                    },
                                    onDelete = { onDeleteTransfer(record, record.localUri.isNotBlank()) },
                                    onInspectError = {
                                        onInspectError(
                                            "Error: ${record.fileName}",
                                            record.errorTrace.ifBlank { "Sin traza adicional." }
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showTokenRenewalDialog) {
        ManualGooglePhotosDialog(
            isRenewal = true,
            onDismiss = { showTokenRenewalDialog = false },
            onDirectOAuthToken = onDirectOAuthToken,
            onValidateManualToken = onValidateManualToken,
            onAuthorizedSuccess = {
                showTokenRenewalDialog = false
            }
        )
    }
}

@Composable
private fun PlanBTokenStatusCard(
    tokenState: PhotosTokenState,
    onRenew: () -> Unit,
    onDisconnect: () -> Unit
) {
    val isExpired = tokenState is PhotosTokenState.Expired
    val borderColor = if (isExpired) CoralDelete.copy(alpha = 0.55f) else ElectricBlueCloud.copy(alpha = 0.45f)
    val accentColor = if (isExpired) CoralDelete else ElectricBlueCloud

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, borderColor, RoundedCornerShape(18.dp))
            .testTag("cloud_plan_b_status_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = if (isExpired) Icons.Rounded.WarningAmber else Icons.Rounded.Key,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(22.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isExpired) "Token expirado — Renueva tu acceso" else "Plan B · Google Fotos Manual",
                        style = MaterialTheme.typography.titleSmall,
                        color = if (isExpired) CoralDelete else MaterialTheme.colorScheme.onSurface
                    )
                    val subtitle = when (tokenState) {
                        is PhotosTokenState.Valid -> {
                            val modeLabel = if (tokenState.source == GooglePhotosTokenManager.SOURCE_DIRECT_OAUTH) {
                                "OAuth directo sin Firebase"
                            } else {
                                "Token manual Bearer"
                            }
                            val remainingMin = ((tokenState.expiresAtMs - System.currentTimeMillis()) / 60_000L)
                                .coerceAtLeast(1L)
                            val hintPart = tokenState.accountHint.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""
                            "$modeLabel$hintPart · Válido ~$remainingMin min (AES-256)"
                        }
                        is PhotosTokenState.Expired -> {
                            "El token cifrado caducó o fue revocado y se limpió por seguridad."
                        }
                        PhotosTokenState.Unconfigured -> {
                            "Sin token configurado"
                        }
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onRenew,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("cloud_renew_token_button")
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isExpired) "Renovar token" else "Cambiar token")
                }

                OutlinedButton(
                    onClick = onDisconnect,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("cloud_disconnect_token_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LinkOff,
                        contentDescription = null,
                        tint = CoralDelete,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Desconectar", color = CoralDelete)
                }
            }
        }
    }
}

@Composable
private fun TransferHistoryCard(
    record: TransferHistoryEntity,
    onView: () -> Unit,
    onDelete: () -> Unit,
    onInspectError: () -> Unit
) {
    val (statusLabel, statusColor, statusIcon) = when (record.status) {
        TransferStatus.COMPLETED.name -> Triple("Descargado", EmeraldKeep, Icons.Rounded.Verified)
        TransferStatus.ALREADY_ON_DEVICE.name -> Triple("Ya en dispositivo", EmeraldKeep, Icons.Rounded.CheckCircle)
        TransferStatus.FAILED.name -> Triple("Fallido", CoralDelete, Icons.Rounded.ErrorOutline)
        else -> Triple("En progreso", ElectricBlueCloud, Icons.Rounded.CloudSync)
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(statusIcon, contentDescription = null, tint = statusColor, modifier = Modifier.size(20.dp))
                    Column {
                        Text(
                            text = record.fileName,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${Formatters.formatFileSize(record.originalBytes)} · ${
                                if (!record.compressionDetected) "Original sin compresión" else "Compresión detectada"
                            }",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Surface(
                    color = statusColor.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                if (record.status == TransferStatus.FAILED.name || record.errorTrace.isNotBlank()) {
                    TextButton(onClick = onInspectError) {
                        Icon(Icons.Rounded.BugReport, contentDescription = null, tint = AmberMetric, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Ver / Exportar Log", color = AmberMetric)
                    }
                }
                if (record.localUri.isNotBlank()) {
                    IconButton(onClick = onView) {
                        Icon(Icons.Rounded.Visibility, contentDescription = "Ver archivo")
                    }
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Eliminar del historial o dispositivo", tint = CoralDelete)
                }
            }
        }
    }
}
