package com.example.media

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.nio.ByteOrder
import kotlin.math.abs

class WaveformExtractor(private val context: Context) {

    /**
     * Incrementally decodes PCM audio samples in bounded memory and downsamples
     * into [bucketCount] normalized peak values in 0f..1f.
     * For long videos, uses sparse window sampling across time so extraction stays fast.
     */
    suspend fun extractPeaks(
        uri: Uri,
        durationMs: Long,
        bucketCount: Int = 360,
    ): List<Float> = withContext(Dispatchers.IO) {
        if (durationMs <= 0L || bucketCount <= 0) return@withContext emptyList()
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            var audioTrackIndex = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    audioFormat = fmt
                    break
                }
            }
            if (audioTrackIndex == -1 || audioFormat == null) return@withContext emptyList()
            val mime = audioFormat.getString(MediaFormat.KEY_MIME) ?: return@withContext emptyList()
            extractor.selectTrack(audioTrackIndex)

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(audioFormat, null, null, 0)
            codec.start()

            val peaks = FloatArray(bucketCount)
            val bufferInfo = MediaCodec.BufferInfo()

            // For videos longer than 3 minutes, sample windows per bucket group so we don't decode 30+ min of audio synchronously
            val sparseMode = durationMs > 180_000L
            val windowStepUs = if (sparseMode) (durationMs * 1000L) / 90L else 0L
            var currentWindowIndex = 0
            var framesInCurrentWindow = 0

            var inputDone = false
            var outputDone = false
            var maxObserved = 0.001f

            while (!outputDone) {
                currentCoroutineContext().ensureActive()

                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(5_000L)
                    if (inIdx >= 0) {
                        val inBuffer = codec.getInputBuffer(inIdx)
                        if (inBuffer != null) {
                            val sampleSize = extractor.readSampleData(inBuffer, 0)
                            if (sampleSize < 0) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                val ptsUs = extractor.sampleTime
                                codec.queueInputBuffer(inIdx, 0, sampleSize, ptsUs, 0)
                                if (sparseMode) {
                                    framesInCurrentWindow++
                                    if (framesInCurrentWindow >= 6) {
                                        currentWindowIndex++
                                        val nextSeekUs = currentWindowIndex * windowStepUs
                                        if (nextSeekUs >= durationMs * 1000L) {
                                            inputDone = true
                                            // Signal EOS on next loop or immediately flush
                                        } else {
                                            extractor.seekTo(nextSeekUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                                            framesInCurrentWindow = 0
                                        }
                                    } else {
                                        extractor.advance()
                                    }
                                } else {
                                    extractor.advance()
                                }
                            }
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(bufferInfo, 5_000L)
                if (outIdx >= 0) {
                    val outBuffer = codec.getOutputBuffer(outIdx)
                    if (outBuffer != null && bufferInfo.size > 0) {
                        val bucketIdx = ((bufferInfo.presentationTimeUs * bucketCount) / (durationMs * 1000L))
                            .toInt()
                            .coerceIn(0, bucketCount - 1)
                        outBuffer.position(bufferInfo.offset)
                        outBuffer.limit(bufferInfo.offset + bufferInfo.size)
                        outBuffer.order(ByteOrder.LITTLE_ENDIAN)
                        val shortBuffer = outBuffer.asShortBuffer()
                        var localPeak = 0f
                        // Step by 4 samples for fast peak scanning
                        var pos = 0
                        val limit = shortBuffer.remaining()
                        while (pos < limit) {
                            val sampleNorm = abs(shortBuffer.get(pos).toInt()) / 32768f
                            if (sampleNorm > localPeak) localPeak = sampleNorm
                            pos += 4
                        }
                        if (localPeak > peaks[bucketIdx]) peaks[bucketIdx] = localPeak
                        if (localPeak > maxObserved) maxObserved = localPeak
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        outputDone = true
                    }
                } else if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER && inputDone) {
                    // Ensure decoder finishes cleanly in sparse mode
                    val eosIdx = codec.dequeueInputBuffer(1_000L)
                    if (eosIdx >= 0) {
                        codec.queueInputBuffer(eosIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    } else {
                        outputDone = true
                    }
                }
            }

            // Fill sparse gaps smoothly by interpolating adjacent non-zero buckets when sparseMode was active
            if (sparseMode) {
                var lastVal = 0f
                for (i in peaks.indices) {
                    if (peaks[i] > 0f) lastVal = peaks[i]
                    else peaks[i] = lastVal * 0.85f
                }
            }

            val normFactor = if (maxObserved > 0.05f) maxObserved else 1f
            peaks.map { (it / normFactor).coerceIn(0.04f, 1.0f) }
        } catch (_: Throwable) {
            emptyList()
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }
}
