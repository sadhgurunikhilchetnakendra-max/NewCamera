package com.example.video

import com.example.camera.ExposureController
import com.example.camera.ExposureTelemetry
import com.example.camera.HistogramData
import com.example.hardware.CameraHardwareProfile
import kotlin.math.abs
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt

enum class VideoExposureWarningLevel {
    OPTIMAL,
    SHUTTER_ANGLE_DRIFT,
    OVEREXPOSED_ND_SUGGESTED,
    UNDEREXPOSED
}

data class VideoShutterGuidance(
    val fps: Int,
    val ideal180ShutterNs: Long,
    val clamped180ShutterNs: Long,
    val idealShutterLabel: String,
    val activeShutterLabel: String,
    val shutterAngleDegrees: Float,
    val isWithin180Tolerance: Boolean,
    val warningLevel: VideoExposureWarningLevel,
    val warningMessage: String?,
    val ndFilterSuggestion: String?,
    val zebraWarningActive: Boolean
)

/**
 * 180-Degree Shutter Rule & Pro Video Exposure Controller.
 * Computes exact cinema shutter targets (24fps -> ~1/48s, 25fps -> ~1/50s, 30fps -> ~1/60s, 60fps -> ~1/120s),
 * clamps strictly to real sensor exposure/frame-duration ceilings, and advises exact ND filter stops
 * when bright light prevents maintaining a 180° shutter angle at base ISO.
 */
object VideoExposureController {

    fun ideal180ShutterNs(fps: Int): Long {
        val safeFps = fps.coerceAtLeast(1)
        return (1_000_000_000L / (safeFps * 2L)).coerceAtLeast(100_000L)
    }

    fun clampVideoShutterNs(
        requestedShutterNs: Long,
        fps: Int,
        profile: CameraHardwareProfile?
    ): Long {
        val frameDurationCeilingNs = (1_000_000_000L / fps.coerceAtLeast(1))
        val expRange = profile?.photoCapabilities?.exposureTimeRangeNs?.value
        val hardwareMaxFrame = profile?.photoCapabilities?.maxFrameDurationNs?.value

        val minExp = expRange?.min ?: 100_000L
        val maxHardwareExp = listOfNotNull(
            expRange?.max,
            hardwareMaxFrame,
            frameDurationCeilingNs
        ).minOrNull() ?: frameDurationCeilingNs

        return requestedShutterNs.coerceIn(minExp, maxHardwareExp.coerceAtLeast(minExp))
    }

    fun evaluateVideoExposure(
        fps: Int,
        profile: CameraHardwareProfile?,
        telemetry: ExposureTelemetry,
        histogram: HistogramData,
        manualShutterNs: Long? = null,
        manualIso: Int? = null
    ): VideoShutterGuidance {
        val idealNs = ideal180ShutterNs(fps)
        val clampedIdealNs = clampVideoShutterNs(idealNs, fps, profile)
        val activeShutterNs = manualShutterNs ?: telemetry.confirmedExposureTimeNs ?: clampedIdealNs
        val activeIso = manualIso ?: telemetry.confirmedIso
        val minIso = profile?.photoCapabilities?.isoRange?.value?.min ?: 50

        // Shutter angle = 360 * fps * exposureSeconds
        val shutterAngle = (360.0 * fps.coerceAtLeast(1) * (activeShutterNs.toDouble() / 1_000_000_000.0))
            .toFloat()
            .coerceIn(1f, 360f)

        val within180 = abs(shutterAngle - 180f) <= 28f
        val zebraWarning = histogram.hasData && histogram.highlightClipPercent >= 5.0f

        var warningLevel = VideoExposureWarningLevel.OPTIMAL
        var warningMessage: String? = null
        var ndSuggestion: String? = null

        // Check if bright light forced shutter far faster than 180° at/near base ISO -> recommend ND filter
        val ratioFast = idealNs.toDouble() / activeShutterNs.coerceAtLeast(1L).toDouble()
        val stopsTooBright = if (ratioFast > 1.35) log2(ratioFast) else 0.0
        val nearBaseIso = activeIso == null || activeIso <= (minIso * 1.6f).roundToInt()

        if ((zebraWarning && nearBaseIso) || (stopsTooBright >= 1.5 && nearBaseIso)) {
            val ndStops = (stopsTooBright + if (zebraWarning) 1.0 else 0.0).roundToInt().coerceIn(2, 6)
            val ndFactor = 2.0.pow(ndStops).roundToInt()
            ndSuggestion = "ND$ndFactor (${ndStops}-stop)"
            warningLevel = VideoExposureWarningLevel.OVEREXPOSED_ND_SUGGESTED
            warningMessage = if (zebraWarning) {
                "Highlights clipping (${histogram.highlightClipPercent.roundToInt()}%) — add $ndSuggestion to keep 180° shutter"
            } else {
                "Shutter ${ExposureController.formatShutterSpeed(activeShutterNs)} (${shutterAngle.roundToInt()}°) — add $ndSuggestion for 180° cadence"
            }
        } else if (histogram.hasData && histogram.shadowClipPercent >= 18f && histogram.meanLuma < 0.16f) {
            warningLevel = VideoExposureWarningLevel.UNDEREXPOSED
            warningMessage = "Scene underexposed — raise ISO or drop to 24fps for 1/48s light"
        } else if (!within180) {
            warningLevel = VideoExposureWarningLevel.SHUTTER_ANGLE_DRIFT
            warningMessage = "Shutter angle ${shutterAngle.roundToInt()}° (target 180° · ${ExposureController.formatShutterSpeed(clampedIdealNs)})"
        }

        return VideoShutterGuidance(
            fps = fps,
            ideal180ShutterNs = idealNs,
            clamped180ShutterNs = clampedIdealNs,
            idealShutterLabel = ExposureController.formatShutterSpeed(clampedIdealNs),
            activeShutterLabel = ExposureController.formatShutterSpeed(activeShutterNs),
            shutterAngleDegrees = shutterAngle,
            isWithin180Tolerance = within180,
            warningLevel = warningLevel,
            warningMessage = warningMessage,
            ndFilterSuggestion = ndSuggestion,
            zebraWarningActive = zebraWarning
        )
    }

    /**
     * Suggests clamped manual ISO + 180° shutter pair for Pro Video mode.
     */
    fun compute180RuleManualExposure(
        fps: Int,
        profile: CameraHardwareProfile,
        telemetry: ExposureTelemetry
    ): Pair<Int, Long>? {
        val photo = profile.photoCapabilities
        if (!photo.canUseManualExposure) return null
        val isoRange = photo.isoRange.value ?: return null
        val targetShutterNs = clampVideoShutterNs(ideal180ShutterNs(fps), fps, profile)

        val currentIso = telemetry.confirmedIso ?: 200
        val currentExp = telemetry.confirmedExposureTimeNs ?: targetShutterNs
        val evProduct = currentIso.toDouble() * currentExp.toDouble()
        val reciprocalIso = (evProduct / targetShutterNs.toDouble()).roundToInt()
            .coerceIn(isoRange.min, isoRange.max)

        return reciprocalIso to targetShutterNs
    }
}
