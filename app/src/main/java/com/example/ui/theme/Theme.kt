package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val StudioDarkColorScheme = darkColorScheme(
  primary = StudioOrange,
  onPrimary = StudioBgDeep,
  primaryContainer = StudioOrangeDim,
  onPrimaryContainer = StudioOrange,
  secondary = StudioBlue,
  onSecondary = StudioBgDeep,
  secondaryContainer = StudioBlueDim,
  onSecondaryContainer = StudioBlue,
  tertiary = StudioGold,
  onTertiary = StudioBgDeep,
  background = StudioBgDeep,
  onBackground = StudioTextPrimary,
  surface = StudioBg,
  onSurface = StudioTextPrimary,
  surfaceVariant = StudioSurface,
  onSurfaceVariant = StudioTextSecondary,
  surfaceContainerLowest = StudioBgDeep,
  surfaceContainerLow = StudioPanelSolid,
  surfaceContainer = StudioSurface,
  surfaceContainerHigh = StudioSurfaceElevated,
  surfaceContainerHighest = StudioSurfacePressed,
  outline = StudioBorderBright,
  outlineVariant = StudioBorder,
  error = StudioDanger,
  onError = StudioTextPrimary,
  errorContainer = StudioDangerDim,
  onErrorContainer = StudioDanger,
)

private val StudioShapes = Shapes(
  extraSmall = RoundedCornerShape(4.dp),
  small = RoundedCornerShape(8.dp),
  medium = RoundedCornerShape(10.dp),
  large = RoundedCornerShape(14.dp),
  extraLarge = RoundedCornerShape(18.dp),
)

@Composable
fun AI3DStudioTheme(content: @Composable () -> Unit) {
  MaterialTheme(
    colorScheme = StudioDarkColorScheme,
    typography = StudioTypography,
    shapes = StudioShapes,
    content = content,
  )
}
