package com.wellguard.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

data class WgPalette(
  val scheme: String,
  val bg: Color,
  val surface: Color,
  val surfaceAlt: Color,
  val border: Color,
  val text: Color,
  val textMuted: Color,
  val textFaint: Color,
  val fill: Color,
  val onFill: Color,
  val fillMuted: Color,
  val danger: Color,
)

val LightPalette = WgPalette(
  scheme = "light",
  bg = Color(0xFFFFFFFF),
  surface = Color(0xFFFFFFFF),
  surfaceAlt = Color(0xFFF4F4F5),
  border = Color(0xFFE4E4E7),
  text = Color(0xFF09090B),
  textMuted = Color(0xFF52525B),
  textFaint = Color(0xFFA1A1AA),
  fill = Color(0xFF09090B),
  onFill = Color(0xFFFFFFFF),
  fillMuted = Color(0xFFE4E4E7),
  danger = Color(0xFFB91C1C),
)

val DarkPalette = WgPalette(
  scheme = "dark",
  bg = Color(0xFF09090B),
  surface = Color(0xFF161618),
  surfaceAlt = Color(0xFF1F1F23),
  border = Color(0xFF2A2A30),
  text = Color(0xFFFAFAFA),
  textMuted = Color(0xFFA1A1AA),
  textFaint = Color(0xFF71717A),
  fill = Color(0xFFFAFAFA),
  onFill = Color(0xFF09090B),
  fillMuted = Color(0xFF2A2A30),
  danger = Color(0xFFF87171),
)

val LocalWgPalette = staticCompositionLocalOf { LightPalette }

object WgSpace {
  val xs = 4.dp
  val sm = 8.dp
  val md = 12.dp
  val lg = 16.dp
  val xl = 24.dp
}

object WgRadius {
  val sm = 8.dp
  val md = 12.dp
  val lg = 16.dp
}

@Composable
fun WellGuardTheme(content: @Composable () -> Unit) {
  val dark = isSystemInDarkTheme()
  val palette = if (dark) DarkPalette else LightPalette
  val scheme = if (dark) {
    darkColorScheme(
      primary = palette.fill,
      onPrimary = palette.onFill,
      background = palette.bg,
      onBackground = palette.text,
      surface = palette.surface,
      onSurface = palette.text,
      surfaceVariant = palette.surfaceAlt,
      onSurfaceVariant = palette.textMuted,
      outline = palette.border,
      error = palette.danger,
      secondaryContainer = palette.fillMuted,
      onSecondaryContainer = palette.text,
    )
  } else {
    lightColorScheme(
      primary = palette.fill,
      onPrimary = palette.onFill,
      background = palette.bg,
      onBackground = palette.text,
      surface = palette.surface,
      onSurface = palette.text,
      surfaceVariant = palette.surfaceAlt,
      onSurfaceVariant = palette.textMuted,
      outline = palette.border,
      error = palette.danger,
      secondaryContainer = palette.fillMuted,
      onSecondaryContainer = palette.text,
    )
  }
  CompositionLocalProvider(LocalWgPalette provides palette) {
    MaterialTheme(colorScheme = scheme, content = content)
  }
}
