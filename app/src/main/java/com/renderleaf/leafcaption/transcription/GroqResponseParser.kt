package com.renderleaf.leafcaption.transcription

import com.renderleaf.leafcaption.domain.AppError
import com.renderleaf.leafcaption.domain.TimingUtils
import com.renderleaf.leafcaption.domain.Transcript
import com.renderleaf.leafcaption.domain.TranscriptWord
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.roundToLong

@Serializable
private data class GroqVerboseResponse(
    val language: String = "",
    val text: String = "",
    val words: List<GroqWord> = emptyList(),
    val segments: List<GroqSegment> = emptyList(),
)

@Serializable
private data class GroqWord(
    val word: String = "",
    val start: Double = 0.0,
    val end: Double = 0.0,
)

@Serializable
private data class GroqSegment(
    val text: String = "",
    val start: Double = 0.0,
    val end: Double = 0.0,
    @SerialName("no_speech_prob") val noSpeechProb: Double? = null,
)

object GroqResponseParser {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun parse(body: String): Result<Transcript> = runCatching {
        val parsed = json.decodeFromString<GroqVerboseResponse>(body)
        val words = if (parsed.words.isNotEmpty()) {
            parsed.words.mapIndexedNotNull { index, item ->
                val cleaned = item.word.trim()
                if (cleaned.isEmpty()) return@mapIndexedNotNull null
                val (startMs, endMs) = TimingUtils.normalizeWordTiming(
                    startMs = (item.start * 1000.0).roundToLong(),
                    endMs = (item.end * 1000.0).roundToLong(),
                )
                TranscriptWord(
                    id = index.toLong(),
                    text = cleaned,
                    startMs = startMs,
                    endMs = endMs,
                )
            }
        } else {
            fallbackWordsFromSegments(parsed.segments)
        }

        Transcript(
            language = parsed.language.trim(),
            fullText = parsed.text.trim(),
            words = words,
        )
    }.recoverCatching { cause ->
        if (cause is AppError) throw cause
        throw AppError.TranscriptionFailed("Invalid transcription response")
    }

    private fun fallbackWordsFromSegments(segments: List<GroqSegment>): List<TranscriptWord> {
        val result = mutableListOf<TranscriptWord>()
        var nextId = 0L
        for (segment in segments) {
            val tokens = segment.text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (tokens.isEmpty()) continue
            val segStartMs = (segment.start * 1000.0).roundToLong().coerceAtLeast(0L)
            val segEndMs = (segment.end * 1000.0).roundToLong().coerceAtLeast(segStartMs + tokens.size * 50L)
            val perWordMs = ((segEndMs - segStartMs) / tokens.size).coerceAtLeast(50L)
            tokens.forEachIndexed { i, token ->
                val startMs = segStartMs + i * perWordMs
                val endMs = if (i == tokens.lastIndex) segEndMs else startMs + perWordMs
                result.add(
                    TranscriptWord(
                        id = nextId++,
                        text = token,
                        startMs = startMs,
                        endMs = endMs.coerceAtLeast(startMs + 50L),
                    ),
                )
            }
        }
        return result
    }
}
