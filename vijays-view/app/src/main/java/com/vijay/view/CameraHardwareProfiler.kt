package com.vijay.view

import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.os.Build
import android.util.Range
import android.util.Rational
import android.util.Size
import kotlinx.serialization.Serializable

/** One tappable zoom pill. [zoomRatio] is the value applied to CONTROL_ZOOM_RATIO. */
@Serializable
data class ZoomPill(val label: String, val zoomRatio: Float)

/** Everything the shot engine, conflict detector and coach need to know about a camera. */
@Serializable
data class HardwareProfile(
    val cameraId: String,
    val lensFacing: Int,
    val hardwareLevel: String,
    val logicalMultiCamera: Boolean,
    val physicalCameraIds: List<String>,
    val zoomPills: List<ZoomPill>,
    val minZoom: Float,
    val maxZoom: Float,
    val isoMin: Int,
    val isoMax: Int,
    val exposureTimeMinNs: Long,
    val exposureTimeMaxNs: Long,
    val minFocusDistanceDiopters: Float,
    val aeCompMin: Float,
    val aeCompMax: Float,
    val aeCompStep: Float,
    val flashAvailable: Boolean,
    val oisAvailable: Boolean,
    val eisAvailable: Boolean,
    val rawCapable: Boolean,
    val maxJpegWidth: Int,
    val maxJpegHeight: Int,
    val manualSensorSupported: Boolean,
    val manualPostProcessingSupported: Boolean,
    val sensorOrientation: Int
) {
    val isLegacy: Boolean get() = hardwareLevel == "LEGACY"
    val isLimited: Boolean get() = hardwareLevel == "LIMITED" || isLegacy
    val hasTelephoto: Boolean get() = zoomPills.any { it.zoomRatio >= 2.0f }
    val maxExposureSeconds: Float get() = exposureTimeMaxNs / 1_000_000_000f
}

/**
 * Reads [CameraCharacteristics] into a serializable [HardwareProfile].
 *
 * Physical camera IDs are only exposed to third-party apps on a subset of devices,
 * so we always fall back to logical-camera zoom ranges and derive manageable zoom
 * pills from whatever the platform actually reports.
 */
object CameraHardwareProfiler {

    private val CANDIDATE_PILLS = listOf(0.6f, 1.0f, 2.0f, 3.0f, 5.0f)

    fun cameraIds(context: Context): List<String> {
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        return manager.cameraIdList.toList()
    }

    fun profile(context: Context, cameraId: String): HardwareProfile {
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val c = manager.getCameraCharacteristics(cameraId)

        val facing = c.get(CameraCharacteristics.LENS_FACING) ?: CameraCharacteristics.LENS_FACING_BACK
        val level = hardwareLevelName(c.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL))

        val caps = c.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: IntArray(0)
        val logicalMulti = caps.contains(CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_LOGICAL_MULTI_CAMERA)
        val rawCapable = caps.contains(CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_RAW)
        val manualSensor = caps.contains(CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR)
        val manualPost = caps.contains(CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_POST_PROCESSING)

        val physicalIds: List<String> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            c.physicalCameraIds.toList()
        } else {
            emptyList()
        }

        val zoomRange: Range<Float>? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            c.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)
        } else {
            null
        }
        val minZoom = zoomRange?.lower ?: 1.0f
        val maxZoom = zoomRange?.upper ?: maxOf(1.0f, deriveMaxZoomFromFocalLengths(c))
        val pills = buildZoomPills(minZoom, maxZoom, physicalIds, c)

        val isoRange: Range<Int>? = c.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
        val isoMin = isoRange?.lower ?: 100
        val isoMax = isoRange?.upper ?: 3200

        val expRange: Range<Long>? = c.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
        val expMin = expRange?.lower ?: 100_000L
        val expMax = expRange?.upper ?: 1_000_000_000L

        val minFocus = c.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f
        val aeRange: Range<Int>? = c.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE)
        val aeStep: Rational? = c.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP)
        val aeCompStep = aeStep?.toFloat() ?: (1f / 3f)

        val flashAvailable = c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) ?: false

        val oisModes = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION) ?: IntArray(0)
        val ois = oisModes.contains(CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON)
        val eisModes = c.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES) ?: IntArray(0)
        val eis = eisModes.contains(CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_ON)

        val jpegSize = biggestJpeg(c) ?: Size(4000, 3000)
        val sensorOrientation = c.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90

        return HardwareProfile(
            cameraId = cameraId,
            lensFacing = facing,
            hardwareLevel = level,
            logicalMultiCamera = logicalMulti,
            physicalCameraIds = physicalIds,
            zoomPills = pills,
            minZoom = minZoom,
            maxZoom = maxZoom,
            isoMin = isoMin,
            isoMax = isoMax,
            exposureTimeMinNs = expMin,
            exposureTimeMaxNs = expMax,
            minFocusDistanceDiopters = minFocus,
            aeCompMin = (aeRange?.lower ?: -2).toFloat(),
            aeCompMax = (aeRange?.upper ?: 2).toFloat(),
            aeCompStep = aeCompStep,
            flashAvailable = flashAvailable,
            oisAvailable = ois,
            eisAvailable = eis,
            rawCapable = rawCapable,
            maxJpegWidth = jpegSize.width,
            maxJpegHeight = jpegSize.height,
            manualSensorSupported = manualSensor,
            manualPostProcessingSupported = manualPost,
            sensorOrientation = sensorOrientation
        )
    }

    private fun buildZoomPills(
        min: Float,
        max: Float,
        physicalIds: List<String>,
        c: CameraCharacteristics
    ): List<ZoomPill> {
        val pills = mutableListOf<ZoomPill>()
        for (target in CANDIDATE_PILLS) {
            if (target < min - 0.01f) continue
            if (target > max + 0.01f) continue
            val value = target.coerceIn(min, max)
            val label = if (value >= 1f) "${value.toInt()}x" else "${value}x"
            pills.add(ZoomPill(label, value))
        }
        // Guarantee a 1x entry exists so the UI always has a neutral lens.
        if (pills.none { it.zoomRatio in 0.99f..1.01f }) {
            pills.add(ZoomPill("1x", 1.0f.coerceIn(min, max)))
        }
        return pills.distinctBy { it.label }.sortedBy { it.zoomRatio }
    }

    private fun deriveMaxZoomFromFocalLengths(c: CameraCharacteristics): Float {
        val focal = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS) ?: FloatArray(0)
        if (focal.isEmpty()) return 1.0f
        val base = focal.min()
        if (base <= 0f) return 1.0f
        return focal.max() / base
    }

    private fun biggestJpeg(c: CameraCharacteristics): Size? {
        val map = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) ?: return null
        val sizes = map.getOutputSizes(ImageFormat.JPEG) ?: return null
        return sizes.maxByOrNull { it.width.toLong() * it.height.toLong() }
    }

    private fun hardwareLevelName(level: Int?): String = when (level) {
        CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY -> "LEGACY"
        CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> "LIMITED"
        CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> "FULL"
        CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> "LEVEL_3"
        CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_EXTERNAL -> "EXTERNAL"
        else -> "LIMITED"
    }
}
