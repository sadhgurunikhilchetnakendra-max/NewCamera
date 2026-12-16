package com.example

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraMetadata
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import com.example.ai.CoachFallbackSettingsDto
import com.example.ai.CoachRequestContext
import com.example.ai.CoachSource
import com.example.ai.GeminiAdvisorService
import com.example.camera.ExposureController
import com.example.camera.ExposureTelemetry
import com.example.camera.HistogramData
import com.example.camera.ProPreset
import com.example.camera.ShotModifier
import com.example.camera.ShotPresetEngine
import com.example.hardware.AspectRatioMode
import com.example.hardware.CalibrationSummary
import com.example.hardware.CameraCompatibilityEngine
import com.example.hardware.CameraHardwareProfile
import com.example.hardware.CameraHardwareProfiler
import com.example.hardware.CameraRequestedSettings
import com.example.hardware.CapabilityEntry
import com.example.hardware.CapabilityStatus
import com.example.hardware.DeviceCapabilityMatrix
import com.example.hardware.DeviceIdentity
import com.example.hardware.FlashMode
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
import com.example.hardware.StreamCombinationSupport
import com.example.hardware.StreamConfigurationEngine
import com.example.hardware.VideoCapabilities
import com.example.util.CameraPermissionState
import com.example.util.MediaStoreRepository
import com.example.util.PermissionManager
import com.example.video.AudioRecordingController
import com.example.video.CinemaProfileId
import com.example.video.ResolvedVideoConfig
import com.example.video.VideoAudioSource
import com.example.video.VideoCodecOption
import com.example.video.VideoExposureController
import com.example.video.VideoExposureWarningLevel
import com.example.video.VideoFormatSupport
import com.example.video.VideoHardwareCapabilities
import com.example.video.VideoProfileEngine
import com.example.video.VideoResolutionTier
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
class Milestone4ComprehensiveUnitTest {

