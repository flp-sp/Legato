package dev.legato.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LegatoDarkColors = darkColorScheme(
    primary = GreenPrimary,
    onPrimary = Color(0xFF06210F),
    primaryContainer = Color(0xFF163B25),
    onPrimaryContainer = GreenSecondary,
    secondary = GreenSecondary,
    onSecondary = Color(0xFF06210F),
    background = DarkBackground,
    onBackground = TextPrimary,
    surface = DarkSurface,
    onSurface = TextPrimary,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = TextSecondary,
    outline = OutlineMuted,
    error = Color(0xFFFF6B6B),
    onError = Color(0xFF2B0000)
)

@Composable
fun LegatoTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LegatoDarkColors,
        typography = LegatoTypography,
        content = content
    )
}
