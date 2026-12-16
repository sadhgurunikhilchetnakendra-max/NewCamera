package com.example.camera

import android.media.Image
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AmberAccent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs

data class FocusPeakingData(
    val gridWidth: Int = 0,
    val gridHeight: Int = 0,
    val edgeStrengths: FloatArray = FloatArray(0),
    val sensorOrientation: Int = 90,
    val isFrontFacing: Boolean = false,
    val peakScore: Float = 0f
) {
    val hasEdges: Boolean get() = gridWidth > 0 && gridHeight > 0 && edgeStrengths.isNotEmpty()

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is FocusPeakingData) return false
        return gridWidth == other.gridWidth &&
            gridHeight == other.gridHeight &&
            sensorOrientation == other.sensorOrientation &&
            isFrontFacing == other.isFrontFacing &&
            peakScore == other.peakScore &&
            edgeStrengths.contentEquals(other.edgeStrengths)
    }

    override fun hashCode(): Int {
        var result = gridWidth
        result = 31 * result + gridHeight
        result = 31 * result + edgeStrengths.contentHashCode()
        return result
    }
}

/**
 * Lightweight high-frequency edge contrast analyzer for Manual Focus peaking.
 * Samples the YUV_420_888 luminance plane onto a fixed 64x48 grid using Sobel gradients.
 */
class FocusPeakingAnalyzer(
    private val minIntervalMs: Long = 150L
) {
    private val _peaking = MutableStateFlow(FocusPeakingData())
    val peaking: StateFlow<FocusPeakingData> = _peaking.asStateFlow()

    @Volatile
    private var lastProcessedMs: Long = 0L

    private val lumaGrid = IntArray(GRID_W * GRID_H)

    fun analyzeYuvImage(
        image: Image,
        sensorOrientation: Int,
        isFrontFacing: Boolean,
        sensitivityThreshold: Int = 110
    ) {
        val now = System.currentTimeMillis()
        if (now - lastProcessedMs < minIntervalMs) return
        lastProcessedMs = now

        val yPlane = image.planes.firstOrNull() ?: return
        val width = image.width
        val height = image.height
        if (width < 16 || height < 16) return

        val yBuf = yPlane.buffer
        val rowStride = yPlane.rowStride
        val pixelStride = yPlane.pixelStride
        val capacity = yBuf.capacity()

        // Downsample luminance plane to compact 64x48 grid
        for (gy in 0 until GRID_H) {
            val srcY = (gy * height) / GRID_H
            val rowOffset = srcY * rowStride
            val gridRow = gy * GRID_W
            for (gx in 0 until GRID_W) {
                val srcX = (gx * width) / GRID_W
                val idx = rowOffset + srcX * pixelStride
                lumaGrid[gridRow + gx] = if (idx in 0 until capacity) {
                    yBuf.get(idx).toInt() and 0xFF
                } else {
                    0
                }
            }
        }

        // Compute Sobel gradient intensity on interior grid cells
        val edges = FloatArray(GRID_W * GRID_H)
        var strongCount = 0
        val normDivisor = (sensitivityThreshold * 2.2f).coerceAtLeast(100f)

        for (y in 1 until GRID_H - 1) {
            val row = y * GRID_W
            for (x in 1 until GRID_W - 1) {
                val gx = -lumaGrid[(y - 1) * GRID_W + (x - 1)] + lumaGrid[(y - 1) * GRID_W + (x + 1)] -
                    2 * lumaGrid[row + (x - 1)] + 2 * lumaGrid[row + (x + 1)] -
                    lumaGrid[(y + 1) * GRID_W + (x - 1)] + lumaGrid[(y + 1) * GRID_W + (x + 1)]

                val gy = -lumaGrid[(y - 1) * GRID_W + (x - 1)] - 2 * lumaGrid[(y - 1) * GRID_W + x] -
                    lumaGrid[(y - 1) * GRID_W + (x + 1)] +
                    lumaGrid[(y + 1) * GRID_W + (x - 1)] + 2 * lumaGrid[(y + 1) * GRID_W + x] +
                    lumaGrid[(y + 1) * GRID_W + (x + 1)]

                val mag = abs(gx) + abs(gy)
                if (mag >= sensitivityThreshold) {
                    val strength = ((mag - sensitivityThreshold) / normDivisor).coerceIn(0.25f, 1f)
                    edges[row + x] = strength
                    strongCount++
                }
            }
        }

        val score = (strongCount.toFloat() / (GRID_W * GRID_H).toFloat()).coerceIn(0f, 1f)
        _peaking.value = FocusPeakingData(
            gridWidth = GRID_W,
            gridHeight = GRID_H,
            edgeStrengths = edges,
            sensorOrientation = sensorOrientation,
            isFrontFacing = isFrontFacing,
            peakScore = score
        )
    }

    fun clear() {
        _peaking.value = FocusPeakingData()
    }

    companion object {
        private const val GRID_W = 64
        private const val GRID_H = 48
    }
}

@Composable
fun FocusPeakingOverlay(
    data: FocusPeakingData,
    enabled: Boolean,
    modifier: Modifier = Modifier
) {
    if (!enabled || !data.hasEdges) return

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .testTag("focus_peaking_overlay")
    ) {
        val gw = data.gridWidth
        val gh = data.gridHeight
        val strengths = data.edgeStrengths
        val dotRadius = 2.2.dp.toPx()

        for (y in 1 until gh - 1) {
            val row = y * gw
            for (x in 1 until gw - 1) {
                val intensity = strengths[row + x]
                if (intensity <= 0f) continue

                val u = x.toFloat() / (gw - 1).toFloat()
                val v = y.toFloat() / (gh - 1).toFloat()

                // Map sensor buffer normalized coords into upright portrait viewfinder coords
                val viewX: Float
                val viewY: Float
                when (data.sensorOrientation) {
                    90 -> {
                        viewX = 1f - v
                        viewY = u
                    }
                    270 -> {
                        viewX = v
                        viewY = 1f - u
                    }
                    180 -> {
                        viewX = 1f - u
                        viewY = 1f - v
                    }
                    else -> {
                        viewX = u
                        viewY = v
                    }
                }
                val finalX = if (data.isFrontFacing) 1f - viewX else viewX

                drawCircle(
                    color = AmberAccent.copy(alpha = (intensity * 0.85f).coerceIn(0.2f, 0.9f)),
                    radius = dotRadius * (0.75f + 0.45f * intensity),
                    center = Offset(finalX * size.width, viewY * size.height)
                )
            }
        }
    }
}
