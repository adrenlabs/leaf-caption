package com.renderleaf.leafcaption

import com.renderleaf.leafcaption.domain.AppError
import com.renderleaf.leafcaption.transcription.GroqResponseParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GroqResponseParserTest {

    @Test
    fun parsesWordLevelTimestampsForMixedScripts() {
        val json = """
            {
              "language": "hindi",
              "text": "नमस्ते বাংলা hello",
              "words": [
                {"word": "नमस्ते", "start": 0.0, "end": 0.62},
                {"word": "বাংলা", "start": 0.65, "end": 1.18},
                {"word": "hello", "start": 1.2, "end": 1.75}
              ]
            }
        """.trimIndent()

        val result = GroqResponseParser.parse(json)
        assertTrue(result.isSuccess)
        val transcript = result.getOrThrow()
        assertEquals("hindi", transcript.language)
        assertEquals(3, transcript.words.size)
        assertEquals("नमस्ते", transcript.words[0].text)
        assertEquals(0L, transcript.words[0].startMs)
        assertEquals(620L, transcript.words[0].endMs)
        assertEquals("বাংলা", transcript.words[1].text)
        assertEquals(650L, transcript.words[1].startMs)
        assertEquals(1180L, transcript.words[1].endMs)
        assertEquals("hello", transcript.words[2].text)
        assertEquals(1200L, transcript.words[2].startMs)
        assertEquals(1750L, transcript.words[2].endMs)
    }

    @Test
    fun fallsBackToSegmentsWhenWordsMissing() {
        val json = """
            {
              "language": "bengali",
              "text": "এটি বাংলা",
              "segments": [
                {"text": " এটি   বাংলা ", "start": 1.0, "end": 2.0}
              ]
            }
        """.trimIndent()

        val transcript = GroqResponseParser.parse(json).getOrThrow()
        assertEquals(2, transcript.words.size)
        assertEquals("এটি", transcript.words[0].text)
        assertEquals(1000L, transcript.words[0].startMs)
        assertEquals("বাংলা", transcript.words[1].text)
        assertEquals(2000L, transcript.words[1].endMs)
    }

    @Test
    fun returnsFailureOnInvalidJson() {
        val result = GroqResponseParser.parse("{not valid json")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is AppError.TranscriptionFailed)
    }
}
