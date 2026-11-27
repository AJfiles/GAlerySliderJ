package com.example.ui.gallery

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FilterAltOff
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Photo
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.SwipeRight
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.sync.NetworkStatus
import com.example.core.util.Formatters
import com.example.data.local.CustomFolderEntity
import com.example.data.local.MediaItemEntity
import com.example.data.preferences.PerformanceMode
import com.example.ui.components.KuroMediaThumbnail
import com.example.ui.components.folderIconForKey
import com.example.ui.theme.CoralDelete
import com.example.ui.theme.EmeraldKeep
import com.example.ui.viewmodel.SyncBannerState

enum class GridDensity(val minCellDp: Dp, val label: String) {
    COMPACT(94.dp, "Compacta"),
    STANDARD(122.dp, "Estándar"),
    COMFORTABLE(168.dp, "Amplia")
}

enum class GallerySortOption(val label: String, val shortLabel: String) {
    NEWEST("Tiempo: Más recientes", "Tiempo ↓"),
    OLDEST("Tiempo: Más antiguos", "Tiempo ↑"),
    HEAVIEST("Peso: Más pesados primero", "Peso ↓"),
    LIGHTEST("Peso: Más ligeros primero", "Peso ↑"),
    NAME_ASC("Nombre (A–Z)", "A–Z")
}

enum class GalleryMediaTypeFilter(val label: String) {
    ALL("Todo"),
    PHOTOS("Fotos"),
    VIDEOS("Videos")
}