    private fun buildProfile(
        cameraId: String = "0",
        hardwareLevel: Int = CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_FULL,
        manualSupported: Boolean = true,
        rawSupported: Boolean = true,
        flashAvailable: Boolean = true,
        isoMin: Int = 100,
        isoMax: Int = 6400,
        expMinNs: Long = 100_000L,
        expMaxNs: Long = 1_000_000_000L,
        maxFrameNs: Long = 500_000_000L,
        zoomMin: Float = 0.6f,
        zoomMax: Float = 8.0f,
        hasOis: Boolean = true,
        hasEis: Boolean = true,
        previewSizes: List<SizeSpec> = listOf(SizeSpec(1920, 1080), SizeSpec(1440, 1080), SizeSpec(1280, 720)),
        jpegSizes: List<SizeSpec> = listOf(SizeSpec(4032, 3024), SizeSpec(3840, 2160), SizeSpec(1920, 1080)),
        yuvSizes: List<SizeSpec> = listOf(SizeSpec(1280, 960), SizeSpec(640, 480), SizeSpec(320, 240))
    ): CameraHardwareProfile {
        val mStatus = if (manualSupported) CapabilityStatus.REPORTED else CapabilityStatus.UNAVAILABLE
        val rawStatus = if (rawSupported) CapabilityStatus.REPORTED else CapabilityStatus.UNAVAILABLE
        val yuvComboStatus = if (yuvSizes.isNotEmpty()) CapabilityStatus.REPORTED else CapabilityStatus.UNAVAILABLE
        return CameraHardwareProfile(
            cameraId = cameraId,
            hardwareLevel = hardwareLevel,
            hardwareLevelName = CameraHardwareProfiler.hardwareLevelName(hardwareLevel),
            requestCapabilities = buildList {
                add("BACKWARD_COMPATIBLE")
                if (manualSupported) add("MANUAL_SENSOR")
                if (rawSupported) add("RAW")
            },
            lensProfile = LensProfile(
                lensFacing = if (cameraId == "1") CameraCharacteristics.LENS_FACING_FRONT else CameraCharacteristics.LENS_FACING_BACK,
                lensFacingName = if (cameraId == "1") "FRONT" else "REAR",
                sensorOrientation = if (cameraId == "1") 270 else 90,
                focalLengthsMm = CapabilityEntry(listOf(4.71f), CapabilityStatus.REPORTED),
                apertures = CapabilityEntry(listOf(1.8f), CapabilityStatus.REPORTED),
                physicalSensorWidthMm = 6.4f,
                physicalSensorHeightMm = 4.8f,
                activeArraySize = SizeSpec(4032, 3024),
                pixelArraySize = SizeSpec(4032, 3024),
                minimumFocusDistanceDiopters = CapabilityEntry(10.0f, CapabilityStatus.REPORTED),
                hyperfocalDistanceDiopters = CapabilityEntry(0.4f, CapabilityStatus.REPORTED),
                focusDistanceCalibration = CapabilityEntry("CALIBRATED", CapabilityStatus.REPORTED),
                maxDigitalZoom = CapabilityEntry(zoomMax, CapabilityStatus.REPORTED),
                zoomRatioRange = CapabilityEntry(FloatRangeSpec(zoomMin, zoomMax), CapabilityStatus.REPORTED),
                isLogicalMultiCamera = CapabilityEntry(true, CapabilityStatus.REPORTED),
                physicalCameraIds = CapabilityEntry(listOf("2", "3"), CapabilityStatus.REPORTED)
            ),
            photoCapabilities = PhotoCapabilities(
                manualSensor = CapabilityEntry(manualSupported, mStatus),
                manualPostProcessing = CapabilityEntry(manualSupported, mStatus),
                readSensorSettings = CapabilityEntry(true, CapabilityStatus.REPORTED),
                rawCapture = CapabilityEntry(rawSupported, rawStatus),
                burstCapture = CapabilityEntry(true, CapabilityStatus.REPORTED),
                aeModeOff = CapabilityEntry(manualSupported, mStatus),
                aeModes = CapabilityEntry(
                    if (manualSupported) listOf(
                        CameraMetadata.CONTROL_AE_MODE_OFF,
                        CameraMetadata.CONTROL_AE_MODE_ON,
                        CameraMetadata.CONTROL_AE_MODE_ON_AUTO_FLASH,
                        CameraMetadata.CONTROL_AE_MODE_ON_ALWAYS_FLASH
                    ) else listOf(CameraMetadata.CONTROL_AE_MODE_ON),
                    CapabilityStatus.REPORTED
                ),
                afModes = CapabilityEntry(
                    listOf(
                        CameraMetadata.CONTROL_AF_MODE_OFF,
                        CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE,
                        CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_VIDEO
                    ),
                    CapabilityStatus.REPORTED
                ),
                awbModes = CapabilityEntry(
                    listOf(
                        CameraMetadata.CONTROL_AWB_MODE_AUTO,
                        CameraMetadata.CONTROL_AWB_MODE_DAYLIGHT,
                        CameraMetadata.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT
                    ),
                    CapabilityStatus.REPORTED
                ),
                manualFocus = CapabilityEntry(manualSupported, mStatus),
                isoRange = CapabilityEntry(IntRangeSpec(isoMin, isoMax), mStatus),
                exposureTimeRangeNs = CapabilityEntry(LongRangeSpec(expMinNs, expMaxNs), mStatus),
                maxFrameDurationNs = CapabilityEntry(maxFrameNs, CapabilityStatus.REPORTED),
                exposureCompensationRange = CapabilityEntry(IntRangeSpec(-12, 12), CapabilityStatus.REPORTED),
                exposureCompensationStep = CapabilityEntry(0.333f, CapabilityStatus.REPORTED),
                flashAvailable = CapabilityEntry(flashAvailable, if (flashAvailable) CapabilityStatus.REPORTED else CapabilityStatus.UNAVAILABLE),
                aeLockAvailable = CapabilityEntry(true, CapabilityStatus.REPORTED),
                awbLockAvailable = CapabilityEntry(true, CapabilityStatus.REPORTED),
                maxAfRegions = 1,
                maxAeRegions = 1,
                jpegSupported = CapabilityEntry(jpegSizes.isNotEmpty(), CapabilityStatus.REPORTED),
                yuvSupported = CapabilityEntry(yuvSizes.isNotEmpty(), yuvComboStatus),
                heicSupported = CapabilityEntry(false, CapabilityStatus.UNAVAILABLE)
            ),
            videoCapabilities = VideoCapabilities(
                supportedFpsRanges = CapabilityEntry(
                    listOf(FpsRangeSpec(24, 24), FpsRangeSpec(25, 25), FpsRangeSpec(30, 30), FpsRangeSpec(60, 60)),
                    CapabilityStatus.REPORTED
                ),
                highSpeedVideoSupported = CapabilityEntry(false, CapabilityStatus.UNAVAILABLE),
                maxHighSpeedFps = CapabilityEntry(60, CapabilityStatus.REPORTED),
                maxVideoSize = CapabilityEntry(SizeSpec(3840, 2160), CapabilityStatus.REPORTED)
            ),
            processingCapabilities = ProcessingCapabilities(
                noiseReductionModes = CapabilityEntry(listOf(CameraMetadata.NOISE_REDUCTION_MODE_HIGH_QUALITY), CapabilityStatus.REPORTED),
                edgeModes = CapabilityEntry(listOf(CameraMetadata.EDGE_MODE_HIGH_QUALITY), CapabilityStatus.REPORTED),
                tonemapModes = CapabilityEntry(listOf(CameraMetadata.TONEMAP_MODE_HIGH_QUALITY), CapabilityStatus.REPORTED),
                hotPixelModes = CapabilityEntry(emptyList(), CapabilityStatus.UNAVAILABLE),
                shadingModes = CapabilityEntry(emptyList(), CapabilityStatus.UNAVAILABLE),
                supportedExtensions = CapabilityEntry(listOf("HDR", "NIGHT", "BOKEH"), CapabilityStatus.REPORTED)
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
                maxOutputRaw = if (rawSupported) 1 else 0,
                previewSizes = previewSizes,
                jpegSizes = jpegSizes,
                rawSizes = if (rawSupported) listOf(SizeSpec(4032, 3024)) else emptyList(),
                yuvSizes = yuvSizes,
                heicSizes = emptyList(),
                minJpegFrameDurationNs = 33_333_333L,
                minRawFrameDurationNs = 33_333_333L,
                combinations = listOf(
                    StreamCombinationSupport(
                        combinationId = StreamConfigurationEngine.COMBO_PREVIEW_JPEG,
                        description = "Preview + JPEG",
                        previewSize = previewSizes.firstOrNull(),
                        jpegSize = jpegSizes.firstOrNull(),
                        rawSize = null,
                        yuvSize = null,
                        status = CapabilityStatus.REPORTED,
                        reason = "Guaranteed baseline"
                    ),
                    StreamCombinationSupport(
                        combinationId = StreamConfigurationEngine.COMBO_PREVIEW_JPEG_RAW,
                        description = "Preview + JPEG + RAW",
                        previewSize = previewSizes.firstOrNull(),
                        jpegSize = jpegSizes.firstOrNull(),
                        rawSize = if (rawSupported) SizeSpec(4032, 3024) else null,
                        yuvSize = null,
                        status = rawStatus,
                        reason = if (rawSupported) "Supported" else "Unavailable"
                    ),
                    StreamCombinationSupport(
                        combinationId = StreamConfigurationEngine.COMBO_PREVIEW_YUV_JPEG,
                        description = "Preview + YUV + JPEG",
                        previewSize = previewSizes.firstOrNull(),
                        jpegSize = jpegSizes.firstOrNull(),
                        rawSize = null,
                        yuvSize = yuvSizes.firstOrNull(),
                        status = yuvComboStatus,
                        reason = "Analysis stream"
                    )
                )
            )
        )
    }

