package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ProjectDao {
    @Query("SELECT * FROM projects ORDER BY updatedAtMs DESC")
    fun observeAllProjects(): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE id = :id LIMIT 1")
    suspend fun getProjectById(id: String): ProjectEntity?

    @Query("SELECT * FROM projects")
    suspend fun getAllProjectsOnce(): List<ProjectEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProject(project: ProjectEntity)

    @Query("DELETE FROM projects WHERE id = :id")
    suspend fun deleteProjectById(id: String)
}

@Dao
interface PresetDao {
    @Query("SELECT * FROM subtitle_presets ORDER BY createdAtMs DESC")
    fun observeAllPresets(): Flow<List<SubtitlePresetEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPreset(preset: SubtitlePresetEntity)

    @Query("DELETE FROM subtitle_presets WHERE id = :id")
    suspend fun deletePresetById(id: String)
}

@Dao
interface WatermarkDao {
    @Query("SELECT * FROM watermark_assets ORDER BY createdAtMs DESC")
    fun observeAllAssets(): Flow<List<WatermarkAssetEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAsset(asset: WatermarkAssetEntity)

    @Query("DELETE FROM watermark_assets WHERE id = :id")
    suspend fun deleteAssetById(id: String)
}

@Dao
interface ExportHistoryDao {
    @Query("SELECT * FROM export_history ORDER BY createdAtMs DESC")
    fun observeAllHistory(): Flow<List<ExportHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHistory(entry: ExportHistoryEntity)

    @Query("DELETE FROM export_history WHERE id = :id")
    suspend fun deleteHistoryById(id: String)
}
