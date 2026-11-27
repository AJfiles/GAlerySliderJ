package com.example.data.remote

import android.content.Context
import com.example.R
import com.example.core.crypto.CryptoVault
import com.example.core.notifications.SyncNotificationManager
import com.example.core.util.Formatters
import com.example.data.local.CustomFolderDao
import com.example.data.local.CustomFolderEntity
import com.example.data.local.MediaItemDao
import com.example.data.local.TransferHistoryDao
import com.example.data.local.TransferHistoryEntity
import com.example.data.local.TransferSource
import com.example.data.local.TransferStatus
import com.example.data.local.WeeklyMetricDao
import com.example.data.local.WeeklyMetricEntity
import com.example.data.preferences.PerformanceMode
import com.example.data.preferences.UserPreferencesStore
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.PersistentCacheSettings
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import org.json.JSONObject
import java.util.UUID

class FirestoreSyncRepository(
    private val context: Context,
    private val db: FirebaseFirestore,
    private val mediaDao: MediaItemDao,
    private val folderDao: CustomFolderDao,
    private val transferDao: TransferHistoryDao,
    private val metricDao: WeeklyMetricDao,
    private val prefsStore: UserPreferencesStore,
    private val auth: FirebaseAuth = Firebase.auth
) {

    init {
        runCatching {
            val settings = FirebaseFirestoreSettings.Builder()
                .setLocalCacheSettings(
                    PersistentCacheSettings.newBuilder()
                        .setSizeBytes(50L * 1024L * 1024L)
                        .build()
                )
                .build()
            db.firestoreSettings = settings
        }
    }

    companion object {
        fun createFirestoreInstance(context: Context): FirebaseFirestore {
            return FirebaseFirestore.getInstance(
                context.applicationContext.getString(R.string.firestore_database_id)
            )
        }
    }

    fun isCloudSignedIn(): Boolean = !auth.currentUser?.uid.isNullOrBlank()

    private fun requireUserId(): String {
        val uid = auth.currentUser?.uid
        require(!uid.isNullOrBlank()) { "El usuario debe iniciar sesión con Google." }
        return uid
    }

    private fun sanitizeDocId(raw: String): String {
        val clean = raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
        return clean.take(120).ifBlank { UUID.randomUUID().toString() }
    }

    suspend fun ensureUserProfile(displayName: String): Result<String> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("No autenticado"))
        val docRef = db.collection("users").document(uid)
        return try {
            val existing = docRef.get().await()
            if (existing.exists()) {
                val remoteSalt = existing.getString("vaultSaltBase64")
                val finalSalt = if (!remoteSalt.isNullOrBlank()) {
                    prefsStore.setVaultSalt(remoteSalt)
                    remoteSalt
                } else {
                    prefsStore.getOrCreateSalt()
                }
                val perf = existing.getString("performanceMode")
                PerformanceMode.entries.firstOrNull { it.name == perf }?.let {
                    prefsStore.setPerformanceMode(it)
                }
                docRef.update(
                    mapOf(
                        "displayName" to displayName.take(100).ifBlank { "Usuario" },
                        "vaultSaltBase64" to finalSalt,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                Result.success(finalSalt)
            } else {
                val localSalt = prefsStore.getOrCreateSalt()
                val settings = prefsStore.settingsFlow.first()
                val profile = FsUserVaultProfile(
                    userId = uid,
                    displayName = displayName.take(100).ifBlank { "Usuario" },
                    vaultSaltBase64 = localSalt,
                    performanceMode = settings.performanceMode.name,
                    autoSyncWifiOnly = settings.autoSyncWifiOnly
                )
                docRef.set(profile.toCreateMap()).await()
                Result.success(localSalt)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun updateProfilePreferences(mode: PerformanceMode, wifiOnly: Boolean): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("No autenticado"))
        val docRef = db.collection("users").document(uid)
        return try {
            docRef.update(
                mapOf(
                    "performanceMode" to mode.name,
                    "autoSyncWifiOnly" to wifiOnly,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }

    fun observeRemoteFolders(userId: String): Flow<List<FsCustomFolder>> = flow {
        require(userId.isNotBlank())
        val path = "users/$userId/folders"
        emitAll(
            db.collection("users").document(userId).collection("folders")
                .snapshots()
                .map { snap ->
                    snap.toObjects(FsCustomFolder::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == userId) {
                        handleFirestoreError(fsError ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeRemoteTransfers(userId: String): Flow<List<FsTransferHistory>> = flow {
        require(userId.isNotBlank())
        val path = "users/$userId/transfers"
        emitAll(
            db.collection("users").document(userId).collection("transfers")
                .snapshots()
                .map { snap ->
                    snap.toObjects(FsTransferHistory::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == userId) {
                        handleFirestoreError(fsError ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun pullRemoteFoldersIntoRoom(userId: String): Result<Int> {
        val path = "users/$userId/folders"
        return try {
            val salt = prefsStore.getOrCreateSalt()
            val snap = db.collection("users").document(userId).collection("folders").get().await()
            val list = snap.toObjects(FsCustomFolder::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            val entities = list.map { remote ->
                val clearName = if (remote.encrypted) {
                    CryptoVault.decryptFromCloud(remote.encryptedName, userId, salt)
                } else remote.encryptedName
                CustomFolderEntity(
                    id = remote.id,
                    name = clearName,
                    colorHex = remote.colorHex,
                    iconKey = remote.iconKey,
                    itemCount = remote.itemCount.toInt(),
                    encrypted = remote.encrypted,
                    synced = true,
                    createdAtMs = remote.createdAt?.toDate()?.time ?: System.currentTimeMillis(),
                    updatedAtMs = remote.updatedAt?.toDate()?.time ?: System.currentTimeMillis()
                )
            }
            if (entities.isNotEmpty()) {
                folderDao.upsertAll(entities)
            }
            Result.success(entities.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    suspend fun syncPendingLocalChanges(notifyUser: Boolean = true): Result<Int> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Usuario no autenticado"))
        var syncedCount = 0
        return try {
            val settings = prefsStore.settingsFlow.first()
            val salt = prefsStore.getOrCreateSalt()
            val encrypt = settings.encryptionEnabled

            // 1. Sync folders
            val unsyncedFolders = folderDao.getUnsyncedFolders()
            val syncedFolderIds = mutableListOf<String>()
            for (folder in unsyncedFolders) {
                val docId = sanitizeDocId(folder.id)
                val docRef = db.collection("users").document(uid).collection("folders").document(docId)
                val encName = if (encrypt) CryptoVault.encryptForCloud(folder.name, uid, salt) else folder.name
                val snapshot = docRef.get().await()
                if (snapshot.exists()) {
                    docRef.update(
                        mapOf(
                            "encryptedName" to encName.take(1024),
                            "colorHex" to folder.colorHex.take(16),
                            "iconKey" to folder.iconKey.take(40),
                            "itemCount" to folder.itemCount.toLong().coerceAtLeast(0L),
                            "encrypted" to encrypt,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                } else {
                    val model = FsCustomFolder(
                        userId = uid,
                        encryptedName = encName,
                        colorHex = folder.colorHex,
                        iconKey = folder.iconKey,
                        itemCount = folder.itemCount.toLong(),
                        encrypted = encrypt
                    )
                    docRef.set(model.toCreateMap()).await()
                }
                syncedFolderIds.add(folder.id)
                syncedCount++
            }
            if (syncedFolderIds.isNotEmpty()) folderDao.markSynced(syncedFolderIds)

            // 2. Sync media states (with AES-256-GCM encrypted metadata)
            val unsyncedItems = mediaDao.getUnsyncedItems().take(60)
            val syncedItemIds = mutableListOf<String>()
            for (item in unsyncedItems) {
                val docId = sanitizeDocId(item.sha256Signature.ifBlank { item.id })
                val docRef = db.collection("users").document(uid).collection("mediaStates").document(docId)
                val rawMeta = JSONObject().apply {
                    put("name", item.displayName)
                    put("path", item.locationPath)
                    put("mime", item.mimeType)
                    put("exif", item.exifSummary)
                }.toString()
                val encMeta = if (encrypt) CryptoVault.encryptForCloud(rawMeta, uid, salt) else rawMeta
                val snapshot = docRef.get().await()
                if (snapshot.exists()) {
                    val updatePayload = mutableMapOf<String, Any>(
                        "encryptedMetadata" to encMeta.take(4096),
                        "sizeBytes" to item.sizeBytes.coerceAtLeast(0L),
                        "status" to item.status,
                        "folderIds" to item.folderIds().take(30),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    if (item.trashedAtMs > 0L) {
                        updatePayload["trashedAtEpochMs"] = item.trashedAtMs
                    }
                    docRef.update(updatePayload).await()
                } else {
                    val model = FsSyncedMediaState(
                        userId = uid,
                        mediaSignature = item.sha256Signature.ifBlank { docId },
                        encryptedMetadata = encMeta,
                        sizeBytes = item.sizeBytes,
                        status = item.status,
                        folderIds = item.folderIds(),
                        video = item.isVideo,
                        trashedAtEpochMs = if (item.trashedAtMs > 0L) item.trashedAtMs else null
                    )
                    docRef.set(model.toCreateMap()).await()
                }
                syncedItemIds.add(item.id)
                syncedCount++
            }
            if (syncedItemIds.isNotEmpty()) mediaDao.markSynced(syncedItemIds)

            // 3. Sync transfers
            val unsyncedTransfers = transferDao.getUnsyncedTransfers()
            val syncedTransferIds = mutableListOf<String>()
            for (tr in unsyncedTransfers) {
                val docId = sanitizeDocId(tr.id)
                val docRef = db.collection("users").document(uid).collection("transfers").document(docId)
                val encError = if (tr.errorTrace.isNotBlank() && encrypt) {
                    CryptoVault.encryptForCloud(tr.errorTrace, uid, salt)
                } else if (tr.errorTrace.isNotBlank()) tr.errorTrace else null

                val snapshot = docRef.get().await()
                if (snapshot.exists()) {
                    val map = mutableMapOf<String, Any?>(
                        "status" to tr.status,
                        "originalBytes" to tr.originalBytes.coerceAtLeast(0L),
                        "compressionDetected" to tr.compressionDetected,
                        "metadataPreserved" to tr.metadataPreserved,
                        "encryptedErrorLog" to encError?.take(8192),
                        "updatedAt" to FieldValue.serverTimestamp()
                    ).filterValues { it != null } as Map<String, Any>
                    docRef.update(map).await()
                } else {
                    val model = FsTransferHistory(
                        userId = uid,
                        fileName = tr.fileName,
                        source = tr.source,
                        status = tr.status,
                        originalBytes = tr.originalBytes,
                        compressionDetected = tr.compressionDetected,
                        metadataPreserved = tr.metadataPreserved,
                        mediaSignature = tr.mediaSignature,
                        encryptedErrorLog = encError
                    )
                    docRef.set(model.toCreateMap()).await()
                }
                syncedTransferIds.add(tr.id)
                syncedCount++
            }
            if (syncedTransferIds.isNotEmpty()) transferDao.markSynced(syncedTransferIds)

            // 4. Sync current week metrics
            val weekId = Formatters.currentWeekId()
            val weekDays = metricDao.getWeekSync(weekId)
            val keptArr = MutableList(7) { 0L }
            val delArr = MutableList(7) { 0L }
            var freed = 0L
            var thumbTotal = 0L
            var thumbSamples = 0
            var hits = 0
            var misses = 0
            var okSync = 0
            var failSync = 0
            weekDays.forEach { m ->
                val idx = m.dayIndex.coerceIn(0, 6)
                keptArr[idx] = m.keptCount.toLong()
                delArr[idx] = m.deletedCount.toLong()
                freed += m.bytesFreed
                thumbTotal += m.thumbLoadTotalMs
                thumbSamples += m.thumbLoadSamples
                hits += m.cacheHits
                misses += m.cacheMisses
                okSync += m.syncSuccessCount
                failSync += m.syncFailureCount
            }
            val avgMs = if (thumbSamples > 0) thumbTotal / thumbSamples else 14L
            val hitPct = Formatters.clampPercent(hits, hits + misses).toLong()
            val metricDoc = db.collection("users").document(uid).collection("metrics").document(sanitizeDocId(weekId))
            val metricSnap = metricDoc.get().await()
            if (metricSnap.exists()) {
                metricDoc.update(
                    mapOf(
                        "weekLabel" to weekId,
                        "dailyKept" to keptArr,
                        "dailyDeleted" to delArr,
                        "bytesFreed" to freed.coerceAtLeast(0L),
                        "avgThumbLoadMs" to avgMs.coerceAtLeast(0L),
                        "cacheHitPercent" to hitPct,
                        "syncSuccessCount" to (okSync + 1L),
                        "syncFailureCount" to failSync.toLong(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                val model = FsWeeklyMetrics(
                    userId = uid,
                    weekLabel = weekId,
                    dailyKept = keptArr,
                    dailyDeleted = delArr,
                    bytesFreed = freed,
                    avgThumbLoadMs = avgMs,
                    cacheHitPercent = hitPct,
                    syncSuccessCount = okSync + 1L,
                    syncFailureCount = failSync.toLong()
                )
                metricDoc.set(model.toCreateMap()).await()
            }

            prefsStore.setLastSyncMs(System.currentTimeMillis())

            if (notifyUser && syncedCount > 0) {
                SyncNotificationManager.notifySyncCompleted(
                    context,
                    "Sincronización completada",
                    "$syncedCount elemento(s) respaldados con cifrado AES-256-GCM en la nube."
                )
            }
            Result.success(syncedCount)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val jsonLog = handleFirestoreError(e, OperationType.WRITE, "users/$uid/sync")
            val fullTrace = Formatters.buildDiagnosticLog(
                title = "Error en sincronización en la nube",
                rawError = "${e.stackTraceToString()}\n\n$jsonLog",
                contextInfo = mapOf("UserID" to uid, "PendingCount" to syncedCount.toString())
            )
            transferDao.upsert(
                TransferHistoryEntity(
                    id = "sync_err_${System.currentTimeMillis()}",
                    fileName = "Cloud Sync Batch",
                    source = TransferSource.CLOUD_SYNC.name,
                    status = TransferStatus.FAILED.name,
                    originalBytes = 0L,
                    compressionDetected = false,
                    metadataPreserved = true,
                    errorTrace = fullTrace,
                    synced = false
                )
            )
            if (notifyUser) {
                SyncNotificationManager.notifyUnexpectedError(
                    context,
                    "Error al sincronizar con la nube",
                    fullTrace
                )
            }
            Result.failure(e)
        }
    }

    suspend fun deleteRemoteFolder(folderId: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("No autenticado"))
        val docRef = db.collection("users").document(uid).collection("folders").document(sanitizeDocId(folderId))
        return try {
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docRef.path)
            Result.failure(e)
        }
    }
}