    private fun buildMatrix(vararg profiles: CameraHardwareProfile): DeviceCapabilityMatrix {
        val list = profiles.toList()
        return DeviceCapabilityMatrix(
            generatedAtMs = 1_700_000_000_000L,
            deviceIdentity = DeviceIdentity(
                manufacturer = "Google",
                brand = "google",
                model = "Pixel 9 Pro",
                codename = "caiman",
                product = "caiman",
                hardware = "caiman",
                board = "caiman",
                socModel = "Tensor G4",
                androidVersion = "15",
                apiLevel = 35,
                buildId = "AP3A.241005.015",
                buildDisplay = "AP3A.241005.015",
                buildFingerprint = "google/caiman/caiman:15/AP3A/1:user/release-keys",
                cameraIds = list.map { it.cameraId },
                detectedAtMs = 1_700_000_000_000L
            ),
            cameras = list,
            primaryRearCameraId = list.firstOrNull { it.isBackFacing }?.cameraId,
            primaryFrontCameraId = list.firstOrNull { it.isFrontFacing }?.cameraId,
            calibrationSummary = CameraHardwareProfiler.computeSummary(list, lastCalibratedAtMs = 1_700_000_000_500L)
        )
    }

    // -------------------------------------------------------------------------
    // 1. Hardware Profile Parsing & DeviceCapabilityMatrix JSON Serialization
    // -------------------------------------------------------------------------

    @Test
    fun `hardware profiler names, summary confidence, and matrix JSON round-trip are lossless`() {
        assertEquals("LEGACY", CameraHardwareProfiler.hardwareLevelName(CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY))
        assertEquals("LIMITED", CameraHardwareProfiler.hardwareLevelName(CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED))
        assertEquals("FULL", CameraHardwareProfiler.hardwareLevelName(CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_FULL))
        assertEquals("LEVEL_3", CameraHardwareProfiler.hardwareLevelName(CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_3))
        assertEquals("MANUAL_SENSOR", CameraHardwareProfiler.capabilityName(CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR))
        assertEquals("RAW", CameraHardwareProfiler.capabilityName(CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_RAW))

        val rear = buildProfile(cameraId = "0")
        val front = buildProfile(cameraId = "1", rawSupported = false, flashAvailable = false)
        val matrix = buildMatrix(rear, front)

        assertEquals("Google Pixel 9 Pro", matrix.deviceIdentity.displayTitle)
        assertTrue(matrix.calibrationSummary.confidenceScore in 0f..1f)
        assertTrue(matrix.calibrationSummary.reportedCount > 0)

        val serialized = matrix.toPrettyJson()
        val decoded = DeviceCapabilityMatrix.fromJson(serialized)
        assertNotNull(decoded)
        assertEquals(matrix, decoded)
        assertEquals(2, decoded!!.cameras.size)
        assertEquals("0", decoded.primaryRearCameraId)
        assertEquals("1", decoded.primaryFrontCameraId)
        assertEquals(listOf(24, 25, 30, 60), decoded.cameras.first().videoCapabilities.supportedFpsRanges.value.map { it.max })

        // Malformed JSON never throws and returns null safely
        assertNull(DeviceCapabilityMatrix.fromJson("{corrupt json"))
        assertNull(DeviceCapabilityMatrix.fromJson(""))
    }

