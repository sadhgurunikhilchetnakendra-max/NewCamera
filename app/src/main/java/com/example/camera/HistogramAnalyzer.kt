package com.example.camera

import android.media.Image
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AmberAccent
import com.example.ui.theme.GlassHairline
import com.example.ui.theme.GlassPanel
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.max
import kotlin.math.roundToInt

data class HistogramData(
    val lumaBins: FloatArray = FloatArray(BIN_COUNT),
    val redBins: FloatArray = FloatArray(BIN_COUNT),
    val greenBins: FloatArray = FloatArray(BIN_COUNT),
    val blueBins: FloatArray = FloatArray(BIN_COUNT),
    val shadowClipPercent: Float = 0f,
    val highlightClipPercent: Float = 0f,
    val meanLuma: Float = 0f,
    val hasData: Boolean = false
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is HistogramData) return false
        return hasData == other.hasData &&
            shadowClipPercent == other.shadowClipPercent &&
            highlightClipPercent == other.highlightClipPercent &&
            meanLuma == other.meanLuma &&
            lumaBins.contentEquals(other.lumaBins) &&
            redBins.contentEquals(other.redBins) &&
            greenBins.contentEquals(other.greenBins) &&
            blueBins.contentEquals(other.blueBins)
    }

    override fun hashCode(): Int {
        var result = lumaBins.contentHashCode()
        result = 31 * result + redBins.contentHashCode()
        result = 31 * result + greenBins.contentHashCode()
        result = 31 * result + blueBins.contentHashCode()
        result = 31 * result + hasData.hashCode()
        return result
    }

    companion object {
        const val BIN_COUNT = 64
    }
}

/**
 * Throttled YUV_420_888 Luminance & RGB Histogram analyzer.
 * Does not retain Image or ByteBuffer references across frames to guarantee zero leaks.
 */
class HistogramAnalyzer(
    private val minIntervalMs: Long = 180L
) {
    private val _histogram = MutableStateFlow(HistogramData())
    val histogram: StateFlow<HistogramData> = _histogram.asStateFlow()

    @Volatile
    private var lastProcessedMs: Long = 0L

    private val rawLuma = IntArray(HistogramData.BIN_COUNT)
    private val rawR = IntArray(HistogramData.BIN_COUNT)
    private val rawG = IntArray(HistogramData.BIN_COUNT)
    private val rawB = IntArray(HistogramData.BIN_COUNT)

    fun analyzeYuvImage(image: Image) {
        val now = System.currentTimeMillis()
        if (now - lastProcessedMs < minIntervalMs) return
        lastProcessedMs = now

        val planes = image.planes
        if (planes.size < 3) return

        val width = image.width
        val height = image.height
        if (width <= 0 || height <= 0) return

        val yPlane = planes[0]
        val uPlane = planes[1]
        val vPlane = planes[2]

        val yBuf = yPlane.buffer
        val uBuf = uPlane.buffer
        val vBuf = vPlane.buffer

        val yRowStride = yPlane.rowStride
        val yPixelStride = yPlane.pixelStride
        val uvRowStride = uPlane.rowStride
        val uvPixelStride = uPlane.pixelStride
        val vRowStride = vPlane.rowStride
        val vPixelStride = vPlane.pixelStride

        rawLuma.fill(0)
        rawR.fill(0)
        rawG.fill(0)
        rawB.fill(0)

        val step = max(2, minOf(width, height) / 48)
        var totalSamples = 0
        var shadowClip = 0
        var highlightClip = 0
        var lumaSum = 0L

        val yCap = yBuf.capacity()
        val uCap = uBuf.capacity()
        val vCap = vBuf.capacity()

        var y = 0
        while (y < height) {
            val yRowOffset = y * yRowStride
            val uvRowOffset = (y shr 1) * uvRowStride
            val vRowOffset = (y shr 1) * vRowStride
            var x = 0
            while (x < width) {
                val yIdx = yRowOffset + x * yPixelStride
                val uIdx = uvRowOffset + (x shr 1) * uvPixelStride
                val vIdx = vRowOffset + (x shr 1) * vPixelStride

                if (yIdx in 0 until yCap && uIdx in 0 until uCap && vIdx in 0 until vCap) {
                    val yVal = yBuf.get(yIdx).toInt() and 0xFF
                    val uVal = (uBuf.get(uIdx).toInt() and 0xFF) - 128
                    val vVal = (vBuf.get(vIdx).toInt() and 0xFF) - 128

                    // Fast integer BT.601 YUV -> RGB
                    val rVal = (yVal + ((359 * vVal) shr 8)).coerceIn(0, 255)
                    val gVal = (yVal - ((88 * uVal + 183 * vVal) shr 8)).coerceIn(0, 255)
                    val bVal = (yVal + ((454 * uVal) shr 8)).coerceIn(0, 255)

                    rawLuma[yVal shr 2]++
                    rawR[rVal shr 2]++
                    rawG[gVal shr 2]++
                    rawB[bVal shr 2]++

                    lumaSum += yVal
                    if (yVal <= 8) shadowClip++
                    if (yVal >= 248) highlightClip++
                    totalSamples++
                }
                x += step
            }
            y += step
        }

        if (totalSamples == 0) return

        val maxBin = maxOf(
            rawLuma.maxOrNull() ?: 1,
            rawR.maxOrNull() ?: 1,
            rawG.maxOrNull() ?: 1,
            rawB.maxOrNull() ?: 1
        ).coerceAtLeast(1).toFloat()

        val normLuma = FloatArray(HistogramData.BIN_COUNT) { (rawLuma[it] / maxBin).coerceIn(0f, 1f) }
        val normR = FloatArray(HistogramData.BIN_COUNT) { (rawR[it] / maxBin).coerceIn(0f, 1f) }
        val normG = FloatArray(HistogramData.BIN_COUNT) { (rawG[it] / maxBin).coerceIn(0f, 1f) }
        val normB = FloatArray(HistogramData.BIN_COUNT) { (rawB[it] / maxBin).coerceIn(0f, 1f) }

        _histogram.value = HistogramData(
            lumaBins = normLuma,
            redBins = normR,
            greenBins = normG,
            blueBins = normB,
            shadowClipPercent = (shadowClip * 100f) / totalSamples.toFloat(),
            highlightClipPercent = (highlightClip * 100f) / totalSamples.toFloat(),
            meanLuma = lumaSum.toFloat() / (totalSamples * 255f),
            hasData = true
        )
    }

    fun reset() {
        _histogram.value = HistogramData()
    }
}

