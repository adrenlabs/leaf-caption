package com.renderleaf.leafcaption.transcription

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.StatFs
import com.renderleaf.leafcaption.domain.AppError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Decodes the audio track from a local video into 16 kHz mono normalized FloatArray PCM
 * for offline on-device transcription with sherpa-onnx. No FFmpegKit, no network.
 */
class AudioExtractor(private val context: Context) {

    suspend fun extractMono16kPcm(videoUri: Uri): Result<FloatArray> = withContext(Dispatchers.IO) {
        if (!hasEnoughStorage()) {
            return@withContext Result.failure(AppError.LowStorage)
        }

        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        val pcm16kChunks = mutableListOf<ShortArray>()
        var totalSamples = 0

        return@withContext try {
            extractor.setDataSource(context, videoUri, null)
            val audioTrackIndex = findAudioTrackIndex(extractor)
                ?: return@withContext Result.failure(AppError.NoAudioTrack)

            extractor.selectTrack(audioTrackIndex)
            val inputFormat = extractor.getTrackFormat(audioTrackIndex)
            val inputMime = inputFormat.getString(MediaFormat.KEY_MIME)
                ?: return@withContext Result.failure(AppError.UnsupportedVideo)

            var actualSampleRate = inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var actualChannels = inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)

            decoder = MediaCodec.createDecoderByType(inputMime).apply {
                configure(inputFormat, null, null, 0)
                start()
            }

            val info = MediaCodec.BufferInfo()
            var extractorDone = false
            var decoderDone = false

            while (!decoderDone) {
                if (!extractorDone) {
                    val inIdx = decoder.dequeueInputBuffer(TIMEOUT_US)
                    if (inIdx >= 0) {
                        val inBuf = decoder.getInputBuffer(inIdx) ?: continue
                        val sampleSize = extractor.readSampleData(inBuf, 0)
                        if (sampleSize < 0) {
                            decoder.queueInputBuffer(
                                inIdx,
                                0,
                                0,
                                0L,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                            )
                            extractorDone = true
                        } else {
                            decoder.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }

                val outIdx = decoder.dequeueOutputBuffer(info, TIMEOUT_US)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFormat = decoder.outputFormat
                        if (outFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            actualSampleRate = outFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (outFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            actualChannels = outFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        }
                    }

                    outIdx >= 0 -> {
                        val pcmBuffer = decoder.getOutputBuffer(outIdx)
                        val isEos = (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        if (pcmBuffer != null && info.size > 0) {
                            pcmBuffer.position(info.offset)
                            pcmBuffer.limit(info.offset + info.size)
                            val chunk = downmixAndResampleToMono16k(
                                pcmBuffer = pcmBuffer,
                                channels = actualChannels.coerceAtLeast(1),
                                sourceSampleRate = actualSampleRate.coerceAtLeast(1),
                                targetSampleRate = TARGET_SAMPLE_RATE,
                            )
                            if (chunk.isNotEmpty()) {
                                pcm16kChunks.add(chunk)
                                totalSamples += chunk.size
                            }
                        }
                        decoder.releaseOutputBuffer(outIdx, false)
                        if (isEos) decoderDone = true
                    }
                }
            }

            if (totalSamples == 0) {
                Result.failure(AppError.AudioExtractionFailed("No audio samples decoded"))
            } else {
                val samples = FloatArray(totalSamples)
                var offset = 0
                for (chunk in pcm16kChunks) {
                    for (sample in chunk) {
                        samples[offset++] = sample / 32768.0f
                    }
                }
                Result.success(samples)
            }
        } catch (_: Exception) {
            Result.failure(AppError.AudioExtractionFailed())
        } finally {
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun findAudioTrackIndex(extractor: MediaExtractor): Int? {
        for (i in 0 until extractor.trackCount) {
            val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: continue
            if (mime.startsWith("audio/")) return i
        }
        return null
    }

    private fun downmixAndResampleToMono16k(
        pcmBuffer: ByteBuffer,
        channels: Int,
        sourceSampleRate: Int,
        targetSampleRate: Int,
    ): ShortArray {
        val shortCount = pcmBuffer.remaining() / 2
        val frameCount = shortCount / channels
        if (frameCount <= 0) return ShortArray(0)

        val ordered = pcmBuffer.order(ByteOrder.LITTLE_ENDIAN)
        val monoSource = ShortArray(frameCount)
        for (f in 0 until frameCount) {
            var sum = 0
            for (c in 0 until channels) {
                sum += ordered.short.toInt()
            }
            monoSource[f] = (sum / channels).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }

        return if (sourceSampleRate == targetSampleRate) {
            monoSource
        } else {
            val outFrames = ((frameCount.toLong() * targetSampleRate) / sourceSampleRate).toInt().coerceAtLeast(1)
            val ratio = sourceSampleRate.toDouble() / targetSampleRate.toDouble()
            ShortArray(outFrames) { i ->
                val srcPos = i * ratio
                val idx0 = srcPos.toInt().coerceIn(0, monoSource.lastIndex)
                val idx1 = (idx0 + 1).coerceIn(0, monoSource.lastIndex)
                val frac = srcPos - idx0
                val sample = monoSource[idx0] + (monoSource[idx1] - monoSource[idx0]) * frac
                sample.toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
        }
    }

    private fun hasEnoughStorage(): Boolean = runCatching {
        val stat = StatFs(context.cacheDir.absolutePath)
        stat.availableBytes >= MIN_FREE_BYTES
    }.getOrDefault(true)

    companion object {
        const val TARGET_SAMPLE_RATE = 16_000
        private const val TIMEOUT_US = 10_000L
        private const val MIN_FREE_BYTES = 20L * 1024L * 1024L
    }
}
