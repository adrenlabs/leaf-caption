package com.renderleaf.leafcaption.transcription

import com.renderleaf.leafcaption.domain.AppError
import com.renderleaf.leafcaption.domain.Transcript
import com.renderleaf.leafcaption.domain.TranscriptionLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

class GroqWhisperTranscriber(
    private val client: OkHttpClient = defaultHttpClient(),
    private val endpointUrl: String = GROQ_TRANSCRIPTIONS_URL,
) : Transcriber {

    override suspend fun transcribe(
        audioFile: File,
        apiKey: String,
        language: TranscriptionLanguage,
    ): Result<Transcript> = withContext(Dispatchers.IO) {
        val trimmedKey = apiKey.trim()
        if (trimmedKey.isEmpty()) {
            return@withContext Result.failure(AppError.MissingApiKey)
        }
        if (!audioFile.exists() || audioFile.length() == 0L) {
            return@withContext Result.failure(AppError.AudioExtractionFailed("Audio file is empty"))
        }

        val multipartBuilder = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart(
                name = "file",
                filename = audioFile.name,
                body = audioFile.asRequestBody(AUDIO_MP4_MEDIA_TYPE),
            )
            .addFormDataPart("model", MODEL_WHISPER_LARGE_V3)
            .addFormDataPart("response_format", "verbose_json")
            .addFormDataPart("timestamp_granularities[]", "word")

        language.apiCode?.let { code ->
            multipartBuilder.addFormDataPart("language", code)
        }

        val request = Request.Builder()
            .url(endpointUrl)
            .addHeader("Authorization", "Bearer $trimmedKey")
            .post(multipartBuilder.build())
            .build()

        return@withContext try {
            client.newCall(request).execute().use { response ->
                when (response.code) {
                    in 200..299 -> {
                        val body = response.body?.string().orEmpty()
                        if (body.isBlank()) {
                            Result.failure(AppError.TranscriptionFailed("Empty response"))
                        } else {
                            GroqResponseParser.parse(body)
                        }
                    }

                    401, 403 -> Result.failure(AppError.BadApiKey)
                    429 -> Result.failure(AppError.RateLimit)
                    else -> Result.failure(AppError.TranscriptionFailed("HTTP ${response.code}"))
                }
            }
        } catch (_: IOException) {
            Result.failure(AppError.NoNetwork)
        } catch (_: Exception) {
            Result.failure(AppError.TranscriptionFailed())
        }
    }

    companion object {
        const val GROQ_TRANSCRIPTIONS_URL = "https://api.groq.com/openai/v1/audio/transcriptions"
        const val MODEL_WHISPER_LARGE_V3 = "whisper-large-v3"
        private val AUDIO_MP4_MEDIA_TYPE = "audio/mp4".toMediaType()

        private fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(120, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .build()
    }
}
