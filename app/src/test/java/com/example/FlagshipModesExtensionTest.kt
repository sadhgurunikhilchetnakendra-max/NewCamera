package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraMetadata
import androidx.test.core.app.ApplicationProvider
import com.example.camera.ExposureController
import com.example.camera.ShotCategory
import com.example.camera.ShotGuideOverlay
import com.example.camera.ShotModifier
import com.example.camera.ShotPresetEngine
import com.example.hardware.CalibrationSummary
import com.example.hardware.CameraCompatibilityEngine
import com.example.hardware.CameraHardwareProfile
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
import com.example.hardware.VideoCapabilities
import com.example.processing.CameraProcessingEngine
import com.example.processing.PostProcessRecipe
import com.example.processing.SpotColorHue
import com.example.video.CinemaProfileId
import com.example.video.DollyZoomDirection
import com.example.video.VideoCodecOption
import com.example.video.VideoExposureController
import com.example.video.VideoFormatSupport
import com.example.video.VideoHardwareCapabilities
import com.example.video.VideoProfileEngine
import com.example.video.VideoResolutionTier
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

/**
 * Unit tests verifying the 7 flagship photography & cinematography extension modes:
 * STAR_TRAILS, LIGHT_PAINTING, CROWD_GHOSTING, TILT_SHIFT, SPOT_COLOR, FLAT_LOG_VIDEO, and DOLLY_ZOOM.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FlagshipModesExtensionTest {

    private fun testProfile(
        isoMin: Int = 50,
        isoMax: Int = 6400,
        expMaxNs: Long = 30_000_000_000L,
        maxFrameNs: Long = 20_000_000_000L,
        manualFocus: Boolean = true,
        manualPostProcessing: Boolean = true,
        tonemapModes: List<Int> = listOf(
            CameraMetadata.TONEMAP_MODE_CONTRAST_CURVE,
            CameraMetadata.TONEMAP_MODE_FAST,
            CameraMetadata.TONEMAP_MODE_HIGH_QUALITY
        ),
        edgeModes: List<Int> = listOf(
            CameraMetadata.EDGE_MODE_OFF,
            CameraMetadata.EDGE_MODE_FAST,
            CameraMetadata.EDGE_MODE_HIGH_QUALITY
        ),
        nrModes: List<Int> = listOf(
            CameraMetadata.NOISE_REDUCTION_MODE_OFF,
            CameraMetadata.NOISE_REDUCTION_MODE_MINIMAL,
            CameraMetadata.NOISE_REDUCTION_MODE_HIGH_QUALITY
        ),
        zoomMin: Float = 0.6f,
        zoomMax: Float = 8.0f
    ): CameraHardwareProfile = CameraHardwareProfile(
        cameraId = "0",
        hardwareLevel = CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_FULL,
        hardwareLevelName = "FULL",
        requestCapabilities = listOf("MANUAL_SENSOR", "MANUAL_POST_PROCESSING", "RAW"),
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
            maxDigitalZoom = CapabilityEntry(zoomMax, CapabilityStatus.REPORTED),
            zoomRatioRange = CapabilityEntry(FloatRangeSpec(zoomMin, zoomMax), CapabilityStatus.REPORTED),
            isLogicalMultiCamera = CapabilityEntry(true, CapabilityStatus.REPORTED),
            physicalCameraIds = CapabilityEntry(listOf("2"), CapabilityStatus.REPORTED)
        ),
        photoCapabilities = PhotoCapabilities(
            manualSensor = CapabilityEntry(true, CapabilityStatus.REPORTED),
            manualPostProcessing = CapabilityEntry(manualPostProcessing, if (manualPostProcessing) CapabilityStatus.REPORTED else CapabilityStatus.UNAVAILABLE),
            readSensorSettings = CapabilityEntry(true, CapabilityStatus.REPORTED),
            rawCapture = CapabilityEntry(true, CapabilityStatus.REPORTED),
            burstCapture = CapabilityEntry(true, CapabilityStatus.REPORTED),
            aeModeOff = CapabilityEntry(true, CapabilityStatus.REPORTED),
            aeModes = CapabilityEntry(listOf(CameraMetadata.CONTROL_AE_MODE_OFF, CameraMetadata.CONTROL_AE_MODE_ON), CapabilityStatus.REPORTED),
            afModes = CapabilityEntry(
                listOf(
                    CameraMetadata.CONTROL_AF_MODE_OFF,
                    CameraMetadata.CONTROL_AF_MODE_AUTO,
                    CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE
                ),
                CapabilityStatus.REPORTED
            ),
            awbModes = CapabilityEntry(listOf(CameraMetadata.CONTROL_AWB_MODE_AUTO, CameraMetadata.CONTROL_AWB_MODE_DAYLIGHT), CapabilityStatus.REPORTED),
            manualFocus = CapabilityEntry(manualFocus, if (manualFocus) CapabilityStatus.REPORTED else CapabilityStatus.UNAVAILABLE),
            isoRange = CapabilityEntry(IntRangeSpec(isoMin, isoMax), CapabilityStatus.REPORTED),
            exposureTimeRangeNs = CapabilityEntry(LongRangeSpec(100_000L, expMaxNs), CapabilityStatus.REPORTED),
            maxFrameDurationNs = CapabilityEntry(maxFrameNs, CapabilityStatus.REPORTED),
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
            noiseReductionModes = CapabilityEntry(nrModes, CapabilityStatus.REPORTED),
            edgeModes = CapabilityEntry(edgeModes, CapabilityStatus.REPORTED),
            tonemapModes = CapabilityEntry(tonemapModes, CapabilityStatus.REPORTED),
            hotPixelModes = CapabilityEntry(emptyList(), CapabilityStatus.UNAVAILABLE),
            shadingModes = CapabilityEntry(emptyList(), CapabilityStatus.UNAVAILABLE),
            supportedExtensions = CapabilityEntry(emptyList(), CapabilityStatus.UNAVAILABLE)
        ),
        stabilizationCapabilities = StabilizationCapabilities(
            opticalStabilizationModes = CapabilityEntry(listOf(CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON), CapabilityStatus.REPORTED),
            videoStabilizationModes = CapabilityEntry(listOf(CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_ON), CapabilityStatus.REPORTED),
            hasOis = CapabilityEntry(true, CapabilityStatus.REPORTED),
            hasEis = CapabilityEntry(true, CapabilityStatus.REPORTED)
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

    private fun testMatrix(profile: CameraHardwareProfile): DeviceCapabilityMatrix = DeviceCapabilityMatrix(
        generatedAtMs = 1L,
        deviceIdentity = DeviceIdentity(
            manufacturer = "TestOEM",
            brand = "test",
            model = "FlagshipCam",
            codename = "flagship",
            product = "flagship",
            hardware = "flagship",
            board = "flagship",
            socModel = "SoC",
            androidVersion = "15",
            apiLevel = 35,
            buildId = "TEST",
            buildDisplay = "TEST",
            buildFingerprint = "test/flagship:15",
            cameraIds = listOf(profile.cameraId),
            detectedAtMs = 1L
        ),
        cameras = listOf(profile),
        primaryRearCameraId = profile.cameraId,
        primaryFrontCameraId = null,
        calibrationSummary = CalibrationSummary(0.95f, 10, 10, 0, 0, 1L)
    )

    @Test
    fun `star trails and light painting clamp exposure, default to tripod, lock focus, and disable direct flash`() {
        val profile = testProfile(isoMin = 100, isoMax = 3200, expMaxNs = 30_000_000_000L, maxFrameNs = 16_000_000_000L)
        val matrix = testMatrix(profile)
        val compat = CameraCompatibilityEngine()
        val exp = ExposureController()

        val starTrails = ShotPresetEngine.presetById("star_trails")!!
        assertEquals(ShotCategory.NIGHT_SKY, starTrails.category)
        assertTrue(starTrails.isLightenStack)
        assertTrue(ShotModifier.TRIPOD in starTrails.defaultActiveModifiers)

        val resolvedStars = ShotPresetEngine.resolveShot(
            preset = starTrails,
            requestedModifiers = starTrails.defaultActiveModifiers + ShotModifier.DIRECT_FLASH,
            matrix = matrix,
            profile = profile,
            exposureController = exp,
            compatibilityEngine = compat,
            currentRawEnabled = false
        )
        assertTrue(ShotModifier.DIRECT_FLASH in resolvedStars.disabledModifiers)
        assertFalse(ShotModifier.DIRECT_FLASH in resolvedStars.activeModifiers)
        assertEquals(FlashMode.OFF, resolvedStars.settings.flashMode)
        assertEquals(16_000_000_000L, resolvedStars.settings.exposureTimeNs)
        assertTrue(resolvedStars.settings.iso in 800..1600)
        assertTrue(resolvedStars.settings.isManualFocus)
        assertEquals(0.0f, resolvedStars.settings.focusDistanceDiopters!!, 0.001f)

        val lightPainting = ShotPresetEngine.presetById("light_painting")!!
        assertEquals(ShotCategory.NIGHT_SKY, lightPainting.category)
        assertTrue(lightPainting.isLightenStack)
        val resolvedPainting = ShotPresetEngine.resolveShot(
            preset = lightPainting,
            requestedModifiers = lightPainting.defaultActiveModifiers + ShotModifier.DIRECT_FLASH,
            matrix = matrix,
            profile = profile,
            exposureController = exp,
            compatibilityEngine = compat,
            currentRawEnabled = false
        )
        assertTrue(ShotModifier.DIRECT_FLASH in resolvedPainting.disabledModifiers)
        assertEquals(FlashMode.OFF, resolvedPainting.settings.flashMode)
        assertEquals(100, resolvedPainting.settings.iso) // Clamped to sensor minimum ISO 100
        assertEquals(10_000_000_000L, resolvedPainting.settings.exposureTimeNs) // 10s tripod max
        assertTrue(resolvedPainting.settings.isManualFocus)
    }

    @Test
    fun `crowd ghosting, tilt shift, and spot color resolve expected exposure, AF lock, and recipes`() {
        val profile = testProfile(isoMin = 50, isoMax = 3200, expMaxNs = 30_000_000_000L, maxFrameNs = 30_000_000_000L)
        val matrix = testMatrix(profile)
        val compat = CameraCompatibilityEngine()
        val exp = ExposureController()

        val crowd = ShotPresetEngine.presetById("crowd_ghosting")!!
        assertEquals(ShotCategory.LANDSCAPE_CITY, crowd.category)
        assertTrue(ShotModifier.TRIPOD in crowd.defaultActiveModifiers)
        val resolvedCrowd = ShotPresetEngine.resolveShot(
            preset = crowd,
            requestedModifiers = crowd.defaultActiveModifiers,
            matrix = matrix,
            profile = profile,
            exposureController = exp,
            compatibilityEngine = compat,
            currentRawEnabled = false
        )
        assertEquals(50, resolvedCrowd.settings.iso)
        assertTrue(resolvedCrowd.settings.exposureTimeNs!! in 1_000_000_000L..3_000_000_000L)
        assertTrue(resolvedCrowd.settings.afLock)
        assertTrue(ShotModifier.TRIPOD in resolvedCrowd.activeModifiers)

        val tiltShift = ShotPresetEngine.presetById("tilt_shift")!!
        assertEquals(ShotCategory.CREATIVE, tiltShift.category)
        val resolvedTilt = ShotPresetEngine.resolveShot(
            preset = tiltShift,
            requestedModifiers = emptySet(),
            matrix = matrix,
            profile = profile,
            exposureController = exp,
            compatibilityEngine = compat,
            currentRawEnabled = false
        )
        assertFalse(resolvedTilt.settings.isManualExposure)
        assertEquals(ShotGuideOverlay.TILT_SHIFT_BAND, resolvedTilt.guideOverlay)
        assertTrue(resolvedTilt.postProcessRecipe.tiltShiftBlurStrength > 0.5f)
        assertEquals(0.15f, resolvedTilt.postProcessRecipe.vibrance, 0.001f)
        assertEquals(0.15f, resolvedTilt.postProcessRecipe.saturation, 0.001f)

        val spotColor = ShotPresetEngine.presetById("spot_color")!!
        assertEquals(ShotCategory.CREATIVE, spotColor.category)
        assertTrue(spotColor.supportsSpotColorHue)
        val resolvedBlue = ShotPresetEngine.resolveShot(
            preset = spotColor,
            requestedModifiers = emptySet(),
            matrix = matrix,
            profile = profile,
            exposureController = exp,
            compatibilityEngine = compat,
            currentRawEnabled = false,
            spotColorHue = SpotColorHue.BLUE
        )
        assertEquals(SpotColorHue.BLUE, resolvedBlue.postProcessRecipe.spotColorHue)
    }

    @Test
    fun `lighten pixel blending preserves brightest star pixels without overexposing dark sky`() {
        val engine = CameraProcessingEngine()
        val darkSky = Color.rgb(12, 16, 28)
        val brightStarA = Color.rgb(245, 240, 220)
        val brightStarB = Color.rgb(190, 220, 255)

        val accum = intArrayOf(darkSky, brightStarA, darkSky, darkSky)
        val frame2 = intArrayOf(darkSky, darkSky, brightStarB, Color.rgb(10, 14, 24))

        engine.blendLightenMaxLuminanceInPlace(accum, frame2)

        assertEquals(darkSky, accum[0]) // dark sky stays dark, never summed!
        assertEquals(brightStarA, accum[1]) // star from frame 1 preserved
        assertEquals(brightStarB, accum[2]) // star from frame 2 added
        assertEquals(darkSky, accum[3]) // brighter of the two dark sky pixels kept
    }

    @Test
    fun `tilt shift linear blur keeps center sharp while blurring top and bottom bands`() = runBlocking {
        val engine = CameraProcessingEngine()
        val w = 32
        val h = 64
        val src = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)

        // Create high-contrast vertical stripes across entire height
        for (y in 0 until h) {
            for (x in 0 until w) {
                val c = if (x % 2 == 0) Color.rgb(230, 60, 40) else Color.rgb(20, 40, 200)
                src.setPixel(x, y, c)
            }
        }

        val recipe = PostProcessRecipe(
            vibrance = 0.15f,
            saturation = 0.15f,
            tiltShiftBlurStrength = 1.0f,
            tiltShiftCenterNorm = 0.5f,
            tiltShiftBandHalfWidthNorm = 0.16f
        )
        val out = engine.processNonDestructive(src, recipe)

        // Measure horizontal adjacent-pixel contrast in top edge (y=4) vs center band (y=32) vs bottom edge (y=60)
        fun rowEdgeEnergy(bmp: Bitmap, row: Int): Int {
            var sum = 0
            for (x in 1 until bmp.width) {
                val p1 = bmp.getPixel(x - 1, row)
                val p2 = bmp.getPixel(x, row)
                sum += abs(Color.red(p1) - Color.red(p2)) + abs(Color.blue(p1) - Color.blue(p2))
            }
            return sum
        }

        val topEnergy = rowEdgeEnergy(out, 4)
        val centerEnergy = rowEdgeEnergy(out, h / 2)
        val bottomEnergy = rowEdgeEnergy(out, h - 5)

        assertTrue("Center band ($centerEnergy) should be much sharper than top edge ($topEnergy)", centerEnergy > topEnergy * 2)
        assertTrue("Center band ($centerEnergy) should be much sharper than bottom edge ($bottomEnergy)", centerEnergy > bottomEnergy * 2)
    }

    @Test
    fun `spot color preserves selected hue band and desaturates non-target hues to grayscale`() = runBlocking {
        val engine = CameraProcessingEngine()
        val src = Bitmap.createBitmap(4, 1, Bitmap.Config.ARGB_8888)
        src.setPixel(0, 0, Color.rgb(230, 30, 30))   // Red
        src.setPixel(1, 0, Color.rgb(235, 220, 25))  // Yellow
        src.setPixel(2, 0, Color.rgb(30, 200, 45))   // Green
        src.setPixel(3, 0, Color.rgb(30, 80, 235))   // Blue

        fun chroma(pixel: Int): Int {
            val r = Color.red(pixel)
            val g = Color.green(pixel)
            val b = Color.blue(pixel)
            return maxOf(r, g, b) - minOf(r, g, b)
        }

        val redOut = engine.processNonDestructive(src, PostProcessRecipe(spotColorHue = SpotColorHue.RED))
        assertTrue("Red pixel should remain saturated", chroma(redOut.getPixel(0, 0)) > 120)
        assertTrue("Green pixel should be monochrome", chroma(redOut.getPixel(2, 0)) <= 4)
        assertTrue("Blue pixel should be monochrome", chroma(redOut.getPixel(3, 0)) <= 4)

        val blueOut = engine.processNonDestructive(src, PostProcessRecipe(spotColorHue = SpotColorHue.BLUE))
        assertTrue("Blue pixel should remain saturated", chroma(blueOut.getPixel(3, 0)) > 120)
        assertTrue("Red pixel should be monochrome", chroma(blueOut.getPixel(0, 0)) <= 4)
        assertTrue("Yellow pixel should be monochrome", chroma(blueOut.getPixel(1, 0)) <= 4)
    }

    @Test
    fun `flat log video uses lowest hardware-supported ISP controls and never forces unsupported tonemap`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = VideoProfileEngine(context)

        val fullProfile = testProfile(
            manualPostProcessing = true,
            tonemapModes = listOf(CameraMetadata.TONEMAP_MODE_CONTRAST_CURVE, CameraMetadata.TONEMAP_MODE_HIGH_QUALITY),
            edgeModes = listOf(CameraMetadata.EDGE_MODE_OFF, CameraMetadata.EDGE_MODE_HIGH_QUALITY),
            nrModes = listOf(CameraMetadata.NOISE_REDUCTION_MODE_MINIMAL, CameraMetadata.NOISE_REDUCTION_MODE_HIGH_QUALITY)
        )
        val caps = VideoHardwareCapabilities(
            cameraId = "0",
            formats = listOf(
                VideoFormatSupport(VideoResolutionTier.UHD_4K, SizeSpec(3840, 2160), listOf(24, 30, 60), 50_000_000, true, false)
            ),
            supportedCodecs = listOf(VideoCodecOption.H264, VideoCodecOption.H265_HEVC),
            supportsHdrVideo = false,
            supportsHighSpeedSlowMo = false,
            maxSlowMoFps = 60,
            audioInputLabels = listOf("Built-in Mic"),
            supportsStereoAudio = true,
            preferredSampleRateHz = 48000
        )

        val resolvedFull = engine.resolveCinemaProfile(CinemaProfileId.FLAT_LOG_VIDEO, caps, fullProfile)
        val fullFlat = resolvedFull.flatLogConfig
        assertNotNull(fullFlat)
        fullFlat!!
        assertTrue(fullFlat.useFlatLogCurve)
        assertEquals(CameraMetadata.TONEMAP_MODE_CONTRAST_CURVE, fullFlat.tonemapMode)
        assertEquals(CameraMetadata.EDGE_MODE_OFF, fullFlat.edgeMode)
        assertEquals(CameraMetadata.NOISE_REDUCTION_MODE_MINIMAL, fullFlat.noiseReductionMode)
        assertTrue(fullFlat.useFlatColorMatrix)
        assertEquals(24, resolvedFull.fps)
        assertEquals(20_833_333L, VideoExposureController.ideal180ShutterNs(resolvedFull.fps))

        // Constrained hardware without CONTRAST_CURVE or MANUAL_POST_PROCESSING
        val limitedProfile = testProfile(
            manualPostProcessing = false,
            tonemapModes = listOf(CameraMetadata.TONEMAP_MODE_FAST),
            edgeModes = listOf(CameraMetadata.EDGE_MODE_FAST),
            nrModes = listOf(CameraMetadata.NOISE_REDUCTION_MODE_FAST)
        )
        val resolvedLimited = engine.resolveCinemaProfile(CinemaProfileId.FLAT_LOG_VIDEO, caps, limitedProfile)
        val limitedFlat = resolvedLimited.flatLogConfig
        assertNotNull(limitedFlat)
        limitedFlat!!
        assertFalse(limitedFlat.useFlatLogCurve)
        assertEquals(CameraMetadata.TONEMAP_MODE_FAST, limitedFlat.tonemapMode)
        assertEquals(CameraMetadata.EDGE_MODE_FAST, limitedFlat.edgeMode)
        assertFalse(limitedFlat.useFlatColorMatrix)
    }

    @Test
    fun `dolly zoom interpolates smoothly in both directions and respects sensor zoom bounds`() {
        assertEquals(ShotGuideOverlay.DOLLY_CENTER_FRAME, CinemaProfileId.DOLLY_ZOOM.guideOverlay)

        val startIn = VideoProfileEngine.computeDollyZoomRatio(0f, DollyZoomDirection.ZOOM_IN, 1.0f, 3.0f)
        val midIn = VideoProfileEngine.computeDollyZoomRatio(0.5f, DollyZoomDirection.ZOOM_IN, 1.0f, 3.0f)
        val endIn = VideoProfileEngine.computeDollyZoomRatio(1.0f, DollyZoomDirection.ZOOM_IN, 1.0f, 3.0f)

        assertEquals(1.0f, startIn, 0.001f)
        assertTrue("Midpoint should be geometric mean (~1.732x) for constant visual speed", abs(midIn - 1.732f) < 0.05f)
        assertEquals(3.0f, endIn, 0.001f)

        val startOut = VideoProfileEngine.computeDollyZoomRatio(0f, DollyZoomDirection.ZOOM_OUT, 1.0f, 3.0f)
        val endOut = VideoProfileEngine.computeDollyZoomRatio(1.0f, DollyZoomDirection.ZOOM_OUT, 1.0f, 3.0f)
        assertEquals(3.0f, startOut, 0.001f)
        assertEquals(1.0f, endOut, 0.001f)

        // Out-of-bounds progress clamps strictly to sensor range
        assertEquals(3.0f, VideoProfileEngine.computeDollyZoomRatio(1.5f, DollyZoomDirection.ZOOM_IN, 1.0f, 3.0f), 0.001f)
        assertEquals(1.0f, VideoProfileEngine.computeDollyZoomRatio(-0.5f, DollyZoomDirection.ZOOM_IN, 1.0f, 3.0f), 0.001f)
    }
}