enum class GalleryExternalPreset {
    NONE,
    HEAVIEST,
    DUPLICATES,
    PHOTOS,
    VIDEOS
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GalleryScreen(
    items: List<MediaItemEntity>,
    folders: List<CustomFolderEntity>,
    performanceMode: PerformanceMode,
    isScanning: Boolean,
    isCloudAuthenticated: Boolean,
    pendingSwipeCount: Int,
    networkStatus: NetworkStatus,
    syncState: SyncBannerState,
    onImportSafFolder: (Uri) -> Unit,
    onImportPickerUris: (List<Uri>) -> Unit,
    onOpenCreateFolder: () -> Unit,
    onManageFolder: (CustomFolderEntity) -> Unit,
    onOpenAssignFolders: (Set<String>) -> Unit,
    onMoveSelectedToTrash: (Set<String>) -> Unit,
    onOpenSwipeTab: () -> Unit,
    onOpenViewer: (MediaItemEntity) -> Unit,
    onSyncNow: () -> Unit,
    onMetricRecorded: (Long, Boolean) -> Unit,
    onOpenFoldersPanel: () -> Unit = {},
    onRemoveFromFolder: (Set<String>, String) -> Unit = { _, _ -> },
    externalFolderFilterId: String? = null,
    onConsumeExternalFolderFilter: () -> Unit = {},
    externalPreset: GalleryExternalPreset = GalleryExternalPreset.NONE,
    onConsumeExternalPreset: () -> Unit = {}
) {
    var activeFolderId by remember { mutableStateOf<String?>(null) }
    var mediaTypeFilter by remember { mutableStateOf(GalleryMediaTypeFilter.ALL) }
    var sortOption by remember { mutableStateOf(GallerySortOption.NEWEST) }
    var selectedYear by remember { mutableStateOf<Int?>(null) }
    var selectedMonthZeroBased by remember { mutableStateOf<Int?>(null) }
    var showDuplicatesOnly by remember { mutableStateOf(false) }

    var showSortMenu by remember { mutableStateOf(false) }
    var showYearMenu by remember { mutableStateOf(false) }
    var showMonthMenu by remember { mutableStateOf(false) }

    var selectedIds by remember { mutableStateOf(emptySet<String>()) }
    var gridDensity by remember { mutableStateOf(GridDensity.STANDARD) }
    var showSearchBar by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    val selectionMode = selectedIds.isNotEmpty()

    LaunchedEffect(externalFolderFilterId) {
        if (externalFolderFilterId != null) {
            activeFolderId = externalFolderFilterId
            onConsumeExternalFolderFilter()
        }
    }

    LaunchedEffect(externalPreset) {
        when (externalPreset) {
            GalleryExternalPreset.HEAVIEST -> {
                mediaTypeFilter = GalleryMediaTypeFilter.ALL
                sortOption = GallerySortOption.HEAVIEST
                showDuplicatesOnly = false
                onConsumeExternalPreset()
            }
            GalleryExternalPreset.DUPLICATES -> {
                mediaTypeFilter = GalleryMediaTypeFilter.ALL
                sortOption = GallerySortOption.HEAVIEST
                showDuplicatesOnly = true
                onConsumeExternalPreset()
            }
            GalleryExternalPreset.PHOTOS -> {
                mediaTypeFilter = GalleryMediaTypeFilter.PHOTOS
                showDuplicatesOnly = false
                onConsumeExternalPreset()
            }
            GalleryExternalPreset.VIDEOS -> {
                mediaTypeFilter = GalleryMediaTypeFilter.VIDEOS
                showDuplicatesOnly = false
                onConsumeExternalPreset()
            }
            GalleryExternalPreset.NONE -> Unit
        }
    }

    LaunchedEffect(folders) {
        val currentFolder = activeFolderId
        if (currentFolder != null && folders.none { it.id == currentFolder }) {
            activeFolderId = null
        }
    }

    val safTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) onImportSafFolder(treeUri)
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(50)
    ) { uris ->
        if (uris.isNotEmpty()) onImportPickerUris(uris)
    }

    val availableYears = remember(items) {
        items.map { Formatters.yearOf(it.dateTakenMs) }.distinct().sortedDescending()
    }

    val availableMonths = remember(items, selectedYear) {
        items.filter { selectedYear == null || Formatters.yearOf(it.dateTakenMs) == selectedYear }
            .map { Formatters.monthZeroBasedOf(it.dateTakenMs) }
            .distinct()
            .sorted()
    }

    val duplicateIds = remember(items) {
        Formatters.findDuplicateMediaIds(items)
    }

    val filteredItems = remember(
        items,
        activeFolderId,
        mediaTypeFilter,
        selectedYear,
        selectedMonthZeroBased,
        showDuplicatesOnly,
        duplicateIds,
        searchQuery,
        sortOption
    ) {
        val query = searchQuery.trim()
        val filtered = items.filter { item ->
            val matchesFolder = activeFolderId == null || activeFolderId in item.folderIds()
            val matchesType = when (mediaTypeFilter) {
                GalleryMediaTypeFilter.ALL -> true
                GalleryMediaTypeFilter.PHOTOS -> !item.isVideo
                GalleryMediaTypeFilter.VIDEOS -> item.isVideo
            }
            val matchesYear = selectedYear == null || Formatters.yearOf(item.dateTakenMs) == selectedYear
            val matchesMonth = selectedMonthZeroBased == null ||
                Formatters.monthZeroBasedOf(item.dateTakenMs) == selectedMonthZeroBased
            val matchesDuplicates = !showDuplicatesOnly || item.id in duplicateIds
            val matchesQuery = query.isEmpty() ||
                item.displayName.contains(query, ignoreCase = true) ||
                item.locationPath.contains(query, ignoreCase = true)

            matchesFolder && matchesType && matchesYear && matchesMonth && matchesDuplicates && matchesQuery
        }

        when (sortOption) {
            GallerySortOption.NEWEST -> filtered.sortedByDescending { it.dateTakenMs }
            GallerySortOption.OLDEST -> filtered.sortedBy { it.dateTakenMs }
            GallerySortOption.HEAVIEST -> filtered.sortedWith(
                compareByDescending<MediaItemEntity> { it.sizeBytes }.thenByDescending { it.dateTakenMs }
            )
            GallerySortOption.LIGHTEST -> filtered.sortedWith(
                compareBy<MediaItemEntity> { it.sizeBytes }.thenByDescending { it.dateTakenMs }
            )
            GallerySortOption.NAME_ASC -> filtered.sortedBy { it.displayName.lowercase() }
        }
    }

    val groupByMonth = sortOption == GallerySortOption.NEWEST || sortOption == GallerySortOption.OLDEST

    val monthGroups = remember(filteredItems, sortOption) {
        if (!groupByMonth) {
            emptyList()
        } else {
            val entries = filteredItems.groupBy { Formatters.monthSortKey(it.dateTakenMs) }.entries
            val ordered = if (sortOption == GallerySortOption.OLDEST) {
                entries.sortedBy { it.key }
            } else {
                entries.sortedByDescending { it.key }
            }
            ordered.map { (monthKey, groupItems) ->
                Triple(
                    monthKey,
                    Formatters.formatMonthYearHeader(groupItems.first().dateTakenMs),
                    groupItems
                )
            }
        }
    }

    val hasActiveFilters = activeFolderId != null ||
        mediaTypeFilter != GalleryMediaTypeFilter.ALL ||
        sortOption != GallerySortOption.NEWEST ||
        selectedYear != null ||
        selectedMonthZeroBased != null ||
        showDuplicatesOnly ||
        searchQuery.isNotBlank()

    val totalSizeBytes = remember(filteredItems) { filteredItems.sumOf { it.sizeBytes } }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Pure OLED Top Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (selectionMode) "${selectedIds.size} seleccionados" else "Kuro Galería",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = when {
                                !isCloudAuthenticated -> Icons.Rounded.Smartphone
                                networkStatus.connected -> Icons.Rounded.CloudDone
                                else -> Icons.Rounded.CloudOff
                            },
                            contentDescription = null,
                            tint = when {
                                !isCloudAuthenticated -> MaterialTheme.colorScheme.primary
                                networkStatus.connected -> EmeraldKeep
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = buildString {
                                if (!isCloudAuthenticated) append("Solo local · ")
                                append("${filteredItems.size} elementos · ${Formatters.formatFileSize(totalSizeBytes)}")
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (selectionMode) {
                        IconButton(onClick = {
                            selectedIds = if (selectedIds.size == filteredItems.size) emptySet()
                            else filteredItems.map { it.id }.toSet()
                        }) {
                            Icon(Icons.Rounded.SelectAll, contentDescription = "Seleccionar todo")
                        }
                        TextButton(onClick = { selectedIds = emptySet() }) {
                            Text("Listo")
                        }
                    } else {
                        IconButton(
                            onClick = {
                                showSearchBar = !showSearchBar
                                if (!showSearchBar) searchQuery = ""
                            },
                            modifier = Modifier.testTag("gallery_search_toggle")
                        ) {
                            Icon(
                                imageVector = if (showSearchBar) Icons.Rounded.Close else Icons.Rounded.Search,
                                contentDescription = "Buscar por nombre o ruta"
                            )
                        }
                        IconButton(
                            onClick = {
                                val entries = GridDensity.entries
                                gridDensity = entries[(entries.indexOf(gridDensity) + 1) % entries.size]
                            },
                            modifier = Modifier.testTag("gallery_density_toggle")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.GridView,
                                contentDescription = "Densidad de cuadrícula (${gridDensity.label})"
                            )
                        }
                        if (isCloudAuthenticated) {
                            IconButton(
                                onClick = onSyncNow,
                                modifier = Modifier.testTag("gallery_sync_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Sync,
                                    contentDescription = "Sincronizar nube",
                                    tint = if (syncState is SyncBannerState.Syncing) MaterialTheme.colorScheme.secondary
                                    else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        IconButton(
                            onClick = { safTreeLauncher.launch(Formatters.defaultDcimInitialUri()) },
                            modifier = Modifier.testTag("add_saf_folder_button")
                        ) {
                            Icon(Icons.Rounded.FolderOpen, contentDescription = "Vincular carpeta DCIM")
                        }
                        IconButton(
                            onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                                )
                            },
                            modifier = Modifier.testTag("photo_picker_button")
                        ) {
                            Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = "Importar con Photo Picker")
                        }
                    }
                }
            }

            AnimatedVisibility(visible = showSearchBar) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Filtrar por nombre o ubicación…") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Limpiar búsqueda")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .testTag("gallery_search_input")
                )
            }

            if (isScanning || syncState is SyncBannerState.Syncing) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp),
                    color = MaterialTheme.colorScheme.primary
                )
            }

            // Strip 1: Visual Folders Panel & Custom Folder Chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = false,
                    onClick = onOpenFoldersPanel,
                    label = { Text("Panel carpetas (${folders.size})") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.FolderCopy,
                            contentDescription = "Abrir panel visual de carpetas",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    ),
                    modifier = Modifier.testTag("open_folders_panel_button")
                )

                FilterChip(
                    selected = activeFolderId == null,
                    onClick = { activeFolderId = null },
                    label = { Text("Todas (${items.size})") },
                    leadingIcon = {
                        Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        selectedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    ),
                    modifier = Modifier.testTag("folder_all_chip")
                )

                folders.forEach { folder ->
                    val isFolderActive = activeFolderId == folder.id
                    val folderColor = runCatching {
                        Color(android.graphics.Color.parseColor(folder.colorHex))
                    }.getOrDefault(EmeraldKeep)
                    FilterChip(
                        selected = isFolderActive,
                        onClick = {
                            if (isFolderActive) onManageFolder(folder)
                            else activeFolderId = folder.id
                        },
                        label = {
                            Text(
                                text = "${folder.name} (${folder.itemCount})",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = folderIconForKey(folder.iconKey),
                                contentDescription = null,
                                tint = folderColor,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        trailingIcon = if (isFolderActive) {
                            {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = "Gestionar carpeta ${folder.name}",
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        } else null,
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                            selectedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                        ),
                        modifier = Modifier.testTag("folder_chip_${folder.id}")
                    )
                }

                FilterChip(
                    selected = false,
                    onClick = onOpenCreateFolder,
                    label = { Text("Nueva") },
                    leadingIcon = {
                        Icon(
                            Icons.Rounded.CreateNewFolder,
                            contentDescription = "Crear carpeta",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                    ),
                    modifier = Modifier.testTag("create_folder_chip")
                )
            }

            // Strip 2: Priority Order & Combinable Filters (Peso, Tiempo, Año, Mes, Video, Foto)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Sort Priority Selector ("Qué ver primero")
                Box {
                    FilterChip(
                        selected = sortOption != GallerySortOption.NEWEST,
                        onClick = { showSortMenu = true },
                        label = { Text("Ver primero: ${sortOption.shortLabel}") },
                        leadingIcon = {
                            Icon(Icons.Rounded.SwapVert, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        trailingIcon = {
                            Icon(Icons.Rounded.ArrowDropDown, contentDescription = null, modifier = Modifier.size(18.dp))
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer
                        ),
                        modifier = Modifier.testTag("sort_selector_chip")
                    )
                    DropdownMenu(
                        expanded = showSortMenu,
                        onDismissRequest = { showSortMenu = false }
                    ) {
                        GallerySortOption.entries.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option.label) },
                                leadingIcon = if (sortOption == option) {
                                    { Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }
                                } else null,
                                onClick = {
                                    sortOption = option
                                    showSortMenu = false
                                },
                                modifier = Modifier.testTag("sort_option_${option.name}")
                            )
                        }
                    }
                }

                // Type Filter Chips: Todo / Foto / Video
                GalleryMediaTypeFilter.entries.forEach { typeFilter ->
                    FilterChip(
                        selected = mediaTypeFilter == typeFilter,
                        onClick = { mediaTypeFilter = typeFilter },
                        label = { Text(typeFilter.label) },
                        leadingIcon = when (typeFilter) {
                            GalleryMediaTypeFilter.PHOTOS -> {
                                { Icon(Icons.Rounded.Photo, contentDescription = null, modifier = Modifier.size(15.dp)) }
                            }
                            GalleryMediaTypeFilter.VIDEOS -> {
                                { Icon(Icons.Rounded.Videocam, contentDescription = null, modifier = Modifier.size(15.dp)) }
                            }
                            GalleryMediaTypeFilter.ALL -> null
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                            selectedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                        ),
                        modifier = Modifier.testTag("type_filter_${typeFilter.name}")
                    )
                }

                // Year Filter Dropdown
                Box {
                    FilterChip(
                        selected = selectedYear != null,
                        onClick = { showYearMenu = true },
                        label = { Text(selectedYear?.let { "Año: $it" } ?: "Año") },
                        trailingIcon = {
                            Icon(Icons.Rounded.ArrowDropDown, contentDescription = null, modifier = Modifier.size(18.dp))
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer
                        ),
                        modifier = Modifier.testTag("year_filter_chip")
                    )
                    DropdownMenu(
                        expanded = showYearMenu,
                        onDismissRequest = { showYearMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Todos los años") },
                            onClick = {
                                selectedYear = null
                                showYearMenu = false
                            },
                            modifier = Modifier.testTag("year_option_ALL")
                        )
                        availableYears.forEach { year ->
                            DropdownMenuItem(
                                text = { Text("$year") },
                                leadingIcon = if (selectedYear == year) {
                                    { Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }
                                } else null,
                                onClick = {
                                    selectedYear = year
                                    showYearMenu = false
                                },
                                modifier = Modifier.testTag("year_option_$year")
                            )
                        }
                    }
                }

                // Month Filter Dropdown
                Box {
                    FilterChip(
                        selected = selectedMonthZeroBased != null,
                        onClick = { showMonthMenu = true },
                        label = {
                            Text(selectedMonthZeroBased?.let { "Mes: ${Formatters.formatMonthName(it)}" } ?: "Mes")
                        },
                        trailingIcon = {
                            Icon(Icons.Rounded.ArrowDropDown, contentDescription = null, modifier = Modifier.size(18.dp))
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer
                        ),
                        modifier = Modifier.testTag("month_filter_chip")
                    )
                    DropdownMenu(
                        expanded = showMonthMenu,
                        onDismissRequest = { showMonthMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Todos los meses") },
                            onClick = {
                                selectedMonthZeroBased = null
                                showMonthMenu = false
                            },
                            modifier = Modifier.testTag("month_option_ALL")
                        )
                        val monthChoices = if (availableMonths.isNotEmpty()) availableMonths else (0..11).toList()
                        monthChoices.forEach { monthIdx ->
                            DropdownMenuItem(
                                text = { Text(Formatters.formatMonthName(monthIdx)) },
                                leadingIcon = if (selectedMonthZeroBased == monthIdx) {
                                    { Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }
                                } else null,
                                onClick = {
                                    selectedMonthZeroBased = monthIdx
                                    showMonthMenu = false
                                },
                                modifier = Modifier.testTag("month_option_$monthIdx")
                            )
                        }
                    }
                }

                FilterChip(
                    selected = showDuplicatesOnly,
                    onClick = { showDuplicatesOnly = !showDuplicatesOnly },
                    label = { Text("Duplicados (${duplicateIds.size})") },
                    leadingIcon = {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer
                    ),
                    modifier = Modifier.testTag("duplicates_filter_chip")
                )

                if (hasActiveFilters) {
                    FilterChip(
                        selected = false,
                        onClick = {
                            activeFolderId = null
                            mediaTypeFilter = GalleryMediaTypeFilter.ALL
                            sortOption = GallerySortOption.NEWEST
                            selectedYear = null
                            selectedMonthZeroBased = null
                            showDuplicatesOnly = false
                            searchQuery = ""
                        },
                        label = { Text("Restablecer") },
                        leadingIcon = {
                            Icon(Icons.Rounded.FilterAltOff, contentDescription = null, modifier = Modifier.size(15.dp))
                        },
                        modifier = Modifier.testTag("clear_filters_chip")
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Adaptive Grid or Empty Onboarding
            if (filteredItems.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(24.dp))
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.img_vault_hero_banner),
                                contentDescription = "Bóveda vacía",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(136.dp)
                                    .clip(RoundedCornerShape(16.dp))
                            )
                            Text(
                                text = if (items.isEmpty()) "Conecta tu biblioteca local" else "Sin resultados con estos filtros",
                                style = MaterialTheme.typography.titleLarge
                            )
                            Text(
                                text = if (items.isEmpty()) {
                                    "Concede acceso directo a DCIM (excluyendo Android/data y juegos automáticamente) o importa con Android Photo Picker."
                                } else {
                                    "Prueba cambiando los filtros de Año, Mes o Tipo, o restablece todos los filtros."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (hasActiveFilters && items.isNotEmpty()) {
                                Button(
                                    onClick = {
                                        activeFolderId = null
                                        mediaTypeFilter = GalleryMediaTypeFilter.ALL
                                        sortOption = GallerySortOption.NEWEST
                                        selectedYear = null
                                        selectedMonthZeroBased = null
                                        showDuplicatesOnly = false
                                        searchQuery = ""
                                    },
                                    modifier = Modifier.fillMaxWidth().height(48.dp)
                                ) {
                                    Text("Ver toda la galería")
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Button(
                                        onClick = { safTreeLauncher.launch(Formatters.defaultDcimInitialUri()) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("empty_saf_button")
                                    ) {
                                        Icon(Icons.Rounded.Folder, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Carpeta DCIM")
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            photoPickerLauncher.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                                            )
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("empty_picker_button")
                                    ) {
                                        Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Photo Picker")
                                    }
                                }
                            }
                            val activeCustomFolder = folders.firstOrNull { it.id == activeFolderId }
                            if (activeCustomFolder != null) {
                                TextButton(onClick = { onManageFolder(activeCustomFolder) }) {
                                    Text("Gestionar o eliminar carpeta", color = CoralDelete)
                                }
                            }
                        }
                    }
                }
            } else {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val horizontalPad = when {
                        maxWidth >= 840.dp -> 20.dp
                        maxWidth >= 600.dp -> 16.dp
                        else -> 12.dp
                    }
                    val gridSpacing = when {
                        maxWidth >= 840.dp -> 12.dp
                        gridDensity == GridDensity.COMPACT -> 6.dp
                        else -> 8.dp
                    }
                    val computedColumns = ((maxWidth - horizontalPad * 2) / gridDensity.minCellDp)
                        .toInt()
                        .coerceIn(2, 7)

                    LazyVerticalGrid(
                        columns = GridCells.Fixed(computedColumns),
                        contentPadding = PaddingValues(
                            start = horizontalPad,
                            end = horizontalPad,
                            top = 10.dp,
                            bottom = 96.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(gridSpacing),
                        horizontalArrangement = Arrangement.spacedBy(gridSpacing),
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("adaptive_gallery_grid")
                    ) {
                        if (groupByMonth) {
                            monthGroups.forEach { (monthKey, monthTitle, monthItems) ->
                                item(
                                    key = "month_hdr_$monthKey",
                                    span = { GridItemSpan(maxLineSpan) },
                                    contentType = "month_header"
                                ) {
                                    val monthBytes = remember(monthItems) { monthItems.sumOf { it.sizeBytes } }
                                    val monthItemIds = remember(monthItems) { monthItems.map { it.id }.toSet() }
                                    val allMonthSelected = monthItemIds.isNotEmpty() && monthItemIds.all { it in selectedIds }

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 10.dp, bottom = 4.dp)
                                            .testTag("month_header_$monthKey"),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.CalendarMonth,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Column {
                                                Text(
                                                    text = monthTitle,
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onBackground,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "${monthItems.size} · ${Formatters.formatFileSize(monthBytes)}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                        TextButton(
                                            onClick = {
                                                selectedIds = if (allMonthSelected) {
                                                    selectedIds - monthItemIds
                                                } else {
                                                    selectedIds + monthItemIds
                                                }
                                            },
                                            modifier = Modifier.testTag("select_month_$monthKey")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.CheckCircle,
                                                contentDescription = if (allMonthSelected) "Deseleccionar $monthTitle" else "Seleccionar $monthTitle",
                                                tint = if (allMonthSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(Modifier.width(4.dp))
                                            Text(
                                                text = if (allMonthSelected) "Mes marcado" else "Seleccionar mes",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = if (allMonthSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }

                                items(
                                    items = monthItems,
                                    key = { it.id },
                                    contentType = { if (it.isVideo) "video" else "photo" }
                                ) { item ->
                                    GalleryMediaTile(
                                        item = item,
                                        gridDensity = gridDensity,
                                        performanceMode = performanceMode,
                                        isSelected = item.id in selectedIds,
                                        selectionMode = selectionMode,
                                        onMetricRecorded = onMetricRecorded,
                                        onToggleSelect = {
                                            selectedIds = if (item.id in selectedIds) selectedIds - item.id
                                            else selectedIds + item.id
                                        },
                                        onOpenViewer = { onOpenViewer(item) }
                                    )
                                }
                            }
                        } else {
                            item(
                                key = "sort_priority_banner",
                                span = { GridItemSpan(maxLineSpan) },
                                contentType = "priority_banner"
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 6.dp, bottom = 2.dp)
                                        .testTag("sort_priority_banner"),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = sortOption.label,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "${filteredItems.size} elem. · ${Formatters.formatFileSize(totalSizeBytes)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            items(
                                items = filteredItems,
                                key = { it.id },
                                contentType = { if (it.isVideo) "video" else "photo" }
                            ) { item ->
                                GalleryMediaTile(
                                    item = item,
                                    gridDensity = gridDensity,
                                    performanceMode = performanceMode,
                                    isSelected = item.id in selectedIds,
                                    selectionMode = selectionMode,
                                    onMetricRecorded = onMetricRecorded,
                                    onToggleSelect = {
                                        selectedIds = if (item.id in selectedIds) selectedIds - item.id
                                        else selectedIds + item.id
                                    },
                                    onOpenViewer = { onOpenViewer(item) }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Bottom Slider Launch Button
        AnimatedVisibility(
            visible = !selectionMode && items.isNotEmpty(),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = 16.dp)
        ) {
            ExtendedFloatingActionButton(
                onClick = onOpenSwipeTab,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = RoundedCornerShape(18.dp),
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.SwipeRight,
                        contentDescription = "Abrir modo slider"
                    )
                },
                text = {
                    Text(
                        text = if (pendingSwipeCount > 0) "Slider ($pendingSwipeCount)" else "Modo Slider",
                        fontWeight = FontWeight.Bold
                    )
                },
                modifier = Modifier.testTag("open_slider_button")
            )
        }

        // Multi-select Floating Bar
        AnimatedVisibility(
            visible = selectionMode,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(16.dp)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(20.dp),
                shadowElevation = 8.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(20.dp))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = {
                            onOpenAssignFolders(selectedIds)
                            selectedIds = emptySet()
                        },
                        modifier = Modifier.testTag("batch_assign_folders_button")
                    ) {
                        Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, tint = EmeraldKeep)
                        Spacer(Modifier.width(6.dp))
                        Text("Carpetas", fontWeight = FontWeight.SemiBold)
                    }
                    val currentFolderId = activeFolderId
                    if (currentFolderId != null) {
                        TextButton(
                            onClick = {
                                onRemoveFromFolder(selectedIds, currentFolderId)
                                selectedIds = emptySet()
                            },
                            modifier = Modifier.testTag("batch_remove_from_folder_button")
                        ) {
                            Icon(Icons.Rounded.FolderOff, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(6.dp))
                            Text("Quitar")
                        }
                    }
                    TextButton(
                        onClick = {
                            selectedIds = emptySet()
                            onOpenSwipeTab()
                        }
                    ) {
                        Icon(Icons.Rounded.SwipeRight, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                        Spacer(Modifier.width(6.dp))
                        Text("Swipe")
                    }
                    TextButton(
                        onClick = {
                            onMoveSelectedToTrash(selectedIds)
                            selectedIds = emptySet()
                        },
                        modifier = Modifier.testTag("batch_trash_button")
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = CoralDelete)
                        Spacer(Modifier.width(6.dp))
                        Text("Papelera", color = CoralDelete)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GalleryMediaTile(
    item: MediaItemEntity,
    gridDensity: GridDensity,
    performanceMode: PerformanceMode,
    isSelected: Boolean,
    selectionMode: Boolean,
    onMetricRecorded: (Long, Boolean) -> Unit,
    onToggleSelect: () -> Unit,
    onOpenViewer: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("media_card_${item.id}"),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        KuroMediaThumbnail(
            item = item,
            performanceMode = performanceMode,
            selected = isSelected,
            selectionMode = selectionMode,
            onMetricRecorded = onMetricRecorded,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .combinedClickable(
                    onClick = {
                        if (selectionMode) onToggleSelect() else onOpenViewer()
                    },
                    onLongClick = onToggleSelect
                )
        )
        if (gridDensity != GridDensity.COMPACT) {
            Text(
                text = item.displayName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = item.locationPath,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
