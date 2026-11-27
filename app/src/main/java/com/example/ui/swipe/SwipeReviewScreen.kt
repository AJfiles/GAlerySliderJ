package com.example.ui.swipe

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.SwipeRight
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Size
import com.example.core.util.Formatters
import com.example.data.local.CustomFolderEntity
import com.example.data.local.MediaItemEntity
import com.example.data.preferences.PerformanceMode
import com.example.ui.theme.CoralDelete
import com.example.ui.theme.EmeraldKeep
import com.example.ui.viewmodel.SwipeUndoSnapshot
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun SwipeReviewScreen(
    deck: List<MediaItemEntity>,
    totalGalleryCount: Int,
    folders: List<CustomFolderEntity>,
    performanceMode: PerformanceMode,
    lastUndo: SwipeUndoSnapshot?,
    onSwipeKeep: (MediaItemEntity) -> Unit,
    onSwipeTrash: (MediaItemEntity) -> Unit,
    onUndo: () -> Unit,
    onReviewAll: () -> Unit,
    onQuickAssignFolder: (String, String) -> Unit,
    onOpenAssignSheet: (String) -> Unit,
    onOpenViewer: (MediaItemEntity) -> Unit,
    onGoToGallery: () -> Unit,
    onOpenPresentation: () -> Unit = {}
) {
    BackHandler(onBack = onGoToGallery)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Top Header with Back Navigation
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
                IconButton(
                    onClick = onGoToGallery,
                    modifier = Modifier.testTag("swipe_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Volver a Galería"
                    )
                }
                Column {
                    Text("Modo Slider", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        text = if (deck.isEmpty()) "Todo al día" else "${deck.size} pendientes · Izq eliminar · Der conservar",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onOpenPresentation,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("swipe_help_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                        contentDescription = "Cómo funciona el Slider"
                    )
                }
                if (lastUndo != null) {
                    OutlinedIconButton(
                        onClick = onUndo,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("swipe_undo_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Deshacer último swipe")
                    }
                }
            }
        }

        if (deck.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(24.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SwipeRight,
                            contentDescription = null,
                            tint = EmeraldKeep,
                            modifier = Modifier.size(48.dp)
                        )
                        Text("No hay elementos pendientes", style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = "Todas tus fotos y videos vinculados ya fueron revisados. Puedes volver a la galería mensual o revisar toda la biblioteca nuevamente.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = onGoToGallery,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                            ) {
                                Text("Volver a Galería")
                            }
                            if (totalGalleryCount > 0) {
                                Button(
                                    onClick = onReviewAll,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("swipe_review_all_button")
                                ) {
                                    Text("Revisar todo")
                                }
                            }
                        }
                    }
                }
            }
        } else {
            val current = deck.first()
            val next = deck.getOrNull(1)
            val offsetX = remember(current.id) { Animatable(0f) }

            LaunchedEffect(current.id) {
                offsetX.snapTo(0f)
            }

            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                val widthPx = with(LocalDensity.current) { maxWidth.toPx() }
                val triggerThreshold = widthPx * 0.30f

                // Next Card Preview Behind
                if (next != null) {
                    val nextReq = remember(next.uri, performanceMode) {
                        ImageRequest.Builder(context)
                            .data(Uri.parse(next.uri))
                            .size(Size(performanceMode.thumbSizePx * 2, performanceMode.thumbSizePx * 2))
                            .build()
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                            .clip(RoundedCornerShape(26.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(26.dp))
                    ) {
                        AsyncImage(
                            model = nextReq,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .alpha(0.45f)
                        )
                    }
                }

                // Active Top Card
                val dragProgress = (offsetX.value / triggerThreshold).coerceIn(-1f, 1f)
                val rotationDeg = dragProgress * 10f
                val activeReq = remember(current.uri, performanceMode) {
                    ImageRequest.Builder(context)
                        .data(Uri.parse(current.uri))
                        .size(Size(performanceMode.thumbSizePx * 2, performanceMode.thumbSizePx * 2))
                        .build()
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .offset { IntOffset(offsetX.value.roundToInt(), (abs(offsetX.value) * 0.08f).roundToInt()) }
                        .graphicsLayer { rotationZ = rotationDeg }
                        .clip(RoundedCornerShape(26.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .border(
                            width = 1.5.dp,
                            color = when {
                                dragProgress > 0.15f -> EmeraldKeep
                                dragProgress < -0.15f -> CoralDelete
                                else -> MaterialTheme.colorScheme.outline
                            },
                            shape = RoundedCornerShape(26.dp)
                        )
                        .pointerInput(current.id) {
                            detectDragGestures(
                                onDragEnd = {
                                    scope.launch {
                                        when {
                                            offsetX.value > triggerThreshold -> {
                                                offsetX.animateTo(widthPx * 1.4f, spring(stiffness = Spring.StiffnessMedium))
                                                onSwipeKeep(current)
                                            }
                                            offsetX.value < -triggerThreshold -> {
                                                offsetX.animateTo(-widthPx * 1.4f, spring(stiffness = Spring.StiffnessMedium))
                                                onSwipeTrash(current)
                                            }
                                            else -> {
                                                offsetX.animateTo(
                                                    0f,
                                                    spring(
                                                        dampingRatio = Spring.DampingRatioMediumBouncy,
                                                        stiffness = Spring.StiffnessMediumLow
                                                    )
                                                )
                                            }
                                        }
                                    }
                                },
                                onDragCancel = {
                                    scope.launch { offsetX.animateTo(0f, spring()) }
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    scope.launch {
                                        offsetX.snapTo(offsetX.value + dragAmount.x)
                                    }
                                }
                            )
                        }
                        .clickable { onOpenViewer(current) }
                ) {
                    AsyncImage(
                        model = activeReq,
                        contentDescription = current.displayName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )

                    if (current.isVideo) {
                        Surface(
                            color = Color.Black.copy(alpha = 0.7f),
                            shape = CircleShape,
                            modifier = Modifier.align(Alignment.Center)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayCircleOutline,
                                contentDescription = "Reproducir video original",
                                tint = Color.White,
                                modifier = Modifier
                                    .padding(10.dp)
                                    .size(44.dp)
                            )
                        }
                    }

                    // Keep Stamp (Right)
                    if (dragProgress > 0.08f) {
                        Surface(
                            color = EmeraldKeep.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(20.dp)
                                .alpha(dragProgress.coerceIn(0f, 1f))
                                .border(2.dp, EmeraldKeep, RoundedCornerShape(12.dp))
                        ) {
                            Text(
                                text = "CONSERVAR",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = EmeraldKeep,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                            )
                        }
                    }

                    // Delete Stamp (Left)
                    if (dragProgress < -0.08f) {
                        Surface(
                            color = CoralDelete.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(20.dp)
                                .alpha((-dragProgress).coerceIn(0f, 1f))
                                .border(2.dp, CoralDelete, RoundedCornerShape(12.dp))
                        ) {
                            Text(
                                text = "ELIMINAR",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = CoralDelete,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                            )
                        }
                    }

                    // Bottom Metadata Overlay (Name, MB/GB Size, Location)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter)
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.90f))
                                )
                            )
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = current.displayName,
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            Surface(
                                color = EmeraldKeep.copy(alpha = 0.22f),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = Formatters.formatFileSize(current.sizeBytes),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = EmeraldKeep,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.LocationOn,
                                contentDescription = null,
                                tint = Color(0xFFB4B4C2),
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = current.locationPath,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFD0D0DC),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Quick Folder Chips Row
            if (folders.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    folders.forEach { folder ->
                        val assigned = folder.id in current.folderIds()
                        AssistChip(
                            onClick = { onQuickAssignFolder(current.id, folder.id) },
                            label = { Text(folder.name) },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (assigned) Icons.Rounded.Check else Icons.Rounded.Folder,
                                    contentDescription = null,
                                    tint = if (assigned) EmeraldKeep else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        )
                    }
                }
            }

            // Bottom Explicit Action Buttons (accessible >= 48.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledIconButton(
                    onClick = { onSwipeTrash(current) },
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = CoralDelete
                    ),
                    modifier = Modifier
                        .size(60.dp)
                        .testTag("swipe_delete_button")
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Mover a papelera", modifier = Modifier.size(28.dp))
                }

                OutlinedIconButton(
                    onClick = { onOpenAssignSheet(current.id) },
                    modifier = Modifier
                        .size(50.dp)
                        .testTag("swipe_folder_button")
                ) {
                    Icon(Icons.Rounded.CreateNewFolder, contentDescription = "Guardar en carpetas")
                }

                FilledIconButton(
                    onClick = { onSwipeKeep(current) },
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = EmeraldKeep
                    ),
                    modifier = Modifier
                        .size(60.dp)
                        .testTag("swipe_keep_button")
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = "Conservar y siguiente", modifier = Modifier.size(28.dp))
                }
            }
        }
    }
}
