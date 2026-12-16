package com.example.camera

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.ImageFormat
import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureFailure
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.hardware.camera2.params.MeteringRectangle
import android.media.Image
import android.media.ImageReader
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import android.view.TextureView
import com.example.hardware.AspectRatioMode
import com.example.hardware.CameraHardwareProfile
import com.example.hardware.CameraRequestedSettings
import com.example.hardware.FlashMode
import com.example.hardware.ResolvedSessionPlan
import com.example.hardware.StreamConfigurationEngine
import com.example.processing.PostProcessRecipe
import com.example.processing.RawProcessingEngine
import com.example.processing.SensorProcessingConfig
import com.example.util.MediaStoreRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

sealed interface CameraControllerEvent {
    data class SessionConfigured(
        val cameraId: String,
        val plan: ResolvedSessionPlan,
        val aspectRatio: AspectRatioMode
    ) : CameraControllerEvent

    data class SessionFailed(
        val cameraId: String,
        val plan: ResolvedSessionPlan,
        val aspectRatio: AspectRatioMode,
        val message: String
    ) : CameraControllerEvent

    data class CaptureResultObserved(
        val cameraId: String,
        val result: TotalCaptureResult,
        val settings: CameraRequestedSettings
    ) : CameraControllerEvent

    data class PhotoCaptured(
        val jpegUri: Uri?,
        val rawUri: Uri?,
        val processedUri: Uri? = null,
        val error: String? = null
    ) : CameraControllerEvent

    data class ErrorOccurred(val message: String) : CameraControllerEvent
    data class StateMessage(val message: String) : CameraControllerEvent
}

