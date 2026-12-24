package com.renderleaf.leafcaption.ui

import com.renderleaf.leafcaption.domain.AppError
import com.renderleaf.leafcaption.domain.Transcript
import com.renderleaf.leafcaption.domain.TranscriptionLanguage
import com.renderleaf.leafcaption.domain.VideoInfo

enum class WorkStage {
    IDLE,
    DOWNLOADING_MODEL,
    EXTRACTING_AUDIO,
    TRANSCRIBING,
}

data class MainUiState(
    val videoInfo: VideoInfo? = null,
    val selectedLanguage: TranscriptionLanguage = TranscriptionLanguage.BENGALI,
    val modelReadyMap: Map<TranscriptionLanguage, Boolean> = emptyMap(),
    val stage: WorkStage = WorkStage.IDLE,
    val downloadProgress: Float = 0f,
    val transcript: Transcript? = null,
    val error: AppError? = null,
) {
    val isSelectedModelReady: Boolean
        get() = modelReadyMap[selectedLanguage] == true

    val isBusy: Boolean
        get() = stage != WorkStage.IDLE
}
