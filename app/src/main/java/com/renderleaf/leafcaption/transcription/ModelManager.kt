package com.renderleaf.leafcaption.transcription

import android.content.Context
import android.net.Uri
import android.os.StatFs
import com.renderleaf.leafcaption.domain.AppError
import com.renderleaf.leafcaption.domain.TranscriptionLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

data class LocalModelFiles(
    val modelFile: File,
    val tokensFile: File,
)

/**
 * Manages optional one-time download or local file import of sherpa-onnx models,
 * verifying pinned SHA-256 checksums. No audio or transcripts ever leave the device.
 */
class ModelManager(private val context: Context) {
    private val modelsRoot = File(context.filesDir, "models")

    fun isModelReady(language: TranscriptionLanguage): Boolean =
        getModelFiles(language) != null

    fun getModelFiles(language: TranscriptionLanguage): LocalModelFiles? {
        val dir = languageDir(language)
        val modelFile = File(dir, MODEL_FILE_NAME)
        val tokensFile = File(dir, TOKENS_FILE_NAME)
        return if (modelFile.exists() && modelFile.length() > 0L && tokensFile.exists() && tokensFile.length() > 0L) {
            LocalModelFiles(modelFile, tokensFile)
        } else {
            null
        }
    }

    suspend fun downloadModel(
        language: TranscriptionLanguage,
        onProgress: (Float) -> Unit,
    ): Result<LocalModelFiles> = withContext(Dispatchers.IO) {
        val dir = languageDir(language).apply { mkdirs() }
        val minRequiredBytes = (language.approxSizeMb.toLong() + 40L) * 1024L * 1024L
        if (!hasEnoughStorage(dir, minRequiredBytes)) {
            return@withContext Result.failure(AppError.LowStorage)
        }

        val modelTarget = File(dir, MODEL_FILE_NAME)
        val tokensTarget = File(dir, TOKENS_FILE_NAME)
        val modelTemp = File(dir, "$MODEL_FILE_NAME.part")
        val tokensTemp = File(dir, "$TOKENS_FILE_NAME.part")

        return@withContext try {
            onProgress(0.01f)
            downloadFile(
                url = "$BASE_MODEL_URL/${language.tokensRelativePath}",
                destination = tokensTemp,
                onFraction = { frac -> onProgress(0.01f + frac * 0.04f) },
            )
            if (sha256Hex(tokensTemp) != language.tokensSha256) {
                tokensTemp.delete()
                return@withContext Result.failure(AppError.CorruptModel)
            }

            downloadFile(
                url = "$BASE_MODEL_URL/${language.modelRelativePath}",
                destination = modelTemp,
                onFraction = { frac -> onProgress(0.05f + frac * 0.95f) },
            )
            if (sha256Hex(modelTemp) != language.modelSha256) {
                tokensTemp.delete()
                modelTemp.delete()
                return@withContext Result.failure(AppError.CorruptModel)
            }

            moveIntoPlace(tokensTemp, tokensTarget)
            moveIntoPlace(modelTemp, modelTarget)
            onProgress(1f)
            Result.success(LocalModelFiles(modelTarget, tokensTarget))
        } catch (_: IOException) {
            tokensTemp.delete()
            modelTemp.delete()
            Result.failure(AppError.NoNetwork)
        } catch (cause: Exception) {
            tokensTemp.delete()
            modelTemp.delete()
            Result.failure(AppError.ModelDownloadFailed(cause.message))
        }
    }

    suspend fun importModelFile(
        language: TranscriptionLanguage,
        uri: Uri,
        isTokensFile: Boolean,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val dir = languageDir(language).apply { mkdirs() }
        val target = File(dir, if (isTokensFile) TOKENS_FILE_NAME else MODEL_FILE_NAME)
        val expectedSha = if (isTokensFile) language.tokensSha256 else language.modelSha256
        val temp = File(dir, "${target.name}.part")
        return@withContext try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                temp.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: return@withContext Result.failure(AppError.ModelImportFailed())

            if (temp.length() == 0L) {
                temp.delete()
                return@withContext Result.failure(AppError.CorruptModel)
            }
            if (sha256Hex(temp) != expectedSha) {
                temp.delete()
                return@withContext Result.failure(AppError.CorruptModel)
            }
            moveIntoPlace(temp, target)
            Result.success(Unit)
        } catch (_: Exception) {
            temp.delete()
            Result.failure(AppError.ModelImportFailed())
        }
    }

    fun deleteModel(language: TranscriptionLanguage) {
        languageDir(language).deleteRecursively()
    }

    private fun moveIntoPlace(source: File, destination: File) {
        if (!source.renameTo(destination)) {
            source.copyTo(destination, overwrite = true)
            source.delete()
        }
    }

    private fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun languageDir(language: TranscriptionLanguage): File =
        File(modelsRoot, language.code)

    private fun downloadFile(
        url: String,
        destination: File,
        onFraction: (Float) -> Unit,
    ) {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 60_000
            instanceFollowRedirects = true
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code")
            }
            val totalBytes = connection.contentLengthLong
            var readBytes = 0L
            connection.inputStream.use { input ->
                destination.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        readBytes += read
                        if (totalBytes > 0L) {
                            onFraction((readBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f))
                        }
                    }
                }
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun hasEnoughStorage(dir: File, minBytes: Long): Boolean = runCatching {
        val stat = StatFs(dir.absolutePath)
        stat.availableBytes >= minBytes
    }.getOrDefault(true)

    companion object {
        private const val MODEL_FILE_NAME = "model.int8.onnx"
        private const val TOKENS_FILE_NAME = "tokens.txt"
        const val BASE_MODEL_URL =
            "https://huggingface.co/parismitaglobalsolutions/indicconformer-sherpa-onnx/resolve/main"
    }
}
