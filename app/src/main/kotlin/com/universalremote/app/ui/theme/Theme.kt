package com.universalremote.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.universalremote.core.security.ThemePreference

private val DarkColors = darkColorScheme(
    primary = Color(0xFF4F9CFF),
    onPrimary = Color(0xFF002B5C),
    primaryContainer = Color(0xFF15457A),
    onPrimaryContainer = Color(0xFFD6E6FF),
    secondary = Color(0xFF38D399),
    onSecondary = Color(0xFF003824),
    background = Color(0xFF0E1117),
    onBackground = Color(0xFFE6EDF3),
    surface = Color(0xFF161B22),
    onSurface = Color(0xFFE6EDF3),
    surfaceVariant = Color(0xFF21262D),
    onSurfaceVariant = Color(0xFF9EA7B3),
    error = Color(0xFFFF6B6B),
    onError = Color(0xFF490006)
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF0B62D6),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD8E8FF),
    onPrimaryContainer = Color(0xFF001C3B),
    secondary = Color(0xFF0E9F6E),
    onSecondary = Color.White,
    background = Color(0xFFF6F8FA),
    onBackground = Color(0xFF1F2328),
    surface = Color.White,
    onSurface = Color(0xFF1F2328),
    surfaceVariant = Color(0xFFEAECEF),
    onSurfaceVariant = Color(0xFF57606A),
    error = Color(0xFFD1242F),
    onError = Color.White
)

@Composable
fun UniversalRemoteTheme(
    themePreference: ThemePreference = ThemePreference.SYSTEM,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themePreference) {
        ThemePreference.SYSTEM -> isSystemInDarkTheme()
        ThemePreference.LIGHT -> false
        ThemePreference.DARK -> true
    }
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content
    )
}
