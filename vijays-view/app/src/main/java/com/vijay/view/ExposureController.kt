package com.vijay.view

import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.os.Build
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Translates a [ShotRequest] into a live [CaptureRequest] and implements the custom
 * exposure controller.
 *
 * ## Why we need a custom controller
 * Camera2 exposes NO "minimum shutter speed" setting. Presets such as Birds in Flight
 * need a hard shutter floor, but the framework will happily pick a slower shutter in low
 * light. So we:
 *
 * 1. Keep AE ON while metering and read the sensor's reported exposure time and ISO from
 *    the streamed [TotalCaptureResult].
 * 2. When a preset declares a shutter floor, switch CONTROL_AE_MODE_OFF, pin
 *    SENSOR_EXPOSURE_TIME to that floor and raise SENSOR_SENSITIVITY to compensate for
 *    the brightness AE measured, clamped to the sensor's ISO range.
 *
 * Brightness = exposureTime x ISO; we preserve the metered brightness while honouring the
 * floor. All values are clamped to the hardware range so this never throws on device.
 */
object ExposureController {

    private const val MIN_FRAME_NS = 33_333_333L // ~30fps floor.

    /** Computed manual exposure values in camera-native units. */
    data class ManualExposure(val iso: Int, val shutterNs: Long, val frameDurationNs: Long)

    fun apply(
        builder: CaptureRequest.Builder,
        request: ShotRequest,
        lastResult: TotalCaptureResult?,
        profile: HardwareProfile
    ) {
        builder.set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO)
        builder.set(CaptureRequest.CONTROL_AF_MODE, request.afMode)
        builder.set(CaptureRequest.CONTROL_AWB_MODE, request.awbMode)
        builder.set(CaptureRequest.CONTROL_AE_MODE, request.aeMode)
        builder.set(CaptureRequest.FLASH_MODE, CameraMetadata.FLASH_MODE_OFF)

        // Exposure compensation expressed in integer AE steps.
        val steps = (request.ev / profile.aeCompStep).roundToInt()
            .coerceIn(profile.aeCompMin.toInt(), profile.aeCompMax.toInt())
        builder.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, steps)

        // Manual focus (diopters). 0f = infinity.
        request.focusDiopter?.let { diopter ->
            builder.set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_OFF)
            val maxDiopter = max(profile.minFocusDistanceDiopters, 0f)
            builder.set(CaptureRequest.LENS_FOCUS_DISTANCE, diopter.coerceIn(0f, maxDiopter))
        }

        // Optical zoom ratio (API 30+).
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            request.zoomRatio?.let { ratio ->
                builder.set(
                    CaptureRequest.CONTROL_ZOOM_RATIO,
                    ratio.coerceIn(profile.minZoom, profile.maxZoom)
                )
            }
        }

        // Stabilization.
        if (request.stabilization && profile.oisAvailable) {
            builder.set(
                CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON
            )
        } else {
            builder.set(
                CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_OFF
            )
        }

        applyExposure(builder, request, lastResult, profile)
    }

    /** The custom exposure controller. See the class doc for the rationale. */
    private fun applyExposure(
        builder: CaptureRequest.Builder,
        request: ShotRequest,
        lastResult: TotalCaptureResult?,
        profile: HardwareProfile
    ) {
        val floor = request.shutterNs

        // No shutter floor: keep pure AE.
        if (floor == null) {
            builder.set(CaptureRequest.CONTROL_AE_MODE, request.aeMode)
            return
        }

        val shutter = floor.coerceIn(profile.exposureTimeMinNs, profile.exposureTimeMaxNs)
        val pinnedIso = request.iso

        // Fully manual preset: pin both shutter and ISO.
        if (pinnedIso != null) {
            lockExposure(builder, shutter, pinnedIso.coerceIn(profile.isoMin, profile.isoMax))
            return
        }

        // Semi-manual preset: meter with AE, then compensate ISO for the floor.
        val manual = computeManualExposure(shutter, lastResult, profile)
        if (manual != null) {
            lockExposure(builder, manual.shutterNs, manual.iso)
        } else {
            builder.set(CaptureRequest.CONTROL_AE_MODE, request.aeMode)
        }
    }

    private fun lockExposure(builder: CaptureRequest.Builder, shutterNs: Long, iso: Int) {
        builder.set(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_OFF)
        builder.set(CaptureRequest.CONTROL_AE_LOCK, true)
        builder.set(CaptureRequest.SENSOR_EXPOSURE_TIME, shutterNs)
        builder.set(CaptureRequest.SENSOR_SENSITIVITY, iso)
        builder.set(CaptureRequest.SENSOR_FRAME_DURATION, max(shutterNs, MIN_FRAME_NS))
    }

    /**
     * Implements brightness = exposureTime x ISO. We preserve the metered brightness and
     * solve for the ISO that compensates for pinning the shutter to [floorNs].
     */
    fun computeManualExposure(
        floorNs: Long,
        lastResult: TotalCaptureResult?,
        profile: HardwareProfile
    ): ManualExposure? {
        val measuredExp = lastResult?.get(CaptureResult.SENSOR_EXPOSURE_TIME) ?: return null
        val measuredIso = lastResult?.get(CaptureResult.SENSOR_SENSITIVITY) ?: return null
        if (measuredExp <= 0L) return null

        val shutter = floorNs.coerceIn(profile.exposureTimeMinNs, profile.exposureTimeMaxNs)
        val targetIso = ((measuredIso.toDouble() * measuredExp) / shutter).roundToInt()
        val iso = targetIso.coerceIn(profile.isoMin, profile.isoMax)
        return ManualExposure(iso, shutter, max(shutter, MIN_FRAME_NS))
    }

    /** Reads the current metered ISO/exposure for the PRO panel read-out. */
    fun readMetering(lastResult: TotalCaptureResult?): Pair<Int, Long>? {
        val exp = lastResult?.get(CaptureResult.SENSOR_EXPOSURE_TIME) ?: return null
        val iso = lastResult?.get(CaptureResult.SENSOR_SENSITIVITY) ?: return null
        return iso to exp
    }
}