@Composable
fun LiveHistogramOverlay(
    data: HistogramData,
    modifier: Modifier = Modifier
) {
    if (!data.hasData) return

    Column(
        modifier = modifier
            .width(124.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(GlassPanel)
            .border(0.75.dp, GlassHairline, RoundedCornerShape(10.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .testTag("live_histogram_overlay"),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val count = data.lumaBins.size
                if (count < 2) return@Canvas
                val stepX = w / (count - 1).toFloat()

                fun drawChannel(bins: FloatArray, strokeColor: Color, fillColor: Color?) {
                    val path = Path().apply {
                        moveTo(0f, h)
                        for (i in 0 until count) {
                            val x = i * stepX
                            val y = h - (bins[i] * h)
                            lineTo(x, y)
                        }
                        lineTo(w, h)
                        close()
                    }
                    if (fillColor != null) {
                        drawPath(path = path, color = fillColor)
                    }
                    val linePath = Path().apply {
                        moveTo(0f, h - (bins[0] * h))
                        for (i in 1 until count) {
                            lineTo(i * stepX, h - (bins[i] * h))
                        }
                    }
                    drawPath(path = linePath, color = strokeColor, style = Stroke(width = 1.dp.toPx()))
                }

                drawChannel(data.redBins, Color(0xCCFF5A5F), Color(0x22FF5A5F))
                drawChannel(data.greenBins, Color(0xCC52D18A), Color(0x2252D18A))
                drawChannel(data.blueBins, Color(0xCC60A5FA), Color(0x2260A5FA))
                drawChannel(data.lumaBins, InkPrimary.copy(alpha = 0.85f), InkPrimary.copy(alpha = 0.14f))
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val shWarn = data.shadowClipPercent >= 8f
            val hlWarn = data.highlightClipPercent >= 5f
            Text(
                text = "S ${data.shadowClipPercent.roundToInt()}%",
                style = MaterialTheme.typography.labelSmall,
                color = if (shWarn) AmberAccent else InkMuted
            )
            Text(
                text = "H ${data.highlightClipPercent.roundToInt()}%",
                style = MaterialTheme.typography.labelSmall,
                color = if (hlWarn) AmberAccent else InkMuted
            )
        }
    }
}
