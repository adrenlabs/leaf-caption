package com.renderleaf.leafcaption

import com.renderleaf.leafcaption.domain.TokenTimestampGrouper
import com.renderleaf.leafcaption.domain.TranscriptionLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TokenTimestampGrouperTest {

    @Test
    fun preservesSilencePauseOnRealBengaliCombinedClip() {
        // Real tokens & timestamps captured from IndicConformer bn/model.int8.onnx
        // on Wikimedia clip1 (0.00–2.33s) + 1.50s silence + clip2 (3.83–5.50s).
        val tokens = listOf(
            " স", "ত", "্য", "ের",
            " জ", "য়",
            " স", "র্", "ব", "ত", "্র",
            " জ", "স", "ি", "ম",
            " প", "ল", "্", "ল", "ী",
            " ম", "ে", "লা",
        )
        val timestamps = listOf(
            0.60f, 0.76f, 0.88f, 1.04f,
            1.20f, 1.32f,
            1.52f, 1.60f, 1.72f, 1.84f, 1.96f,
            4.12f, 4.32f, 4.44f, 4.52f,
            4.72f, 4.84f, 4.88f, 4.96f, 5.04f,
            5.12f, 5.20f, 5.28f,
        )

        val words = TokenTimestampGrouper.groupTokensIntoWords(
            tokens = tokens,
            timestampsSec = timestamps,
            audioDurationMs = 5500L,
            language = TranscriptionLanguage.BENGALI,
        )

        assertEquals(6, words.size)
        assertEquals("সত্যের", words[0].text)
        assertEquals("জয়", words[1].text)
        assertEquals("সর্বত্র", words[2].text)
        assertEquals("জসিম", words[3].text)
        assertEquals("পল্লী", words[4].text)
        assertEquals("মেলা", words[5].text)

        // Pause between "সর্বত্র" (last token 1.96s) and "জসিম" (starts 4.12s) MUST be preserved!
        val gapMs = words[3].startMs - words[2].endMs
        assertTrue("Expected silence gap >= 1500ms, got ${gapMs}ms", gapMs >= 1500L)
        assertEquals(4120L, words[3].startMs)
    }

    @Test
    fun normalizesAssameseRoToBengaliRaForBengaliOnly() {
        val tokens = listOf(" ত", "্", "\u09F0")
        val timestamps = listOf(0.50f, 0.56f, 0.64f)

        val bnWords = TokenTimestampGrouper.groupTokensIntoWords(
            tokens = tokens,
            timestampsSec = timestamps,
            language = TranscriptionLanguage.BENGALI,
        )
        assertEquals("ত্\u09B0", bnWords[0].text)

        val hiWords = TokenTimestampGrouper.groupTokensIntoWords(
            tokens = tokens,
            timestampsSec = timestamps,
            language = TranscriptionLanguage.HINDI,
        )
        assertEquals("ত্\u09F0", hiWords[0].text)
    }

    @Test
    fun groupsSentencePieceUnderscoreTokensForEnglishAndHindi() {
        val tokens = listOf("\u2581नम", "स्ते", "\u2581hel", "lo", "<blk>")
        val timestamps = listOf(0.10f, 0.28f, 0.50f, 0.68f, 0.80f)

        val words = TokenTimestampGrouper.groupTokensIntoWords(
            tokens = tokens,
            timestampsSec = timestamps,
            audioDurationMs = 1000L,
            language = TranscriptionLanguage.HINDI,
        )

        assertEquals(2, words.size)
        assertEquals("नमस्ते", words[0].text)
        assertEquals(100L, words[0].startMs)
        assertEquals(460L, words[0].endMs)
        assertEquals("hello", words[1].text)
        assertEquals(500L, words[1].startMs)
        assertEquals(860L, words[1].endMs)
    }

    @Test
    fun groupsRealEnglishFastConformerTokens() {
        // Real tokens & timestamps captured from en/model.int8.onnx on jfk.wav.
        val tokens = listOf(
            " And", " so", ",", " my", " fe", "ll", "ow",
            " America", "n", "s", ",", " as", "k", " not", " what", " your", " country",
        )
        val timestamps = listOf(
            0.24f, 0.64f, 0.88f, 1.04f, 1.28f, 1.36f, 1.52f,
            1.76f, 2.08f, 2.24f, 2.80f, 3.36f, 3.60f, 4.00f, 5.28f, 5.68f, 6.00f,
        )

        val words = TokenTimestampGrouper.groupTokensIntoWords(
            tokens = tokens,
            timestampsSec = timestamps,
            audioDurationMs = 7000L,
            language = TranscriptionLanguage.ENGLISH,
        )

        assertEquals(listOf("And", "so,", "my", "fellow", "Americans,", "ask", "not", "what", "your", "country"), words.map { it.text })
        assertTrue(words.all { it.endMs > it.startMs })
    }

    @Test
    fun returnsEmptyForEmptyInput() {
        assertTrue(TokenTimestampGrouper.groupTokensIntoWords(emptyList(), emptyList()).isEmpty())
    }
}
