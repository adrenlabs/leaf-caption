package com.renderleaf.leafcaption.transcription

import com.renderleaf.leafcaption.domain.Transcript
import com.renderleaf.leafcaption.domain.TranscriptionLanguage
import java.io.File

interface Transcriber {
    suspend fun transcribe(
        audioFile: File,
        apiKey: String,
        language: TranscriptionLanguage,
    ): Result<Transcript>
}
