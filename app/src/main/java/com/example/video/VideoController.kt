package com.example.video

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Rect
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.hardware.camera2.params.ColorSpaceTransform
import android.hardware.camera2.params.TonemapCurve
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Range
import android.util.Rational
import android.view.Surface
import com.example.camera.AutoFitTextureView
import com.example.camera.ExposureTelemetry
import com.example.hardware.CameraHardwareProfile
import com.example.hardware.CameraRequestedSettings
import com.example.hardware.FlashMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

enum class VideoRecordingPhase {
    IDLE,
    PREPARING,
    RECORDING,
    PAUSED,
    STOPPING
}

data class VideoRecordingState(
    val phase: VideoRecordingPhase = VideoRecordingPhase.IDLE,
    val elapsedMs: Long = 0L,
    val lastSavedUri: Uri? = null,
    val health: RecordingHealthSnapshot = RecordingHealthSnapshot(),
    val statusMessage: String? = null,
    val isPauseSupported: Boolean = true
) {
    val isActive: Boolean get() = phase == VideoRecordingPhase.RECORDING || phase == VideoRecordingPhase.PAUSED
    val isLockedForConfig: Boolean get() = phase != VideoRecordingPhase.IDLE
}

/**
 * Native Camera2 + MediaRecorder cinematography engine running on its own dedicated
 * background HandlerThread. Manages validated Preview + Recorder surface sessions,
 * pause/resume, 180° shutter / manual video controls, thermal & battery monitoring,
 * and atomic MediaStore output in Movies/VijaysView.
 */
