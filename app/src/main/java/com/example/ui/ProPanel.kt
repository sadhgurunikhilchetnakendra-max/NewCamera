package com.example.ui

import android.hardware.camera2.CameraMetadata
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.camera.ExposureController
import com.example.camera.ExposureTelemetry
import com.example.camera.PresetEvaluation
import com.example.camera.ProPreset
import com.example.hardware.CameraHardwareProfile
import com.example.hardware.CameraRequestedSettings
import com.example.ui.theme.AmberAccent
import com.example.ui.theme.AmberGlow
import com.example.ui.theme.GlassHairline
import com.example.ui.theme.GlassPanel
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.VijaysViewMotion
import java.util.Locale
import kotlin.math.ln
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.roundToLong

enum class ProControlTab(val label: String) {
    ISO("ISO"),
    SHUTTER("SHUTTER"),
    FOCUS("FOCUS"),
    EV("EV"),
    WB("WB"),
    ZOOM("ZOOM")
}

@Composable
fun ProPanel(
    profile: CameraHardwareProfile?,
    settings: CameraRequestedSettings,
    telemetry: ExposureTelemetry,
    activePreset: ProPreset,
    presetEvaluations: List<PresetEvaluation>,
    onSelectPreset: (ProPreset) -> Unit,
    onManualIsoChange: (Int) -> Unit,
    onManualShutterChange: (Long) -> Unit,
    onResetAutoExposure: () -> Unit,
    onManualFocusChange: (Float) -> Unit,
    onResetAutoFocus: () -> Unit,
    onEvChange: (Int) -> Unit,
    onAwbModeChange: (Int) -> Unit,
    onZoomChange: (Float) -> Unit,
    onToggleAeLock: () -> Unit,
    onToggleAfLock: () -> Unit,
    onToggleAwbLock: () -> Unit,
    onToggleRaw: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (profile == null) return
    val photo = profile.photoCapabilities
    val lens = profile.lensProfile

    // Strictly expose ONLY hardware-supported controls
    val availableTabs = remember(profile, settings.isManualExposure) {
        buildList {
            if (photo.canUseManualExposure) {
                add(ProControlTab.ISO)
                add(ProControlTab.SHUTTER)
            }
            if (photo.manualFocus.value) add(ProControlTab.FOCUS)
            if (photo.exposureCompensationRange.value?.hasRange == true && !settings.isManualExposure) {
                add(ProControlTab.EV)
            }
            if (photo.awbModes.value.size > 1) add(ProControlTab.WB)
            if (lens.zoomRatioRange.value.hasRange) add(ProControlTab.ZOOM)
        }
    }

    var selectedTab by remember(profile.cameraId) { mutableStateOf<ProControlTab?>(null) }
    if (selectedTab != null && selectedTab !in availableTabs) {
        selectedTab = null
    }

    val supportedPresets = remember(presetEvaluations) {
        presetEvaluations.filter { it.supported }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(GlassPanel)
            .border(0.75.dp, GlassHairline, RoundedCornerShape(16.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag("pro_panel"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // 1. Live Confirmed Telemetry Strip (reflects TotalCaptureResult, never unconfirmed guesses)
        LiveTelemetryStrip(
            telemetry = telemetry,
            settings = settings,
            profile = profile
        )

        // 2. Clamped Hardware-Supported Presets Row
        if (supportedPresets.size > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                supportedPresets.forEach { eval ->
                    val isSelected = activePreset == eval.preset
                    ProPillChip(
                        label = eval.preset.label,
                        isSelected = isSelected,
                        onClick = { onSelectPreset(eval.preset) },
                        testTagName = "preset_${eval.preset.name.lowercase()}"
                    )
                }
            }
        }

        // 3. Active Parameter Slider / Picker Drawer
        AnimatedVisibility(
            visible = selectedTab != null,
            enter = fadeIn(VijaysViewMotion.standardTween()) + expandVertically(VijaysViewMotion.standardTween()),
            exit = fadeOut(VijaysViewMotion.fastTween()) + shrinkVertically(VijaysViewMotion.fastTween())
        ) {
            when (selectedTab) {
                ProControlTab.ISO -> {
                    val range = photo.isoRange.value
                    if (range != null && range.hasRange) {
                        LogarithmicIsoSlider(
                            currentIso = settings.iso ?: telemetry.confirmedIso ?: range.min,
                            minIso = range.min,
                            maxIso = range.max,
                            isManual = settings.isManualExposure,
                            isConfirmed = telemetry.isManualIsoConfirmed,
                            onIsoChange = onManualIsoChange,
                            onResetAuto = onResetAutoExposure
                        )
                    }
                }
                ProControlTab.SHUTTER -> {
                    val range = photo.exposureTimeRangeNs.value
                    val maxFrame = photo.maxFrameDurationNs.value
                    if (range != null && range.hasRange) {
                        val effectiveMax = if (maxFrame != null && maxFrame > range.min) {
                            minOf(range.max, maxFrame)
                        } else {
                            range.max
                        }
                        LogarithmicShutterSlider(
                            currentShutterNs = settings.exposureTimeNs
                                ?: telemetry.confirmedExposureTimeNs
                                ?: 16_666_667L.coerceIn(range.min, effectiveMax),
                            minNs = range.min,
                            maxNs = effectiveMax,
                            isManual = settings.isManualExposure,
                            isConfirmed = telemetry.isManualShutterConfirmed,
                            onShutterChange = onManualShutterChange,
                            onResetAuto = onResetAutoExposure
                        )
                    }
                }
                ProControlTab.FOCUS -> {
                    val maxDiopters = lens.minimumFocusDistanceDiopters.value
                    if (maxDiopters > 0f) {
                        ManualFocusSlider(
                            currentDiopters = settings.focusDistanceDiopters
                                ?: telemetry.confirmedFocusDistanceDiopters
                                ?: 0f,
                            maxDiopters = maxDiopters,
                            isManual = settings.isManualFocus,
                            isConfirmed = telemetry.isManualFocusConfirmed,
                            onFocusChange = onManualFocusChange,
                            onResetAuto = onResetAutoFocus
                        )
                    }
                }
                ProControlTab.EV -> {
                    val evRange = photo.exposureCompensationRange.value
                    if (evRange != null && evRange.hasRange) {
                        EvCompensationSlider(
                            currentIndex = settings.exposureCompensationIndex,
                            minIndex = evRange.min,
                            maxIndex = evRange.max,
                            step = photo.exposureCompensationStep.value,
                            onEvChange = onEvChange
                        )
                    }
                }
                ProControlTab.WB -> {
                    WhiteBalanceSelector(
                        supportedModes = photo.awbModes.value,
                        selectedMode = settings.awbMode,
                        onSelectMode = onAwbModeChange
                    )
                }
                ProControlTab.ZOOM -> {
                    val zRange = lens.zoomRatioRange.value
                    if (zRange.hasRange) {
                        ZoomSlider(
                            currentZoom = settings.zoomRatio,
                            minZoom = zRange.min,
                            maxZoom = zRange.max,
                            onZoomChange = onZoomChange
                        )
                    }
                }
                null -> Unit
            }
        }

        // 4. Compact Hardware-Gated Parameter Bar + Hardware Locks + RAW Toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            availableTabs.forEach { tab ->
                val valuePreview = when (tab) {
                    ProControlTab.ISO -> (settings.iso ?: telemetry.confirmedIso)?.toString() ?: "AUTO"
                    ProControlTab.SHUTTER -> ExposureController.formatShutterSpeed(
                        settings.exposureTimeNs ?: telemetry.confirmedExposureTimeNs
                    )
                    ProControlTab.FOCUS -> if (settings.isManualFocus) {
                        ExposureController.formatFocusDistance(settings.focusDistanceDiopters)
                    } else "AF"
                    ProControlTab.EV -> ExposureController.formatEv(
                        settings.exposureCompensationIndex,
                        photo.exposureCompensationStep.value
                    ).replace(" EV", "")
                    ProControlTab.WB -> awbShortLabel(settings.awbMode)
                    ProControlTab.ZOOM -> String.format(Locale.US, "%.1fx", settings.zoomRatio)
                }
                val isParameterActive = when (tab) {
                    ProControlTab.ISO -> settings.isManualExposure
                    ProControlTab.SHUTTER -> settings.isManualExposure
                    ProControlTab.FOCUS -> settings.isManualFocus
                    ProControlTab.EV -> settings.exposureCompensationIndex != 0
                    ProControlTab.WB -> settings.awbMode != CameraMetadata.CONTROL_AWB_MODE_AUTO
                    ProControlTab.ZOOM -> settings.zoomRatio > 1.05f || settings.zoomRatio < 0.95f
                }
                ProControlMetricButton(
                    title = tab.label,
                    value = valuePreview,
                    isExpanded = selectedTab == tab,
                    isManualActive = isParameterActive,
                    onClick = { selectedTab = if (selectedTab == tab) null else tab },
                    testTagName = "pro_tab_${tab.name.lowercase()}"
                )
            }

            if (photo.aeLockAvailable.value && !settings.isManualExposure) {
                ProPillChip(
                    label = "AE-L",
                    isSelected = settings.aeLock,
                    onClick = onToggleAeLock,
                    testTagName = "pro_ae_lock"
                )
            }
            if (photo.afModes.value.any { it != CameraMetadata.CONTROL_AF_MODE_OFF } && !settings.isManualFocus) {
                ProPillChip(
                    label = "AF-L",
                    isSelected = settings.afLock,
                    onClick = onToggleAfLock,
                    testTagName = "pro_af_lock"
                )
            }
            if (photo.awbLockAvailable.value) {
                ProPillChip(
                    label = "AWB-L",
                    isSelected = settings.awbLock,
                    onClick = onToggleAwbLock,
                    testTagName = "pro_awb_lock"
                )
            }
            if (photo.rawCapture.value && profile.streamCapabilities.rawSizes.isNotEmpty()) {
                ProPillChip(
                    label = "RAW",
                    isSelected = settings.rawEnabled,
                    onClick = onToggleRaw,
                    testTagName = "pro_raw_toggle"
                )
            }
        }
    }
}

