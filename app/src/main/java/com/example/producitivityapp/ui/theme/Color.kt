package com.example.producitivityapp.ui.theme

import androidx.compose.ui.graphics.Color

// "System window" palette: near-black navy with a glow. The glow colours follow the theme in use
// (see [ThemeState]): read inside a composable, they recolour the app when the theme changes.
val Abyss = Color(0xFF05070F)
val Deep: Color get() = Color(ThemeState.current.deep)
val PanelFill = Color(0xE60B1730)
val Glow: Color get() = Color(ThemeState.current.glow)
val GlowSoft: Color get() = Color(ThemeState.current.glowSoft)
val Ice = Color(0xFFCFE8FF)
val Muted = Color(0xFF7D93B5)
val Gold = Color(0xFFFFC94D)
val Danger = Color(0xFFFF4D6A)
val Success = Color(0xFF52F0B4)
val Violet = Color(0xFFA77BFF)
