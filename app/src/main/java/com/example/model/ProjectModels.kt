package com.example.model

import kotlinx.serialization.Serializable
import java.util.Locale
import java.util.UUID

const val CURRENT_PROJECT_SCHEMA_VERSION = 1

@Serializable
enum class TextAlignMode {
    LEFT,
    CENTER,
    RIGHT
}

@Serializable
enum class AnimationType {
    NONE,
    FADE_IN,
    FADE_OUT,
    FADE_IN_OUT,
    SLIDE_UP,
    SLIDE_DOWN,
    SLIDE_LEFT,
    SLIDE_RIGHT,
    ZOOM_IN,
    ZOOM_OUT
}

@Serializable
data class OverlayAnimation(
    val type: AnimationType = AnimationType.NONE,
    val durationMs: Long = 250L,
    val delayMs: Long = 0L,
    val intensity: Float = 1.0f,
)

@Serializable
data class SubtitleStyle(
    val fontId: String = "builtin:inter",
    val fontSizeSp: Float = 24f,
    val isBold: Boolean = false,
    val isItalic: Boolean = false,
    val textColorArgb: Long = 0xFFFFFFFFL,
    val textOpacity: Float = 1.0f,
    val outlineColorArgb: Long = 0xFF000000L,
    val outlineThicknessPx: Float = 4f,
    val shadowColorArgb: Long = 0xCC000000L,
    val shadowBlurPx: Float = 4f,
    val shadowDistancePx: Float = 2f,
    val backgroundColorArgb: Long = 0xFF000000L,
    val backgroundOpacity: Float = 0.45f,
    val alignment: TextAlignMode = TextAlignMode.CENTER,
    val horizontalPosNorm: Float = 0.5f,
    val verticalPosNorm: Float = 0.86f,
    val lineSpacingMultiplier: Float = 1.18f,
    val letterSpacingEm: Float = 0.0f,
    val maxWidthFraction: Float = 0.88f,
    val animation: OverlayAnimation = OverlayAnimation(),
)

@Serializable
data class SubtitleEntry(
    val id: String = UUID.randomUUID().toString(),
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val styleOverride: SubtitleStyle? = null,
    val assRawTags: String? = null,
    val positionOverrideX: Float? = null,
    val positionOverrideY: Float? = null,
) {
    val durationMs: Long get() = (endMs - startMs).coerceAtLeast(0L)
}

@Serializable
data class TextOverlayItem(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "Text Watermark",
    val text: String = "SubBurn Studio",
    val startMs: Long = 0L,
    val endMs: Long = 5000L,
    val entireVideo: Boolean = true,
    val style: SubtitleStyle = SubtitleStyle(
        fontId = "builtin:plus_jakarta_sans",
        fontSizeSp = 20f,
        isBold = true,
        textColorArgb = 0xFFFFFFFFL,
        textOpacity = 0.85f,
        outlineThicknessPx = 2f,
        backgroundOpacity = 0.0f,
        horizontalPosNorm = 0.82f,
        verticalPosNorm = 0.10f,
    ),
    val rotationDegrees: Float = 0f,
    val zIndex: Int = 1,
    val isLocked: Boolean = false,
    val isVisible: Boolean = true,
)

@Serializable
data class ImageOverlayItem(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "Logo",
    val localAssetPath: String,
    val originalUriString: String = "",
    val startMs: Long = 0L,
    val endMs: Long = 5000L,
    val entireVideo: Boolean = true,
    val centerXNorm: Float = 0.85f,
    val centerYNorm: Float = 0.12f,
    val widthNorm: Float = 0.16f,
    val aspectRatio: Float = 1.0f,
    val opacity: Float = 0.9f,
    val rotationDegrees: Float = 0f,
    val animation: OverlayAnimation = OverlayAnimation(),
    val zIndex: Int = 2,
    val isLocked: Boolean = false,
    val isVisible: Boolean = true,
)

@Serializable
data class VideoSourceInfo(
    val uriString: String,
    val displayName: String,
    val mimeType: String = "video/mp4",
    val containerFormat: String = "MP4",
    val videoCodec: String = "",
    val audioCodec: String = "",
    val width: Int = 1280,
    val height: Int = 720,
    val frameRate: Float = 30f,
    val durationMs: Long = 0L,
    val videoBitrateBps: Long = 0L,
    val audioBitrateBps: Long = 0L,
    val fileSizeBytes: Long = 0L,
    val rotationDegrees: Int = 0,
    val audioStreamCount: Int = 1,
    val isSupported: Boolean = true,
    val compatibilityIssue: String? = null,
) {
    val displayWidth: Int
        get() = if (rotationDegrees == 90 || rotationDegrees == 270) height else width

    val displayHeight: Int
        get() = if (rotationDegrees == 90 || rotationDegrees == 270) width else height

    val displayAspectRatio: Float
        get() = if (displayHeight > 0) displayWidth.toFloat() / displayHeight.toFloat() else 16f / 9f
}

@Serializable
data class TimelineTrackStates(
    val subtitlesLocked: Boolean = false,
    val subtitlesHidden: Boolean = false,
    val textOverlaysLocked: Boolean = false,
    val textOverlaysHidden: Boolean = false,
    val imageOverlaysLocked: Boolean = false,
    val imageOverlaysHidden: Boolean = false,
    val zoomLevel: Float = 1.0f,
    val snapEnabled: Boolean = true,
    val safeGuidesVisible: Boolean = true,
)

