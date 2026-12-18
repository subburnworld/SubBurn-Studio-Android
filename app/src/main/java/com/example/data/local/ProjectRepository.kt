package com.example.data.local

import android.graphics.Bitmap
import com.example.model.ImageOverlayItem
import com.example.model.ProjectDocument
import com.example.model.SubtitleStyle
import com.example.model.TextOverlayItem
import com.example.model.VideoSourceInfo
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.encodeToString
import java.util.UUID

class ProjectRepository(
    private val projectDao: ProjectDao,
    private val presetDao: PresetDao,
    private val watermarkDao: WatermarkDao,
    private val exportHistoryDao: ExportHistoryDao,
    private val fileStorage: ProjectFileStorage,
) {
    val allProjects: Flow<List<ProjectEntity>> = projectDao.observeAllProjects()
    val allPresets: Flow<List<SubtitlePresetEntity>> = presetDao.observeAllPresets()
    val allWatermarks: Flow<List<WatermarkAssetEntity>> = watermarkDao.observeAllAssets()
    val allExportHistory: Flow<List<ExportHistoryEntity>> = exportHistoryDao.observeAllHistory()

    suspend fun createProject(
        title: String,
        sourceVideo: VideoSourceInfo,
        defaultStyle: SubtitleStyle,
        thumbnail: Bitmap?,
    ): ProjectDocument {
        val id = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val doc = ProjectDocument(
            id = id,
            title = title.ifBlank { sourceVideo.displayName.substringBeforeLast('.') },
            sourceVideo = sourceVideo,
            globalSubtitleStyle = defaultStyle,
            createdAtMs = now,
            updatedAtMs = now,
        )
        val thumbPath = thumbnail?.let { fileStorage.saveThumbnail(id, it) }
        saveProject(doc, thumbPathOverride = thumbPath)
        return doc
    }

    suspend fun saveProject(
        document: ProjectDocument,
        writeRecoveryBackup: Boolean = true,
        thumbPathOverride: String? = null,
    ) {
        val updated = document.copy(updatedAtMs = System.currentTimeMillis())
        val jsonFile = fileStorage.saveProject(updated, writeRecoveryBackup = writeRecoveryBackup)
        val existing = projectDao.getProjectById(updated.id)
        val thumbPath = thumbPathOverride ?: existing?.thumbnailPath
        projectDao.upsertProject(
            ProjectEntity(
                id = updated.id,
                title = updated.title,
                sourceUriString = updated.sourceVideo.uriString,
                sourceFileName = updated.sourceVideo.displayName,
                durationMs = updated.sourceVideo.durationMs,
                width = updated.sourceVideo.displayWidth,
                height = updated.sourceVideo.displayHeight,
                subtitleCount = updated.subtitles.size,
                overlayCount = updated.textOverlays.size + updated.imageOverlays.size,
                thumbnailPath = thumbPath,
                projectJsonPath = jsonFile.absolutePath,
                createdAtMs = updated.createdAtMs,
                updatedAtMs = updated.updatedAtMs,
            )
        )
    }

    suspend fun saveRecoverySnapshot(document: ProjectDocument) {
        fileStorage.saveRecoverySnapshot(document.copy(updatedAtMs = System.currentTimeMillis()))
    }

    suspend fun loadProject(projectId: String): LoadedProjectResult? {
        val entity = projectDao.getProjectById(projectId)
        val doc = fileStorage.loadProject(projectId) ?: return null
        val recoveryDoc = if (entity != null) {
            fileStorage.loadNewerRecoveryIfAvailable(projectId, entity.updatedAtMs)
        } else null
        return LoadedProjectResult(document = doc, newerRecovery = recoveryDoc)
    }

    suspend fun duplicateProject(projectId: String): ProjectDocument? {
        val loaded = loadProject(projectId)?.document ?: return null
        val newId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val copy = loaded.copy(
            id = newId,
            title = "${loaded.title} (Copy)",
            createdAtMs = now,
            updatedAtMs = now,
        )
        val oldThumb = fileStorage.thumbnailFile(projectId)
        val newThumbPath = if (oldThumb.exists()) {
            val dest = fileStorage.thumbnailFile(newId)
            oldThumb.copyTo(dest, overwrite = true)
            dest.absolutePath
        } else null
        saveProject(copy, thumbPathOverride = newThumbPath)
        return copy
    }

    suspend fun renameProject(projectId: String, newTitle: String) {
        val doc = fileStorage.loadProject(projectId) ?: return
        saveProject(doc.copy(title = newTitle.trim().ifBlank { doc.title }))
    }

    suspend fun deleteProject(projectId: String) {
        projectDao.deleteProjectById(projectId)
        fileStorage.deleteProjectFiles(projectId)
    }

    suspend fun saveSubtitlePreset(name: String, style: SubtitleStyle) {
        presetDao.upsertPreset(
            SubtitlePresetEntity(
                id = UUID.randomUUID().toString(),
                name = name.trim().ifBlank { "Custom Preset" },
                styleJson = fileStorage.json.encodeToString(style),
                createdAtMs = System.currentTimeMillis(),
            )
        )
    }

    suspend fun deleteSubtitlePreset(id: String) = presetDao.deletePresetById(id)

    fun decodePresetStyle(entity: SubtitlePresetEntity): SubtitleStyle? =
        runCatching { fileStorage.json.decodeFromString<SubtitleStyle>(entity.styleJson) }.getOrNull()

    suspend fun saveTextWatermarkToLibrary(item: TextOverlayItem) {
        watermarkDao.upsertAsset(
            WatermarkAssetEntity(
                id = UUID.randomUUID().toString(),
                name = item.name.ifBlank { item.text.take(18) },
                type = "TEXT",
                payloadJson = fileStorage.json.encodeToString(item),
                localImagePath = null,
                createdAtMs = System.currentTimeMillis(),
            )
        )
    }

    suspend fun saveImageWatermarkToLibrary(item: ImageOverlayItem) {
        watermarkDao.upsertAsset(
            WatermarkAssetEntity(
                id = UUID.randomUUID().toString(),
                name = item.name.ifBlank { "Logo Watermark" },
                type = "IMAGE",
                payloadJson = fileStorage.json.encodeToString(item),
                localImagePath = item.localAssetPath,
                createdAtMs = System.currentTimeMillis(),
            )
        )
    }

    fun decodeTextWatermark(entity: WatermarkAssetEntity): TextOverlayItem? =
        runCatching { fileStorage.json.decodeFromString<TextOverlayItem>(entity.payloadJson) }.getOrNull()

    fun decodeImageWatermark(entity: WatermarkAssetEntity): ImageOverlayItem? =
        runCatching { fileStorage.json.decodeFromString<ImageOverlayItem>(entity.payloadJson) }.getOrNull()

    suspend fun deleteWatermarkAsset(id: String) = watermarkDao.deleteAssetById(id)

    suspend fun recordExportHistory(entry: ExportHistoryEntity) = exportHistoryDao.upsertHistory(entry)

    suspend fun deleteExportHistoryEntry(id: String) = exportHistoryDao.deleteHistoryById(id)

    suspend fun countProjectsUsingFont(fontId: String): Int {
        val entities = projectDao.getAllProjectsOnce()
        var count = 0
        for (entity in entities) {
            val doc = fileStorage.loadProject(entity.id) ?: continue
            val usedInGlobal = doc.globalSubtitleStyle.fontId == fontId
            val usedInSub = doc.subtitles.any { it.styleOverride?.fontId == fontId }
            val usedInText = doc.textOverlays.any { it.style.fontId == fontId }
            if (usedInGlobal || usedInSub || usedInText) count++
        }
        return count
    }
}

data class LoadedProjectResult(
    val document: ProjectDocument,
    val newerRecovery: ProjectDocument?,
)
