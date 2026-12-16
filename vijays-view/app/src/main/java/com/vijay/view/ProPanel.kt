package com.vijay.view

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.ln
import kotlin.math.exp
import kotlin.math.roundToInt

/**
 * PRO mode panel: ISO, shutter, focus and EV sliders in a compact glass strip, with a live
 * histogram on the right. Shutter uses a log scale so the useful range is usable.
 */
@Composable
fun ProPanel(
    iso: Int,
    isoMin: Int,
    isoMax: Int,
    shutterNs: Long,
    shutterMinNs: Long,
    shutterMaxNs: Long,
    ev: Float,
    evMin: Float,
    evMax: Float,
    focusDiopter: Float,
    focusMax: Float,
    histogram: List<Int>,
    onIsoChange: (Int) -> Unit,
    onShutterChange: (Long) -> Unit,
    onEvChange: (Float) -> Unit,
    onFocusChange: (Float) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(GlassPanel)
            .border(1.dp, PanelStroke, RoundedCornerShape(20.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("PRO", color = Accent, fontWeight = FontWeight.Medium, fontSize = 12.sp)
            Spacer(Modifier.width(10.dp))
            HistogramMini(histogram, modifier = Modifier.weight(1f).height(28.dp))
        }

        ProSlider(
            label = "ISO",
            valueLabel = iso.toString(),
            value = iso.toFloat(),
            range = isoMin.toFloat()..isoMax.coerceAtLeast(isoMin + 1).toFloat(),
            onValue = { onIsoChange(it.roundToInt()) }
        )

        val logMin = ln(shutterMinNs.toDouble().coerceAtLeast(1.0))
        val logMax = ln(shutterMaxNs.toDouble().coerceAtLeast(shutterMinNs + 1.0))
        val t = ((ln(shutterNs.toDouble().coerceAtLeast(1.0)) - logMin) / (logMax - logMin))
            .coerceIn(0.0, 1.0).toFloat()
        ProSlider(
            label = "SHTR",
            valueLabel = ConflictEngine.formatShutter(shutterNs),
            value = t,
            range = 0f..1f,
            onValue = { v ->
                val ns = exp(logMin + v * (logMax - logMin)).toLong()
                onShutterChange(ns.coerceIn(shutterMinNs, shutterMaxNs))
            }
        )

        ProSlider(
            label = "EV",
            valueLabel = if (ev >= 0f) "+%.1f".format(ev) else "%.1f".format(ev),
            value = ev,
            range = evMin..evMax,
            onValue = onEvChange
        )

        ProSlider(
            label = "FOCUS",
            valueLabel = if (focusDiopter <= 0.01f) "inf" else "%.2f".format(focusDiopter),
            value = focusDiopter,
            range = 0f..focusMax.coerceAtLeast(0.01f),
            onValue = onFocusChange
        )
    }
}

@Composable
private fun ProSlider(
    label: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValue: (Float) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = MutedText, fontSize = 11.sp, modifier = Modifier.width(46.dp))
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValue,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = Accent,
                activeTrackColor = Accent,
                inactiveTrackColor = PanelStroke
            ),
            modifier = Modifier.weight(1f)
        )
        Text(valueLabel, color = Color.White, fontSize = 11.sp, modifier = Modifier.width(58.dp))
    }
}

@Composable
private fun HistogramMini(bins: List<Int>, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        if (bins.isEmpty()) return@Canvas
        val maxValue = (bins.maxOrNull() ?: 1).coerceAtLeast(1)
        val barWidth = size.width / bins.size
        bins.forEachIndexed { index, value ->
            val barHeight = (value.toFloat() / maxValue) * size.height
            drawRect(
                color = Accent.copy(alpha = 0.5f),
                topLeft = Offset(index * barWidth, size.height - barHeight),
                size = Size(barWidth.coerceAtLeast(1f), barHeight)
            )
        }
    }
}
