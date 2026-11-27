package com.example.ui.viewmodel

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import com.example.core.sync.NetworkStatus
import com.example.core.sync.NetworkSyncObserver
import com.example.core.util.Formatters
import com.example.data.local.CustomFolderDao
import com.example.data.local.CustomFolderEntity
import com.example.data.local.KuroDatabase
import com.example.data.local.MediaItemDao
import com.example.data.local.MediaItemEntity
import com.example.data.local.MediaStatus
import com.example.data.local.TransferHistoryDao
import com.example.data.local.TransferHistoryEntity
import com.example.data.local.WeeklyMetricDao
import com.example.data.local.WeeklyMetricEntity
import com.example.data.media.LocalMediaScanner
import com.example.data.preferences.PerformanceMode
import com.example.data.preferences.UserPreferencesStore
import com.example.data.preferences.UserSettings
import com.example.data.remote.FirestoreSyncRepository
import com.example.data.remote.GooglePhotosCloudItem
import com.example.data.remote.GooglePhotosPickerClient
import com.example.data.remote.GooglePhotosSession
import com.example.data.remote.GooglePhotosTokenManager
import com.example.data.remote.GooglePhotosUnauthorizedException
import com.example.data.remote.PhotosTokenState
import com.example.ui.theme.ThemeMode
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

sealed interface SyncBannerState {
    data object Idle : SyncBannerState
    data object Syncing : SyncBannerState
    data class Success(val message: String) : SyncBannerState
    data class Error(val message: String, val trace: String) : SyncBannerState
}

data class SwipeUndoSnapshot(
    val itemId: String,
    val previousStatus: String
)

data class ErrorInspectorPayload(
    val title: String,
    val trace: String
)

