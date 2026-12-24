package com.renderleaf.leafcaption.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.renderleaf.leafcaption.domain.AppError
import com.renderleaf.leafcaption.domain.Transcript
import com.renderleaf.leafcaption.domain.TranscriptMerger
import com.renderleaf.leafcaption.domain.TranscriptionLanguage
import com.renderleaf.leafcaption.transcription.AudioExtractor
import com.renderleaf.leafcaption.transcription.ModelManager
import com.renderleaf.leafcaption.transcription.SherpaOnnxTranscriber
import com.renderleaf.leafcaption.transcription.Transcriber
import com.renderleaf.leafcaption.transcription.VideoMetadataReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
        viewModelScope.launch {
            val readiness = withContext(Dispatchers.IO) { snapshotModelReadiness() }
            _uiState.update {
                it.copy(
                    selectedLanguage = language,
                    error = null,
                    modelReadyMap = readiness,
                )
            }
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
                val readiness = withContext(Dispatchers.IO) { snapshotModelReadiness() }
                _uiState.update {
                    it.copy(
                        stage = WorkStage.IDLE,
                        downloadProgress = 1f,
                        modelReadyMap = readiness,
                        error = null,
                    )
                }
            }.onFailure { cause ->
                val readiness = withContext(Dispatchers.IO) { snapshotModelReadiness() }
                _uiState.update {
                    it.copy(
                        stage = WorkStage.IDLE,
                        downloadProgress = 0f,
                        modelReadyMap = readiness,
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
                    val readiness = withContext(Dispatchers.IO) { snapshotModelReadiness() }
                    _uiState.update {
                        it.copy(
                            modelReadyMap = readiness,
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
        val language = state.selectedLanguage
        viewModelScope.launch {
            sherpaTranscriber.release()
            modelManager.deleteModel(language)
            val readiness = withContext(Dispatchers.IO) { snapshotModelReadiness() }
            _uiState.update { it.copy(modelReadyMap = readiness) }
        }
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
        _uiState.update { it.copy(stage = WorkStage.TRANSCRIBING, error = null) }

        viewModelScope.launch {
            val chunkTranscripts = mutableListOf<Pair<Long, Transcript>>()
            var transcriptionError: AppError? = null

            val extractResult = audioExtractor.extractChunks(Uri.parse(videoInfo.uriString)) { chunk ->
                if (transcriptionError != null) return@extractChunks
                transcriber.transcribe(
                    pcmSamples = chunk.samples,
                    sampleRateHz = chunk.sampleRateHz,
                    language = language,
                ).onSuccess { partial ->
                    chunkTranscripts.add(chunk.offsetMs to partial)
                }.onFailure { cause ->
                    transcriptionError = cause as? AppError ?: AppError.TranscriptionFailed()
                }
            }

            val failure = transcriptionError ?: (extractResult.exceptionOrNull() as? AppError)
            if (failure != null) {
                _uiState.update {
                    it.copy(
                        stage = WorkStage.IDLE,
                        error = failure,
                    )
                }
            } else if (extractResult.isFailure) {
                _uiState.update {
                    it.copy(
                        stage = WorkStage.IDLE,
                        error = AppError.AudioExtractionFailed(),
                    )
                }
            } else {
                val merged = TranscriptMerger.mergeChunks(language, chunkTranscripts).copy(
                    decodeStats = extractResult.getOrNull(),
                )
                _uiState.update {
                    it.copy(
                        stage = WorkStage.IDLE,
                        transcript = merged,
                        error = null,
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
        sherpaTranscriber.releaseAsync()
    }

    private fun snapshotModelReadiness(): Map<TranscriptionLanguage, Boolean> =
        TranscriptionLanguage.entries.associateWith { modelManager.isModelReady(it) }
}
