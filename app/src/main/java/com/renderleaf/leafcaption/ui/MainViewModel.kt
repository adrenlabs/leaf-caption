package com.renderleaf.leafcaption.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.renderleaf.leafcaption.domain.AppError
import com.renderleaf.leafcaption.domain.TranscriptionLanguage
import com.renderleaf.leafcaption.transcription.ApiKeyStore
import com.renderleaf.leafcaption.transcription.AudioExtractor
import com.renderleaf.leafcaption.transcription.GroqWhisperTranscriber
import com.renderleaf.leafcaption.transcription.Transcriber
import com.renderleaf.leafcaption.transcription.VideoMetadataReader
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class MainViewModel(
    application: Application,
) : AndroidViewModel(application) {

    private val apiKeyStore = ApiKeyStore(application)
    private val metadataReader = VideoMetadataReader(application)
    private val audioExtractor = AudioExtractor(application)
    private val transcriber: Transcriber = GroqWhisperTranscriber()

    private val _uiState = MutableStateFlow(
        MainUiState(hasApiKey = apiKeyStore.hasGroqApiKey()),
    )
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    fun onVideoSelected(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(error = null, transcript = null) }
            metadataReader.read(uri)
                .onSuccess { info ->
                    _uiState.update { it.copy(videoInfo = info, error = null) }
                }
                .onFailure { cause ->
                    _uiState.update { it.copy(error = cause as? AppError ?: AppError.UnsupportedVideo) }
                }
        }
    }

    fun onLanguageSelected(language: TranscriptionLanguage) {
        _uiState.update { it.copy(selectedLanguage = language) }
    }

    fun openApiKeyDialog() {
        _uiState.update { it.copy(showApiKeyDialog = true) }
    }

    fun dismissApiKeyDialog() {
        _uiState.update { it.copy(showApiKeyDialog = false) }
    }

    fun saveApiKey(rawKey: String) {
        viewModelScope.launch {
            apiKeyStore.saveGroqApiKey(rawKey)
            _uiState.update {
                it.copy(
                    hasApiKey = apiKeyStore.hasGroqApiKey(),
                    showApiKeyDialog = false,
                    error = if (it.error is AppError.MissingApiKey || it.error is AppError.BadApiKey) null else it.error,
                )
            }
        }
    }

    fun clearApiKey() {
        apiKeyStore.clearGroqApiKey()
        _uiState.update { it.copy(hasApiKey = false, showApiKeyDialog = false) }
    }

    fun onTranscribeClicked() {
        val state = _uiState.value
        if (state.isBusy) return
        if (state.videoInfo == null) {
            _uiState.update { it.copy(error = AppError.UnsupportedVideo) }
            return
        }
        if (!state.hasApiKey) {
            _uiState.update { it.copy(error = AppError.MissingApiKey, showApiKeyDialog = true) }
            return
        }
        _uiState.update { it.copy(error = null, showConsentDialog = true) }
    }

    fun dismissConsentDialog() {
        _uiState.update { it.copy(showConsentDialog = false) }
    }

    fun confirmUploadAndTranscribe() {
        val videoInfo = _uiState.value.videoInfo ?: return
        val language = _uiState.value.selectedLanguage
        _uiState.update { it.copy(showConsentDialog = false, error = null, stage = TranscriptionStage.EXTRACTING_AUDIO) }

        viewModelScope.launch {
            val apiKey = apiKeyStore.loadGroqApiKey()
            if (apiKey.isNullOrBlank()) {
                _uiState.update {
                    it.copy(
                        stage = TranscriptionStage.IDLE,
                        hasApiKey = false,
                        error = AppError.MissingApiKey,
                        showApiKeyDialog = true,
                    )
                }
                return@launch
            }

            val extractionResult = audioExtractor.extractCompressedMonoAudio(Uri.parse(videoInfo.uriString))
            val audioFile = extractionResult.getOrElse { cause ->
                _uiState.update {
                    it.copy(
                        stage = TranscriptionStage.IDLE,
                        error = cause as? AppError ?: AppError.AudioExtractionFailed(),
                    )
                }
                return@launch
            }

            _uiState.update { it.copy(stage = TranscriptionStage.TRANSCRIBING) }
            try {
                transcriber.transcribe(audioFile, apiKey, language)
                    .onSuccess { transcript ->
                        _uiState.update {
                            it.copy(
                                stage = TranscriptionStage.IDLE,
                                transcript = transcript,
                                error = null,
                            )
                        }
                    }
                    .onFailure { cause ->
                        _uiState.update {
                            it.copy(
                                stage = TranscriptionStage.IDLE,
                                error = cause as? AppError ?: AppError.TranscriptionFailed(),
                            )
                        }
                    }
            } finally {
                audioFile.delete()
            }
        }
    }

    fun dismissError() {
        _uiState.update { it.copy(error = null) }
    }
}
