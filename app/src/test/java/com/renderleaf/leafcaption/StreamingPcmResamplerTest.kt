package com.renderleaf.leafcaption

import com.renderleaf.leafcaption.domain.StreamingPcmResampler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class StreamingPcmResamplerTest {

    @Test
    fun continuousResamplingAcross48kBuffersMatchesSingleShot() {
        val sourceRate = 48_000
        val targetRate = 16_000
        val totalFrames = 4_800
        val frequencyHz = 440.0
        val signal = ShortArray(totalFrames) { i ->
            (sin(2.0 * PI * frequencyHz * i / sourceRate) * 16_000.0).toInt().toShort()
        }

        val singleShot = StreamingPcmResampler(sourceRate, targetRate).process(signal)

        val streamed = StreamingPcmResampler(sourceRate, targetRate)
        val chunkedList = mutableListOf<Float>()
        val chunkSizes = listOf(1024, 513, 333, 997, 777, 1156)
        var offset = 0
        for (size in chunkSizes) {
            val end = minOf(offset + size, signal.size)
            val part = streamed.process(signal.copyOfRange(offset, end))
            for (sample in part) chunkedList.add(sample)
            offset = end
        }

        assertEquals(singleShot.size, chunkedList.size)
        for (i in singleShot.indices) {
            assertTrue(
                "Sample mismatch at index $i: single=${singleShot[i]} streamed=${chunkedList[i]}",
                abs(singleShot[i] - chunkedList[i]) < 1e-4f,
            )
        }
    }

    @Test
    fun identityRatePassesNormalizedSamplesThroughUnchanged() {
        val input = shortArrayOf(0, 16384, -16384, Short.MAX_VALUE)
        val out = StreamingPcmResampler(16_000, 16_000).process(input)
        assertEquals(4, out.size)
        assertEquals(0f, out[0], 1e-5f)
        assertEquals(0.5f, out[1], 1e-5f)
        assertEquals(-0.5f, out[2], 1e-5f)
        assertTrue(out[3] > 0.99f)
    }

    @Test
    fun continuousResampling44100To16000MaintainsContinuityAcrossBoundary() {
        val sourceRate = 44_100
        val targetRate = 16_000
        val signal = ShortArray(4_410) { i ->
            (sin(2.0 * PI * 300.0 * i / sourceRate) * 12_000.0).toInt().toShort()
        }
        val singleShot = StreamingPcmResampler(sourceRate, targetRate).process(signal)

        val streamed = StreamingPcmResampler(sourceRate, targetRate)
        val part1 = streamed.process(signal.copyOfRange(0, 1_103))
        val part2 = streamed.process(signal.copyOfRange(1_103, 2_500))
        val part3 = streamed.process(signal.copyOfRange(2_500, signal.size))
        val combined = part1 + part2 + part3

        assertEquals(singleShot.size, combined.size)
        val maxDiff = singleShot.indices.maxOf { abs(singleShot[it] - combined[it]) }
        assertTrue("Max boundary diff too large: $maxDiff", maxDiff < 1e-4f)
    }
}
