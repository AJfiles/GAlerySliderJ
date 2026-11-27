package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        MediaItemEntity::class,
        CustomFolderEntity::class,
        TransferHistoryEntity::class,
        WeeklyMetricEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class KuroDatabase : RoomDatabase() {
    abstract fun mediaItemDao(): MediaItemDao
    abstract fun customFolderDao(): CustomFolderDao
    abstract fun transferHistoryDao(): TransferHistoryDao
    abstract fun weeklyMetricDao(): WeeklyMetricDao

    companion object {
        @Volatile
        private var INSTANCE: KuroDatabase? = null

        fun getInstance(context: Context): KuroDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    KuroDatabase::class.java,
                    "kuro_gallery_vault.db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
