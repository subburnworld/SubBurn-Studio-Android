package com.example.export

import com.example.model.ExportMode
import com.example.model.ExportSettings
import com.example.model.ResolutionPreset
import com.example.model.TimecodeFormatter
import com.example.model.VideoCodecOption
import com.example.model.VideoSourceInfo
import kotlin.math.roundToInt
import kotlin.math.roundToLong

data class ExportPlan(
    val targetWidth: Int,
    val targetHeight: Int,
    val targetFps: Float,
    val targetVideoBitrateBps: Int,
    val targetAudioBitrateBps: Int,
    val includeAudio: Boolean,
    val videoMimeType: String,
    val estimatedOutputBytes: Long,
    val isSubstantiallyLargerThanSource: Boolean,
    val sizeWarning: String?,
)

object BitrateEstimator {

    fun buildExportPlan(
        source: VideoSourceInfo,
        settings: ExportSettings,
        hevcSupported: Boolean = true,
    ): ExportPlan {
        val srcW = source.displayWidth.coerceAtLeast(16)
        val srcH = source.displayHeight.coerceAtLeast(16)
        val srcFps = source.frameRate.coerceIn(10f, 120f)
        val durationSec = (source.durationMs.coerceAtLeast(1000L)) / 1000.0

        val effectiveCodec = if (settings.codec == VideoCodecOption.H265 && hevcSupported) {
            VideoCodecOption.H265
        } else {
            VideoCodecOption.H264
        }

        // Resolve target resolution without unnecessary upscaling in Original-like or Size-conscious modes
        val (outW, outH) = when (settings.mode) {
            ExportMode.ORIGINAL_LIKE -> srcW to srcH
            ExportMode.SIZE_CONSCIOUS -> {
                val shortSide = minOf(srcW, srcH)
                if (shortSide > 1080) scaleKeepingAspect(srcW, srcH, 1080) else srcW to srcH
            }
            ExportMode.ADVANCED -> {
                val targetShort = settings.resolutionPreset.targetShortEdge
                if (targetShort == null || settings.resolutionPreset == ResolutionPreset.ORIGINAL) {
                    srcW to srcH
                } else {
                    scaleKeepingAspect(srcW, srcH, targetShort)
                }
            }
        }

        // Make sure dimensions are even for MediaCodec encoders
        val evenW = (outW / 2) * 2
        val evenH = (outH / 2) * 2

        val outFps = when (settings.mode) {
            ExportMode.ORIGINAL_LIKE -> srcFps
            ExportMode.SIZE_CONSCIOUS -> minOf(srcFps, 30f)
            ExportMode.ADVANCED -> settings.frameRateOption.fps?.toFloat() ?: srcFps
        }

        // Determine sensible source-matched video bitrate
        val sourceBitrate = source.videoBitrateBps.takeIf { it > 0L }
            ?: estimateFallbackBitrateForResolution(srcW, srcH, srcFps)

        // If source was already HEVC/VP9/AV1 and we encode to H.264, allow slight headroom (1.15x) so quality matches without blowing up 10x
        val sourceIsHighEfficiency = source.videoCodec.contains("H.265", ignoreCase = true) ||
            source.videoCodec.contains("HEVC", ignoreCase = true) ||
            source.videoCodec.contains("VP9", ignoreCase = true) ||
            source.videoCodec.contains("AV1", ignoreCase = true)

        val codecFactor = when {
            effectiveCodec == VideoCodecOption.H265 && !sourceIsHighEfficiency -> 0.72f
            effectiveCodec == VideoCodecOption.H264 && sourceIsHighEfficiency -> 1.15f
            else -> 1.0f
        }

        val pixelScale = (evenW.toDouble() * evenH.toDouble()) / (srcW.toDouble() * srcH.toDouble()).coerceAtLeast(1.0)
        val fpsScale = (outFps / srcFps).coerceIn(0.4f, 1.5f)

        // Cap maximum bitrate to avoid bloated 15-20GB files on mobile hardware encoders
        val maxSaneBitrate = estimateMaxSaneBitrate(evenW, evenH, outFps, effectiveCodec)
        val minSaneBitrate = estimateMinSaneBitrate(evenW, evenH)

        val rawTargetBitrate = when (settings.mode) {
            ExportMode.ORIGINAL_LIKE -> {
                (sourceBitrate * codecFactor).roundToLong()
            }
            ExportMode.SIZE_CONSCIOUS -> {
                val base = (sourceBitrate * pixelScale * fpsScale * 0.62 * codecFactor).roundToLong()
                minOf(base, (maxSaneBitrate * 0.65).roundToLong())
            }
            ExportMode.ADVANCED -> {
                val customKbps = settings.customVideoBitrateKbps
                if (customKbps != null && customKbps > 0) {
                    customKbps * 1000L
                } else {
                    (sourceBitrate * pixelScale * fpsScale * settings.qualityPreset.bitrateScale * codecFactor).roundToLong()
                }
            }
        }

        val finalVideoBitrate = if (settings.mode == ExportMode.ADVANCED && settings.customVideoBitrateKbps != null) {
            rawTargetBitrate.coerceIn(250_000L, 120_000_000L).toInt()
        } else {
            rawTargetBitrate.coerceIn(minSaneBitrate, maxSaneBitrate).toInt()
        }

        val includeAudio = settings.includeAudio && source.audioStreamCount > 0
        val sourceAudioBps = source.audioBitrateBps.takeIf { it > 0L }?.toInt() ?: 128_000
        val finalAudioBitrate = when {
            !includeAudio -> 0
            settings.mode == ExportMode.ORIGINAL_LIKE -> sourceAudioBps.coerceIn(64_000, 256_000)
            settings.mode == ExportMode.SIZE_CONSCIOUS -> minOf(sourceAudioBps, 128_000).coerceAtLeast(64_000)
            else -> (settings.audioBitrateKbps * 1000).coerceIn(64_000, 320_000)
        }

        val totalBps = finalVideoBitrate.toDouble() + finalAudioBitrate.toDouble()
        val estimatedBytes = ((totalBps * durationSec) / 8.0 * 1.02).roundToLong() // +2% MP4 muxer overhead

        val srcSize = source.fileSizeBytes
        val substantiallyLarger = srcSize > 0L && estimatedBytes > (srcSize * 1.30).toLong()
        val warning = if (substantiallyLarger) {
            "Estimated output (${TimecodeFormatter.formatBytes(estimatedBytes)}) is substantially larger than source (${TimecodeFormatter.formatBytes(srcSize)}). Consider Size-conscious mode, H.265, or lowering bitrate."
        } else null

        return ExportPlan(
            targetWidth = evenW,
            targetHeight = evenH,
            targetFps = outFps,
            targetVideoBitrateBps = finalVideoBitrate,
            targetAudioBitrateBps = finalAudioBitrate,
            includeAudio = includeAudio,
            videoMimeType = effectiveCodec.mimeType,
            estimatedOutputBytes = estimatedBytes,
            isSubstantiallyLargerThanSource = substantiallyLarger,
            sizeWarning = warning,
        )
    }

