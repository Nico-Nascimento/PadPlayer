package com.nico.padplayer.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Tema escuro: confortável no palco/altar, com destaque dourado.
private val AppColors = darkColorScheme(
    primary = Color(0xFFE0B25C),
    onPrimary = Color(0xFF241A00),
    primaryContainer = Color(0xFF3A2F17),
    onPrimaryContainer = Color(0xFFF6DDA6),
    secondary = Color(0xFF9DB0FF),
    onSecondary = Color(0xFF0D1A4A),
    background = Color(0xFF0F1115),
    onBackground = Color(0xFFECECEC),
    surface = Color(0xFF13161B),
    onSurface = Color(0xFFECECEC),
    surfaceVariant = Color(0xFF1E222A),
    onSurfaceVariant = Color(0xFFA7AEB9),
    surfaceContainer = Color(0xFF1A1D24),
    surfaceContainerHigh = Color(0xFF22262E),
    surfaceContainerHighest = Color(0xFF2A2F38),
    outline = Color(0xFF3A404B),
    error = Color(0xFFFF8A80),
)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = AppColors, content = content)
}
