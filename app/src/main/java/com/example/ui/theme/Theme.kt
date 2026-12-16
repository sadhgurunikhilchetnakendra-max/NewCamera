package com.example.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val VijaysViewDarkColorScheme = darkColorScheme(
    primary = AmberAccent,
    onPrimary = CameraBlack,
    primaryContainer = AmberGlow,
    onPrimaryContainer = AmberAccent,
    secondary = InkPrimary,
    onSecondary = CameraBlack,
    secondaryContainer = SurfaceCard,
    onSecondaryContainer = InkPrimary,
    tertiary = AmberDim,
    onTertiary = CameraBlack,
    background = CameraBlack,
    onBackground = InkPrimary,
    surface = SurfaceElevated,
    onSurface = InkPrimary,
    surfaceVariant = SurfaceCard,
    onSurfaceVariant = InkSecondary,
    outline = GlassHairline,
    outlineVariant = GlassHairline,
    error = StatusUnavailableColor,
    onError = InkPrimary
)

private val VijaysViewShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

object VijaysViewMotion {
    const val FAST_MS = 150
    const val STANDARD_MS = 180
    const val SUBTLE_MS = 200
    val PrecisionEasing = CubicBezierEasing(0.2f, 0.0f, 0.0f, 1.0f)

    fun <T> standardTween(): TweenSpec<T> = tween(
        durationMillis = STANDARD_MS,
        easing = PrecisionEasing
    )

    fun <T> fastTween(): TweenSpec<T> = tween(
        durationMillis = FAST_MS,
        easing = PrecisionEasing
    )
}

@Composable
fun VijaysViewTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = VijaysViewDarkColorScheme,
        typography = VijaysViewTypography,
        shapes = VijaysViewShapes,
        content = content
    )
}