class CameraController(
    private val context: Context,
    private val streamEngine: StreamConfigurationEngine,
    private val exposureController: ExposureController,
    private val mediaStoreRepository: MediaStoreRepository,
    private val histogramAnalyzer: HistogramAnalyzer? = null,
    private val focusPeakingAnalyzer: FocusPeakingAnalyzer? = null,
    private val rawProcessingEngine: RawProcessingEngine? = null,
    private val onEvent: (CameraControllerEvent) -> Unit
) {
    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private val openCloseLock = Semaphore(1)
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var backgroundThread: HandlerThread? = null
    private var backgroundHandler: Handler? = null

    private var textureView: AutoFitTextureView? = null
    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var jpegImageReader: ImageReader? = null
    private var rawImageReader: ImageReader? = null
    private var yuvImageReader: ImageReader? = null

    private var activeProfile: CameraHardwareProfile? = null
    private var activeCharacteristics: CameraCharacteristics? = null
    private var currentSettings: CameraRequestedSettings? = null
    private var activePlan: ResolvedSessionPlan? = null
    private var displayRotation: Int = Surface.ROTATION_0

    @Volatile
    private var yuvAnalysisRequested: Boolean = true

    @Volatile
    private var focusPeakingEnabled: Boolean = false

    @Volatile
    private var sensorProcessingConfig: SensorProcessingConfig = SensorProcessingConfig()

    @Volatile
    private var activePostProcessRecipe: PostProcessRecipe = PostProcessRecipe()

    @Volatile
    private var activeDocumentScan: Boolean = false

    private var forceNoRawFallback: Boolean = false
    private var forceNoYuvFallback: Boolean = false
    private var retryAttempts: Int = 0
    private var isResumed: Boolean = false

    // Capture state machine
    @Volatile
    private var captureState: Int = STATE_PREVIEW

    @Volatile
    private var pendingCaptureOrientationDegrees: Int = 0

    @Volatile
    private var pendingCaptureTimestampMs: Long = 0L

    @Volatile
    private var pendingCaptureResult: TotalCaptureResult? = null

    @Volatile
    private var pendingJpegBytes: ByteArray? = null

    @Volatile
    private var pendingRawImage: Image? = null

    @Volatile
    private var expectRawForCurrentShot: Boolean = false

    private val captureSyncLock = Any()

    private val precaptureTimeoutRunnable = Runnable {
        if (captureState == STATE_WAITING_LOCK ||
            captureState == STATE_WAITING_PRECAPTURE ||
            captureState == STATE_WAITING_NON_PRECAPTURE
        ) {
            captureState = STATE_PICTURE_TAKEN
            executeStillCaptureRequest()
        }
    }

    private val surfaceTextureListener = object : TextureView.SurfaceTextureListener {
        override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
            val profile = activeProfile
            val settings = currentSettings
            if (isResumed && profile != null && settings != null) {
                openCameraInternal(profile, settings)
            }
        }

        override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
            activePlan?.let { plan ->
                textureView?.updatePreviewGeometry(plan.previewSize, displayRotation)
            }
        }

        override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean = true

        override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
    }

    fun startBackgroundThread() {
        if (backgroundThread != null) return
        val thread = HandlerThread("CameraBackground").apply { start() }
        backgroundThread = thread
        backgroundHandler = Handler(thread.looper)
    }

    fun stopBackgroundThread() {
        val thread = backgroundThread ?: return
        thread.quitSafely()
        runCatching { thread.join(1000L) }
        backgroundThread = null
        backgroundHandler = null
    }

    fun attachTextureView(view: AutoFitTextureView, rotation: Int) {
        displayRotation = rotation
        if (textureView !== view) {
            textureView = view
            view.surfaceTextureListener = surfaceTextureListener
        }
        if (view.isAvailable && isResumed) {
            val profile = activeProfile
            val settings = currentSettings
            if (profile != null && settings != null && cameraDevice == null) {
                openCameraInternal(profile, settings)
            }
        }
    }

    fun updateDisplayRotation(rotation: Int) {
        displayRotation = rotation
        activePlan?.let { plan ->
            textureView?.updatePreviewGeometry(plan.previewSize, displayRotation)
        }
    }

    fun onResume(profile: CameraHardwareProfile?, settings: CameraRequestedSettings?) {
        isResumed = true
        startBackgroundThread()
        if (profile != null && settings != null) {
            activeProfile = profile
            currentSettings = settings
            val tv = textureView
            if (tv != null && tv.isAvailable) {
                openCameraInternal(profile, settings)
            }
        }
    }

    fun onPause() {
        isResumed = false
        closeCameraInternal()
        stopBackgroundThread()
    }

    fun openOrReconfigure(
        profile: CameraHardwareProfile,
        settings: CameraRequestedSettings,
        forceSessionRecreate: Boolean = false
    ) {
        val cameraChanged = activeProfile?.cameraId != profile.cameraId
        val rawToggled = currentSettings?.rawEnabled != settings.rawEnabled
        val ratioChanged = currentSettings?.aspectRatio != settings.aspectRatio

        activeProfile = profile
        currentSettings = settings
        if (cameraChanged) {
            forceNoRawFallback = false
            forceNoYuvFallback = false
            retryAttempts = 0
            exposureController.resetMeteredBaseline()
            histogramAnalyzer?.reset()
            focusPeakingAnalyzer?.clear()
        }

        if (!isResumed) return
        startBackgroundThread()
        val tv = textureView ?: return
        if (!tv.isAvailable) return

        when {
            cameraDevice == null || cameraChanged -> {
                closeCameraInternal()
                openCameraInternal(profile, settings)
            }
            rawToggled || ratioChanged || forceSessionRecreate -> {
                backgroundHandler?.post {
                    createCaptureSessionInternal(profile, settings)
                }
            }
            else -> {
                updateRepeatingRequest(settings)
            }
        }
    }

    fun configureAnalysisAndProcessing(
        enableYuvAnalysis: Boolean,
        enableFocusPeaking: Boolean,
        sensorConfig: SensorProcessingConfig,
        postProcessRecipe: PostProcessRecipe,
        isDocumentScan: Boolean
    ) {
        val yuvChanged = yuvAnalysisRequested != enableYuvAnalysis
        yuvAnalysisRequested = enableYuvAnalysis
        focusPeakingEnabled = enableFocusPeaking
        sensorProcessingConfig = sensorConfig
        activePostProcessRecipe = postProcessRecipe
        activeDocumentScan = isDocumentScan
        if (!enableFocusPeaking) {
            focusPeakingAnalyzer?.clear()
        }
        val profile = activeProfile
        val settings = currentSettings
        if (yuvChanged && isResumed && profile != null && settings != null && cameraDevice != null) {
            backgroundHandler?.post {
                createCaptureSessionInternal(profile, settings)
            }
        }
    }

    fun updateRepeatingRequest(settings: CameraRequestedSettings) {
        currentSettings = settings
        val session = captureSession ?: return
        val device = cameraDevice ?: return
        val handler = backgroundHandler ?: return
        val tv = textureView ?: return
        val surfaceTexture = tv.surfaceTexture ?: return

        handler.post {
            runCatching {
                val previewSurface = Surface(surfaceTexture)
                val requestBuilder = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                    addTarget(previewSurface)
                    yuvImageReader?.surface?.let { addTarget(it) }
                    applySettingsToRequest(this, settings, isStillCapture = false)
                }
                session.setRepeatingRequest(requestBuilder.build(), previewCaptureCallback, handler)
            }.onFailure { err ->
                onEvent(CameraControllerEvent.ErrorOccurred("Failed updating camera parameters: ${err.message}"))
            }
        }
    }

    fun triggerTapToFocus(normalizedX: Float, normalizedY: Float) {
        val profile = activeProfile ?: return
        val settings = currentSettings ?: return
        val chars = activeCharacteristics ?: return
        val session = captureSession ?: return
        val device = cameraDevice ?: return
        val handler = backgroundHandler ?: return
        val tv = textureView ?: return
        val surfaceTexture = tv.surfaceTexture ?: return

        if (settings.isManualFocus) return
        if (profile.photoCapabilities.maxAfRegions <= 0 && profile.photoCapabilities.maxAeRegions <= 0) return

        val activeArray = chars.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE) ?: return
        val meteringRect = computeMeteringRectangle(
            normX = normalizedX.coerceIn(0f, 1f),
            normY = normalizedY.coerceIn(0f, 1f),
            sensorRect = activeArray,
            sensorOrientation = profile.lensProfile.sensorOrientation,
            isFrontFacing = profile.isFrontFacing
        )

        handler.post {
            runCatching {
                val previewSurface = Surface(surfaceTexture)
                val triggerBuilder = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                    addTarget(previewSurface)
                    applySettingsToRequest(this, settings, isStillCapture = false)
                    if (profile.photoCapabilities.maxAfRegions > 0) {
                        set(CaptureRequest.CONTROL_AF_REGIONS, arrayOf(meteringRect))
                        if (profile.photoCapabilities.afModes.value.contains(CameraMetadata.CONTROL_AF_MODE_AUTO)) {
                            set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_AUTO)
                        }
                        set(CaptureRequest.CONTROL_AF_TRIGGER, CameraMetadata.CONTROL_AF_TRIGGER_START)
                    }
                    if (profile.photoCapabilities.maxAeRegions > 0 && !settings.isManualExposure) {
                        set(CaptureRequest.CONTROL_AE_REGIONS, arrayOf(meteringRect))
                    }
                }
                session.capture(triggerBuilder.build(), previewCaptureCallback, handler)

                // Resume repeating preview keeping metering region
                val repeatBuilder = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                    addTarget(previewSurface)
                    applySettingsToRequest(this, settings, isStillCapture = false)
                    if (profile.photoCapabilities.maxAfRegions > 0) {
                        set(CaptureRequest.CONTROL_AF_REGIONS, arrayOf(meteringRect))
                    }
                    if (profile.photoCapabilities.maxAeRegions > 0 && !settings.isManualExposure) {
                        set(CaptureRequest.CONTROL_AE_REGIONS, arrayOf(meteringRect))
                    }
                }
                session.setRepeatingRequest(repeatBuilder.build(), previewCaptureCallback, handler)
            }
        }
    }

    fun captureStillPhoto(deviceRotation: Int) {
        val profile = activeProfile ?: return
        val settings = currentSettings ?: return
        val session = captureSession ?: return
        val device = cameraDevice ?: return
        val handler = backgroundHandler ?: return
        val tv = textureView ?: return
        val surfaceTexture = tv.surfaceTexture ?: return

        if (captureState != STATE_PREVIEW) return

        displayRotation = deviceRotation
        pendingCaptureOrientationDegrees = computeJpegOrientation(
            sensorOrientation = profile.lensProfile.sensorOrientation,
            deviceRotation = deviceRotation,
            isFrontFacing = profile.isFrontFacing
        )
        pendingCaptureTimestampMs = System.currentTimeMillis()
        synchronized(captureSyncLock) {
            pendingJpegBytes = null
            pendingRawImage?.close()
            pendingRawImage = null
            pendingCaptureResult = null
            expectRawForCurrentShot = activePlan?.rawSize != null && settings.rawEnabled && rawImageReader != null
        }

        handler.post {
            val supportsAfAuto = !settings.isManualFocus &&
                profile.photoCapabilities.afModes.value.any {
                    it == CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE ||
                        it == CameraMetadata.CONTROL_AF_MODE_AUTO
                }

            val needsPrecapture = !settings.isManualExposure &&
                (settings.flashMode == FlashMode.ON || settings.flashMode == FlashMode.AUTO)

            if (!supportsAfAuto && !needsPrecapture) {
                captureState = STATE_PICTURE_TAKEN
                executeStillCaptureRequest()
                return@post
            }

            runCatching {
                val previewSurface = Surface(surfaceTexture)
                val lockBuilder = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                    addTarget(previewSurface)
                    applySettingsToRequest(this, settings, isStillCapture = false)
                    if (supportsAfAuto) {
                        set(CaptureRequest.CONTROL_AF_TRIGGER, CameraMetadata.CONTROL_AF_TRIGGER_START)
                    }
                    if (needsPrecapture) {
                        set(CaptureRequest.CONTROL_AE_PRECAPTURE_TRIGGER, CameraMetadata.CONTROL_AE_PRECAPTURE_TRIGGER_START)
                    }
                }

                captureState = if (supportsAfAuto) STATE_WAITING_LOCK else STATE_WAITING_PRECAPTURE
                handler.removeCallbacks(precaptureTimeoutRunnable)
                handler.postDelayed(precaptureTimeoutRunnable, PRECAPTURE_TIMEOUT_MS)
                session.capture(lockBuilder.build(), previewCaptureCallback, handler)
            }.onFailure {
                captureState = STATE_PICTURE_TAKEN
                executeStillCaptureRequest()
            }
        }
    }

    fun release() {
        isResumed = false
        closeCameraInternal()
        stopBackgroundThread()
        ioScope.cancel()
    }

    @SuppressLint("MissingPermission")
    private fun openCameraInternal(
        profile: CameraHardwareProfile,
        settings: CameraRequestedSettings
    ) {
        val handler = backgroundHandler ?: return
        handler.post {
            try {
                if (!openCloseLock.tryAcquire(2500, TimeUnit.MILLISECONDS)) {
                    onEvent(CameraControllerEvent.ErrorOccurred("Timed out waiting to lock camera opening."))
                    return@post
                }
                activeCharacteristics = cameraManager.getCameraCharacteristics(profile.cameraId)
                cameraManager.openCamera(profile.cameraId, cameraStateCallback, handler)
            } catch (e: SecurityException) {
                openCloseLock.release()
                onEvent(CameraControllerEvent.ErrorOccurred("Camera permission missing."))
            } catch (e: CameraAccessException) {
                openCloseLock.release()
                onEvent(CameraControllerEvent.ErrorOccurred("Camera access error (${e.reason}): ${e.message}"))
            } catch (e: Exception) {
                openCloseLock.release()
                onEvent(CameraControllerEvent.ErrorOccurred("Unable to open camera ${profile.cameraId}: ${e.message}"))
            }
        }
    }

    private fun closeCameraInternal() {
        try {
            openCloseLock.acquire()
            backgroundHandler?.removeCallbacks(precaptureTimeoutRunnable)
            captureState = STATE_PREVIEW

            runCatching { captureSession?.close() }
            captureSession = null

            runCatching { cameraDevice?.close() }
            cameraDevice = null

            runCatching { jpegImageReader?.close() }
            jpegImageReader = null

            runCatching { rawImageReader?.close() }
            rawImageReader = null

            runCatching { yuvImageReader?.close() }
            yuvImageReader = null

            synchronized(captureSyncLock) {
                pendingRawImage?.close()
                pendingRawImage = null
                pendingJpegBytes = null
                pendingCaptureResult = null
            }
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        } finally {
            openCloseLock.release()
        }
    }

    private val cameraStateCallback = object : CameraDevice.StateCallback() {
        override fun onOpened(camera: CameraDevice) {
            openCloseLock.release()
            cameraDevice = camera
            retryAttempts = 0
            val profile = activeProfile ?: return
            val settings = currentSettings ?: return
            createCaptureSessionInternal(profile, settings)
        }

        override fun onDisconnected(camera: CameraDevice) {
            openCloseLock.release()
            camera.close()
            if (cameraDevice === camera) cameraDevice = null
            onEvent(CameraControllerEvent.StateMessage("Camera disconnected — attempting recovery"))
            scheduleRecoveryRetry()
        }

        override fun onError(camera: CameraDevice, error: Int) {
            openCloseLock.release()
            camera.close()
            if (cameraDevice === camera) cameraDevice = null
            onEvent(CameraControllerEvent.ErrorOccurred("Camera HAL error ($error) — attempting recovery"))
            scheduleRecoveryRetry()
        }
    }

    private fun scheduleRecoveryRetry() {
        if (!isResumed || retryAttempts >= MAX_RECOVERY_RETRIES) return
        retryAttempts++
        val delayMs = 400L * retryAttempts
        backgroundHandler?.postDelayed({
            val profile = activeProfile
            val settings = currentSettings
            if (isResumed && profile != null && settings != null && cameraDevice == null) {
                openCameraInternal(profile, settings)
            }
        }, delayMs)
    }

    @Suppress("DEPRECATION")
    private fun createCaptureSessionInternal(
        profile: CameraHardwareProfile,
        settings: CameraRequestedSettings
    ) {
        val device = cameraDevice ?: return
        val handler = backgroundHandler ?: return
        val tv = textureView ?: return
        val surfaceTexture = tv.surfaceTexture ?: return

        val viewW = tv.width.takeIf { it > 0 } ?: 1080
        val viewH = tv.height.takeIf { it > 0 } ?: 1920

        val plan = streamEngine.resolveSessionPlan(
            profile = profile,
            aspectRatio = settings.aspectRatio,
            viewportWidth = viewW,
            viewportHeight = viewH,
            requestRaw = settings.rawEnabled,
            forceNoRawFallback = forceNoRawFallback,
            requestYuvAnalysis = yuvAnalysisRequested && (histogramAnalyzer != null || focusPeakingAnalyzer != null),
            forceNoYuvFallback = forceNoYuvFallback
        ) ?: run {
            onEvent(CameraControllerEvent.ErrorOccurred("No valid Camera2 stream configuration available"))
            return
        }

        activePlan = plan
        runCatching { captureSession?.close() }
        captureSession = null
        runCatching { jpegImageReader?.close() }
        runCatching { rawImageReader?.close() }
        runCatching { yuvImageReader?.close() }
        yuvImageReader = null

        surfaceTexture.setDefaultBufferSize(plan.previewSize.width, plan.previewSize.height)
        tv.updatePreviewGeometry(plan.previewSize, displayRotation)
        val previewSurface = Surface(surfaceTexture)

        val jpegReader = ImageReader.newInstance(
            plan.jpegSize.width,
            plan.jpegSize.height,
            ImageFormat.JPEG,
            2
        ).apply {
            setOnImageAvailableListener({ reader ->
                val image = runCatching { reader.acquireLatestImage() }.getOrNull() ?: return@setOnImageAvailableListener
                val bytes = try {
                    val buffer = image.planes[0].buffer
                    ByteArray(buffer.remaining()).also { buffer.get(it) }
                } finally {
                    image.close()
                }
                onJpegAvailable(bytes)
            }, handler)
        }
        jpegImageReader = jpegReader

        val rawReader = plan.rawSize?.let { rawSize ->
            ImageReader.newInstance(
                rawSize.width,
                rawSize.height,
                ImageFormat.RAW_SENSOR,
                2
            ).apply {
                setOnImageAvailableListener({ reader ->
                    val image = runCatching { reader.acquireLatestImage() }.getOrNull() ?: return@setOnImageAvailableListener
                    onRawImageAvailable(image)
                }, handler)
            }
        }
        rawImageReader = rawReader

        val yuvReader = plan.yuvSize?.let { yuvSize ->
            ImageReader.newInstance(
                yuvSize.width,
                yuvSize.height,
                ImageFormat.YUV_420_888,
                2
            ).apply {
                setOnImageAvailableListener({ reader ->
                    val image = runCatching { reader.acquireLatestImage() }.getOrNull() ?: return@setOnImageAvailableListener
                    try {
                        histogramAnalyzer?.analyzeYuvImage(image)
                        if (focusPeakingEnabled || currentSettings?.isManualFocus == true) {
                            focusPeakingAnalyzer?.analyzeYuvImage(
                                image = image,
                                sensorOrientation = profile.lensProfile.sensorOrientation,
                                isFrontFacing = profile.isFrontFacing
                            )
                        }
                    } finally {
                        image.close()
                    }
                }, handler)
            }
        }
        yuvImageReader = yuvReader

        val outputs = buildList {
            add(previewSurface)
            add(jpegReader.surface)
            if (rawReader != null) add(rawReader.surface)
            if (yuvReader != null) add(yuvReader.surface)
        }

        runCatching {
            device.createCaptureSession(
                outputs,
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(session: CameraCaptureSession) {
                        if (cameraDevice == null) return
                        captureSession = session
                        onEvent(CameraControllerEvent.SessionConfigured(profile.cameraId, plan, settings.aspectRatio))
                        runCatching {
                            val req = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                                addTarget(previewSurface)
                                yuvReader?.surface?.let { addTarget(it) }
                                applySettingsToRequest(this, settings, isStillCapture = false)
                            }
                            session.setRepeatingRequest(req.build(), previewCaptureCallback, handler)
                        }.onFailure { err ->
                            onEvent(CameraControllerEvent.ErrorOccurred("Preview start error: ${err.message}"))
                        }
                    }

                    override fun onConfigureFailed(session: CameraCaptureSession) {
                        onEvent(
                            CameraControllerEvent.SessionFailed(
                                cameraId = profile.cameraId,
                                plan = plan,
                                aspectRatio = settings.aspectRatio,
                                message = "Stream combination ${plan.combinationId} rejected by HAL"
                            )
                        )
                        // Safe recovery: step down from RAW or YUV to Preview + JPEG automatically
                        if (plan.rawSize != null && !forceNoRawFallback) {
                            forceNoRawFallback = true
                            onEvent(CameraControllerEvent.StateMessage("RAW stream rejected by HAL — recovered to JPEG"))
                            createCaptureSessionInternal(profile, settings.copy(rawEnabled = false))
                        } else if (plan.yuvSize != null && !forceNoYuvFallback) {
                            forceNoYuvFallback = true
                            onEvent(CameraControllerEvent.StateMessage("YUV analyzer stream unsupported — recovered to Preview + JPEG"))
                            createCaptureSessionInternal(profile, settings)
                        } else {
                            onEvent(CameraControllerEvent.ErrorOccurred("Unable to configure Camera2 session"))
                        }
                    }
                },
                handler
            )
        }.onFailure { err ->
            onEvent(CameraControllerEvent.ErrorOccurred("Session creation failed: ${err.message}"))
        }
    }

    private val previewCaptureCallback = object : CameraCaptureSession.CaptureCallback() {
        override fun onCaptureProgressed(
            session: CameraCaptureSession,
            request: CaptureRequest,
            partialResult: CaptureResult
        ) {
            processPrecaptureState(partialResult)
        }

        override fun onCaptureCompleted(
            session: CameraCaptureSession,
            request: CaptureRequest,
            result: TotalCaptureResult
        ) {
            val profile = activeProfile
            val settings = currentSettings
            if (profile != null && settings != null) {
                exposureController.onCaptureResult(result, settings)
                onEvent(CameraControllerEvent.CaptureResultObserved(profile.cameraId, result, settings))
            }
            processPrecaptureState(result)
        }
    }

    private fun processPrecaptureState(result: CaptureResult) {
        when (captureState) {
            STATE_PREVIEW -> return
            STATE_WAITING_LOCK -> {
                val afState = result.get(CaptureResult.CONTROL_AF_STATE)
                val afReady = afState == null ||
                    afState == CaptureResult.CONTROL_AF_STATE_FOCUSED_LOCKED ||
                    afState == CaptureResult.CONTROL_AF_STATE_NOT_FOCUSED_LOCKED ||
                    afState == CaptureResult.CONTROL_AF_STATE_PASSIVE_FOCUSED ||
                    afState == CaptureResult.CONTROL_AF_STATE_INACTIVE
                if (afReady) {
                    val aeState = result.get(CaptureResult.CONTROL_AE_STATE)
                    if (aeState == null || aeState == CaptureResult.CONTROL_AE_STATE_CONVERGED) {
                        captureState = STATE_PICTURE_TAKEN
                        backgroundHandler?.removeCallbacks(precaptureTimeoutRunnable)
                        executeStillCaptureRequest()
                    } else {
                        runAePrecaptureSequence()
                    }
                }
            }
            STATE_WAITING_PRECAPTURE -> {
                val aeState = result.get(CaptureResult.CONTROL_AE_STATE)
                if (aeState == null ||
                    aeState == CaptureResult.CONTROL_AE_STATE_PRECAPTURE ||
                    aeState == CaptureResult.CONTROL_AE_STATE_FLASH_REQUIRED ||
                    aeState == CaptureResult.CONTROL_AE_STATE_CONVERGED
                ) {
                    captureState = STATE_WAITING_NON_PRECAPTURE
                }
            }
            STATE_WAITING_NON_PRECAPTURE -> {
                val aeState = result.get(CaptureResult.CONTROL_AE_STATE)
                if (aeState == null || aeState != CaptureResult.CONTROL_AE_STATE_PRECAPTURE) {
                    captureState = STATE_PICTURE_TAKEN
                    backgroundHandler?.removeCallbacks(precaptureTimeoutRunnable)
                    executeStillCaptureRequest()
                }
            }
        }
    }

    private fun runAePrecaptureSequence() {
        val device = cameraDevice ?: return
        val session = captureSession ?: return
        val settings = currentSettings ?: return
        val handler = backgroundHandler ?: return
        val tv = textureView ?: return
        val surfaceTexture = tv.surfaceTexture ?: return

        runCatching {
            val previewSurface = Surface(surfaceTexture)
            val builder = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                addTarget(previewSurface)
                applySettingsToRequest(this, settings, isStillCapture = false)
                set(CaptureRequest.CONTROL_AE_PRECAPTURE_TRIGGER, CaptureRequest.CONTROL_AE_PRECAPTURE_TRIGGER_START)
            }
            captureState = STATE_WAITING_PRECAPTURE
            session.capture(builder.build(), previewCaptureCallback, handler)
        }.onFailure {
            captureState = STATE_PICTURE_TAKEN
            executeStillCaptureRequest()
        }
    }

    private fun executeStillCaptureRequest() {
        val device = cameraDevice ?: return
        val session = captureSession ?: return
        val settings = currentSettings ?: return
        val handler = backgroundHandler ?: return
        val jpegSurface = jpegImageReader?.surface ?: return
        val rawSurface = if (expectRawForCurrentShot) rawImageReader?.surface else null

        runCatching {
            val captureBuilder = device.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                addTarget(jpegSurface)
                if (rawSurface != null) addTarget(rawSurface)
                applySettingsToRequest(this, settings, isStillCapture = true)
                set(CaptureRequest.JPEG_ORIENTATION, pendingCaptureOrientationDegrees)
                set(CaptureRequest.JPEG_QUALITY, 96.toByte())
            }

            val stillCallback = object : CameraCaptureSession.CaptureCallback() {
                override fun onCaptureCompleted(
                    session: CameraCaptureSession,
                    request: CaptureRequest,
                    result: TotalCaptureResult
                ) {
                    onStillCaptureResultAvailable(result)
                    unlockFocusAndResumePreview()
                }

                override fun onCaptureFailed(
                    session: CameraCaptureSession,
                    request: CaptureRequest,
                    failure: CaptureFailure
                ) {
                    onEvent(
                        CameraControllerEvent.PhotoCaptured(
                            jpegUri = null,
                            rawUri = null,
                            error = "Capture failed (reason ${failure.reason})"
                        )
                    )
                    unlockFocusAndResumePreview()
                }
            }

            session.stopRepeating()
            session.capture(captureBuilder.build(), stillCallback, handler)
        }.onFailure { err ->
            onEvent(
                CameraControllerEvent.PhotoCaptured(
                    jpegUri = null,
                    rawUri = null,
                    error = "Still capture error: ${err.message}"
                )
            )
            unlockFocusAndResumePreview()
        }
    }

    private fun unlockFocusAndResumePreview() {
        captureState = STATE_PREVIEW
        backgroundHandler?.removeCallbacks(precaptureTimeoutRunnable)
        val device = cameraDevice ?: return
        val session = captureSession ?: return
        val settings = currentSettings ?: return
        val handler = backgroundHandler ?: return
        val tv = textureView ?: return
        val surfaceTexture = tv.surfaceTexture ?: return

        runCatching {
            val previewSurface = Surface(surfaceTexture)
            if (!settings.isManualFocus) {
                val cancelAf = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                    addTarget(previewSurface)
                    applySettingsToRequest(this, settings, isStillCapture = false)
                    set(CaptureRequest.CONTROL_AF_TRIGGER, CameraMetadata.CONTROL_AF_TRIGGER_CANCEL)
                }
                session.capture(cancelAf.build(), previewCaptureCallback, handler)
            }
            val repeatBuilder = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                addTarget(previewSurface)
                yuvImageReader?.surface?.let { addTarget(it) }
                applySettingsToRequest(this, settings, isStillCapture = false)
            }
            session.setRepeatingRequest(repeatBuilder.build(), previewCaptureCallback, handler)
        }
    }

    private fun onJpegAvailable(bytes: ByteArray) {
        synchronized(captureSyncLock) {
            pendingJpegBytes = bytes
        }
        tryFlushCompletedShot()
    }

    private fun onRawImageAvailable(image: Image) {
        synchronized(captureSyncLock) {
            pendingRawImage?.close()
            pendingRawImage = image
        }
        tryFlushCompletedShot()
    }

    private fun onStillCaptureResultAvailable(result: TotalCaptureResult) {
        synchronized(captureSyncLock) {
            pendingCaptureResult = result
        }
        tryFlushCompletedShot()
    }

    private fun tryFlushCompletedShot() {
        val jpegBytes: ByteArray?
        val rawImage: Image?
        val captureResult: TotalCaptureResult?
        val orientation: Int
        val timestampMs: Long
        val chars: CameraCharacteristics?

        synchronized(captureSyncLock) {
            val hasJpeg = pendingJpegBytes != null
            val needsRaw = expectRawForCurrentShot
            val hasRaw = pendingRawImage != null
            val hasResult = pendingCaptureResult != null

            if (!hasJpeg) return
            if (needsRaw && (!hasRaw || !hasResult)) return

            jpegBytes = pendingJpegBytes
            rawImage = pendingRawImage
            captureResult = pendingCaptureResult
            orientation = pendingCaptureOrientationDegrees
            timestampMs = pendingCaptureTimestampMs
            chars = activeCharacteristics

            pendingJpegBytes = null
            pendingRawImage = null
            pendingCaptureResult = null
            expectRawForCurrentShot = false
        }

        val recipeSnapshot = activePostProcessRecipe
        val docScanSnapshot = activeDocumentScan

        ioScope.launch {
            val jpegUri = jpegBytes?.let {
                mediaStoreRepository.saveJpeg(it, orientation, timestampMs)
            }
            // Non-destructive Layer C post-processing: save processed copy without overwriting original
            val processedUri = if (jpegBytes != null && rawProcessingEngine != null && (docScanSnapshot || !recipeSnapshot.isIdentity)) {
                val processedBytes = rawProcessingEngine.processCapturedJpegNonDestructive(
                    jpegBytes = jpegBytes,
                    recipe = recipeSnapshot,
                    isDocumentScan = docScanSnapshot
                )
                processedBytes?.let {
                    mediaStoreRepository.saveJpeg(it, orientation, timestampMs + 1L)
                }
            } else {
                null
            }
            val rawUri = if (rawImage != null && captureResult != null && chars != null) {
                try {
                    mediaStoreRepository.saveRawDng(chars, captureResult, rawImage, orientation, timestampMs)
                } finally {
                    rawImage.close()
                }
            } else {
                rawImage?.close()
                null
            }
            onEvent(
                CameraControllerEvent.PhotoCaptured(
                    jpegUri = jpegUri,
                    rawUri = rawUri,
                    processedUri = processedUri,
                    error = if (jpegUri == null && rawUri == null) "Failed saving photo to Pictures/VijaysView" else null
                )
            )
        }
    }

    private fun applySettingsToRequest(
        builder: CaptureRequest.Builder,
        settings: CameraRequestedSettings,
        isStillCapture: Boolean
    ) {
        val profile = activeProfile ?: return
        val photo = profile.photoCapabilities
        val chars = activeCharacteristics

        builder.set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO)

        // 1. Exposure (Manual AE OFF vs Auto AE + Flash/EV)
        if (settings.isManualExposure && photo.canUseManualExposure &&
            settings.iso != null && settings.exposureTimeNs != null
        ) {
            builder.set(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_OFF)
            builder.set(CaptureRequest.SENSOR_SENSITIVITY, settings.iso)
            builder.set(CaptureRequest.SENSOR_EXPOSURE_TIME, settings.exposureTimeNs)
            builder.set(CaptureRequest.FLASH_MODE, if (settings.flashMode == FlashMode.TORCH && photo.flashAvailable.value) {
                CameraMetadata.FLASH_MODE_TORCH
            } else {
                CameraMetadata.FLASH_MODE_OFF
            })
        } else {
            val aeMode = when {
                !photo.flashAvailable.value -> CameraMetadata.CONTROL_AE_MODE_ON
                settings.flashMode == FlashMode.ON && photo.aeModes.value.contains(CameraMetadata.CONTROL_AE_MODE_ON_ALWAYS_FLASH) ->
                    CameraMetadata.CONTROL_AE_MODE_ON_ALWAYS_FLASH
                settings.flashMode == FlashMode.AUTO && photo.aeModes.value.contains(CameraMetadata.CONTROL_AE_MODE_ON_AUTO_FLASH) ->
                    CameraMetadata.CONTROL_AE_MODE_ON_AUTO_FLASH
                else -> CameraMetadata.CONTROL_AE_MODE_ON
            }
            builder.set(CaptureRequest.CONTROL_AE_MODE, aeMode)
            builder.set(
                CaptureRequest.FLASH_MODE,
                if (settings.flashMode == FlashMode.TORCH && photo.flashAvailable.value) {
                    CameraMetadata.FLASH_MODE_TORCH
                } else {
                    CameraMetadata.FLASH_MODE_OFF
                }
            )
            if (photo.exposureCompensationRange.value?.hasRange == true) {
                builder.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, settings.exposureCompensationIndex)
            }
            if (photo.aeLockAvailable.value) {
                builder.set(CaptureRequest.CONTROL_AE_LOCK, settings.aeLock)
            }
        }

        // 2. Focus (Manual diopters vs Continuous Picture AF)
        if (settings.isManualFocus && photo.manualFocus.value && settings.focusDistanceDiopters != null) {
            builder.set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_OFF)
            builder.set(CaptureRequest.LENS_FOCUS_DISTANCE, settings.focusDistanceDiopters)
        } else {
            val preferredAf = when {
                photo.afModes.value.contains(CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE) ->
                    CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE
                photo.afModes.value.contains(CameraMetadata.CONTROL_AF_MODE_AUTO) ->
                    CameraMetadata.CONTROL_AF_MODE_AUTO
                else -> photo.afModes.value.firstOrNull() ?: CameraMetadata.CONTROL_AF_MODE_OFF
            }
            builder.set(CaptureRequest.CONTROL_AF_MODE, preferredAf)
        }

        // 3. White Balance
        if (photo.awbModes.value.contains(settings.awbMode)) {
            builder.set(CaptureRequest.CONTROL_AWB_MODE, settings.awbMode)
        }
        if (photo.awbLockAvailable.value) {
            builder.set(CaptureRequest.CONTROL_AWB_LOCK, settings.awbLock)
        }

        // 4. Stabilization (OIS preferred unless Tripod disables it)
        if (profile.stabilizationCapabilities.hasOis.value) {
            val oisMode = if (sensorProcessingConfig.preferOis) {
                CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON
            } else {
                CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_OFF
            }
            if (profile.stabilizationCapabilities.opticalStabilizationModes.value.contains(oisMode)) {
                builder.set(CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE, oisMode)
            }
        }

        // 5. Zoom (CONTROL_ZOOM_RATIO on API 30+, SCALER_CROP_REGION fallback below API 30)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && profile.lensProfile.zoomRatioRange.value.hasRange) {
            builder.set(CaptureRequest.CONTROL_ZOOM_RATIO, settings.zoomRatio)
        } else if (chars != null && settings.zoomRatio > 1.0f) {
            val activeArray = chars.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)
            if (activeArray != null) {
                val cropW = (activeArray.width() / settings.zoomRatio).roundToInt().coerceAtLeast(1)
                val cropH = (activeArray.height() / settings.zoomRatio).roundToInt().coerceAtLeast(1)
                val left = (activeArray.width() - cropW) / 2
                val top = (activeArray.height() - cropH) / 2
                builder.set(CaptureRequest.SCALER_CROP_REGION, Rect(left, top, left + cropW, top + cropH))
            }
        }

        // 6. Layer B Sensor Processing (strictly hardware-reported modes)
        val sensorCfg = sensorProcessingConfig
        val proc = profile.processingCapabilities
        if (sensorCfg.enableFaceDetection && chars != null) {
            val faceModes = chars.get(CameraCharacteristics.STATISTICS_INFO_AVAILABLE_FACE_DETECT_MODES)
            val bestFace = faceModes?.filter { it != CameraMetadata.STATISTICS_FACE_DETECT_MODE_OFF }?.maxOrNull()
            if (bestFace != null) {
                builder.set(CaptureRequest.STATISTICS_FACE_DETECT_MODE, bestFace)
            }
        }
        if (isStillCapture) {
            val nr = sensorCfg.noiseReductionMode
                ?: CameraMetadata.NOISE_REDUCTION_MODE_HIGH_QUALITY
            if (proc.noiseReductionModes.value.contains(nr)) {
                builder.set(CaptureRequest.NOISE_REDUCTION_MODE, nr)
            }
            val edge = sensorCfg.edgeMode ?: CameraMetadata.EDGE_MODE_HIGH_QUALITY
            if (proc.edgeModes.value.contains(edge)) {
                builder.set(CaptureRequest.EDGE_MODE, edge)
            }
            sensorCfg.tonemapMode?.let { tm ->
                if (proc.tonemapModes.value.contains(tm)) {
                    builder.set(CaptureRequest.TONEMAP_MODE, tm)
                }
            }
        }
    }

    private fun computeJpegOrientation(
        sensorOrientation: Int,
        deviceRotation: Int,
        isFrontFacing: Boolean
    ): Int {
        val deviceDegrees = when (deviceRotation) {
            Surface.ROTATION_0 -> 0
            Surface.ROTATION_90 -> 90
            Surface.ROTATION_180 -> 180
            Surface.ROTATION_270 -> 270
            else -> 0
        }
        return if (isFrontFacing) {
            (sensorOrientation + deviceDegrees) % 360
        } else {
            (sensorOrientation - deviceDegrees + 360) % 360
        }
    }

    private fun computeMeteringRectangle(
        normX: Float,
        normY: Float,
        sensorRect: Rect,
        sensorOrientation: Int,
        isFrontFacing: Boolean
    ): MeteringRectangle {
        val adjX = if (isFrontFacing) 1f - normX else normX
        val sensorNormX: Float
        val sensorNormY: Float
        when (sensorOrientation) {
            90 -> {
                sensorNormX = normY
                sensorNormY = 1f - adjX
            }
            270 -> {
                sensorNormX = 1f - normY
                sensorNormY = adjX
            }
            180 -> {
                sensorNormX = 1f - adjX
                sensorNormY = 1f - normY
            }
            else -> {
                sensorNormX = adjX
                sensorNormY = normY
            }
        }
        val cx = (sensorNormX * sensorRect.width()).roundToInt().coerceIn(0, sensorRect.width())
        val cy = (sensorNormY * sensorRect.height()).roundToInt().coerceIn(0, sensorRect.height())
        val halfW = (sensorRect.width() * 0.08f).roundToInt().coerceAtLeast(60)
        val halfH = (sensorRect.height() * 0.08f).roundToInt().coerceAtLeast(60)

        val left = (cx - halfW).coerceIn(0, sensorRect.width() - 1)
        val top = (cy - halfH).coerceIn(0, sensorRect.height() - 1)
        val right = (cx + halfW).coerceIn(left + 1, sensorRect.width())
        val bottom = (cy + halfH).coerceIn(top + 1, sensorRect.height())

        return MeteringRectangle(
            Rect(left, top, right, bottom),
            MeteringRectangle.METERING_WEIGHT_MAX - 100
        )
    }

    companion object {
        private const val STATE_PREVIEW = 0
        private const val STATE_WAITING_LOCK = 1
        private const val STATE_WAITING_PRECAPTURE = 2
        private const val STATE_WAITING_NON_PRECAPTURE = 3
        private const val STATE_PICTURE_TAKEN = 4
        private const val PRECAPTURE_TIMEOUT_MS = 1800L
        private const val MAX_RECOVERY_RETRIES = 3
    }
}
