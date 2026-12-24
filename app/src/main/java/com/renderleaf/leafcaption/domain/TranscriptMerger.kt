package com.renderleaf.leafcaption.domain

/**
 * Merges chunked [Transcript] outputs into one timeline with monotonically offset word timestamps
 * and aggregated processing/memory metrics.
 */
object TranscriptMerger {
    fun mergeChunks(
        language: TranscriptionLanguage,
        chunkResults: List<Pair<Long, Transcript>>,
    ): Transcript {
        if (chunkResults.isEmpty()) {
            return Transcript(language = language.code, fullText = "", words = emptyList())
        }

        val mergedWords = mutableListOf<TranscriptWord>()
        val textParts = mutableListOf<String>()
        var totalProcessingMs = 0L
        var maxPeakMemoryMb = 0L
        var nextId = 0L

        for ((offsetMs, transcript) in chunkResults) {
            totalProcessingMs += transcript.processingMs
            maxPeakMemoryMb = maxOf(maxPeakMemoryMb, transcript.peakMemoryMb)

            val trimmedText = transcript.fullText.trim()
            if (trimmedText.isNotEmpty()) {
                textParts.add(trimmedText)
            }

            for (word in transcript.words) {
                mergedWords.add(
                    TranscriptWord(
                        id = nextId++,
                        text = word.text,
                        startMs = word.startMs + offsetMs,
                        endMs = word.endMs + offsetMs,
                    ),
                )
            }
        }

        return Transcript(
            language = language.code,
            fullText = textParts.joinToString(" "),
            words = mergedWords,
            processingMs = totalProcessingMs,
            peakMemoryMb = maxPeakMemoryMb,
        )
    }
}
