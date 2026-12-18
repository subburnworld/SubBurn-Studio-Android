package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        ProjectEntity::class,
        SubtitlePresetEntity::class,
        WatermarkAssetEntity::class,
        ExportHistoryEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class SubBurnDatabase : RoomDatabase() {
    abstract fun projectDao(): ProjectDao
    abstract fun presetDao(): PresetDao
    abstract fun watermarkDao(): WatermarkDao
    abstract fun exportHistoryDao(): ExportHistoryDao

    companion object {
        fun build(context: Context): SubBurnDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                SubBurnDatabase::class.java,
                "subburn_studio.db"
            ).build()
        }
    }
}
