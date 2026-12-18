package com.example.export

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.PorterDuff
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.example.model.ProjectDocument
import com.example.render.BurnInCompositor
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.coroutines.resume

data class CompletedExportResult(
    val outputUri: Uri,
    val outputFileName: String,
    val outputLocationLabel: String,
    val fileSizeBytes: Long,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val codecLabel: String,
)

class VideoExportEngine(
    private val context: Context,
    private val compositor: BurnInCompositor,
) {
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var activeTransformer: Transformer? = null

    @Volatile
    private var activeTempFile: File? = null

    @Volatile
    private var cancelledByUser = false

    fun cancelActiveExport() {
        cancelledByUser = true
        mainHandler.post {
            runCatching { activeTransformer?.cancel() }
            activeTransformer = null
        }
        activeTempFile?.delete()
        activeTempFile = null
    }

    @OptIn(UnstableApi::class)
    suspend fun exportProject(
        project: ProjectDocument,
        plan: ExportPlan,
        outputFileName: String,
        customDestinationUri: Uri?,
        onProgress: (percent: Int, statusText: String) -> Unit,
    ): Result<CompletedExportResult> {
        cancelledByUser = false
        val exportsCacheDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeBaseName = outputFileName
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .ifBlank { "${project.title.replace(' ', '_')}_subburn" }
            .removeSuffix(".mp4")
        val finalFileName = "$safeBaseName.mp4"
        val tempFile = File(exportsCacheDir, "tmp_${UUID.randomUUID()}.mp4")
        activeTempFile = tempFile

        return try {
            onProgress(1, "Preparing encoder pipeline…")

            val transformResult = runTransformerOnMainThread(project, plan, tempFile, onProgress)
            if (cancelledByUser) {
                tempFile.delete()
                return Result.failure(ExportCancelledException())
            }
            if (transformResult.isFailure) {
                tempFile.delete()
                return Result.failure(transformResult.exceptionOrNull() ?: IllegalStateException("Export failed"))
            }

            onProgress(95, "Verifying output file…")
            val verified = verifyOutputVideo(tempFile)
            if (!verified) {
                tempFile.delete()
                return Result.failure(IllegalStateException("Output video verification failed (empty or unreadable MP4)."))
            }

            onProgress(98, "Saving to device storage…")
            val committed = commitOutputFile(tempFile, finalFileName, customDestinationUri)
            tempFile.delete()
            activeTempFile = null

            val durationMs = verifiedDurationMs(committed.uri, project.sourceVideo.durationMs)
            onProgress(100, "Export complete")

            Result.success(
                CompletedExportResult(
                    outputUri = committed.uri,
                    outputFileName = finalFileName,
                    outputLocationLabel = committed.locationLabel,
                    fileSizeBytes = committed.sizeBytes,
                    durationMs = durationMs,
                    width = plan.targetWidth,
                    height = plan.targetHeight,
                    codecLabel = if (plan.videoMimeType == MimeTypes.VIDEO_H265) "H.265" else "H.264",
                )
            )
        } catch (t: Throwable) {
            tempFile.delete()
            activeTempFile = null
            Result.failure(t)
        }
    }

    @OptIn(UnstableApi::class)
    private suspend fun runTransformerOnMainThread(
        project: ProjectDocument,
        plan: ExportPlan,
        tempFile: File,
        onProgress: (Int, String) -> Unit,
    ): Result<ExportResult> = suspendCancellableCoroutine { cont ->
        mainHandler.post {
            try {
                val inputMediaItem = MediaItem.fromUri(Uri.parse(project.sourceVideo.uriString))
                val overlay = CompositorBitmapOverlay(project, compositor)
                val videoEffects = buildList {
                    if (plan.targetHeight != project.sourceVideo.displayHeight) {
                        add(Presentation.createForHeight(plan.targetHeight))
                    }
                    add(OverlayEffect(listOf(overlay)))
                }

                val editedItem = EditedMediaItem.Builder(inputMediaItem)
                    .setRemoveAudio(!plan.includeAudio)
                    .setEffects(Effects(emptyList(), videoEffects))
                    .build()

                val encoderFactory = DefaultEncoderFactory.Builder(context)
                    .setRequestedVideoEncoderSettings(
                        VideoEncoderSettings.Builder()
                            .setBitrate(plan.targetVideoBitrateBps)
                            .build()
                    )
                    .build()

                val listener = object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        activeTransformer = null
                        if (cont.isActive) cont.resume(Result.success(exportResult))
                    }

                    override fun onError(
                        composition: Composition,
                        exportResult: ExportResult,
                        exportException: ExportException,
                    ) {
                        activeTransformer = null
                        if (cont.isActive) cont.resume(Result.failure(exportException))
                    }
                }

                val transformer = Transformer.Builder(context)
                    .setVideoMimeType(plan.videoMimeType)
                    .setAudioMimeType(MimeTypes.AUDIO_AAC)
                    .setEncoderFactory(encoderFactory)
                    .addListener(listener)
                    .build()

                activeTransformer = transformer
                transformer.start(editedItem, tempFile.absolutePath)

                val progressHolder = ProgressHolder()
                val pollRunnable = object : Runnable {
                    override fun run() {
                        val current = activeTransformer ?: return
                        val state = current.getProgress(progressHolder)
                        if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                            val pct = progressHolder.progress.coerceIn(1, 94)
                            onProgress(pct, "Burning subtitles & encoding ($pct%)…")
                        }
                        if (state != Transformer.PROGRESS_STATE_NOT_STARTED && activeTransformer != null) {
                            mainHandler.postDelayed(this, 350L)
                        }
                    }
                }
                mainHandler.postDelayed(pollRunnable, 350L)

                cont.invokeOnCancellation {
                    cancelActiveExport()
                }
            } catch (t: Throwable) {
                activeTransformer = null
                if (cont.isActive) cont.resume(Result.failure(t))
            }
        }
    }

    private suspend fun verifyOutputVideo(file: File): Boolean = withContext(Dispatchers.IO) {
        if (!file.exists() || file.length() < 1024L) return@withContext false
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.absolutePath)
            val hasVideo = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO)
            val dur = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            hasVideo == "yes" && dur > 0L
        } catch (_: Throwable) {
            false
        } finally {
            runCatching { retriever.release() }
        }
    }

    private suspend fun verifiedDurationMs(uri: Uri, fallbackMs: Long): Long = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: fallbackMs
        } catch (_: Throwable) {
            fallbackMs
        } finally {
            runCatching { retriever.release() }
        }
    }

    private data class CommittedFile(val uri: Uri, val sizeBytes: Long, val locationLabel: String)

    private suspend fun commitOutputFile(
        sourceFile: File,
        fileName: String,
        customDestinationUri: Uri?,
    ): CommittedFile = withContext(Dispatchers.IO) {
        val fileSize = sourceFile.length()
        if (customDestinationUri != null) {
            context.contentResolver.openOutputStream(customDestinationUri)?.use { out ->
                sourceFile.inputStream().use { input -> input.copyTo(out) }
            } ?: error("Unable to write to chosen destination.")
            return@withContext CommittedFile(customDestinationUri, fileSize, "Custom Destination")
        }

        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/SubBurn Studio")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
        }

        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }

        val targetUri = resolver.insert(collection, values)
            ?: error("Failed to create MediaStore output entry.")

        try {
            resolver.openOutputStream(targetUri)?.use { out ->
                sourceFile.inputStream().use { input -> input.copyTo(out) }
            } ?: error("Failed to open MediaStore output stream.")

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val doneValues = ContentValues().apply {
                    put(MediaStore.Video.Media.IS_PENDING, 0)
                }
                resolver.update(targetUri, doneValues, null, null)
            }
            CommittedFile(targetUri, fileSize, "Movies/SubBurn Studio")
        } catch (t: Throwable) {
            runCatching { resolver.delete(targetUri, null, null) }
            throw t
        }
    }

    @OptIn(UnstableApi::class)
    private class CompositorBitmapOverlay(
        private val project: ProjectDocument,
        private val compositor: BurnInCompositor,
    ) : BitmapOverlay() {
        private var reusableBitmap: Bitmap? = null
        private var reusableCanvas: Canvas? = null
        private var frameW = project.sourceVideo.displayWidth.coerceAtLeast(16)
        private var frameH = project.sourceVideo.displayHeight.coerceAtLeast(16)

        override fun configure(videoSize: Size) {
            super.configure(videoSize)
            frameW = videoSize.width.coerceAtLeast(16)
            frameH = videoSize.height.coerceAtLeast(16)
            reusableBitmap?.recycle()
            val bmp = Bitmap.createBitmap(frameW, frameH, Bitmap.Config.ARGB_8888)
            reusableBitmap = bmp
            reusableCanvas = Canvas(bmp)
        }

        override fun getBitmap(presentationTimeUs: Long): Bitmap {
            val bmp = reusableBitmap ?: Bitmap.createBitmap(frameW, frameH, Bitmap.Config.ARGB_8888).also {
                reusableBitmap = it
                reusableCanvas = Canvas(it)
            }
            val canvas = reusableCanvas!!
            canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
            compositor.renderFrameOverlays(
                canvas = canvas,
                width = frameW,
                height = frameH,
                project = project,
                timeMs = presentationTimeUs / 1000L,
                includeSafeAreaGuides = false,
            )
            return bmp
        }

        override fun release() {
            super.release()
            reusableBitmap?.recycle()
            reusableBitmap = null
            reusableCanvas = null
        }
    }
}

class ExportCancelledException : Exception("Export cancelled by user")
