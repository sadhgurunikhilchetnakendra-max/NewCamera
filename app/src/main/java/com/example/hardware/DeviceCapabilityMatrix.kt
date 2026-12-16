package com.example.hardware

import android.hardware.camera2.CameraCharacteristics
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
enum class CapabilityStatus {
    VERIFIED,
    REPORTED,
    UNVERIFIED,
    UNAVAILABLE
}

@Serializable
data class CapabilityEntry<T>(
    val value: T,
    val status: CapabilityStatus,
    val note: String? = null
)

@Serializable
data class SizeSpec(
    val width: Int,
    val height: Int
) {
    val megapixels: Double
        get() = (width.toDouble() * height.toDouble()) / 1_000_000.0

    val aspectRatio: Float
        get() = if (height > 0) width.toFloat() / height.toFloat() else 1f
}

@Serializable
data class IntRangeSpec(
    val min: Int,
    val max: Int
) {
    val hasRange: Boolean get() = max > min
}

@Serializable
data class LongRangeSpec(
    val min: Long,
    val max: Long
) {
    val hasRange: Boolean get() = max > min
}

@Serializable
data class FloatRangeSpec(
    val min: Float,
    val max: Float
) {
    val hasRange: Boolean get() = max > min
}

@Serializable
data class FpsRangeSpec(
    val min: Int,
    val max: Int
)

@Serializable
data class StreamCombinationSupport(
    val combinationId: String,
    val description: String,
    val previewSize: SizeSpec?,
    val jpegSize: SizeSpec?,
    val rawSize: SizeSpec?,
    val yuvSize: SizeSpec?,
    val status: CapabilityStatus,
    val reason: String
)

@Serializable
data class LensProfile(
    val lensFacing: Int,
    val lensFacingName: String,
    val sensorOrientation: Int,
    val focalLengthsMm: CapabilityEntry<List<Float>>,
    val apertures: CapabilityEntry<List<Float>>,
    val physicalSensorWidthMm: Float?,
    val physicalSensorHeightMm: Float?,
    val activeArraySize: SizeSpec?,
    val pixelArraySize: SizeSpec?,
    val minimumFocusDistanceDiopters: CapabilityEntry<Float>,
    val hyperfocalDistanceDiopters: CapabilityEntry<Float>,
    val focusDistanceCalibration: CapabilityEntry<String>,
    val maxDigitalZoom: CapabilityEntry<Float>,
    val zoomRatioRange: CapabilityEntry<FloatRangeSpec>,
    val isLogicalMultiCamera: CapabilityEntry<Boolean>,
    val physicalCameraIds: CapabilityEntry<List<String>>
)

@Serializable
data class PhotoCapabilities(
    val manualSensor: CapabilityEntry<Boolean>,
    val manualPostProcessing: CapabilityEntry<Boolean>,
    val readSensorSettings: CapabilityEntry<Boolean>,
    val rawCapture: CapabilityEntry<Boolean>,
    val burstCapture: CapabilityEntry<Boolean>,
    val aeModeOff: CapabilityEntry<Boolean>,
    val aeModes: CapabilityEntry<List<Int>>,
    val afModes: CapabilityEntry<List<Int>>,
    val awbModes: CapabilityEntry<List<Int>>,
    val manualFocus: CapabilityEntry<Boolean>,
    val isoRange: CapabilityEntry<IntRangeSpec?>,
    val exposureTimeRangeNs: CapabilityEntry<LongRangeSpec?>,
    val maxFrameDurationNs: CapabilityEntry<Long?>,
    val exposureCompensationRange: CapabilityEntry<IntRangeSpec?>,
    val exposureCompensationStep: CapabilityEntry<Float?>,
    val flashAvailable: CapabilityEntry<Boolean>,
    val aeLockAvailable: CapabilityEntry<Boolean>,
    val awbLockAvailable: CapabilityEntry<Boolean>,
    val maxAfRegions: Int,
    val maxAeRegions: Int,
    val jpegSupported: CapabilityEntry<Boolean>,
    val yuvSupported: CapabilityEntry<Boolean>,
    val heicSupported: CapabilityEntry<Boolean>
) {
    val canUseManualExposure: Boolean
        get() = manualSensor.value &&
            aeModeOff.value &&
            isoRange.value?.hasRange == true &&
            exposureTimeRangeNs.value?.hasRange == true &&
            manualSensor.status != CapabilityStatus.UNAVAILABLE &&
            aeModeOff.status != CapabilityStatus.UNAVAILABLE
}

