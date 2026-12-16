package com.example

import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraMetadata
import androidx.test.core.app.ApplicationProvider
import com.example.ai.CoachRequestContext
import com.example.ai.CoachSource
import com.example.ai.GeminiAdvisorService
import com.example.camera.ExposureTelemetry
import com.example.camera.HistogramData
import com.example.hardware.CalibrationSummary
import com.example.hardware.CameraHardwareProfile
import com.example.hardware.CameraRequestedSettings
import com.example.hardware.CapabilityEntry
import com.example.hardware.CapabilityStatus
import com.example.hardware.DeviceCapabilityMatrix
import com.example.hardware.DeviceIdentity
import com.example.hardware.FloatRangeSpec
import com.example.hardware.FpsRangeSpec
import com.example.hardware.IntRangeSpec
import com.example.hardware.LensProfile
import com.example.hardware.LongRangeSpec
import com.example.hardware.PhotoCapabilities
import com.example.hardware.ProcessingCapabilities
import com.example.hardware.SizeSpec
import com.example.hardware.StabilizationCapabilities
import com.example.hardware.StreamCapabilities
import com.example.hardware.VideoCapabilities
import com.example.video.CinemaProfileId
import com.example.video.ResolvedVideoConfig
import com.example.video.VideoCodecOption
import com.example.video.VideoExposureController
import com.example.video.VideoExposureWarningLevel
import com.example.video.VideoProfileEngine
import com.example.video.VideoResolutionTier
import com.example.video.VideoStabilizationEngine
import com.example.video.VideoStabilizationMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Milestone3EngineTest {

    private fun testProfile(
        hasOis: Boolean = true,
        hasEis: Boolean = true
    ): CameraHardwareProfile {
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
                physicalCameraIds = CapabilityEntry(listOf("2"), CapabilityStatus.REPORTED)
            ),
            photoCapabilities = PhotoCapabilities(
                manualSensor = CapabilityEntry(true, CapabilityStatus.REPORTED),
                manualPostProcessing = CapabilityEntry(true, CapabilityStatus.REPORTED),
                readSensorSettings = CapabilityEntry(true, CapabilityStatus.REPORTED),
                rawCapture = CapabilityEntry(true, CapabilityStatus.REPORTED),
                burstCapture = CapabilityEntry(true, CapabilityStatus.REPORTED),
                aeModeOff = CapabilityEntry(true, CapabilityStatus.REPORTED),
                aeModes = CapabilityEntry(listOf(CameraMetadata.CONTROL_AE_MODE_OFF, CameraMetadata.CONTROL_AE_MODE_ON), CapabilityStatus.REPORTED),
                afModes = CapabilityEntry(listOf(CameraMetadata.CONTROL_AF_MODE_OFF, CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_VIDEO), CapabilityStatus.REPORTED),
                awbModes = CapabilityEntry(listOf(CameraMetadata.CONTROL_AWB_MODE_AUTO, CameraMetadata.CONTROL_AWB_MODE_DAYLIGHT), CapabilityStatus.REPORTED),
                manualFocus = CapabilityEntry(true, CapabilityStatus.REPORTED),
                isoRange = CapabilityEntry(IntRangeSpec(50, 3200), CapabilityStatus.REPORTED),
                exposureTimeRangeNs = CapabilityEntry(LongRangeSpec(100_000L, 1_000_000_000L), CapabilityStatus.REPORTED),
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
                supportedFpsRanges = CapabilityEntry(listOf(FpsRangeSpec(24, 24), FpsRangeSpec(30, 30), FpsRangeSpec(60, 60)), CapabilityStatus.REPORTED),
                highSpeedVideoSupported = CapabilityEntry(false, CapabilityStatus.UNAVAILABLE),
                maxHighSpeedFps = CapabilityEntry(60, CapabilityStatus.REPORTED),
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
                opticalStabilizationModes = CapabilityEntry(
                    if (hasOis) listOf(CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON) else emptyList(),
                    if (hasOis) CapabilityStatus.REPORTED else CapabilityStatus.UNAVAILABLE
                ),
                videoStabilizationModes = CapabilityEntry(
                    if (hasEis) listOf(CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_ON) else emptyList(),
                    if (hasEis) CapabilityStatus.REPORTED else CapabilityStatus.UNAVAILABLE
                ),
                hasOis = CapabilityEntry(hasOis, if (hasOis) CapabilityStatus.REPORTED else CapabilityStatus.UNAVAILABLE),
                hasEis = CapabilityEntry(hasEis, if (hasEis) CapabilityStatus.REPORTED else CapabilityStatus.UNAVAILABLE)
            ),
            streamCapabilities = StreamCapabilities(
                maxOutputProc = 3,
                maxOutputProcStalling = 1,
                maxOutputRaw = 1,
                previewSizes = listOf(SizeSpec(1920, 1080)),
                jpegSizes = listOf(SizeSpec(4032, 3024)),
                rawSizes = listOf(SizeSpec(4032, 3024)),
                yuvSizes = listOf(SizeSpec(640, 480)),
                heicSizes = emptyList(),
                minJpegFrameDurationNs = 33_333_333L,
                minRawFrameDurationNs = 33_333_333L,
                combinations = emptyList()
            )
        )
    }

    private fun testMatrix(profile: CameraHardwareProfile): DeviceCapabilityMatrix = DeviceCapabilityMatrix(
        generatedAtMs = 1L,
        deviceIdentity = DeviceIdentity(
            manufacturer = "TestOEM",
            brand = "test",
            model = "CinemaPhone",
            codename = "cine",
            product = "cine",
            hardware = "cine",
            board = "cine",
            socModel = "SoC",
            androidVersion = "15",
            apiLevel = 35,
            buildId = "TEST",
            buildDisplay = "TEST",
            buildFingerprint = "test/cine:15",
            cameraIds = listOf("0"),
            detectedAtMs = 1L
        ),
        cameras = listOf(profile),
        primaryRearCameraId = "0",
        primaryFrontCameraId = null,
        calibrationSummary = CalibrationSummary(0.95f, 10, 10, 0, 0, 1L)
    )

    @Test
    fun `all 17 cinematography profiles are defined`() {
        assertEquals(17, VideoProfileEngine.allCinemaProfiles.size)
        val expectedNames = setOf(
            "CINEMATIC_24", "NATURAL_25", "STANDARD_30", "SMOOTH_60", "SLOW_MOTION",
            "ACTION_VIDEO", "LOW_LIGHT_VIDEO", "NIGHT_CITY", "VLOG_CREATOR", "PORTRAIT_VIDEO",
            "PRODUCT_VIDEO", "FOOD_CINEMATIC", "LANDSCAPE_FILM", "DOCUMENTARY", "SOCIAL_REELS_9_16",
            "FLAT_LOG_VIDEO", "DOLLY_ZOOM"
        )
        assertEquals(expectedNames, CinemaProfileId.entries.map { it.name }.toSet())
    }

    @Test
    fun `180 degree shutter rule computes accurate targets and suggests ND filter when overexposed`() {
        assertEquals(20_833_333L, VideoExposureController.ideal180ShutterNs(24))
        assertEquals(20_000_000L, VideoExposureController.ideal180ShutterNs(25))
        assertEquals(16_666_666L, VideoExposureController.ideal180ShutterNs(30))
        assertEquals(8_333_333L, VideoExposureController.ideal180ShutterNs(60))

        val profile = testProfile()
        // At 24fps, bright daylight forces 1/1000s (1_000_000 ns) at base ISO 50 with highlight clipping -> ND suggested
        val guidance = VideoExposureController.evaluateVideoExposure(
            fps = 24,
            profile = profile,
            telemetry = ExposureTelemetry(confirmedIso = 50, confirmedExposureTimeNs = 1_000_000L),
            histogram = HistogramData(highlightClipPercent = 9f, hasData = true)
        )
        assertEquals(VideoExposureWarningLevel.OVEREXPOSED_ND_SUGGESTED, guidance.warningLevel)
        assertNotNull(guidance.ndFilterSuggestion)
        assertTrue(guidance.zebraWarningActive)
    }

    @Test
    fun `stabilization engine exposes only supported modes and reports EIS crop warning`() {
        val oisOnlyProfile = testProfile(hasOis = true, hasEis = false)
        val oisModes = VideoStabilizationEngine.detectSupportedModes(oisOnlyProfile)
        assertTrue(VideoStabilizationMode.OPTICAL in oisModes)
        assertFalse(VideoStabilizationMode.ELECTRONIC in oisModes)

        val oisStatus = VideoStabilizationEngine.evaluateStatus(VideoStabilizationMode.OPTICAL, oisOnlyProfile)
        assertNull(oisStatus.eisCropWarning)

        val eisProfile = testProfile(hasOis = false, hasEis = true)
        val eisStatus = VideoStabilizationEngine.evaluateStatus(VideoStabilizationMode.ELECTRONIC, eisProfile)
        assertEquals(VideoStabilizationMode.ELECTRONIC, eisStatus.activeMode)
        assertNotNull(eisStatus.eisCropWarning)
    }

    @Test
    fun `gemini advisor parses strict JSON and clamps out-of-range values through compatibility engine`() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val advisor = GeminiAdvisorService(context)
        val profile = testProfile()
        val matrix = testMatrix(profile)

        val rawJson = """
            {
              "headline": "Clamp high ISO and extreme shutter safely",
              "tips": [
                "Use 1/48s for 24fps motion cadence.",
                "Add an ND16 filter outdoors.",
                "Lock white balance to daylight."
              ],
              "fallback_settings": {
                "iso": 999999,
                "shutter_ns": 5000000000,
                "ev_step": 40,
                "focus_diopter": 999.0,
                "zoom_ratio": 50.0
              }
            }
        """.trimIndent()

        val ctx = CoachRequestContext(
            isVideoMode = true,
            activeVideoConfig = ResolvedVideoConfig(
                profileId = CinemaProfileId.CINEMATIC_24,
                resolutionTier = VideoResolutionTier.UHD_4K,
                videoSize = SizeSpec(3840, 2160),
                fps = 24,
                codec = VideoCodecOption.H265_HEVC,
                bitrateBps = 50_000_000,
                hdrEnabled = false,
                stabilizationMode = VideoStabilizationMode.OPTICAL,
                adaptationNotes = emptyList()
            ),
            conflictOrProblemSummary = "Overexposed at 180 degree shutter",
            currentSettings = CameraRequestedSettings(cameraId = "0"),
            telemetry = ExposureTelemetry(confirmedIso = 100, confirmedExposureTimeNs = 1_000_000L)
        )

        val parsed = advisor.parseAndClampAdvice(rawJson, matrix, profile, ctx)
        assertNotNull(parsed)
        assertEquals(CoachSource.GEMINI_FLASH, parsed!!.source)
        assertEquals(3, parsed.tips.size)
        // Clamped strictly to sensor max ISO 3200, max video frame duration (1s/24fps), max zoom 8.0x
        assertEquals(3200, parsed.validatedSettings.iso)
        assertTrue((parsed.validatedSettings.exposureTimeNs ?: 0L) <= (1_000_000_000L / 24L))
        assertEquals(8.0f, parsed.validatedSettings.zoomRatio, 0.01f)

        // Offline math fallback works cleanly without API key or internet
        val offline = advisor.buildOfflineMathematicalAdvice(matrix, profile, ctx)
        assertEquals(CoachSource.OFFLINE_MATH, offline.source)
        assertEquals(3, offline.tips.size)
        assertTrue(offline.headline.contains("24fps"))
    }
}
