package com.renderleaf.leafcaption.domain

data class TranscriptWord(
    val id: Long,
    val text: String,
    val startMs: Long,
    val endMs: Long,
)

data class Transcript(
    val language: String,
    val fullText: String,
    val words: List<TranscriptWord>,
)

data class VideoInfo(
    val uriString: String,
    val displayName: String,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val sizeBytes: Long,
)

enum class TranscriptionLanguage(val apiCode: String?) {
    AUTO(null),
    HINDI("hi"),
    BENGALI("bn"),
    ENGLISH("en"),
}

sealed class AppError(open val detail: String? = null) : Exception(detail) {
    data object NoNetwork : AppError()
    data object MissingApiKey : AppError()
    data object BadApiKey : AppError()
    data object RateLimit : AppError()
    data object UnsupportedVideo : AppError()
    data object NoAudioTrack : AppError()
    data object LowStorage : AppError()
    data class AudioExtractionFailed(override val detail: String? = null) : AppError(detail)
    data class TranscriptionFailed(override val detail: String? = null) : AppError(detail)
}