    // -------------------------------------------------------------------------
    // 2. ExposureController Reciprocal Formula, Clamping, & 180-degree Video Rule
    // -------------------------------------------------------------------------

    @Test
    fun `exposure controller exact reciprocal formula ISO_new = ISO_metered x (t_metered div t_target) and clamping`() {
        val controller = ExposureController()
        // Default baseline when un-metered: ISO_metered = isoRange.min (100), t_metered = 1/60s (16_666_667ns)
        val profile = buildProfile(
            isoMin = 100,
            isoMax = 6400,
            expMinNs = 100_000L,
            expMaxNs = 2_000_000_000L,
            maxFrameNs = 500_000_000L
        )

        // Exact 1-stop faster shutter (1/120s) doubles ISO from 100 -> 200
        val faster = controller.computeReciprocalIsoForTargetShutter(8_333_333L, profile)!!
        assertEquals(200, faster.first)
        assertEquals(8_333_333L, faster.second)

        // 1/1000s shutter: 100 * (16_666_667 / 1_000_000) = 1667
        val freeze = controller.computeReciprocalIsoForTargetShutter(1_000_000L, profile)!!
        assertEquals(1667, freeze.first)
        assertEquals(1_000_000L, freeze.second)

        // Extreme fast shutter beyond sensor min clamps shutter to expMinNs and ISO to isoMax (6400)
        val extremeFast = controller.computeReciprocalIsoForTargetShutter(10_000L, profile)!!
        assertEquals(6400, extremeFast.first)
        assertEquals(100_000L, extremeFast.second)

        // Extreme slow shutter clamps to maxFrameDurationNs (500ms) and ISO to isoMin (100)
        val extremeSlow = controller.computeReciprocalIsoForTargetShutter(5_000_000_000L, profile)!!
        assertEquals(100, extremeSlow.first)
        assertEquals(500_000_000L, extremeSlow.second)

        // Reciprocal shutter for target ISO 400: 16_666_667 * (100 / 400) = 4_166_667ns
        val isoTarget = controller.computeReciprocalShutterForTargetIso(400, profile)!!
        assertEquals(400, isoTarget.first)
        assertEquals(4_166_667L, isoTarget.second)

        // Manual disabled hardware returns null cleanly
        val autoOnlyProfile = buildProfile(manualSupported = false)
        assertNull(controller.computeReciprocalIsoForTargetShutter(1_000_000L, autoOnlyProfile))
        assertNull(controller.computePresetPair(ProPreset.FREEZE_ACTION, autoOnlyProfile))

        // Formatting helpers
        assertEquals("1/1000s", ExposureController.formatShutterSpeed(1_000_000L))
        assertEquals("1.0s", ExposureController.formatShutterSpeed(1_000_000_000L))
        assertEquals("∞", ExposureController.formatFocusDistance(0.0f))
        assertEquals("50cm", ExposureController.formatFocusDistance(2.0f))
        assertEquals("0.0 EV", ExposureController.formatEv(0, 0.333f))
    }

    @Test
    fun `180 degree video shutter rules, frame duration clamping, and ND filter guidance`() {
        assertEquals(20_833_333L, VideoExposureController.ideal180ShutterNs(24))
        assertEquals(20_000_000L, VideoExposureController.ideal180ShutterNs(25))
        assertEquals(16_666_666L, VideoExposureController.ideal180ShutterNs(30))
        assertEquals(8_333_333L, VideoExposureController.ideal180ShutterNs(60))
        assertEquals(4_166_666L, VideoExposureController.ideal180ShutterNs(120))

        val profile = buildProfile(isoMin = 50, isoMax = 3200, expMinNs = 100_000L, expMaxNs = 1_000_000_000L)

        // Requesting 1/10s at 60fps must clamp strictly to <= 1/60s (16_666_666ns)
        val clamped60 = VideoExposureController.clampVideoShutterNs(100_000_000L, 60, profile)
        assertTrue(clamped60 <= 1_000_000_000L / 60L)

        // Reciprocal manual 180-degree exposure at 24fps from 1/48s ISO 400 baseline keeps ISO 400
        val manual24 = VideoExposureController.compute180RuleManualExposure(
            fps = 24,
            profile = profile,
            telemetry = ExposureTelemetry(confirmedIso = 400, confirmedExposureTimeNs = 20_833_333L)
        )
        assertNotNull(manual24)
        assertEquals(400, manual24!!.first)
        assertEquals(20_833_333L, manual24.second)

        // Bright daylight at base ISO with 1/2000s shutter triggers ND filter suggestion
        val brightGuidance = VideoExposureController.evaluateVideoExposure(
            fps = 24,
            profile = profile,
            telemetry = ExposureTelemetry(confirmedIso = 50, confirmedExposureTimeNs = 500_000L),
            histogram = HistogramData(highlightClipPercent = 12f, hasData = true)
        )
        assertEquals(VideoExposureWarningLevel.OVEREXPOSED_ND_SUGGESTED, brightGuidance.warningLevel)
        assertNotNull(brightGuidance.ndFilterSuggestion)
        assertTrue(brightGuidance.zebraWarningActive)
    }

