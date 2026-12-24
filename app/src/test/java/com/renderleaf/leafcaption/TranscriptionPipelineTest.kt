package com.renderleaf.leafcaption

import com.renderleaf.leafcaption.domain.PcmChunker
import com.renderleaf.leafcaption.domain.Transcript
import com.renderleaf.leafcaption.domain.TranscriptMerger
import com.renderleaf.leafcaption.domain.TranscriptWord
import com.renderleaf.leafcaption.domain.TranscriptionLanguage
import com.renderleaf.leafcaption.transcription.Transcriber
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class TranscriptionPipelineTest {

    @Test
    fun mergesMultiChunkTranscriptionWithOffsetWordTimestampsAndPeakRss() = runTest {
        val fakeTranscriber = object : Transcriber {
            private var callCount = 0
            override suspend fun transcribe(
                pcmSamples: FloatArray,
                sampleRateHz: Int,
                language: TranscriptionLanguage,
            ): Result<Transcript> {
                callCount += 1
                return if (callCount == 1) {
                    Result.success(
                        Transcript(
                            language = language.code,
                            fullText = "সত্যের জয়",
                            words = listOf(
                                TranscriptWord(0, "সত্যের", 200L, 650L),
                                TranscriptWord(1, "জয়", 700L, 950L),
                            ),
                            processingMs = 120L,
                            peakMemoryMb = 310L,
                        ),
                    )
                } else {
                    Result.success(
                        Transcript(
                            language = language.code,
                            fullText = "সর্বত্র",
                            words = listOf(
                                TranscriptWord(0, "সর্বত্র", 150L, 700L),
                            ),
                            processingMs = 95L,
                            peakMemoryMb = 342L,
                        ),
                    )
                }
            }
        }

        val sr = 1_000
        val chunker = PcmChunker(sampleRateHz = sr, softChunkSec = 2, maxChunkSec = 4)
        val partialResults = mutableListOf<Pair<Long, Transcript>>()

        val audio = FloatArray(2_100) { 0.3f } + FloatArray(500) { 0f } + FloatArray(1_000) { 0.3f }
        chunker.append(audio) { chunk ->
            val result = fakeTranscriber.transcribe(
                pcmSamples = chunk.samples,
                sampleRateHz = chunk.sampleRateHz,
                language = TranscriptionLanguage.BENGALI,
            ).getOrThrow()
            partialResults.add(chunk.offsetMs to result)
        }
        chunker.flush { chunk ->
            val result = fakeTranscriber.transcribe(
                pcmSamples = chunk.samples,
                sampleRateHz = chunk.sampleRateHz,
                language = TranscriptionLanguage.BENGALI,
            ).getOrThrow()
            partialResults.add(chunk.offsetMs to result)
        }

        val merged = TranscriptMerger.mergeChunks(TranscriptionLanguage.BENGALI, partialResults)
        assertEquals("সত্যের জয় সর্বত্র", merged.fullText)
        assertEquals(3, merged.words.size)
        assertEquals(200L, merged.words[0].startMs)
        val secondChunkOffset = partialResults[1].first
        assertEquals(secondChunkOffset + 150L, merged.words[2].startMs)
        assertEquals(secondChunkOffset + 700L, merged.words[2].endMs)
        assertEquals(215L, merged.processingMs)
        assertEquals(342L, merged.peakMemoryMb)
        assertEquals(listOf(0L, 1L, 2L), merged.words.map { it.id })
    }
}
