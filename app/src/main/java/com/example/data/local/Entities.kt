package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey val id: String,
    val title: String,
    val sourceUriString: String,
    val sourceFileName: String,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val subtitleCount: Int,
    val overlayCount: Int,
    val thumbnailPath: String?,
    val projectJsonPath: String,
    val createdAtMs: Long,
    val updatedAtMs: Long,
)

@Entity(tableName = "subtitle_presets")
data class SubtitlePresetEntity(
    @PrimaryKey val id: String,
    val name: String,
    val styleJson: String,
    val createdAtMs: Long,
)

@Entity(tableName = "watermark_assets")
data class WatermarkAssetEntity(
    @PrimaryKey val id: String,
    val name: String,
    val type: String, // "TEXT" or "IMAGE"
    val payloadJson: String,
    val localImagePath: String?,
    val createdAtMs: Long,
)

@Entity(tableName = "export_history")
data class ExportHistoryEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val projectTitle: String,
    val outputFileName: String,
    val outputUriString: String,
    val outputLocationLabel: String,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val fileSizeBytes: Long,
    val codecLabel: String,
    val status: String, // "COMPLETED", "FAILED", "CANCELLED"
    val errorMessage: String? = null,
    val createdAtMs: Long,
)
