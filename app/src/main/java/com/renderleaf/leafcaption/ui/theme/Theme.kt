package com.renderleaf.leafcaption.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColors = darkColorScheme(
    primary = Color(0xFF81C784),
    onPrimary = Color(0xFF0A2E10),
    secondary = Color(0xFFA5D6A7),
    background = Color(0xFF101411),
    onBackground = Color(0xFFE6ECE7),
    surface = Color(0xFF181D19),
    onSurface = Color(0xFFE6ECE7),
)

@Composable
fun LeafCaptionTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColors,
        content = content,
    )
}
