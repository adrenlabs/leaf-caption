package com.renderleaf.leafcaption.domain

import kotlin.math.roundToLong

/**
 * Groups sherpa-onnx subword tokens and their CTC/transducer timestamps into word-level
 * [TranscriptWord] entries without ever splitting Indic scripts by Char.
 *
 * Word boundaries are detected from leading whitespace (`' '`) or SentencePiece marker (`'▁'`).
 */
object TokenTimestampGrouper {
    private const val SENTENCE_PIECE_SPACE = '\u2581'
    private const val DEFAULT_TAIL_DURATION_MS = 180L
    private const val MIN_WORD_DURATION_MS = 50L

    fun groupTokensIntoWords(
        tokens: List<String>,
        timestampsSec: List<Float>,
        audioDurationMs: Long? = null,
    ): List<TranscriptWord> {
        if (tokens.isEmpty() || timestampsSec.isEmpty()) return emptyList()

        val count = minOf(tokens.size, timestampsSec.size)
        val rawWords = mutableListOf<Pair<StringBuilder, Long>>()
        var lastTokenStartMs = 0L

        for (i in 0 until count) {
            val rawToken = tokens[i]
            if (rawToken.isEmpty() || rawToken == "<blk>" || rawToken == "<unk>" || rawToken == "<pad>") {
                continue
            }

            val tokenStartMs = (timestampsSec[i].toDouble() * 1000.0).roundToLong().coerceAtLeast(0L)
            lastTokenStartMs = maxOf(lastTokenStartMs, tokenStartMs)

            val startsNewWord = rawToken.startsWith(' ') || rawToken.startsWith(SENTENCE_PIECE_SPACE)
            val cleanedPiece = rawToken.trimStart(' ', SENTENCE_PIECE_SPACE)
            if (cleanedPiece.isEmpty()) continue

            if (startsNewWord || rawWords.isEmpty()) {
                rawWords.add(StringBuilder(cleanedPiece) to tokenStartMs)
            } else {
                rawWords.last().first.append(cleanedPiece)
            }
        }

        if (rawWords.isEmpty()) return emptyList()

        return rawWords.mapIndexed { index, (builder, startMs) ->
            val rawEndMs = if (index < rawWords.lastIndex) {
                rawWords[index + 1].second
            } else {
                val estimatedEnd = lastTokenStartMs + DEFAULT_TAIL_DURATION_MS
                if (audioDurationMs != null && audioDurationMs > startMs) {
                    minOf(audioDurationMs, estimatedEnd)
                } else {
                    estimatedEnd
                }
            }
            val (normStart, normEnd) = TimingUtils.normalizeWordTiming(
                startMs = startMs,
                endMs = rawEndMs,
                minDurationMs = MIN_WORD_DURATION_MS,
            )
            TranscriptWord(
                id = index.toLong(),
                text = builder.toString(),
                startMs = normStart,
                endMs = normEnd,
            )
        }
    }
}
