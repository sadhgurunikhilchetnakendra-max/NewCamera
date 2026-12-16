package com.example.camera

import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.os.Build
import com.example.hardware.CameraHardwareProfile
import com.example.hardware.CameraRequestedSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

enum class ProPreset(val label: String, val shortHint: String) {
    AUTO("Auto", "Hardware AE/AF"),
    FREEZE_ACTION("Freeze", "1/1000s"),
    HANDHELD_NIGHT("Night", "1/15s"),
    LONG_EXPOSURE("Long Exp", "1.0s"),
    LOW_ISO("Low ISO", "Base ISO"),
    MOTION_BLUR("Motion", "1/8s")
}

data class PresetEvaluation(
    val preset: ProPreset,
    val supported: Boolean,
    val clampedNote: String? = null
)

data class ExposureTelemetry(
    val confirmedIso: Int? = null,
    val confirmedExposureTimeNs: Long? = null,
    val confirmedFrameDurationNs: Long? = null,
    val confirmedFocusDistanceDiopters: Float? = null,
    val confirmedAperture: Float? = null,
    val confirmedFocalLengthMm: Float? = null,
    val confirmedZoomRatio: Float = 1f,
    val confirmedAeMode: Int? = null,
    val confirmedAeState: Int? = null,
    val confirmedAfState: Int? = null,
    val confirmedAwbState: Int? = null,
    val isManualExposureConfirmed: Boolean = false,
    val isManualIsoConfirmed: Boolean = false,
    val isManualShutterConfirmed: Boolean = false,
    val isManualFocusConfirmed: Boolean = false,
    val isAeLockedConfirmed: Boolean = false,
    val isAwbLockedConfirmed: Boolean = false,
    val lastResultTimestampNs: Long = 0L
)

class ExposureController {

    private val _telemetry = MutableStateFlow(ExposureTelemetry())
    val telemetry: StateFlow<ExposureTelemetry> = _telemetry.asStateFlow()

    @Volatile
    private var lastMeteredIso: Int? = null

    @Volatile
    private var lastMeteredExposureTimeNs: Long? = null

    @Volatile
    private var lastEmitTimeMs: Long = 0L

    fun onCaptureResult(
        result: TotalCaptureResult,
        requested: CameraRequestedSettings
    ) {
        val iso = result.get(CaptureResult.SENSOR_SENSITIVITY)
        val expNs = result.get(CaptureResult.SENSOR_EXPOSURE_TIME)
        val frameDurNs = result.get(CaptureResult.SENSOR_FRAME_DURATION)
        val focusDist = result.get(CaptureResult.LENS_FOCUS_DISTANCE)
        val aperture = result.get(CaptureResult.LENS_APERTURE)
        val focalLen = result.get(CaptureResult.LENS_FOCAL_LENGTH)
        val aeMode = result.get(CaptureResult.CONTROL_AE_MODE)
        val aeState = result.get(CaptureResult.CONTROL_AE_STATE)
        val afState = result.get(CaptureResult.CONTROL_AF_STATE)
        val awbState = result.get(CaptureResult.CONTROL_AWB_STATE)
        val aeLocked = result.get(CaptureResult.CONTROL_AE_LOCK) == true
        val awbLocked = result.get(CaptureResult.CONTROL_AWB_LOCK) == true
        val zoom = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            result.get(CaptureResult.CONTROL_ZOOM_RATIO) ?: requested.zoomRatio
        } else {
            requested.zoomRatio
        }
        val ts = result.get(CaptureResult.SENSOR_TIMESTAMP) ?: System.nanoTime()

        // Continuously capture latest valid AE-metered baseline when AE is running automatically
        if (aeMode != null && aeMode != CaptureResult.CONTROL_AE_MODE_OFF) {
            if (iso != null && iso > 0) lastMeteredIso = iso
            if (expNs != null && expNs > 0L) lastMeteredExposureTimeNs = expNs
        } else {
            if (lastMeteredIso == null && iso != null && iso > 0) lastMeteredIso = iso
            if (lastMeteredExposureTimeNs == null && expNs != null && expNs > 0L) lastMeteredExposureTimeNs = expNs
        }

        // Confirm requested manual settings ONLY when confirmed by actual TotalCaptureResult metadata
        val manualModeConfirmed = requested.isManualExposure && aeMode == CaptureResult.CONTROL_AE_MODE_OFF
        val isoConfirmed = manualModeConfirmed && requested.iso != null && iso != null &&
            abs(iso - requested.iso) <= (requested.iso * 0.12f).coerceAtLeast(12f)
        val shutterConfirmed = manualModeConfirmed && requested.exposureTimeNs != null && expNs != null &&
            abs(expNs - requested.exposureTimeNs) <= (requested.exposureTimeNs * 0.12).toLong().coerceAtLeast(100_000L)
        val focusConfirmed = requested.isManualFocus && requested.focusDistanceDiopters != null && focusDist != null &&
            abs(focusDist - requested.focusDistanceDiopters) <= 0.30f

