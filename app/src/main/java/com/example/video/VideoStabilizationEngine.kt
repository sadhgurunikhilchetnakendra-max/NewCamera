package com.example.video

import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.os.Build
import com.example.hardware.CameraHardwareProfile

enum class VideoStabilizationMode(val label: String) {
    OFF("Off"),
    OPTICAL("OIS"),
    ELECTRONIC("EIS"),
    AUTOMATIC("Auto")
}

data class StabilizationStatusInfo(
    val activeMode: VideoStabilizationMode,
    val supportedModes: List<VideoStabilizationMode>,
    val hasPreviewStabilization: Boolean,
    val eisCropWarning: String?
)

/**
 * Hardware-truthful Video Stabilization Engine.
 * Detects OIS, EIS, and API 33+ Preview Stabilization, exposes ONLY supported modes,
 * and emits an honest FOV crop warning whenever EIS is active.
 */
object VideoStabilizationEngine {

    private const val MODE_PREVIEW_STABILIZATION = 2 // CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_PREVIEW_STABILIZATION (API 33)

    fun detectSupportedModes(profile: CameraHardwareProfile?): List<VideoStabilizationMode> {
        if (profile == null) return listOf(VideoStabilizationMode.OFF)
        val stab = profile.stabilizationCapabilities
        val hasOis = stab.hasOis.value
        val hasEis = stab.hasEis.value

        return buildList {
            add(VideoStabilizationMode.OFF)
            if (hasOis) add(VideoStabilizationMode.OPTICAL)
            if (hasEis) add(VideoStabilizationMode.ELECTRONIC)
            if (hasOis || hasEis) add(VideoStabilizationMode.AUTOMATIC)
        }
    }

    fun hasPreviewStabilization(profile: CameraHardwareProfile?): Boolean {
        if (profile == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        return profile.stabilizationCapabilities.videoStabilizationModes.value
            .contains(MODE_PREVIEW_STABILIZATION)
    }

    fun resolveMode(
        requested: VideoStabilizationMode,
        supported: List<VideoStabilizationMode>
    ): VideoStabilizationMode {
        if (requested in supported) return requested
        return when {
            requested == VideoStabilizationMode.AUTOMATIC && VideoStabilizationMode.OPTICAL in supported ->
                VideoStabilizationMode.OPTICAL
            requested == VideoStabilizationMode.AUTOMATIC && VideoStabilizationMode.ELECTRONIC in supported ->
                VideoStabilizationMode.ELECTRONIC
            VideoStabilizationMode.OPTICAL in supported -> VideoStabilizationMode.OPTICAL
            VideoStabilizationMode.ELECTRONIC in supported -> VideoStabilizationMode.ELECTRONIC
            else -> VideoStabilizationMode.OFF
        }
    }

    fun evaluateStatus(
        requested: VideoStabilizationMode,
        profile: CameraHardwareProfile?
    ): StabilizationStatusInfo {
        val supported = detectSupportedModes(profile)
        val resolved = resolveMode(requested, supported)
        val previewStab = hasPreviewStabilization(profile)
        val eisActive = resolved == VideoStabilizationMode.ELECTRONIC ||
            (resolved == VideoStabilizationMode.AUTOMATIC && profile?.stabilizationCapabilities?.hasEis?.value == true)

        val cropWarning = if (eisActive) {
            if (previewStab) "EIS Preview Stab active (~10% FOV crop)" else "EIS active (~10% FOV crop)"
        } else null

        return StabilizationStatusInfo(
            activeMode = resolved,
            supportedModes = supported,
            hasPreviewStabilization = previewStab,
            eisCropWarning = cropWarning
        )
    }

    fun applyToCaptureRequest(
        builder: CaptureRequest.Builder,
        mode: VideoStabilizationMode,
        profile: CameraHardwareProfile
    ) {
        val stab = profile.stabilizationCapabilities
        val hasOis = stab.hasOis.value
        val hasEis = stab.hasEis.value
        val previewStab = hasPreviewStabilization(profile)

        val enableOis = when (mode) {
            VideoStabilizationMode.OFF -> false
            VideoStabilizationMode.OPTICAL -> hasOis
            VideoStabilizationMode.ELECTRONIC -> false
            VideoStabilizationMode.AUTOMATIC -> hasOis
        }

        val eisRequestMode = when (mode) {
            VideoStabilizationMode.OFF -> CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_OFF
            VideoStabilizationMode.OPTICAL -> CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_OFF
            VideoStabilizationMode.ELECTRONIC, VideoStabilizationMode.AUTOMATIC -> {
                when {
                    previewStab -> MODE_PREVIEW_STABILIZATION
                    hasEis -> CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_ON
                    else -> CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_OFF
                }
            }
        }

        if (stab.opticalStabilizationModes.value.isNotEmpty()) {
            builder.set(
                CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                if (enableOis) CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON
                else CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_OFF
            )
        }
        if (stab.videoStabilizationModes.value.isNotEmpty()) {
            builder.set(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE, eisRequestMode)
        }
    }
}
