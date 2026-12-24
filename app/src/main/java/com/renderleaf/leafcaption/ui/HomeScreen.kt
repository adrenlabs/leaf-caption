package com.renderleaf.leafcaption.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.renderleaf.leafcaption.BuildConfig
import com.renderleaf.leafcaption.R
import com.renderleaf.leafcaption.domain.AppError
import com.renderleaf.leafcaption.domain.TimingUtils
import com.renderleaf.leafcaption.domain.Transcript
import com.renderleaf.leafcaption.domain.TranscriptionLanguage
import com.renderleaf.leafcaption.ui.theme.NotoSansBengaliFamily
import com.renderleaf.leafcaption.ui.theme.NotoSansDevanagariFamily
import com.renderleaf.leafcaption.ui.theme.NotoSansFamily

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    state: MainUiState,
    onPickVideo: () -> Unit,
    onSelectLanguage: (TranscriptionLanguage) -> Unit,
    onDownloadModel: () -> Unit,
    onImportModelFile: () -> Unit,
    onImportTokensFile: () -> Unit,
    onDeleteModel: () -> Unit,
    onTranscribeClick: () -> Unit,
    onDismissError: () -> Unit,
) {
    Scaffold { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            HeaderSection()

            state.error?.let { error ->
                ErrorCard(error = error, onDismiss = onDismissError)
            }

            VideoSectionCard(
                state = state,
                onPickVideo = onPickVideo,
            )

            LanguageAndModelCard(
                state = state,
                onSelectLanguage = onSelectLanguage,
                onDownloadModel = onDownloadModel,
                onImportModelFile = onImportModelFile,
                onImportTokensFile = onImportTokensFile,
                onDeleteModel = onDeleteModel,
            )

            Button(
                onClick = onTranscribeClick,
                enabled = state.videoInfo != null && state.isSelectedModelReady && !state.isBusy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(text = stringResource(R.string.action_transcribe))
            }

            if (state.isBusy) {
                BusyProgressSection(state = state)
            }

            state.transcript?.let { transcript ->
                TranscriptPreviewCard(transcript = transcript)
            }
        }
    }
}

@Composable
private fun HeaderSection() {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineMedium,
            fontFamily = NotoSansFamily,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = stringResource(R.string.home_subtitle),
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            text = stringResource(R.string.version_label, BuildConfig.VERSION_NAME),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.secondary,
        )
    }
}

