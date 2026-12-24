package com.renderleaf.leafcaption.transcription

import com.renderleaf.leafcaption.domain.Transcript
import com.renderleaf.leafcaption.domain.TranscriptionLanguage

interface Transcriber {
    suspend fun transcribe(
        pcmSamples: FloatArray,
        sampleRateHz: Int,
        language: TranscriptionLanguage,
    ): Result<Transcript>
}
