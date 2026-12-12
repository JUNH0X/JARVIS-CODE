package com.openjarvis.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object VoidColor {
    val Void950 = Color(0xFF08080D)
    val Void900 = Color(0xFF101018)
    val Void800 = Color(0xFF191923)
    val Void700 = Color(0xFF242430)
    val Void600 = Color(0xFF343442)
    val Violet = Color(0xFF9B6DFF)
    val VioletDim = Color(0xFF6D4CB3)
    val Cyan = Color(0xFF4DD0E1)
    val Green = Color(0xFF66BB6A)
    val Amber = Color(0xFFFFB74D)
    val Red = Color(0xFFEF5350)
    val BorderSubtle = Color(0xFF292934)
    val BorderGlow = Color(0xFF7451B8)
    val TextPrimary = Color(0xFFF2F0F7)
    val TextSecondary = Color(0xFFB7B3C2)
    val TextDisabled = Color(0xFF777381)
}

@Composable
fun OpenJarvisTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = VoidColor.Violet,
            secondary = VoidColor.Cyan,
            background = VoidColor.Void950,
            surface = VoidColor.Void900,
            error = VoidColor.Red,
            onPrimary = VoidColor.TextPrimary,
            onSecondary = VoidColor.Void950,
            onBackground = VoidColor.TextPrimary,
            onSurface = VoidColor.TextPrimary
        ),
        content = content
    )
}
