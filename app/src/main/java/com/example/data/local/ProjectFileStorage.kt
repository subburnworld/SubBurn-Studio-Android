package com.example.data.local

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.example.model.ProjectDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

class ProjectFileStorage(private val context: Context) {

    val json = Json {
        prettyPrint = false
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val projectsDir: File by lazy {
        File(context.filesDir, "projects").apply { mkdirs() }
    }

    private val recoveryDir: File by lazy {
        File(context.filesDir, "recovery").apply { mkdirs() }
    }

    private val thumbnailsDir: File by lazy {
        File(context.filesDir, "thumbnails").apply { mkdirs() }
    }

    private val watermarksDir: File by lazy {
        File(context.filesDir, "watermarks").apply { mkdirs() }
    }

    val exportTempDir: File by lazy {
        File(context.cacheDir, "exports").apply { mkdirs() }
    }

    fun projectFile(projectId: String): File = File(projectsDir, "$projectId.json")

    fun recoveryFile(projectId: String): File = File(recoveryDir, "$projectId.bak.json")

    fun thumbnailFile(projectId: String): File = File(thumbnailsDir, "$projectId.jpg")

    suspend fun saveProject(document: ProjectDocument, writeRecoveryBackup: Boolean = true): File =
        withContext(Dispatchers.IO) {
            val encoded = json.encodeToString(ProjectDocument.serializer(), document)
            val target = projectFile(document.id)
            writeAtomic(target, encoded)
            if (writeRecoveryBackup) {
                writeAtomic(recoveryFile(document.id), encoded)
            }
            target
        }

    suspend fun saveRecoverySnapshot(document: ProjectDocument) = withContext(Dispatchers.IO) {
        val encoded = json.encodeToString(ProjectDocument.serializer(), document)
        writeAtomic(recoveryFile(document.id), encoded)
    }

    suspend fun loadProject(projectId: String): ProjectDocument? = withContext(Dispatchers.IO) {
        val primary = projectFile(projectId)
        val backup = recoveryFile(projectId)
        decodeFile(primary) ?: decodeFile(backup)
    }

    suspend fun loadNewerRecoveryIfAvailable(projectId: String, primaryUpdatedAtMs: Long): ProjectDocument? =
        withContext(Dispatchers.IO) {
            val backupDoc = decodeFile(recoveryFile(projectId)) ?: return@withContext null
            if (backupDoc.updatedAtMs > primaryUpdatedAtMs) backupDoc else null
        }

    suspend fun deleteProjectFiles(projectId: String) = withContext(Dispatchers.IO) {
        projectFile(projectId).delete()
        recoveryFile(projectId).delete()
        thumbnailFile(projectId).delete()
    }

    suspend fun saveThumbnail(projectId: String, bitmap: Bitmap): String =
        withContext(Dispatchers.IO) {
            val file = thumbnailFile(projectId)
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.outputStream().use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
            }
            if (!tmp.renameTo(file)) {
                tmp.copyTo(file, overwrite = true)
                tmp.delete()
            }
            file.absolutePath
        }

    suspend fun copyWatermarkImage(uri: Uri): String = withContext(Dispatchers.IO) {
        val mime = context.contentResolver.getType(uri) ?: "image/png"
        val ext = when {
            mime.contains("webp") -> "webp"
            mime.contains("jpeg") || mime.contains("jpg") -> "jpg"
            else -> "png"
        }
        val dest = File(watermarksDir, "wm_${UUID.randomUUID()}.$ext")
        context.contentResolver.openInputStream(uri)?.use { input ->
            dest.outputStream().use { output ->
                input.copyTo(output)
            }
        } ?: error("Unable to open image stream for watermark")
        dest.absolutePath
    }

    fun getStorageBreakdown(): StorageBreakdown {
        return StorageBreakdown(
            projectsBytes = dirSize(projectsDir) + dirSize(recoveryDir) + dirSize(thumbnailsDir),
            watermarksBytes = dirSize(watermarksDir),
            fontsBytes = dirSize(File(context.filesDir, "fonts")),
            tempCacheBytes = dirSize(exportTempDir),
            freeSpaceBytes = context.filesDir.usableSpace,
        )
    }

    suspend fun clearTempCache() = withContext(Dispatchers.IO) {
        exportTempDir.listFiles()?.forEach { it.deleteRecursively() }
    }

    private fun decodeFile(file: File): ProjectDocument? {
        if (!file.exists() || file.length() == 0L) return null
        return runCatching {
            json.decodeFromString(ProjectDocument.serializer(), file.readText())
        }.getOrNull()
    }

    private fun writeAtomic(target: File, content: String) {
        val temp = File(target.parentFile, "${target.name}.tmp")
        temp.writeText(content)
        if (!temp.renameTo(target)) {
            temp.copyTo(target, overwrite = true)
            temp.delete()
        }
    }

    private fun dirSize(dir: File): Long {
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }
}

data class StorageBreakdown(
    val projectsBytes: Long,
    val watermarksBytes: Long,
    val fontsBytes: Long,
    val tempCacheBytes: Long,
    val freeSpaceBytes: Long,
)
