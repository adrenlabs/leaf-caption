package com.renderleaf.leafcaption

import com.renderleaf.leafcaption.domain.AudioChunk
import com.renderleaf.leafcaption.domain.PcmChunker
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PcmChunkerTest {

    @Test
    fun splitsInsideSilencePauseAfterSoftThreshold() = runTest {
        val sr = 1_000
        val chunker = PcmChunker(
            sampleRateHz = sr,
            softChunkSec = 2,
            maxChunkSec = 5,
            silenceRmsThreshold = 0.01f,
            minSilenceMs = 200,
        )

        val chunks = mutableListOf<AudioChunk>()
        val loud = FloatArray(2_200) { 0.3f }
        val silence = FloatArray(500) { 0.0f }
        val loud2 = FloatArray(1_000) { 0.3f }

        chunker.append(loud + silence + loud2) { chunks.add(it) }
        chunker.flush { chunks.add(it) }

        assertEquals(2, chunks.size)
        // Split should happen inside [2200, 2700] ms silence region
        assertTrue("Expected split in silence [2200, 2700], got ${chunks[1].offsetMs}", chunks[1].offsetMs in 2_200L..2_700L)
        assertEquals(0L, chunks[0].offsetMs)
        assertEquals(3_700, chunks.sumOf { it.samples.size })
        assertEquals(0, chunker.bufferedSampleCount())
    }

    @Test
    fun enforcesHardMaxChunkSizeWhenAudioHasNoSilence() = runTest {
        val sr = 1_000
        val chunker = PcmChunker(
            sampleRateHz = sr,
            softChunkSec = 2,
            maxChunkSec = 4,
            silenceRmsThreshold = 0.01f,
            minSilenceMs = 200,
        )

        val chunks = mutableListOf<AudioChunk>()
        val continuousLoud = FloatArray(9_500) { 0.25f }

        chunker.append(continuousLoud) { chunks.add(it) }
        chunker.flush { chunks.add(it) }

        assertTrue("Expected >= 3 chunks for 9.5s loud audio, got ${chunks.size}", chunks.size >= 3)
        assertTrue(chunks.all { it.samples.size <= sr * 4 })
        assertEquals(9_500, chunks.sumOf { it.samples.size })
        for (i in 1 until chunks.size) {
            val expectedOffsetMs = (chunks.take(i).sumOf { it.samples.size } * 1000L) / sr
            assertEquals(expectedOffsetMs, chunks[i].offsetMs)
        }
    }

    @Test
    fun flushOnEmptyChunkerEmitsNothing() = runTest {
        val chunker = PcmChunker(sampleRateHz = 16_000)
        val emitted = mutableListOf<AudioChunk>()
        chunker.flush { emitted.add(it) }
        assertTrue(emitted.isEmpty())
    }
}