    private fun scaleKeepingAspect(srcW: Int, srcH: Int, targetShortSide: Int): Pair<Int, Int> {
        val currentShort = minOf(srcW, srcH)
        if (currentShort <= 0) return srcW to srcH
        val scale = targetShortSide.toFloat() / currentShort.toFloat()
        val newW = (srcW * scale).roundToInt().coerceAtLeast(16)
        val newH = (srcH * scale).roundToInt().coerceAtLeast(16)
        return newW to newH
    }

    private fun estimateFallbackBitrateForResolution(w: Int, h: Int, fps: Float): Long {
        val pixelsPerSec = w.toLong() * h.toLong() * fps.toLong()
        // ~0.10 bits per pixel for clean H.264
        return (pixelsPerSec * 0.10).roundToLong().coerceIn(800_000L, 25_000_000L)
    }

    private fun estimateMaxSaneBitrate(w: Int, h: Int, fps: Float, codec: VideoCodecOption): Long {
        val pixelsPerSec = w.toDouble() * h.toDouble() * fps.toDouble()
        val maxBpp = if (codec == VideoCodecOption.H265) 0.13 else 0.18
        return (pixelsPerSec * maxBpp).roundToLong().coerceIn(2_500_000L, 45_000_000L)
    }

    private fun estimateMinSaneBitrate(w: Int, h: Int): Long {
        val pixels = w.toLong() * h.toLong()
        return when {
            pixels >= 3840L * 2160L -> 8_000_000L
            pixels >= 1920L * 1080L -> 1_800_000L
            pixels >= 1280L * 720L -> 900_000L
            else -> 400_000L
        }
    }
}
