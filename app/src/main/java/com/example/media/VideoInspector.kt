package com.example.media

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.StatFs
import android.provider.OpenableColumns
import com.example.model.VideoSourceInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

class VideoInspector(private val context: Context) {

    suspend fun inspect(uri: Uri): VideoSourceInfo = withContext(Dispatchers.IO) {
        val displayName = resolveDisplayName(uri) ?: "imported_video.mp4"
        val fileSize = resolveFileSize(uri)
        val mimeType = context.contentResolver.getType(uri) ?: guessMimeFromName(displayName)
        val container = resolveContainerLabel(displayName, mimeType)

        if (!canOpenUri(uri)) {
            return@withContext VideoSourceInfo(
                uriString = uri.toString(),
                displayName = displayName,
                mimeType = mimeType,
                containerFormat = container,
                fileSizeBytes = fileSize,
                isSupported = false,
                compatibilityIssue = "Cannot access the selected video file. Permission may have been revoked or the file was moved.",
            )
        }

        val extractor = MediaExtractor()
        var videoMime = ""
        var audioMime = ""
        var width = 0
        var height = 0
        var frameRate = 30f
        var durationMs = 0L
        var videoBitrate = 0L
        var audioBitrate = 0L
        var rotation = 0
        var audioStreams = 0
        var hasVideoTrack = false

        try {
            extractor.setDataSource(context, uri, null)
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val trackMime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (trackMime.startsWith("video/") && !hasVideoTrack) {
                    hasVideoTrack = true
                    videoMime = trackMime
                    width = format.getIntOrDefault(MediaFormat.KEY_WIDTH, 0)
                    height = format.getIntOrDefault(MediaFormat.KEY_HEIGHT, 0)
                    frameRate = format.getFloatOrInt(MediaFormat.KEY_FRAME_RATE, 30f)
                    if (format.containsKey(MediaFormat.KEY_DURATION)) {
                        durationMs = maxOf(durationMs, format.getLong(MediaFormat.KEY_DURATION) / 1000L)
                    }
                    if (format.containsKey(MediaFormat.KEY_BIT_RATE)) {
                        videoBitrate = format.getInteger(MediaFormat.KEY_BIT_RATE).toLong()
                    }
                    if (format.containsKey(MediaFormat.KEY_ROTATION)) {
                        rotation = format.getInteger(MediaFormat.KEY_ROTATION)
                    }
                } else if (trackMime.startsWith("audio/")) {
                    audioStreams++
                    if (audioMime.isEmpty()) {
                        audioMime = trackMime
                        if (format.containsKey(MediaFormat.KEY_BIT_RATE)) {
                            audioBitrate = format.getInteger(MediaFormat.KEY_BIT_RATE).toLong()
                        }
                    }
                }
            }
        } catch (t: Throwable) {
            return@withContext VideoSourceInfo(
                uriString = uri.toString(),
                displayName = displayName,
                mimeType = mimeType,
                containerFormat = container,
                fileSizeBytes = fileSize,
                isSupported = false,
                compatibilityIssue = "Unsupported container or unreadable media stream (${t.localizedMessage ?: "extractor error"}).",
            )
        } finally {
            runCatching { extractor.release() }
        }