class KuroGalleryViewModel(
    initialCloudUserId: String?,
    private val mediaDao: MediaItemDao,
    private val folderDao: CustomFolderDao,
    private val transferDao: TransferHistoryDao,
    private val metricDao: WeeklyMetricDao,
    private val prefsStore: UserPreferencesStore,
    private val scanner: LocalMediaScanner,
    private val firestoreRepo: FirestoreSyncRepository,
    private val gpClient: GooglePhotosPickerClient,
    private val networkObserver: NetworkSyncObserver,
    private val tokenManager: GooglePhotosTokenManager = GooglePhotosTokenManager(prefsStore)
) : ViewModel() {

    private val _cloudUserId = MutableStateFlow(initialCloudUserId)
    val isCloudAuthenticated: StateFlow<Boolean> = _cloudUserId
        .map { !it.isNullOrBlank() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, !initialCloudUserId.isNullOrBlank())

    val galleryItems: StateFlow<List<MediaItemEntity>> = mediaDao.observeActiveGallery()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val swipeDeck: StateFlow<List<MediaItemEntity>> = mediaDao.observePendingSwipeDeck()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val trashedItems: StateFlow<List<MediaItemEntity>> = mediaDao.observeTrashedItems()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val folders: StateFlow<List<CustomFolderEntity>> = folderDao.observeFolders()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val transferHistory: StateFlow<List<TransferHistoryEntity>> = transferDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val weeklyMetrics: StateFlow<List<WeeklyMetricEntity>> = metricDao.observeWeek(Formatters.currentWeekId())
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val loadedSettings: StateFlow<UserSettings?> = prefsStore.settingsFlow
        .map<UserSettings, UserSettings?> { it }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val settings: StateFlow<UserSettings> = prefsStore.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSettings())

    val networkStatus: StateFlow<NetworkStatus> = networkObserver.networkFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), networkObserver.currentStatus())

    private val _syncState = MutableStateFlow<SyncBannerState>(SyncBannerState.Idle)
    val syncState: StateFlow<SyncBannerState> = _syncState.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _statusToast = MutableStateFlow<String?>(null)
    val statusToast: StateFlow<String?> = _statusToast.asStateFlow()

    private val _lastUndo = MutableStateFlow<SwipeUndoSnapshot?>(null)
    val lastUndo: StateFlow<SwipeUndoSnapshot?> = _lastUndo.asStateFlow()

    private val _gpSession = MutableStateFlow<GooglePhotosSession?>(null)
    val gpSession: StateFlow<GooglePhotosSession?> = _gpSession.asStateFlow()

    private val _gpCloudItems = MutableStateFlow<List<GooglePhotosCloudItem>>(emptyList())
    val gpCloudItems: StateFlow<List<GooglePhotosCloudItem>> = _gpCloudItems.asStateFlow()

    private val _gpBusy = MutableStateFlow(false)
    val gpBusy: StateFlow<Boolean> = _gpBusy.asStateFlow()

    val gpTokenState: StateFlow<PhotosTokenState> = settings
        .map { tokenManager.evaluateState(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), PhotosTokenState.Unconfigured)

    val gpActiveToken: StateFlow<String?> = settings
        .map { tokenManager.decryptTokenIfValid(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val isManualPhotosMode: StateFlow<Boolean> = settings
        .map { it.manualPhotosModeEnabled }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    private val _errorInspector = MutableStateFlow<ErrorInspectorPayload?>(null)
    val errorInspector: StateFlow<ErrorInspectorPayload?> = _errorInspector.asStateFlow()

    private var pollJob: Job? = null
    private var remoteFoldersJob: Job? = null

    init {
        viewModelScope.launch {
            val savedTrees = prefsStore.settingsFlow.first().savedTreeUris
            if (savedTrees.isNotEmpty()) {
                rescanAllSafFolders(savedTrees)
            }
        }
        onAuthStateChanged(initialCloudUserId)
        observeNetworkAutoSync()
    }

    fun onAuthStateChanged(uid: String?) {
        val cleanUid = uid?.takeIf { it.isNotBlank() }
        if (_cloudUserId.value == cleanUid && (cleanUid == null || remoteFoldersJob?.isActive == true)) {
            return
        }
        _cloudUserId.value = cleanUid
        remoteFoldersJob?.cancel()
        remoteFoldersJob = null

        if (cleanUid == null) {
            _syncState.value = SyncBannerState.Idle
            _gpSession.value = null
            _gpCloudItems.value = emptyList()
            pollJob?.cancel()
            return
        }

        viewModelScope.launch {
            prefsStore.setLocalOnlyMode(false)
            val displayName = runCatching { Firebase.auth.currentUser?.displayName }.getOrNull() ?: "Usuario"
            firestoreRepo.ensureUserProfile(displayName)
            firestoreRepo.pullRemoteFoldersIntoRoom(cleanUid)
            triggerBackgroundSyncIfOnline()
        }

        remoteFoldersJob = viewModelScope.launch {
            firestoreRepo.observeRemoteFolders(cleanUid)
                .catch { error ->
                    if (error is CancellationException) throw error
                    Log.w("KuroVM", "Remote folders observer error: ${error.message}")
                }
                .collect {
                    firestoreRepo.pullRemoteFoldersIntoRoom(cleanUid)
                }
        }
    }

    fun setLocalOnlyMode(enabled: Boolean) {
        viewModelScope.launch {
            prefsStore.setLocalOnlyMode(enabled)
        }
    }

    fun markMediaAccessPrompted() {
        viewModelScope.launch {
            prefsStore.setHasPromptedMediaAccess(true)
        }
    }

    fun markSliderIntroSeen() {
        viewModelScope.launch {
            prefsStore.setHasSeenSliderIntro(true)
        }
    }

    private fun observeNetworkAutoSync() {
        viewModelScope.launch {
            combine(networkStatus, settings, _cloudUserId) { net, pref, uid ->
                Triple(net, pref, uid)
            }
                .distinctUntilChanged()
                .collect { (net, pref, uid) ->
                    if (uid.isNullOrBlank()) return@collect
                    val canAutoSync = net.connected && (!pref.autoSyncWifiOnly || net.unmeteredWifi)
                    if (canAutoSync) {
                        val hasPending = folderDao.getUnsyncedFolders().isNotEmpty() ||
                            mediaDao.getUnsyncedItems().isNotEmpty() ||
                            transferDao.getUnsyncedTransfers().isNotEmpty()
                        if (hasPending) {
                            syncNow(notifyUser = true)
                        }
                    }
                }
        }
    }

    fun clearStatusToast() {
        _statusToast.value = null
    }

    fun showErrorInspector(title: String, trace: String) {
        _errorInspector.value = ErrorInspectorPayload(title, trace)
    }

    fun dismissErrorInspector() {
        _errorInspector.value = null
    }

    fun importFromSafTree(treeUri: Uri) {
        viewModelScope.launch {
            _isScanning.value = true
            try {
                prefsStore.setHasPromptedMediaAccess(true)
                prefsStore.addTreeUri(treeUri.toString())
                val count = scanner.scanSafTree(treeUri)
                _statusToast.value = if (count > 0) {
                    "$count archivo(s) indexados (excluyendo Android/data y juegos)."
                } else {
                    "Carpeta vinculada. No se encontraron fotos/videos nuevos."
                }
                recalculateFolderCounts()
            } catch (e: Exception) {
                val trace = Formatters.buildDiagnosticLog("Error al escanear carpeta SAF", e.stackTraceToString())
                showErrorInspector("Error de escaneo SAF", trace)
            } finally {
                _isScanning.value = false
            }
        }
    }

    fun rescanAllSafFolders(uris: Set<String> = settings.value.savedTreeUris) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _isScanning.value = true
            var total = 0
            for (u in uris) {
                runCatching { total += scanner.scanSafTree(Uri.parse(u)) }
            }
            recalculateFolderCounts()
            _isScanning.value = false
            if (total > 0) _statusToast.value = "Biblioteca actualizada: $total archivos."
        }
    }

    fun importFromPhotoPicker(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _isScanning.value = true
            try {
                prefsStore.setHasPromptedMediaAccess(true)
                val count = scanner.importPickerUris(uris)
                if (count > 0) {
                    transferDao.upsert(
                        TransferHistoryEntity(
                            id = "local_${System.currentTimeMillis()}",
                            fileName = "$count archivo(s) locales",
                            source = com.example.data.local.TransferSource.LOCAL_PICKER.name,
                            status = com.example.data.local.TransferStatus.COMPLETED.name,
                            originalBytes = 0L,
                            compressionDetected = false,
                            metadataPreserved = true,
                            synced = false
                        )
                    )
                }
                recalculateFolderCounts()
                _statusToast.value = "$count elemento(s) importados en calidad original."
                refreshCloudDuplicateFlags()
            } catch (e: Exception) {
                val trace = Formatters.buildDiagnosticLog("Error al importar desde Photo Picker", e.stackTraceToString())
                showErrorInspector("Error de importación", trace)
            } finally {
                _isScanning.value = false
            }
        }
    }

    fun createFolder(name: String, colorHex: String, iconKey: String) {
        val clean = name.trim()
        if (clean.isBlank()) return
        viewModelScope.launch {
            val id = "fld_${UUID.randomUUID().toString().take(12)}"
            folderDao.upsert(
                CustomFolderEntity(
                    id = id,
                    name = clean,
                    colorHex = colorHex,
                    iconKey = iconKey,
                    itemCount = 0,
                    encrypted = settings.value.encryptionEnabled,
                    synced = false
                )
            )
            _statusToast.value = "Carpeta \"$clean\" creada."
            triggerBackgroundSyncIfOnline()
        }
    }

    fun renameFolder(folderId: String, newName: String) {
        val clean = newName.trim()
        if (clean.isBlank()) return
        viewModelScope.launch {
            val current = folderDao.getById(folderId) ?: return@launch
            folderDao.upsert(
                current.copy(
                    name = clean,
                    synced = false,
                    updatedAtMs = System.currentTimeMillis()
                )
            )
            _statusToast.value = "Carpeta renombrada a \"$clean\"."
            triggerBackgroundSyncIfOnline()
        }
    }

    fun updateFolderDetails(
        folderId: String,
        newName: String,
        newColorHex: String,
        newIconKey: String
    ) {
        val clean = newName.trim()
        if (clean.isBlank()) return
        viewModelScope.launch {
            val current = folderDao.getById(folderId) ?: return@launch
            folderDao.upsert(
                current.copy(
                    name = clean,
                    colorHex = newColorHex,
                    iconKey = newIconKey,
                    synced = false,
                    updatedAtMs = System.currentTimeMillis()
                )
            )
            _statusToast.value = "Carpeta \"$clean\" actualizada."
            triggerBackgroundSyncIfOnline()
        }
    }

    fun deleteFolder(folderId: String, alsoTrashPhotos: Boolean = false) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val all = mediaDao.getAllNonDeleted()
            val itemsInFolder = all.filter { folderId in it.folderIds() }

            if (alsoTrashPhotos && itemsInFolder.isNotEmpty()) {
                var freedBytes = 0L
                val updated = itemsInFolder.map { item ->
                    freedBytes += item.sizeBytes
                    item.copy(
                        folderIdsCsv = item.folderIds().filterNot { it == folderId }.joinToString(","),
                        status = MediaStatus.TRASHED.name,
                        trashedAtMs = now,
                        synced = false,
                        updatedAtMs = now
                    )
                }
                mediaDao.upsertAll(updated)
                incrementTodayMetric(deletedDelta = updated.size, bytesFreedDelta = freedBytes)
            } else {
                val updated = itemsInFolder.map { item ->
                    item.copy(
                        folderIdsCsv = item.folderIds().filterNot { it == folderId }.joinToString(","),
                        synced = false,
                        updatedAtMs = now
                    )
                }
                if (updated.isNotEmpty()) mediaDao.upsertAll(updated)
            }

            folderDao.deleteById(folderId)
            if (!_cloudUserId.value.isNullOrBlank()) {
                firestoreRepo.deleteRemoteFolder(folderId)
            }
            recalculateFolderCounts()
            _statusToast.value = if (alsoTrashPhotos && itemsInFolder.isNotEmpty()) {
                "Carpeta eliminada y ${itemsInFolder.size} archivo(s) enviados a Papelera."
            } else {
                "Carpeta eliminada (fotos conservadas en galería)."
            }
            triggerBackgroundSyncIfOnline()
        }
    }

    fun assignItemsToFolders(itemIds: Set<String>, folderIds: Set<String>) {
        if (itemIds.isEmpty() || folderIds.isEmpty()) return
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            for (id in itemIds) {
                val item = mediaDao.getById(id) ?: continue
                val merged = (item.folderIds() + folderIds).distinct().take(30)
                mediaDao.updateFolderIds(id, merged.joinToString(","), now)
            }
            recalculateFolderCounts()
            _statusToast.value = "${itemIds.size} archivo(s) guardados en ${folderIds.size} carpeta(s)."
            triggerBackgroundSyncIfOnline()
        }
    }

    fun removeItemsFromFolder(itemIds: Set<String>, folderId: String) {
        if (itemIds.isEmpty() || folderId.isBlank()) return
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            var removedCount = 0
            for (id in itemIds) {
                val item = mediaDao.getById(id) ?: continue
                val existing = item.folderIds()
                if (folderId in existing) {
                    val remaining = existing.filterNot { it == folderId }.joinToString(",")
                    mediaDao.updateFolderIds(id, remaining, now)
                    removedCount++
                }
            }
            recalculateFolderCounts()
            if (removedCount > 0) {
                _statusToast.value = "$removedCount elemento(s) quitados de la carpeta."
                triggerBackgroundSyncIfOnline()
            }
        }
    }

    private suspend fun recalculateFolderCounts() {
        val all = mediaDao.getAllNonDeleted().filter {
            it.status == MediaStatus.ACTIVE.name || it.status == MediaStatus.KEPT.name
        }
        val knownFolders = folderDao.getAllFoldersSync()
        val updated = knownFolders.mapNotNull { folder ->
            val count = all.count { folder.id in it.folderIds() }
            if (count != folder.itemCount) folder.copy(itemCount = count, synced = false) else null
        }
        if (updated.isNotEmpty()) folderDao.upsertAll(updated)
    }

    fun swipeKeep(item: MediaItemEntity) {
        viewModelScope.launch {
            _lastUndo.value = SwipeUndoSnapshot(item.id, item.status)
            mediaDao.updateStatusBatch(
                ids = listOf(item.id),
                status = MediaStatus.KEPT.name,
                trashedAtMs = 0L,
                updatedAtMs = System.currentTimeMillis()
            )
            incrementTodayMetric(keptDelta = 1)
            triggerBackgroundSyncIfOnline()
        }
    }

    fun swipeTrash(item: MediaItemEntity) {
        viewModelScope.launch {
            _lastUndo.value = SwipeUndoSnapshot(item.id, item.status)
            mediaDao.updateStatusBatch(
                ids = listOf(item.id),
                status = MediaStatus.TRASHED.name,
                trashedAtMs = System.currentTimeMillis(),
                updatedAtMs = System.currentTimeMillis()
            )
            incrementTodayMetric(deletedDelta = 1, bytesFreedDelta = item.sizeBytes)
            triggerBackgroundSyncIfOnline()
        }
    }

    fun resetGalleryToSwipeDeck() {
        viewModelScope.launch {
            val keptIds = galleryItems.value
                .filter { it.status == MediaStatus.KEPT.name }
                .map { it.id }
            if (keptIds.isNotEmpty()) {
                mediaDao.updateStatusBatch(
                    ids = keptIds,
                    status = MediaStatus.ACTIVE.name,
                    trashedAtMs = 0L,
                    updatedAtMs = System.currentTimeMillis()
                )
                _statusToast.value = "${keptIds.size} elemento(s) cargados para revisar en Slider."
            }
        }
    }

    fun moveSelectedToTrash(ids: Set<String>) {
        if (ids.isEmpty()) return
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            var freed = 0L
            for (id in ids) {
                mediaDao.getById(id)?.let { freed += it.sizeBytes }
            }
            mediaDao.updateStatusBatch(ids.toList(), MediaStatus.TRASHED.name, now, now)
            incrementTodayMetric(deletedDelta = ids.size, bytesFreedDelta = freed)
            recalculateFolderCounts()
            _statusToast.value = "${ids.size} elemento(s) movidos a la papelera."
            triggerBackgroundSyncIfOnline()
        }
    }

    fun undoLastSwipe() {
        val snap = _lastUndo.value ?: return
        viewModelScope.launch {
            mediaDao.updateStatusBatch(
                ids = listOf(snap.itemId),
                status = snap.previousStatus,
                trashedAtMs = 0L,
                updatedAtMs = System.currentTimeMillis()
            )
            recalculateFolderCounts()
            _lastUndo.value = null
            _statusToast.value = "Acción deshecha."
        }
    }

    fun restoreFromTrash(ids: Set<String>) {
        if (ids.isEmpty()) return
        viewModelScope.launch {
            mediaDao.updateStatusBatch(
                ids = ids.toList(),
                status = MediaStatus.ACTIVE.name,
                trashedAtMs = 0L,
                updatedAtMs = System.currentTimeMillis()
            )
            recalculateFolderCounts()
            _statusToast.value = "${ids.size} elemento(s) restaurados."
            triggerBackgroundSyncIfOnline()
        }
    }

    fun permanentlyDeleteFromTrash(ids: Set<String>) {
        if (ids.isEmpty()) return
        viewModelScope.launch {
            var physicalDeleted = 0
            for (id in ids) {
                val item = mediaDao.getById(id) ?: continue
                if (scanner.deletePhysicalDocument(item.uri)) {
                    physicalDeleted++
                }
            }
            mediaDao.deleteByIds(ids.toList())
            recalculateFolderCounts()
            _statusToast.value = if (physicalDeleted > 0) {
                "${ids.size} eliminados ($physicalDeleted archivos físicos liberados)."
            } else {
                "${ids.size} elemento(s) eliminados de la papelera."
            }
            triggerBackgroundSyncIfOnline()
        }
    }

    fun recordThumbnailMetric(loadMs: Long, cacheHit: Boolean) {
        viewModelScope.launch {
            val weekId = Formatters.currentWeekId()
            val day = Formatters.currentDayOfWeekIndexMonStart()
            val key = "${weekId}_$day"
            val current = metricDao.getByKey(key) ?: WeeklyMetricEntity(key, weekId, day)
            metricDao.upsert(
                current.copy(
                    thumbLoadTotalMs = current.thumbLoadTotalMs + loadMs.coerceIn(1L, 3000L),
                    thumbLoadSamples = current.thumbLoadSamples + 1,
                    cacheHits = current.cacheHits + if (cacheHit) 1 else 0,
                    cacheMisses = current.cacheMisses + if (cacheHit) 0 else 1
                )
            )
        }
    }

    private suspend fun incrementTodayMetric(
        keptDelta: Int = 0,
        deletedDelta: Int = 0,
        bytesFreedDelta: Long = 0L,
        syncSuccessDelta: Int = 0,
        syncFailDelta: Int = 0
    ) {
        val weekId = Formatters.currentWeekId()
        val day = Formatters.currentDayOfWeekIndexMonStart()
        val key = "${weekId}_$day"
        val current = metricDao.getByKey(key) ?: WeeklyMetricEntity(key, weekId, day)
        metricDao.upsert(
            current.copy(
                keptCount = current.keptCount + keptDelta,
                deletedCount = current.deletedCount + deletedDelta,
                bytesFreed = current.bytesFreed + bytesFreedDelta,
                syncSuccessCount = current.syncSuccessCount + syncSuccessDelta,
                syncFailureCount = current.syncFailureCount + syncFailDelta
            )
        )
    }

    fun syncNow(notifyUser: Boolean = true) {
        if (_cloudUserId.value.isNullOrBlank()) {
            if (notifyUser) {
                _statusToast.value = "Modo solo local activo. Conecta una cuenta Google para respaldar en la nube."
            }
            return
        }
        viewModelScope.launch {
            if (!networkObserver.currentStatus().connected) {
                _syncState.value = SyncBannerState.Idle
                _statusToast.value = "Sin conexión: cambios guardados offline para sincronizar automáticamente."
                return@launch
            }
            _syncState.value = SyncBannerState.Syncing
            val result = firestoreRepo.syncPendingLocalChanges(notifyUser = notifyUser)
            result.onSuccess { count ->
                incrementTodayMetric(syncSuccessDelta = 1)
                _syncState.value = SyncBannerState.Success("Sincronizado ($count)")
            }.onFailure { err ->
                incrementTodayMetric(syncFailDelta = 1)
                val trace = Formatters.buildDiagnosticLog("Fallo de sincronización", err.stackTraceToString())
                _syncState.value = SyncBannerState.Error(err.localizedMessage ?: "Error de nube", trace)
            }
        }
    }

    private fun triggerBackgroundSyncIfOnline() {
        if (_cloudUserId.value.isNullOrBlank()) return
        val net = networkObserver.currentStatus()
        val pref = settings.value
        if (net.connected && (!pref.autoSyncWifiOnly || net.unmeteredWifi)) {
            syncNow(notifyUser = false)
        }
    }

    suspend fun validateAndSaveManualGpToken(rawToken: String): Result<Unit> {
        val result = tokenManager.validateAndSaveManualToken(rawToken)
        return result.map {
            _statusToast.value = "Token de Google Fotos validado y cifrado localmente."
        }
    }

    suspend fun saveDirectOAuthGpToken(rawToken: String, accountHint: String = ""): Result<Unit> {
        val result = tokenManager.saveDirectOAuthToken(rawToken, accountHint)
        result.onSuccess {
            _statusToast.value = "Google Fotos conectado en modo directo (Plan B)."
        }
        return result
    }

    fun disconnectManualGpToken() {
        viewModelScope.launch {
            pollJob?.cancel()
            pollJob = null
            _gpSession.value = null
            _gpCloudItems.value = emptyList()
            tokenManager.disconnectToken()
            _statusToast.value = "Sesión manual de Google Fotos desconectada."
        }
    }

    fun startGooglePhotosPickerSession(
        accessToken: String,
        onPickerUriReady: (String) -> Unit
    ) {
        viewModelScope.launch {
            val resolvedToken = accessToken.takeIf { it.isNotBlank() } ?: tokenManager.getUsableAccessToken()
            if (resolvedToken.isNullOrBlank()) {
                _statusToast.value = "Conecta una cuenta Google o renueva tu token de Google Fotos."
                return@launch
            }
            _gpBusy.value = true
            val res = gpClient.createPickerSession(resolvedToken)
            _gpBusy.value = false
            res.onSuccess { session ->
                _gpSession.value = session
                onPickerUriReady(session.pickerUri)
                startPollingSession(resolvedToken, session.id)
            }.onFailure { err ->
                if (err is GooglePhotosUnauthorizedException) {
                    tokenManager.handleUnauthorizedHttp401()
                    _gpSession.value = null
                    _statusToast.value = "Tu token de Google Fotos expiró. Renuévalo para continuar."
                } else {
                    val trace = Formatters.buildDiagnosticLog(
                        "Error al iniciar sesión en Google Photos Picker API",
                        err.stackTraceToString()
                    )
                    showErrorInspector("Error Google Fotos", trace)
                }
            }
        }
    }

    fun startPollingSession(accessToken: String, sessionId: String) {
        pollJob?.cancel()
        pollJob = viewModelScope.launch {
            val resolvedToken = accessToken.takeIf { it.isNotBlank() } ?: tokenManager.getUsableAccessToken()
            if (resolvedToken.isNullOrBlank()) {
                _statusToast.value = "Token expirado. Renuévalo para consultar tu selección."
                return@launch
            }
            repeat(24) {
                val res = gpClient.pollSessionAndListItems(resolvedToken, sessionId)
                res.onSuccess { (ready, items) ->
                    if (ready) {
                        _gpCloudItems.value = items
                        _statusToast.value = "${items.size} elemento(s) obtenidos de Google Fotos."
                        return@launch
                    }
                }.onFailure { err ->
                    if (err is GooglePhotosUnauthorizedException) {
                        tokenManager.handleUnauthorizedHttp401()
                        _gpSession.value = null
                        _statusToast.value = "Token de Google Fotos expirado (HTTP 401). Renuévalo en Nube."
                    } else {
                        val trace = Formatters.buildDiagnosticLog("Error consultando Google Fotos", err.stackTraceToString())
                        showErrorInspector("Error Google Fotos", trace)
                    }
                    return@launch
                }
                delay(2500L)
            }
        }
    }

    fun refreshCloudDuplicateFlags() {
        viewModelScope.launch {
            val current = _gpCloudItems.value
            if (current.isEmpty()) return@launch
            val local = mediaDao.getAllNonDeleted()
            _gpCloudItems.value = current.map { item ->
                val match = local.firstOrNull {
                    it.sha256Signature == item.signature ||
                        (it.displayName.equals(item.fileName, ignoreCase = true) &&
                            (item.estimatedBytes <= 0L || kotlin.math.abs(it.sizeBytes - item.estimatedBytes) < 1024L))
                }
                item.copy(alreadyOnDevice = match != null, localUri = match?.uri)
            }
        }
    }

    fun downloadSelectedFromGooglePhotos(accessToken: String, items: List<GooglePhotosCloudItem>) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            val resolvedToken = accessToken.takeIf { it.isNotBlank() } ?: tokenManager.getUsableAccessToken()
            if (resolvedToken.isNullOrBlank()) {
                _statusToast.value = "Tu token de Google Fotos expiró. Renuévalo antes de descargar."
                return@launch
            }
            var unauthorizedTriggered = false
            _gpBusy.value = true
            val (ok, fail) = gpClient.downloadOriginalBatch(
                accessToken = resolvedToken,
                items = items,
                onUnauthorized = {
                    unauthorizedTriggered = true
                    tokenManager.handleUnauthorizedHttp401()
                }
            )
            _gpBusy.value = false
            refreshCloudDuplicateFlags()
            if (unauthorizedTriggered) {
                _gpSession.value = null
                _statusToast.value = "Token expirado durante la descarga. Renuévalo en la pestaña Nube."
            } else {
                _statusToast.value = "Descarga original: $ok completados, $fail fallidos."
            }
            triggerBackgroundSyncIfOnline()
        }
    }

    fun deleteTransferHistoryRecord(record: TransferHistoryEntity, deleteLocalFileAlso: Boolean) {
        viewModelScope.launch {
            if (deleteLocalFileAlso && record.localUri.isNotBlank()) {
                scanner.deletePhysicalDocument(record.localUri)
                val matched = mediaDao.getAllNonDeleted().firstOrNull { it.uri == record.localUri }
                if (matched != null) mediaDao.deleteByIds(listOf(matched.id))
            }
            transferDao.deleteById(record.id)
            _statusToast.value = "Registro eliminado del historial."
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { prefsStore.setThemeMode(mode) }
    }

    fun setPerformanceMode(mode: PerformanceMode) {
        viewModelScope.launch {
            prefsStore.setPerformanceMode(mode)
            if (!_cloudUserId.value.isNullOrBlank()) {
                firestoreRepo.updateProfilePreferences(mode, settings.value.autoSyncWifiOnly)
            }
        }
    }

    fun setAutoSyncWifiOnly(wifiOnly: Boolean) {
        viewModelScope.launch {
            prefsStore.setAutoSyncWifiOnly(wifiOnly)
            if (!_cloudUserId.value.isNullOrBlank()) {
                firestoreRepo.updateProfilePreferences(settings.value.performanceMode, wifiOnly)
            }
        }
    }

    fun setEncryptionEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setEncryptionEnabled(enabled) }
    }

    companion object {
        fun provideFactory(initialCloudUserId: String?): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
                val app = checkNotNull(extras[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY])
                val ctx: Context = app.applicationContext
                val db = KuroDatabase.getInstance(ctx)
                val prefs = UserPreferencesStore(ctx)
                val fs = FirestoreSyncRepository.createFirestoreInstance(ctx)
                val scanner = LocalMediaScanner(ctx, db.mediaItemDao())
                val fsRepo = FirestoreSyncRepository(
                    context = ctx,
                    db = fs,
                    mediaDao = db.mediaItemDao(),
                    folderDao = db.customFolderDao(),
                    transferDao = db.transferHistoryDao(),
                    metricDao = db.weeklyMetricDao(),
                    prefsStore = prefs
                )
                val gpClient = GooglePhotosPickerClient(ctx, db.mediaItemDao(), db.transferHistoryDao())
                val netObserver = NetworkSyncObserver(ctx)
                return KuroGalleryViewModel(
                    initialCloudUserId = initialCloudUserId,
                    mediaDao = db.mediaItemDao(),
                    folderDao = db.customFolderDao(),
                    transferDao = db.transferHistoryDao(),
                    metricDao = db.weeklyMetricDao(),
                    prefsStore = prefs,
                    scanner = scanner,
                    firestoreRepo = fsRepo,
                    gpClient = gpClient,
                    networkObserver = netObserver
                ) as T
            }
        }
    }
}
