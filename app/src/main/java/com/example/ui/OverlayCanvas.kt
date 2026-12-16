package com.example.ui

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesomeMosaic
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Size
import com.example.R
import com.example.ui.theme.AmberAccent
import com.example.ui.theme.GlassHairline
import com.example.ui.theme.GlassPanel
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.VijaysViewMotion
import kotlin.math.roundToInt

enum class OverlayRenderMode(val label: String) {
    NORMAL("NORMAL"),
    OUTLINE("OUTLINE"),
    HIGH_CONTRAST("HI-CON");

    fun next(): OverlayRenderMode = entries[(ordinal + 1) % entries.size]
}

data class OverlayState(
    val imageUri: Uri? = null,
    val opacity: Float = 0.42f,
    val renderMode: OverlayRenderMode = OverlayRenderMode.NORMAL,
    val isLocked: Boolean = false,
    val scale: Float = 1f,
    val rotationDegrees: Float = 0f,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val isVisible: Boolean = true
) {
    val isActive: Boolean get() = imageUri != null && isVisible
}

@Composable
fun OverlayCanvas(
    state: OverlayState,
    onTransformDelta: (panX: Float, panY: Float, zoom: Float, rotation: Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val uri = state.imageUri ?: return
    if (!state.isVisible) return

    val context = LocalContext.current
    val density = LocalDensity.current

    val colorFilter = remember(state.renderMode) {
        when (state.renderMode) {
            OverlayRenderMode.NORMAL -> null
            OverlayRenderMode.OUTLINE -> ColorFilter.colorMatrix(outlineTraceColorMatrix())
            OverlayRenderMode.HIGH_CONTRAST -> ColorFilter.colorMatrix(highContrastMonoColorMatrix())
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val targetW = with(density) { maxWidth.roundToPx().coerceIn(360, 1440) }
        val targetH = with(density) { maxHeight.roundToPx().coerceIn(360, 2560) }

        val imageRequest = remember(uri, targetW, targetH) {
            ImageRequest.Builder(context)
                .data(uri)
                .size(Size(targetW, targetH))
                .crossfade(VijaysViewMotion.FAST_MS)
                .build()
        }

        val gestureModifier = if (!state.isLocked) {
            Modifier.pointerInput(uri, state.isLocked) {
                detectTransformGestures { _, pan, zoom, rotation ->
                    onTransformDelta(pan.x, pan.y, zoom, rotation)
                }
            }
        } else {
            Modifier
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(gestureModifier)
                .testTag("overlay_canvas_layer"),
            contentAlignment = Alignment.Center
        ) {
            AsyncImage(
                model = imageRequest,
                contentDescription = stringResource(R.string.cd_overlay_toggle),
                contentScale = ContentScale.Fit,
                colorFilter = colorFilter,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationX = state.offsetX
                        translationY = state.offsetY
                        scaleX = state.scale
                        scaleY = state.scale
                        rotationZ = state.rotationDegrees
                        alpha = state.opacity.coerceIn(0f, MAX_OVERLAY_OPACITY)
                    }
            )
        }
    }
}

@Composable
fun OverlayControlsBar(
    state: OverlayState,
    visible: Boolean,
    onOpacityChange: (Float) -> Unit,
    onCycleMode: () -> Unit,
    onToggleLock: () -> Unit,
    onResetTransform: () -> Unit,
    onPickImage: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible && state.imageUri != null,
        enter = fadeIn(VijaysViewMotion.standardTween()),
        exit = fadeOut(VijaysViewMotion.fastTween()),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(GlassPanel)
                .border(0.75.dp, GlassHairline, RoundedCornerShape(16.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .testTag("overlay_controls_bar"),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "GHOST · ${(state.opacity * 100f).roundToInt()}% · ${state.renderMode.label}",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    color = if (state.isLocked) InkPrimary else AmberAccent
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(0.dp)
                ) {
                    IconButton(
                        onClick = onCycleMode,
                        modifier = Modifier.testTag("overlay_mode_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AutoAwesomeMosaic,
                            contentDescription = stringResource(R.string.cd_overlay_mode),
                            tint = if (state.renderMode != OverlayRenderMode.NORMAL) AmberAccent else InkPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(
                        onClick = onToggleLock,
                        modifier = Modifier.testTag("overlay_lock_button")
                    ) {
                        Icon(
                            imageVector = if (state.isLocked) Icons.Outlined.Lock else Icons.Outlined.LockOpen,
                            contentDescription = stringResource(R.string.cd_overlay_lock),
                            tint = if (state.isLocked) AmberAccent else InkPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(
                        onClick = onResetTransform,
                        modifier = Modifier.testTag("overlay_reset_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.RestartAlt,
                            contentDescription = stringResource(R.string.cd_overlay_reset),
                            tint = InkPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(
                        onClick = onPickImage,
                        modifier = Modifier.testTag("overlay_pick_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Image,
                            contentDescription = stringResource(R.string.cd_overlay_pick),
                            tint = InkPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(
                        onClick = onRemove,
                        modifier = Modifier.testTag("overlay_remove_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = stringResource(R.string.cd_overlay_remove),
                            tint = InkMuted,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            Slider(
                value = state.opacity.coerceIn(0f, MAX_OVERLAY_OPACITY),
                onValueChange = { onOpacityChange(it.coerceIn(0f, MAX_OVERLAY_OPACITY)) },
                valueRange = 0f..MAX_OVERLAY_OPACITY,
                colors = SliderDefaults.colors(
                    thumbColor = AmberAccent,
                    activeTrackColor = AmberAccent,
                    inactiveTrackColor = GlassHairline
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("overlay_opacity_slider")
            )
        }
    }
}

private const val MAX_OVERLAY_OPACITY = 0.85f

/**
 * Inverted high-contrast luminance matrix producing bright tracing contours
 * so photographers can align silhouettes and horizons cleanly on a dark viewfinder.
 */
private fun outlineTraceColorMatrix(): ColorMatrix {
    val contrast = -2.4f
    val translate = 255f * 1.15f
    val r = 0.299f * contrast
    val g = 0.587f * contrast
    val b = 0.114f * contrast
    return ColorMatrix(
        floatArrayOf(
            r, g, b, 0f, translate,
            r, g, b, 0f, translate,
            r, g, b, 0f, translate,
            0f, 0f, 0f, 1f, 0f
        )
    )
}

/**
 * High-contrast monochrome ColorMatrix emphasizing subject pose structure.
 */
private fun highContrastMonoColorMatrix(): ColorMatrix {
    val contrast = 2.1f
    val offset = (-0.5f * contrast + 0.5f) * 255f
    val r = 0.299f * contrast
    val g = 0.587f * contrast
    val b = 0.114f * contrast
    return ColorMatrix(
        floatArrayOf(
            r, g, b, 0f, offset,
            r, g, b, 0f, offset,
            r, g, b, 0f, offset,
            0f, 0f, 0f, 1f, 0f
        )
    )
}
