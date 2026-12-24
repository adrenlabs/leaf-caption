package com.renderleaf.leafcaption

import com.renderleaf.leafcaption.domain.AppError
import com.renderleaf.leafcaption.transcription.ModelVerifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.security.MessageDigest

class ModelVerifierTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun verifyFilePassesWhenSha256Matches() {
        val payload = "indicconformer-valid-bytes".toByteArray()
        val file = tempFolder.newFile("model.part").apply { writeBytes(payload) }

        val result = ModelVerifier.verifyFileOrDelete(file, sha256(payload))

        assertTrue(result.isSuccess)
        assertTrue(file.exists())
    }

    @Test
    fun verifyFileFailsAndDeletesFileOnSha256Mismatch() {
        val payload = "corrupt-bytes".toByteArray()
        val file = tempFolder.newFile("model.part").apply { writeBytes(payload) }

        val result = ModelVerifier.verifyFileOrDelete(file, "0".repeat(64))

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is AppError.CorruptModel)
        assertFalse("Temp file must be deleted on mismatch", file.exists())
    }

    @Test
    fun verifyFileFailsAndDeletesEmptyFile() {
        val file = tempFolder.newFile("empty.part")

        val result = ModelVerifier.verifyFileOrDelete(file, sha256(ByteArray(0)))

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is AppError.CorruptModel)
        assertFalse(file.exists())
    }

    @Test
    fun stageAndVerifyStreamReplacesTargetOnValidImport() {
        val target = tempFolder.root.resolve("models/bn/model.int8.onnx")
        val payload = "valid-imported-model".toByteArray()

        val result = ModelVerifier.stageAndVerifyStream(
            inputStream = ByteArrayInputStream(payload),
            targetFile = target,
            expectedSha256 = sha256(payload),
        )

        assertTrue(result.isSuccess)
        assertTrue(target.exists())
        assertEquals(payload.toList(), target.readBytes().toList())
        assertFalse(target.parentFile!!.resolve("${target.name}.part").exists())
    }

    @Test
    fun stageAndVerifyStreamPreservesExistingTargetOnCorruptImport() {
        val target = tempFolder.root.resolve("models/bn/tokens.txt").apply {
            parentFile?.mkdirs()
            writeText("existing-good-tokens")
        }

        val result = ModelVerifier.stageAndVerifyStream(
            inputStream = ByteArrayInputStream("tampered".toByteArray()),
            targetFile = target,
            expectedSha256 = sha256("expected-good".toByteArray()),
        )

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is AppError.CorruptModel)
        assertEquals("existing-good-tokens", target.readText())
        assertFalse(target.parentFile!!.resolve("${target.name}.part").exists())
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
