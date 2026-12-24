package com.renderleaf.leafcaption.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.renderleaf.leafcaption.domain.AppError
import com.renderleaf.leafcaption.domain.TranscriptionLanguage
import com.renderleaf.leafcaption.transcription.AudioExtractor
import com.renderleaf.leafcaption.transcription.ModelManager
import com.renderleaf.leafcaption.transcription.SherpaOnnxTranscriber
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

    private val modelManager = ModelManager(application)
    private val metadataReader = VideoMetadataReader(application)
    private val audioExtractor = AudioExtractor(application)
    private val sherpaTranscriber = SherpaOnnxTranscriber(modelManager)
    private val transcriber: Transcriber = sherpaTranscriber

    private val _uiState = MutableStateFlow(
        MainUiState(modelReadyMap = snapshotModelReadiness()),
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
        _uiState.update {
            it.copy(
                selectedLanguage = language,
                error = null,
                modelReadyMap = snapshotModelReadiness(),
            )
        }
    }

    fun onDownloadSelectedModel() {
        val state = _uiState.value
        if (state.isBusy) return
        val language = state.selectedLanguage
        _uiState.update {
            it.copy(
                stage = WorkStage.DOWNLOADING_MODEL,
                downloadProgress = 0f,
                error = null,
            )
        }
        viewModelScope.launch {
            modelManager.downloadModel(
                language = language,
                onProgress = { progress ->
                    _uiState.update { it.copy(downloadProgress = progress) }
                },
            ).onSuccess {
                _uiState.update {
                    it.copy(
                        stage = WorkStage.IDLE,
                        downloadProgress = 1f,
                        modelReadyMap = snapshotModelReadiness(),
                        error = null,
                    )
                }
            }.onFailure { cause ->
                _uiState.update {
                    it.copy(
                        stage = WorkStage.IDLE,
                        downloadProgress = 0f,
                        modelReadyMap = snapshotModelReadiness(),
                        error = cause as? AppError ?: AppError.ModelDownloadFailed(),
                    )
                }
            }
        }
    }

    fun onImportModelFile(uri: Uri, isTokensFile: Boolean) {
        val language = _uiState.value.selectedLanguage
        viewModelScope.launch {
            modelManager.importModelFile(language, uri, isTokensFile)
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            modelReadyMap = snapshotModelReadiness(),
                            error = null,
                        )
                    }
                }
                .onFailure { cause ->
                    _uiState.update {
                        it.copy(error = cause as? AppError ?: AppError.ModelImportFailed())
                    }
                }
        }
    }

    fun onDeleteSelectedModel() {
        val state = _uiState.value
        if (state.isBusy) return
        modelManager.deleteModel(state.selectedLanguage)
        sherpaTranscriber.release()
        _uiState.update { it.copy(modelReadyMap = snapshotModelReadiness()) }
    }

    fun onTranscribeClicked() {
        val state = _uiState.value
        if (state.isBusy) return
        val videoInfo = state.videoInfo ?: run {
            _uiState.update { it.copy(error = AppError.UnsupportedVideo) }
            return
        }
        if (!state.isSelectedModelReady) {
            _uiState.update { it.copy(error = AppError.ModelMissing) }
            return
        }

        val language = state.selectedLanguage
        _uiState.update { it.copy(stage = WorkStage.EXTRACTING_AUDIO, error = null) }

        viewModelScope.launch {
            val pcm = audioExtractor.extractMono16kPcm(Uri.parse(videoInfo.uriString))
                .getOrElse { cause ->
                    _uiState.update {
                        it.copy(
                            stage = WorkStage.IDLE,
                            error = cause as? AppError ?: AppError.AudioExtractionFailed(),
                        )
                    }
                    return@launch
                }

            _uiState.update { it.copy(stage = WorkStage.TRANSCRIBING) }
            transcriber.transcribe(
                pcmSamples = pcm,
                sampleRateHz = AudioExtractor.TARGET_SAMPLE_RATE,
                language = language,
            ).onSuccess { transcript ->
                _uiState.update {
                    it.copy(
                        stage = WorkStage.IDLE,
                        transcript = transcript,
                        error = null,
                    )
                }
            }.onFailure { cause ->
                _uiState.update {
                    it.copy(
                        stage = WorkStage.IDLE,
                        error = cause as? AppError ?: AppError.TranscriptionFailed(),
                    )
                }
            }
        }
    }

    fun dismissError() {
        _uiState.update { it.copy(error = null) }
    }

    override fun onCleared() {
        super.onCleared()
        sherpaTranscriber.release()
    }

    private fun snapshotModelReadiness(): Map<TranscriptionLanguage, Boolean> =
        TranscriptionLanguage.entries.associateWith { modelManager.isModelReady(it) }
}
