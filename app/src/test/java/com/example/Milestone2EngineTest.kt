package com.example

import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraMetadata
import com.example.camera.ExposureController
import com.example.camera.ShotCategory
import com.example.camera.ShotCompatibilityLevel
import com.example.camera.ShotGuideOverlay
import com.example.camera.ShotModifier
import com.example.camera.ShotPresetEngine
import com.example.hardware.AspectRatioMode
import com.example.hardware.CalibrationSummary
import com.example.hardware.CameraCompatibilityEngine
import com.example.hardware.CameraHardwareProfile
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
import com.example.hardware.VideoCapabilities
import com.example.processing.CameraProcessingEngine
import com.example.processing.LayerAExtensionPreference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Milestone2EngineTest {

    private fun testMatrix(profile: CameraHardwareProfile): DeviceCapabilityMatrix = DeviceCapabilityMatrix(
        generatedAtMs = 1L,
        deviceIdentity = DeviceIdentity(
            manufacturer = "TestOEM",
            brand = "test",
            model = "CameraPro",
            codename = "pro",
            product = "pro",
            hardware = "pro",
            board = "pro",
            socModel = "SoC",
            androidVersion = "15",
            apiLevel = 35,
            buildId = "TEST",
            buildDisplay = "TEST",
            buildFingerprint = "test/pro:15",
            cameraIds = listOf(profile.cameraId),
            detectedAtMs = 1L
        ),
        cameras = listOf(profile),
        primaryRearCameraId = profile.cameraId,
        primaryFrontCameraId = null,
        calibrationSummary = CalibrationSummary(0.9f, 5, 10, 0, 1, 1L)
    )

    private fun testProfile(
        manualSupported: Boolean = true,
        flashAvailable: Boolean = true,
        maxFrameNs: Long = 500_000_000L, // 0.5s ceiling
        extensions: List<String> = listOf("HDR", "NIGHT", "BOKEH")
    ): CameraHardwareProfile {
        val mStatus = if (manualSupported) CapabilityStatus.REPORTED else CapabilityStatus.UNAVAILABLE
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
                maxDigitalZoom = CapabilityEntry(10.0f, CapabilityStatus.REPORTED),
                zoomRatioRange = CapabilityEntry(FloatRangeSpec(0.6f, 10.0f), CapabilityStatus.REPORTED),
                isLogicalMultiCamera = CapabilityEntry(true, CapabilityStatus.REPORTED),
                physicalCameraIds = CapabilityEntry(listOf("2", "3"), CapabilityStatus.REPORTED)
            ),
            photoCapabilities = PhotoCapabilities(
                manualSensor = CapabilityEntry(manualSupported, mStatus),
                manualPostProcessing = CapabilityEntry(manualSupported, mStatus),
                readSensorSettings = CapabilityEntry(true, CapabilityStatus.REPORTED),
                rawCapture = CapabilityEntry(true, CapabilityStatus.REPORTED),
                burstCapture = CapabilityEntry(true, CapabilityStatus.REPORTED),
                aeModeOff = CapabilityEntry(manualSupported, mStatus),
                aeModes = CapabilityEntry(
                    listOf(
                        CameraMetadata.CONTROL_AE_MODE_OFF,
                        CameraMetadata.CONTROL_AE_MODE_ON,
                        CameraMetadata.CONTROL_AE_MODE_ON_ALWAYS_FLASH
                    ),
                    CapabilityStatus.REPORTED
                ),
                afModes = CapabilityEntry(
                    listOf(
                        CameraMetadata.CONTROL_AF_MODE_OFF,
                        CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE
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
                manualFocus = CapabilityEntry(true, CapabilityStatus.REPORTED),
                isoRange = CapabilityEntry(IntRangeSpec(50, 3200), mStatus),
                exposureTimeRangeNs = CapabilityEntry(LongRangeSpec(100_000L, 30_000_000_000L), mStatus),
                maxFrameDurationNs = CapabilityEntry(maxFrameNs, CapabilityStatus.REPORTED),
                exposureCompensationRange = CapabilityEntry(IntRangeSpec(-12, 12), CapabilityStatus.REPORTED),
                exposureCompensationStep = CapabilityEntry(0.333f, CapabilityStatus.REPORTED),
                flashAvailable = CapabilityEntry(
                    flashAvailable,
                    if (flashAvailable) CapabilityStatus.REPORTED else CapabilityStatus.UNAVAILABLE
                ),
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
                noiseReductionModes = CapabilityEntry(listOf(CameraMetadata.NOISE_REDUCTION_MODE_HIGH_QUALITY), CapabilityStatus.REPORTED),
                edgeModes = CapabilityEntry(listOf(CameraMetadata.EDGE_MODE_HIGH_QUALITY), CapabilityStatus.REPORTED),
                tonemapModes = CapabilityEntry(listOf(CameraMetadata.TONEMAP_MODE_HIGH_QUALITY), CapabilityStatus.REPORTED),
                hotPixelModes = CapabilityEntry(emptyList(), CapabilityStatus.UNAVAILABLE),
                shadingModes = CapabilityEntry(emptyList(), CapabilityStatus.UNAVAILABLE),
                supportedExtensions = CapabilityEntry(
                    extensions,
                    if (extensions.isNotEmpty()) CapabilityStatus.REPORTED else CapabilityStatus.UNAVAILABLE
                )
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

    @Test
    fun `shot engine contains all 36 unique presets across 6 categories and 8 modifiers`() {
        val presets = ShotPresetEngine.allPresets
        assertEquals(36, presets.size)
        assertEquals(36, presets.map { it.id }.distinct().size)
        assertEquals((1..36).toList(), presets.map { it.number })
        assertEquals(6, ShotCategory.entries.size)
        assertEquals(8, ShotModifier.entries.size)

        assertEquals(6, presets.count { it.category == ShotCategory.PEOPLE })
        assertEquals(4, presets.count { it.category == ShotCategory.WILDLIFE_PETS })
        assertEquals(9, presets.count { it.category == ShotCategory.CREATIVE })
        assertEquals(9, presets.count { it.category == ShotCategory.NIGHT_SKY })
        assertEquals(5, presets.count { it.category == ShotCategory.LANDSCAPE_CITY })
        assertEquals(3, presets.count { it.category == ShotCategory.LIFESTYLE })
    }

    @Test
    fun `rule 1 hardware limitations override every modifier`() {
        val portrait = ShotPresetEngine.presetById("portrait")!!
        val limitedProfile = testProfile(manualSupported = false, flashAvailable = false)

        val disabled = ShotPresetEngine.computeDisabledModifiers(portrait, limitedProfile)
        assertTrue(ShotModifier.SHUTTER_DRAG in disabled)
        assertTrue(ShotModifier.DIRECT_FLASH in disabled)

        val flashOutcome = ShotPresetEngine.toggleModifier(
            ShotModifier.DIRECT_FLASH,
            emptySet(),
            portrait,
            limitedProfile
        )
        assertFalse(ShotModifier.DIRECT_FLASH in flashOutcome.activeModifiers)
        assertNotNull(flashOutcome.toastMessage)
    }

    @Test
    fun `rule 2 tripod and handheld are mutually exclusive and last selection wins with toast`() {
        val landscape = ShotPresetEngine.presetById("landscape")!!
        val profile = testProfile()

        val step1 = ShotPresetEngine.toggleModifier(ShotModifier.HANDHELD, emptySet(), landscape, profile)
        assertTrue(ShotModifier.HANDHELD in step1.activeModifiers)
        assertNull(step1.toastMessage)

        val step2 = ShotPresetEngine.toggleModifier(ShotModifier.TRIPOD, step1.activeModifiers, landscape, profile)
        assertTrue(ShotModifier.TRIPOD in step2.activeModifiers)
        assertFalse(ShotModifier.HANDHELD in step2.activeModifiers)
        assertNotNull(step2.toastMessage)

        val step3 = ShotPresetEngine.toggleModifier(ShotModifier.HANDHELD, step2.activeModifiers, landscape, profile)
        assertTrue(ShotModifier.HANDHELD in step3.activeModifiers)
        assertFalse(ShotModifier.TRIPOD in step3.activeModifiers)
        assertNotNull(step3.toastMessage)
    }

    @Test
    fun `rule 3 shutter drag is strictly disabled for birds sports wildlife and pets`() {
        val profile = testProfile(manualSupported = true, flashAvailable = true)
        val blockedIds = listOf("birds_in_flight", "sports_action", "wildlife", "pets")

        blockedIds.forEach { id ->
            val preset = ShotPresetEngine.presetById(id)!!
            val disabled = ShotPresetEngine.computeDisabledModifiers(preset, profile)
            assertTrue("Expected SHUTTER_DRAG disabled for $id", ShotModifier.SHUTTER_DRAG in disabled)

            val outcome = ShotPresetEngine.toggleModifier(ShotModifier.SHUTTER_DRAG, emptySet(), preset, profile)
            assertFalse(ShotModifier.SHUTTER_DRAG in outcome.activeModifiers)
            assertNotNull(outcome.toastMessage)
        }
    }

    @Test
    fun `rule 4 direct flash is strictly disabled for light trail milky way fireworks and moon`() {
        val profile = testProfile(manualSupported = true, flashAvailable = true)
        val blockedIds = listOf("light_trail", "milky_way", "fireworks", "moon")

        blockedIds.forEach { id ->
            val preset = ShotPresetEngine.presetById(id)!!
            val disabled = ShotPresetEngine.computeDisabledModifiers(preset, profile)
            assertTrue("Expected DIRECT_FLASH disabled for $id", ShotModifier.DIRECT_FLASH in disabled)

            val outcome = ShotPresetEngine.toggleModifier(ShotModifier.DIRECT_FLASH, emptySet(), preset, profile)
            assertFalse(ShotModifier.DIRECT_FLASH in outcome.activeModifiers)
            assertNotNull(outcome.toastMessage)
        }
    }

    @Test
    fun `resolveShot adapts milky way shutter to hardware maxFrameDurationNs and enforces tripod OIS off`() {
        val milkyWay = ShotPresetEngine.presetById("milky_way")!!
        val profile = testProfile(manualSupported = true, maxFrameNs = 500_000_000L)
        val compatibilityEngine = CameraCompatibilityEngine()

        val resolved = ShotPresetEngine.resolveShot(
            preset = milkyWay,
            requestedModifiers = setOf(ShotModifier.TRIPOD, ShotModifier.DIRECT_FLASH),
            matrix = testMatrix(profile),
            profile = profile,
            exposureController = ExposureController(),
            compatibilityEngine = compatibilityEngine,
            currentRawEnabled = false
        )

        // Direct Flash must be stripped out by Rule 4
        assertFalse(ShotModifier.DIRECT_FLASH in resolved.activeModifiers)
        assertEquals(FlashMode.OFF, resolved.settings.flashMode)

        // Shutter must be clamped to maxFrameDurationNs (0.5s) and flagged ADAPTED
        assertEquals(500_000_000L, resolved.settings.exposureTimeNs)
        assertEquals(ShotCompatibilityLevel.ADAPTED, resolved.compatibility.level)

        // Tripod modifier disables OIS
        assertFalse(resolved.sensorProcessing.preferOis)
    }

    @Test
    fun `resolveShot applies 9_16 crop modifier and Layer A extension checks`() {
        val portrait = ShotPresetEngine.presetById("portrait")!!
        val profileNoExt = testProfile(extensions = emptyList())
        val compatibilityEngine = CameraCompatibilityEngine()
        val processingEngine = CameraProcessingEngine()

        val resolved = ShotPresetEngine.resolveShot(
            preset = portrait,
            requestedModifiers = setOf(ShotModifier.CROP_9_16, ShotModifier.BOKEH),
            matrix = testMatrix(profileNoExt),
            profile = profileNoExt,
            exposureController = ExposureController(),
            compatibilityEngine = compatibilityEngine,
            currentRawEnabled = false
        )

        assertEquals(AspectRatioMode.RATIO_9_16, resolved.settings.aspectRatio)
        assertEquals(ShotGuideOverlay.SOCIAL_SAFE_9_16, resolved.guideOverlay)

        // Layer A must not report unsupported BOKEH extension on a profile without extensions
        val layerANoExt = processingEngine.resolveLayerAExtension(LayerAExtensionPreference.BOKEH, profileNoExt)
        assertFalse(layerANoExt.isSupportedByHardware)
        assertNull(layerANoExt.resolvedExtensionName)

        // Layer A returns BOKEH when reported by hardware profile
        val profileWithExt = testProfile(extensions = listOf("BOKEH", "HDR"))
        val layerAWithExt = processingEngine.resolveLayerAExtension(LayerAExtensionPreference.BOKEH, profileWithExt)
        assertTrue(layerAWithExt.isSupportedByHardware)
        assertEquals("BOKEH", layerAWithExt.resolvedExtensionName)
    }
}
