package dev.legato.desktop.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val GreenPrimary = Color(0xFF1DB954)
val GreenSecondary = Color(0xFF1ED760)
val DarkBackground = Color(0xFF121212)
val DarkSurface = Color(0xFF1E1E1E)
val DarkSurfaceVariant = Color(0xFF2A2A2A)
val TextPrimary = Color(0xFFF5F5F5)
val TextSecondary = Color(0xFFB3B3B3)
val OutlineMuted = Color(0xFF3A3A3A)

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

val LegatoTypography = Typography()

@Composable
fun LegatoTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LegatoDarkColors,
        typography = LegatoTypography,
        content = content
    )
}