    // -------------------------------------------------------------------------
    // 3. Zoom Ratio Clamping & StreamConfigurationEngine Fallback Selection
    // -------------------------------------------------------------------------

    @Test
    fun `compatibility engine clamps zoom, EV, ISO, shutter, and disables unsupported flash or manual`() {
        val engine = CameraCompatibilityEngine()
        val profile = buildProfile(
            manualSupported = false,
            rawSupported = false,
            flashAvailable = false,
            zoomMin = 0.6f,
            zoomMax = 5.0f
        )

        val lowZoomReport = engine.validateAgainstProfile(
            profile = profile,
            requested = CameraRequestedSettings(
                cameraId = "0",
                zoomRatio = 0.1f,
                exposureCompensationIndex = -99,
                isManualExposure = true,
                iso = 800,
                exposureTimeNs = 10_000_000L,
                flashMode = FlashMode.ON,
                rawEnabled = true
            )
        )
        assertEquals(0.6f, lowZoomReport.validatedSettings.zoomRatio, 0.001f)
        assertEquals(-12, lowZoomReport.validatedSettings.exposureCompensationIndex)
        assertFalse(lowZoomReport.validatedSettings.isManualExposure)
        assertEquals(FlashMode.OFF, lowZoomReport.validatedSettings.flashMode)
        assertFalse(lowZoomReport.validatedSettings.rawEnabled)

        val highZoomReport = engine.validateAgainstProfile(
            profile = profile,
            requested = CameraRequestedSettings(cameraId = "0", zoomRatio = 42.0f)
        )
        assertEquals(5.0f, highZoomReport.validatedSettings.zoomRatio, 0.001f)
    }

    @Test
    fun `stream configuration engine selects RAW, YUV analysis, and degrades safely to Preview plus JPEG`() {
        val streamEngine = StreamConfigurationEngine()
        val fullProfile = buildProfile(rawSupported = true)

        // 1. RAW combo selected when supported and requested
        val rawPlan = streamEngine.resolveSessionPlan(
            profile = fullProfile,
            aspectRatio = AspectRatioMode.RATIO_4_3,
            viewportWidth = 1080,
            viewportHeight = 1920,
            requestRaw = true
        )
        assertNotNull(rawPlan)
        assertEquals(StreamConfigurationEngine.COMBO_PREVIEW_JPEG_RAW, rawPlan!!.combinationId)
        assertNotNull(rawPlan.rawSize)
        assertFalse(rawPlan.downgradedFromRaw)

        // 2. Forced RAW fallback cleanly downgrades to YUV or Preview+JPEG
        val downgradedToYuv = streamEngine.resolveSessionPlan(
            profile = fullProfile,
            aspectRatio = AspectRatioMode.RATIO_16_9,
            viewportWidth = 1080,
            viewportHeight = 1920,
            requestRaw = true,
            forceNoRawFallback = true,
            requestYuvAnalysis = true
        )
        assertNotNull(downgradedToYuv)
        assertTrue(downgradedToYuv!!.downgradedFromRaw)
        assertNull(downgradedToYuv.rawSize)
        assertEquals(StreamConfigurationEngine.COMBO_PREVIEW_YUV_JPEG, downgradedToYuv.combinationId)
        assertNotNull(downgradedToYuv.yuvSize)
        assertTrue(downgradedToYuv.yuvSize!!.width <= 640)

        // 3. Forced YUV fallback degrades cleanly to baseline Preview + JPEG
        val baselinePlan = streamEngine.resolveSessionPlan(
            profile = fullProfile,
            aspectRatio = AspectRatioMode.RATIO_16_9,
            viewportWidth = 1080,
            viewportHeight = 1920,
            requestRaw = false,
            requestYuvAnalysis = true,
            forceNoYuvFallback = true
        )
        assertNotNull(baselinePlan)
        assertEquals(StreamConfigurationEngine.COMBO_PREVIEW_JPEG, baselinePlan!!.combinationId)
        assertNull(baselinePlan.yuvSize)
        assertEquals(SizeSpec(1920, 1080), baselinePlan.previewSize)

        // 4. Empty output streams return null instead of crashing
        val emptyProfile = buildProfile(previewSizes = emptyList(), jpegSizes = emptyList())
        assertNull(streamEngine.resolveSessionPlan(emptyProfile, AspectRatioMode.RATIO_4_3, 1080, 1920, false))
    }

    // -------------------------------------------------------------------------
    // 4. ShotPresetEngine Hardware Adaptation & All 4 Conflict Rules
    // -------------------------------------------------------------------------

