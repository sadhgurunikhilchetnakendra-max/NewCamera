package com.example

import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraMetadata
import com.example.camera.ExposureController
import com.example.camera.ProPreset
import com.example.hardware.AspectRatioMode
import com.example.hardware.CalibrationSummary
import com.example.hardware.CameraCompatibilityEngine
import com.example.hardware.CameraHardwareProfile
import com.example.hardware.CameraRequestedSettings
import com.example.hardware.CapabilityEntry
import com.example.hardware.CapabilityStatus
import com.example.hardware.DeviceCapabilityMatrix
import com.example.hardware.DeviceIdentity
import com.example.hardware.FlashMode
import com.example.hardware.FloatRangeSpec
import com.example.hardware.IntRangeSpec
import com.example.hardware.LensProfile
import com.example.hardware.LongRangeSpec
import com.example.hardware.PhotoCapabilities
import com.example.hardware.ProcessingCapabilities
import com.example.hardware.SizeSpec
import com.example.hardware.StabilizationCapabilities
import com.example.hardware.StreamCapabilities
import com.example.hardware.StreamCombinationSupport
import com.example.hardware.StreamConfigurationEngine
import com.example.hardware.VideoCapabilities
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HardwareEngineTest {

    private fun sampleProfile(
        manualSupported: Boolean = true,
        rawSupported: Boolean = true
    ): CameraHardwareProfile {
        val status = if (manualSupported) CapabilityStatus.REPORTED else CapabilityStatus.UNAVAILABLE
        return CameraHardwareProfile(
            cameraId = "0",
            hardwareLevel = CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_FULL,
            hardwareLevelName = "FULL",
            requestCapabilities = listOf("MANUAL_SENSOR", "RAW"),
            lensProfile = LensProfile(
                lensFacing = CameraCharacteristics.LENS_FACING_BACK,
                lensFacingName = "REAR",
                sensorOrientation = 90,
                focalLengthsMm = CapabilityEntry(listOf(4.71f), CapabilityStatus.REPORTED),
                apertures = CapabilityEntry(listOf(1.8f), CapabilityStatus.REPORTED),
                physicalSensorWidthMm = 6.4f,
                physicalSensorHeightMm = 4.8f,
                activeArraySize = SizeSpec(4032, 3024),
                pixelArraySize = SizeSpec(4032, 3024),
                minimumFocusDistanceDiopters = CapabilityEntry(10.0f, CapabilityStatus.REPORTED),
                hyperfocalDistanceDiopters = CapabilityEntry(0.4f, CapabilityStatus.REPORTED),
                focusDistanceCalibration = CapabilityEntry("CALIBRATED", CapabilityStatus.REPORTED),
                maxDigitalZoom = CapabilityEntry(8.0f, CapabilityStatus.REPORTED),
                zoomRatioRange = CapabilityEntry(FloatRangeSpec(0.6f, 8.0f), CapabilityStatus.REPORTED),
                isLogicalMultiCamera = CapabilityEntry(true, CapabilityStatus.REPORTED),
                physicalCameraIds = CapabilityEntry(listOf("2", "3"), CapabilityStatus.REPORTED)
            ),
            photoCapabilities = PhotoCapabilities(
                manualSensor = CapabilityEntry(manualSupported, status),
                manualPostProcessing = CapabilityEntry(manualSupported, status),
                readSensorSettings = CapabilityEntry(true, CapabilityStatus.REPORTED),
                rawCapture = CapabilityEntry(rawSupported, if (rawSupported) CapabilityStatus.REPORTED else CapabilityStatus.UNAVAILABLE),
                burstCapture = CapabilityEntry(true, CapabilityStatus.REPORTED),
                aeModeOff = CapabilityEntry(manualSupported, status),
                aeModes = CapabilityEntry(listOf(CameraMetadata.CONTROL_AE_MODE_OFF, CameraMetadata.CONTROL_AE_MODE_ON), CapabilityStatus.REPORTED),
                afModes = CapabilityEntry(listOf(CameraMetadata.CONTROL_AF_MODE_OFF, CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE), CapabilityStatus.REPORTED),
                awbModes = CapabilityEntry(listOf(CameraMetadata.CONTROL_AWB_MODE_AUTO, CameraMetadata.CONTROL_AWB_MODE_DAYLIGHT), CapabilityStatus.REPORTED),
                manualFocus = CapabilityEntry(true, CapabilityStatus.REPORTED),
                isoRange = CapabilityEntry(IntRangeSpec(50, 3200), status),
                exposureTimeRangeNs = CapabilityEntry(LongRangeSpec(100_000L, 1_000_000_000L), status),
                maxFrameDurationNs = CapabilityEntry(500_000_000L, CapabilityStatus.REPORTED),
                exposureCompensationRange = CapabilityEntry(IntRangeSpec(-12, 12), CapabilityStatus.REPORTED),
                exposureCompensationStep = CapabilityEntry(0.333f, CapabilityStatus.REPORTED),
                flashAvailable = CapabilityEntry(true, CapabilityStatus.REPORTED),
                aeLockAvailable = CapabilityEntry(true, CapabilityStatus.REPORTED),
                awbLockAvailable = CapabilityEntry(true, CapabilityStatus.REPORTED),
                maxAfRegions = 1,
                maxAeRegions = 1,
                jpegSupported = CapabilityEntry(true, CapabilityStatus.REPORTED),
                yuvSupported = CapabilityEntry(true, CapabilityStatus.REPORTED),
                heicSupported = CapabilityEntry(false, CapabilityStatus.UNAVAILABLE)
            ),
            videoCapabilities = VideoCapabilities(
                supportedFpsRanges = CapabilityEntry(emptyList(), CapabilityStatus.UNAVAILABLE),
                highSpeedVideoSupported = CapabilityEntry(false, CapabilityStatus.UNAVAILABLE),
                maxHighSpeedFps = CapabilityEntry(0, CapabilityStatus.UNAVAILABLE),
                maxVideoSize = CapabilityEntry(SizeSpec(3840, 2160), CapabilityStatus.REPORTED)
            ),
            processingCapabilities = ProcessingCapabilities(
                noiseReductionModes = CapabilityEntry(emptyList(), CapabilityStatus.UNAVAILABLE),
                edgeModes = CapabilityEntry(emptyList(), CapabilityStatus.UNAVAILABLE),
                tonemapModes = CapabilityEntry(emptyList(), CapabilityStatus.UNAVAILABLE),
                hotPixelModes = CapabilityEntry(emptyList(), CapabilityStatus.UNAVAILABLE),
                shadingModes = CapabilityEntry(emptyList(), CapabilityStatus.UNAVAILABLE),
                supportedExtensions = CapabilityEntry(emptyList(), CapabilityStatus.UNAVAILABLE)
            ),
            stabilizationCapabilities = StabilizationCapabilities(
                opticalStabilizationModes = CapabilityEntry(listOf(CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON), CapabilityStatus.REPORTED),
                videoStabilizationModes = CapabilityEntry(emptyList(), CapabilityStatus.UNAVAILABLE),
                hasOis = CapabilityEntry(true, CapabilityStatus.REPORTED),
                hasEis = CapabilityEntry(false, CapabilityStatus.UNAVAILABLE)
            ),
            streamCapabilities = StreamCapabilities(
                maxOutputProc = 3,
                maxOutputProcStalling = 1,
                maxOutputRaw = 1,
                previewSizes = listOf(SizeSpec(1920, 1080), SizeSpec(1440, 1080)),
                jpegSizes = listOf(SizeSpec(4032, 3024), SizeSpec(3840, 2160)),
                rawSizes = if (rawSupported) listOf(SizeSpec(4032, 3024)) else emptyList(),
                yuvSizes = listOf(SizeSpec(1280, 960)),
                heicSizes = emptyList(),
                minJpegFrameDurationNs = 33_333_333L,
                minRawFrameDurationNs = 33_333_333L,
                combinations = listOf(
                    StreamCombinationSupport(
                        combinationId = StreamConfigurationEngine.COMBO_PREVIEW_JPEG,
                        description = "Preview + JPEG",
                        previewSize = SizeSpec(1440, 1080),
                        jpegSize = SizeSpec(4032, 3024),
                        rawSize = null,
                        yuvSize = null,
                        status = CapabilityStatus.REPORTED,
                        reason = "Guaranteed"
                    )
                )
            )
        )
    }

    @Test
    fun `compatibility engine clamps manual shutter to maxFrameDurationNs and ISO to sensor range`() {
        val engine = CameraCompatibilityEngine()
        val profile = sampleProfile(manualSupported = true, rawSupported = false)

        val report = engine.validateAgainstProfile(
            profile = profile,
            requested = CameraRequestedSettings(
                cameraId = "0",
                isManualExposure = true,
                iso = 12800,
                exposureTimeNs = 2_000_000_000L,
                zoomRatio = 20f,
                rawEnabled = true,
                flashMode = FlashMode.AUTO
            )
        )

        assertFalse(report.isFullySupported)
        assertEquals(3200, report.validatedSettings.iso)
        assertEquals(500_000_000L, report.validatedSettings.exposureTimeNs)
        assertEquals(8.0f, report.validatedSettings.zoomRatio)
        assertFalse(report.validatedSettings.rawEnabled)
    }

    @Test
    fun `stream engine falls back safely from RAW to Preview plus JPEG`() {
        val engine = StreamConfigurationEngine()
        val profile = sampleProfile(rawSupported = true)

        val rawPlan = engine.resolveSessionPlan(profile, AspectRatioMode.RATIO_4_3, 1080, 1920, requestRaw = true)
        assertNotNull(rawPlan?.rawSize)
        assertFalse(rawPlan!!.downgradedFromRaw)

        val fallbackPlan = engine.resolveSessionPlan(
            profile,
            AspectRatioMode.RATIO_4_3,
            1080,
            1920,
            requestRaw = true,
            forceNoRawFallback = true
        )
        assertEquals(null, fallbackPlan?.rawSize)
        assertTrue(fallbackPlan!!.downgradedFromRaw)
    }

    @Test
    fun `exposure controller computes reciprocal ISO and clamps to limits`() {
        val controller = ExposureController()
        val profile = sampleProfile(manualSupported = true)
        val presets = controller.evaluatePresets(profile)
        assertTrue(presets.any { it.preset == ProPreset.FREEZE_ACTION && it.supported })

        val computed = controller.computeReciprocalIsoForTargetShutter(
            targetShutterNs = 1_000_000L,
            profile = profile
        )
        assertNotNull(computed)
        assertEquals(1_000_000L, computed!!.second)
        assertTrue(computed.first in 50..3200)
    }

    @Test
    fun `capability matrix serializes and deserializes cleanly`() {
        val profile = sampleProfile()
        val matrix = DeviceCapabilityMatrix(
            generatedAtMs = 123456789L,
            deviceIdentity = DeviceIdentity(
                manufacturer = "Google",
                brand = "google",
                model = "Pixel",
                codename = "panther",
                product = "panther",
                hardware = "panther",
                board = "panther",
                socModel = "GS201",
                androidVersion = "15",
                apiLevel = 35,
                buildId = "AP3A",
                buildDisplay = "AP3A",
                buildFingerprint = "google/panther/panther:15",
                cameraIds = listOf("0"),
                detectedAtMs = 123456789L
            ),
            cameras = listOf(profile),
            primaryRearCameraId = "0",
            primaryFrontCameraId = null,
            calibrationSummary = CalibrationSummary(0.75f, 2, 10, 0, 2, 123456789L)
        )

        val json = matrix.toPrettyJson()
        val decoded = DeviceCapabilityMatrix.fromJson(json)
        assertNotNull(decoded)
        assertEquals("Pixel", decoded!!.deviceIdentity.model)
        assertEquals("FULL", decoded.cameras.first().hardwareLevelName)
    }
}
