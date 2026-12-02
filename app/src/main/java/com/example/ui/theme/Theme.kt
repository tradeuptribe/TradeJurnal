package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class GnomeSemanticColors(
  val headerBarBg: Color,
  val cardBorder: Color,
  val divider: Color,
  val longGreen: Color,
  val longContainer: Color,
  val shortRed: Color,
  val shortContainer: Color,
  val pendingAmber: Color,
  val pendingContainer: Color,
  val infoBlueTint: Color,
)

private val LightGnomeSemantic =
  GnomeSemanticColors(
    headerBarBg = AdwaitaLightHeader,
    cardBorder = AdwaitaLightBorder,
    divider = AdwaitaLightBorder,
    longGreen = AdwaitaGreen,
    longContainer = AdwaitaGreenTintLight,
    shortRed = AdwaitaRed,
    shortContainer = AdwaitaRedTintLight,
    pendingAmber = AdwaitaAmber,
    pendingContainer = AdwaitaAmberTintLight,
    infoBlueTint = AdwaitaBlueTintLight,
  )

private val DarkGnomeSemantic =
  GnomeSemanticColors(
    headerBarBg = AdwaitaDarkHeader,
    cardBorder = AdwaitaDarkBorder,
    divider = AdwaitaDarkBorder,
    longGreen = AdwaitaGreenBright,
    longContainer = AdwaitaGreenTintDark,
    shortRed = AdwaitaRedBright,
    shortContainer = AdwaitaRedTintDark,
    pendingAmber = AdwaitaAmberBright,
    pendingContainer = AdwaitaAmberTintDark,
    infoBlueTint = AdwaitaBlueTintDark,
  )

val LocalGnomeColors = staticCompositionLocalOf { LightGnomeSemantic }

private val DarkColorScheme =
  darkColorScheme(
    primary = AdwaitaBlueLight,
    onPrimary = Color(0xFF0A1E36),
    primaryContainer = AdwaitaBlueTintDark,
    onPrimaryContainer = AdwaitaBlueLight,
    secondary = AdwaitaGreenBright,
    onSecondary = Color(0xFF0B291B),
    background = AdwaitaDarkBg,
    onBackground = AdwaitaDarkText,
    surface = AdwaitaDarkSurface,
    onSurface = AdwaitaDarkText,
    surfaceVariant = AdwaitaDarkHeader,
    onSurfaceVariant = AdwaitaDarkMuted,
    outline = AdwaitaDarkBorder,
    outlineVariant = AdwaitaDarkBorder,
    error = AdwaitaRedBright,
    onError = Color(0xFF3A090D),
  )

private val LightColorScheme =
  lightColorScheme(
    primary = AdwaitaBlue,
    onPrimary = Color.White,
    primaryContainer = AdwaitaBlueTintLight,
    onPrimaryContainer = AdwaitaBlueDark,
    secondary = AdwaitaGreen,
    onSecondary = Color.White,
    background = AdwaitaLightBg,
    onBackground = AdwaitaLightText,
    surface = AdwaitaLightSurface,
    onSurface = AdwaitaLightText,
    surfaceVariant = AdwaitaLightHeader,
    onSurfaceVariant = AdwaitaLightMuted,
    outline = AdwaitaLightBorder,
    outlineVariant = AdwaitaLightBorder,
    error = AdwaitaRed,
    onError = Color.White,
  )

private val GnomeShapes =
  Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
  )

@Composable
fun TradebookTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  content: @Composable () -> Unit,
) {
  val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
  val semanticColors = if (darkTheme) DarkGnomeSemantic else LightGnomeSemantic

  CompositionLocalProvider(LocalGnomeColors provides semanticColors) {
    MaterialTheme(
      colorScheme = colorScheme,
      typography = Typography,
      shapes = GnomeShapes,
      content = content,
    )
  }
}
