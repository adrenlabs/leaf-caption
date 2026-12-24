package com.renderleaf.leafcaption.domain

import kotlin.math.roundToLong

/**
 * Groups sherpa-onnx subword tokens and their CTC/transducer timestamps into word-level
 * [TranscriptWord] entries without ever splitting Indic scripts by Char.
 *
 * Word boundaries are detected from leading whitespace (`' '`) or SentencePiece marker (`'▁'`).
 * Word end times are derived from the word's last token timestamp plus a bounded tail estimate
 * (capped by the next word's start), preserving real silence/pauses between words.
 */
object TokenTimestampGrouper {
    private const val SENTENCE_PIECE_SPACE = '\u2581'
    private const val ASSAMESE_RA = '\u09F0'
    private const val BENGALI_RA = '\u09B0'
    private const val DEFAULT_TAIL_DURATION_MS = 140L
    private const val MAX_TAIL_DURATION_MS = 220L
    private const val MIN_WORD_DURATION_MS = 50L

    private class WordAccumulator(
        val text: StringBuilder,
        val startMs: Long,
        var lastTokenStartMs: Long,
        var tokenCount: Int,
    )

    fun normalizeForLanguage(text: String, language: TranscriptionLanguage): String =
        if (language == TranscriptionLanguage.BENGALI) {
            text.replace(ASSAMESE_RA, BENGALI_RA)
        } else {
            text
        }

    fun groupTokensIntoWords(
        tokens: List<String>,
        timestampsSec: List<Float>,
        audioDurationMs: Long? = null,
        language: TranscriptionLanguage? = null,
    ): List<TranscriptWord> {
        if (tokens.isEmpty() || timestampsSec.isEmpty()) return emptyList()

        val count = minOf(tokens.size, timestampsSec.size)
        val rawWords = mutableListOf<WordAccumulator>()

        for (i in 0 until count) {
            val rawToken = tokens[i]
            if (rawToken.isEmpty() || rawToken == "<blk>" || rawToken == "<unk>" || rawToken == "<pad>") {
                continue
            }

            val tokenStartMs = (timestampsSec[i].toDouble() * 1000.0).roundToLong().coerceAtLeast(0L)
            val startsNewWord = rawToken.startsWith(' ') || rawToken.startsWith(SENTENCE_PIECE_SPACE)
            val cleanedPiece = rawToken.trimStart(' ', SENTENCE_PIECE_SPACE)
            if (cleanedPiece.isEmpty()) continue

            val normalizedPiece = if (language != null) {
                normalizeForLanguage(cleanedPiece, language)
            } else {
                cleanedPiece
            }

            if (startsNewWord || rawWords.isEmpty()) {
                rawWords.add(
                    WordAccumulator(
                        text = StringBuilder(normalizedPiece),
                        startMs = tokenStartMs,
                        lastTokenStartMs = tokenStartMs,
                        tokenCount = 1,
                    ),
                )
            } else {
                rawWords.last().apply {
                    text.append(normalizedPiece)
                    if (tokenStartMs > lastTokenStartMs) {
                        lastTokenStartMs = tokenStartMs
                    }
                    tokenCount += 1
                }
            }
        }

        if (rawWords.isEmpty()) return emptyList()

        return rawWords.mapIndexed { index, word ->
            val tailMs = if (word.tokenCount > 1) {
                val avgStepMs = (word.lastTokenStartMs - word.startMs) / (word.tokenCount - 1)
                avgStepMs.coerceIn(MIN_WORD_DURATION_MS, MAX_TAIL_DURATION_MS)
            } else {
                DEFAULT_TAIL_DURATION_MS
            }

            val estimatedEndMs = word.lastTokenStartMs + tailMs
            val upperBoundMs = if (index < rawWords.lastIndex) {
                rawWords[index + 1].startMs
            } else {
                audioDurationMs?.takeIf { it > word.startMs } ?: estimatedEndMs
            }

            val boundedEndMs = minOf(estimatedEndMs, upperBoundMs)
            val (normStart, normEnd) = TimingUtils.normalizeWordTiming(
                startMs = word.startMs,
                endMs = boundedEndMs,
                minDurationMs = MIN_WORD_DURATION_MS,
            )
            TranscriptWord(
                id = index.toLong(),
                text = word.text.toString(),
                startMs = normStart,
                endMs = if (index < rawWords.lastIndex) {
                    normEnd.coerceAtMost(rawWords[index + 1].startMs.coerceAtLeast(word.startMs))
                } else {
                    normEnd
                },
            )
        }
    }
}
