package com.renderleaf.leafcaption.domain

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Supported Android AudioFormat PCM encodings for pure-JVM decoding without Android framework coupling.
 * Values match android.media.AudioFormat constants.
 */
enum class PcmEncoding(val androidValue: Int, val bytesPerSample: Int, val label: String) {
    PCM_16BIT(androidValue = 2, bytesPerSample = 2, label = "PCM16"),
    PCM_8BIT(androidValue = 3, bytesPerSample = 1, label = "PCM8"),
    PCM_FLOAT(androidValue = 4, bytesPerSample = 4, label = "PCM_FLOAT"),
    PCM_24BIT_PACKED(androidValue = 21, bytesPerSample = 3, label = "PCM24"),
    PCM_32BIT(androidValue = 22, bytesPerSample = 4, label = "PCM32");

    companion object {
        fun fromAndroidEncoding(encoding: Int): PcmEncoding =
            entries.firstOrNull { it.androidValue == encoding } ?: PCM_16BIT
    }
}

/**
 * Decodes interleaved little-endian PCM buffers of any supported encoding into mono normalized
 * [ShortArray] frames (`[-32768, 32767]`) suitable for [StreamingPcmResampler].
 */
object PcmFrameDecoder {
    fun decodeToMonoShort(
        buffer: ByteBuffer,
        channels: Int,
        encoding: PcmEncoding,
    ): ShortArray {
        val safeChannels = channels.coerceAtLeast(1)
        val frameSizeBytes = encoding.bytesPerSample * safeChannels
        val frameCount = buffer.remaining() / frameSizeBytes
        if (frameCount <= 0) return ShortArray(0)

        val ordered = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        return ShortArray(frameCount) {
            var sum = 0.0
            for (c in 0 until safeChannels) {
                sum += readNormalizedSample(ordered, encoding)
            }
            val mono = (sum / safeChannels).coerceIn(-1.0, 1.0)
            (mono * 32767.0).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
    }

    private fun readNormalizedSample(buffer: ByteBuffer, encoding: PcmEncoding): Double = when (encoding) {
        PcmEncoding.PCM_16BIT -> buffer.short.toDouble() / 32768.0
        PcmEncoding.PCM_8BIT -> ((buffer.get().toInt() and 0xFF) - 128).toDouble() / 128.0
        PcmEncoding.PCM_FLOAT -> {
            val value = buffer.float
            if (value.isFinite()) value.toDouble().coerceIn(-1.0, 1.0) else 0.0
        }
        PcmEncoding.PCM_24BIT_PACKED -> {
            val b0 = buffer.get().toInt() and 0xFF
            val b1 = buffer.get().toInt() and 0xFF
            val b2 = buffer.get().toInt() and 0xFF
            var raw = b0 or (b1 shl 8) or (b2 shl 16)
            if ((raw and 0x800000) != 0) raw = raw or -0x1000000
            raw.toDouble() / 8_388_608.0
        }
        PcmEncoding.PCM_32BIT -> buffer.int.toDouble() / 2_147_483_648.0
    }
}
