package com.renderleaf.leafcaption.ui

import com.renderleaf.leafcaption.domain.AppError
import com.renderleaf.leafcaption.domain.Transcript
import com.renderleaf.leafcaption.domain.TranscriptionLanguage
import com.renderleaf.leafcaption.domain.VideoInfo

enum class TranscriptionStage {
    IDLE,
    EXTRACTING_AUDIO,
    TRANSCRIBING,
}

data class MainUiState(
    val videoInfo: VideoInfo? = null,
    val selectedLanguage: TranscriptionLanguage = TranscriptionLanguage.AUTO,
    val hasApiKey: Boolean = false,
    val showApiKeyDialog: Boolean = false,
    val showConsentDialog: Boolean = false,
    val stage: TranscriptionStage = TranscriptionStage.IDLE,
    val transcript: Transcript? = null,
    val error: AppError? = null,
) {
    val isBusy: Boolean
        get() = stage != TranscriptionStage.IDLE
}
