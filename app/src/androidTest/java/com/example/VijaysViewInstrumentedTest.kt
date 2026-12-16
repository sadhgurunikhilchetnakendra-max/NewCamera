package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.Build
import android.view.Surface
import androidx.core.content.ContextCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.camera.AutoFitTextureView
import com.example.camera.CameraController
import com.example.camera.ExposureController
import com.example.hardware.AspectRatioMode
import com.example.hardware.CameraHardwareProfiler
import com.example.hardware.CameraRequestedSettings
import com.example.hardware.SizeSpec
import com.example.hardware.StreamConfigurationEngine
import com.example.util.CameraPermissionState
import com.example.util.MediaStoreRepository
import com.example.util.PermissionManager
import com.example.video.AudioRecordingController
import com.example.video.CinemaProfileId
import com.example.video.VideoAudioSource
import com.example.video.VideoController
import com.example.video.VideoMetadataManager
import com.example.video.VideoProcessingEngine
import com.example.video.VideoProfileEngine
import com.example.video.VideoRecordingPhase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

/**
 * AndroidX instrumentation tests for Vijay's View covering:
 * 1. Permission handling flows
 * 2. Camera hardware enumeration, open/close lifecycle safety, and preview surface setup
 * 3. Photo capture and MediaStore saving verification
 * 4. Front/rear camera switching without resource leaks
 * 5. Video and audio recording start/stop lifecycle
 * 6. Incoming ACTION_SEND image MIME share intent handling for OverlayCanvas
 */
@RunWith(AndroidJUnit4::class)
class VijaysViewInstrumentedTest {

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    // -------------------------------------------------------------------------
    // 1. Permission Handling Flows
    // -------------------------------------------------------------------------

    @Test
    fun permissionHandlingFlows_evaluateCameraAndAudioStatesAndSettingsIntent() {
        val manager = PermissionManager(context)

        val cameraGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        assertEquals(cameraGranted, manager.isCameraGranted())

        val audioGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        assertEquals(audioGranted, manager.isRecordAudioGranted())

        val evaluatedCamera = manager.evaluateCameraPermissionState(null)
        if (cameraGranted) {
            assertEquals(CameraPermissionState.GRANTED, evaluatedCamera)
        } else {
            assertTrue(
                evaluatedCamera == CameraPermissionState.NOT_REQUESTED ||
                    evaluatedCamera == CameraPermissionState.PERMANENTLY_DENIED
            )
        }

        val settingsIntent = manager.createAppSettingsIntent()
        assertEquals(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, settingsIntent.action)
        assertEquals("package:${context.packageName}", settingsIntent.data?.toString())
    }

    // -------------------------------------------------------------------------
    // 2. Camera Hardware Enumeration, Open/Close Lifecycle & Preview Surface
    // -------------------------------------------------------------------------

    @Test
    fun cameraEnumeration_openCloseLifecycleSafety_andPreviewSurfaceSetup() {
        val profiler = CameraHardwareProfiler(context)
        val matrix = profiler.buildDeviceCapabilityMatrix()
        val cameraManager = context.getSystemService(CameraManager::class.java)

        assertNotNull(cameraManager)
        assertEquals(cameraManager.cameraIdList.toList(), matrix.deviceIdentity.cameraIds)

        val streamEngine = StreamConfigurationEngine()
        val exposureController = ExposureController()
        val mediaRepo = MediaStoreRepository(context)
        val controller = CameraController(
            context = context,
            streamEngine = streamEngine,
            exposureController = exposureController,
            mediaStoreRepository = mediaRepo,
            onEvent = {}
        )

        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val textureView = AutoFitTextureView(context)
            textureView.updatePreviewGeometry(SizeSpec(1920, 1080), Surface.ROTATION_0)
            controller.attachTextureView(textureView, Surface.ROTATION_0)
            controller.updateDisplayRotation(Surface.ROTATION_90)
        }

