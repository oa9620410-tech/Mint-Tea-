package com.anterago.minttea.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Colors = lightColorScheme(
    primary = Color(0xFF2E6B4F),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE3F0E8),
    onPrimaryContainer = Color(0xFF173B2B),
    secondary = Color(0xFF6B7F72),
    background = Color(0xFFF7FAF8),
    onBackground = Color(0xFF1B2420),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1B2420),
    surfaceVariant = Color(0xFFE7EFEA),
    onSurfaceVariant = Color(0xFF5A675F),
    outline = Color(0xFFB9C6BE),
    outlineVariant = Color(0xFFD6E0DA),
    error = Color(0xFFB3261E),
)

@Composable
fun MintTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Colors, content = content)
}
