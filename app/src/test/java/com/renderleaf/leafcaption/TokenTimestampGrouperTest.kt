package com.renderleaf.leafcaption

import com.renderleaf.leafcaption.domain.TokenTimestampGrouper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TokenTimestampGrouperTest {

    @Test
    fun groupsRealIndicConformerBengaliTokensWithTimestamps() {
        // Real output captured from IndicConformer bn/model.int8.onnx on Wikimedia clip "জসীম পল্লীমেলা"
        val tokens = listOf(" জ", "স", "ি", "ম", " প", "ল", "্", "ল", "ী", " ম", "ে", "লা")
        val timestamps = listOf(0.28f, 0.48f, 0.60f, 0.72f, 0.92f, 1.04f, 1.08f, 1.16f, 1.20f, 1.32f, 1.36f, 1.48f)

        val words = TokenTimestampGrouper.groupTokensIntoWords(
            tokens = tokens,
            timestampsSec = timestamps,
            audioDurationMs = 1670L,
        )

        assertEquals(3, words.size)
        assertEquals("জসিম", words[0].text)
        assertEquals(280L, words[0].startMs)
        assertEquals(920L, words[0].endMs)
        assertEquals("পল্লী", words[1].text)
        assertEquals(920L, words[1].startMs)
        assertEquals(1320L, words[1].endMs)
        assertEquals("মেলা", words[2].text)
        assertEquals(1320L, words[2].startMs)
        assertEquals(1660L, words[2].endMs)
    }

    @Test
    fun groupsSentencePieceUnderscoreTokensForEnglishAndHindi() {
        val tokens = listOf("\u2581नम", "स्ते", "\u2581hel", "lo", "<blk>")
        val timestamps = listOf(0.10f, 0.28f, 0.50f, 0.68f, 0.80f)

        val words = TokenTimestampGrouper.groupTokensIntoWords(tokens, timestamps, audioDurationMs = 1000L)

        assertEquals(2, words.size)
        assertEquals("नमस्ते", words[0].text)
        assertEquals(100L, words[0].startMs)
        assertEquals(500L, words[0].endMs)
        assertEquals("hello", words[1].text)
        assertEquals(500L, words[1].startMs)
        assertEquals(860L, words[1].endMs)
    }

    @Test
    fun returnsEmptyForEmptyInput() {
        assertTrue(TokenTimestampGrouper.groupTokensIntoWords(emptyList(), emptyList()).isEmpty())
    }
}
