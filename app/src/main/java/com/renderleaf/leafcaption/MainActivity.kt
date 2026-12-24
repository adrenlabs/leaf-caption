package com.renderleaf.leafcaption

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.renderleaf.leafcaption.ui.theme.LeafCaptionTheme
import com.renderleaf.leafcaption.ui.theme.NotoSansBengaliFamily
import com.renderleaf.leafcaption.ui.theme.NotoSansDevanagariFamily
import com.renderleaf.leafcaption.ui.theme.NotoSansFamily

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            LeafCaptionTheme {
                FoundationScreen()
            }
        }
    }
}

@Composable
private fun FoundationScreen() {
    Scaffold { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineLarge,
                fontFamily = NotoSansFamily,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = stringResource(R.string.home_subtitle),
                style = MaterialTheme.typography.bodyLarge,
                fontFamily = NotoSansFamily,
            )
            Text(
                text = stringResource(R.string.version_label, BuildConfig.VERSION_NAME),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.secondary,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.home_status),
                style = MaterialTheme.typography.bodyMedium,
            )
            FontSampleCard(
                text = stringResource(R.string.sample_english),
                fontFamily = NotoSansFamily,
            )
            FontSampleCard(
                text = stringResource(R.string.sample_hindi),
                fontFamily = NotoSansDevanagariFamily,
            )
            FontSampleCard(
                text = stringResource(R.string.sample_bengali),
                fontFamily = NotoSansBengaliFamily,
            )
        }
    }
}

@Composable
private fun FontSampleCard(
    text: String,
    fontFamily: FontFamily,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = text,
            modifier = Modifier.padding(16.dp),
            style = MaterialTheme.typography.titleMedium,
            fontFamily = fontFamily,
            fontWeight = FontWeight.Bold,
        )
    }
}
