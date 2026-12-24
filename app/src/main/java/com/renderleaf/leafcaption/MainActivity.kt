package com.renderleaf.leafcaption

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.renderleaf.leafcaption.ui.HomeScreen
import com.renderleaf.leafcaption.ui.MainViewModel
import com.renderleaf.leafcaption.ui.theme.LeafCaptionTheme

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            LeafCaptionTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                val videoPickerLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.PickVisualMedia(),
                ) { uri ->
                    if (uri != null) {
                        viewModel.onVideoSelected(uri)
                    }
                }

                HomeScreen(
                    state = uiState,
                    onPickVideo = {
                        videoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly),
                        )
                    },
                    onSelectLanguage = viewModel::onLanguageSelected,
                    onOpenApiKeyDialog = viewModel::openApiKeyDialog,
                    onDismissApiKeyDialog = viewModel::dismissApiKeyDialog,
                    onSaveApiKey = viewModel::saveApiKey,
                    onClearApiKey = viewModel::clearApiKey,
                    onTranscribeClick = viewModel::onTranscribeClicked,
                    onConfirmUpload = viewModel::confirmUploadAndTranscribe,
                    onDismissConsent = viewModel::dismissConsentDialog,
                    onDismissError = viewModel::dismissError,
                )
            }
        }
    }
}
