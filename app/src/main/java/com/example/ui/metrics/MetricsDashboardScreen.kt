package com.example.ui.metrics

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Photo
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.util.DeviceStorageSnapshot
import com.example.core.util.Formatters
import com.example.data.local.MediaItemEntity
import com.example.data.local.WeeklyMetricEntity
import com.example.data.preferences.PerformanceMode
import com.example.data.preferences.UserSettings
import com.example.ui.theme.AmberMetric
import com.example.ui.theme.CoralDelete
import com.example.ui.theme.ElectricBlueCloud
import com.example.ui.theme.EmeraldKeep
import com.example.ui.theme.ThemeMode
import kotlin.math.max

@Composable
fun MetricsDashboardScreen(
    metrics: List<WeeklyMetricEntity>,
    settings: UserSettings,
    isCloudAuthenticated: Boolean,
    userEmail: String,
    onSetPerformanceMode: (PerformanceMode) -> Unit,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetWifiOnly: (Boolean) -> Unit,
    onSetEncryption: (Boolean) -> Unit,
    onConnectGoogle: () -> Unit,
    onSignOut: () -> Unit,
    galleryItems: List<MediaItemEntity> = emptyList(),
    storageSnapshot: DeviceStorageSnapshot = remember { Formatters.readDeviceStorageSnapshot() },
    onOpenHeaviestInGallery: () -> Unit = {},
    onOpenDuplicatesInGallery: () -> Unit = {},
    onOpenPhotosInGallery: () -> Unit = {},
    onOpenVideosInGallery: () -> Unit = {},
    onOpenSliderPresentation: () -> Unit = {}
) {
    val byDay = remember(metrics) {
        val map = metrics.associateBy { it.dayIndex }
        (0..6).map { idx -> map[idx] }
    }

    val totalKept = remember(metrics) { metrics.sumOf { it.keptCount } }
    val totalDeleted = remember(metrics) { metrics.sumOf { it.deletedCount } }
    val totalFreed = remember(metrics) { metrics.sumOf { it.bytesFreed } }
    val totalSamples = remember(metrics) { metrics.sumOf { it.thumbLoadSamples } }
    val avgLoadMs = remember(metrics) {
        val sumMs = metrics.sumOf { it.thumbLoadTotalMs }
        if (totalSamples > 0) (sumMs / totalSamples).toInt() else 12
    }
    val cacheHits = remember(metrics) { metrics.sumOf { it.cacheHits } }
    val cacheTotal = remember(metrics) { metrics.sumOf { it.cacheHits + it.cacheMisses } }
    val cacheHitPct = Formatters.clampPercent(cacheHits, cacheTotal)
    val syncOk = remember(metrics) { metrics.sumOf { it.syncSuccessCount } }
    val syncFail = remember(metrics) { metrics.sumOf { it.syncFailureCount } }
    val syncRatePct = Formatters.clampPercent(syncOk, syncOk + syncFail)

    val photosBytes = remember(galleryItems) {
        galleryItems.filter { !it.isVideo }.sumOf { it.sizeBytes }
    }
    val videosBytes = remember(galleryItems) {
        galleryItems.filter { it.isVideo }.sumOf { it.sizeBytes }
    }
    val galleryTotalBytes = photosBytes + videosBytes
    val duplicateCount = remember(galleryItems) {
        Formatters.findDuplicateMediaIds(galleryItems).size
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Column {
            Text("Métricas & Sistema", style = MaterialTheme.typography.headlineMedium)
            Text(
                text = "Semana ${Formatters.currentWeekId()} · Rendimiento y almacenamiento real",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Device Storage & Photos vs Videos Breakdown Card
        DeviceStorageBreakdownCard(
            storage = storageSnapshot,
            photosBytes = photosBytes,
            videosBytes = videosBytes,
            galleryTotalBytes = galleryTotalBytes,
            duplicateCount = duplicateCount,
            onOpenHeaviestInGallery = onOpenHeaviestInGallery,
            onOpenDuplicatesInGallery = onOpenDuplicatesInGallery,
            onOpenPhotosInGallery = onOpenPhotosInGallery,
            onOpenVideosInGallery = onOpenVideosInGallery
        )

        // KPI Grid 2x2
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricKpiCard(
                title = "Espacio Liberado",
                value = Formatters.formatFileSize(totalFreed),
                subtitle = "$totalDeleted eliminados",
                icon = Icons.Rounded.Storage,
                accent = CoralDelete,
                modifier = Modifier.weight(1f)
            )
            MetricKpiCard(
                title = "Latencia Miniatura",
                value = "${avgLoadMs} ms",
                subtitle = "$cacheHitPct% acierto caché",
                icon = Icons.Rounded.Speed,
                accent = EmeraldKeep,
                modifier = Modifier.weight(1f)
            )
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricKpiCard(
                title = if (isCloudAuthenticated) "Éxito Nube" else "Modo Privado",
                value = if (isCloudAuthenticated) "$syncRatePct%" else "Local",
                subtitle = if (isCloudAuthenticated) "$syncOk sync · $syncFail error" else "Sin cuenta Google",
                icon = Icons.Rounded.CloudDone,
                accent = if (isCloudAuthenticated) ElectricBlueCloud else EmeraldKeep,
                modifier = Modifier.weight(1f)
            )
            MetricKpiCard(
                title = "Conservadas",
                value = totalKept.toString(),
                subtitle = "Esta semana",
                icon = Icons.Rounded.Bolt,
                accent = AmberMetric,
                modifier = Modifier.weight(1f)
            )
        }

        // Weekly Activity Chart (Canvas)
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Actividad Semanal (L–D)", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        LegendDot("Conservadas", EmeraldKeep)
                        LegendDot("Eliminadas", CoralDelete)
                    }
                }

                val dayLabels = listOf("L", "M", "X", "J", "V", "S", "D")
                val maxVal = max(
                    4,
                    byDay.maxOfOrNull { max(it?.keptCount ?: 0, it?.deletedCount ?: 0) } ?: 4
                )
                val gridLineColor = MaterialTheme.colorScheme.outlineVariant

                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(145.dp)
                ) {
                    val slotWidth = size.width / 7f
                    val barWidth = (slotWidth * 0.24f).coerceAtLeast(8f)
                    val bottomPad = 10f
                    val usableHeight = size.height - bottomPad

                    // Subtle horizontal guidelines
                    for (step in 1..3) {
                        val y = usableHeight * (step / 4f)
                        drawLine(
                            color = gridLineColor,
                            start = Offset(0f, y),
                            end = Offset(size.width, y),
                            strokeWidth = 1f
                        )
                    }

                    byDay.forEachIndexed { idx, metric ->
                        val kept = metric?.keptCount ?: 0
                        val del = metric?.deletedCount ?: 0
                        val centerX = slotWidth * idx + slotWidth / 2f

                        val keptH = ((kept.toFloat() / maxVal.toFloat()) * usableHeight).coerceAtLeast(4f)
                        val delH = ((del.toFloat() / maxVal.toFloat()) * usableHeight).coerceAtLeast(4f)

                        drawRoundRect(
                            color = EmeraldKeep,
                            topLeft = Offset(centerX - barWidth - 3f, usableHeight - keptH),
                            size = Size(barWidth, keptH),
                            cornerRadius = CornerRadius(6f, 6f)
                        )
                        drawRoundRect(
                            color = CoralDelete,
                            topLeft = Offset(centerX + 3f, usableHeight - delH),
                            size = Size(barWidth, delH),
                            cornerRadius = CornerRadius(6f, 6f)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceAround
                ) {
                    dayLabels.forEach { label ->
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Performance & Battery Mode
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.BatterySaver, contentDescription = null, tint = EmeraldKeep)
                    Text("Rendimiento y Batería", style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    text = "Ajusta resolución de miniaturas y precarga para dispositivos de gama baja o alta.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PerformanceMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.performanceMode == mode,
                            onClick = { onSetPerformanceMode(mode) },
                            label = {
                                Text(
                                    text = when (mode) {
                                        PerformanceMode.BATTERY_SAVER -> "Ahorro"
                                        PerformanceMode.BALANCED -> "Equilibrado"
                                        PerformanceMode.HIGH_PERFORMANCE -> "Máximo"
                                    },
                                    maxLines = 1
                                )
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // Theme, Sync & Encryption Settings
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.DarkMode, contentDescription = null, tint = ElectricBlueCloud)
                    Text("Apariencia OLED", style = MaterialTheme.typography.titleMedium)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        ThemeMode.SYSTEM to "Automático",
                        ThemeMode.OLED_DARK to "OLED",
                        ThemeMode.LIGHT to "Claro"
                    ).forEach { (mode, label) ->
                        FilterChip(
                            selected = settings.themeMode == mode,
                            onClick = { onSetThemeMode(mode) },
                            label = { Text(label) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                if (isCloudAuthenticated) {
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
                            Icon(Icons.Rounded.Wifi, contentDescription = null, modifier = Modifier.size(20.dp))
                            Column {
                                Text("Sincronizar solo con Wi-Fi", style = MaterialTheme.typography.titleSmall)
                                Text("Reduce consumo de datos y batería", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Switch(checked = settings.autoSyncWifiOnly, onCheckedChange = onSetWifiOnly)
                    }
                }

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
                        Icon(Icons.Rounded.Lock, contentDescription = null, tint = EmeraldKeep, modifier = Modifier.size(20.dp))
                        Column {
                            Text("Cifrado local AES-256-GCM", style = MaterialTheme.typography.titleSmall)
                            Text("Protege carpetas y metadatos en el dispositivo y nube", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Switch(checked = settings.encryptionEnabled, onCheckedChange = onSetEncryption)
                }
            }
        }

        // Account & Sign Out or Connect Google
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isCloudAuthenticated) "Cuenta conectada" else "Almacenamiento",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = if (isCloudAuthenticated) userEmail.ifBlank { "Cuenta de Google" } else "Solo este dispositivo (Sin cuenta)",
                        style = MaterialTheme.typography.titleSmall
                    )
                }
                if (isCloudAuthenticated) {
                    OutlinedButton(
                        onClick = onSignOut,
                        modifier = Modifier.testTag("sign_out_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Salir")
                    }
                } else {
                    Button(
                        onClick = onConnectGoogle,
                        modifier = Modifier.testTag("connect_google_from_metrics_button")
                    ) {
                        Text("Conectar")
                    }
                }
            }
        }

        // Interactive Slider Guide Replay Card
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                        contentDescription = null,
                        tint = EmeraldKeep
                    )
                    Column {
                        Text("Guía del Modo Slider", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "Repite la animación interactiva de gestos",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                OutlinedButton(
                    onClick = onOpenSliderPresentation,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("metrics_open_slider_intro_button")
                ) {
                    Text("Ver guía")
                }
            }
        }

        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun MetricKpiCard(
    title: String,
    value: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(18.dp),
        modifier = modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
            }
            Text(value, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = accent)
        }
    }
}

