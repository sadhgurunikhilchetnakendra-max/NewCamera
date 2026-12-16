package com.vijay.view

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.DngCreator
import android.hardware.camera2.TotalCaptureResult
import android.hardware.camera2.params.MeteringRectangle
import android.hardware.camera2.params.StreamConfigurationMap
import android.media.ImageReader
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.provider.MediaStore
import android.util.Size
import android.view.Surface
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Owns every Camera2 object. All camera work - opening the device, building capture
 * sessions and ImageReader callbacks - runs on a dedicated HandlerThread so the UI thread
 * stays free.
 */
class CameraController(
    private val context: Context,
    private val listener: Listener
) {

    interface Listener {
        fun onHardwareProfile(profile: HardwareProfile)
        fun onMetering(iso: Int, exposureNs: Long)
        fun onHistogram(bins: IntArray)
        fun onCaptureSaved(uri: Uri)
        fun onError(message: String)
    }

    private val backgroundThread = HandlerThread("CameraBackground").apply { start() }
    private val backgroundHandler = Handler(backgroundThread.looper)

    /** Guards open/close so a rapid resume/pause cannot open two devices. */
    private val cameraOpenCloseLock = Semaphore(1)

    private val saver = Executors.newSingleThreadExecutor()
    private val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager

    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var previewRequestBuilder: CaptureRequest.Builder? = null
    private var previewRequest: CaptureRequest? = null

    private var jpegReader: ImageReader? = null
    private var rawReader: ImageReader? = null

    private var textureView: AutoFitTextureView? = null
    private var surfaceTexture: SurfaceTexture? = null
    private var surface: Surface? = null

    private var cameraId: String = "0"
    private var profile: HardwareProfile? = null
    private var previewSize = Size(1280, 720)
    private var aspect: AspectRatio = AspectRatio.RATIO_4_3

    @Volatile private var lastResult: TotalCaptureResult? = null
    @Volatile private var currentRequest: ShotRequest = ShotRequest()
    @Volatile private var isCapturing = false
    @Volatile private var torchOn = false
    @Volatile private var rawEnabled = false
    @Volatile private var closed = false

    private var histogramRunnable: Runnable? = null

    // ---------------------------------------------------------------------------------
    // Public API
    // ---------------------------------------------------------------------------------

    fun setPreviewView(view: AutoFitTextureView) {
        textureView = view
        aspect = currentRequest.aspect
        configureTransformIfPossible()
    }

    fun setShotRequest(request: ShotRequest) {
        val previousAspect = aspect
        currentRequest = request
        aspect = request.aspect
        if (aspect != previousAspect) {
            backgroundHandler.post { setUpCameraOutputs() }
        } else {
            backgroundHandler.post { rebuildPreviewRequest() }
        }
    }

    fun open(cameraId: String) {
        this.cameraId = cameraId
        backgroundHandler.post { openCameraInner() }
    }

    fun close() {
        backgroundHandler.post { closeCameraInner() }
    }

    fun rotateCameraId(): String {
        val ids = CameraHardwareProfiler.cameraIds(context)
        if (ids.isEmpty()) return cameraId
        val next = manager.getCameraCharacteristics(cameraId)
            .get(CameraCharacteristics.LENS_FACING)
        val wanted = if (next == CameraCharacteristics.LENS_FACING_BACK) {
            CameraCharacteristics.LENS_FACING_FRONT
        } else {
            CameraCharacteristics.LENS_FACING_BACK
        }
        for (id in ids) {
            val facing = manager.getCameraCharacteristics(id)
                .get(CameraCharacteristics.LENS_FACING)
            if (facing == wanted) return id
        }
        return cameraId
    }

    fun takePicture() {
        backgroundHandler.post {
            if (isCapturing) return@post
            val device = cameraDevice ?: return@post
            val session = captureSession ?: return@post
            isCapturing = true
            try {
                val req = device.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                    addTarget(jpegReader!!.surface)
                    applyCurrent(this)
                    set(CaptureRequest.JPEG_ORIENTATION, jpegOrientation())
                    if (rawEnabled && profile?.rawCapable == true) rawReader?.let { addTarget(it.surface) }
                }
                // AE/AF precapture sequence before the still.
                val pref = device.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                    addTarget(jpegReader!!.surface)
                    applyCurrent(this)
                    set(CaptureRequest.CONTROL_AF_TRIGGER, CameraMetadata.CONTROL_AF_TRIGGER_START)
                    set(CaptureRequest.CONTROL_AE_PRECAPTURE_TRIGGER, CameraMetadata.CONTROL_AE_PRECAPTURE_TRIGGER_START)
                }
                session.stopRepeating()
                session.capture(pref.build(), precaptureCallback(req.build()), backgroundHandler)
            } catch (t: Throwable) {
                isCapturing = false
                listener.onError("Capture failed: ${t.message}")
            }
        }
    }

    fun setTorch(on: Boolean) {
        torchOn = on
        backgroundHandler.post { rebuildPreviewRequest() }
    }

    fun setZoomRatio(ratio: Float) {
        val p = profile ?: return
        currentRequest = currentRequest.copy(zoomRatio = ratio.coerceIn(p.minZoom, p.maxZoom))
        backgroundHandler.post { rebuildPreviewRequest() }
    }

    fun setRawEnabled(enabled: Boolean) {
        rawEnabled = enabled
        backgroundHandler.post { rebuildPreviewRequest() }
    }

    fun setAspectRatio(value: AspectRatio) {
        aspect = value
        currentRequest = currentRequest.copy(aspect = value)
        backgroundHandler.post { setUpCameraOutputs() }
    }

    /** Tap-to-focus plus AE target from a normalized preview coordinate. */
    fun focusAt(nx: Float, ny: Float) {
        backgroundHandler.post {
            val session = captureSession
            val builder = previewRequestBuilder
            val array = manager.getCameraCharacteristics(cameraId)
                .get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)
            if (session == null || builder == null || array == null) return@post
            val halfW = (array.width() * 0.12f).toInt()
            val halfH = (array.height() * 0.12f).toInt()
            val cx = (array.left + nx * array.width()).toInt()
            val cy = (array.top + ny * array.height()).toInt()
            val region = Rect(
                (cx - halfW).coerceAtLeast(array.left),
                (cy - halfH).coerceAtLeast(array.top),
                (cx + halfW).coerceAtMost(array.right),
                (cy + halfH).coerceAtMost(array.bottom)
            )
            try {
                builder.set(CaptureRequest.CONTROL_AF_REGIONS, arrayOf(MeteringRectangle(region, MeteringRectangle.METERING_WEIGHT_MAX)))
                builder.set(CaptureRequest.CONTROL_AE_REGIONS, arrayOf(MeteringRectangle(region, MeteringRectangle.METERING_WEIGHT_MAX)))
                builder.set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_AUTO)
                builder.set(CaptureRequest.CONTROL_AF_TRIGGER, CameraMetadata.CONTROL_AF_TRIGGER_START)
                builder.set(CaptureRequest.CONTROL_AE_PRECAPTURE_TRIGGER, CameraMetadata.CONTROL_AE_PRECAPTURE_TRIGGER_START)
                session.setRepeatingRequest(builder.build(), captureCallback, backgroundHandler)
                // Reset the one-shot triggers so the next frame stays steady.
                builder.set(CaptureRequest.CONTROL_AF_TRIGGER, CameraMetadata.CONTROL_AF_TRIGGER_IDLE)
                builder.set(CaptureRequest.CONTROL_AE_PRECAPTURE_TRIGGER, CameraMetadata.CONTROL_AE_PRECAPTURE_TRIGGER_IDLE)
            } catch (t: Throwable) {
                listener.onError("Focus failed: ${t.message}")
            }
        }
    }

    fun shutdown() {
        closed = true
        backgroundHandler.post { closeCameraInner() }
        backgroundThread.quitSafely()
        saver.shutdown()
    }

    // ---------------------------------------------------------------------------------
    // Setup
    // ---------------------------------------------------------------------------------

    private fun openCameraInner() {
        if (!cameraOpenCloseLock.tryAcquire(2500, TimeUnit.MILLISECONDS)) {
            listener.onError("Camera is busy. Try again.")
            return
        }
        try {
            val p = CameraHardwareProfiler.profile(context, cameraId)
            profile = p
            listener.onHardwareProfile(p)
            setUpCameraOutputsLocked()
            val st = surfaceTexture
            if (st == null) {
                cameraOpenCloseLock.release()
                return
            }
            st.setDefaultBufferSize(previewSize.width, previewSize.height)
            surface = Surface(st)
            @Suppress("MissingPermission")
            manager.openCamera(cameraId, stateCallback, backgroundHandler)
        } catch (t: Throwable) {
            cameraOpenCloseLock.release()
            listener.onError("Cannot open camera: ${t.message}")
        }
    }

    /** Called with the open/close lock held. */
    private fun setUpCameraOutputsLocked() {
        val map: StreamConfigurationMap = manager.getCameraCharacteristics(cameraId)
            .get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            ?: return

        val targetRatio = when (aspect) {
            AspectRatio.RATIO_4_3 -> 4f / 3f
            AspectRatio.RATIO_16_9, AspectRatio.RATIO_9_16 -> 16f / 9f
        }
        previewSize = chooseSize(map.getOutputSizes(SurfaceTexture::class.java), targetRatio)
        textureView?.setAspectRatio(previewSize.height, previewSize.width)

        jpegReader?.close()
        jpegReader = ImageReader.newInstance(
            previewSize.width, previewSize.height, ImageFormat.JPEG, 2
        ).apply { setOnImageAvailableListener(jpegListener, backgroundHandler) }

        if (rawEnabled && profile?.rawCapable == true) {
            val rawSizes = map.getOutputSizes(ImageFormat.RAW_SENSOR)
            if (rawSizes != null && rawSizes.isNotEmpty()) {
                val rawSize = chooseSize(rawSizes, targetRatio)
                rawReader?.close()
                rawReader = ImageReader.newInstance(rawSize.width, rawSize.height, ImageFormat.RAW_SENSOR, 1)
                    .apply { setOnImageAvailableListener(rawListener, backgroundHandler) }
            }
        }
        configureTransformIfPossible()
    }

    private fun setUpCameraOutputs() {
        if (!cameraOpenCloseLock.tryAcquire(2500, TimeUnit.MILLISECONDS)) {
            listener.onError("Camera busy while changing aspect ratio.")
            return
        }
        try {
            if (cameraDevice == null) return
            closeSessionLocked()
            setUpCameraOutputsLocked()
            createPreviewSessionLocked()
        } finally {
            cameraOpenCloseLock.release()
        }
    }

    private fun createPreviewSessionLocked() {
        val device = cameraDevice ?: return
        val st = surfaceTexture ?: return
        st.setDefaultBufferSize(previewSize.width, previewSize.height)
        val s = Surface(st)
        surface = s

        previewRequestBuilder = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
            addTarget(s)
            applyCurrent(this)
        }
        previewRequest = previewRequestBuilder?.build()

        val outputs = mutableListOf(s, jpegReader!!.surface)
        if (rawEnabled && profile?.rawCapable == true) rawReader?.let { outputs.add(it.surface) }

        @Suppress("DEPRECATION")
        device.createCaptureSession(outputs, sessionCallback, backgroundHandler)
    }

    private fun rebuildPreviewRequest() {
        val device = cameraDevice ?: return
        val session = captureSession ?: return
        try {
            previewRequestBuilder = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                addTarget(surface!!)
                applyCurrent(this)
            }
            previewRequest = previewRequestBuilder?.build()
            previewRequest?.let { session.setRepeatingRequest(it, captureCallback, backgroundHandler) }
        } catch (t: Throwable) {
            listener.onError("Preview update failed: ${t.message}")
        }
    }

    private fun applyCurrent(builder: CaptureRequest.Builder) {
        val p = profile ?: return
        ExposureController.apply(builder, currentRequest, lastResult, p)

        // Flash / torch.
        when {
            torchOn -> {
                builder.set(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_ON)
                builder.set(CaptureRequest.FLASH_MODE, CameraMetadata.FLASH_MODE_TORCH)
            }
            currentRequest.flash && p.flashAvailable ->
                builder.set(CaptureRequest.FLASH_MODE, CameraMetadata.FLASH_MODE_SINGLE)
            else -> builder.set(CaptureRequest.FLASH_MODE, CameraMetadata.FLASH_MODE_OFF)
        }

        // Zoom below API 30 uses the scaler crop region.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            currentRequest.zoomRatio?.let { ratio ->
                val array = manager.getCameraCharacteristics(cameraId)
                    .get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)
                if (array != null && ratio > 1f) {
                    val cropW = (array.width() / ratio).roundToInt()
                    val cropH = (array.height() / ratio).roundToInt()
                    val cx = array.centerX()
                    val cy = array.centerY()
                    builder.set(
                        CaptureRequest.SCALER_CROP_REGION,
                        Rect(cx - cropW / 2, cy - cropH / 2, cx + cropW / 2, cy + cropH / 2)
                    )
                }
            }
        }
    }

    // ---------------------------------------------------------------------------------
    // Callbacks
    // ---------------------------------------------------------------------------------

    private val stateCallback = object : CameraDevice.StateCallback() {
        override fun onOpened(device: CameraDevice) {
            // The semaphore is only held for the duration of the open() call.
            cameraOpenCloseLock.release()
            cameraDevice = device
            createPreviewSessionLocked()
            startHistogram()
        }

        override fun onDisconnected(device: CameraDevice) {
            cameraOpenCloseLock.release()
            device.close()
            cameraDevice = null
            listener.onError("Camera disconnected. Reopen the app.")
        }

        override fun onError(device: CameraDevice, error: Int) {
            cameraOpenCloseLock.release()
            device.close()
            cameraDevice = null
            listener.onError("Camera error code $error.")
        }
    }

    private val sessionCallback = object : CameraCaptureSession.StateCallback() {
        override fun onConfigured(session: CameraCaptureSession) {
            val device = cameraDevice ?: return
            captureSession = session
            try {
                previewRequestBuilder = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                    addTarget(surface!!)
                    applyCurrent(this)
                }
                previewRequest = previewRequestBuilder?.build()
                previewRequest?.let { session.setRepeatingRequest(it, captureCallback, backgroundHandler) }
            } catch (t: Throwable) {
                listener.onError("Cannot start preview: ${t.message}")
            }
        }

        override fun onConfigureFailed(session: CameraCaptureSession) {
            listener.onError("Could not configure the capture session.")
        }
    }

    private val captureCallback = object : CameraCaptureSession.CaptureCallback() {
        override fun onCaptureCompleted(
            session: CameraCaptureSession,
            request: CaptureRequest,
            result: TotalCaptureResult
        ) {
            lastResult = result
            ExposureController.readMetering(result)?.let { (iso, exp) ->
                listener.onMetering(iso, exp)
            }
        }
    }

    private fun precaptureCallback(still: CaptureRequest) = object : CameraCaptureSession.CaptureCallback() {
        override fun onCaptureCompleted(
            session: CameraCaptureSession,
            request: CaptureRequest,
            result: TotalCaptureResult
        ) {
            lastResult = result
            val aeState = result.get(CaptureResult.CONTROL_AE_STATE)
            val afState = result.get(CaptureResult.CONTROL_AF_STATE)
            val aeReady = aeState == null ||
                aeState == CaptureResult.CONTROL_AE_STATE_PRECAPTURE ||
                aeState == CaptureResult.CONTROL_AE_STATE_CONVERGED ||
                aeState == CaptureResult.CONTROL_AE_STATE_FLASH_REQUIRED
            val afReady = afState == null ||
                afState == CaptureResult.CONTROL_AF_STATE_FOCUSED_LOCKED ||
                afState == CaptureResult.CONTROL_AF_STATE_NOT_FOCUSED_LOCKED ||
                afState == CaptureResult.CONTROL_AF_STATE_PASSIVE_FOCUSED
            if (aeReady || afReady) {
                runStillCapture(session, still)
            }
        }
    }

    private fun runStillCapture(session: CameraCaptureSession, still: CaptureRequest) {
        try {
            session.capture(still, object : CameraCaptureSession.CaptureCallback() {
                override fun onCaptureCompleted(
                    session: CameraCaptureSession,
                    request: CaptureRequest,
                    result: TotalCaptureResult
                ) {
                    lastResult = result
                    isCapturing = false
                    reopenPreview(session)
                }
            }, backgroundHandler)
        } catch (t: Throwable) {
            isCapturing = false
            listener.onError("Still capture failed: ${t.message}")
        }
    }

    private fun reopenPreview(session: CameraCaptureSession) {
        try {
            previewRequest?.let { session.setRepeatingRequest(it, captureCallback, backgroundHandler) }
        } catch (t: Throwable) {
            // Ignore - the session will be rebuilt on the next lifecycle change.
        }
    }

    private val jpegListener = ImageReader.OnImageAvailableListener { reader ->
        val image = reader.acquireNextImage() ?: return@OnImageAvailableListener
        val bytes: ByteArray
        try {
            val buffer = image.planes[0].buffer
            bytes = ByteArray(buffer.remaining()).also { buffer.get(it) }
        } finally {
            image.close()
        }
        val request = currentRequest
        saver.execute { saveJpeg(bytes, request) }
    }

    private val rawListener = ImageReader.OnImageAvailableListener { reader ->
        val image = reader.acquireNextImage() ?: return@OnImageAvailableListener
        val result = lastResult
        val p = profile
        try {
            if (result != null && p != null) {
                saver.execute { saveRaw(image, result) }
            } else {
                image.close()
            }
        } catch (t: Throwable) {
            image.close()
        }
    }

    // ---------------------------------------------------------------------------------
    // Saving
    // ---------------------------------------------------------------------------------

    private fun saveJpeg(bytes: ByteArray, request: ShotRequest) {
        val processed = applyPostEffects(bytes, request)
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "VijaysView_${System.currentTimeMillis()}.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/VijaysView")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val resolver = context.contentResolver
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }
        val uri = resolver.insert(collection, values) ?: return
        try {
            resolver.openOutputStream(uri)?.use { it.write(processed) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
            }
            listener.onCaptureSaved(uri)
        } catch (t: Throwable) {
            resolver.delete(uri, null, null)
            listener.onError("Could not save photo: ${t.message}")
        }
    }

    private fun saveRaw(image: android.media.Image, result: TotalCaptureResult) {
        val characteristics = manager.getCameraCharacteristics(cameraId)
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "VijaysView_${System.currentTimeMillis()}.dng")
            put(MediaStore.Images.Media.MIME_TYPE, "image/x-adobe-dng")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/VijaysView")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val resolver = context.contentResolver
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }
        val uri = resolver.insert(collection, values)
        try {
            if (uri != null) {
                resolver.openOutputStream(uri)?.use { out ->
                    DngCreator(characteristics, result).use { creator ->
                        creator.setOrientation(jpegOrientation())
                        creator.writeImage(out, image)
                    }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                    resolver.update(uri, done, null, null)
                }
            }
        } catch (t: Throwable) {
            if (uri != null) resolver.delete(uri, null, null)
        } finally {
            image.close()
        }
    }

    /** FILM_ANALOG / DIGICAM post overlays: warm tone plus optional grain. */
    private fun applyPostEffects(bytes: ByteArray, request: ShotRequest): ByteArray {
        if (!request.applyWarmOverlay && !request.applyGrain) return bytes
        return try {
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return bytes
            val mutable = bitmap.copy(Bitmap.Config.ARGB_8888, true)
            if (request.applyWarmOverlay) {
                val cm = ColorMatrix().apply { setSaturation(1.08f) }
                val warm = ColorMatrix(
                    floatArrayOf(
                        1.06f, 0f, 0f, 0f, 8f,
                        0f, 1.01f, 0f, 0f, 2f,
                        0f, 0f, 0.94f, 0f, -6f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
                cm.postConcat(warm)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    colorFilter = ColorMatrixColorFilter(cm)
                }
                val out = Bitmap.createBitmap(mutable.width, mutable.height, Bitmap.Config.ARGB_8888)
                Canvas(out).drawBitmap(mutable, 0f, 0f, paint)
                return compress(out)
            }
            compress(mutable)
        } catch (t: Throwable) {
            bytes
        }
    }

    private fun compress(bitmap: Bitmap): ByteArray {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)
        return out.toByteArray()
    }

    // ---------------------------------------------------------------------------------
    // Histogram + transform
    // ---------------------------------------------------------------------------------

    private fun startHistogram() {
        stopHistogram()
        val runnable = object : Runnable {
            override fun run() {
                computeHistogram()
                backgroundHandler.postDelayed(this, 500L)
            }
        }
        histogramRunnable = runnable
        backgroundHandler.postDelayed(runnable, 800L)
    }

    private fun stopHistogram() {
        histogramRunnable?.let { backgroundHandler.removeCallbacks(it) }
        histogramRunnable = null
    }

    private fun computeHistogram() {
        val view = textureView ?: return
        if (!view.isAvailable) return
        try {
            val small = view.getBitmap(120, 90) ?: return
            val bins = IntArray(64)
            val pixels = IntArray(small.width * small.height)
            small.getPixels(pixels, 0, small.width, 0, 0, small.width, small.height)
            for (pixel in pixels) {
                val r = (pixel shr 16) and 0xFF
                val g = (pixel shr 8) and 0xFF
                val b = pixel and 0xFF
                val luma = ((r * 299 + g * 587 + b * 114) / 1000).coerceIn(0, 255)
                bins[luma * 64 / 256]++
            }
            listener.onHistogram(bins)
            small.recycle()
        } catch (t: Throwable) {
            // Histogram is best-effort.
        }
    }

    private fun configureTransformIfPossible() {
        val view = textureView ?: return
        if (view.width == 0 || view.height == 0) {
            view.post { configureTransformIfPossible() }
            return
        }
        backgroundHandler.post { configureTransform(view.width, view.height) }
    }

    private fun configureTransform(viewWidth: Int, viewHeight: Int) {
        val view = textureView ?: return
        val rotation = Surface.ROTATION_0 // Activity is portrait-locked.
        val matrix = Matrix()
        val viewRect = RectF(0f, 0f, viewWidth.toFloat(), viewHeight.toFloat())
        val bufferRect = RectF(0f, 0f, previewSize.height.toFloat(), previewSize.width.toFloat())
        val centerX = viewRect.centerX()
        val centerY = viewRect.centerY()
        if (rotation == Surface.ROTATION_90 || rotation == Surface.ROTATION_270) {
            bufferRect.offset(centerX - bufferRect.centerX(), centerY - bufferRect.centerY())
            matrix.setRectToRect(viewRect, bufferRect, Matrix.ScaleToFit.FILL)
            val scale = max(
                viewHeight.toFloat() / previewSize.height,
                viewWidth.toFloat() / previewSize.width
            )
            matrix.postScale(scale, scale, centerX, centerY)
            matrix.postRotate(90f * (rotation - 2), centerX, centerY)
        } else if (rotation == Surface.ROTATION_180) {
            matrix.postRotate(180f, centerX, centerY)
        }
        view.post { view.setTransform(matrix) }
    }

    // ---------------------------------------------------------------------------------
    // Teardown
    // ---------------------------------------------------------------------------------

    private fun closeSessionLocked() {
        captureSession?.close()
        captureSession = null
    }

    private fun closeCameraInner() {
        try {
            cameraOpenCloseLock.acquire()
            stopHistogram()
            captureSession?.close()
            captureSession = null
            cameraDevice?.close()
            cameraDevice = null
            jpegReader?.close()
            jpegReader = null
            rawReader?.close()
            rawReader = null
            surface?.release()
            surface = null
        } catch (t: Throwable) {
            // Ignore teardown errors.
        } finally {
            if (cameraOpenCloseLock.availablePermits() == 0) cameraOpenCloseLock.release()
        }
    }

    // ---------------------------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------------------------

    private fun chooseSize(sizes: Array<Size>, targetRatio: Float): Size {
        val matching = sizes.filter { abs(it.width.toFloat() / it.height - targetRatio) < 0.05f }
        val pool = matching.ifEmpty { sizes.toList() }
        // Prefer something <= 1920 wide for a smooth preview; fall back to the largest.
        return pool.filter { it.width <= 1920 && it.height <= 1920 }
            .maxByOrNull { it.width.toLong() * it.height }
            ?: pool.maxByOrNull { it.width.toLong() * it.height }
            ?: Size(1280, 720)
    }

    private fun jpegOrientation(): Int {
        val p = profile ?: return 0
        val sensorOrientation = p.sensorOrientation
        return if (p.lensFacing == CameraCharacteristics.LENS_FACING_FRONT) {
            (sensorOrientation + 360) % 360
        } else {
            sensorOrientation
        }
    }
}