@Composable
private fun LiveTelemetryStrip(
    telemetry: ExposureTelemetry,
    settings: CameraRequestedSettings,
    profile: CameraHardwareProfile
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("pro_telemetry_strip"),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TelemetryDatum(
                label = "ISO",
                value = telemetry.confirmedIso?.toString() ?: "--",
                confirmed = telemetry.isManualIsoConfirmed
            )
            TelemetryDatum(
                label = "SS",
                value = ExposureController.formatShutterSpeed(telemetry.confirmedExposureTimeNs),
                confirmed = telemetry.isManualShutterConfirmed
            )
            val aperture = telemetry.confirmedAperture ?: profile.lensProfile.apertures.value.firstOrNull()
            if (aperture != null) {
                TelemetryDatum(
                    label = "",
                    value = String.format(Locale.US, "f/%.1f", aperture),
                    confirmed = false
                )
            }
            if (profile.photoCapabilities.manualFocus.value) {
                TelemetryDatum(
                    label = "MF",
                    value = ExposureController.formatFocusDistance(telemetry.confirmedFocusDistanceDiopters),
                    confirmed = telemetry.isManualFocusConfirmed
                )
            }
        }

        val stateBadge = when {
            settings.isManualExposure && telemetry.isManualExposureConfirmed -> "HAL MAN"
            settings.isManualExposure -> "SYNC…"
            else -> "AUTO AE"
        }
        Text(
            text = stateBadge,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (telemetry.isManualExposureConfirmed) FontWeight.Medium else FontWeight.Normal,
            color = if (telemetry.isManualExposureConfirmed) AmberAccent else InkMuted
        )
    }
}