    @Test
    fun `all 36 shot presets adapt safely to constrained LEGACY hardware and enforce all 4 conflict rules`() {
        val legacyProfile = buildProfile(
            hardwareLevel = CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY,
            manualSupported = false,
            rawSupported = false,
            flashAvailable = false,
            zoomMin = 1.0f,
            zoomMax = 2.0f
        )
        val fullProfile = buildProfile(manualSupported = true, flashAvailable = true, zoomMin = 0.6f, zoomMax = 10.0f)
        val compat = CameraCompatibilityEngine()
        val exp = ExposureController()

        assertEquals(36, ShotPresetEngine.allPresets.size)

        // Every preset resolves cleanly on LEGACY hardware without enabling unsupported manual exposure or flash
        val legacyMatrix = buildMatrix(legacyProfile)
        ShotPresetEngine.allPresets.forEach { preset ->
            val resolved = ShotPresetEngine.resolveShot(
                preset = preset,
                requestedModifiers = setOf(ShotModifier.TRIPOD, ShotModifier.HANDHELD, ShotModifier.DIRECT_FLASH, ShotModifier.SHUTTER_DRAG),
                matrix = legacyMatrix,
                profile = legacyProfile,
                exposureController = exp,
                compatibilityEngine = compat,
                currentRawEnabled = true
            )
            assertFalse("LEGACY must not enable manual exposure for ${preset.id}", resolved.settings.isManualExposure)
            assertEquals("LEGACY without flash must force OFF for ${preset.id}", FlashMode.OFF, resolved.settings.flashMode)
            assertTrue(resolved.settings.zoomRatio in 1.0f..2.0f)
            assertFalse(ShotModifier.DIRECT_FLASH in resolved.activeModifiers)
            assertFalse(ShotModifier.SHUTTER_DRAG in resolved.activeModifiers)
            // Mutual exclusion guarantees Tripod & Handheld never coexist
            assertFalse(ShotModifier.TRIPOD in resolved.activeModifiers && ShotModifier.HANDHELD in resolved.activeModifiers)
        }

        // Rule 2: Tripod vs Handheld mutual exclusion
        val street = ShotPresetEngine.presetById("street_candid")!!
        val withTripod = ShotPresetEngine.toggleModifier(ShotModifier.TRIPOD, setOf(ShotModifier.HANDHELD), street, fullProfile)
        assertTrue(ShotModifier.TRIPOD in withTripod.activeModifiers)
        assertFalse(ShotModifier.HANDHELD in withTripod.activeModifiers)
        assertNotNull(withTripod.toastMessage)

        // Rule 3: Shutter Drag disabled on fast-action presets
        listOf("birds_in_flight", "sports_action", "wildlife", "pets").forEach { id ->
            val preset = ShotPresetEngine.presetById(id)!!
            assertTrue(ShotModifier.SHUTTER_DRAG in ShotPresetEngine.computeDisabledModifiers(preset, fullProfile))
        }

        // Rule 4: Direct Flash disabled on night-sky presets (including star_trails and light_painting)
        listOf("light_trail", "milky_way", "fireworks", "moon", "star_trails", "light_painting").forEach { id ->
            val preset = ShotPresetEngine.presetById(id)!!
            assertTrue(ShotModifier.DIRECT_FLASH in ShotPresetEngine.computeDisabledModifiers(preset, fullProfile))
        }
    }

    // -------------------------------------------------------------------------
    // 5. GeminiAdvisorService Parsing, Malformed/Out-of-Bounds Clamping & Offline Math
    // -------------------------------------------------------------------------

    @Test
    fun `gemini advisor rejects malformed JSON, clamps extreme or NaN values, and provides offline math fallback`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val advisor = GeminiAdvisorService(context)
        val profile = buildProfile(isoMin = 50, isoMax = 3200, expMinNs = 100_000L, expMaxNs = 1_000_000_000L, maxFrameNs = 500_000_000L, zoomMin = 0.6f, zoomMax = 8.0f)
        val matrix = buildMatrix(profile)
        val photoCtx = CoachRequestContext(
            isVideoMode = false,
            activeShot = ShotPresetEngine.presetById("milky_way"),
            activeModifiers = setOf(ShotModifier.TRIPOD),
            conflictOrProblemSummary = "Long exposure clamped to 0.5s",
            currentSettings = CameraRequestedSettings(cameraId = "0", isManualFocus = true, focusDistanceDiopters = 0.5f, zoomRatio = 1.0f),
            telemetry = ExposureTelemetry(confirmedIso = 800, confirmedExposureTimeNs = 33_333_333L)
        )

        // Malformed / incomplete JSON returns null cleanly without exceptions
        assertNull(advisor.parseAndClampAdvice("not-json", matrix, profile, photoCtx))
        assertNull(advisor.parseAndClampAdvice("""{"headline":"","tips":["Tip"]}""", matrix, profile, photoCtx))
        assertNull(advisor.parseAndClampAdvice("""{"headline":"Valid","tips":[]}""", matrix, profile, photoCtx))

