package com.example.data.remote

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class FsUserVaultProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val vaultSaltBase64: String? = null,
    val performanceMode: String = "BALANCED",
    val autoSyncWifiOnly: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(): Map<String, Any> = mapOf(
        "userId" to userId,
        "displayName" to displayName.take(100).ifBlank { "Usuario" },
        "vaultSaltBase64" to vaultSaltBase64,
        "performanceMode" to performanceMode,
        "autoSyncWifiOnly" to autoSyncWifiOnly,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    ).filterValues { it != null } as Map<String, Any>
}

@Keep
@IgnoreExtraProperties
data class FsCustomFolder(
    @DocumentId val id: String = "",
    val userId: String = "",
    val encryptedName: String = "",
    val colorHex: String = "#00E5A3",
    val iconKey: String = "folder",
    val itemCount: Long = 0L,
    val encrypted: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(): Map<String, Any> = mapOf(
        "userId" to userId,
        "encryptedName" to encryptedName.take(1024),
        "colorHex" to colorHex.take(16),
        "iconKey" to iconKey.take(40),
        "itemCount" to itemCount.coerceAtLeast(0L),
        "encrypted" to encrypted,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class FsSyncedMediaState(
    @DocumentId val id: String = "",
    val userId: String = "",
    val mediaSignature: String = "",
    val encryptedMetadata: String = "",
    val sizeBytes: Long = 0L,
    val status: String = "ACTIVE",
    val folderIds: List<String> = emptyList(),
    val video: Boolean = false,
    val trashedAtEpochMs: Long? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(): Map<String, Any> = mapOf(
        "userId" to userId,
        "mediaSignature" to mediaSignature.take(128),
        "encryptedMetadata" to encryptedMetadata.take(4096),
        "sizeBytes" to sizeBytes.coerceAtLeast(0L),
        "status" to status,
        "folderIds" to folderIds.take(30),
        "video" to video,
        "trashedAtEpochMs" to trashedAtEpochMs?.coerceAtLeast(0L),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    ).filterValues { it != null } as Map<String, Any>
}

@Keep
@IgnoreExtraProperties
data class FsTransferHistory(
    @DocumentId val id: String = "",
    val userId: String = "",
    val fileName: String = "",
    val source: String = "GOOGLE_PHOTOS",
    val status: String = "COMPLETED",
    val originalBytes: Long = 0L,
    val compressionDetected: Boolean = false,
    val metadataPreserved: Boolean = true,
    val mediaSignature: String = "",
    val encryptedErrorLog: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(): Map<String, Any> = mapOf(
        "userId" to userId,
        "fileName" to fileName.take(256).ifBlank { "media_file" },
        "source" to source,
        "status" to status,
        "originalBytes" to originalBytes.coerceAtLeast(0L),
        "compressionDetected" to compressionDetected,
        "metadataPreserved" to metadataPreserved,
        "mediaSignature" to mediaSignature.take(128),
        "encryptedErrorLog" to encryptedErrorLog?.take(8192),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    ).filterValues { it != null } as Map<String, Any>
}

@Keep
@IgnoreExtraProperties
data class FsWeeklyMetrics(
    @DocumentId val id: String = "",
    val userId: String = "",
    val weekLabel: String = "",
    val dailyKept: List<Long> = List(7) { 0L },
    val dailyDeleted: List<Long> = List(7) { 0L },
    val bytesFreed: Long = 0L,
    val avgThumbLoadMs: Long = 0L,
    val cacheHitPercent: Long = 100L,
    val syncSuccessCount: Long = 0L,
    val syncFailureCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(): Map<String, Any> = mapOf(
        "userId" to userId,
        "weekLabel" to weekLabel.take(32),
        "dailyKept" to (if (dailyKept.size == 7) dailyKept else List(7) { 0L }),
        "dailyDeleted" to (if (dailyDeleted.size == 7) dailyDeleted else List(7) { 0L }),
        "bytesFreed" to bytesFreed.coerceAtLeast(0L),
        "avgThumbLoadMs" to avgThumbLoadMs.coerceAtLeast(0L),
        "cacheHitPercent" to cacheHitPercent.coerceIn(0L, 100L),
        "syncSuccessCount" to syncSuccessCount.coerceAtLeast(0L),
        "syncFailureCount" to syncFailureCount.coerceAtLeast(0L),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}
