package com.renderleaf.leafcaption.transcription

import android.os.SystemClock
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineNemoEncDecCtcModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.renderleaf.leafcaption.domain.AppError
import com.renderleaf.leafcaption.domain.TokenTimestampGrouper
import com.renderleaf.leafcaption.domain.Transcript
import com.renderleaf.leafcaption.domain.TranscriptionLanguage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Fully offline on-device [Transcriber] backed by sherpa-onnx and NeMo CTC models:
 * - AI4Bharat IndicConformer (Bengali `bn`, Hindi `hi`)
 * - NeMo FastConformer CTC (English `en`)
 */
class SherpaOnnxTranscriber(
    private val modelManager: ModelManager,
) : Transcriber {

    private val mutex = Mutex()
    private val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var cachedLanguage: TranscriptionLanguage? = null
    private var cachedRecognizer: OfflineRecognizer? = null

    override suspend fun transcribe(
        pcmSamples: FloatArray,
        sampleRateHz: Int,
        language: TranscriptionLanguage,
    ): Result<Transcript> = withContext(Dispatchers.Default) {
        if (pcmSamples.isEmpty() || sampleRateHz <= 0) {
            return@withContext Result.failure(AppError.AudioExtractionFailed("Empty audio"))
        }

        val files = modelManager.getModelFiles(language)
            ?: return@withContext Result.failure(AppError.ModelMissing)

        return@withContext mutex.withLock {
            val startedAtMs = SystemClock.elapsedRealtime()
            try {
                val recognizer = getOrCreateRecognizer(language, files)
                val stream = recognizer.createStream()
                try {
                    stream.acceptWaveform(pcmSamples, sampleRateHz)
                    recognizer.decode(stream)
                    val result = recognizer.getResult(stream)
                    val durationMs = ((pcmSamples.size.toDouble() / sampleRateHz.toDouble()) * 1000.0).toLong()
                    val words = TokenTimestampGrouper.groupTokensIntoWords(
                        tokens = result.tokens.toList(),
                        timestampsSec = result.timestamps.toList(),
                        audioDurationMs = durationMs,
                        language = language,
                    )
                    val normalizedFullText = TokenTimestampGrouper.normalizeForLanguage(
                        text = result.text.trim(),
                        language = language,
                    )
                    val elapsedMs = (SystemClock.elapsedRealtime() - startedAtMs).coerceAtLeast(0L)
                    val peakRssMb = ProcessMemoryReader.readPeakRssMb()
                    Result.success(
                        Transcript(
                            language = language.code,
                            fullText = normalizedFullText,
                            words = words,
                            processingMs = elapsedMs,
                            peakMemoryMb = peakRssMb,
                        ),
                    )
                } finally {
                    stream.release()
                }
            } catch (cause: Exception) {
                Result.failure(AppError.TranscriptionFailed(cause.message))
            }
        }
    }

    suspend fun release() = withContext(Dispatchers.Default) {
        mutex.withLock {
            cachedRecognizer?.release()
            cachedRecognizer = null
            cachedLanguage = null
        }
    }

    fun releaseAsync() {
        cleanupScope.launch {
            release()
        }
    }

    private fun getOrCreateRecognizer(
        language: TranscriptionLanguage,
        files: LocalModelFiles,
    ): OfflineRecognizer {
        val existing = cachedRecognizer
        if (existing != null && cachedLanguage == language) {
            return existing
        }

        existing?.release()
        cachedRecognizer = null
        cachedLanguage = null

        val modelConfig = OfflineModelConfig(
            nemo = OfflineNemoEncDecCtcModelConfig(model = files.modelFile.absolutePath),
            tokens = files.tokensFile.absolutePath,
            numThreads = DEFAULT_NUM_THREADS,
            provider = "cpu",
            debug = false,
        )
        val config = OfflineRecognizerConfig(
            featConfig = com.k2fsa.sherpa.onnx.FeatureConfig(
                sampleRate = AudioExtractor.TARGET_SAMPLE_RATE,
                featureDim = DEFAULT_FEATURE_DIM,
            ),
            modelConfig = modelConfig,
            decodingMethod = "greedy_search",
        )
        return OfflineRecognizer(assetManager = null, config = config).also {
            cachedRecognizer = it
            cachedLanguage = language
        }
    }

    private companion object {
        const val DEFAULT_NUM_THREADS = 2
        const val DEFAULT_FEATURE_DIM = 80
    }
}