class VideoController(
    private val context: Context,
    private val metadataManager: VideoMetadataManager,
    private val processingEngine: VideoProcessingEngine,
    private val audioController: AudioRecordingController,
    private val onTelemetryUpdate: (ExposureTelemetry) -> Unit,
    private val onRecordingFinished: (Uri?, String?) -> Unit
) {
    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _recordingState = MutableStateFlow(VideoRecordingState())
    val recordingState: StateFlow<VideoRecordingState> = _recordingState.asStateFlow()

    private var backgroundThread: HandlerThread? = null
    private var backgroundHandler: Handler? = null

    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var mediaRecorder: MediaRecorder? = null
    private var pendingOutput: PendingVideoOutput? = null

    private var activeProfile: CameraHardwareProfile? = null
    private var activeCharacteristics: CameraCharacteristics? = null
    private var activeVideoConfig: ResolvedVideoConfig? = null
    private var activeSettings: CameraRequestedSettings? = null
    private var activeTextureView: AutoFitTextureView? = null
    private var displayRotation: Int = Surface.ROTATION_0
    private var recordWithAudio: Boolean = true

    private var timerJob: Job? = null
    private var recordingAccumulatedMs: Long = 0L
    private var segmentStartElapsedMs: Long = 0L
    private var lastTelemetryPushMs: Long = 0L

    private fun startBackgroundThread() {
        if (backgroundThread != null) return
        backgroundThread = HandlerThread("VijaysView-Video2").also {
            it.start()
            backgroundHandler = Handler(it.looper)
        }
    }

    private fun stopBackgroundThread() {
        val thread = backgroundThread ?: return
        backgroundThread = null
        backgroundHandler = null
        thread.quitSafely()
        runCatching { thread.join(600L) }
    }

    @SuppressLint("MissingPermission")
    fun startRecording(
        textureView: AutoFitTextureView,
        profile: CameraHardwareProfile,
        videoConfig: ResolvedVideoConfig,
        settings: CameraRequestedSettings,
        rotation: Int,
        withAudio: Boolean
    ) {
        if (_recordingState.value.phase != VideoRecordingPhase.IDLE) return

        val health = processingEngine.inspectDeviceHealth()
        if (health.thermalLevel.shouldStop) {
            _recordingState.update {
                it.copy(health = health, statusMessage = health.thermalLevel.label)
            }
            onRecordingFinished(null, health.thermalLevel.label)
            return
        }

        _recordingState.update {
            it.copy(
                phase = VideoRecordingPhase.PREPARING,
                elapsedMs = 0L,
                health = health,
                statusMessage = "Preparing ${videoConfig.resolutionTier.label} ${videoConfig.fps}fps…"
            )
        }

        activeTextureView = textureView
        activeProfile = profile
        activeVideoConfig = videoConfig
        activeSettings = settings
        displayRotation = rotation
        recordWithAudio = withAudio && audioController.hasAudioPermission() && !audioController.state.value.isMuted

        startBackgroundThread()
        val handler = backgroundHandler ?: return

        handler.post {
            try {
                audioController.stopPreviewMonitoring()
                activeCharacteristics = cameraManager.getCameraCharacteristics(profile.cameraId)

                val output = metadataManager.createPendingVideoOutput(
                    profileId = videoConfig.profileId,
                    fps = videoConfig.fps
                ) ?: throw IllegalStateException("Unable to open Movies/VijaysView output")
                pendingOutput = output

                val recorder = configureMediaRecorder(
                    output = output,
                    profile = profile,
                    videoConfig = videoConfig,
                    rotation = rotation,
                    enableAudio = recordWithAudio
                )
                mediaRecorder = recorder

                cameraManager.openCamera(
                    profile.cameraId,
                    object : CameraDevice.StateCallback() {
                        override fun onOpened(camera: CameraDevice) {
                            cameraDevice = camera
                            createRecordingSession(camera, recorder, textureView, profile, videoConfig, settings)
                        }

                        override fun onDisconnected(camera: CameraDevice) {
                            camera.close()
                            cameraDevice = null
                            abortFailedRecording("Camera disconnected during recording")
                        }

                        override fun onError(camera: CameraDevice, error: Int) {
                            camera.close()
                            cameraDevice = null
                            abortFailedRecording("Camera hardware error ($error)")
                        }
                    },
                    handler
                )
            } catch (t: Throwable) {
                abortFailedRecording("Video setup failed: ${t.message ?: "unsupported configuration"}")
            }
        }
    }

    private fun configureMediaRecorder(
        output: PendingVideoOutput,
        profile: CameraHardwareProfile,
        videoConfig: ResolvedVideoConfig,
        rotation: Int,
        enableAudio: Boolean
    ): MediaRecorder {
        val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }

        val audioState = audioController.state.value
        if (enableAudio) {
            recorder.setAudioSource(audioState.selectedSource.mediaRecorderSource)
        }
        recorder.setVideoSource(MediaRecorder.VideoSource.SURFACE)
        recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)

        if (output.parcelFileDescriptor != null) {
            recorder.setOutputFile(output.parcelFileDescriptor.fileDescriptor)
        } else if (output.legacyFile != null) {
            recorder.setOutputFile(output.legacyFile.absolutePath)
        }

        recorder.setVideoEncodingBitRate(videoConfig.bitrateBps)
        recorder.setVideoFrameRate(videoConfig.fps)
        recorder.setVideoSize(videoConfig.videoSize.width, videoConfig.videoSize.height)
        recorder.setVideoEncoder(videoConfig.codec.recorderEncoder)

        if (enableAudio) {
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            recorder.setAudioEncodingBitRate(audioState.bitRateBps)
            recorder.setAudioSamplingRate(audioState.sampleRateHz)
            recorder.setAudioChannels(if (audioState.isStereo) 2 else 1)
        }

        val orientationHint = computeVideoOrientationDegrees(
            sensorOrientation = profile.lensProfile.sensorOrientation,
            isFrontFacing = profile.lensProfile.lensFacing == CameraCharacteristics.LENS_FACING_FRONT,
            displayRotation = rotation
        )
        recorder.setOrientationHint(orientationHint)

        recorder.setOnErrorListener { _, what, _ ->
            stopRecordingInternal(errorNote = "Recorder error ($what)")
        }

        recorder.prepare()
        return recorder
    }

    @Suppress("DEPRECATION")
    private fun createRecordingSession(
        camera: CameraDevice,
        recorder: MediaRecorder,
        textureView: AutoFitTextureView,
        profile: CameraHardwareProfile,
        videoConfig: ResolvedVideoConfig,
        settings: CameraRequestedSettings
    ) {
        val handler = backgroundHandler ?: return
        val surfaceTexture = textureView.surfaceTexture
        if (surfaceTexture == null) {
            abortFailedRecording("Preview surface unavailable")
            return
        }

        // Match preview buffer size cleanly to video aspect ratio
        val previewW = minOf(videoConfig.videoSize.width, 1920)
        val previewH = minOf(videoConfig.videoSize.height, 1080)
        surfaceTexture.setDefaultBufferSize(previewW, previewH)

        val previewSurface = Surface(surfaceTexture)
        val recorderSurface = recorder.surface

        runCatching {
            val builder = camera.createCaptureRequest(CameraDevice.TEMPLATE_RECORD).apply {
                addTarget(previewSurface)
                addTarget(recorderSurface)
                applyVideoRequestParameters(this, profile, videoConfig, settings)
            }

            camera.createCaptureSession(
                listOf(previewSurface, recorderSurface),
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(session: CameraCaptureSession) {
                        if (cameraDevice == null) return
                        captureSession = session
                        runCatching {
                            session.setRepeatingRequest(builder.build(), videoCaptureCallback, handler)
                            recorder.start()
                            recordingAccumulatedMs = 0L
                            segmentStartElapsedMs = SystemClock.elapsedRealtime()
                            _recordingState.update {
                                it.copy(
                                    phase = VideoRecordingPhase.RECORDING,
                                    elapsedMs = 0L,
                                    statusMessage = null
                                )
                            }
                            if (recordWithAudio) {
                                audioController.attachLiveRecorderMeter { mediaRecorder }
                            }
                            startTimerAndHealthLoop()
                        }.onFailure { err ->
                            abortFailedRecording("Could not start recording: ${err.message}")
                        }
                    }

                    override fun onConfigureFailed(session: CameraCaptureSession) {
                        abortFailedRecording("Hardware rejected ${videoConfig.resolutionTier.label} ${videoConfig.fps}fps stream")
                    }
                },
                handler
            )
        }.onFailure { err ->
            abortFailedRecording("Capture session error: ${err.message}")
        }
    }

    fun updateLiveVideoSettings(settings: CameraRequestedSettings) {
        activeSettings = settings
        val camera = cameraDevice ?: return
        val session = captureSession ?: return
        val profile = activeProfile ?: return
        val videoConfig = activeVideoConfig ?: return
        val tv = activeTextureView ?: return
        val recorder = mediaRecorder ?: return
        val handler = backgroundHandler ?: return
        val st = tv.surfaceTexture ?: return

        if (!_recordingState.value.isActive) return

        handler.post {
            runCatching {
                val builder = camera.createCaptureRequest(CameraDevice.TEMPLATE_RECORD).apply {
                    addTarget(Surface(st))
                    addTarget(recorder.surface)
                    applyVideoRequestParameters(this, profile, videoConfig, settings)
                }
                session.setRepeatingRequest(builder.build(), videoCaptureCallback, handler)
            }
        }
    }

    fun togglePauseResume() {
        val current = _recordingState.value.phase
        val handler = backgroundHandler ?: return
        val recorder = mediaRecorder ?: return

        handler.post {
            when (current) {
                VideoRecordingPhase.RECORDING -> {
                    runCatching {
                        recorder.pause()
                        recordingAccumulatedMs += (SystemClock.elapsedRealtime() - segmentStartElapsedMs).coerceAtLeast(0L)
                        _recordingState.update {
                            it.copy(
                                phase = VideoRecordingPhase.PAUSED,
                                elapsedMs = recordingAccumulatedMs,
                                statusMessage = "Recording paused"
                            )
                        }
                    }.onFailure {
                        _recordingState.update { it.copy(statusMessage = "Pause unsupported on this codec") }
                    }
                }
                VideoRecordingPhase.PAUSED -> {
                    runCatching {
                        recorder.resume()
                        segmentStartElapsedMs = SystemClock.elapsedRealtime()
                        _recordingState.update {
                            it.copy(
                                phase = VideoRecordingPhase.RECORDING,
                                statusMessage = null
                            )
                        }
                    }.onFailure {
                        _recordingState.update { it.copy(statusMessage = "Resume failed") }
                    }
                }
                else -> Unit
            }
        }
    }

    fun stopRecording() {
        val phase = _recordingState.value.phase
        if (phase == VideoRecordingPhase.IDLE || phase == VideoRecordingPhase.STOPPING) return
        val handler = backgroundHandler ?: return
        handler.post {
            stopRecordingInternal(errorNote = null)
        }
    }

    private fun stopRecordingInternal(errorNote: String?) {
        val wasRecording = _recordingState.value.phase == VideoRecordingPhase.RECORDING
        val totalDurationMs = if (wasRecording) {
            recordingAccumulatedMs + (SystemClock.elapsedRealtime() - segmentStartElapsedMs).coerceAtLeast(0L)
        } else {
            recordingAccumulatedMs
        }

        _recordingState.update { it.copy(phase = VideoRecordingPhase.STOPPING) }
        timerJob?.cancel()
        timerJob = null
        audioController.detachLiveRecorderMeter()

        runCatching { captureSession?.stopRepeating() }
        runCatching { captureSession?.abortCaptures() }
        runCatching { captureSession?.close() }
        captureSession = null

        val recorder = mediaRecorder
        mediaRecorder = null
        val stopSucceeded = runCatching {
            recorder?.stop()
            true
        }.getOrDefault(false)
        runCatching { recorder?.reset() }
        runCatching { recorder?.release() }

        runCatching { cameraDevice?.close() }
        cameraDevice = null

        val output = pendingOutput
        pendingOutput = null

        val savedUri = if (stopSucceeded && output != null && totalDurationMs >= 300L) {
            metadataManager.finalizePendingOutput(output, totalDurationMs)
        } else {
            metadataManager.cleanupFailedOutput(output)
            null
        }

        _recordingState.update {
            it.copy(
                phase = VideoRecordingPhase.IDLE,
                elapsedMs = 0L,
                lastSavedUri = savedUri ?: it.lastSavedUri,
                statusMessage = errorNote
            )
        }

        stopBackgroundThread()
        val message = when {
            errorNote != null -> errorNote
            savedUri != null -> "Saved video (${formatDuration(totalDurationMs)}) to Movies/VijaysView"
            else -> "Recording too short — discarded cleanly"
        }
        onRecordingFinished(savedUri, message)
    }

    private fun abortFailedRecording(reason: String) {
        timerJob?.cancel()
        timerJob = null
        audioController.detachLiveRecorderMeter()

        runCatching { captureSession?.close() }
        captureSession = null
        runCatching { mediaRecorder?.reset() }
        runCatching { mediaRecorder?.release() }
        mediaRecorder = null
        runCatching { cameraDevice?.close() }
        cameraDevice = null

        metadataManager.cleanupFailedOutput(pendingOutput)
        pendingOutput = null

        _recordingState.update {
            it.copy(
                phase = VideoRecordingPhase.IDLE,
                elapsedMs = 0L,
                statusMessage = reason
            )
        }
        stopBackgroundThread()
        onRecordingFinished(null, reason)
    }

    private fun startTimerAndHealthLoop() {
        timerJob?.cancel()
        timerJob = scope.launch {
            var tick = 0
            while (isActive && _recordingState.value.isActive) {
                if (_recordingState.value.phase == VideoRecordingPhase.RECORDING) {
                    val elapsed = recordingAccumulatedMs + (SystemClock.elapsedRealtime() - segmentStartElapsedMs).coerceAtLeast(0L)
                    _recordingState.update { it.copy(elapsedMs = elapsed) }
                }
                if (tick % 10 == 0) {
                    val health = processingEngine.inspectDeviceHealth()
                    _recordingState.update { it.copy(health = health) }
                    if (health.thermalLevel.shouldStop) {
                        backgroundHandler?.post {
                            stopRecordingInternal(errorNote = health.thermalLevel.label)
                        }
                        break
                    }
                }
                tick++
                delay(250L)
            }
        }
    }

    private fun applyVideoRequestParameters(
        builder: CaptureRequest.Builder,
        profile: CameraHardwareProfile,
        videoConfig: ResolvedVideoConfig,
        settings: CameraRequestedSettings
    ) {
        val photo = profile.photoCapabilities
        builder.set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO)

        // Lock FPS target cleanly within hardware-supported AE FPS ranges
        val supportedRanges = profile.videoCapabilities.supportedFpsRanges.value
        val exactRange = supportedRanges.firstOrNull { it.min == videoConfig.fps && it.max == videoConfig.fps }
            ?: supportedRanges.firstOrNull { it.max == videoConfig.fps }
        if (exactRange != null) {
            builder.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, Range(exactRange.min, exactRange.max))
        }

        // Exposure: Manual ISO + 180° shutter or Auto AE with EV/Lock
        if (settings.isManualExposure && photo.canUseManualExposure &&
            settings.iso != null && settings.exposureTimeNs != null
        ) {
            val clampedExp = VideoExposureController.clampVideoShutterNs(settings.exposureTimeNs, videoConfig.fps, profile)
            builder.set(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_OFF)
            builder.set(CaptureRequest.SENSOR_SENSITIVITY, settings.iso)
            builder.set(CaptureRequest.SENSOR_EXPOSURE_TIME, clampedExp)
            builder.set(CaptureRequest.SENSOR_FRAME_DURATION, 1_000_000_000L / videoConfig.fps.coerceAtLeast(1))
        } else {
            builder.set(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_ON)
            if (photo.exposureCompensationRange.value?.hasRange == true) {
                builder.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, settings.exposureCompensationIndex)
            }
            if (photo.aeLockAvailable.value) {
                builder.set(CaptureRequest.CONTROL_AE_LOCK, settings.aeLock)
            }
        }

        // Torch support during video capture
        if (photo.flashAvailable.value) {
            builder.set(
                CaptureRequest.FLASH_MODE,
                if (settings.flashMode == FlashMode.TORCH) CameraMetadata.FLASH_MODE_TORCH
                else CameraMetadata.FLASH_MODE_OFF
            )
        }

        // Focus: Manual focus or Continuous Video AF
        if (settings.isManualFocus && photo.manualFocus.value && settings.focusDistanceDiopters != null) {
            builder.set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_OFF)
            builder.set(CaptureRequest.LENS_FOCUS_DISTANCE, settings.focusDistanceDiopters)
        } else {
            val afMode = when {
                photo.afModes.value.contains(CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_VIDEO) ->
                    CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_VIDEO
                photo.afModes.value.contains(CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE) ->
                    CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE
                else -> photo.afModes.value.firstOrNull() ?: CameraMetadata.CONTROL_AF_MODE_OFF
            }
            builder.set(CaptureRequest.CONTROL_AF_MODE, afMode)
        }

        // White Balance
        if (photo.awbModes.value.contains(settings.awbMode)) {
            builder.set(CaptureRequest.CONTROL_AWB_MODE, settings.awbMode)
        }
        if (photo.awbLockAvailable.value) {
            builder.set(CaptureRequest.CONTROL_AWB_LOCK, settings.awbLock)
        }

        // Zoom
        val zoomRange = profile.lensProfile.zoomRatioRange.value
        val clampedZoom = settings.zoomRatio.coerceIn(zoomRange.min, zoomRange.max)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.set(CaptureRequest.CONTROL_ZOOM_RATIO, clampedZoom)
        } else if (clampedZoom > 1.01f) {
            val activeArray = activeCharacteristics?.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)
            if (activeArray != null) {
                val cropW = (activeArray.width() / clampedZoom).roundToInt().coerceAtLeast(1)
                val cropH = (activeArray.height() / clampedZoom).roundToInt().coerceAtLeast(1)
                val left = (activeArray.width() - cropW) / 2
                val top = (activeArray.height() - cropH) / 2
                builder.set(CaptureRequest.SCALER_CROP_REGION, Rect(left, top, left + cropW, top + cropH))
            }
        }

        // Stabilization (OIS / EIS / Preview Stab)
        VideoStabilizationEngine.applyToCaptureRequest(builder, videoConfig.stabilizationMode, profile)

        // Flat Log Video hardware-verified flat tonemap, edge, NR, and desaturated color matrix
        videoConfig.flatLogConfig?.let { flat ->
            applyFlatLogCaptureParameters(builder, flat)
        }
    }

    private fun applyFlatLogCaptureParameters(
        builder: CaptureRequest.Builder,
        flat: FlatLogHardwareConfig
    ) {
        runCatching {
            if (flat.useFlatLogCurve) {
                // Gentle log-inspired low-contrast tonemap curve: lifts deep shadows, rolls off highlights
                val curve = floatArrayOf(
                    0.00f, 0.04f,
                    0.06f, 0.16f,
                    0.18f, 0.34f,
                    0.35f, 0.50f,
                    0.55f, 0.65f,
                    0.78f, 0.79f,
                    1.00f, 0.92f
                )
                builder.set(CaptureRequest.TONEMAP_MODE, CameraMetadata.TONEMAP_MODE_CONTRAST_CURVE)
                builder.set(CaptureRequest.TONEMAP_CURVE, TonemapCurve(curve, curve, curve))
            } else if (flat.tonemapMode != null) {
                builder.set(CaptureRequest.TONEMAP_MODE, flat.tonemapMode)
            }

            flat.edgeMode?.let { mode ->
                builder.set(CaptureRequest.EDGE_MODE, mode)
            }
            flat.noiseReductionMode?.let { mode ->
                builder.set(CaptureRequest.NOISE_REDUCTION_MODE, mode)
            }

            if (flat.useFlatColorMatrix) {
                // Mild flat desaturation matrix (~0.70 saturation, exact neutral row sum = 100/100)
                val flatMatrix = ColorSpaceTransform(
                    arrayOf(
                        Rational(79, 100), Rational(18, 100), Rational(3, 100),
                        Rational(9, 100), Rational(88, 100), Rational(3, 100),
                        Rational(9, 100), Rational(18, 100), Rational(73, 100)
                    )
                )
                builder.set(
                    CaptureRequest.COLOR_CORRECTION_MODE,
                    CameraMetadata.COLOR_CORRECTION_MODE_TRANSFORM_MATRIX
                )
                builder.set(CaptureRequest.COLOR_CORRECTION_TRANSFORM, flatMatrix)
            }
        }
    }

    private val videoCaptureCallback = object : CameraCaptureSession.CaptureCallback() {
        override fun onCaptureCompleted(
            session: CameraCaptureSession,
            request: CaptureRequest,
            result: TotalCaptureResult
        ) {
            val now = System.currentTimeMillis()
            if (now - lastTelemetryPushMs < 150L) return
            lastTelemetryPushMs = now
            val iso = result.get(CaptureResult.SENSOR_SENSITIVITY)
            val exp = result.get(CaptureResult.SENSOR_EXPOSURE_TIME)
            val focus = result.get(CaptureResult.LENS_FOCUS_DISTANCE)
            val aeState = result.get(CaptureResult.CONTROL_AE_STATE)
            val afState = result.get(CaptureResult.CONTROL_AF_STATE)
            onTelemetryUpdate(
                ExposureTelemetry(
                    confirmedIso = iso,
                    confirmedExposureTimeNs = exp,
                    confirmedFocusDistanceDiopters = focus,
                    confirmedAeState = aeState,
                    confirmedAfState = afState
                )
            )
        }
    }

    fun release() {
        if (_recordingState.value.isActive) {
            stopRecording()
        } else {
            timerJob?.cancel()
            audioController.release()
            stopBackgroundThread()
        }
    }

    companion object {
        fun computeVideoOrientationDegrees(
            sensorOrientation: Int,
            isFrontFacing: Boolean,
            displayRotation: Int
        ): Int {
            val surfaceDegrees = when (displayRotation) {
                Surface.ROTATION_90 -> 90
                Surface.ROTATION_180 -> 180
                Surface.ROTATION_270 -> 270
                else -> 0
            }
            return if (isFrontFacing) {
                (sensorOrientation + surfaceDegrees) % 360
            } else {
                (sensorOrientation - surfaceDegrees + 360) % 360
            }
        }

        fun formatDuration(ms: Long): String {
            val totalSec = (ms / 1000L).coerceAtLeast(0L)
            val mins = totalSec / 60L
            val secs = totalSec % 60L
            return String.format(java.util.Locale.US, "%02d:%02d", mins, secs)
        }
    }
}
