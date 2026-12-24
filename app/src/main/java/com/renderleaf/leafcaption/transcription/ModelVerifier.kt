package com.renderleaf.leafcaption.transcription

import com.renderleaf.leafcaption.domain.AppError
import java.io.File
import java.io.InputStream
import java.security.MessageDigest

/**
 * Pure-JVM file staging and SHA-256 verification helper used by [ModelManager] so download
 * and import corruption handling can be thoroughly unit tested without Android APIs.
 */
object ModelVerifier {
    fun sha256Hex(file: File): String {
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

    fun verifyFileOrDelete(file: File, expectedSha256: String): Result<Unit> {
        if (!file.exists() || file.length() == 0L) {
            file.delete()
            return Result.failure(AppError.CorruptModel)
        }
        val actual = sha256Hex(file)
        return if (actual.equals(expectedSha256, ignoreCase = true)) {
            Result.success(Unit)
        } else {
            file.delete()
            Result.failure(AppError.CorruptModel)
        }
    }

    fun stageAndVerifyStream(
        inputStream: InputStream,
        targetFile: File,
        expectedSha256: String,
    ): Result<File> {
        targetFile.parentFile?.mkdirs()
        val tempFile = File(targetFile.parentFile, "${targetFile.name}.part")
        return try {
            inputStream.use { input ->
                tempFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
            val verification = verifyFileOrDelete(tempFile, expectedSha256)
            if (verification.isFailure) {
                return Result.failure(verification.exceptionOrNull() ?: AppError.CorruptModel)
            }
            moveIntoPlace(tempFile, targetFile)
            Result.success(targetFile)
        } catch (_: Exception) {
            tempFile.delete()
            Result.failure(AppError.ModelImportFailed())
        }
    }

    fun moveIntoPlace(source: File, destination: File) {
        if (!source.renameTo(destination)) {
            source.copyTo(destination, overwrite = true)
            source.delete()
        }
    }
}