@Serializable
enum class ExportMode {
    ORIGINAL_LIKE,
    SIZE_CONSCIOUS,
    ADVANCED
}

@Serializable
enum class ResolutionPreset(val label: String, val targetShortEdge: Int?) {
    ORIGINAL("Original", null),
    HD_720P("720p", 720),
    FHD_1080P("1080p", 1080),
    QHD_1440P("1440p / 2K", 1440),
    UHD_2160P("2160p / 4K", 2160)
}

@Serializable
enum class VideoCodecOption(val label: String, val mimeType: String) {
    H264("H.264 (AVC)", "video/avc"),
    H265("H.265 (HEVC)", "video/hevc")
}

@Serializable
enum class FrameRateOption(val label: String, val fps: Int?) {
    ORIGINAL("Original", null),
    FPS_24("24 FPS", 24),
    FPS_30("30 FPS", 30),
    FPS_60("60 FPS", 60)
}

@Serializable
enum class QualityPreset(val label: String, val bitrateScale: Float) {
    LOW("Low", 0.55f),
    MEDIUM("Medium", 0.80f),
    HIGH("High", 1.0f),
    MAXIMUM("Maximum", 1.35f)
}

@Serializable
data class ExportSettings(
    val mode: ExportMode = ExportMode.ORIGINAL_LIKE,
    val resolutionPreset: ResolutionPreset = ResolutionPreset.ORIGINAL,
    val codec: VideoCodecOption = VideoCodecOption.H264,
    val frameRateOption: FrameRateOption = FrameRateOption.ORIGINAL,
    val qualityPreset: QualityPreset = QualityPreset.HIGH,
    val customVideoBitrateKbps: Int? = null,
    val includeAudio: Boolean = true,
    val audioBitrateKbps: Int = 128,
    val customFileName: String = "",
)

@Serializable
data class ProjectDocument(
    val schemaVersion: Int = CURRENT_PROJECT_SCHEMA_VERSION,
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val sourceVideo: VideoSourceInfo,
    val subtitles: List<SubtitleEntry> = emptyList(),
    val globalSubtitleStyle: SubtitleStyle = SubtitleStyle(),
    val textOverlays: List<TextOverlayItem> = emptyList(),
    val imageOverlays: List<ImageOverlayItem> = emptyList(),
    val trackStates: TimelineTrackStates = TimelineTrackStates(),
    val exportSettings: ExportSettings = ExportSettings(),
    val waveformPeaks: List<Float> = emptyList(),
    val importedFontIds: List<String> = emptyList(),
    val lastPlayheadMs: Long = 0L,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis(),
)

object TimecodeFormatter {
    fun formatMillis(ms: Long, includeMillis: Boolean = true): String {
        val clamped = ms.coerceAtLeast(0L)
        val hours = clamped / 3_600_000L
        val minutes = (clamped % 3_600_000L) / 60_000L
        val seconds = (clamped % 60_000L) / 1_000L
        val millis = clamped % 1_000L
        return if (includeMillis) {
            String.format(Locale.US, "%02d:%02d:%02d.%03d", hours, minutes, seconds, millis)
        } else {
            String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
        }
    }

    fun formatSrtMillis(ms: Long): String {
        val clamped = ms.coerceAtLeast(0L)
        val hours = clamped / 3_600_000L
        val minutes = (clamped % 3_600_000L) / 60_000L
        val seconds = (clamped % 60_000L) / 1_000L
        val millis = clamped % 1_000L
        return String.format(Locale.US, "%02d:%02d:%02d,%03d", hours, minutes, seconds, millis)
    }

    fun parseTimecode(input: String): Long? {
        val trimmed = input.trim().replace(',', '.')
        val parts = trimmed.split(':')
        return try {
            when (parts.size) {
                3 -> {
                    val h = parts[0].toLong()
                    val m = parts[1].toLong()
                    val secParts = parts[2].split('.')
                    val s = secParts[0].toLong()
                    val ms = if (secParts.size > 1) secParts[1].padEnd(3, '0').take(3).toLong() else 0L
                    if (h < 0 || m !in 0..59 || s !in 0..59 || ms !in 0..999) null
                    else (h * 3600_000L) + (m * 60_000L) + (s * 1000L) + ms
                }
                2 -> {
                    val m = parts[0].toLong()
                    val secParts = parts[1].split('.')
                    val s = secParts[0].toLong()
                    val ms = if (secParts.size > 1) secParts[1].padEnd(3, '0').take(3).toLong() else 0L
                    if (m < 0 || s !in 0..59 || ms !in 0..999) null
                    else (m * 60_000L) + (s * 1000L) + ms
                }
                1 -> {
                    val secondsFloat = parts[0].toDouble()
                    if (secondsFloat < 0.0) null else (secondsFloat * 1000.0).toLong()
                }
                else -> null
            }
        } catch (_: NumberFormatException) {
            null
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 MB"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        val gb = mb / 1024.0
        return when {
            gb >= 1.0 -> String.format(Locale.US, "%.2f GB", gb)
            mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
            else -> String.format(Locale.US, "%.0f KB", kb)
        }
    }
}