        val nowMs = System.currentTimeMillis()
        if (nowMs - lastEmitTimeMs < TELEMETRY_EMIT_INTERVAL_MS &&
            _telemetry.value.isManualExposureConfirmed == manualModeConfirmed &&
            _telemetry.value.isManualIsoConfirmed == isoConfirmed &&
            _telemetry.value.isManualShutterConfirmed == shutterConfirmed
        ) {
            return
        }
        lastEmitTimeMs = nowMs

        _telemetry.value = ExposureTelemetry(
            confirmedIso = iso,
            confirmedExposureTimeNs = expNs,
            confirmedFrameDurationNs = frameDurNs,
            confirmedFocusDistanceDiopters = focusDist,
            confirmedAperture = aperture,
            confirmedFocalLengthMm = focalLen,
            confirmedZoomRatio = zoom,
            confirmedAeMode = aeMode,
            confirmedAeState = aeState,
            confirmedAfState = afState,
            confirmedAwbState = awbState,
            isManualExposureConfirmed = manualModeConfirmed,
            isManualIsoConfirmed = isoConfirmed,
            isManualShutterConfirmed = shutterConfirmed,
            isManualFocusConfirmed = focusConfirmed,
            isAeLockedConfirmed = aeLocked,
            isAwbLockedConfirmed = awbLocked,
            lastResultTimestampNs = ts
        )
    }

    /**
     * Exact reciprocal manual exposure computation:
     * ISO_new = ISO_metered * (t_metered / t_target)
     * Clamped strictly to sensor ISO, exposure time, and max frame duration limits.
     */
    fun computeReciprocalIsoForTargetShutter(
        targetShutterNs: Long,
        profile: CameraHardwareProfile
    ): Pair<Int, Long>? {
        val photo = profile.photoCapabilities
        if (!photo.canUseManualExposure) return null

        val isoRange = photo.isoRange.value ?: return null
        val expRange = photo.exposureTimeRangeNs.value ?: return null
        val maxFrame = photo.maxFrameDurationNs.value
        val maxShutter = if (maxFrame != null && maxFrame > expRange.min) {
            minOf(expRange.max, maxFrame)
        } else {
            expRange.max
        }

        val clampedTargetShutter = targetShutterNs.coerceIn(expRange.min, maxShutter)
        val meteredIso = lastMeteredIso ?: _telemetry.value.confirmedIso ?: isoRange.min
        val meteredShutter = lastMeteredExposureTimeNs ?: _telemetry.value.confirmedExposureTimeNs
            ?: DEFAULT_BASELINE_SHUTTER_NS.coerceIn(expRange.min, maxShutter)

        val computedIso = (meteredIso.toDouble() * (meteredShutter.toDouble() / clampedTargetShutter.toDouble()))
            .roundToInt()
            .coerceIn(isoRange.min, isoRange.max)

        return computedIso to clampedTargetShutter
    }

    /**
     * Reciprocal shutter speed computation when user targets a specific ISO:
     * t_new = t_metered * (ISO_metered / ISO_target)
     */
    fun computeReciprocalShutterForTargetIso(
        targetIso: Int,
        profile: CameraHardwareProfile
    ): Pair<Int, Long>? {
        val photo = profile.photoCapabilities
        if (!photo.canUseManualExposure) return null

        val isoRange = photo.isoRange.value ?: return null
        val expRange = photo.exposureTimeRangeNs.value ?: return null
        val maxFrame = photo.maxFrameDurationNs.value
        val maxShutter = if (maxFrame != null && maxFrame > expRange.min) {
            minOf(expRange.max, maxFrame)
        } else {
            expRange.max
        }

        val clampedTargetIso = targetIso.coerceIn(isoRange.min, isoRange.max)
        val meteredIso = lastMeteredIso ?: _telemetry.value.confirmedIso ?: isoRange.min
        val meteredShutter = lastMeteredExposureTimeNs ?: _telemetry.value.confirmedExposureTimeNs
            ?: DEFAULT_BASELINE_SHUTTER_NS.coerceIn(expRange.min, maxShutter)

        val computedShutter = (meteredShutter.toDouble() * (meteredIso.toDouble() / clampedTargetIso.toDouble()))
            .roundToLong()
            .coerceIn(expRange.min, maxShutter)

        return clampedTargetIso to computedShutter
    }

    fun evaluatePresets(profile: CameraHardwareProfile?): List<PresetEvaluation> {
        if (profile == null) {
            return listOf(PresetEvaluation(ProPreset.AUTO, supported = true))
        }
        val photo = profile.photoCapabilities
        val manualOk = photo.canUseManualExposure
        val expRange = photo.exposureTimeRangeNs.value
        val maxFrame = photo.maxFrameDurationNs.value
        val effectiveMaxExp = if (expRange != null) {
            if (maxFrame != null && maxFrame > expRange.min) minOf(expRange.max, maxFrame) else expRange.max
        } else 0L

        return ProPreset.entries.map { preset ->
            when (preset) {
                ProPreset.AUTO -> PresetEvaluation(preset, supported = true)
                ProPreset.FREEZE_ACTION -> {
                    val ok = manualOk && expRange != null && expRange.min <= 2_000_000L // <= 1/500s
                    val note = if (ok && expRange!!.min > 1_000_000L) "Clamped to ${formatShutterSpeed(expRange.min)}" else null
                    PresetEvaluation(preset, ok, note)
                }
                ProPreset.HANDHELD_NIGHT -> {
                    val ok = manualOk && expRange != null && effectiveMaxExp >= 33_333_333L // >= 1/30s
                    PresetEvaluation(preset, ok)
                }
                ProPreset.LONG_EXPOSURE -> {
                    val ok = manualOk && expRange != null && effectiveMaxExp >= 250_000_000L // >= 1/4s
                    val note = if (ok && effectiveMaxExp < 1_000_000_000L) "Clamped to ${formatShutterSpeed(effectiveMaxExp)}" else null
                    PresetEvaluation(preset, ok, note)
                }
                ProPreset.LOW_ISO -> PresetEvaluation(preset, manualOk)
                ProPreset.MOTION_BLUR -> {
                    val ok = manualOk && expRange != null && effectiveMaxExp >= 100_000_000L // >= 1/10s
                    PresetEvaluation(preset, ok)
                }
            }
        }
    }

    fun computePresetPair(
        preset: ProPreset,
        profile: CameraHardwareProfile
    ): Pair<Int, Long>? {
        val photo = profile.photoCapabilities
        if (preset == ProPreset.AUTO || !photo.canUseManualExposure) return null
        val isoRange = photo.isoRange.value ?: return null
        val expRange = photo.exposureTimeRangeNs.value ?: return null
        val maxFrame = photo.maxFrameDurationNs.value
        val maxExp = if (maxFrame != null && maxFrame > expRange.min) minOf(expRange.max, maxFrame) else expRange.max

        return when (preset) {
            ProPreset.AUTO -> null
            ProPreset.FREEZE_ACTION -> computeReciprocalIsoForTargetShutter(
                targetShutterNs = 1_000_000L.coerceIn(expRange.min, maxExp), // 1/1000s
                profile = profile
            )
            ProPreset.HANDHELD_NIGHT -> computeReciprocalIsoForTargetShutter(
                targetShutterNs = 66_666_667L.coerceIn(expRange.min, maxExp), // 1/15s
                profile = profile
            )
            ProPreset.LONG_EXPOSURE -> {
                val targetLong = 1_000_000_000L.coerceIn(expRange.min, maxExp) // 1.0s clamped
                computeReciprocalIsoForTargetShutter(targetLong, profile)
            }
            ProPreset.LOW_ISO -> computeReciprocalShutterForTargetIso(
                targetIso = isoRange.min,
                profile = profile
            )
            ProPreset.MOTION_BLUR -> computeReciprocalIsoForTargetShutter(
                targetShutterNs = 125_000_000L.coerceIn(expRange.min, maxExp), // 1/8s
                profile = profile
            )
        }
    }

    fun resetMeteredBaseline() {
        lastMeteredIso = null
        lastMeteredExposureTimeNs = null
        _telemetry.value = ExposureTelemetry()
    }

    companion object {
        private const val TELEMETRY_EMIT_INTERVAL_MS = 100L
        private const val DEFAULT_BASELINE_SHUTTER_NS = 16_666_667L // 1/60s

        fun formatShutterSpeed(exposureNs: Long?): String {
            if (exposureNs == null || exposureNs <= 0L) return "--"
            val seconds = exposureNs / 1_000_000_000.0
            return when {
                seconds >= 1.0 -> String.format(Locale.US, "%.1fs", seconds)
                seconds >= 0.3 -> String.format(Locale.US, "%.2fs", seconds)
                else -> {
                    val denom = (1.0 / seconds).roundToInt().coerceAtLeast(1)
                    "1/${denom}s"
                }
            }
        }

        fun formatFocusDistance(diopters: Float?): String {
            if (diopters == null) return "--"
            if (diopters <= 0.05f) return "∞"
            val meters = 1.0f / diopters
            return if (meters >= 1.0f) {
                String.format(Locale.US, "%.1fm", meters)
            } else {
                String.format(Locale.US, "%dcm", (meters * 100f).roundToInt())
            }
        }

        fun formatEv(evIndex: Int, step: Float?): String {
            val resolvedStep = step ?: 0.333f
            val ev = evIndex * resolvedStep
            return if (abs(ev) < 0.05f) "0.0 EV" else String.format(Locale.US, "%+.1f EV", ev)
        }
    }
}