@Composable
private fun TelemetryDatum(
    label: String,
    value: String,
    confirmed: Boolean
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (confirmed) {
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(AmberAccent)
            )
            Spacer(modifier = Modifier.width(4.dp))
        }
        Text(
            text = if (label.isNotEmpty()) "$label $value" else value,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (confirmed) FontWeight.Medium else FontWeight.Normal,
            color = if (confirmed) AmberAccent else InkSecondary
        )
    }
}

@Composable
private fun ProControlMetricButton(
    title: String,
    value: String,
    isExpanded: Boolean,
    isManualActive: Boolean,
    onClick: () -> Unit,
    testTagName: String
) {
    val borderColor = if (isExpanded) AmberAccent else GlassHairline
    val bgColor = if (isExpanded) AmberGlow else GlassPanel
    Column(
        modifier = Modifier
            .defaultMinSize(minWidth = 56.dp, minHeight = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bgColor)
            .border(0.75.dp, borderColor, RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .semantics { contentDescription = "$title $value" }
            .testTag(testTagName),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (isExpanded || isManualActive) FontWeight.Medium else FontWeight.Normal,
            color = if (isExpanded || isManualActive) AmberAccent else InkMuted
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (isExpanded || isManualActive) FontWeight.Medium else FontWeight.Normal,
            color = if (isExpanded || isManualActive) InkPrimary else InkSecondary
        )
    }
}

@Composable
private fun ProPillChip(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    testTagName: String
) {
    Box(
        modifier = Modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label }
            .testTag(testTagName),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(18.dp))
                .background(if (isSelected) AmberGlow else GlassPanel)
                .border(0.75.dp, if (isSelected) AmberAccent else GlassHairline, RoundedCornerShape(18.dp))
                .padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal,
                color = if (isSelected) AmberAccent else InkPrimary
            )
        }
    }
}

