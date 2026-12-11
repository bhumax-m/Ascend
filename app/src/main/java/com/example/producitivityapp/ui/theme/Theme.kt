package com.example.producitivityapp.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

/** The app is always dark: the System doesn't do light mode. Its glow follows the chosen theme. */
@Composable
fun ProducitivityAppTheme(content: @Composable () -> Unit) {
    val colors = darkColorScheme(
        primary = Glow,
        onPrimary = Abyss,
        secondary = Violet,
        tertiary = Gold,
        background = Abyss,
        onBackground = Ice,
        surface = Deep,
        onSurface = Ice,
        surfaceVariant = Deep,
        onSurfaceVariant = Muted,
        error = Danger,
        outline = GlowSoft,
    )
    MaterialTheme(colorScheme = colors, typography = Typography, content = content)
}
