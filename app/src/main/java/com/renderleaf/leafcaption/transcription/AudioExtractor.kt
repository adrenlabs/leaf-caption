package com.renderleaf.leafcaption.transcription

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.StatFs
import com.renderleaf.leafcaption.domain.AppError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Extracts the audio track from a video and transcodes it to compressed mono AAC-LC (.m4a)
 * suitable for uploading to speech transcription APIs without using WAV or FFmpegKit.
 */
class AudioExtractor(private val context: Context) {

    suspend fun extractCompressedMonoAudio(videoUri: Uri): Result<File> = withContext(Dispatchers.IO) {
        val outputDir = File(context.cacheDir, "audio_upload").apply { mkdirs() }
        if (!hasEnoughStorage(outputDir)) {
            return@withContext Result.failure(AppError.LowStorage)
        }

        val outputFile = File(outputDir, "mono_${System.currentTimeMillis()}.m4a")
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        var encoder: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false

        return@withContext try {
            extractor.setDataSource(context, videoUri, null)
            val audioTrackIndex = findAudioTrackIndex(extractor)
                ?: return@withContext Result.failure(AppError.NoAudioTrack)

            extractor.selectTrack(audioTrackIndex)
            val inputFormat = extractor.getTrackFormat(audioTrackIndex)
            val inputMime = inputFormat.getString(MediaFormat.KEY_MIME)
                ?: return@withContext Result.failure(AppError.UnsupportedVideo)

            val inputSampleRate = inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val inputChannels = inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)

            decoder = MediaCodec.createDecoderByType(inputMime).apply {
                configure(inputFormat, null, null, 0)
                start()
            }

            val encodeFormat = MediaFormat.createAudioFormat(
                MediaFormat.MIMETYPE_AUDIO_AAC,
                TARGET_SAMPLE_RATE,
                1,
            ).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, TARGET_BITRATE_BPS)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, ENCODER_MAX_INPUT_SIZE)
            }

            encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
                configure(encodeFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                start()
            }

            muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            val decodeInfo = MediaCodec.BufferInfo()
            val encodeInfo = MediaCodec.BufferInfo()
            var muxerTrackIndex = -1
            var extractorDone = false
            var decoderDone = false
            var encoderDone = false
            var actualSampleRate = inputSampleRate
            var actualChannels = inputChannels
            var totalOutputSamples = 0L

            while (!encoderDone) {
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
                            decoder.queueInputBuffer(
                                inIdx,
                                0,
                                sampleSize,
                                extractor.sampleTime,
                                0,
                            )
                            extractor.advance()
                        }
                    }
                }

                if (!decoderDone) {
                    val outIdx = decoder.dequeueOutputBuffer(decodeInfo, TIMEOUT_US)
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
                            val isEos = (decodeInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                            if (pcmBuffer != null && decodeInfo.size > 0) {
                                pcmBuffer.position(decodeInfo.offset)
                                pcmBuffer.limit(decodeInfo.offset + decodeInfo.size)
                                val monoResampled = downmixAndResampleToMono16k(
                                    pcmBuffer = pcmBuffer,
                                    channels = actualChannels.coerceAtLeast(1),
                                    sourceSampleRate = actualSampleRate.coerceAtLeast(1),
                                    targetSampleRate = TARGET_SAMPLE_RATE,
                                )
                                if (monoResampled.isNotEmpty()) {
                                    totalOutputSamples = queuePcmIntoEncoder(
                                        encoder = encoder,
                                        pcmBytes = monoResampled,
                                        startSampleIndex = totalOutputSamples,
                                        sampleRate = TARGET_SAMPLE_RATE,
                                    )
                                }
                            }
                            decoder.releaseOutputBuffer(outIdx, false)
                            if (isEos) {
                                decoderDone = true
                                queueEncoderEos(
                                    encoder = encoder,
                                    ptsUs = (totalOutputSamples * 1_000_000L) / TARGET_SAMPLE_RATE,
                                )
                            }
                        }
                    }
                }

                var encOutIdx = encoder.dequeueOutputBuffer(encodeInfo, TIMEOUT_US)
                while (encOutIdx >= 0 || encOutIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    if (encOutIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        if (!muxerStarted) {
                            muxerTrackIndex = muxer.addTrack(encoder.outputFormat)
                            muxer.start()
                            muxerStarted = true
                        }
                    } else if (encOutIdx >= 0) {
                        val encodedBuf = encoder.getOutputBuffer(encOutIdx)
                        val isCodecConfig = (encodeInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                        val isEos = (encodeInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        if (encodedBuf != null && encodeInfo.size > 0 && !isCodecConfig && muxerStarted) {
                            encodedBuf.position(encodeInfo.offset)
                            encodedBuf.limit(encodeInfo.offset + encodeInfo.size)
                            muxer.writeSampleData(muxerTrackIndex, encodedBuf, encodeInfo)
                        }
                        encoder.releaseOutputBuffer(encOutIdx, false)
                        if (isEos) {
                            encoderDone = true
                            break
                        }
                    }
                    encOutIdx = encoder.dequeueOutputBuffer(encodeInfo, 0L)
                }
            }

            if (!muxerStarted || outputFile.length() == 0L) {
                outputFile.delete()
                Result.failure(AppError.AudioExtractionFailed("No audio samples encoded"))
            } else {
                Result.success(outputFile)
            }
        } catch (_: Exception) {
            outputFile.delete()
            Result.failure(AppError.AudioExtractionFailed())
        } finally {
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
            runCatching { encoder?.stop() }
            runCatching { encoder?.release() }
            if (muxerStarted) {
                runCatching { muxer?.stop() }
            }
            runCatching { muxer?.release() }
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
    ): ByteArray {
        val shortCount = pcmBuffer.remaining() / 2
        val frameCount = shortCount / channels
        if (frameCount <= 0) return ByteArray(0)

        val ordered = pcmBuffer.order(ByteOrder.LITTLE_ENDIAN)
        val monoSource = ShortArray(frameCount)
        for (f in 0 until frameCount) {
            var sum = 0
            for (c in 0 until channels) {
                sum += ordered.short.toInt()
            }
            monoSource[f] = (sum / channels).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }

        val monoTarget = if (sourceSampleRate == targetSampleRate) {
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

        val outBytes = ByteArray(monoTarget.size * 2)
        ByteBuffer.wrap(outBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(monoTarget)
        return outBytes
    }

    private fun queuePcmIntoEncoder(
        encoder: MediaCodec,
        pcmBytes: ByteArray,
        startSampleIndex: Long,
        sampleRate: Int,
    ): Long {
        var offset = 0
        var sampleIndex = startSampleIndex
        while (offset < pcmBytes.size) {
            val inIdx = encoder.dequeueInputBuffer(TIMEOUT_US)
            if (inIdx < 0) continue
            val inBuf = encoder.getInputBuffer(inIdx) ?: continue
            inBuf.clear()
            val chunkSize = minOf(inBuf.remaining(), pcmBytes.size - offset)
            inBuf.put(pcmBytes, offset, chunkSize)
            val ptsUs = (sampleIndex * 1_000_000L) / sampleRate
            encoder.queueInputBuffer(inIdx, 0, chunkSize, ptsUs, 0)
            offset += chunkSize
            sampleIndex += (chunkSize / 2)
        }
        return sampleIndex
    }

    private fun queueEncoderEos(encoder: MediaCodec, ptsUs: Long) {
        while (true) {
            val inIdx = encoder.dequeueInputBuffer(TIMEOUT_US)
            if (inIdx >= 0) {
                encoder.queueInputBuffer(
                    inIdx,
                    0,
                    0,
                    ptsUs,
                    MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                )
                return
            }
        }
    }

    private fun hasEnoughStorage(dir: File): Boolean = runCatching {
        val stat = StatFs(dir.absolutePath)
        stat.availableBytes >= MIN_FREE_BYTES
    }.getOrDefault(true)

    private companion object {
        const val TARGET_SAMPLE_RATE = 16_000
        const val TARGET_BITRATE_BPS = 32_000
        const val ENCODER_MAX_INPUT_SIZE = 16_384
        const val TIMEOUT_US = 10_000L
        const val MIN_FREE_BYTES = 20L * 1024L * 1024L
    }
}
