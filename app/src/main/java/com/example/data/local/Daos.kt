package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MediaItemDao {

    @Query("SELECT * FROM media_items WHERE status IN ('ACTIVE', 'KEPT') ORDER BY dateTakenMs DESC")
    fun observeActiveGallery(): Flow<List<MediaItemEntity>>

    @Query("SELECT * FROM media_items WHERE status = 'ACTIVE' ORDER BY dateTakenMs DESC")
    fun observePendingSwipeDeck(): Flow<List<MediaItemEntity>>

    @Query("SELECT * FROM media_items WHERE status = 'TRASHED' ORDER BY trashedAtMs DESC")
    fun observeTrashedItems(): Flow<List<MediaItemEntity>>

    @Query("SELECT * FROM media_items WHERE synced = 0")
    suspend fun getUnsyncedItems(): List<MediaItemEntity>

    @Query("SELECT * FROM media_items WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): MediaItemEntity?

    @Query("SELECT * FROM media_items WHERE sha256Signature = :signature OR (displayName = :name AND sizeBytes = :sizeBytes) LIMIT 1")
    suspend fun findDuplicate(signature: String, name: String, sizeBytes: Long): MediaItemEntity?

    @Query("SELECT * FROM media_items WHERE status != 'DELETED'")
    suspend fun getAllNonDeleted(): List<MediaItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<MediaItemEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: MediaItemEntity)

    @Query("UPDATE media_items SET status = :status, trashedAtMs = :trashedAtMs, synced = 0, updatedAtMs = :updatedAtMs WHERE id IN (:ids)")
    suspend fun updateStatusBatch(ids: List<String>, status: String, trashedAtMs: Long, updatedAtMs: Long)

    @Query("UPDATE media_items SET folderIdsCsv = :folderIdsCsv, synced = 0, updatedAtMs = :updatedAtMs WHERE id = :id")
    suspend fun updateFolderIds(id: String, folderIdsCsv: String, updatedAtMs: Long)

    @Query("UPDATE media_items SET synced = 1 WHERE id IN (:ids)")
    suspend fun markSynced(ids: List<String>)

    @Query("DELETE FROM media_items WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)
}

@Dao
interface CustomFolderDao {

    @Query("SELECT * FROM custom_folders ORDER BY createdAtMs DESC")
    fun observeFolders(): Flow<List<CustomFolderEntity>>

    @Query("SELECT * FROM custom_folders ORDER BY createdAtMs DESC")
    suspend fun getAllFoldersSync(): List<CustomFolderEntity>

    @Query("SELECT * FROM custom_folders WHERE synced = 0")
    suspend fun getUnsyncedFolders(): List<CustomFolderEntity>

    @Query("SELECT * FROM custom_folders WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): CustomFolderEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(folder: CustomFolderEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(folders: List<CustomFolderEntity>)

    @Query("UPDATE custom_folders SET synced = 1 WHERE id IN (:ids)")
    suspend fun markSynced(ids: List<String>)

    @Query("DELETE FROM custom_folders WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface TransferHistoryDao {

    @Query("SELECT * FROM transfer_history ORDER BY createdAtMs DESC")
    fun observeAll(): Flow<List<TransferHistoryEntity>>

    @Query("SELECT * FROM transfer_history WHERE synced = 0")
    suspend fun getUnsyncedTransfers(): List<TransferHistoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(record: TransferHistoryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(records: List<TransferHistoryEntity>)

    @Query("UPDATE transfer_history SET synced = 1 WHERE id IN (:ids)")
    suspend fun markSynced(ids: List<String>)

    @Query("DELETE FROM transfer_history WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface WeeklyMetricDao {

    @Query("SELECT * FROM weekly_metrics WHERE weekId = :weekId ORDER BY dayIndex ASC")
    fun observeWeek(weekId: String): Flow<List<WeeklyMetricEntity>>

    @Query("SELECT * FROM weekly_metrics WHERE weekId = :weekId ORDER BY dayIndex ASC")
    suspend fun getWeekSync(weekId: String): List<WeeklyMetricEntity>

    @Query("SELECT * FROM weekly_metrics WHERE weekDayKey = :key LIMIT 1")
    suspend fun getByKey(key: String): WeeklyMetricEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(metric: WeeklyMetricEntity)
}
