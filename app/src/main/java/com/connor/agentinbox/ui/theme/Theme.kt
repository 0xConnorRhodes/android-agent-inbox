package com.connor.agentinbox.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(primary = Color(0xFF1D4ED8), onPrimary = Color.White, background = Color(0xFFF6F7FB), onBackground = Color(0xFF171A22), surface = Color(0xFFFFFFFF), onSurface = Color(0xFF171A22), surfaceVariant = Color(0xFFEDF0F6), onSurfaceVariant = Color(0xFF69707F), outline = Color(0xFFD8DCE5), error = Color(0xFFB3261E))
private val DarkColors = darkColorScheme(primary = Color(0xFF9DB8F7), onPrimary = Color(0xFF0A1A3F), background = Color(0xFF101216), onBackground = Color(0xFFE4E6ED), surface = Color(0xFF171A20), onSurface = Color(0xFFE4E6ED), surfaceVariant = Color(0xFF23262E), onSurfaceVariant = Color(0xFF9AA1AF), outline = Color(0xFF3B414D), error = Color(0xFFF2B8B5))

@Composable
fun AgentInboxTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (darkTheme) DarkColors else LightColors, content = content)
}
