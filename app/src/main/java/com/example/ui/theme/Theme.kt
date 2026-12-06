package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val DualViewDarkColorScheme =
  darkColorScheme(
    primary = CyanAccent,
    onPrimary = PureBlack,
    secondary = IndigoAccent,
    onSecondary = TextPrimaryDark,
    background = PureBlack,
    onBackground = TextPrimaryDark,
    surface = CharcoalSurface,
    onSurface = TextPrimaryDark,
    surfaceVariant = ElevatedDark,
    onSurfaceVariant = TextSecondaryDark,
    error = ErrorCoral,
    onError = PureBlack,
  )

@Composable
fun DualViewTheme(content: @Composable () -> Unit) {
  MaterialTheme(
    colorScheme = DualViewDarkColorScheme,
    typography = Typography,
    content = content,
  )
}