@Composable
private fun DeviceStorageBreakdownCard(
    storage: DeviceStorageSnapshot,
    photosBytes: Long,
    videosBytes: Long,
    galleryTotalBytes: Long,
    duplicateCount: Int,
    onOpenHeaviestInGallery: () -> Unit,
    onOpenDuplicatesInGallery: () -> Unit,
    onOpenPhotosInGallery: () -> Unit,
    onOpenVideosInGallery: () -> Unit
) {
    val totalSafe = if (storage.totalBytes > 0L) storage.totalBytes else galleryTotalBytes.coerceAtLeast(1L)
    val otherUsedBytes = (storage.usedBytes - galleryTotalBytes).coerceAtLeast(0L)

    val targetPhotosFraction = (photosBytes.toFloat() / totalSafe.toFloat()).coerceIn(0f, 1f)
    val targetVideosFraction = (videosBytes.toFloat() / totalSafe.toFloat()).coerceIn(0f, 1f - targetPhotosFraction)
    val targetOtherFraction = (otherUsedBytes.toFloat() / totalSafe.toFloat())
        .coerceIn(0f, (1f - targetPhotosFraction - targetVideosFraction).coerceAtLeast(0f))

    var animateBar by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        animateBar = true
    }

    val photosFraction by animateFloatAsState(
        targetValue = if (animateBar) targetPhotosFraction else 0f,
        animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing),
        label = "storage_photos_bar"
    )
    val videosFraction by animateFloatAsState(
        targetValue = if (animateBar) targetVideosFraction else 0f,
        animationSpec = tween(durationMillis = 700, easing = FastOutSlowInEasing),
        label = "storage_videos_bar"
    )
    val otherFraction by animateFloatAsState(
        targetValue = if (animateBar) targetOtherFraction else 0f,
        animationSpec = tween(durationMillis = 750, easing = FastOutSlowInEasing),
        label = "storage_other_bar"
    )

    val photosPct = Formatters.formatStoragePercent(photosBytes, totalSafe)
    val videosPct = Formatters.formatStoragePercent(videosBytes, totalSafe)
    val otherPct = Formatters.formatStoragePercent(otherUsedBytes, totalSafe)
    val freePct = Formatters.formatStoragePercent(storage.availableBytes, totalSafe)

    val trackColor = MaterialTheme.colorScheme.surfaceContainerLowest
    val borderColor = MaterialTheme.colorScheme.outlineVariant
    val otherColor = Color(0xFF4B5563)

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, borderColor, RoundedCornerShape(20.dp))
            .testTag("device_storage_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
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
                    Icon(Icons.Rounded.Storage, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column {
                        Text("Almacenamiento del teléfono", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = if (storage.totalBytes > 0L) {
                                "Total: ${Formatters.formatFileSize(storage.totalBytes)} · Libre: ${Formatters.formatFileSize(storage.availableBytes)} ($freePct)"
                            } else {
                                "Espacio en galería: ${Formatters.formatFileSize(galleryTotalBytes)}"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.testTag("storage_tier_badge")
                ) {
                    Text(
                        text = storage.commercialTierLabel,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
            }

            // Animated Multi-Segment Progress Bar (Fotos / Videos / Otros / Libre restante)
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(18.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .border(1.dp, borderColor, RoundedCornerShape(999.dp))
                    .testTag("storage_breakdown_bar")
            ) {
                drawRoundRect(
                    color = trackColor,
                    size = size,
                    cornerRadius = CornerRadius(size.height / 2f, size.height / 2f)
                )
                val minSegmentPx = 4.dp.toPx()
                var currentX = 0f
                val segments = listOf(
                    Triple(photosFraction, targetPhotosFraction > 0f, EmeraldKeep),
                    Triple(videosFraction, targetVideosFraction > 0f, ElectricBlueCloud),
                    Triple(otherFraction, targetOtherFraction > 0f, otherColor)
                )
                segments.forEach { (fraction, hasData, segColor) ->
                    if (hasData || fraction > 0f) {
                        val rawWidth = size.width * fraction
                        val visibleW = rawWidth
                            .coerceAtLeast(if (hasData) minSegmentPx else 0f)
                            .coerceAtMost((size.width - currentX).coerceAtLeast(0f))
                        if (visibleW > 0f) {
                            drawRect(
                                color = segColor,
                                topLeft = Offset(currentX, 0f),
                                size = Size(visibleW, size.height)
                            )
                            currentX += visibleW
                        }
                    }
                }
            }

            // Explicit Total & Remaining Free Space Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("storage_total_free_summary"),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Total: ${Formatters.formatFileSize(totalSafe)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "Libre: ${Formatters.formatFileSize(storage.availableBytes)} ($freePct)",
                    style = MaterialTheme.typography.labelMedium,
                    color = EmeraldKeep,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Interactive Segment Breakdown Grid (Photos, Videos, Free, Others)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StorageSegmentTile(
                    label = "Fotos",
                    valueText = "${Formatters.formatFileSize(photosBytes)} · $photosPct",
                    hint = "Toca para ver",
                    accentColor = EmeraldKeep,
                    icon = Icons.Rounded.Photo,
                    onClick = onOpenPhotosInGallery,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("storage_segment_photos_card")
                )
                StorageSegmentTile(
                    label = "Videos",
                    valueText = "${Formatters.formatFileSize(videosBytes)} · $videosPct",
                    hint = "Toca para ver",
                    accentColor = ElectricBlueCloud,
                    icon = Icons.Rounded.Videocam,
                    onClick = onOpenVideosInGallery,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("storage_segment_videos_card")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StorageSegmentTile(
                    label = "Libre restante",
                    valueText = "${Formatters.formatFileSize(storage.availableBytes)} · $freePct",
                    hint = "Disponible",
                    accentColor = MaterialTheme.colorScheme.primary,
                    icon = null,
                    onClick = null,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("storage_segment_free_card")
                )
                StorageSegmentTile(
                    label = "Otros / Sistema",
                    valueText = "${Formatters.formatFileSize(otherUsedBytes)} · $otherPct",
                    hint = "Resto del teléfono",
                    accentColor = otherColor,
                    icon = null,
                    onClick = null,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("storage_segment_other_card")
                )
            }

            // Quick Cleanup Actions (Heaviest files & Duplicates)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenHeaviestInGallery,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("metrics_open_heaviest_button")
                ) {
                    Icon(Icons.Rounded.SwapVert, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Más pesados", maxLines = 1)
                }
                OutlinedButton(
                    onClick = onOpenDuplicatesInGallery,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("metrics_open_duplicates_button")
                ) {
                    Icon(
                        Icons.Rounded.ContentCopy,
                        contentDescription = null,
                        tint = if (duplicateCount > 0) AmberMetric else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Duplicados ($duplicateCount)", maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun StorageSegmentTile(
    label: String,
    valueText: String,
    hint: String,
    accentColor: Color,
    icon: ImageVector?,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val content: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 56.dp)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(accentColor)
                )
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(14.dp)
                    )
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = hint,
                style = MaterialTheme.typography.labelSmall,
                color = if (onClick != null) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }

    if (onClick != null) {
        Surface(
            onClick = onClick,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(14.dp),
            modifier = modifier.border(1.dp, accentColor.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
        ) {
            content()
        }
    } else {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(14.dp),
            modifier = modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
        ) {
            content()
        }
    }
}

@Composable
private fun LegendDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
