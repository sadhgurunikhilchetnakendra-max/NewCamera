package com.example.hardware

import android.content.Context
import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraExtensionCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.os.Build

class CameraHardwareProfiler(
    private val context: Context,
    private val streamEngine: StreamConfigurationEngine = StreamConfigurationEngine()
) {
    fun buildDeviceCapabilityMatrix(): DeviceCapabilityMatrix {
        val identity = DeviceIdentityDetector.detect(context)
        val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
        val profiles = mutableListOf<CameraHardwareProfile>()

        if (cameraManager != null) {
            for (cameraId in identity.cameraIds) {
                runCatching {
                    val characteristics = cameraManager.getCameraCharacteristics(cameraId)
                    profiles += profileCamera(cameraManager, cameraId, characteristics)
                }
            }
        }

        val primaryRear = profiles
            .filter { it.isBackFacing }
            .sortedByDescending { rankHardwareLevel(it.hardwareLevel) }
            .firstOrNull()?.cameraId
            ?: profiles.firstOrNull()?.cameraId

        val primaryFront = profiles
            .filter { it.isFrontFacing }
            .sortedByDescending { rankHardwareLevel(it.hardwareLevel) }
            .firstOrNull()?.cameraId

        val summary = computeSummary(profiles, lastCalibratedAtMs = null)

        return DeviceCapabilityMatrix(
            generatedAtMs = System.currentTimeMillis(),
            deviceIdentity = identity,
            cameras = profiles,
            primaryRearCameraId = primaryRear,
            primaryFrontCameraId = primaryFront,
            calibrationSummary = summary
        )
    }

    private fun profileCamera(
        cameraManager: CameraManager,
        cameraId: String,
        c: CameraCharacteristics
    ): CameraHardwareProfile {
        val hwLevel = c.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)
            ?: CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY
        val hwLevelName = hardwareLevelName(hwLevel)

        val capsInt = c.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)?.toSet().orEmpty()
        val capNames = capsInt.map { capabilityName(it) }.sorted()

        val lensProfile = buildLensProfile(cameraId, c, capsInt)
        val photoCaps = buildPhotoCapabilities(c, capsInt)
        val videoCaps = buildVideoCapabilities(c, capsInt)
        val processingCaps = buildProcessingCapabilities(cameraManager, cameraId, c)
        val stabilizationCaps = buildStabilizationCapabilities(c)
        val streamCaps = streamEngine.inspectStreamCapabilities(c, hwLevel, photoCaps.rawCapture.value)

        return CameraHardwareProfile(
            cameraId = cameraId,
            hardwareLevel = hwLevel,
            hardwareLevelName = hwLevelName,
            requestCapabilities = capNames,
            lensProfile = lensProfile,
            photoCapabilities = photoCaps,
            videoCapabilities = videoCaps,
            processingCapabilities = processingCaps,
            stabilizationCapabilities = stabilizationCaps,
            streamCapabilities = streamCaps
        )
    }

    private fun buildLensProfile(
        cameraId: String,
        c: CameraCharacteristics,
        capsInt: Set<Int>
    ): LensProfile {
        val facing = c.get(CameraCharacteristics.LENS_FACING) ?: CameraCharacteristics.LENS_FACING_BACK
        val orientation = c.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
        val focalLengths = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.toList().orEmpty()
        val apertures = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES)?.toList().orEmpty()
        val physicalSize = c.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
        val activeRect = c.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)
        val pixelSize = c.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE)

        val minFocus = c.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f
        val hyperfocal = c.get(CameraCharacteristics.LENS_INFO_HYPERFOCAL_DISTANCE) ?: 0f
        val focusCalibration = c.get(CameraCharacteristics.LENS_INFO_FOCUS_DISTANCE_CALIBRATION)
        val focusCalibrationName = when (focusCalibration) {
            CameraMetadata.LENS_INFO_FOCUS_DISTANCE_CALIBRATION_CALIBRATED -> "CALIBRATED"
            CameraMetadata.LENS_INFO_FOCUS_DISTANCE_CALIBRATION_APPROXIMATE -> "APPROXIMATE"
            CameraMetadata.LENS_INFO_FOCUS_DISTANCE_CALIBRATION_UNCALIBRATED -> "UNCALIBRATED"
            else -> "UNKNOWN"
        }

        val maxDigitalZoom = (c.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) ?: 1f)
            .coerceAtLeast(1f)

        val zoomRangeEntry = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val zr = c.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)
            if (zr != null && zr.upper >= zr.lower) {
                CapabilityEntry(
                    value = FloatRangeSpec(zr.lower, zr.upper),
                    status = CapabilityStatus.REPORTED
                )
            } else {
                CapabilityEntry(
                    value = FloatRangeSpec(1f, maxDigitalZoom),
                    status = if (maxDigitalZoom > 1f) CapabilityStatus.REPORTED else CapabilityStatus.UNAVAILABLE,
                    note = "Fallback to SCALER_AVAILABLE_MAX_DIGITAL_ZOOM"
                )
            }
        } else {
            CapabilityEntry(
                value = FloatRangeSpec(1f, maxDigitalZoom),
                status = if (maxDigitalZoom > 1f) CapabilityStatus.REPORTED else CapabilityStatus.UNAVAILABLE,
                note = "Crop-region zoom on API ${Build.VERSION.SDK_INT}"
            )
        }

        val isLogicalMulti = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            capsInt.contains(CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_LOGICAL_MULTI_CAMERA)
        } else {
            false
        }

        val physicalIdsEntry = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching {
                val ids = c.physicalCameraIds.toList().sorted()
                if (ids.isNotEmpty()) {
                    CapabilityEntry(ids, CapabilityStatus.REPORTED)
                } else if (isLogicalMulti) {
                    CapabilityEntry(
                        emptyList<String>(),
                        CapabilityStatus.UNVERIFIED,
                        note = "Logical camera $cameraId did not expose physical IDs (OEM hidden)"
                    )
                } else {
                    CapabilityEntry(emptyList<String>(), CapabilityStatus.UNAVAILABLE)
                }
            }.getOrElse { ex ->
                CapabilityEntry(
                    emptyList<String>(),
                    CapabilityStatus.UNVERIFIED,
                    note = "Physical IDs inaccessible: ${ex.javaClass.simpleName}"
                )
            }
        } else {
            CapabilityEntry(emptyList<String>(), CapabilityStatus.UNAVAILABLE, note = "Requires API 28+")
        }

        return LensProfile(
            lensFacing = facing,
            lensFacingName = when (facing) {
                CameraCharacteristics.LENS_FACING_BACK -> "REAR"
                CameraCharacteristics.LENS_FACING_FRONT -> "FRONT"
                CameraCharacteristics.LENS_FACING_EXTERNAL -> "EXTERNAL"
                else -> "UNKNOWN"
            },
            sensorOrientation = orientation,
            focalLengthsMm = CapabilityEntry(
                focalLengths,
                if (focalLengths.isNotEmpty()) CapabilityStatus.REPORTED else CapabilityStatus.UNAVAILABLE
            ),
            apertures = CapabilityEntry(
                apertures,
                if (apertures.isNotEmpty()) CapabilityStatus.REPORTED else CapabilityStatus.UNAVAILABLE
            ),
            physicalSensorWidthMm = physicalSize?.width,
            physicalSensorHeightMm = physicalSize?.height,
            activeArraySize = activeRect?.let { SizeSpec(it.width(), it.height()) },
            pixelArraySize = pixelSize?.let { SizeSpec(it.width, it.height) },
            minimumFocusDistanceDiopters = CapabilityEntry(
                minFocus,
                if (minFocus > 0f) CapabilityStatus.REPORTED else CapabilityStatus.UNAVAILABLE,
                note = if (minFocus <= 0f) "Fixed-focus lens" else null
            ),
            hyperfocalDistanceDiopters = CapabilityEntry(
                hyperfocal,
                if (hyperfocal > 0f) CapabilityStatus.REPORTED else CapabilityStatus.UNAVAILABLE
            ),
            focusDistanceCalibration = CapabilityEntry(
                focusCalibrationName,
                if (focusCalibration != null) CapabilityStatus.REPORTED else CapabilityStatus.UNAVAILABLE
            ),
            maxDigitalZoom = CapabilityEntry(
                maxDigitalZoom,
                if (maxDigitalZoom > 1f) CapabilityStatus.REPORTED else CapabilityStatus.UNAVAILABLE
            ),
            zoomRatioRange = zoomRangeEntry,
            isLogicalMultiCamera = CapabilityEntry(
                isLogicalMulti,
                if (isLogicalMulti) CapabilityStatus.REPORTED else CapabilityStatus.UNAVAILABLE
            ),
            physicalCameraIds = physicalIdsEntry
        )
    }

    private fun buildPhotoCapabilities(
        c: CameraCharacteristics,
        capsInt: Set<Int>
    ): PhotoCapabilities {
        val manualSensor = capsInt.contains(CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR)
        val manualPost = capsInt.contains(CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_POST_PROCESSING)
        val readSensor = capsInt.contains(CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_READ_SENSOR_SETTINGS)
        val rawCap = capsInt.contains(CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_RAW)
        val burstCap = capsInt.contains(CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_BURST_CAPTURE)

        val aeModes = c.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_MODES)?.toList().orEmpty()
        val afModes = c.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES)?.toList().orEmpty()
        val awbModes = c.get(CameraCharacteristics.CONTROL_AWB_AVAILABLE_MODES)?.toList().orEmpty()

        val aeModeOff = aeModes.contains(CameraMetadata.CONTROL_AE_MODE_OFF)
        val minFocus = c.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f
        val manualFocus = afModes.contains(CameraMetadata.CONTROL_AF_MODE_OFF) && minFocus > 0f

        val isoRangeRaw = c.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
        val isoRange = isoRangeRaw?.let { IntRangeSpec(it.lower, it.upper) }

        val expRangeRaw = c.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
        val expRange = expRangeRaw?.let { LongRangeSpec(it.lower, it.upper) }

        val maxFrameDuration = c.get(CameraCharacteristics.SENSOR_INFO_MAX_FRAME_DURATION)

        val evRangeRaw = c.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE)
        val evRange = evRangeRaw?.let { IntRangeSpec(it.lower, it.upper) }
        val evStep = c.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP)?.toFloat()

        val flashAvailable = c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        val aeLock = c.get(CameraCharacteristics.CONTROL_AE_LOCK_AVAILABLE) == true
        val awbLock = c.get(CameraCharacteristics.CONTROL_AWB_LOCK_AVAILABLE) == true

        val maxAfRegions = c.get(CameraCharacteristics.CONTROL_MAX_REGIONS_AF) ?: 0
        val maxAeRegions = c.get(CameraCharacteristics.CONTROL_MAX_REGIONS_AE) ?: 0

        val map = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val jpegSupported = map?.isOutputSupportedFor(ImageFormat.JPEG) == true
        val yuvSupported = map?.isOutputSupportedFor(ImageFormat.YUV_420_888) == true
        val rawOutputSupported = rawCap && map?.isOutputSupportedFor(ImageFormat.RAW_SENSOR) == true
        val heicSupported = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            map?.isOutputSupportedFor(ImageFormat.HEIC) == true
        } else {
            false
        }

        return PhotoCapabilities(
            manualSensor = boolEntry(manualSensor),
            manualPostProcessing = boolEntry(manualPost),
            readSensorSettings = boolEntry(readSensor),
            rawCapture = boolEntry(rawOutputSupported),
            burstCapture = boolEntry(burstCap),
            aeModeOff = boolEntry(aeModeOff),
            aeModes = listEntry(aeModes),
            afModes = listEntry(afModes),
            awbModes = listEntry(awbModes),
            manualFocus = boolEntry(manualFocus),
            isoRange = CapabilityEntry(
                isoRange,
                if (isoRange?.hasRange == true) CapabilityStatus.REPORTED else CapabilityStatus.UNAVAILABLE
            ),
            exposureTimeRangeNs = CapabilityEntry(
                expRange,
                if (expRange?.hasRange == true) CapabilityStatus.REPORTED else CapabilityStatus.UNAVAILABLE
            ),
            maxFrameDurationNs = CapabilityEntry(
                maxFrameDuration,
                if (maxFrameDuration != null && maxFrameDuration > 0L) CapabilityStatus.REPORTED else CapabilityStatus.UNAVAILABLE
            ),
            exposureCompensationRange = CapabilityEntry(
                evRange,
                if (evRange?.hasRange == true) CapabilityStatus.REPORTED else CapabilityStatus.UNAVAILABLE
            ),
            exposureCompensationStep = CapabilityEntry(
                evStep,
                if (evStep != null && evStep > 0f) CapabilityStatus.REPORTED else CapabilityStatus.UNAVAILABLE
            ),
            flashAvailable = boolEntry(flashAvailable),
            aeLockAvailable = boolEntry(aeLock),
            awbLockAvailable = boolEntry(awbLock),
            maxAfRegions = maxAfRegions,
            maxAeRegions = maxAeRegions,
            jpegSupported = boolEntry(jpegSupported),
            yuvSupported = boolEntry(yuvSupported),
            heicSupported = boolEntry(heicSupported)
        )
    }

    private fun buildVideoCapabilities(
        c: CameraCharacteristics,
        capsInt: Set<Int>
    ): VideoCapabilities {
        val fpsRanges = c.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
            ?.map { FpsRangeSpec(it.lower, it.upper) }
            ?.sortedWith(compareBy<FpsRangeSpec> { it.max }.thenBy { it.min })
            .orEmpty()

        val highSpeed = capsInt.contains(CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_CONSTRAINED_HIGH_SPEED_VIDEO)
        val map = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val maxHighSpeedFps = if (highSpeed && map != null) {
            runCatching {
                map.highSpeedVideoFpsRanges.maxOfOrNull { it.upper } ?: 0
            }.getOrDefault(0)
        } else {
            0
        }

        val maxVideoSize = map?.getOutputSizes(SurfaceTexture::class.java)
            ?.maxByOrNull { it.width.toLong() * it.height.toLong() }
            ?.let { SizeSpec(it.width, it.height) }

        return VideoCapabilities(
            supportedFpsRanges = listEntry(fpsRanges),
            highSpeedVideoSupported = boolEntry(highSpeed),
            maxHighSpeedFps = CapabilityEntry(
                maxHighSpeedFps,
                if (maxHighSpeedFps > 0) CapabilityStatus.REPORTED else CapabilityStatus.UNAVAILABLE
            ),
            maxVideoSize = CapabilityEntry(
                maxVideoSize,
                if (maxVideoSize != null) CapabilityStatus.REPORTED else CapabilityStatus.UNAVAILABLE
            )
        )
    }

    private fun buildProcessingCapabilities(
        cameraManager: CameraManager,
        cameraId: String,
        c: CameraCharacteristics
    ): ProcessingCapabilities {
        val nrModes = c.get(CameraCharacteristics.NOISE_REDUCTION_AVAILABLE_NOISE_REDUCTION_MODES)?.toList().orEmpty()
        val edgeModes = c.get(CameraCharacteristics.EDGE_AVAILABLE_EDGE_MODES)?.toList().orEmpty()
        val tonemapModes = c.get(CameraCharacteristics.TONEMAP_AVAILABLE_TONE_MAP_MODES)?.toList().orEmpty()
        val hotPixelModes = c.get(CameraCharacteristics.HOT_PIXEL_AVAILABLE_HOT_PIXEL_MODES)?.toList().orEmpty()
        val shadingModes = c.get(CameraCharacteristics.SHADING_AVAILABLE_MODES)?.toList().orEmpty()

        val extensions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                val extChars = cameraManager.getCameraExtensionCharacteristics(cameraId)
                extChars.supportedExtensions.map { extensionName(it) }.sorted()
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }

        return ProcessingCapabilities(
            noiseReductionModes = listEntry(nrModes),
            edgeModes = listEntry(edgeModes),
            tonemapModes = listEntry(tonemapModes),
            hotPixelModes = listEntry(hotPixelModes),
            shadingModes = listEntry(shadingModes),
            supportedExtensions = CapabilityEntry(
                extensions,
                if (extensions.isNotEmpty()) CapabilityStatus.REPORTED else CapabilityStatus.UNAVAILABLE
            )
        )
    }

    private fun buildStabilizationCapabilities(c: CameraCharacteristics): StabilizationCapabilities {
        val oisModes = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION)?.toList().orEmpty()
        val eisModes = c.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES)?.toList().orEmpty()

        val hasOis = oisModes.contains(CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON)
        val hasEis = eisModes.any { it != CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_OFF }

        return StabilizationCapabilities(
            opticalStabilizationModes = listEntry(oisModes),
            videoStabilizationModes = listEntry(eisModes),
            hasOis = boolEntry(hasOis),
            hasEis = boolEntry(hasEis)
        )
    }

    private fun boolEntry(available: Boolean): CapabilityEntry<Boolean> = CapabilityEntry(
        value = available,
        status = if (available) CapabilityStatus.REPORTED else CapabilityStatus.UNAVAILABLE
    )

    private fun <T> listEntry(values: List<T>): CapabilityEntry<List<T>> = CapabilityEntry(
        value = values,
        status = if (values.isNotEmpty()) CapabilityStatus.REPORTED else CapabilityStatus.UNAVAILABLE
    )

    private fun rankHardwareLevel(level: Int): Int = when (level) {
        CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> 4
        CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> 3
        CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> 2
        CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_EXTERNAL -> 1
        else -> 0
    }

    companion object {
        fun hardwareLevelName(level: Int): String = when (level) {
            CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY -> "LEGACY"
            CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> "LIMITED"
            CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> "FULL"
            CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> "LEVEL_3"
            CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_EXTERNAL -> "EXTERNAL"
            else -> "UNKNOWN($level)"
        }

        fun capabilityName(cap: Int): String = when (cap) {
            CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_BACKWARD_COMPATIBLE -> "BACKWARD_COMPATIBLE"
            CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR -> "MANUAL_SENSOR"
            CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_POST_PROCESSING -> "MANUAL_POST_PROCESSING"
            CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_RAW -> "RAW"
            CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_PRIVATE_REPROCESSING -> "PRIVATE_REPROCESSING"
            CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_READ_SENSOR_SETTINGS -> "READ_SENSOR_SETTINGS"
            CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_BURST_CAPTURE -> "BURST_CAPTURE"
            CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_YUV_REPROCESSING -> "YUV_REPROCESSING"
            CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_DEPTH_OUTPUT -> "DEPTH_OUTPUT"
            CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_CONSTRAINED_HIGH_SPEED_VIDEO -> "CONSTRAINED_HIGH_SPEED_VIDEO"
            CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MOTION_TRACKING -> "MOTION_TRACKING"
            CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_LOGICAL_MULTI_CAMERA -> "LOGICAL_MULTI_CAMERA"
            CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MONOCHROME -> "MONOCHROME"
            else -> "CAP_$cap"
        }

        private fun extensionName(ext: Int): String = when (ext) {
            CameraExtensionCharacteristics.EXTENSION_AUTOMATIC -> "AUTO"
            CameraExtensionCharacteristics.EXTENSION_BEAUTY -> "FACE_RETOUCH"
            CameraExtensionCharacteristics.EXTENSION_BOKEH -> "BOKEH"
            CameraExtensionCharacteristics.EXTENSION_HDR -> "HDR"
            CameraExtensionCharacteristics.EXTENSION_NIGHT -> "NIGHT"
            else -> "EXT_$ext"
        }

        fun computeSummary(
            cameras: List<CameraHardwareProfile>,
            lastCalibratedAtMs: Long?
        ): CalibrationSummary {
            val statuses = mutableListOf<CapabilityStatus>()
            cameras.forEach { cam ->
                statuses += cam.lensProfile.focalLengthsMm.status
                statuses += cam.lensProfile.apertures.status
                statuses += cam.lensProfile.minimumFocusDistanceDiopters.status
                statuses += cam.lensProfile.zoomRatioRange.status
                statuses += cam.lensProfile.isLogicalMultiCamera.status
                statuses += cam.photoCapabilities.manualSensor.status
                statuses += cam.photoCapabilities.manualPostProcessing.status
                statuses += cam.photoCapabilities.rawCapture.status
                statuses += cam.photoCapabilities.aeModeOff.status
                statuses += cam.photoCapabilities.manualFocus.status
                statuses += cam.photoCapabilities.isoRange.status
                statuses += cam.photoCapabilities.exposureTimeRangeNs.status
                statuses += cam.photoCapabilities.exposureCompensationRange.status
                statuses += cam.photoCapabilities.flashAvailable.status
                statuses += cam.photoCapabilities.aeLockAvailable.status
                statuses += cam.photoCapabilities.awbLockAvailable.status
                statuses += cam.stabilizationCapabilities.hasOis.status
                statuses += cam.stabilizationCapabilities.hasEis.status
                statuses += cam.streamCapabilities.combinations.map { it.status }
            }

            val verified = statuses.count { it == CapabilityStatus.VERIFIED }
            val reported = statuses.count { it == CapabilityStatus.REPORTED }
            val unverified = statuses.count { it == CapabilityStatus.UNVERIFIED }
            val unavailable = statuses.count { it == CapabilityStatus.UNAVAILABLE }
            val testable = (verified + reported + unverified).coerceAtLeast(1)
            val confidence = ((verified * 1.0f + reported * 0.55f) / testable.toFloat()).coerceIn(0f, 1f)

            return CalibrationSummary(
                confidenceScore = confidence,
                verifiedCount = verified,
                reportedCount = reported,
                unverifiedCount = unverified,
                unavailableCount = unavailable,
                lastCalibratedAtMs = lastCalibratedAtMs
            )
        }
    }
}
