package com.renderleaf.leafcaption.transcription

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.StatFs
import com.renderleaf.leafcaption.domain.AppError
import com.renderleaf.leafcaption.domain.AudioChunk
import com.renderleaf.leafcaption.domain.PcmChunker
import com.renderleaf.leafcaption.domain.StreamingPcmResampler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Streams decoded audio from a local video as bounded-memory 16 kHz mono [AudioChunk] windows
 * using continuous resampling across decoder buffer boundaries. No FFmpegKit, no network.
 */
class AudioExtractor(private val context: Context) {

    suspend fun extractChunks(
        videoUri: Uri,
        onChunk: suspend (AudioChunk) -> Unit,
    ): Result<Int> = withContext(Dispatchers.IO) {
        if (!hasEnoughStorage()) {
            return@withContext Result.failure(AppError.LowStorage)
        }

        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        val chunker = PcmChunker(sampleRateHz = TARGET_SAMPLE_RATE)
        var resampler: StreamingPcmResampler? = null
        var resamplerSourceRate = -1
        var emittedChunks = 0

        return@withContext try {
            extractor.setDataSource(context, videoUri, null)
            val audioTrackIndex = findAudioTrackIndex(extractor)
                ?: return@withContext Result.failure(AppError.NoAudioTrack)

            extractor.selectTrack(audioTrackIndex)
            val inputFormat = extractor.getTrackFormat(audioTrackIndex)
            val inputMime = inputFormat.getString(MediaFormat.KEY_MIME)
                ?: return@withContext Result.failure(AppError.UnsupportedVideo)

            var actualSampleRate = inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(1)
            var actualChannels = inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
            resampler = StreamingPcmResampler(actualSampleRate, TARGET_SAMPLE_RATE)
            resamplerSourceRate = actualSampleRate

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
                            actualSampleRate = outFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(1)
                        }
                        if (outFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            actualChannels = outFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                        }
                        if (actualSampleRate != resamplerSourceRate) {
                            resampler = StreamingPcmResampler(actualSampleRate, TARGET_SAMPLE_RATE)
                            resamplerSourceRate = actualSampleRate
                        }
                    }

                    outIdx >= 0 -> {
                        val pcmBuffer = decoder.getOutputBuffer(outIdx)
                        val isEos = (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        if (pcmBuffer != null && info.size > 0) {
                            pcmBuffer.position(info.offset)
                            pcmBuffer.limit(info.offset + info.size)
                            val monoShort = downmixToMono(pcmBuffer, actualChannels)
                            val resampled = resampler?.process(monoShort) ?: FloatArray(0)
                            if (resampled.isNotEmpty()) {
                                chunker.append(resampled) { chunk ->
                                    emittedChunks += 1
                                    onChunk(chunk)
                                }
                            }
                        }
                        decoder.releaseOutputBuffer(outIdx, false)
                        if (isEos) decoderDone = true
                    }
                }
            }

            chunker.flush { chunk ->
                emittedChunks += 1
                onChunk(chunk)
            }

            if (emittedChunks == 0) {
                Result.failure(AppError.AudioExtractionFailed("No audio samples decoded"))
            } else {
                Result.success(emittedChunks)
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

    private fun downmixToMono(pcmBuffer: ByteBuffer, channels: Int): ShortArray {
        val shortCount = pcmBuffer.remaining() / 2
        val frameCount = shortCount / channels
        if (frameCount <= 0) return ShortArray(0)

        val ordered = pcmBuffer.order(ByteOrder.LITTLE_ENDIAN)
        return ShortArray(frameCount) {
            var sum = 0
            for (c in 0 until channels) {
                sum += ordered.short.toInt()
            }
            (sum / channels).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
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