@Composable
private fun LogarithmicIsoSlider(
    currentIso: Int,
    minIso: Int,
    maxIso: Int,
    isManual: Boolean,
    isConfirmed: Boolean,
    onIsoChange: (Int) -> Unit,
    onResetAuto: () -> Unit
) {
    val safeMin = minIso.coerceAtLeast(1).toDouble()
    val safeMax = maxIso.coerceAtLeast(minIso + 1).toDouble()
    val clamped = currentIso.toDouble().coerceIn(safeMin, safeMax)
    val fraction = ((ln(clamped) - ln(safeMin)) / (ln(safeMax) - ln(safeMin))).toFloat().coerceIn(0f, 1f)

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "ISO $currentIso ${if (isManual && isConfirmed) "· CONFIRMED" else if (isManual) "· SYNCING" else "· AUTO"}",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (isManual) FontWeight.Medium else FontWeight.Normal,
                color = if (isManual) AmberAccent else InkSecondary
            )
            if (isManual) {
                TextButton(onClick = onResetAuto) {
                    Text("AUTO", style = MaterialTheme.typography.labelMedium, color = InkPrimary)
                }
            }
        }
        Slider(
            value = fraction,
            onValueChange = { f ->
                val iso = exp(ln(safeMin) + f * (ln(safeMax) - ln(safeMin))).roundToInt()
                    .coerceIn(minIso, maxIso)
                onIsoChange(iso)
            },
            colors = SliderDefaults.colors(
                thumbColor = AmberAccent,
                activeTrackColor = AmberAccent,
                inactiveTrackColor = GlassHairline
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("pro_iso_slider")
        )
    }
}

@Composable
private fun LogarithmicShutterSlider(
    currentShutterNs: Long,
    minNs: Long,
    maxNs: Long,
    isManual: Boolean,
    isConfirmed: Boolean,
    onShutterChange: (Long) -> Unit,
    onResetAuto: () -> Unit
) {
    val safeMin = minNs.coerceAtLeast(1L).toDouble()
    val safeMax = maxNs.coerceAtLeast(minNs + 1L).toDouble()
    val clamped = currentShutterNs.toDouble().coerceIn(safeMin, safeMax)
    val fraction = ((ln(clamped) - ln(safeMin)) / (ln(safeMax) - ln(safeMin))).toFloat().coerceIn(0f, 1f)

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "SHUTTER ${ExposureController.formatShutterSpeed(currentShutterNs)} ${if (isManual && isConfirmed) "· CONFIRMED" else if (isManual) "· SYNCING" else "· AUTO"}",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (isManual) FontWeight.Medium else FontWeight.Normal,
                color = if (isManual) AmberAccent else InkSecondary
            )
            if (isManual) {
                TextButton(onClick = onResetAuto) {
                    Text("AUTO", style = MaterialTheme.typography.labelMedium, color = InkPrimary)
                }
            }
        }
        Slider(
            value = fraction,
            onValueChange = { f ->
                val ns = exp(ln(safeMin) + f * (ln(safeMax) - ln(safeMin))).roundToLong()
                    .coerceIn(minNs, maxNs)
                onShutterChange(ns)
            },
            colors = SliderDefaults.colors(
                thumbColor = AmberAccent,
                activeTrackColor = AmberAccent,
                inactiveTrackColor = GlassHairline
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("pro_shutter_slider")
        )
    }
}

@Composable
private fun ManualFocusSlider(
    currentDiopters: Float,
    maxDiopters: Float,
    isManual: Boolean,
    isConfirmed: Boolean,
    onFocusChange: (Float) -> Unit,
    onResetAuto: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "FOCUS ${ExposureController.formatFocusDistance(currentDiopters)} (${String.format(Locale.US, "%.2fD", currentDiopters)}) ${if (isManual && isConfirmed) "· CONFIRMED" else ""}",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (isManual) FontWeight.Medium else FontWeight.Normal,
                color = if (isManual) AmberAccent else InkSecondary
            )
            if (isManual) {
                TextButton(onClick = onResetAuto) {
                    Text("AF", style = MaterialTheme.typography.labelMedium, color = InkPrimary)
                }
            }
        }
        Slider(
            value = currentDiopters.coerceIn(0f, maxDiopters),
            onValueChange = { onFocusChange(it.coerceIn(0f, maxDiopters)) },
            valueRange = 0f..maxDiopters,
            colors = SliderDefaults.colors(
                thumbColor = AmberAccent,
                activeTrackColor = AmberAccent,
                inactiveTrackColor = GlassHairline
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("pro_focus_slider")
        )
    }
}

