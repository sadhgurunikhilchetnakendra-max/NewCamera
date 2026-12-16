package com.vijay.view

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import android.hardware.camera2.CameraCharacteristics

/** Immutable UI state for the whole camera screen. */
data class CameraUiState(
    val profile: HardwareProfile? = null,
    val mode: CaptureMode = CaptureMode.AUTO,
    val aspect: AspectRatio = AspectRatio.RATIO_4_3,
    val flash: FlashSetting = FlashSetting.OFF,
    val selfTimer: SelfTimer = SelfTimer.OFF,
    val selectedShot: ShotPreset? = null,
    val modifiers: Set<Modifier> = emptySet(),
    val zoomRatio: Float = 1f,
    val lensFacingBack: Boolean = true,
    val histogram: List<Int> = emptyList(),
    val meteringIso: Int = 0,
    val meteringShutterNs: Long = 0L,
    val lastThumbnail: Uri? = null,
    val errorMessage: String? = null,
    val toast: UiToast? = null,
    val coach: CoachAdvice? = null,
    val coachVisible: Boolean = false,
    val busyCoach: Boolean = false,
    val conflict: ConflictCheck? = null,
    val poseOverlayUri: Uri? = null,
    val rawEnabled: Boolean = false,
    val hasApiKey: Boolean = false,
    val onboardingDone: Boolean = false,
    val proIso: Int = 100,
    val proShutterNs: Long = 8_333_333L,
    val proEv: Float = 0f,
    val proFocusDiopter: Float = 0.3f,
    val proManual: Boolean = false
)

class CameraViewModel(app: Application) : AndroidViewModel(app) {

    private val _state = MutableStateFlow(CameraUiState(hasApiKey = ApiKeyStore.get(app) != null))
    val state: StateFlow<CameraUiState> = _state.asStateFlow()

    private var controller: CameraController? = null
    private var attachedView: AutoFitTextureView? = null

    // ---- Controller plumbing ---------------------------------------------------------

    fun attachPreview(view: AutoFitTextureView) {
        attachedView = view
        controller?.setPreviewView(view)
    }

    fun onResume() {
        val view = attachedView ?: return
        val c = controller ?: createController().also { controller = it }
        c.setPreviewView(view)
        c.setShotRequest(buildRequest())
        c.open(defaultCameraId())
    }

    fun onPause() {
        controller?.close()
    }

    fun onDestroy() {
        controller?.shutdown()
        controller = null
    }

    private fun createController(): CameraController = CameraController(
        getApplication(),
        object : CameraController.Listener {
            override fun onHardwareProfile(profile: HardwareProfile) {
                _state.update {
                    it.copy(
                        profile = profile,
                        zoomRatio = profile.zoomPills.firstOrNull { it.zoomRatio in 0.99f..1.01f }?.zoomRatio
                            ?: profile.minZoom,
                        proIso = it.proIso.coerceIn(profile.isoMin, profile.isoMax)
                    )
                }
            }

            override fun onMetering(iso: Int, exposureNs: Long) {
                _state.update { it.copy(meteringIso = iso, meteringShutterNs = exposureNs) }
            }

            override fun onHistogram(bins: IntArray) {
                _state.update { it.copy(histogram = bins.toList()) }
            }

            override fun onCaptureSaved(uri: Uri) {
                _state.update { it.copy(lastThumbnail = uri) }
            }

            override fun onError(message: String) {
                _state.update { it.copy(errorMessage = message) }
            }
        }
    )

