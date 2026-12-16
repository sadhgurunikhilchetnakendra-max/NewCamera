package com.example.ui

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.camera.ShotGuideOverlay
import com.example.ui.theme.AmberAccent
import com.example.ui.theme.GlassHairline
import com.example.ui.theme.GlassPanel
import com.example.ui.theme.InkPrimary
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class HorizonOrientationState(
    val rollDegrees: Float = 0f,
    val pitchDegrees: Float = 0f
) {
    val isHorizonLevel: Boolean get() = abs(rollDegrees) <= 1.5f
    val isPitchFlatOverhead: Boolean get() = abs(abs(pitchDegrees) - 90f) <= 3.0f
}

@Composable
fun rememberHorizonOrientationState(enabled: Boolean): HorizonOrientationState {
    val context = LocalContext.current
    var rollDeg by remember { mutableFloatStateOf(0f) }
    var pitchDeg by remember { mutableFloatStateOf(0f) }

    DisposableEffect(context, enabled) {
        if (!enabled) {
            onDispose {}
        } else {
            val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
            val sensor = sensorManager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
                ?: sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

            val alpha = 0.16f
            var gx = 0f
            var gy = 9.81f
            var gz = 0f

            val listener = object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    gx = gx + alpha * (event.values[0] - gx)
                    gy = gy + alpha * (event.values[1] - gy)
                    gz = gz + alpha * (event.values[2] - gz)

                    // Roll: left/right tilt around Z axis in portrait
                    val rollRad = atan2(gx.toDouble(), gy.toDouble())
                    // Pitch: forward/backward tilt relative to vertical plane
                    val horiz = sqrt((gx * gx + gy * gy).toDouble())
                    val pitchRad = atan2(gz.toDouble(), horiz)

                    rollDeg = Math.toDegrees(rollRad).toFloat().coerceIn(-90f, 90f)
                    pitchDeg = Math.toDegrees(pitchRad).toFloat().coerceIn(-90f, 90f)
                }

                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            }

            if (sensorManager != null && sensor != null) {
                sensorManager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
            }

            onDispose {
                sensorManager?.unregisterListener(listener)
            }
        }
    }

    return HorizonOrientationState(rollDegrees = rollDeg, pitchDegrees = pitchDeg)
}

@Composable
fun HorizonLevelOverlay(
    enabled: Boolean,
    modifier: Modifier = Modifier
) {
    if (!enabled) return

    val orientation = rememberHorizonOrientationState(enabled = true)
    val isLevel = orientation.isHorizonLevel
    val activeColor = if (isLevel) AmberAccent else InkPrimary.copy(alpha = 0.85f)

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("horizon_level_overlay")
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val halfSpan = 54.dp.toPx()
            val gap = 14.dp.toPx()
            val stroke = if (isLevel) 2.dp.toPx() else 1.25.dp.toPx()

            // Fixed horizontal reference ticks on left & right
            val refColor = InkPrimary.copy(alpha = 0.35f)
            drawLine(
                color = refColor,
                start = Offset(cx - halfSpan - 14.dp.toPx(), cy),
                end = Offset(cx - halfSpan - 4.dp.toPx(), cy),
                strokeWidth = 1.25.dp.toPx(),
                cap = StrokeCap.Round
            )
            drawLine(
                color = refColor,
                start = Offset(cx + halfSpan + 4.dp.toPx(), cy),
                end = Offset(cx + halfSpan + 14.dp.toPx(), cy),
                strokeWidth = 1.25.dp.toPx(),
                cap = StrokeCap.Round
            )

            // Rotating horizon bar reflecting live roll angle
            val angleRad = Math.toRadians(-orientation.rollDegrees.toDouble())
            val cosA = cos(angleRad).toFloat()
            val sinA = sin(angleRad).toFloat()

            // Left segment
            drawLine(
                color = activeColor,
                start = Offset(cx - halfSpan * cosA, cy - halfSpan * sinA),
                end = Offset(cx - gap * cosA, cy - gap * sinA),
                strokeWidth = stroke,
                cap = StrokeCap.Round
            )
            // Right segment
            drawLine(
                color = activeColor,
                start = Offset(cx + gap * cosA, cy + gap * sinA),
                end = Offset(cx + halfSpan * cosA, cy + halfSpan * sinA),
                strokeWidth = stroke,
                cap = StrokeCap.Round
            )

            // Pitch deviation dot in center (moves vertically with forward/back tilt)
            val pitchOffsetY = (orientation.pitchDegrees / 45f).coerceIn(-1f, 1f) * 24.dp.toPx()
            drawCircle(
                color = if (abs(orientation.pitchDegrees) <= 2.5f) AmberAccent else InkPrimary.copy(alpha = 0.7f),
                radius = 3.dp.toPx(),
                center = Offset(cx, cy + pitchOffsetY)
            )
        }

        // Subtle readout badge below center reticle
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(top = 84.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(GlassPanel)
                .border(0.5.dp, if (isLevel) AmberAccent else GlassHairline, RoundedCornerShape(10.dp))
                .padding(horizontal = 8.dp, vertical = 2.dp)
        ) {
            Text(
                text = String.format(Locale.US, "%+.1f°  P %+.0f°", orientation.rollDegrees, orientation.pitchDegrees),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (isLevel) FontWeight.Medium else FontWeight.Normal,
                color = if (isLevel) AmberAccent else InkPrimary
            )
        }
    }
}

