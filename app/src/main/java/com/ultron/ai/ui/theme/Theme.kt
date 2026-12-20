package com.ultron.ai.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object UltronColors {
    val Background = Color(0xFF050A14)
    val Background2 = Color(0xFF0A1426)
    val Surface = Color(0xFF0C1626)
    val Blue = Color(0xFF2979FF)
    val TextDim = Color(0xFF8FA6C2)
    val Ok = Color(0xFF00E676)
    val Off = Color(0xFFFF5252)
    val Warn = Color(0xFFFFD740)
}

fun accentFor(name: String): Long = when (name) {
    "purple" -> 0xFFB388FF
    "green" -> 0xFF69F0AE
    "orange" -> 0xFFFFAB40
    "red" -> 0xFFFF5252
    else -> 0xFF00E5FF
}

val AccentNames = listOf("cyan", "purple", "green", "orange", "red")

@Composable
fun UltronTheme(accent: String, content: @Composable () -> Unit) {
    val a = Color(accentFor(accent))
    val scheme = darkColorScheme(
        primary = a, secondary = UltronColors.Blue,
        background = UltronColors.Background, surface = UltronColors.Surface,
        onPrimary = Color.Black, onBackground = Color(0xFFE6F1FF), onSurface = Color(0xFFE6F1FF),
        surfaceVariant = UltronColors.Surface, onSurfaceVariant = UltronColors.TextDim
    )
    MaterialTheme(colorScheme = scheme, content = content)
}
