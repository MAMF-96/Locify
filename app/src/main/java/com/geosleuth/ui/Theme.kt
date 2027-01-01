package com.geosleuth.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// Survey-map colours: paper, ink, contour brown, woodland green
private val Light = lightColorScheme(
  primary = Color(0xFF8C3D17), onPrimary = Color.White, primaryContainer = Color(0xFFF7DDCF), onPrimaryContainer = Color(0xFF3A1505),
  secondary = Color(0xFF2F5D4A), onSecondary = Color.White, secondaryContainer = Color(0xFFD5E6DA), onSecondaryContainer = Color(0xFF0E2A1E),
  tertiary = Color(0xFF6B5300), onTertiary = Color.White, tertiaryContainer = Color(0xFFF6E3A8), onTertiaryContainer = Color(0xFF2B2100),
  error = Color(0xFFA3211B), onError = Color.White, errorContainer = Color(0xFFF9D9D5), onErrorContainer = Color(0xFF410806),
  background = Color(0xFFF6F4EE), onBackground = Color(0xFF1C2226), surface = Color(0xFFF6F4EE), onSurface = Color(0xFF1C2226),
  surfaceVariant = Color(0xFFE7E3D8), onSurfaceVariant = Color(0xFF4C5157), outline = Color(0xFF747A7E), outlineVariant = Color(0xFFCFCABD),
  surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFFCFBF7), surfaceContainer = Color(0xFFF1EEE6),
  surfaceContainerHigh = Color(0xFFEBE7DD), surfaceContainerHighest = Color(0xFFE5E1D6),
)

private val Dark = darkColorScheme(
  primary = Color(0xFFF2A888), onPrimary = Color(0xFF4A1C07), primaryContainer = Color(0xFF6A2E12), onPrimaryContainer = Color(0xFFFFDBCC),
  secondary = Color(0xFF9CCDB3), onSecondary = Color(0xFF0B3323), secondaryContainer = Color(0xFF234A39), onSecondaryContainer = Color(0xFFCDE9D8),
  tertiary = Color(0xFFE5C55C), onTertiary = Color(0xFF3A2E00), tertiaryContainer = Color(0xFF544300), onTertiaryContainer = Color(0xFFFBE7A6),
  error = Color(0xFFF5B0A9), onError = Color(0xFF5F0F0B), errorContainer = Color(0xFF7D1D18), onErrorContainer = Color(0xFFFBDAD6),
  background = Color(0xFF12161A), onBackground = Color(0xFFE4E3DE), surface = Color(0xFF12161A), onSurface = Color(0xFFE4E3DE),
  surfaceVariant = Color(0xFF343A3F), onSurfaceVariant = Color(0xFFC1C5C8), outline = Color(0xFF8C9296), outlineVariant = Color(0xFF3F464B),
  surfaceContainerLowest = Color(0xFF0D1013), surfaceContainerLow = Color(0xFF191E22), surfaceContainer = Color(0xFF1E2327),
  surfaceContainerHigh = Color(0xFF282E32), surfaceContainerHighest = Color(0xFF33393E),
)

private val Type = Typography().run {
  val serif = FontFamily.Serif
  copy(
    headlineMedium = headlineMedium.copy(fontFamily = serif, fontWeight = FontWeight.SemiBold),
    headlineSmall = headlineSmall.copy(fontFamily = serif, fontWeight = FontWeight.SemiBold),
    titleLarge = titleLarge.copy(fontFamily = serif, fontWeight = FontWeight.SemiBold),
  )
}

/** Coordinates, commands and tool output. */
val Mono = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 19.sp)

@Composable
fun GeoSleuthTheme(content: @Composable () -> Unit) =
  MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, typography = Type, content = content)
