package com.renderleaf.leafcaption.transcription

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.StatFs
import com.renderleaf.leafcaption.domain.AppError
import com.renderleaf.leafcaption.domain.AudioChunk
import com.renderleaf.leafcaption.domain.AudioDecodeStats
import com.renderleaf.leafcaption.domain.PcmChunker
import com.renderleaf.leafcaption.domain.PcmEncoding
import com.renderleaf.leafcaption.domain.PcmFrameDecoder
import com.renderleaf.leafcaption.domain.StreamingPcmResampler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * Streams decoded audio from a local video as bounded-memory 16 kHz mono [AudioChunk] windows.
 * Handles all common Android PCM encodings (PCM16, PCM8, PCM_FLOAT, PCM24, PCM32), drains
 * output buffers properly, skips CODEC_CONFIG buffers, and resamples continuously across buffers.
 */
class AudioExtractor(private val context: Context) {

    suspend fun extractChunks(
        videoUri: Uri,
        onChunk: suspend (AudioChunk) -> Unit,
    ): Result<AudioDecodeStats> = withContext(Dispatchers.IO) {
        if (!hasEnoughStorage()) {
            return@withContext Result.failure(AppError.LowStorage)
        }

        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        val chunker = PcmChunker(sampleRateHz = TARGET_SAMPLE_RATE)
        var resampler: StreamingPcmResampler? = null
        var resamplerSourceRate = -1
        var emittedChunks = 0
        var totalSamples16k = 0L
        var peakAmplitude = 0f

        return@withContext try {
            extractor.setDataSource(context, videoUri, null)
            val audioTrackIndex = findAudioTrackIndex(extractor)
                ?: return@withContext Result.failure(AppError.NoAudioTrack)

            extractor.selectTrack(audioTrackIndex)
            val inputFormat = extractor.getTrackFormat(audioTrackIndex)
            val inputMime = inputFormat.getString(MediaFormat.KEY_MIME)
                ?: return@withContext Result.failure(AppError.UnsupportedVideo)

            var actualSampleRate = if (inputFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(1)
            } else {
                DEFAULT_FALLBACK_SAMPLE_RATE
            }
            var actualChannels = if (inputFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
            } else {
                1
            }
            var actualEncoding = if (inputFormat.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                PcmEncoding.fromAndroidEncoding(inputFormat.getInteger(MediaFormat.KEY_PCM_ENCODING))
            } else {
                PcmEncoding.PCM_16BIT
            }

            // Ask MediaCodec for 16-bit PCM where supported; still inspect outputFormat in case the codec ignores it.
            inputFormat.setInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT)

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
                        val inBuf = decoder.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            inBuf.clear()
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
                }

                // Drain all currently available output buffers before queueing the next input.
                var outIdx = decoder.dequeueOutputBuffer(info, TIMEOUT_US)
                while (outIdx >= 0 || outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        val outFormat = decoder.outputFormat
                        if (outFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            actualSampleRate = outFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(1)
                        }
                        if (outFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            actualChannels = outFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                        }
                        if (outFormat.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                            actualEncoding = PcmEncoding.fromAndroidEncoding(
                                outFormat.getInteger(MediaFormat.KEY_PCM_ENCODING),
                            )
                        }
                        if (actualSampleRate != resamplerSourceRate) {
                            resampler = StreamingPcmResampler(actualSampleRate, TARGET_SAMPLE_RATE)
                            resamplerSourceRate = actualSampleRate
                        }
                    } else if (outIdx >= 0) {
                        val pcmBuffer = decoder.getOutputBuffer(outIdx)
                        val isCodecConfig = (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                        val isEos = (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        if (pcmBuffer != null && info.size > 0 && !isCodecConfig) {
                            pcmBuffer.position(info.offset)
                            pcmBuffer.limit(info.offset + info.size)
                            val monoShort = PcmFrameDecoder.decodeToMonoShort(
                                buffer = pcmBuffer,
                                channels = actualChannels,
                                encoding = actualEncoding,
                            )
                            val resampled = resampler?.process(monoShort) ?: FloatArray(0)
                            if (resampled.isNotEmpty()) {
                                totalSamples16k += resampled.size
                                for (sample in resampled) {
                                    val mag = abs(sample)
                                    if (mag > peakAmplitude) peakAmplitude = mag
                                }
                                chunker.append(resampled) { chunk ->
                                    emittedChunks += 1
                                    onChunk(chunk)
                                }
                            }
                        }
                        decoder.releaseOutputBuffer(outIdx, false)
                        if (isEos) {
                            decoderDone = true
                            break
                        }
                    }
                    outIdx = decoder.dequeueOutputBuffer(info, 0L)
                }
            }

            chunker.flush { chunk ->
                emittedChunks += 1
                onChunk(chunk)
            }

            if (emittedChunks == 0 || totalSamples16k == 0L) {
                Result.failure(AppError.AudioExtractionFailed("No audio samples decoded"))
            } else {
                Result.success(
                    AudioDecodeStats(
                        decodedDurationMs = (totalSamples16k * 1000L) / TARGET_SAMPLE_RATE,
                        sourceSampleRateHz = actualSampleRate,
                        sourceChannels = actualChannels,
                        encodingLabel = actualEncoding.label,
                        chunkCount = emittedChunks,
                        peakAmplitude = peakAmplitude,
                    ),
                )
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

    private fun hasEnoughStorage(): Boolean = runCatching {
        val stat = StatFs(context.cacheDir.absolutePath)
        stat.availableBytes >= MIN_FREE_BYTES
    }.getOrDefault(true)

    companion object {
        const val TARGET_SAMPLE_RATE = 16_000
        private const val DEFAULT_FALLBACK_SAMPLE_RATE = 44_100
        private const val TIMEOUT_US = 10_000L
        private const val MIN_FREE_BYTES = 20L * 1024L * 1024L
    }
}
