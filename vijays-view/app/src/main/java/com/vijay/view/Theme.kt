package com.vijay.view

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight

/** Design tokens for Vijay's View. One accent, near-black glass, thin white lines. */
val Ink = Color(0xFF0B0B0C)
val Accent = Color(0xFFFFB020)
val GlassPanel = Color(0xB30B0B0C)
val PanelStroke = Color(0x33FFFFFF)
val MutedText = Color(0xFFB9B9BD)

private val VijaysColorScheme = darkColorScheme(
    primary = Accent,
    onPrimary = Ink,
    secondary = Accent,
    onSecondary = Ink,
    background = Ink,
    onBackground = Color.White,
    surface = Ink,
    onSurface = Color.White,
    surfaceVariant = GlassPanel,
    onSurfaceVariant = MutedText,
    outline = PanelStroke
)

@Composable
fun VijaysViewTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = VijaysColorScheme,
        typography = androidx.compose.material3.Typography(
            labelMedium = androidx.compose.material3.Typography().labelMedium.copy(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Medium
            )
        ),
        content = content
    )
}