        // Supplement missing metadata with MediaMetadataRetriever
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            if (durationMs <= 0L) {
                durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L
            }
            if (width <= 0 || height <= 0) {
                width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                    ?.toIntOrNull() ?: 0
                height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                    ?.toIntOrNull() ?: 0
            }
            if (rotation == 0) {
                rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                    ?.toIntOrNull() ?: 0
            }
            if (videoBitrate <= 0L) {
                val totalBitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                    ?.toLongOrNull() ?: 0L
                if (totalBitrate > 0L) {
                    videoBitrate = (totalBitrate - audioBitrate).coerceAtLeast(totalBitrate * 85 / 100)
                }
            }
        } catch (_: Throwable) {
            // Keep MediaExtractor results
        } finally {
            runCatching { retriever.release() }
        }

        if (videoBitrate <= 0L && fileSize > 0L && durationMs > 0L) {
            val totalBps = (fileSize * 8L * 1000L) / durationMs
            val estimatedAudio = if (audioStreams > 0) audioBitrate.takeIf { it > 0 } ?: 128_000L else 0L
            videoBitrate = (totalBps - estimatedAudio).coerceAtLeast(300_000L)
        }

        val decoderSupported = hasVideoTrack && isDecoderAvailable(videoMime)
        val audioSupported = audioMime.isEmpty() || isDecoderAvailable(audioMime)

        val issue = when {
            !hasVideoTrack -> "No video stream found in '$displayName'."
            width <= 0 || height <= 0 -> "Could not determine valid video dimensions."
            !decoderSupported -> "Video codec '$videoMime' is not supported by this device's media decoders."
            !audioSupported -> "Audio codec '$audioMime' cannot be decoded on this device (video can still be processed muted)."
            else -> null
        }

        VideoSourceInfo(
            uriString = uri.toString(),
            displayName = displayName,
            mimeType = mimeType,
            containerFormat = container,
            videoCodec = friendlyCodecName(videoMime),
            audioCodec = if (audioMime.isEmpty()) "None" else friendlyCodecName(audioMime),
            width = width.coerceAtLeast(16),
            height = height.coerceAtLeast(16),
            frameRate = frameRate.coerceIn(1f, 240f),
            durationMs = durationMs,
            videoBitrateBps = videoBitrate,
            audioBitrateBps = if (audioBitrate > 0L) audioBitrate else if (audioStreams > 0) 128_000L else 0L,
            fileSizeBytes = fileSize,
            rotationDegrees = ((rotation % 360) + 360) % 360,
            audioStreamCount = audioStreams,
            isSupported = hasVideoTrack && decoderSupported && width > 0 && height > 0,
            compatibilityIssue = issue,
        )
    }

    suspend fun extractThumbnail(uri: Uri, atTimeUs: Long = 1_000_000L): Bitmap? =
        withContext(Dispatchers.IO) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                val raw = retriever.getFrameAtTime(atTimeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.frameAtTime
                    ?: return@withContext null
                val maxSide = 480
                if (raw.width <= maxSide && raw.height <= maxSide) return@withContext raw
                val scale = minOf(maxSide.toFloat() / raw.width, maxSide.toFloat() / raw.height)
                val scaled = Bitmap.createScaledBitmap(
                    raw,
                    (raw.width * scale).toInt().coerceAtLeast(1),
                    (raw.height * scale).toInt().coerceAtLeast(1),
                    true
                )
                if (scaled != raw) raw.recycle()
                scaled
            } catch (_: Throwable) {
                null
            } finally {
                runCatching { retriever.release() }
            }
        }

    fun canOpenUri(uri: Uri): Boolean {
        return try {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
        } catch (_: Throwable) {
            false
        }
    }

    fun getAvailableStorageBytes(): Long {
        return try {
            val stat = StatFs(context.filesDir.absolutePath)
            stat.availableBytes
        } catch (_: Throwable) {
            context.filesDir.usableSpace
        }
    }

    fun isEncoderSupported(mimeType: String): Boolean {
        val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        return list.codecInfos.any { info ->
            info.isEncoder && info.supportedTypes.any { it.equals(mimeType, ignoreCase = true) }
        }
    }

    private fun isDecoderAvailable(mimeType: String): Boolean {
        if (mimeType.isBlank()) return false
        val list = MediaCodecList(MediaCodecList.ALL_CODECS)
        return list.codecInfos.any { info ->
            !info.isEncoder && info.supportedTypes.any { it.equals(mimeType, ignoreCase = true) }
        }
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) c.getString(idx) else null
                } else null
            }
        }.getOrNull() ?: uri.lastPathSegment
    }

    private fun resolveFileSize(uri: Uri): Long {
        val queried = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.SIZE)
                    if (idx >= 0 && !c.isNull(idx)) c.getLong(idx) else 0L
                } else 0L
            }
        }.getOrNull() ?: 0L
        if (queried > 0L) return queried
        return runCatching {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length.coerceAtLeast(0L) } ?: 0L
        }.getOrDefault(0L)
    }

    private fun guessMimeFromName(name: String): String {
        return when (name.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
            "mp4", "m4v" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "mov" -> "video/quicktime"
            "webm" -> "video/webm"
            "avi" -> "video/x-msvideo"
            "3gp" -> "video/3gpp"
            "flv" -> "video/x-flv"
            else -> "video/*"
        }
    }

    private fun resolveContainerLabel(fileName: String, mime: String): String {
        val ext = fileName.substringAfterLast('.', "").uppercase(Locale.ROOT)
        if (ext in listOf("MP4", "MKV", "MOV", "AVI", "WEBM", "M4V", "3GP", "FLV")) return ext
        return when {
            mime.contains("matroska") -> "MKV"
            mime.contains("quicktime") -> "MOV"
            mime.contains("webm") -> "WEBM"
            mime.contains("3gpp") -> "3GP"
            mime.contains("msvideo") -> "AVI"
            mime.contains("flv") -> "FLV"
            else -> "MP4"
        }
    }

    private fun friendlyCodecName(mime: String): String {
        return when (mime.lowercase(Locale.ROOT)) {
            "video/avc" -> "H.264 (AVC)"
            "video/hevc" -> "H.265 (HEVC)"
            "video/x-vnd.on2.vp8" -> "VP8"
            "video/x-vnd.on2.vp9" -> "VP9"
            "video/av01" -> "AV1"
            "video/mp4v-es" -> "MPEG-4"
            "audio/mp4a-latm" -> "AAC"
            "audio/mpeg" -> "MP3"
            "audio/opus" -> "Opus"
            "audio/vorbis" -> "Vorbis"
            "audio/flac" -> "FLAC"
            else -> mime
        }
    }

    private fun MediaFormat.getIntOrDefault(key: String, default: Int): Int {
        return if (containsKey(key)) getInteger(key) else default
    }

    private fun MediaFormat.getFloatOrInt(key: String, default: Float): Float {
        if (!containsKey(key)) return default
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                when (getValueTypeForKey(key)) {
                    MediaFormat.TYPE_FLOAT -> getFloat(key)
                    MediaFormat.TYPE_INTEGER -> getInteger(key).toFloat()
                    else -> default
                }
            } else {
                runCatching { getFloat(key) }.getOrElse { getInteger(key).toFloat() }
            }
        }.getOrDefault(default)
    }
}
