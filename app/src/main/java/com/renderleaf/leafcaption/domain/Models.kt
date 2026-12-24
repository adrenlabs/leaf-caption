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

enum class TranscriptionLanguage(
    val code: String,
    val modelFileName: String,
    val modelRelativePath: String,
    val tokensRelativePath: String,
    val approxSizeMb: Int,
) {
    BENGALI(
        code = "bn",
        modelFileName = "model.int8.onnx",
        modelRelativePath = "bn/model.int8.onnx",
        tokensRelativePath = "tokens.txt",
        approxSizeMb = 188,
    ),
    HINDI(
        code = "hi",
        modelFileName = "model.int8.onnx",
        modelRelativePath = "hi/model.int8.onnx",
        tokensRelativePath = "tokens.txt",
        approxSizeMb = 188,
    ),
    ENGLISH(
        code = "en",
        modelFileName = "model.int8.onnx",
        modelRelativePath = "en/model.int8.onnx",
        tokensRelativePath = "en/tokens.txt",
        approxSizeMb = 166,
    ),
}

sealed class AppError(open val detail: String? = null) : Exception(detail) {
    data object ModelMissing : AppError()
    data object NoNetwork : AppError()
    data class ModelDownloadFailed(override val detail: String? = null) : AppError(detail)
    data class ModelImportFailed(override val detail: String? = null) : AppError(detail)
    data object UnsupportedVideo : AppError()
    data object NoAudioTrack : AppError()
    data object LowStorage : AppError()
    data class AudioExtractionFailed(override val detail: String? = null) : AppError(detail)
    data class TranscriptionFailed(override val detail: String? = null) : AppError(detail)
}