        // Partial tips (1 tip) gets padded to 3 actionable tips and clamps extreme bounds
        val partialJson = """
            {
              "headline": "Optimize night sky capture",
              "tips": ["Use sturdy tripod and 3s self-timer."],
              "fallback_settings": {
                "iso": 999999,
                "shutter_ns": 30000000000,
                "ev_step": 50,
                "focus_diopter": 500.0,
                "zoom_ratio": 99.0
              }
            }
        """.trimIndent()
        val parsed = advisor.parseAndClampAdvice(partialJson, matrix, profile, photoCtx)
        assertNotNull(parsed)
        assertEquals(CoachSource.GEMINI_FLASH, parsed!!.source)
        assertEquals(3, parsed.tips.size)
        assertEquals(3200, parsed.validatedSettings.iso)
        assertEquals(500_000_000L, parsed.validatedSettings.exposureTimeNs)
        assertEquals(8.0f, parsed.validatedSettings.zoomRatio, 0.001f)
        assertEquals(10.0f, parsed.validatedSettings.focusDistanceDiopters ?: -1f, 0.001f)

        // NaN / negative DTO sanitization falls back safely
        val nanClamped = advisor.sanitizeAndClampSettings(
            dto = CoachFallbackSettingsDto(iso = -100, shutterNs = -1L, evStep = -99, focusDiopter = Float.NaN, zoomRatio = Float.NaN),
            matrix = matrix,
            profile = profile,
            baseSettings = photoCtx.currentSettings
        )
        assertFalse(nanClamped.isManualExposure)
        assertEquals(-12, nanClamped.exposureCompensationIndex)
        assertEquals(1.0f, nanClamped.zoomRatio, 0.001f)

        // Offline math engine works for Photo (manual + auto-only) and Video
        val offlinePhoto = advisor.buildOfflineMathematicalAdvice(matrix, profile, photoCtx)
        assertEquals(CoachSource.OFFLINE_MATH, offlinePhoto.source)
        assertEquals(3, offlinePhoto.tips.size)
        assertTrue(offlinePhoto.validatedSettings.isManualExposure)

