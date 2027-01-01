package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColorScheme = darkColorScheme(
  primary = CyberCyan,
  onPrimary = Color(0xFF00363D),
  primaryContainer = Color(0xFF004E57),
  onPrimaryContainer = Color(0xFF9CF0FF),
  secondary = CyberTeal,
  onSecondary = Color(0xFF00382E),
  secondaryContainer = Color(0xFF005143),
  onSecondaryContainer = Color(0xFF73F8D4),
  tertiary = OsintAmber,
  onTertiary = Color(0xFF432C00),
  tertiaryContainer = Color(0xFF614000),
  onTertiaryContainer = Color(0xFFFFDEA8),
  background = DarkBackground,
  onBackground = TextPrimary,
  surface = DarkSurface,
  onSurface = TextPrimary,
  surfaceVariant = DarkSurfaceVariant,
  onSurfaceVariant = TextSecondary,
  outline = DarkOutline,
  outlineVariant = DarkOutlineVariant,
  error = AlertRed,
  onError = Color.White
)

@Composable
fun GeoSleuthTheme(
  content: @Composable () -> Unit,
) {
  MaterialTheme(
    colorScheme = DarkColorScheme,
    typography = Typography,
    content = content
  )
}
