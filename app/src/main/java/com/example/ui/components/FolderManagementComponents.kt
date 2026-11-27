package com.example.ui.components

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Size
import com.example.core.util.Formatters
import com.example.data.local.CustomFolderEntity
import com.example.data.local.MediaItemEntity
import com.example.data.preferences.PerformanceMode
import com.example.ui.theme.AmberMetric
import com.example.ui.theme.CoralDelete
import com.example.ui.theme.ElectricBlueCloud
import com.example.ui.theme.EmeraldKeep
import com.example.ui.theme.VioletFolder

val folderColorOptions: List<Pair<String, Color>> = listOf(
    "#00E5A3" to EmeraldKeep,
    "#3B82F6" to ElectricBlueCloud,
    "#F59E0B" to AmberMetric,
    "#8B5CF6" to VioletFolder,
    "#FF4D5E" to CoralDelete
)

val folderIconOptions: List<Pair<String, String>> = listOf(
    "folder" to "Carpeta",
    "favorite" to "Favoritos",
    "flight" to "Viajes",
    "work" to "Trabajo",
    "videocam" to "Videos",
    "lock" to "Privado"
)

fun folderIconForKey(iconKey: String): ImageVector = when (iconKey) {
    "favorite" -> Icons.Rounded.Favorite
    "flight" -> Icons.Rounded.Flight
    "work" -> Icons.Rounded.Work
    "videocam" -> Icons.Rounded.Videocam
    "lock" -> Icons.Rounded.Lock
    else -> Icons.Rounded.Folder
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FoldersVisualSheet(
    folders: List<CustomFolderEntity>,
    allItems: List<MediaItemEntity>,
    performanceMode: PerformanceMode,
    onDismiss: () -> Unit,
    onSelectFolder: (CustomFolderEntity) -> Unit,
    onManageFolder: (CustomFolderEntity) -> Unit,
    onCreateFolder: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current

    val folderStats = remember(folders, allItems) {
        folders.associate { folder ->
            val matching = allItems
                .filter { folder.id in it.folderIds() }
                .sortedByDescending { it.dateTakenMs }
            val cover = matching.firstOrNull()
            val totalBytes = matching.sumOf { it.sizeBytes }
            val actualCount = matching.size
            folder.id to Triple(cover, totalBytes, actualCount)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Panel visual de carpetas",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${folders.size} carpeta(s) · Toca para abrir o editar",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Button(
                    onClick = {
                        onDismiss()
                        onCreateFolder()
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.testTag("visual_sheet_create_folder_button")
                ) {
                    Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Nueva")
                }
            }

            if (folders.isEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FolderOpen,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(34.dp)
                        )
                        Text(
                            text = "Aún no tienes carpetas",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Crea carpetas temáticas para organizar fotos y videos con su peso acumulado y portada.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 152.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 460.dp)
                        .testTag("folders_visual_grid"),
                    contentPadding = PaddingValues(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(folders, key = { it.id }) { folder ->
                        val stats = folderStats[folder.id]
                        val coverItem = stats?.first
                        val folderBytes = stats?.second ?: 0L
                        val itemCount = stats?.third ?: folder.itemCount
                        val accentColor = runCatching {
                            Color(android.graphics.Color.parseColor(folder.colorHex))
                        }.getOrDefault(EmeraldKeep)

                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
                                .clip(RoundedCornerShape(18.dp))
                                .clickable {
                                    onSelectFolder(folder)
                                    onDismiss()
                                }
                                .testTag("folder_visual_card_${folder.id}")
                        ) {
                            Column {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(1.35f)
                                        .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                                ) {
                                    if (coverItem != null) {
                                        val request = remember(coverItem.uri, performanceMode) {
                                            ImageRequest.Builder(context)
                                                .data(Uri.parse(coverItem.uri))
                                                .size(Size(performanceMode.thumbSizePx, performanceMode.thumbSizePx))
                                                .crossfade(true)
                                                .build()
                                        }
                                        AsyncImage(
                                            model = request,
                                            contentDescription = "Portada de ${folder.name}",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(
                                                    Brush.verticalGradient(
                                                        listOf(
                                                            Color.Transparent,
                                                            Color.Black.copy(alpha = 0.65f)
                                                        )
                                                    )
                                                )
                                        )
                                    } else {
                                        Box(
                                            modifier = Modifier.fillMaxSize(),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = folderIconForKey(folder.iconKey),
                                                contentDescription = null,
                                                tint = accentColor.copy(alpha = 0.6f),
                                                modifier = Modifier.size(38.dp)
                                            )
                                        }
                                    }

                                    // Folder color + icon badge
                                    Surface(
                                        color = Color.Black.copy(alpha = 0.72f),
                                        shape = CircleShape,
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .padding(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = folderIconForKey(folder.iconKey),
                                            contentDescription = null,
                                            tint = accentColor,
                                            modifier = Modifier
                                                .padding(6.dp)
                                                .size(16.dp)
                                        )
                                    }

                                    // Edit / manage folder icon button
                                    IconButton(
                                        onClick = {
                                            onDismiss()
                                            onManageFolder(folder)
                                        },
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .testTag("manage_folder_card_${folder.id}")
                                    ) {
                                        Surface(
                                            color = Color.Black.copy(alpha = 0.72f),
                                            shape = CircleShape
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Edit,
                                                contentDescription = "Editar ${folder.name}",
                                                tint = Color.White,
                                                modifier = Modifier
                                                    .padding(6.dp)
                                                    .size(15.dp)
                                            )
                                        }
                                    }
                                }

                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = folder.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "$itemCount elem. · ${Formatters.formatFileSize(folderBytes)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaAccessAssistantSheet(
    notificationsGranted: Boolean,
    onRequestNotifications: () -> Unit,
    onGrantDcimAccess: () -> Unit,
    onOpenPhotoPicker: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.testTag("media_access_assistant_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp)
                .padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = CircleShape,
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.PhotoLibrary,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Column {
                    Text(
                        text = "Acceso rápido a tu galería",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Sin buscar rutas manualmente · Privacidad protegida",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Text(
                text = "Concede acceso directo a tu carpeta DCIM con 1 toque para indexar automáticamente tus fotos y videos (excluyendo Android/data y juegos), o selecciona elementos al instante con Android Photo Picker.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (!notificationsGranted) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.NotificationsActive,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "Activar notificaciones de respaldo y estado",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        TextButton(
                            onClick = onRequestNotifications,
                            modifier = Modifier.testTag("assistant_notifications_button")
                        ) {
                            Text("Permitir")
                        }
                    }
                }
            }

            Button(
                onClick = onGrantDcimAccess,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("assistant_grant_dcim_button")
            ) {
                Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Conceder acceso a DCIM (1 toque)", fontWeight = FontWeight.Bold)
            }

            OutlinedButton(
                onClick = onOpenPhotoPicker,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("assistant_photo_picker_button")
            ) {
                Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Elegir fotos y videos con Photo Picker", fontWeight = FontWeight.SemiBold)
            }

            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .testTag("assistant_dismiss_button")
            ) {
                Text("Explorar primero", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