@Serializable
data class VideoCapabilities(
    val supportedFpsRanges: CapabilityEntry<List<FpsRangeSpec>>,
    val highSpeedVideoSupported: CapabilityEntry<Boolean>,
    val maxHighSpeedFps: CapabilityEntry<Int>,
    val maxVideoSize: CapabilityEntry<SizeSpec?>
)

@Serializable
data class ProcessingCapabilities(
    val noiseReductionModes: CapabilityEntry<List<Int>>,
    val edgeModes: CapabilityEntry<List<Int>>,
    val tonemapModes: CapabilityEntry<List<Int>>,
    val hotPixelModes: CapabilityEntry<List<Int>>,
    val shadingModes: CapabilityEntry<List<Int>>,
    val supportedExtensions: CapabilityEntry<List<String>>
)

@Serializable
data class StabilizationCapabilities(
    val opticalStabilizationModes: CapabilityEntry<List<Int>>,
    val videoStabilizationModes: CapabilityEntry<List<Int>>,
    val hasOis: CapabilityEntry<Boolean>,
    val hasEis: CapabilityEntry<Boolean>
)

@Serializable
data class StreamCapabilities(
    val maxOutputProc: Int,
    val maxOutputProcStalling: Int,
    val maxOutputRaw: Int,
    val previewSizes: List<SizeSpec>,
    val jpegSizes: List<SizeSpec>,
    val rawSizes: List<SizeSpec>,
    val yuvSizes: List<SizeSpec>,
    val heicSizes: List<SizeSpec>,
    val minJpegFrameDurationNs: Long?,
    val minRawFrameDurationNs: Long?,
    val combinations: List<StreamCombinationSupport>
)

@Serializable
data class CameraHardwareProfile(
    val cameraId: String,
    val hardwareLevel: Int,
    val hardwareLevelName: String,
    val requestCapabilities: List<String>,
    val lensProfile: LensProfile,
    val photoCapabilities: PhotoCapabilities,
    val videoCapabilities: VideoCapabilities,
    val processingCapabilities: ProcessingCapabilities,
    val stabilizationCapabilities: StabilizationCapabilities,
    val streamCapabilities: StreamCapabilities
) {
    val isBackFacing: Boolean
        get() = lensProfile.lensFacing == CameraCharacteristics.LENS_FACING_BACK

    val isFrontFacing: Boolean
        get() = lensProfile.lensFacing == CameraCharacteristics.LENS_FACING_FRONT

    val primaryFocalLengthLabel: String
        get() {
            val fl = lensProfile.focalLengthsMm.value.firstOrNull()
            val ap = lensProfile.apertures.value.firstOrNull()
            return buildString {
                if (fl != null) append(String.format("%.1fmm", fl))
                if (ap != null) {
                    if (isNotEmpty()) append(" · ")
                    append(String.format("f/%.1f", ap))
                }
                if (isEmpty()) append("Cam $cameraId")
            }
        }
}

@Serializable
data class CalibrationSummary(
    val confidenceScore: Float,
    val verifiedCount: Int,
    val reportedCount: Int,
    val unverifiedCount: Int,
    val unavailableCount: Int,
    val lastCalibratedAtMs: Long?
)

@Serializable
data class LastKnownGoodConfig(
    val cameraId: String,
    val aspectRatioName: String,
    val previewSize: SizeSpec,
    val jpegSize: SizeSpec,
    val rawSize: SizeSpec?,
    val verifiedAtMs: Long
)

@Serializable
data class DeviceCapabilityMatrix(
    val schemaVersion: Int = 1,
    val generatedAtMs: Long,
    val deviceIdentity: DeviceIdentity,
    val cameras: List<CameraHardwareProfile>,
    val primaryRearCameraId: String?,
    val primaryFrontCameraId: String?,
    val calibrationSummary: CalibrationSummary,
    val lastKnownGoodConfigs: Map<String, LastKnownGoodConfig> = emptyMap()
) {
    fun cameraById(cameraId: String?): CameraHardwareProfile? =
        cameras.firstOrNull { it.cameraId == cameraId }

    fun toPrettyJson(): String = CapabilityJson.encodeToString(this)

    companion object {
        val CapabilityJson: Json = Json {
            prettyPrint = true
            encodeDefaults = true
            ignoreUnknownKeys = true
        }

        fun fromJson(raw: String): DeviceCapabilityMatrix? =
            runCatching { CapabilityJson.decodeFromString<DeviceCapabilityMatrix>(raw) }.getOrNull()
    }
}