@Composable
fun ViewfinderGuideCanvas(
    guide: ShotGuideOverlay,
    modifier: Modifier = Modifier
) {
    if (guide == ShotGuideOverlay.NONE) return

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .testTag("viewfinder_guide_${guide.name.lowercase()}")
    ) {
        val w = size.width
        val h = size.height
        val thin = 1.dp.toPx()
        val lineColor = InkPrimary.copy(alpha = 0.28f)
        val accentLine = AmberAccent.copy(alpha = 0.55f)
        val dashed = PathEffect.dashPathEffect(floatArrayOf(12f, 10f), 0f)

        when (guide) {
            ShotGuideOverlay.NONE -> Unit

            ShotGuideOverlay.RULE_OF_THIRDS -> {
                listOf(1f / 3f, 2f / 3f).forEach { r ->
                    drawLine(lineColor, Offset(w * r, 0f), Offset(w * r, h), strokeWidth = thin)
                    drawLine(lineColor, Offset(0f, h * r), Offset(w, h * r), strokeWidth = thin)
                }
            }

            ShotGuideOverlay.GOLDEN_RATIO -> {
                listOf(0.382f, 0.618f).forEach { r ->
                    drawLine(lineColor, Offset(w * r, 0f), Offset(w * r, h), strokeWidth = thin)
                    drawLine(lineColor, Offset(0f, h * r), Offset(w, h * r), strokeWidth = thin)
                }
            }

            ShotGuideOverlay.SOCIAL_SAFE_9_16 -> {
                // Reels / Shorts / TikTok safe zone: top 14%, bottom 24%, right 16% action rail
                val topY = h * 0.14f
                val bottomY = h * 0.76f
                val rightX = w * 0.84f
                val leftX = w * 0.06f

                drawLine(accentLine, Offset(leftX, topY), Offset(rightX, topY), strokeWidth = thin, pathEffect = dashed)
                drawLine(accentLine, Offset(leftX, bottomY), Offset(rightX, bottomY), strokeWidth = thin, pathEffect = dashed)
                drawLine(accentLine, Offset(leftX, topY), Offset(leftX, bottomY), strokeWidth = thin, pathEffect = dashed)
                drawLine(accentLine, Offset(rightX, topY), Offset(rightX, bottomY), strokeWidth = thin, pathEffect = dashed)
            }

            ShotGuideOverlay.ARCHITECTURAL_VERTICAL -> {
                // Dense vertical plumb lines + center horizon for straight architecture
                listOf(0.2f, 0.35f, 0.5f, 0.65f, 0.8f).forEach { r ->
                    drawLine(
                        color = if (r == 0.5f) accentLine else lineColor,
                        start = Offset(w * r, 0f),
                        end = Offset(w * r, h),
                        strokeWidth = thin
                    )
                }
                drawLine(accentLine, Offset(0f, h * 0.5f), Offset(w, h * 0.5f), strokeWidth = thin, pathEffect = dashed)
            }

            ShotGuideOverlay.LOW_ANGLE_REFLECTION -> {
                // Center symmetry split line for puddle / mirror reflections
                drawLine(accentLine, Offset(0f, h * 0.5f), Offset(w, h * 0.5f), strokeWidth = 1.5.dp.toPx(), pathEffect = dashed)
                drawLine(lineColor, Offset(w * 0.5f, 0f), Offset(w * 0.5f, h), strokeWidth = thin)
            }

            ShotGuideOverlay.DOCUMENT_FRAME -> {
                // Corner document alignment brackets (10% inset)
                val padX = w * 0.10f
                val padY = h * 0.16f
                val len = 28.dp.toPx()
                val strokeW = 2.dp.toPx()

                // Top-left
                drawLine(accentLine, Offset(padX, padY), Offset(padX + len, padY), strokeWidth = strokeW)
                drawLine(accentLine, Offset(padX, padY), Offset(padX, padY + len), strokeWidth = strokeW)
                // Top-right
                drawLine(accentLine, Offset(w - padX, padY), Offset(w - padX - len, padY), strokeWidth = strokeW)
                drawLine(accentLine, Offset(w - padX, padY), Offset(w - padX, padY + len), strokeWidth = strokeW)
                // Bottom-left
                drawLine(accentLine, Offset(padX, h - padY), Offset(padX + len, h - padY), strokeWidth = strokeW)
                drawLine(accentLine, Offset(padX, h - padY), Offset(padX, h - padY - len), strokeWidth = strokeW)
                // Bottom-right
                drawLine(accentLine, Offset(w - padX, h - padY), Offset(w - padX - len, h - padY), strokeWidth = strokeW)
                drawLine(accentLine, Offset(w - padX, h - padY), Offset(w - padX, h - padY - len), strokeWidth = strokeW)
            }

            ShotGuideOverlay.TILT_SHIFT_BAND -> {
                // Sharp miniature focus band (34% to 66% height) with subtle dashed gradient falloff lines
                val bandTop = h * 0.34f
                val bandBottom = h * 0.66f
                val fadeTop = h * 0.20f
                val fadeBottom = h * 0.80f

                drawLine(accentLine, Offset(0f, bandTop), Offset(w, bandTop), strokeWidth = 1.5.dp.toPx(), pathEffect = dashed)
                drawLine(accentLine, Offset(0f, bandBottom), Offset(w, bandBottom), strokeWidth = 1.5.dp.toPx(), pathEffect = dashed)
                drawLine(lineColor, Offset(0f, fadeTop), Offset(w, fadeTop), strokeWidth = thin)
                drawLine(lineColor, Offset(0f, fadeBottom), Offset(w, fadeBottom), strokeWidth = thin)
            }

            ShotGuideOverlay.DOLLY_CENTER_FRAME -> {
                // Center subject reference box + brackets so operator keeps subject constant size while walking
                val boxW = w * 0.36f
                val boxH = h * 0.32f
                val left = (w - boxW) * 0.5f
                val top = (h - boxH) * 0.5f
                val right = left + boxW
                val bottom = top + boxH
                val cornerLen = 20.dp.toPx()
                val strokeW = 2.dp.toPx()

                // Dashed full reference perimeter
                drawLine(lineColor, Offset(left, top), Offset(right, top), strokeWidth = thin, pathEffect = dashed)
                drawLine(lineColor, Offset(left, bottom), Offset(right, bottom), strokeWidth = thin, pathEffect = dashed)
                drawLine(lineColor, Offset(left, top), Offset(left, bottom), strokeWidth = thin, pathEffect = dashed)
                drawLine(lineColor, Offset(right, top), Offset(right, bottom), strokeWidth = thin, pathEffect = dashed)

                // Bold amber corner brackets
                drawLine(accentLine, Offset(left, top), Offset(left + cornerLen, top), strokeWidth = strokeW)
                drawLine(accentLine, Offset(left, top), Offset(left, top + cornerLen), strokeWidth = strokeW)
                drawLine(accentLine, Offset(right, top), Offset(right - cornerLen, top), strokeWidth = strokeW)
                drawLine(accentLine, Offset(right, top), Offset(right, top + cornerLen), strokeWidth = strokeW)
                drawLine(accentLine, Offset(left, bottom), Offset(left + cornerLen, bottom), strokeWidth = strokeW)
                drawLine(accentLine, Offset(left, bottom), Offset(left, bottom - cornerLen), strokeWidth = strokeW)
                drawLine(accentLine, Offset(right, bottom), Offset(right - cornerLen, bottom), strokeWidth = strokeW)
                drawLine(accentLine, Offset(right, bottom), Offset(right, bottom - cornerLen), strokeWidth = strokeW)

                // Center alignment crosshair
                val cx = w * 0.5f
                val cy = h * 0.5f
                val cross = 10.dp.toPx()
                drawLine(accentLine, Offset(cx - cross, cy), Offset(cx + cross, cy), strokeWidth = 1.25.dp.toPx())
                drawLine(accentLine, Offset(cx, cy - cross), Offset(cx, cy + cross), strokeWidth = 1.25.dp.toPx())
            }
        }
    }
}