    private fun defaultCameraId(): String {
        val ctx = getApplication<Application>()
        val ids = CameraHardwareProfiler.cameraIds(ctx)
        if (ids.isEmpty()) return "0"
        val manager = ctx.getSystemService(android.content.Context.CAMERA_SERVICE)
            as android.hardware.camera2.CameraManager
        val back = ids.firstOrNull {
            manager.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) ==
                CameraCharacteristics.LENS_FACING_BACK
        }
        return back ?: ids.first()
    }

    // ---- Mode / settings -------------------------------------------------------------

    fun setMode(mode: CaptureMode) {
        _state.update { it.copy(mode = mode) }
        if (mode != CaptureMode.SHOTS) {
            controller?.setShotRequest(buildRequest())
        } else {
            applySelection()
        }
    }

    fun setAspect(aspect: AspectRatio) {
        _state.update { it.copy(aspect = aspect) }
        controller?.setAspectRatio(aspect)
    }

    fun cycleFlash() {
        val next = when (_state.value.flash) {
            FlashSetting.OFF -> FlashSetting.AUTO
            FlashSetting.AUTO -> FlashSetting.ON
            FlashSetting.ON -> FlashSetting.TORCH
            FlashSetting.TORCH -> FlashSetting.OFF
        }
        _state.update { it.copy(flash = next) }
        controller?.setTorch(next == FlashSetting.TORCH)
        controller?.setShotRequest(buildRequest())
    }

    fun cycleSelfTimer() {
        val next = when (_state.value.selfTimer) {
            SelfTimer.OFF -> SelfTimer.THREE
            SelfTimer.THREE -> SelfTimer.TEN
            SelfTimer.TEN -> SelfTimer.OFF
        }
        _state.update { it.copy(selfTimer = next) }
    }

    fun setRawEnabled(enabled: Boolean) {
        _state.update { it.copy(rawEnabled = enabled) }
        controller?.setRawEnabled(enabled)
    }

    fun setZoom(ratio: Float) {
        _state.update { it.copy(zoomRatio = ratio) }
        controller?.setZoomRatio(ratio)
    }

    fun flipCamera() {
        val c = controller ?: return
        val newId = c.rotateCameraId()
        c.close()
        c.open(newId)
        _state.update { it.copy(lensFacingBack = !it.lensFacingBack) }
    }

    fun focusAt(nx: Float, ny: Float) {
        controller?.focusAt(nx, ny)
    }

    fun capture() {
        val timer = _state.value.selfTimer.seconds
        viewModelScope.launch {
            if (timer > 0) delay(timer * 1000L)
            controller?.takePicture()
        }
    }

    // ---- Shots + modifiers -----------------------------------------------------------

    fun selectShot(shot: ShotPreset) {
        _state.update { it.copy(selectedShot = shot, mode = CaptureMode.SHOTS) }
        applySelection()
    }

    fun toggleModifier(modifier: Modifier) {
        val current = _state.value.modifiers
        if (!ConflictEngine.isModifierAllowed(_state.value.selectedShot?.id ?: "", modifier)) return
        val (next, toast) = ConflictEngine.resolveModifierTap(current, modifier)
        _state.update { it.copy(modifiers = next, toast = toast?.let { UiToast(it) }) }
        applySelection()
    }

    private fun applySelection() {
        val s = _state.value
        val shot = s.selectedShot
        val profile = s.profile
        if (shot != null && profile != null) {
            val check = ConflictEngine.validate(shot, s.modifiers, profile)
            _state.update { it.copy(conflict = check, aspect = check.request.aspect) }
            controller?.setShotRequest(check.request)
        } else if (shot != null) {
            // No profile yet - apply the raw request so preview still adapts.
            controller?.setShotRequest(shot.config(emptyProfile()))
        }
    }

    fun clearShot() {
        _state.update { it.copy(selectedShot = null, modifiers = emptySet(), conflict = null) }
        controller?.setShotRequest(buildRequest())
    }

    // ---- Coach -----------------------------------------------------------------------

    fun requestAdvice() {
        val s = _state.value
        val profile = s.profile ?: return
        val shot = s.selectedShot
        val request = if (shot != null) ConflictEngine.validate(shot, s.modifiers, profile).request else buildRequest()
        val payload = AdvisorPayload(
            deviceHardware = profile,
            selectedShot = shot?.id ?: s.mode.name,
            modifiers = s.modifiers.map { it.label },
            conflictReason = s.conflict?.reasons ?: emptyList()
        )
        _state.update { it.copy(busyCoach = true, coachVisible = true) }
        viewModelScope.launch {
            val advice = GeminiAdvisorService.advise(
                apiKey = ApiKeyStore.get(getApplication()),
                payload = payload,
                profile = profile,
                request = request
            )
            _state.update { it.copy(coach = advice, busyCoach = false, coachVisible = true) }
        }
    }

    /** 1-Tap Apply AI Settings. */
    fun applyCoach() {
        val advice = _state.value.coach ?: return
        val f = advice.settings
        val base = buildRequest().copy(
            iso = f.iso,
            shutterNs = f.shutterNs,
            ev = f.evStep,
            focusDiopter = f.focusDiopter,
            zoomRatio = f.zoomRatio,
            aeMode = android.hardware.camera2.CameraMetadata.CONTROL_AE_MODE_OFF
        )
        _state.update { it.copy(coachVisible = false) }
        controller?.setShotRequest(base)
    }

    fun dismissCoach() {
        _state.update { it.copy(coachVisible = false) }
    }

    /** Opens the Shot Coach sheet from the non-blocking glass pill above the shutter. */
    fun showCoach() {
        if (_state.value.coach == null) {
            requestAdvice()
        } else {
            _state.update { it.copy(coachVisible = true) }
        }
    }

    // ---- Pose overlay ----------------------------------------------------------------

    fun setPoseImage(uri: Uri?) {
        _state.update { it.copy(poseOverlayUri = uri) }
    }

    // ---- PRO panel -------------------------------------------------------------------

    fun updatePro(iso: Int? = null, shutterNs: Long? = null, ev: Float? = null, focus: Float? = null) {
        _state.update {
            it.copy(
                proIso = iso ?: it.proIso,
                proShutterNs = shutterNs ?: it.proShutterNs,
                proEv = ev ?: it.proEv,
                proFocusDiopter = focus ?: it.proFocusDiopter,
                proManual = true
            )
        }
        if (_state.value.mode == CaptureMode.PRO) controller?.setShotRequest(buildRequest())
    }

    // ---- Misc ------------------------------------------------------------------------

    /** Live exposure compensation used by the tap-to-focus exposure slider in any mode. */
    fun setEv(ev: Float) {
        _state.update { it.copy(proEv = ev) }
        controller?.setShotRequest(buildRequest())
    }

    fun setApiKey(key: String) {
        ApiKeyStore.set(getApplication(), key)
        _state.update { it.copy(hasApiKey = key.isNotBlank()) }
    }

    fun clearApiKey() {
        ApiKeyStore.clear(getApplication())
        _state.update { it.copy(hasApiKey = false) }
    }

    fun finishOnboarding() {
        _state.update { it.copy(onboardingDone = true) }
    }

    fun consumeToast() {
        _state.update { it.copy(toast = null) }
    }

    fun consumeError() {
        _state.update { it.copy(errorMessage = null) }
    }

    // ---- Request building ------------------------------------------------------------

    private fun buildRequest(): ShotRequest {
        val s = _state.value
        val manual = s.mode == CaptureMode.PRO && s.proManual
        return ShotRequest(
            aeMode = if (manual) android.hardware.camera2.CameraMetadata.CONTROL_AE_MODE_OFF
            else android.hardware.camera2.CameraMetadata.CONTROL_AE_MODE_ON,
            iso = if (manual) s.proIso else null,
            shutterNs = if (manual) s.proShutterNs else null,
            ev = s.proEv,
            focusDiopter = if (s.mode == CaptureMode.PRO) s.proFocusDiopter else null,
            zoomRatio = s.zoomRatio,
            flash = s.flash == FlashSetting.ON,
            aspect = s.aspect,
            guide = GridGuide.THIRDS
        )
    }

    /** A minimal profile used before the camera reports its real capabilities. */
    private fun emptyProfile(): HardwareProfile = HardwareProfile(
        cameraId = "0",
        lensFacing = CameraCharacteristics.LENS_FACING_BACK,
        hardwareLevel = "LIMITED",
        logicalMultiCamera = false,
        physicalCameraIds = emptyList(),
        zoomPills = listOf(ZoomPill("1x", 1f)),
        minZoom = 1f,
        maxZoom = 1f,
        isoMin = 100,
        isoMax = 3200,
        exposureTimeMinNs = 100_000L,
        exposureTimeMaxNs = 1_000_000_000L,
        minFocusDistanceDiopters = 0f,
        aeCompMin = -2f,
        aeCompMax = 2f,
        aeCompStep = 1f / 3f,
        flashAvailable = false,
        oisAvailable = false,
        eisAvailable = false,
        rawCapable = false,
        maxJpegWidth = 4000,
        maxJpegHeight = 3000,
        manualSensorSupported = false,
        manualPostProcessingSupported = false,
        sensorOrientation = 90
    )
}
