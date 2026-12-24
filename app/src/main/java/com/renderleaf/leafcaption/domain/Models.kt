package com.renderleaf.leafcaption.domain

data class TranscriptWord(
    val id: Long,
    val text: String,
    val startMs: Long,
    val endMs: Long,
)

data class AudioDecodeStats(
    val decodedDurationMs: Long = 0L,
    val sourceSampleRateHz: Int = 0,
    val sourceChannels: Int = 0,
    val encodingLabel: String = "",
    val chunkCount: Int = 0,
    val peakAmplitude: Float = 0f,
)

data class Transcript(
    val language: String,
    val fullText: String,
    val words: List<TranscriptWord>,
    val processingMs: Long = 0L,
    val peakMemoryMb: Long = 0L,
    val decodeStats: AudioDecodeStats? = null,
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
    val modelSha256: String,
    val tokensRelativePath: String,
    val tokensSha256: String,
    val approxSizeMb: Int,
) {
    BENGALI(
        code = "bn",
        modelFileName = "model.int8.onnx",
        modelRelativePath = "bn/model.int8.onnx",
        modelSha256 = "e9120a534f69df065314be468bf15579f1b92a4cd8c07ad119b80b69244718a8",
        tokensRelativePath = "tokens.txt",
        tokensSha256 = "ee60967630213f31951817ac8b402b92ec18cce80718a24a49b388e56672dfb2",
        approxSizeMb = 188,
    ),
    HINDI(
        code = "hi",
        modelFileName = "model.int8.onnx",
        modelRelativePath = "hi/model.int8.onnx",
        modelSha256 = "915c71e04dd7e5378a4057fdebb252b3a587188e4e99db6d7ce0909ad5ad05fa",
        tokensRelativePath = "tokens.txt",
        tokensSha256 = "ee60967630213f31951817ac8b402b92ec18cce80718a24a49b388e56672dfb2",
        approxSizeMb = 188,
    ),
    ENGLISH(
        code = "en",
        modelFileName = "model.int8.onnx",
        modelRelativePath = "en/model.int8.onnx",
        modelSha256 = "28b9261a53028a7c99ff0799f44fb53f19c78b68cc4cf40637ac9c16cb1fbc6f",
        tokensRelativePath = "en/tokens.txt",
        tokensSha256 = "89c165b98df7af718ec0e872177279bfad4ade51331f1be92753c9583a1ef30d",
        approxSizeMb = 166,
    ),
}

sealed class AppError(open val detail: String? = null) : Exception(detail) {
    data object ModelMissing : AppError()
    data object CorruptModel : AppError()
    data object NoNetwork : AppError()
    data class ModelDownloadFailed(override val detail: String? = null) : AppError(detail)
    data class ModelImportFailed(override val detail: String? = null) : AppError(detail)
    data object UnsupportedVideo : AppError()
    data object NoAudioTrack : AppError()
    data object LowStorage : AppError()
    data class AudioExtractionFailed(override val detail: String? = null) : AppError(detail)
    data class TranscriptionFailed(override val detail: String? = null) : AppError(detail)
}
