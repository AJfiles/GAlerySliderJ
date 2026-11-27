package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class MediaStatus {
    ACTIVE,
    KEPT,
    TRASHED,
    DELETED
}

enum class TransferSource {
    GOOGLE_PHOTOS,
    CLOUD_SYNC,
    LOCAL_PICKER
}

enum class TransferStatus {
    COMPLETED,
    ALREADY_ON_DEVICE,
    FAILED,
    IN_PROGRESS
}

@Entity(tableName = "media_items")
data class MediaItemEntity(
    @PrimaryKey val id: String,
    val uri: String,
    val displayName: String,
    val sizeBytes: Long,
    val locationPath: String,
    val mimeType: String,
    val isVideo: Boolean,
    val durationMs: Long,
    val dateTakenMs: Long,
    val sha256Signature: String,
    val status: String = MediaStatus.ACTIVE.name,
    val folderIdsCsv: String = "",
    val exifSummary: String = "",
    val widthPx: Int = 0,
    val heightPx: Int = 0,
    val trashedAtMs: Long = 0L,
    val synced: Boolean = false,
    val updatedAtMs: Long = System.currentTimeMillis()
) {
    fun folderIds(): List<String> =
        if (folderIdsCsv.isBlank()) emptyList()
        else folderIdsCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }
}

@Entity(tableName = "custom_folders")
data class CustomFolderEntity(
    @PrimaryKey val id: String,
    val name: String,
    val colorHex: String,
    val iconKey: String,
    val itemCount: Int = 0,
    val encrypted: Boolean = true,
    val synced: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "transfer_history")
data class TransferHistoryEntity(
    @PrimaryKey val id: String,
    val fileName: String,
    val source: String,
    val status: String,
    val originalBytes: Long,
    val compressionDetected: Boolean = false,
    val metadataPreserved: Boolean = true,
    val mediaSignature: String = "",
    val errorTrace: String = "",
    val localUri: String = "",
    val synced: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "weekly_metrics")
data class WeeklyMetricEntity(
    @PrimaryKey val weekDayKey: String, // e.g., "2026-W48_0"
    val weekId: String,
    val dayIndex: Int,
    val keptCount: Int = 0,
    val deletedCount: Int = 0,
    val bytesFreed: Long = 0L,
    val thumbLoadTotalMs: Long = 0L,
    val thumbLoadSamples: Int = 0,
    val cacheHits: Int = 0,
    val cacheMisses: Int = 0,
    val syncSuccessCount: Int = 0,
    val syncFailureCount: Int = 0
)