        val autoOnlyProfile = buildProfile(manualSupported = false)
        val offlineAutoOnly = advisor.buildOfflineMathematicalAdvice(buildMatrix(autoOnlyProfile), autoOnlyProfile, photoCtx)
        assertFalse(offlineAutoOnly.validatedSettings.isManualExposure)
        assertEquals(3, offlineAutoOnly.tips.size)
    }

    // -------------------------------------------------------------------------
    // 6. VideoProfileEngine Codec & Resolution Fallback Selection
    // -------------------------------------------------------------------------

    @Test
    fun `video profile engine falls back resolution, fps, HEVC to H264, HDR, and stabilization accurately`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = VideoProfileEngine(context)

        // Constrained device: only 720p30 and 1080p30/60 H.264 (no 4K, no HEVC, no HDR, OIS-only)
        val constrainedVideoCaps = VideoHardwareCapabilities(
            cameraId = "0",
            formats = listOf(
                VideoFormatSupport(
                    tier = VideoResolutionTier.HD_720P,
                    actualSize = SizeSpec(1280, 720),
                    supportedFps = listOf(24, 30, 60),
                    recommendedBitrateBps = 8_000_000,
                    supportsHevc = false,
                    supportsHdr10 = false
                ),
                VideoFormatSupport(
                    tier = VideoResolutionTier.FHD_1080P,
                    actualSize = SizeSpec(1920, 1080),
                    supportedFps = listOf(30, 60),
                    recommendedBitrateBps = 18_000_000,
                    supportsHevc = false,
                    supportsHdr10 = false
                )
            ),
            supportedCodecs = listOf(VideoCodecOption.H264),
            supportsHdrVideo = false,
            supportsHighSpeedSlowMo = false,
            maxSlowMoFps = 60,
            audioInputLabels = listOf("Built-in Mic"),
            supportsStereoAudio = false,
            preferredSampleRateHz = 48000
        )
        val oisOnlyCamera = buildProfile(hasOis = true, hasEis = false)

        // CINEMATIC_24 requests 4K 24fps HEVC HDR10 -> falls back to 720p (24fps match) or 1080p, H.264, HDR off
        val cineResolved = engine.resolveCinemaProfile(CinemaProfileId.CINEMATIC_24, constrainedVideoCaps, oisOnlyCamera)
        assertEquals(VideoCodecOption.H264, cineResolved.codec)
        assertFalse(cineResolved.hdrEnabled)
        assertEquals(VideoStabilizationMode.OPTICAL, cineResolved.stabilizationMode)
        assertTrue(cineResolved.adaptationNotes.any { it.contains("H.265/HEVC unavailable") })
        assertTrue(cineResolved.adaptationNotes.any { it.contains("4K unavailable") })

        // SLOW_MOTION requests 1080p 120fps -> adapts to 1080p 60fps with adaptation note
        val slowMoResolved = engine.resolveCinemaProfile(CinemaProfileId.SLOW_MOTION, constrainedVideoCaps, oisOnlyCamera)
        assertEquals(VideoResolutionTier.FHD_1080P, slowMoResolved.resolutionTier)
        assertEquals(60, slowMoResolved.fps)
        assertTrue(slowMoResolved.adaptationNotes.any { it.contains("120fps unavailable") })

        // ACTION_VIDEO requests EIS on OIS-only device -> adapts stabilization gracefully
        val actionResolved = engine.resolveCinemaProfile(CinemaProfileId.ACTION_VIDEO, constrainedVideoCaps, oisOnlyCamera)
        assertEquals(VideoStabilizationMode.OPTICAL, actionResolved.stabilizationMode)
        assertTrue(actionResolved.adaptationNotes.any { it.contains("EIS stab unavailable") })

        // High-end device: 4K 24/30/60 HEVC HDR10 OIS -> zero downgrades for CINEMATIC_24
        val flagshipVideoCaps = VideoHardwareCapabilities(
            cameraId = "0",
            formats = listOf(
                VideoFormatSupport(
                    tier = VideoResolutionTier.UHD_4K,
                    actualSize = SizeSpec(3840, 2160),
                    supportedFps = listOf(24, 25, 30, 60),
                    recommendedBitrateBps = 45_000_000,
                    supportsHevc = true,
                    supportsHdr10 = true
                )
            ),
            supportedCodecs = listOf(VideoCodecOption.H264, VideoCodecOption.H265_HEVC),
            supportsHdrVideo = true,
            supportsHighSpeedSlowMo = false,
            maxSlowMoFps = 60,
            audioInputLabels = listOf("Built-in Mic"),
            supportsStereoAudio = true,
            preferredSampleRateHz = 48000
        )
        val flagshipCine = engine.resolveCinemaProfile(CinemaProfileId.CINEMATIC_24, flagshipVideoCaps, oisOnlyCamera)
        assertEquals(VideoResolutionTier.UHD_4K, flagshipCine.resolutionTier)
        assertEquals(24, flagshipCine.fps)
        assertEquals(VideoCodecOption.H265_HEVC, flagshipCine.codec)
        assertTrue(flagshipCine.hdrEnabled)
        assertTrue(flagshipCine.adaptationNotes.isEmpty())

        // Bitrate scaling verifies HEVC is ~22% more efficient than H.264 and 4K > 1080p > 720p
        val br720 = VideoProfileEngine.computeRecommendedBitrate(VideoResolutionTier.HD_720P, 30, false)
        val br1080 = VideoProfileEngine.computeRecommendedBitrate(VideoResolutionTier.FHD_1080P, 30, false)
        val br4kAvc = VideoProfileEngine.computeRecommendedBitrate(VideoResolutionTier.UHD_4K, 30, false)
        val br4kHevc = VideoProfileEngine.computeRecommendedBitrate(VideoResolutionTier.UHD_4K, 30, true)
        assertTrue(br720 < br1080 && br1080 < br4kAvc)
        assertTrue(br4kHevc < br4kAvc)
    }

    // -------------------------------------------------------------------------
    // 7. Permission State Machine, Audio Controller & MediaStore EXIF Helpers
    // -------------------------------------------------------------------------

    @Test
    fun `permission manager, audio recording controller, and EXIF orientation helpers behave deterministically`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val permissions = PermissionManager(context)
        assertEquals(CameraPermissionState.NOT_REQUESTED, permissions.evaluateCameraPermissionState(null))
        permissions.markCameraPermissionRequested()
        assertTrue(permissions.hasRequestedCameraPermissionBefore())
        assertEquals(CameraPermissionState.PERMANENTLY_DENIED, permissions.evaluateCameraPermissionState(null))

        permissions.setOnboardingCompleted(true)
        assertTrue(permissions.isOnboardingCompleted())

        val audio = AudioRecordingController(context)
        audio.configureHardwareAudio(sampleRateHz = 48000, supportsStereo = true)
        assertEquals(256_000, audio.state.value.bitRateBps)
        assertTrue(audio.state.value.isStereo)
        audio.toggleMute()
        assertTrue(audio.state.value.isMuted)
        assertEquals(-60f, audio.state.value.levelDb, 0.01f)
        audio.selectSource(VideoAudioSource.VOICE)
        assertEquals(VideoAudioSource.VOICE, audio.state.value.selectedSource)
        audio.release()

        assertEquals(ExifInterface.ORIENTATION_NORMAL, MediaStoreRepository.degreesToExifOrientation(0))
        assertEquals(ExifInterface.ORIENTATION_ROTATE_90, MediaStoreRepository.degreesToExifOrientation(90))
        assertEquals(ExifInterface.ORIENTATION_ROTATE_180, MediaStoreRepository.degreesToExifOrientation(180))
        assertEquals(ExifInterface.ORIENTATION_ROTATE_270, MediaStoreRepository.degreesToExifOrientation(270))
    }
}
