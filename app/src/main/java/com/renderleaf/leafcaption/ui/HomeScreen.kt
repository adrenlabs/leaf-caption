package com.renderleaf.leafcaption.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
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
    onOpenApiKeyDialog: () -> Unit,
    onDismissApiKeyDialog: () -> Unit,
    onSaveApiKey: (String) -> Unit,
    onClearApiKey: () -> Unit,
    onTranscribeClick: () -> Unit,
    onConfirmUpload: () -> Unit,
    onDismissConsent: () -> Unit,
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
            HeaderRow(
                hasApiKey = state.hasApiKey,
                onOpenApiKeyDialog = onOpenApiKeyDialog,
            )

            state.error?.let { error ->
                ErrorCard(error = error, onDismiss = onDismissError)
            }

            VideoSectionCard(
                state = state,
                onPickVideo = onPickVideo,
            )

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = stringResource(R.string.section_language),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TranscriptionLanguage.entries.forEach { language ->
                            FilterChip(
                                selected = state.selectedLanguage == language,
                                onClick = { onSelectLanguage(language) },
                                enabled = !state.isBusy,
                                label = { Text(languageLabel(language)) },
                            )
                        }
                    }
                }
            }

            Button(
                onClick = onTranscribeClick,
                enabled = state.videoInfo != null && !state.isBusy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(text = stringResource(R.string.action_transcribe))
            }

            if (state.isBusy) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text(
                        text = when (state.stage) {
                            TranscriptionStage.EXTRACTING_AUDIO -> stringResource(R.string.status_extracting)
                            TranscriptionStage.TRANSCRIBING -> stringResource(R.string.status_transcribing)
                            TranscriptionStage.IDLE -> ""
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }

            state.transcript?.let { transcript ->
                TranscriptPreviewCard(transcript = transcript)
            }
        }
    }

    if (state.showApiKeyDialog) {
        ApiKeyDialog(
            hasExistingKey = state.hasApiKey,
            onSave = onSaveApiKey,
            onClear = onClearApiKey,
            onDismiss = onDismissApiKeyDialog,
        )
    }

    if (state.showConsentDialog) {
        AlertDialog(
            onDismissRequest = onDismissConsent,
            title = { Text(stringResource(R.string.consent_dialog_title)) },
            text = { Text(stringResource(R.string.consent_dialog_body)) },
            confirmButton = {
                Button(onClick = onConfirmUpload) {
                    Text(stringResource(R.string.action_upload_and_transcribe))
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissConsent) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun HeaderRow(
    hasApiKey: Boolean,
    onOpenApiKeyDialog: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Column(modifier = Modifier.weight(1f)) {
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
        OutlinedButton(onClick = onOpenApiKeyDialog) {
            Text(
                text = if (hasApiKey) {
                    stringResource(R.string.action_api_key_saved)
                } else {
                    stringResource(R.string.action_api_key)
                },
            )
        }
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

@Composable
private fun TranscriptPreviewCard(transcript: Transcript) {
    val fontFamily = remember(transcript.language) { fontForLanguage(transcript.language) }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.section_transcript),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            val langLabel = transcript.language.ifBlank { stringResource(R.string.language_unknown) }
            Text(
                text = stringResource(R.string.transcript_summary, transcript.words.size, langLabel),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.secondary,
            )
            if (transcript.words.isEmpty()) {
                Text(
                    text = stringResource(R.string.transcript_empty),
                    style = MaterialTheme.typography.bodyMedium,
                )
            } else {
                transcript.words.take(40).forEach { word ->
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
private fun ApiKeyDialog(
    hasExistingKey: Boolean,
    onSave: (String) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    var keyInput by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.api_key_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.api_key_dialog_body),
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(modifier = Modifier.height(4.dp))
                OutlinedTextField(
                    value = keyInput,
                    onValueChange = { keyInput = it },
                    label = { Text(stringResource(R.string.api_key_field_label)) },
                    placeholder = { Text(stringResource(R.string.api_key_field_hint)) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(keyInput) },
                enabled = keyInput.isNotBlank(),
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (hasExistingKey) {
                    TextButton(onClick = onClear) {
                        Text(stringResource(R.string.action_clear))
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        },
    )
}

@Composable
private fun languageLabel(language: TranscriptionLanguage): String = when (language) {
    TranscriptionLanguage.AUTO -> stringResource(R.string.lang_auto)
    TranscriptionLanguage.HINDI -> stringResource(R.string.lang_hindi)
    TranscriptionLanguage.BENGALI -> stringResource(R.string.lang_bengali)
    TranscriptionLanguage.ENGLISH -> stringResource(R.string.lang_english)
}

@Composable
private fun errorMessage(error: AppError): String = when (error) {
    AppError.NoNetwork -> stringResource(R.string.error_no_network)
    AppError.MissingApiKey -> stringResource(R.string.error_missing_api_key)
    AppError.BadApiKey -> stringResource(R.string.error_bad_api_key)
    AppError.RateLimit -> stringResource(R.string.error_rate_limit)
    AppError.UnsupportedVideo -> stringResource(R.string.error_unsupported_video)
    AppError.NoAudioTrack -> stringResource(R.string.error_no_audio_track)
    AppError.LowStorage -> stringResource(R.string.error_low_storage)
    is AppError.AudioExtractionFailed -> stringResource(R.string.error_audio_extraction)
    is AppError.TranscriptionFailed -> stringResource(R.string.error_transcription_failed)
}

private fun fontForLanguage(languageCode: String): FontFamily = when (languageCode.lowercase()) {
    "hi", "hindi" -> NotoSansDevanagariFamily
    "bn", "bengali" -> NotoSansBengaliFamily
    else -> NotoSansFamily
}
