package com.vijay.view

import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest

private val Amber = Color(0xFFFFB020)
private val GuideWhite = Color(0x66FFFFFF)
private val Glass = Color(0xB30B0B0C)

/**
 * Live viewfinder chrome: framing guides, accelerometer level and a throttled histogram
 * rendered straight onto a Compose [Canvas].
 */
@Composable
fun ViewfinderOverlay(
    guide: GridGuide,
    levelRollDegrees: Float,
    histogram: List<Int>,
    showHistogram: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.fillMaxSize()) {
        when (guide) {
            GridGuide.NONE -> Unit
            GridGuide.THIRDS -> drawThirds()
            GridGuide.GOLDEN -> drawGolden()
            GridGuide.HORIZON -> drawHorizon()
            GridGuide.EDGE_DETECT -> drawEdgeDetect()
            GridGuide.SAFE_ZONES -> drawSafeZones()
            GridGuide.PUDDLE -> drawPuddle()
            GridGuide.VERTICALS -> drawVerticals()
        }
        drawLevel(levelRollDegrees)
        if (showHistogram && histogram.isNotEmpty()) drawHistogram(histogram)
    }
}

private fun DrawScope.drawThirds() {
    val w = size.width
    val h = size.height
    drawLine(GuideWhite, Offset(w / 3f, 0f), Offset(w / 3f, h), strokeWidth = 1.dp.toPx())
    drawLine(GuideWhite, Offset(2 * w / 3f, 0f), Offset(2 * w / 3f, h), strokeWidth = 1.dp.toPx())
    drawLine(GuideWhite, Offset(0f, h / 3f), Offset(w, h / 3f), strokeWidth = 1.dp.toPx())
    drawLine(GuideWhite, Offset(0f, 2 * h / 3f), Offset(w, 2 * h / 3f), strokeWidth = 1.dp.toPx())
}

private fun DrawScope.drawGolden() {
    val w = size.width
    val h = size.height
    for (f in listOf(0.382f, 0.618f)) {
        drawLine(GuideWhite, Offset(w * f, 0f), Offset(w * f, h), strokeWidth = 1.dp.toPx())
        drawLine(GuideWhite, Offset(0f, h * f), Offset(w, h * f), strokeWidth = 1.dp.toPx())
    }
}

private fun DrawScope.drawHorizon() {
    val h = size.height
    val dashed = PathEffect.dashPathEffect(floatArrayOf(24f, 18f), 0f)
    drawLine(
        GuideWhite,
        Offset(0f, h / 2f),
        Offset(size.width, h / 2f),
        strokeWidth = 1.5.dp.toPx(),
        pathEffect = dashed
    )
}

private fun DrawScope.drawVerticals() {
    val w = size.width
    val inset = w * 0.08f
    drawLine(GuideWhite, Offset(inset, 0f), Offset(inset, size.height), strokeWidth = 1.dp.toPx())
    drawLine(GuideWhite, Offset(w - inset, 0f), Offset(w - inset, size.height), strokeWidth = 1.dp.toPx())
}