@Composable
private fun EvCompensationSlider(
    currentIndex: Int,
    minIndex: Int,
    maxIndex: Int,
    step: Float?,
    onEvChange: (Int) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "EXPOSURE ${ExposureController.formatEv(currentIndex, step)}",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (currentIndex != 0) FontWeight.Medium else FontWeight.Normal,
                color = if (currentIndex != 0) AmberAccent else InkSecondary
            )
            if (currentIndex != 0) {
                TextButton(onClick = { onEvChange(0) }) {
                    Text("0.0", style = MaterialTheme.typography.labelMedium, color = InkPrimary)
                }
            }
        }
        Slider(
            value = currentIndex.toFloat().coerceIn(minIndex.toFloat(), maxIndex.toFloat()),
            onValueChange = { onEvChange(it.roundToInt().coerceIn(minIndex, maxIndex)) },
            valueRange = minIndex.toFloat()..maxIndex.toFloat(),
            colors = SliderDefaults.colors(
                thumbColor = AmberAccent,
                activeTrackColor = AmberAccent,
                inactiveTrackColor = GlassHairline
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("pro_ev_slider")
        )
    }
}

@Composable
private fun WhiteBalanceSelector(
    supportedModes: List<Int>,
    selectedMode: Int,
    onSelectMode: (Int) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        supportedModes.forEach { mode ->
            ProPillChip(
                label = awbDisplayLabel(mode),
                isSelected = selectedMode == mode,
                onClick = { onSelectMode(mode) },
                testTagName = "pro_wb_$mode"
            )
        }
    }
}

@Composable
private fun ZoomSlider(
    currentZoom: Float,
    minZoom: Float,
    maxZoom: Float,
    onZoomChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "ZOOM ${String.format(Locale.US, "%.2fx", currentZoom)} (max ${String.format(Locale.US, "%.1fx", maxZoom)})",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = AmberAccent
            )
            if (currentZoom != 1f && 1f in minZoom..maxZoom) {
                TextButton(onClick = { onZoomChange(1f) }) {
                    Text("1.0x", style = MaterialTheme.typography.labelMedium, color = InkPrimary)
                }
            }
        }
        Slider(
            value = currentZoom.coerceIn(minZoom, maxZoom),
            onValueChange = { onZoomChange(it.coerceIn(minZoom, maxZoom)) },
            valueRange = minZoom..maxZoom,
            colors = SliderDefaults.colors(
                thumbColor = AmberAccent,
                activeTrackColor = AmberAccent,
                inactiveTrackColor = GlassHairline
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("pro_zoom_slider")
        )
    }
}

private fun awbShortLabel(mode: Int): String = when (mode) {
    CameraMetadata.CONTROL_AWB_MODE_AUTO -> "AUTO"
    CameraMetadata.CONTROL_AWB_MODE_INCANDESCENT -> "TUNG"
    CameraMetadata.CONTROL_AWB_MODE_FLUORESCENT -> "FLUO"
    CameraMetadata.CONTROL_AWB_MODE_WARM_FLUORESCENT -> "W-FL"
    CameraMetadata.CONTROL_AWB_MODE_DAYLIGHT -> "DAY"
    CameraMetadata.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT -> "CLDY"
    CameraMetadata.CONTROL_AWB_MODE_TWILIGHT -> "TWIL"
    CameraMetadata.CONTROL_AWB_MODE_SHADE -> "SHAD"
    CameraMetadata.CONTROL_AWB_MODE_OFF -> "OFF"
    else -> "WB$mode"
}

private fun awbDisplayLabel(mode: Int): String = when (mode) {
    CameraMetadata.CONTROL_AWB_MODE_AUTO -> "Auto"
    CameraMetadata.CONTROL_AWB_MODE_INCANDESCENT -> "Tungsten"
    CameraMetadata.CONTROL_AWB_MODE_FLUORESCENT -> "Fluorescent"
    CameraMetadata.CONTROL_AWB_MODE_WARM_FLUORESCENT -> "Warm Fluo"
    CameraMetadata.CONTROL_AWB_MODE_DAYLIGHT -> "Daylight"
    CameraMetadata.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT -> "Cloudy"
    CameraMetadata.CONTROL_AWB_MODE_TWILIGHT -> "Twilight"
    CameraMetadata.CONTROL_AWB_MODE_SHADE -> "Shade"
    CameraMetadata.CONTROL_AWB_MODE_OFF -> "Off"
    else -> "Mode $mode"
}
