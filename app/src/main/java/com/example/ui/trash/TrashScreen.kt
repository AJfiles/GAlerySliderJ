package com.example.ui.trash

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.util.Formatters
import com.example.data.local.MediaItemEntity
import com.example.data.preferences.PerformanceMode
import com.example.ui.components.KuroMediaThumbnail
import com.example.ui.theme.CoralDelete
import com.example.ui.theme.EmeraldKeep

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TrashScreen(
    trashedItems: List<MediaItemEntity>,
    performanceMode: PerformanceMode,
    onRestoreSelected: (Set<String>) -> Unit,
    onDeletePermanently: (Set<String>) -> Unit,
    onOpenViewer: (MediaItemEntity) -> Unit
) {
    var selectedIds by remember { mutableStateOf(emptySet<String>()) }
    var showConfirmDelete by remember { mutableStateOf(false) }
    var forceEmptyAll by remember { mutableStateOf(false) }

    val totalReclaimable = remember(trashedItems) { trashedItems.sumOf { it.sizeBytes } }
    val activeSelection = if (selectedIds.isNotEmpty()) selectedIds else emptySet()

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Papelera", style = MaterialTheme.typography.headlineMedium)
                Text(
                    text = "${trashedItems.size} elementos · ${Formatters.formatFileSize(totalReclaimable)} recuperables",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (trashedItems.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        onClick = {
                            forceEmptyAll = true
                            showConfirmDelete = true
                        },
                        modifier = Modifier.testTag("trash_empty_all_header_button")
                    ) {
                        Text("Vaciar todo", color = CoralDelete)
                    }
                    IconButton(
                        onClick = {
                            selectedIds = if (selectedIds.size == trashedItems.size) emptySet()
                            else trashedItems.map { it.id }.toSet()
                        },
                        modifier = Modifier.testTag("trash_select_all_button")
                    ) {
                        Icon(Icons.Rounded.SelectAll, contentDescription = "Seleccionar toda la papelera")
                    }
                }
            }
        }

        if (trashedItems.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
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
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteSweep,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(48.dp)
                        )
                        Text("Papelera vacía", style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = "Las fotos y videos que deslices a la izquierda aparecerán aquí en cuadrícula para restaurarlos o eliminarlos definitivamente.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 112.dp),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(trashedItems, key = { it.id }) { item ->
                    val isSelected = item.id in selectedIds
                    val daysRemaining = Formatters.remainingTrashDays(item.trashedAtMs)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        KuroMediaThumbnail(
                            item = item,
                            performanceMode = performanceMode,
                            selected = isSelected,
                            selectionMode = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(128.dp)
                                .combinedClickable(
                                    onClick = {
                                        selectedIds = if (isSelected) selectedIds - item.id
                                        else selectedIds + item.id
                                    },
                                    onLongClick = { onOpenViewer(item) }
                                )
                        )
                        Text(
                            text = item.displayName,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${daysRemaining}d restantes",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (daysRemaining <= 5) CoralDelete else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            modifier = Modifier.testTag("trash_days_${item.id}")
                        )
                    }
                }
            }

            // Bottom Action Bar
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val target = activeSelection.ifEmpty { trashedItems.map { it.id }.toSet() }
                            onRestoreSelected(target)
                            selectedIds = emptySet()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("trash_restore_button")
                    ) {
                        Icon(Icons.Rounded.RestoreFromTrash, contentDescription = null, tint = EmeraldKeep, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (selectedIds.isEmpty()) "Restaurar todo" else "Restaurar (${selectedIds.size})")
                    }

                    Button(
                        onClick = {
                            forceEmptyAll = false
                            showConfirmDelete = true
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CoralDelete,
                            contentColor = MaterialTheme.colorScheme.onError
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("trash_delete_forever_button")
                    ) {
                        Icon(Icons.Rounded.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (selectedIds.isEmpty()) "Vaciar todo" else "Eliminar (${selectedIds.size})")
                    }
                }
            }
        }
    }

    if (showConfirmDelete) {
        val target = if (forceEmptyAll || activeSelection.isEmpty()) {
            trashedItems.map { it.id }.toSet()
        } else {
            activeSelection
        }
        AlertDialog(
            onDismissRequest = {
                showConfirmDelete = false
                forceEmptyAll = false
            },
            title = { Text(if (forceEmptyAll) "Vaciar papelera" else "Eliminar permanentemente") },
            text = {
                Text("¿Deseas eliminar definitivamente ${target.size} elemento(s)? Esta acción no se puede deshacer.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeletePermanently(target)
                        selectedIds = emptySet()
                        showConfirmDelete = false
                        forceEmptyAll = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CoralDelete),
                    modifier = Modifier.testTag("confirm_empty_trash_button")
                ) {
                    Text("Eliminar")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showConfirmDelete = false
                        forceEmptyAll = false
                    }
                ) { Text("Cancelar") }
            }
        )
    }
}