private fun DrawScope.drawEdgeDetect() {
    val m = size.minDimension * 0.06f
    val w = size.width
    val h = size.height
    val corner = 40f
    // Four corner brackets that hint at where to place the document.
    drawLine(Amber, Offset(m, m), Offset(m + corner, m), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
    drawLine(Amber, Offset(m, m), Offset(m, m + corner), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
    drawLine(Amber, Offset(w - m, m), Offset(w - m - corner, m), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
    drawLine(Amber, Offset(w - m, m), Offset(w - m, m + corner), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
    drawLine(Amber, Offset(m, h - m), Offset(m + corner, h - m), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
    drawLine(Amber, Offset(m, h - m), Offset(m, h - m - corner), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
    drawLine(Amber, Offset(w - m, h - m), Offset(w - m - corner, h - m), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
    drawLine(Amber, Offset(w - m, h - m), Offset(w - m, h - m - corner), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
}

private fun DrawScope.drawSafeZones() {
    val w = size.width
    val h = size.height
    // Reels / Shorts keep the top and bottom ~14% clear of UI.
    val top = h * 0.14f
    val bottom = h * 0.86f
    drawLine(Amber.copy(alpha = 0.6f), Offset(0f, top), Offset(w, top), strokeWidth = 1.dp.toPx())
    drawLine(Amber.copy(alpha = 0.6f), Offset(0f, bottom), Offset(w, bottom), strokeWidth = 1.dp.toPx())
    drawLine(GuideWhite, Offset(w / 3f, top), Offset(w / 3f, bottom), strokeWidth = 1.dp.toPx())
    drawLine(GuideWhite, Offset(2 * w / 3f, top), Offset(2 * w / 3f, bottom), strokeWidth = 1.dp.toPx())
}

private fun DrawScope.drawPuddle() {
    val h = size.height
    val w = size.width
    drawLine(Amber.copy(alpha = 0.5f), Offset(0f, h * 0.62f), Offset(w, h * 0.62f), strokeWidth = 1.dp.toPx())
    drawRect(
        color = Amber.copy(alpha = 0.25f),
        topLeft = Offset(w * 0.1f, h * 0.62f),
        size = androidx.compose.ui.geometry.Size(w * 0.8f, h * 0.3f),
        style = Stroke(width = 1.dp.toPx())
    )
}

private fun DrawScope.drawLevel(roll: Float) {
    val cx = size.width / 2f
    val cy = size.height * 0.42f
    val half = size.minDimension * 0.22f
    val locked = kotlin.math.abs(roll) < 1.2f
    val color = if (locked) Amber else GuideWhite
    val angle = Math.toRadians(roll.toDouble())
    val dx = (half * kotlin.math.cos(angle)).toFloat()
    val dy = (half * kotlin.math.sin(angle)).toFloat()
    drawLine(color, Offset(cx - dx, cy - dy), Offset(cx + dx, cy + dy), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
    drawLine(color, Offset(cx - dx * 0.18f, cy - dy * 0.18f), Offset(cx + dx * 0.18f, cy + dy * 0.18f), strokeWidth = 3.dp.toPx())
}

private fun DrawScope.drawHistogram(bins: List<Int>) {
    val maxValue = (bins.maxOrNull() ?: 1).coerceAtLeast(1)
    val barWidth = size.width / bins.size
    val baseY = size.height
    bins.forEachIndexed { index, value ->
        val barHeight = (value.toFloat() / maxValue) * (size.height * 0.18f)
        drawRect(
            color = Amber.copy(alpha = 0.55f),
            topLeft = Offset(index * barWidth, baseY - barHeight),
            size = androidx.compose.ui.geometry.Size(barWidth, barHeight)
        )
    }
}

/**
 * Ghost pose overlay: loads a reference image with Coil (downsampled to the screen),
 * lets the user pinch/rotate/pan it, and offers an outline-edge mode plus lock/reset.
 */
@Composable
fun PoseOverlay(
    imageUri: Uri?,
    opacity: Float,
    edgeMode: Boolean,
    locked: Boolean,
    resetSignal: Int,
    modifier: Modifier = Modifier
) {
    if (imageUri == null) return

    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    var scale by remember { mutableFloatStateOf(1f) }
    var rotation by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(resetSignal) {
        offsetX = 0f
        offsetY = 0f
        scale = 1f
        rotation = 0f
    }

    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val targetW = with(density) { configuration.screenWidthDp.dp.roundToPx() }
    val targetH = with(density) { configuration.screenHeightDp.dp.roundToPx() }

    val edgeFilter = remember {
        // High-contrast edge-ish look: desaturate then push contrast hard.
        val cm = ColorMatrix().apply { setToSaturation(0f) }
        val contrast = ColorMatrix(
            floatArrayOf(
                2.4f, 0f, 0f, 0f, -180f,
                0f, 2.4f, 0f, 0f, -180f,
                0f, 0f, 2.4f, 0f, -180f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        cm *= contrast
        ColorFilter.colorMatrix(cm)
    }

    AsyncImage(
        model = ImageRequest.Builder(LocalContext.current)
            .data(imageUri)
            .size(targetW, targetH)
            .crossfade(true)
            .build(),
        contentDescription = "Pose reference overlay",
        contentScale = ContentScale.Fit,
        colorFilter = if (edgeMode) edgeFilter else null,
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = opacity.coerceIn(0f, 0.85f)
                scaleX = scale
                scaleY = scale
                rotationZ = rotation
                translationX = offsetX
                translationY = offsetY
            }
            .pointerInput(locked) {
                if (locked) return@pointerInput
                detectTransformGestures { _, pan, zoom, gestureRotation ->
                    scale = (scale * zoom).coerceIn(0.3f, 5f)
                    rotation += gestureRotation
                    offsetX += pan.x
                    offsetY += pan.y
                }
            }
    )
}

/** Small helper so translucent glass panels share one alpha. */
val GlassAlpha = Glass
