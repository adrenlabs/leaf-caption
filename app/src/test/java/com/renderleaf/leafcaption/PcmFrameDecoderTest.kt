package com.renderleaf.leafcaption

import com.renderleaf.leafcaption.domain.PcmEncoding
import com.renderleaf.leafcaption.domain.PcmFrameDecoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

class PcmFrameDecoderTest {

    @Test
    fun decodesPcm16StereoToMono() {
        val buffer = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(16_384)
            putShort(0)
            putShort(-16_384)
            putShort(-16_384)
            flip()
        }

        val mono = PcmFrameDecoder.decodeToMonoShort(buffer, channels = 2, encoding = PcmEncoding.PCM_16BIT)

        assertEquals(2, mono.size)
        assertTrue("Expected ~8192, got ${mono[0]}", abs(mono[0] - 8_192) <= 2)
        assertTrue("Expected ~-16384, got ${mono[1]}", abs(mono[1] - (-16_384)) <= 2)
    }

    @Test
    fun decodesPcmFloatStereoWithoutGarbage() {
        val buffer = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN).apply {
            putFloat(0.5f)
            putFloat(0.5f)
            putFloat(-0.25f)
            putFloat(-0.75f)
            flip()
        }

        val mono = PcmFrameDecoder.decodeToMonoShort(buffer, channels = 2, encoding = PcmEncoding.PCM_FLOAT)

        assertEquals(2, mono.size)
        assertTrue("Expected ~16383, got ${mono[0]}", abs(mono[0] - 16_383) <= 2)
        assertTrue("Expected ~-16383, got ${mono[1]}", abs(mono[1] - (-16_383)) <= 2)
    }

    @Test
    fun clampsNonFiniteFloatSamplesSafelyToZero() {
        val buffer = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).apply {
            putFloat(Float.NaN)
            putFloat(Float.POSITIVE_INFINITY)
            flip()
        }

        val mono = PcmFrameDecoder.decodeToMonoShort(buffer, channels = 1, encoding = PcmEncoding.PCM_FLOAT)

        assertEquals(2, mono.size)
        assertEquals(0.toShort(), mono[0])
        assertEquals(0.toShort(), mono[1])
    }

    @Test
    fun decodesPcm8UnsignedToSignedMono() {
        val buffer = ByteBuffer.wrap(byteArrayOf(128.toByte(), 255.toByte(), 0.toByte()))
        val mono = PcmFrameDecoder.decodeToMonoShort(buffer, channels = 1, encoding = PcmEncoding.PCM_8BIT)
        assertEquals(3, mono.size)
        assertEquals(0.toShort(), mono[0])
        assertTrue(mono[1] > 30_000)
        assertTrue(mono[2] <= -32_000)
    }

    @Test
    fun decodesPcm24PackedSignedLittleEndian() {
        // +0.5 in 24-bit signed = 0x400000 -> little-endian: 0x00, 0x00, 0x40
        // -0.5 in 24-bit signed = 0xC00000 -> little-endian: 0x00, 0x00, 0xC0
        val buffer = ByteBuffer.wrap(byteArrayOf(0x00, 0x00, 0x40, 0x00, 0x00, 0xC0.toByte()))
        val mono = PcmFrameDecoder.decodeToMonoShort(buffer, channels = 1, encoding = PcmEncoding.PCM_24BIT_PACKED)
        assertEquals(2, mono.size)
        assertTrue("Expected ~16383, got ${mono[0]}", abs(mono[0] - 16_383) <= 2)
        assertTrue("Expected ~-16383, got ${mono[1]}", abs(mono[1] - (-16_383)) <= 2)
    }
}
