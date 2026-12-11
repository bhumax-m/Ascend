package com.example.producitivityapp.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val SystemFont = FontFamily.Monospace

val Typography = Typography(
    displayLarge = TextStyle(fontFamily = SystemFont, fontWeight = FontWeight.Bold, fontSize = 56.sp, letterSpacing = 2.sp),
    headlineMedium = TextStyle(fontFamily = SystemFont, fontWeight = FontWeight.Bold, fontSize = 24.sp, letterSpacing = 3.sp),
    titleMedium = TextStyle(fontFamily = SystemFont, fontWeight = FontWeight.Bold, fontSize = 16.sp, letterSpacing = 2.sp),
    bodyLarge = TextStyle(fontFamily = SystemFont, fontSize = 15.sp, lineHeight = 22.sp, letterSpacing = 0.5.sp),
    bodyMedium = TextStyle(fontFamily = SystemFont, fontSize = 13.sp, lineHeight = 19.sp, letterSpacing = 0.3.sp),
    labelLarge = TextStyle(fontFamily = SystemFont, fontWeight = FontWeight.Bold, fontSize = 13.sp, letterSpacing = 2.sp),
    labelSmall = TextStyle(fontFamily = SystemFont, fontSize = 11.sp, letterSpacing = 1.sp),
)