@Composable
private fun VideoSectionCard(
    state: MainUiState,
    onPickVideo: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(R.string.section_video),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            val info = state.videoInfo
            if (info == null) {
                Text(
                    text = stringResource(R.string.video_none_selected),
                    style = MaterialTheme.typography.bodyMedium,
                )
            } else {
                Text(
                    text = info.displayName,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                )
                val sizeMb = info.sizeBytes / (1024.0 * 1024.0)
                Text(
                    text = stringResource(
                        R.string.video_details,
                        TimingUtils.formatDurationMs(info.durationMs),
                        info.width,
                        info.height,
                        sizeMb,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
            OutlinedButton(
                onClick = onPickVideo,
                enabled = !state.isBusy,
            ) {
                Text(
                    text = if (info == null) {
                        stringResource(R.string.action_import_video)
                    } else {
                        stringResource(R.string.action_change_video)
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LanguageAndModelCard(
    state: MainUiState,
    onSelectLanguage: (TranscriptionLanguage) -> Unit,
    onDownloadModel: () -> Unit,
    onImportModelFile: () -> Unit,
    onImportTokensFile: () -> Unit,
    onDeleteModel: () -> Unit,
) {
    val selected = state.selectedLanguage
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(R.string.section_language_model),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TranscriptionLanguage.entries.forEach { language ->
                    FilterChip(
                        selected = selected == language,
                        onClick = { onSelectLanguage(language) },
                        enabled = !state.isBusy,
                        label = { Text(languageLabel(language)) },
                    )
                }
            }
            val selectedLabel = languageLabel(selected)
            if (state.isSelectedModelReady) {
                Text(
                    text = stringResource(R.string.model_ready, selectedLabel),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                TextButton(
                    onClick = onDeleteModel,
                    enabled = !state.isBusy,
                ) {
                    Text(stringResource(R.string.action_delete_model))
                }
            } else {
                Text(
                    text = stringResource(R.string.model_missing),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = onDownloadModel,
                        enabled = !state.isBusy,
                    ) {
                        Text(stringResource(R.string.action_download_model, selected.approxSizeMb))
                    }
                    OutlinedButton(
                        onClick = onImportModelFile,
                        enabled = !state.isBusy,
                    ) {
                        Text(stringResource(R.string.action_import_model_file))
                    }
                    OutlinedButton(
                        onClick = onImportTokensFile,
                        enabled = !state.isBusy,
                    ) {
                        Text(stringResource(R.string.action_import_tokens_file))
                    }
                }
            }
        }
    }
}

@Composable
private fun BusyProgressSection(state: MainUiState) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (state.stage == WorkStage.DOWNLOADING_MODEL && state.downloadProgress > 0f) {
            LinearProgressIndicator(
                progress = { state.downloadProgress.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        val statusText = when (state.stage) {
            WorkStage.DOWNLOADING_MODEL -> stringResource(
                R.string.model_downloading,
                languageLabel(state.selectedLanguage),
                (state.downloadProgress * 100f).toInt().coerceIn(0, 100),
            )
            WorkStage.EXTRACTING_AUDIO -> stringResource(R.string.status_extracting)
            WorkStage.TRANSCRIBING -> stringResource(R.string.status_transcribing)
            WorkStage.IDLE -> ""
        }
        Text(text = statusText, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun TranscriptPreviewCard(transcript: Transcript) {
    val fontFamily = remember(transcript.language) { fontForLanguage(transcript.language) }
    val clipboardManager = LocalClipboardManager.current
    var copied by remember(transcript) { mutableStateOf(false) }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.section_transcript),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                if (transcript.words.isNotEmpty() || transcript.fullText.isNotBlank()) {
                    OutlinedButton(
                        onClick = {
                            val formatted = if (transcript.words.isNotEmpty()) {
                                buildString {
                                    appendLine(transcript.fullText)
                                    appendLine()
                                    transcript.words.forEach { word ->
                                        appendLine(
                                            "${TimingUtils.formatTimestampMs(word.startMs)}-${TimingUtils.formatTimestampMs(word.endMs)}  ${word.text}",
                                        )
                                    }
                                }.trim()
                            } else {
                                transcript.fullText
                            }
                            clipboardManager.setText(AnnotatedString(formatted))
                            copied = true
                        },
                    ) {
                        Text(
                            text = if (copied) {
                                stringResource(R.string.action_copied)
                            } else {
                                stringResource(R.string.action_copy_transcript)
                            },
                        )
                    }
                }
            }
            Text(
                text = stringResource(
                    R.string.transcript_summary,
                    transcript.words.size,
                    transcript.language,
                    transcript.processingMs,
                    transcript.peakMemoryMb,
                ),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.secondary,
            )
            transcript.decodeStats?.let { stats ->
                Text(
                    text = stringResource(
                        R.string.decode_stats,
                        TimingUtils.formatDurationMs(stats.decodedDurationMs),
                        stats.sourceSampleRateHz,
                        stats.sourceChannels,
                        stats.encodingLabel,
                        stats.chunkCount,
                        stats.peakAmplitude,
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (transcript.words.isEmpty()) {
                Text(
                    text = stringResource(R.string.transcript_empty),
                    style = MaterialTheme.typography.bodyMedium,
                )
            } else {
                transcript.words.forEach { word ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = word.text,
                            fontFamily = fontFamily,
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(
                            text = "${TimingUtils.formatTimestampMs(word.startMs)} – ${TimingUtils.formatTimestampMs(word.endMs)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ErrorCard(
    error: AppError,
    onDismiss: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = errorMessage(error),
                modifier = Modifier.weight(1f),
                color = MaterialTheme.colorScheme.onErrorContainer,
                style = MaterialTheme.typography.bodyMedium,
            )
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_dismiss))
            }
        }
    }
}

@Composable
private fun languageLabel(language: TranscriptionLanguage): String = when (language) {
    TranscriptionLanguage.BENGALI -> stringResource(R.string.lang_bengali)
    TranscriptionLanguage.HINDI -> stringResource(R.string.lang_hindi)
    TranscriptionLanguage.ENGLISH -> stringResource(R.string.lang_english)
}

@Composable
private fun errorMessage(error: AppError): String = when (error) {
    AppError.ModelMissing -> stringResource(R.string.error_model_missing)
    AppError.CorruptModel -> stringResource(R.string.error_corrupt_model)
    AppError.NoNetwork -> stringResource(R.string.error_no_network)
    is AppError.ModelDownloadFailed -> stringResource(R.string.error_model_download)
    is AppError.ModelImportFailed -> stringResource(R.string.error_model_import)
    AppError.UnsupportedVideo -> stringResource(R.string.error_unsupported_video)
    AppError.NoAudioTrack -> stringResource(R.string.error_no_audio_track)
    AppError.LowStorage -> stringResource(R.string.error_low_storage)
    is AppError.AudioExtractionFailed -> stringResource(R.string.error_audio_extraction)
    is AppError.TranscriptionFailed -> stringResource(R.string.error_transcription_failed)
}

private fun fontForLanguage(languageCode: String): FontFamily = when (languageCode.lowercase()) {
    "hi" -> NotoSansDevanagariFamily
    "bn" -> NotoSansBengaliFamily
    else -> NotoSansFamily
}