        val primaryProfile = matrix.cameras.firstOrNull()
        if (primaryProfile != null) {
            val plan = streamEngine.resolveSessionPlan(
                profile = primaryProfile,
                aspectRatio = AspectRatioMode.RATIO_4_3,
                viewportWidth = 1080,
                viewportHeight = 1920,
                requestRaw = false
            )
            assertNotNull("Expected valid Preview+JPEG stream plan on real hardware", plan)
            val settings = CameraRequestedSettings(cameraId = primaryProfile.cameraId)

            // Safe resume/pause lifecycle cycling without crashing or leaking threads
            controller.onResume(primaryProfile, settings)
            controller.onPause()
        } else {
            controller.onPause()
        }
    }

    // -------------------------------------------------------------------------
    // 3. Photo Capture & Scoped MediaStore Saving Verification
    // -------------------------------------------------------------------------

    @Test
    fun photoCaptureMediaStoreSave_writesReadableJpegAndCleansUpAtomically() = runBlocking {
        val repo = MediaStoreRepository(context)
        val bmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.rgb(255, 176, 32))
        }
        val jpegBytes = ByteArrayOutputStream().use { baos ->
            assertTrue(bmp.compress(Bitmap.CompressFormat.JPEG, 92, baos))
            baos.toByteArray()
        }
        bmp.recycle()

        val savedUri = repo.saveJpeg(
            jpegBytes = jpegBytes,
            orientationDegrees = 90,
            timestampMs = System.currentTimeMillis()
        )
        assertNotNull("Scoped MediaStore saveJpeg must return a valid Uri", savedUri)

        val uri = savedUri!!
        try {
            val openedBytes = if (uri.scheme == "file") {
                File(requireNotNull(uri.path)).readBytes()
            } else {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }
            assertNotNull(openedBytes)
            assertTrue("Saved JPEG payload must be non-empty", openedBytes!!.size >= 64)

            val exif = repo.readExifMetadata(uri)
            assertNotNull(exif)
        } finally {
            val deleted = repo.deleteMedia(uri)
            assertTrue("Test photo should be cleaned up cleanly from MediaStore", deleted)
        }
    }

    // -------------------------------------------------------------------------
    // 4. Front/Rear Camera Switching Without Resource Leaks
    // -------------------------------------------------------------------------

    @Test
    fun frontRearCameraSwitching_cyclesRepeatedlyWithoutResourceLeaks() {
        val matrix = CameraHardwareProfiler(context).buildDeviceCapabilityMatrix()
        val rear = matrix.cameras.firstOrNull { it.cameraId == matrix.primaryRearCameraId }
        val front = matrix.cameras.firstOrNull { it.cameraId == matrix.primaryFrontCameraId }
        assumeTrue("Device must expose at least one camera to test switching", rear != null || front != null)

        val controller = CameraController(
            context = context,
            streamEngine = StreamConfigurationEngine(),
            exposureController = ExposureController(),
            mediaStoreRepository = MediaStoreRepository(context),
            onEvent = {}
        )

        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            controller.attachTextureView(AutoFitTextureView(context), Surface.ROTATION_0)
        }

        val sequence = listOfNotNull(rear, front, rear, front)
        sequence.forEach { profile ->
            val settings = CameraRequestedSettings(cameraId = profile.cameraId)
            controller.onResume(profile, settings)
            controller.openOrReconfigure(profile, settings, forceSessionRecreate = true)
            controller.onPause()
        }
    }

    // -------------------------------------------------------------------------
    // 5. Video & Audio Recording Start/Stop Lifecycle
    // -------------------------------------------------------------------------

    @Test
    fun videoAndAudioRecordingLifecycle_preparesOutputManagesAudioAndStopsCleanly() {
        val profiler = CameraHardwareProfiler(context)
        val matrix = profiler.buildDeviceCapabilityMatrix()
        val videoProfileEngine = VideoProfileEngine(context)
        val metadataManager = VideoMetadataManager(context)
        val processingEngine = VideoProcessingEngine(context, metadataManager)
        val audioController = AudioRecordingController(context)

        // Inspect real MediaCodec / CamcorderProfile video capabilities
        val primary = matrix.cameras.firstOrNull()
        if (primary != null) {
            val videoCaps = videoProfileEngine.inspectCapabilities(primary)
            assertTrue("At least one video format must be available", videoCaps.formats.isNotEmpty())
            val resolved = videoProfileEngine.resolveCinemaProfile(
                CinemaProfileId.STANDARD_30,
                videoCaps,
                primary
            )
            assertTrue(resolved.bitrateBps > 0)
            assertTrue(resolved.fps > 0)
        }

        // Verify scoped Movies/VijaysView MediaStore pending creation and cleanup
        val pending = metadataManager.createPendingVideoOutput(
            profileId = CinemaProfileId.STANDARD_30,
            fps = 30,
            isTimelapse = false
        )
        assertNotNull("Scoped MediaStore pending MP4 entry should be created", pending)
        assertTrue(pending!!.displayName.endsWith(".mp4"))
        metadataManager.cleanupFailedOutput(pending)

        // Verify audio controller mute/source/release lifecycle
        audioController.configureHardwareAudio(sampleRateHz = 48000, supportsStereo = true)
        audioController.selectSource(VideoAudioSource.CAMCORDER)
        audioController.setMuted(true)
        assertTrue(audioController.state.value.isMuted)
        audioController.setMuted(false)
        assertFalse(audioController.state.value.isMuted)

        // Verify VideoController initializes IDLE and handles stop/release cleanly
        val videoController = VideoController(
            context = context,
            metadataManager = metadataManager,
            processingEngine = processingEngine,
            audioController = audioController,
            onTelemetryUpdate = {},
            onRecordingFinished = { _, _ -> }
        )
        assertEquals(VideoRecordingPhase.IDLE, videoController.recordingState.value.phase)
        videoController.stopRecording()
        assertEquals(VideoRecordingPhase.IDLE, videoController.recordingState.value.phase)
        videoController.release()
        audioController.release()
    }

    // -------------------------------------------------------------------------
    // 6. Incoming ACTION_SEND image/* Share Intent Handling for OverlayCanvas
    // -------------------------------------------------------------------------

    @Test
    fun incomingActionSendImageIntent_launchesSingleTaskMainActivitySafely() {
        // Mark onboarding completed so CameraScreen + OverlayCanvas route is immediately active
        PermissionManager(context).setOnboardingCompleted(true)

        val tempImage = File(context.cacheDir, "test_overlay_share.jpg")
        val bmp = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.DKGRAY)
        }
        FileOutputStream(tempImage).use { out ->
            bmp.compress(Bitmap.CompressFormat.JPEG, 90, out)
        }
        bmp.recycle()

        try {
            val shareIntent = Intent(context, MainActivity::class.java).apply {
                action = Intent.ACTION_SEND
                type = "image/jpeg"
                putExtra(Intent.EXTRA_STREAM, Uri.fromFile(tempImage))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            ActivityScenario.launch<MainActivity>(shareIntent).use { scenario ->
                scenario.onActivity { activity ->
                    assertEquals(Intent.ACTION_SEND, activity.intent.action)
                    assertEquals("image/jpeg", activity.intent.type)
                    val extraUri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        activity.intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        activity.intent.getParcelableExtra(Intent.EXTRA_STREAM)
                    }
                    assertNotNull("ACTION_SEND EXTRA_STREAM Uri must reach MainActivity", extraUri)
                }
            }
        } finally {
            tempImage.delete()
        }
    }
}
