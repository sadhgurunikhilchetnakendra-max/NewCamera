package com.example.ui

import android.app.Application
import android.net.Uri
import android.view.Surface
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.ApiKeyTestResult
import com.example.ai.CoachAdviceResult
import com.example.ai.CoachRequestContext
import com.example.ai.GeminiAdvisorService
import com.example.camera.AutoFitTextureView
import com.example.camera.CameraController
import com.example.camera.CameraControllerEvent
import com.example.camera.ExposureController
import com.example.camera.ExposureTelemetry
import com.example.camera.FocusPeakingAnalyzer
import com.example.camera.FocusPeakingData
import com.example.camera.HistogramAnalyzer
import com.example.camera.HistogramData
import com.example.camera.PresetEvaluation
import com.example.camera.ProPreset
import com.example.camera.ShotGuideOverlay
import com.example.camera.ShotModifier
import com.example.camera.ShotPresetEngine
import com.example.camera.ShotPresetSpec
import com.example.hardware.AspectRatioMode
import com.example.hardware.CameraCompatibilityEngine
import com.example.hardware.CameraHardwareProfile
import com.example.hardware.CameraHardwareProfiler
import com.example.hardware.CameraRequestedSettings
import com.example.hardware.CompatibilityReport
import com.example.hardware.DeviceCalibrationEngine
import com.example.hardware.DeviceCapabilityMatrix
import com.example.hardware.ResolvedSessionPlan
import com.example.hardware.StreamConfigurationEngine
import com.example.processing.CameraProcessingEngine
import com.example.processing.PostProcessRecipe
import com.example.processing.RawDevelopmentSidecar
import com.example.processing.RawProcessingEngine
import com.example.processing.SensorProcessingConfig
import com.example.processing.SpotColorHue
import com.example.util.CameraPermissionState
import com.example.util.CapturedMediaItem
import com.example.util.MediaStoreRepository
import com.example.util.PermissionManager
import com.example.util.PhotoExifMetadata
import com.example.video.AudioMeterState
import com.example.video.AudioRecordingController
import com.example.video.CinemaProfileId
import com.example.video.DollyZoomDirection
import com.example.video.DollyZoomState
import com.example.video.ResolvedVideoConfig
import com.example.video.StabilizationStatusInfo
import com.example.video.VideoCodecOption
import com.example.video.VideoController
import com.example.video.VideoExposureController
import com.example.video.VideoHardwareCapabilities
import com.example.video.VideoMetadataManager
import com.example.video.VideoProcessingEngine
import com.example.video.VideoProfileEngine
import com.example.video.VideoRecordingState
import com.example.video.VideoResolutionTier
import com.example.video.VideoShutterGuidance
import com.example.video.VideoStabilizationEngine
import com.example.video.VideoStabilizationMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs

enum class CameraMode(val label: String) {
    AUTO("AUTO"),
    PRO("PRO"),
    SHOTS("SHOTS"),
    VIDEO("VIDEO")
}

enum class SelfTimerOption(val seconds: Int, val label: String) {
    OFF(0, "OFF"),
    THREE_SEC(3, "3s"),
    TEN_SEC(10, "10s");

    fun next(): SelfTimerOption = entries[(ordinal + 1) % entries.size]
}

enum class GridOverlayMode(val label: String) {
    OFF("Off"),
    RULE_OF_THIRDS("3×3"),
    GOLDEN_RATIO("Golden");

    fun next(): GridOverlayMode = entries[(ordinal + 1) % entries.size]
}

data class FocusReticleEvent(
    val normX: Float,
    val normY: Float,
    val id: Long
)

data class CameraUiState(
    val permissionState: CameraPermissionState = CameraPermissionState.NOT_REQUESTED,
    val matrix: DeviceCapabilityMatrix? = null,
    val activeCameraId: String? = null,
    val activeMode: CameraMode = CameraMode.AUTO,
    val settings: CameraRequestedSettings = CameraRequestedSettings(cameraId = "0"),
    val lastCompatibilityReport: CompatibilityReport? = null,
    val activeSessionPlan: ResolvedSessionPlan? = null,
    val telemetry: ExposureTelemetry = ExposureTelemetry(),
    val activePreset: ProPreset = ProPreset.AUTO,
    val presetEvaluations: List<PresetEvaluation> = emptyList(),
    val activeShot: ShotPresetSpec? = null,
    val activeModifiers: Set<ShotModifier> = emptySet(),
    val disabledModifiers: Map<ShotModifier, String> = emptyMap(),
    val selectedSpotColorHue: SpotColorHue = SpotColorHue.RED,
    val activeShotGuide: ShotGuideOverlay = ShotGuideOverlay.NONE,
    val showShotsSheet: Boolean = false,
    val selfTimer: SelfTimerOption = SelfTimerOption.OFF,
    val timerCountdownSeconds: Int? = null,
    val timelapseRunning: Boolean = false,
    val timelapseFrameCount: Int = 0,
    val lightenStackRunning: Boolean = false,
    val lightenStackFrameCount: Int = 0,
    val gridMode: GridOverlayMode = GridOverlayMode.OFF,
    val showTelemetryHud: Boolean = true,
    val showHistogram: Boolean = true,
    val showFocusPeaking: Boolean = false,
    val showHorizonLevel: Boolean = false,
    val histogramData: HistogramData = HistogramData(),
    val focusPeakingData: FocusPeakingData = FocusPeakingData(),
    val isCapturing: Boolean = false,
    val captureFlashPulse: Long = 0L,
    val focusReticle: FocusReticleEvent? = null,
    val overlayState: OverlayState = OverlayState(),
    val showOverlayControls: Boolean = false,
    val capturedMedia: List<CapturedMediaItem> = emptyList(),
    val selectedGalleryItem: CapturedMediaItem? = null,
    val selectedExifMetadata: PhotoExifMetadata? = null,
    val editingMediaItem: CapturedMediaItem? = null,
    val editingSidecar: RawDevelopmentSidecar? = null,
    val isExportingEdit: Boolean = false,
    val showGallery: Boolean = false,
    val showSettings: Boolean = false,
    val showOnboarding: Boolean = false,
    val videoCapabilities: VideoHardwareCapabilities? = null,
    val resolvedVideoConfig: ResolvedVideoConfig? = null,
    val videoRecordingState: VideoRecordingState = VideoRecordingState(),
    val videoShutterGuidance: VideoShutterGuidance? = null,
    val videoStabInfo: StabilizationStatusInfo? = null,
    val dollyZoomState: DollyZoomState = DollyZoomState(),
    val audioMeterState: AudioMeterState = AudioMeterState(),
    val pendingAudioPermissionRequest: Boolean = false,
    val coachTriggerReason: String? = null,
    val showCoachSheet: Boolean = false,
    val isLoadingCoach: Boolean = false,
    val coachAdvice: CoachAdviceResult? = null,
    val hasSavedGeminiKey: Boolean = false,
    val isTestingGeminiKey: Boolean = false,
    val geminiKeyTestResult: ApiKeyTestResult? = null,
    val statusBanner: String? = null
) {
    val activeProfile: CameraHardwareProfile?
        get() = matrix?.cameraById(activeCameraId)

    val canFlipCamera: Boolean
        get() {
            val m = matrix ?: return false
            return m.primaryRearCameraId != null &&
                m.primaryFrontCameraId != null &&
                m.primaryRearCameraId != m.primaryFrontCameraId
        }

    val latestThumbnailUri: Uri?
        get() = capturedMedia.firstOrNull { !it.isRawDng }?.uri ?: capturedMedia.firstOrNull()?.uri

    val effectiveGuideOverlay: ShotGuideOverlay
        get() = when {
            activeShotGuide != ShotGuideOverlay.NONE -> activeShotGuide
            gridMode == GridOverlayMode.RULE_OF_THIRDS -> ShotGuideOverlay.RULE_OF_THIRDS
            gridMode == GridOverlayMode.GOLDEN_RATIO -> ShotGuideOverlay.GOLDEN_RATIO
            else -> ShotGuideOverlay.NONE
        }
}

class CameraViewModel(application: Application) : AndroidViewModel(application) {

    private val streamEngine = StreamConfigurationEngine()
    private val hardwareProfiler = CameraHardwareProfiler(application, streamEngine)
    private val compatibilityEngine = CameraCompatibilityEngine()
    private val calibrationEngine = DeviceCalibrationEngine(application)
    private val exposureController = ExposureController()
    private val mediaStoreRepository = MediaStoreRepository(application)
    private val processingEngine = CameraProcessingEngine()
    val rawProcessingEngine = RawProcessingEngine(application, processingEngine, mediaStoreRepository)
    private val histogramAnalyzer = HistogramAnalyzer()
    private val focusPeakingAnalyzer = FocusPeakingAnalyzer()
    val permissionManager = PermissionManager(application)

    private val videoProfileEngine = VideoProfileEngine(application)
    private val videoMetadataManager = VideoMetadataManager(application)
    private val videoProcessingEngine = VideoProcessingEngine(application, videoMetadataManager)
    private val audioRecordingController = AudioRecordingController(application)
    private val geminiAdvisorService = GeminiAdvisorService(
        context = application,
        compatibilityEngine = compatibilityEngine
    )

    private val _uiState = MutableStateFlow(
        CameraUiState(
            showOnboarding = !permissionManager.isOnboardingCompleted(),
            hasSavedGeminiKey = geminiAdvisorService.keyVault.hasKey()
        )
    )
    val uiState: StateFlow<CameraUiState> = _uiState.asStateFlow()

    private val cameraController = CameraController(
        context = application,
        streamEngine = streamEngine,
        exposureController = exposureController,
        mediaStoreRepository = mediaStoreRepository,
        histogramAnalyzer = histogramAnalyzer,
        focusPeakingAnalyzer = focusPeakingAnalyzer,
        rawProcessingEngine = rawProcessingEngine,
        onEvent = ::handleCameraEvent
    )

    private val videoController = VideoController(
        context = application,
        metadataManager = videoMetadataManager,
        processingEngine = videoProcessingEngine,
        audioController = audioRecordingController,
        onTelemetryUpdate = { telemetry ->
            _uiState.update { it.copy(telemetry = telemetry) }
            recomputeVideoExposureGuidance()
        },
        onRecordingFinished = { savedUri, message ->
            viewModelScope.launch(Dispatchers.Main) {
                message?.let { showBanner(it) }
                if (savedUri != null) {
                    refreshGallery()
                }
                // Seamlessly restore photo Camera2 preview after MediaRecorder releases camera
                val st = _uiState.value
                if (!st.showGallery && st.editingMediaItem == null && st.permissionState == CameraPermissionState.GRANTED) {
                    cameraController.onResume(st.activeProfile, st.settings)
                }
                if (st.activeMode == CameraMode.VIDEO && !audioRecordingController.state.value.isMuted) {
                    audioRecordingController.startPreviewMonitoring()
                }
            }
        }
    )

    private var attachedTextureView: AutoFitTextureView? = null
    private var lastDisplayRotation: Int = Surface.ROTATION_0
    private val timelapseCapturedUris = mutableListOf<Uri>()
    private val lightenStackCapturedUris = mutableListOf<Uri>()
    private var timerJob: Job? = null
    private var timelapseJob: Job? = null
    private var lightenStackJob: Job? = null
    private var dollyZoomJob: Job? = null
    private var bannerJob: Job? = null
    private var lastCalibrationUpdateMs: Long = 0L

    init {
        viewModelScope.launch {
            exposureController.telemetry.collect { telemetry ->
                _uiState.update { it.copy(telemetry = telemetry) }
                if (_uiState.value.activeMode == CameraMode.VIDEO) {
                    recomputeVideoExposureGuidance()
                }
            }
        }
        viewModelScope.launch {
            histogramAnalyzer.histogram.collect { hist ->
                _uiState.update { it.copy(histogramData = hist) }
                if (_uiState.value.activeMode == CameraMode.VIDEO) {
                    recomputeVideoExposureGuidance()
                }
            }
        }
        viewModelScope.launch {
            focusPeakingAnalyzer.peaking.collect { peaking ->
                _uiState.update { it.copy(focusPeakingData = peaking) }
            }
        }
        viewModelScope.launch {
            videoController.recordingState.collect { recState ->
                _uiState.update { it.copy(videoRecordingState = recState) }
            }
        }
        viewModelScope.launch {
            audioRecordingController.state.collect { audioState ->
                _uiState.update { it.copy(audioMeterState = audioState) }
            }
        }
        discoverHardware()
        refreshGallery()
    }

    fun discoverHardware() {
        viewModelScope.launch(Dispatchers.IO) {
            val fresh = hardwareProfiler.buildDeviceCapabilityMatrix()
            val calibrated = calibrationEngine.loadPersistedMatrixIfMatching(fresh)
            val initialCameraId = calibrated.primaryRearCameraId ?: calibrated.cameras.firstOrNull()?.cameraId
            val initialProfile = calibrated.cameraById(initialCameraId)

            val initialRequested = CameraRequestedSettings(
                cameraId = initialCameraId ?: "0",
                aspectRatio = AspectRatioMode.RATIO_4_3
            )
            val report = initialProfile?.let {
                compatibilityEngine.validateAgainstProfile(it, initialRequested)
            }

            val videoCaps = initialProfile?.let { videoProfileEngine.inspectCapabilities(it) }
            val resolvedVideo = if (initialProfile != null && videoCaps != null) {
                audioRecordingController.configureHardwareAudio(
                    sampleRateHz = videoCaps.preferredSampleRateHz,
                    supportsStereo = videoCaps.supportsStereoAudio
                )
                videoProfileEngine.resolveCinemaProfile(
                    profileId = CinemaProfileId.CINEMATIC_24,
                    videoCaps = videoCaps,
                    cameraProfile = initialProfile
                )
            } else null
            val stabInfo = initialProfile?.let {
                VideoStabilizationEngine.evaluateStatus(
                    resolvedVideo?.stabilizationMode ?: VideoStabilizationMode.AUTOMATIC,
                    it
                )
            }

            _uiState.update { state ->
                state.copy(
                    matrix = calibrated,
                    activeCameraId = initialCameraId,
                    settings = report?.validatedSettings ?: initialRequested,
                    lastCompatibilityReport = report,
                    presetEvaluations = exposureController.evaluatePresets(initialProfile),
                    videoCapabilities = videoCaps,
                    resolvedVideoConfig = resolvedVideo,
                    videoStabInfo = stabInfo
                )
            }
            recomputeVideoExposureGuidance()
        }
    }

    fun updatePermissionState(state: CameraPermissionState) {
        _uiState.update { it.copy(permissionState = state) }
        if (state == CameraPermissionState.GRANTED) {
            onResumeCamera()
        }
    }

    fun attachTextureView(view: AutoFitTextureView, displayRotation: Int) {
        attachedTextureView = view
        lastDisplayRotation = displayRotation
        view.setAspectRatioMode(_uiState.value.settings.aspectRatio)
        cameraController.attachTextureView(view, displayRotation)
        if (_uiState.value.permissionState == CameraPermissionState.GRANTED && !_uiState.value.videoRecordingState.isLockedForConfig) {
            val profile = _uiState.value.activeProfile
            if (profile != null) {
                cameraController.openOrReconfigure(profile, _uiState.value.settings)
            }
        }
    }

    fun updateDisplayRotation(rotation: Int) {
        lastDisplayRotation = rotation
        cameraController.updateDisplayRotation(rotation)
    }

    fun onResumeCamera() {
        val state = _uiState.value
        if (state.permissionState != CameraPermissionState.GRANTED) return
        if (state.showGallery || state.editingMediaItem != null || state.showOnboarding) return
        if (state.videoRecordingState.isLockedForConfig) return
        cameraController.onResume(state.activeProfile, state.settings)
        if (state.activeMode == CameraMode.VIDEO && !audioRecordingController.state.value.isMuted) {
            audioRecordingController.startPreviewMonitoring()
        }
    }

    fun onPauseCamera() {
        cancelTimer()
        stopTimelapse(assembleVideo = false)
        stopLightenStack(assemble = false)
        stopDollyZoomRamp()
        if (_uiState.value.videoRecordingState.isActive) {
            videoController.stopRecording()
        }
        audioRecordingController.stopPreviewMonitoring()
        cameraController.onPause()
    }

    fun selectMode(mode: CameraMode) {
        val current = _uiState.value
        if (current.videoRecordingState.isLockedForConfig) {
            showBanner("Stop recording before switching modes")
            return
        }
        if (current.activeMode == mode) {
            if (mode == CameraMode.SHOTS) {
                openShotsSheet()
            }
            return
        }

        stopTimelapse()
        stopLightenStack(assemble = false)
        stopDollyZoomRamp()
        var updatedSettings = current.settings
        var activePreset = current.activePreset

        if (mode == CameraMode.AUTO) {
            audioRecordingController.stopPreviewMonitoring()
            updatedSettings = updatedSettings.copy(
                isManualExposure = false,
                iso = null,
                exposureTimeNs = null,
                isManualFocus = false,
                focusDistanceDiopters = null,
                aeLock = false,
                afLock = false,
                awbLock = false
            )
            activePreset = ProPreset.AUTO
            cameraController.configureAnalysisAndProcessing(
                enableYuvAnalysis = current.showHistogram || current.showFocusPeaking,
                enableFocusPeaking = current.showFocusPeaking,
                sensorConfig = SensorProcessingConfig(),
                postProcessRecipe = PostProcessRecipe(),
                isDocumentScan = false
            )
        } else if (mode == CameraMode.VIDEO) {
            val vConfig = current.resolvedVideoConfig
            updatedSettings = updatedSettings.copy(
                aspectRatio = vConfig?.profileId?.aspectRatioMode ?: AspectRatioMode.RATIO_16_9
            )
            if (!audioRecordingController.state.value.isMuted && permissionManager.isRecordAudioGranted()) {
                audioRecordingController.startPreviewMonitoring()
            }
        } else {
            audioRecordingController.stopPreviewMonitoring()
        }

        _uiState.update {
            it.copy(
                activeMode = mode,
                activePreset = activePreset,
                activeShot = if (mode == CameraMode.AUTO || mode == CameraMode.VIDEO) null else it.activeShot,
                activeModifiers = if (mode == CameraMode.AUTO || mode == CameraMode.VIDEO) emptySet() else it.activeModifiers,
                disabledModifiers = if (mode == CameraMode.AUTO || mode == CameraMode.VIDEO) emptyMap() else it.disabledModifiers,
                activeShotGuide = when (mode) {
                    CameraMode.AUTO -> ShotGuideOverlay.NONE
                    CameraMode.VIDEO -> it.resolvedVideoConfig?.profileId?.guideOverlay ?: ShotGuideOverlay.RULE_OF_THIRDS
                    else -> it.activeShotGuide
                },
                showShotsSheet = mode == CameraMode.SHOTS && it.activeShot == null,
                showOverlayControls = if (mode == CameraMode.SHOTS && it.overlayState.imageUri != null) true else it.showOverlayControls
            )
        }
        applyRequestedSettings(updatedSettings)
        if (mode == CameraMode.VIDEO) {
            recomputeVideoExposureGuidance()
        }
    }

    // --- 31-Preset Shot Engine & 8 Modifiers ---

    fun openShotsSheet() {
        _uiState.update { it.copy(showShotsSheet = true) }
    }

    fun closeShotsSheet() {
        _uiState.update { it.copy(showShotsSheet = false) }
    }

    fun selectShotPreset(preset: ShotPresetSpec) {
        stopTimelapse()
        stopLightenStack(assemble = false)
        val matrix = _uiState.value.matrix ?: return
        var targetCameraId = _uiState.value.activeCameraId
        if (preset.preferFrontCamera && matrix.primaryFrontCameraId != null) {
            targetCameraId = matrix.primaryFrontCameraId
        } else if (!preset.preferFrontCamera && _uiState.value.activeProfile?.isFrontFacing == true && matrix.primaryRearCameraId != null) {
            targetCameraId = matrix.primaryRearCameraId
        }
        val profile = matrix.cameraById(targetCameraId) ?: _uiState.value.activeProfile ?: return

        val resolved = ShotPresetEngine.resolveShot(
            preset = preset,
            requestedModifiers = preset.defaultActiveModifiers,
            matrix = matrix,
            profile = profile,
            exposureController = exposureController,
            compatibilityEngine = compatibilityEngine,
            currentRawEnabled = _uiState.value.settings.rawEnabled,
            spotColorHue = _uiState.value.selectedSpotColorHue
        )

        val timerOpt = when {
            resolved.recommendedTimerSeconds >= 10 -> SelfTimerOption.TEN_SEC
            resolved.recommendedTimerSeconds >= 3 -> SelfTimerOption.THREE_SEC
            else -> SelfTimerOption.OFF
        }

        val extStatus = processingEngine.resolveLayerAExtension(resolved.extensionPreference, profile)

        _uiState.update {
            it.copy(
                activeMode = CameraMode.SHOTS,
                activeCameraId = profile.cameraId,
                activeShot = preset,
                activeModifiers = resolved.activeModifiers,
                disabledModifiers = resolved.disabledModifiers,
                activeShotGuide = resolved.guideOverlay,
                showHorizonLevel = resolved.showLevelIndicator || it.showHorizonLevel,
                selfTimer = timerOpt,
                settings = resolved.settings,
                showShotsSheet = false,
                presetEvaluations = exposureController.evaluatePresets(profile)
            )
        }

        cameraController.configureAnalysisAndProcessing(
            enableYuvAnalysis = _uiState.value.showHistogram || _uiState.value.showFocusPeaking || resolved.settings.isManualFocus,
            enableFocusPeaking = _uiState.value.showFocusPeaking || resolved.settings.isManualFocus,
            sensorConfig = resolved.sensorProcessing,
            postProcessRecipe = resolved.postProcessRecipe,
            isDocumentScan = preset.isDocumentScan
        )
        cameraController.openOrReconfigure(profile, resolved.settings, forceSessionRecreate = true)

        val toast = resolved.adaptationSummary ?: if (extStatus.isSupportedByHardware) {
            "${preset.name} · ${extStatus.note}"
        } else {
            "${preset.name} ready"
        }
        showBanner(toast)
    }

    fun toggleShotModifier(modifier: ShotModifier) {
        val state = _uiState.value
        val preset = state.activeShot ?: return
        val matrix = state.matrix ?: return
        val profile = state.activeProfile ?: return

        val outcome = ShotPresetEngine.toggleModifier(
            modifier = modifier,
            currentModifiers = state.activeModifiers,
            preset = preset,
            profile = profile
        )

        val resolved = ShotPresetEngine.resolveShot(
            preset = preset,
            requestedModifiers = outcome.activeModifiers,
            matrix = matrix,
            profile = profile,
            exposureController = exposureController,
            compatibilityEngine = compatibilityEngine,
            currentRawEnabled = state.settings.rawEnabled,
            spotColorHue = state.selectedSpotColorHue
        )

        val timerOpt = if (ShotModifier.TRIPOD in resolved.activeModifiers && state.selfTimer == SelfTimerOption.OFF) {
            SelfTimerOption.THREE_SEC
        } else if (ShotModifier.HANDHELD in resolved.activeModifiers && preset.defaultTimerSeconds == 0) {
            SelfTimerOption.OFF
        } else {
            state.selfTimer
        }

        _uiState.update {
            it.copy(
                activeModifiers = resolved.activeModifiers,
                disabledModifiers = resolved.disabledModifiers,
                activeShotGuide = resolved.guideOverlay,
                settings = resolved.settings,
                selfTimer = timerOpt,
                showOverlayControls = if (modifier == ShotModifier.POSE_GUIDE && ShotModifier.POSE_GUIDE in resolved.activeModifiers && it.overlayState.imageUri != null) {
                    true
                } else it.showOverlayControls
            )
        }

        cameraController.configureAnalysisAndProcessing(
            enableYuvAnalysis = state.showHistogram || state.showFocusPeaking || resolved.settings.isManualFocus,
            enableFocusPeaking = state.showFocusPeaking || resolved.settings.isManualFocus,
            sensorConfig = resolved.sensorProcessing,
            postProcessRecipe = resolved.postProcessRecipe,
            isDocumentScan = preset.isDocumentScan
        )
        cameraController.openOrReconfigure(
            profile = profile,
            settings = resolved.settings,
            forceSessionRecreate = resolved.settings.aspectRatio != state.settings.aspectRatio
        )

        val message = outcome.toastMessage ?: if (modifier == ShotModifier.POSE_GUIDE && ShotModifier.POSE_GUIDE in resolved.activeModifiers && state.overlayState.imageUri == null) {
            "Pose Guide enabled — tap Layers icon to pick a reference pose"
        } else null
        message?.let {
            showBanner(it)
            if (outcome.toastMessage != null) {
                _uiState.update { st -> st.copy(coachTriggerReason = outcome.toastMessage) }
            }
        }
    }

    fun selectSpotColorHue(hue: SpotColorHue) {
        _uiState.update { it.copy(selectedSpotColorHue = hue) }
        val state = _uiState.value
        val preset = state.activeShot
        val matrix = state.matrix
        val profile = state.activeProfile
        if (preset != null && preset.supportsSpotColorHue && matrix != null && profile != null) {
            val resolved = ShotPresetEngine.resolveShot(
                preset = preset,
                requestedModifiers = state.activeModifiers,
                matrix = matrix,
                profile = profile,
                exposureController = exposureController,
                compatibilityEngine = compatibilityEngine,
                currentRawEnabled = state.settings.rawEnabled,
                spotColorHue = hue
            )
            cameraController.configureAnalysisAndProcessing(
                enableYuvAnalysis = state.showHistogram || state.showFocusPeaking || resolved.settings.isManualFocus,
                enableFocusPeaking = state.showFocusPeaking || resolved.settings.isManualFocus,
                sensorConfig = resolved.sensorProcessing,
                postProcessRecipe = resolved.postProcessRecipe,
                isDocumentScan = preset.isDocumentScan
            )
            showBanner("Spot Color: isolating ${hue.label} against monochrome")
        }
    }

    fun clearActiveShot() {
        stopTimelapse()
        stopLightenStack(assemble = false)
        val profile = _uiState.value.activeProfile
        val resetSettings = _uiState.value.settings.copy(
            isManualExposure = false,
            iso = null,
            exposureTimeNs = null,
            isManualFocus = false,
            focusDistanceDiopters = null,
            exposureCompensationIndex = 0,
            aeLock = false,
            awbLock = false,
            aspectRatio = AspectRatioMode.RATIO_4_3
        )
        _uiState.update {
            it.copy(
                activeShot = null,
                activeModifiers = emptySet(),
                disabledModifiers = emptyMap(),
                activeShotGuide = ShotGuideOverlay.NONE,
                selfTimer = SelfTimerOption.OFF
            )
        }
        cameraController.configureAnalysisAndProcessing(
            enableYuvAnalysis = _uiState.value.showHistogram || _uiState.value.showFocusPeaking,
            enableFocusPeaking = _uiState.value.showFocusPeaking,
            sensorConfig = SensorProcessingConfig(),
            postProcessRecipe = PostProcessRecipe(),
            isDocumentScan = false
        )
        if (profile != null) {
            applyRequestedSettings(resetSettings, forceSessionRecreate = true)
        }
    }

    // --- Analyzers & HUD Toggles ---

    fun toggleHistogram() {
        val next = !_uiState.value.showHistogram
        _uiState.update { it.copy(showHistogram = next) }
        syncAnalyzerConfig()
    }

    fun toggleFocusPeaking() {
        val next = !_uiState.value.showFocusPeaking
        _uiState.update { it.copy(showFocusPeaking = next) }
        syncAnalyzerConfig()
    }

    fun toggleHorizonLevel() {
        _uiState.update { it.copy(showHorizonLevel = !it.showHorizonLevel) }
    }

    private fun syncAnalyzerConfig() {
        val st = _uiState.value
        val activeShot = st.activeShot
        cameraController.configureAnalysisAndProcessing(
            enableYuvAnalysis = st.showHistogram || st.showFocusPeaking || st.settings.isManualFocus,
            enableFocusPeaking = st.showFocusPeaking || st.settings.isManualFocus,
            sensorConfig = SensorProcessingConfig(),
            postProcessRecipe = activeShot?.postProcessRecipe ?: PostProcessRecipe(),
            isDocumentScan = activeShot?.isDocumentScan == true
        )
    }

    // --- Standard Camera Controls ---

    fun cycleFlashMode() {
        val profile = _uiState.value.activeProfile ?: return
        if (!profile.photoCapabilities.flashAvailable.value) {
            showBanner("Flash hardware unavailable on this camera")
            return
        }
        val nextFlash = _uiState.value.settings.flashMode.next()
        applyRequestedSettings(_uiState.value.settings.copy(flashMode = nextFlash))
    }

    fun cycleAspectRatio() {
        val next = _uiState.value.settings.aspectRatio.next()
        applyRequestedSettings(_uiState.value.settings.copy(aspectRatio = next), forceSessionRecreate = true)
    }

    fun cycleSelfTimer() {
        cancelTimer()
        _uiState.update { it.copy(selfTimer = it.selfTimer.next()) }
    }

    fun cycleGridMode() {
        _uiState.update { it.copy(gridMode = it.gridMode.next()) }
    }

    fun toggleTelemetryHud() {
        _uiState.update { it.copy(showTelemetryHud = !it.showTelemetryHud) }
    }

    fun flipCamera() {
        val matrix = _uiState.value.matrix ?: return
        val current = _uiState.value.activeProfile ?: return
        val targetId = if (current.isBackFacing) matrix.primaryFrontCameraId else matrix.primaryRearCameraId
        if (targetId == null || targetId == current.cameraId) return
        switchCamera(targetId)
    }

    fun switchCamera(targetCameraId: String) {
        if (_uiState.value.videoRecordingState.isLockedForConfig) {
            showBanner("Stop recording before switching cameras")
            return
        }
        val matrix = _uiState.value.matrix ?: return
        val targetProfile = matrix.cameraById(targetCameraId) ?: return
        cancelTimer()
        stopTimelapse()
        stopLightenStack(assemble = false)
        stopDollyZoomRamp()
        val resetSettings = CameraRequestedSettings(
            cameraId = targetCameraId,
            aspectRatio = _uiState.value.settings.aspectRatio,
            rawEnabled = _uiState.value.settings.rawEnabled && targetProfile.photoCapabilities.rawCapture.value
        )
        val report = compatibilityEngine.validateAgainstProfile(targetProfile, resetSettings)
        val disabledMods = _uiState.value.activeShot?.let {
            ShotPresetEngine.computeDisabledModifiers(it, targetProfile)
        }.orEmpty()

        val videoCaps = videoProfileEngine.inspectCapabilities(targetProfile)
        val currentCinema = _uiState.value.resolvedVideoConfig?.profileId ?: CinemaProfileId.CINEMATIC_24
        val resolvedVideo = videoProfileEngine.resolveCinemaProfile(
            profileId = currentCinema,
            videoCaps = videoCaps,
            cameraProfile = targetProfile
        )
        val stabInfo = VideoStabilizationEngine.evaluateStatus(resolvedVideo.stabilizationMode, targetProfile)

        _uiState.update {
            it.copy(
                activeCameraId = targetCameraId,
                settings = report.validatedSettings,
                lastCompatibilityReport = report,
                disabledModifiers = disabledMods,
                activePreset = ProPreset.AUTO,
                presetEvaluations = exposureController.evaluatePresets(targetProfile),
                videoCapabilities = videoCaps,
                resolvedVideoConfig = resolvedVideo,
                videoStabInfo = stabInfo
            )
        }
        cameraController.openOrReconfigure(targetProfile, report.validatedSettings, forceSessionRecreate = true)
    }

    fun setZoomRatio(zoomRatio: Float) {
        val profile = _uiState.value.activeProfile ?: return
        val range = profile.lensProfile.zoomRatioRange.value
        val clamped = zoomRatio.coerceIn(range.min, range.max)
        if (abs(clamped - _uiState.value.settings.zoomRatio) < 0.01f) return
        applyRequestedSettings(_uiState.value.settings.copy(zoomRatio = clamped))
    }

    fun onPinchZoomScale(scaleFactor: Float) {
        val current = _uiState.value.settings.zoomRatio
        setZoomRatio(current * scaleFactor)
    }

    fun onViewfinderTap(normX: Float, normY: Float) {
        if (_uiState.value.settings.isManualFocus) return
        _uiState.update {
            it.copy(focusReticle = FocusReticleEvent(normX, normY, System.currentTimeMillis()))
        }
        cameraController.triggerTapToFocus(normX, normY)
    }

    // --- Pro Manual Controls ---

    fun selectProPreset(preset: ProPreset) {
        val profile = _uiState.value.activeProfile ?: return
        if (preset == ProPreset.AUTO) {
            resetAutoExposure()
            return
        }
        val pair = exposureController.computePresetPair(preset, profile)
        if (pair == null) {
            showBanner("${preset.label} requires manual sensor support")
            return
        }
        val (iso, shutterNs) = pair
        _uiState.update { it.copy(activePreset = preset) }
        applyRequestedSettings(
            _uiState.value.settings.copy(
                isManualExposure = true,
                iso = iso,
                exposureTimeNs = shutterNs,
                aeLock = false
            )
        )
    }

    fun setManualIso(iso: Int) {
        val profile = _uiState.value.activeProfile ?: return
        val current = _uiState.value.settings
        val (targetIso, targetShutter) = if (!current.isManualExposure) {
            exposureController.computeReciprocalShutterForTargetIso(iso, profile) ?: return
        } else {
            val existingShutter = current.exposureTimeNs
                ?: _uiState.value.telemetry.confirmedExposureTimeNs
                ?: 16_666_667L
            iso to existingShutter
        }
        _uiState.update { it.copy(activePreset = ProPreset.AUTO) }
        applyRequestedSettings(
            current.copy(
                isManualExposure = true,
                iso = targetIso,
                exposureTimeNs = targetShutter,
                aeLock = false
            )
        )
    }

    fun setManualShutter(shutterNs: Long) {
        val profile = _uiState.value.activeProfile ?: return
        val current = _uiState.value.settings
        val (targetIso, targetShutter) = if (!current.isManualExposure) {
            exposureController.computeReciprocalIsoForTargetShutter(shutterNs, profile) ?: return
        } else {
            val existingIso = current.iso
                ?: _uiState.value.telemetry.confirmedIso
                ?: profile.photoCapabilities.isoRange.value?.min
                ?: 100
            existingIso to shutterNs
        }
        _uiState.update { it.copy(activePreset = ProPreset.AUTO) }
        applyRequestedSettings(
            current.copy(
                isManualExposure = true,
                iso = targetIso,
                exposureTimeNs = targetShutter,
                aeLock = false
            )
        )
    }

    fun resetAutoExposure() {
        _uiState.update { it.copy(activePreset = ProPreset.AUTO) }
        applyRequestedSettings(
            _uiState.value.settings.copy(
                isManualExposure = false,
                iso = null,
                exposureTimeNs = null
            )
        )
    }

    fun setManualFocus(diopters: Float) {
        applyRequestedSettings(
            _uiState.value.settings.copy(
                isManualFocus = true,
                focusDistanceDiopters = diopters,
                afLock = false
            )
        )
        syncAnalyzerConfig()
    }

    fun resetAutoFocus() {
        applyRequestedSettings(
            _uiState.value.settings.copy(
                isManualFocus = false,
                focusDistanceDiopters = null
            )
        )
        syncAnalyzerConfig()
    }

    fun setEvIndex(index: Int) {
        applyRequestedSettings(_uiState.value.settings.copy(exposureCompensationIndex = index))
    }

    fun setAwbMode(mode: Int) {
        applyRequestedSettings(_uiState.value.settings.copy(awbMode = mode))
    }

    fun toggleAeLock() {
        applyRequestedSettings(_uiState.value.settings.copy(aeLock = !_uiState.value.settings.aeLock))
    }

    fun toggleAfLock() {
        applyRequestedSettings(_uiState.value.settings.copy(afLock = !_uiState.value.settings.afLock))
    }

    fun toggleAwbLock() {
        applyRequestedSettings(_uiState.value.settings.copy(awbLock = !_uiState.value.settings.awbLock))
    }

    fun toggleRawCapture() {
        val nextRaw = !_uiState.value.settings.rawEnabled
        applyRequestedSettings(_uiState.value.settings.copy(rawEnabled = nextRaw), forceSessionRecreate = true)
    }

    // --- Shutter, Self-Timer & Timelapse Interval Capture ---

    fun triggerCapture(displayRotation: Int = Surface.ROTATION_0) {
        val state = _uiState.value
        lastDisplayRotation = displayRotation

        // VIDEO mode: start/stop native Camera2 + MediaRecorder recording
        if (state.activeMode == CameraMode.VIDEO) {
            if (state.videoRecordingState.isActive) {
                videoController.stopRecording()
                return
            }
            if (state.videoRecordingState.isLockedForConfig) return

            val audioMuted = audioRecordingController.state.value.isMuted
            if (!audioMuted && !permissionManager.isRecordAudioGranted()) {
                _uiState.update { it.copy(pendingAudioPermissionRequest = true) }
                return
            }
            startVideoRecordingNow(displayRotation, withAudio = !audioMuted)
            return
        }

        // Timelapse preset toggles interval capture start/stop + optional MP4 assembly
        if (state.activeShot?.isTimelapse == true) {
            if (state.timelapseRunning) {
                stopTimelapse(assembleVideo = true)
            } else {
                startTimelapse(state.activeShot.timelapseIntervalSec, displayRotation)
            }
            return
        }

        // Lighten Stacking presets (Star Trails / Light Painting) accumulate brightest pixels across frames
        if (state.activeShot?.isLightenStack == true) {
            if (state.lightenStackRunning) {
                stopLightenStack(assemble = true)
            } else {
                startLightenStack(state.activeShot, displayRotation)
            }
            return
        }

        if (state.isCapturing) return
        if (state.timerCountdownSeconds != null) {
            cancelTimer()
            return
        }
        val timerSec = state.selfTimer.seconds
        if (timerSec > 0) {
            timerJob = viewModelScope.launch {
                for (rem in timerSec downTo 1) {
                    _uiState.update { it.copy(timerCountdownSeconds = rem) }
                    delay(1000L)
                }
                _uiState.update { it.copy(timerCountdownSeconds = null) }
                executeCaptureNow(displayRotation)
            }
        } else {
            executeCaptureNow(displayRotation)
        }
    }

    fun onAudioPermissionResult(granted: Boolean, displayRotation: Int) {
        _uiState.update { it.copy(pendingAudioPermissionRequest = false) }
        if (granted) {
            startVideoRecordingNow(displayRotation, withAudio = !audioRecordingController.state.value.isMuted)
        } else {
            showBanner("Microphone denied — recording video without audio")
            startVideoRecordingNow(displayRotation, withAudio = false)
        }
    }

    private fun startVideoRecordingNow(displayRotation: Int, withAudio: Boolean) {
        val state = _uiState.value
        val profile = state.activeProfile ?: return
        val videoConfig = state.resolvedVideoConfig ?: return
        val textureView = attachedTextureView
        if (textureView == null) {
            showBanner("Viewfinder surface not ready")
            return
        }

        // Hand off camera hardware cleanly from photo CameraController to VideoController
        cameraController.onPause()
        videoController.startRecording(
            textureView = textureView,
            profile = profile,
            videoConfig = videoConfig,
            settings = state.settings,
            rotation = displayRotation,
            withAudio = withAudio
        )
    }

    // --- Video Cinematography Controls ---

    fun selectCinemaProfile(profileId: CinemaProfileId) {
        val st = _uiState.value
        if (st.videoRecordingState.isLockedForConfig) return
        val profile = st.activeProfile ?: return
        val caps = st.videoCapabilities ?: return
        val resolved = videoProfileEngine.resolveCinemaProfile(
            profileId = profileId,
            videoCaps = caps,
            cameraProfile = profile
        )
        applyResolvedVideoConfig(resolved, profile)
        val note = resolved.adaptationNotes.firstOrNull() ?: "${profileId.title} · ${profileId.oneLineTip}"
        showBanner(note)
        if (resolved.adaptationNotes.isNotEmpty()) {
            _uiState.update { it.copy(coachTriggerReason = resolved.adaptationNotes.first()) }
        }
    }

    fun selectVideoResolution(tier: VideoResolutionTier) {
        val st = _uiState.value
        if (st.videoRecordingState.isLockedForConfig) return
        val profile = st.activeProfile ?: return
        val caps = st.videoCapabilities ?: return
        val current = st.resolvedVideoConfig ?: return
        val resolved = videoProfileEngine.resolveCinemaProfile(
            profileId = current.profileId,
            videoCaps = caps,
            cameraProfile = profile,
            requestedTierOverride = tier,
            requestedFpsOverride = current.fps,
            requestedCodecOverride = current.codec,
            requestedStabOverride = current.stabilizationMode
        )
        applyResolvedVideoConfig(resolved, profile)
    }

    fun selectVideoFps(fps: Int) {
        val st = _uiState.value
        if (st.videoRecordingState.isLockedForConfig) return
        val profile = st.activeProfile ?: return
        val caps = st.videoCapabilities ?: return
        val current = st.resolvedVideoConfig ?: return
        val resolved = videoProfileEngine.resolveCinemaProfile(
            profileId = current.profileId,
            videoCaps = caps,
            cameraProfile = profile,
            requestedTierOverride = current.resolutionTier,
            requestedFpsOverride = fps,
            requestedCodecOverride = current.codec,
            requestedStabOverride = current.stabilizationMode
        )
        applyResolvedVideoConfig(resolved, profile)
    }

    fun cycleVideoCodec() {
        val st = _uiState.value
        if (st.videoRecordingState.isLockedForConfig) return
        val profile = st.activeProfile ?: return
        val caps = st.videoCapabilities ?: return
        val current = st.resolvedVideoConfig ?: return
        if (caps.supportedCodecs.size <= 1) return
        val nextCodec = if (current.codec == VideoCodecOption.H264) VideoCodecOption.H265_HEVC else VideoCodecOption.H264
        val resolved = videoProfileEngine.resolveCinemaProfile(
            profileId = current.profileId,
            videoCaps = caps,
            cameraProfile = profile,
            requestedTierOverride = current.resolutionTier,
            requestedFpsOverride = current.fps,
            requestedCodecOverride = nextCodec,
            requestedStabOverride = current.stabilizationMode
        )
        applyResolvedVideoConfig(resolved, profile)
    }

    fun selectVideoStabilization(mode: VideoStabilizationMode) {
        val st = _uiState.value
        if (st.videoRecordingState.isLockedForConfig) return
        val profile = st.activeProfile ?: return
        val caps = st.videoCapabilities ?: return
        val current = st.resolvedVideoConfig ?: return
        val resolved = videoProfileEngine.resolveCinemaProfile(
            profileId = current.profileId,
            videoCaps = caps,
            cameraProfile = profile,
            requestedTierOverride = current.resolutionTier,
            requestedFpsOverride = current.fps,
            requestedCodecOverride = current.codec,
            requestedStabOverride = mode
        )
        applyResolvedVideoConfig(resolved, profile)
    }

    fun toggleVideoAudioMute() {
        if (_uiState.value.videoRecordingState.isLockedForConfig) return
        audioRecordingController.toggleMute()
        if (!audioRecordingController.state.value.isMuted && _uiState.value.activeMode == CameraMode.VIDEO) {
            audioRecordingController.startPreviewMonitoring()
        }
    }

    fun cycleVideoAudioSource() {
        if (_uiState.value.videoRecordingState.isLockedForConfig) return
        audioRecordingController.cycleSource()
        showBanner("Audio source: ${audioRecordingController.state.value.selectedSource.label}")
    }

    fun toggleVideoPauseResume() {
        videoController.togglePauseResume()
    }

    fun apply180DegreeShutterRule() {
        val st = _uiState.value
        val profile = st.activeProfile ?: return
        val fps = st.resolvedVideoConfig?.fps ?: 30
        val computed = VideoExposureController.compute180RuleManualExposure(fps, profile, st.telemetry)
        if (computed == null) {
            val msg = "Manual 180° shutter unsupported on ${profile.hardwareLevelName} sensor"
            showBanner(msg)
            _uiState.update { it.copy(coachTriggerReason = msg) }
            return
        }
        val nextSettings = st.settings.copy(
            isManualExposure = true,
            iso = computed.first,
            exposureTimeNs = computed.second,
            exposureCompensationIndex = 0
        )
        applyRequestedSettings(nextSettings)
        if (st.videoRecordingState.isActive) {
            videoController.updateLiveVideoSettings(nextSettings)
        }
        showBanner("180° Shutter locked: ${ExposureController.formatShutterSpeed(computed.second)} · ISO ${computed.first}")
        recomputeVideoExposureGuidance()
    }

    // --- Dolly Zoom Constant-Speed Ramp Controls ---

    fun setDollyZoomDirection(direction: DollyZoomDirection) {
        if (_uiState.value.dollyZoomState.isRunning) return
        val bounds = computeDollyZoomBounds(_uiState.value.activeProfile)
        val start = if (direction == DollyZoomDirection.ZOOM_IN) bounds.first else bounds.second
        val end = if (direction == DollyZoomDirection.ZOOM_IN) bounds.second else bounds.first
        _uiState.update {
            it.copy(
                dollyZoomState = it.dollyZoomState.copy(
                    direction = direction,
                    progress = 0f,
                    startZoom = start,
                    endZoom = end
                )
            )
        }
        setZoomRatio(start)
    }

    fun setDollyZoomDuration(seconds: Float) {
        if (_uiState.value.dollyZoomState.isRunning) return
        val clamped = seconds.coerceIn(2f, 12f)
        _uiState.update {
            it.copy(dollyZoomState = it.dollyZoomState.copy(durationSeconds = clamped))
        }
    }

    fun toggleDollyZoomRamp() {
        if (_uiState.value.dollyZoomState.isRunning) {
            stopDollyZoomRamp()
            showBanner("Dolly Zoom ramp stopped")
            return
        }
        val profile = _uiState.value.activeProfile ?: return
        val bounds = computeDollyZoomBounds(profile)
        if (bounds.second - bounds.first < 0.1f) {
            showBanner("Optical/digital zoom range too narrow for Dolly Zoom on this camera")
            return
        }

        val current = _uiState.value.dollyZoomState
        val durationMs = (current.durationSeconds * 1000f).toLong().coerceIn(2000L, 12000L)
        val start = if (current.direction == DollyZoomDirection.ZOOM_IN) bounds.first else bounds.second
        val end = if (current.direction == DollyZoomDirection.ZOOM_IN) bounds.second else bounds.first

        _uiState.update {
            it.copy(
                dollyZoomState = it.dollyZoomState.copy(
                    isRunning = true,
                    progress = 0f,
                    startZoom = start,
                    endZoom = end
                )
            )
        }
        showBanner("Dolly Zoom ${current.direction.label} (${String.format(java.util.Locale.US, "%.1fs", current.durationSeconds)})")

        dollyZoomJob?.cancel()
        dollyZoomJob = viewModelScope.launch {
            val stepMs = 33L // ~30fps smooth zoom steps
            val startedAt = System.currentTimeMillis()
            while (isActive) {
                val elapsed = System.currentTimeMillis() - startedAt
                val progress = (elapsed.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                val targetZoom = VideoProfileEngine.computeDollyZoomRatio(
                    progress = progress,
                    direction = current.direction,
                    minZoom = bounds.first,
                    maxZoom = bounds.second
                )
                setZoomRatio(targetZoom)
                _uiState.update {
                    it.copy(dollyZoomState = it.dollyZoomState.copy(progress = progress))
                }
                if (progress >= 1f) {
                    _uiState.update {
                        it.copy(dollyZoomState = it.dollyZoomState.copy(isRunning = false, progress = 1f))
                    }
                    break
                }
                delay(stepMs)
            }
        }
    }

    fun stopDollyZoomRamp() {
        dollyZoomJob?.cancel()
        dollyZoomJob = null
        if (_uiState.value.dollyZoomState.isRunning) {
            _uiState.update {
                it.copy(dollyZoomState = it.dollyZoomState.copy(isRunning = false))
            }
        }
    }

    private fun computeDollyZoomBounds(profile: CameraHardwareProfile?): Pair<Float, Float> {
        val range = profile?.lensProfile?.zoomRatioRange?.value ?: return 1.0f to 1.0f
        val minZ = if (range.min < 1.0f && range.max >= 2.0f) 1.0f else range.min
        val maxZ = range.max.coerceAtMost(3.0f).coerceAtLeast(minZ)
        return minZ to maxZ
    }

    private fun applyResolvedVideoConfig(resolved: ResolvedVideoConfig, profile: CameraHardwareProfile) {
        stopDollyZoomRamp()
        val stabInfo = VideoStabilizationEngine.evaluateStatus(resolved.stabilizationMode, profile)
        val evStep = profile.photoCapabilities.exposureCompensationStep.value ?: 0.333f
        val targetEvIdx = (resolved.profileId.targetEvStops / evStep).toInt()
        val bounds = computeDollyZoomBounds(profile)
        val currentDolly = _uiState.value.dollyZoomState
        val startZ = if (currentDolly.direction == DollyZoomDirection.ZOOM_IN) bounds.first else bounds.second
        val endZ = if (currentDolly.direction == DollyZoomDirection.ZOOM_IN) bounds.second else bounds.first
        val updatedSettings = _uiState.value.settings.copy(
            aspectRatio = resolved.profileId.aspectRatioMode,
            awbMode = if (profile.photoCapabilities.awbModes.value.contains(resolved.profileId.preferAwbMode)) {
                resolved.profileId.preferAwbMode
            } else _uiState.value.settings.awbMode,
            exposureCompensationIndex = if (_uiState.value.settings.isManualExposure) 0 else targetEvIdx
        )
        _uiState.update {
            it.copy(
                resolvedVideoConfig = resolved,
                videoStabInfo = stabInfo,
                activeShotGuide = resolved.profileId.guideOverlay,
                dollyZoomState = currentDolly.copy(
                    isRunning = false,
                    progress = 0f,
                    startZoom = startZ,
                    endZoom = endZ
                )
            )
        }
        applyRequestedSettings(updatedSettings)
        recomputeVideoExposureGuidance()
    }

    private fun recomputeVideoExposureGuidance() {
        val st = _uiState.value
        val fps = st.resolvedVideoConfig?.fps ?: return
        val guidance = VideoExposureController.evaluateVideoExposure(
            fps = fps,
            profile = st.activeProfile,
            telemetry = st.telemetry,
            histogram = st.histogramData,
            manualShutterNs = if (st.settings.isManualExposure) st.settings.exposureTimeNs else null,
            manualIso = if (st.settings.isManualExposure) st.settings.iso else null
        )
        _uiState.update {
            it.copy(
                videoShutterGuidance = guidance,
                coachTriggerReason = if (guidance.zebraWarningActive || guidance.ndFilterSuggestion != null) {
                    guidance.warningMessage ?: it.coachTriggerReason
                } else it.coachTriggerReason
            )
        }
    }

    // --- Gemini REST AI Coach & Keystore Vault ---

    fun requestCoachAdvice(customReason: String? = null) {
        val st = _uiState.value
        val matrix = st.matrix ?: return
        val profile = st.activeProfile ?: return

        val problem = customReason
            ?: st.coachTriggerReason
            ?: st.videoShutterGuidance?.warningMessage
            ?: st.lastCompatibilityReport?.adjustments?.firstOrNull()?.let { "${it.parameter}: ${it.reason}" }
            ?: if (st.activeMode == CameraMode.VIDEO) {
                "Optimize ${st.resolvedVideoConfig?.profileId?.title ?: "Video"} exposure & 180° shutter cadence"
            } else {
                "Optimize ${st.activeShot?.name ?: st.activeMode.label} exposure triangle for ${profile.hardwareLevelName} hardware"
            }

        _uiState.update { it.copy(showCoachSheet = true, isLoadingCoach = true, coachAdvice = null) }

        val ctx = CoachRequestContext(
            isVideoMode = st.activeMode == CameraMode.VIDEO,
            activeShot = st.activeShot,
            activeModifiers = st.activeModifiers,
            activeVideoConfig = st.resolvedVideoConfig,
            conflictOrProblemSummary = problem,
            currentSettings = st.settings,
            telemetry = st.telemetry
        )

        viewModelScope.launch {
            val result = geminiAdvisorService.advise(matrix, profile, ctx)
            _uiState.update { it.copy(isLoadingCoach = false, coachAdvice = result) }
        }
    }

    fun applyCoachSettings() {
        val advice = _uiState.value.coachAdvice ?: return
        applyRequestedSettings(advice.validatedSettings)
        if (_uiState.value.videoRecordingState.isActive) {
            videoController.updateLiveVideoSettings(advice.validatedSettings)
        }
        _uiState.update {
            it.copy(
                showCoachSheet = false,
                coachTriggerReason = null
            )
        }
        showBanner("Applied ${advice.source.label} settings: ${advice.recommendedSummary}")
    }

    fun dismissCoachSheet() {
        _uiState.update { it.copy(showCoachSheet = false) }
    }

    fun saveGeminiApiKey(rawKey: String) {
        val saved = geminiAdvisorService.keyVault.saveApiKey(rawKey)
        _uiState.update {
            it.copy(
                hasSavedGeminiKey = geminiAdvisorService.keyVault.hasKey(),
                geminiKeyTestResult = if (saved) {
                    ApiKeyTestResult(true, "Key encrypted & stored in Android Keystore")
                } else {
                    ApiKeyTestResult(false, "Invalid key length — nothing saved")
                }
            )
        }
    }

    fun clearGeminiApiKey() {
        geminiAdvisorService.keyVault.clearApiKey()
        _uiState.update {
            it.copy(
                hasSavedGeminiKey = false,
                geminiKeyTestResult = ApiKeyTestResult(true, "Saved key cleared — Offline Math Engine active")
            )
        }
    }

    fun testGeminiApiKey(candidateKey: String? = null) {
        if (_uiState.value.isTestingGeminiKey) return
        _uiState.update { it.copy(isTestingGeminiKey = true, geminiKeyTestResult = null) }
        viewModelScope.launch {
            val res = geminiAdvisorService.testApiKeyConnection(candidateKey)
            _uiState.update { it.copy(isTestingGeminiKey = false, geminiKeyTestResult = res) }
        }
    }

    // --- Onboarding ---

    fun completeOnboarding() {
        permissionManager.setOnboardingCompleted(true)
        _uiState.update { it.copy(showOnboarding = false) }
        onResumeCamera()
    }

    fun replayOnboarding() {
        _uiState.update { it.copy(showSettings = false, showOnboarding = true) }
    }

    private fun startTimelapse(intervalSec: Int, displayRotation: Int) {
        stopTimelapse(assembleVideo = false)
        timelapseCapturedUris.clear()
        val health = videoProcessingEngine.inspectDeviceHealth()
        _uiState.update { it.copy(timelapseRunning = true, timelapseFrameCount = 0) }
        showBanner(health.warningMessage ?: "Timelapse started (${intervalSec}s interval) — keep app open")
        timelapseJob = viewModelScope.launch {
            while (isActive) {
                val h = videoProcessingEngine.inspectDeviceHealth()
                if (h.thermalLevel.shouldStop) {
                    stopTimelapse(assembleVideo = true)
                    showBanner(h.thermalLevel.label)
                    break
                }
                if (!_uiState.value.isCapturing) {
                    executeCaptureNow(displayRotation)
                    _uiState.update { it.copy(timelapseFrameCount = it.timelapseFrameCount + 1) }
                }
                delay(intervalSec.coerceAtLeast(1) * 1000L)
            }
        }
    }

    fun stopTimelapse(assembleVideo: Boolean = false) {
        val wasRunning = _uiState.value.timelapseRunning
        timelapseJob?.cancel()
        timelapseJob = null
        if (wasRunning) {
            _uiState.update { it.copy(timelapseRunning = false) }
            val frames = timelapseCapturedUris.toList()
            timelapseCapturedUris.clear()
            if (assembleVideo && frames.size >= 2) {
                showBanner("Assembling ${frames.size} timelapse frames to Movies/VijaysView…")
                viewModelScope.launch {
                    val result = videoProcessingEngine.assembleTimelapseFromUris(frames)
                    showBanner(result.message)
                }
            } else if (assembleVideo) {
                showBanner("Timelapse stopped (${frames.size} frame(s) saved)")
            }
        }
    }

    private fun startLightenStack(preset: ShotPresetSpec, displayRotation: Int) {
        stopLightenStack(assemble = false)
        lightenStackCapturedUris.clear()
        val health = videoProcessingEngine.inspectDeviceHealth()
        _uiState.update { it.copy(lightenStackRunning = true, lightenStackFrameCount = 0) }
        showBanner(health.warningMessage ?: "${preset.name} Lighten stack started — tap shutter to blend")

        val intervalMs = preset.stackIntervalSec.coerceAtLeast(1) * 1000L
        lightenStackJob = viewModelScope.launch {
            while (isActive) {
                val h = videoProcessingEngine.inspectDeviceHealth()
                if (h.thermalLevel.shouldStop) {
                    stopLightenStack(assemble = true)
                    showBanner(h.thermalLevel.label)
                    break
                }
                if (!_uiState.value.isCapturing) {
                    executeCaptureNow(displayRotation)
                    _uiState.update { it.copy(lightenStackFrameCount = it.lightenStackFrameCount + 1) }
                }
                delay(intervalMs)
            }
        }
    }

    fun stopLightenStack(assemble: Boolean = false) {
        val wasRunning = _uiState.value.lightenStackRunning
        lightenStackJob?.cancel()
        lightenStackJob = null
        if (wasRunning) {
            _uiState.update { it.copy(lightenStackRunning = false) }
            val frames = lightenStackCapturedUris.toList()
            lightenStackCapturedUris.clear()
            if (assemble && frames.size >= 2) {
                showBanner("Blending ${frames.size} frames with Lighten stacking…")
                viewModelScope.launch {
                    val stackedUri = rawProcessingEngine.stackLightenFramesToMediaStore(frames)
                    if (stackedUri != null) {
                        showBanner("Saved ${frames.size}-frame Lighten composite to Pictures/VijaysView")
                        refreshGallery()
                    } else {
                        showBanner("Lighten stack saved individual frames")
                    }
                }
            } else if (assemble) {
                showBanner("Stack stopped (${frames.size} frame(s) saved)")
            }
        }
    }

    fun cancelTimer() {
        timerJob?.cancel()
        timerJob = null
        _uiState.update { it.copy(timerCountdownSeconds = null) }
    }

    private fun executeCaptureNow(displayRotation: Int) {
        _uiState.update {
            it.copy(
                isCapturing = true,
                captureFlashPulse = System.currentTimeMillis()
            )
        }
        cameraController.captureStillPhoto(displayRotation)
    }

    // --- Ghost Reference Overlay ---

    fun setOverlayImage(uri: Uri) {
        _uiState.update {
            it.copy(
                overlayState = OverlayState(
                    imageUri = uri,
                    opacity = 0.42f,
                    renderMode = OverlayRenderMode.NORMAL,
                    isLocked = false,
                    isVisible = true
                ),
                showOverlayControls = true,
                showGallery = false
            )
        }
        showBanner("Reference overlay loaded")
    }

    fun toggleOverlayControls() {
        _uiState.update { it.copy(showOverlayControls = !it.showOverlayControls) }
    }

    fun setOverlayOpacity(opacity: Float) {
        _uiState.update { it.copy(overlayState = it.overlayState.copy(opacity = opacity.coerceIn(0f, 0.85f))) }
    }

    fun cycleOverlayRenderMode() {
        _uiState.update {
            it.copy(overlayState = it.overlayState.copy(renderMode = it.overlayState.renderMode.next()))
        }
    }

    fun toggleOverlayLock() {
        _uiState.update {
            it.copy(overlayState = it.overlayState.copy(isLocked = !it.overlayState.isLocked))
        }
    }

    fun updateOverlayTransform(panX: Float, panY: Float, zoom: Float, rotation: Float) {
        _uiState.update { state ->
            val ov = state.overlayState
            if (ov.isLocked) return@update state
            state.copy(
                overlayState = ov.copy(
                    offsetX = ov.offsetX + panX,
                    offsetY = ov.offsetY + panY,
                    scale = (ov.scale * zoom).coerceIn(0.35f, 4.0f),
                    rotationDegrees = ov.rotationDegrees + rotation
                )
            )
        }
    }

    fun resetOverlayTransform() {
        _uiState.update {
            it.copy(
                overlayState = it.overlayState.copy(
                    scale = 1f,
                    rotationDegrees = 0f,
                    offsetX = 0f,
                    offsetY = 0f
                )
            )
        }
    }

    fun removeOverlay() {
        _uiState.update {
            it.copy(
                overlayState = OverlayState(),
                showOverlayControls = false
            )
        }
    }

    // --- Gallery, Non-Destructive Editor & Settings ---

    fun openGallery() {
        refreshGallery()
        onPauseCamera()
        _uiState.update { it.copy(showGallery = true, selectedGalleryItem = null, selectedExifMetadata = null) }
    }

    fun closeGallery() {
        _uiState.update {
            it.copy(
                showGallery = false,
                selectedGalleryItem = null,
                selectedExifMetadata = null,
                editingMediaItem = null,
                editingSidecar = null
            )
        }
        onResumeCamera()
    }

    fun selectGalleryItem(item: CapturedMediaItem?) {
        _uiState.update { it.copy(selectedGalleryItem = item, selectedExifMetadata = null) }
        if (item != null) {
            viewModelScope.launch {
                val exif = mediaStoreRepository.readExifMetadata(item.uri)
                _uiState.update { state ->
                    if (state.selectedGalleryItem?.uri == item.uri) {
                        state.copy(selectedExifMetadata = exif)
                    } else state
                }
            }
        }
    }

    fun openPhotoEditor(item: CapturedMediaItem) {
        _uiState.update { it.copy(editingMediaItem = item, editingSidecar = null) }
        viewModelScope.launch {
            val sidecar = rawProcessingEngine.loadOrCreateSidecar(
                uri = item.uri,
                displayName = item.displayName,
                isRawDng = item.isRawDng,
                activeProfile = _uiState.value.activeProfile
            )
            _uiState.update { it.copy(editingSidecar = sidecar) }
        }
    }

    fun updateEditorRecipe(recipe: PostProcessRecipe) {
        _uiState.update { state ->
            val sc = state.editingSidecar ?: return@update state
            state.copy(editingSidecar = sc.copy(recipe = recipe))
        }
    }

    fun exportEditedCopy(applyDocumentScan: Boolean) {
        val item = _uiState.value.editingMediaItem ?: return
        val sidecar = _uiState.value.editingSidecar ?: return
        if (_uiState.value.isExportingEdit) return

        _uiState.update { it.copy(isExportingEdit = true) }
        viewModelScope.launch {
            val result = rawProcessingEngine.exportDevelopedCopy(
                uri = item.uri,
                sidecar = sidecar,
                applyDocumentScan = applyDocumentScan
            )
            _uiState.update {
                it.copy(
                    isExportingEdit = false,
                    editingMediaItem = if (result.exportedUri != null) null else it.editingMediaItem
                )
            }
            refreshGallery()
            showBanner(result.message)
        }
    }

    fun closePhotoEditor() {
        val sidecar = _uiState.value.editingSidecar
        if (sidecar != null) {
            viewModelScope.launch { rawProcessingEngine.saveSidecar(sidecar) }
        }
        _uiState.update { it.copy(editingMediaItem = null, editingSidecar = null) }
    }

    fun deleteGalleryItem(item: CapturedMediaItem) {
        viewModelScope.launch {
            val deleted = mediaStoreRepository.deleteMedia(item.uri)
            if (deleted) {
                refreshGallery()
                _uiState.update { it.copy(selectedGalleryItem = null, selectedExifMetadata = null) }
                showBanner("Capture deleted")
            }
        }
    }

    fun refreshGallery() {
        viewModelScope.launch {
            val items = mediaStoreRepository.loadCapturedMedia()
            _uiState.update { it.copy(capturedMedia = items) }
        }
    }

    fun openSettings() {
        _uiState.update { it.copy(showSettings = true) }
    }

    fun closeSettings() {
        _uiState.update { it.copy(showSettings = false) }
    }

    fun buildCapabilityReportJson(): String =
        _uiState.value.matrix?.toPrettyJson() ?: "{}"

    // --- Internal Helpers ---

    private fun applyRequestedSettings(
        requested: CameraRequestedSettings,
        forceSessionRecreate: Boolean = false
    ) {
        val profile = _uiState.value.activeProfile ?: return
        val report = compatibilityEngine.validateAgainstProfile(profile, requested)
        val validated = report.validatedSettings

        _uiState.update {
            it.copy(
                settings = validated,
                lastCompatibilityReport = report
            )
        }

        if (report.adjustments.isNotEmpty()) {
            val first = report.adjustments.first()
            val note = "${first.parameter}: ${first.reason}"
            showBanner(note)
            _uiState.update { it.copy(coachTriggerReason = note) }
        }

        if (_uiState.value.videoRecordingState.isActive) {
            videoController.updateLiveVideoSettings(validated)
        } else {
            cameraController.openOrReconfigure(profile, validated, forceSessionRecreate)
        }
    }

    private fun handleCameraEvent(event: CameraControllerEvent) {
        when (event) {
            is CameraControllerEvent.SessionConfigured -> {
                val currentMatrix = _uiState.value.matrix
                val updated = currentMatrix?.let {
                    calibrationEngine.recordSessionVerification(
                        matrix = it,
                        cameraId = event.cameraId,
                        plan = event.plan,
                        aspectRatio = event.aspectRatio,
                        succeeded = true
                    )
                }
                _uiState.update {
                    it.copy(
                        matrix = updated ?: it.matrix,
                        activeSessionPlan = event.plan,
                        settings = if (event.plan.downgradedFromRaw) it.settings.copy(rawEnabled = false) else it.settings
                    )
                }
                if (event.plan.downgradedFromRaw) {
                    showBanner(event.plan.note)
                }
            }

            is CameraControllerEvent.SessionFailed -> {
                val currentMatrix = _uiState.value.matrix
                val updated = currentMatrix?.let {
                    calibrationEngine.recordSessionVerification(
                        matrix = it,
                        cameraId = event.cameraId,
                        plan = event.plan,
                        aspectRatio = event.aspectRatio,
                        succeeded = false
                    )
                }
                _uiState.update { it.copy(matrix = updated ?: it.matrix) }
            }

            is CameraControllerEvent.CaptureResultObserved -> {
                val now = System.currentTimeMillis()
                if (now - lastCalibrationUpdateMs >= 800L) {
                    lastCalibrationUpdateMs = now
                    val currentMatrix = _uiState.value.matrix ?: return
                    val updated = calibrationEngine.recordRuntimeCaptureObservation(
                        matrix = currentMatrix,
                        cameraId = event.cameraId,
                        result = event.result,
                        requestedSettings = event.settings
                    )
                    if (updated !== currentMatrix) {
                        _uiState.update { it.copy(matrix = updated) }
                    }
                }
            }

            is CameraControllerEvent.PhotoCaptured -> {
                _uiState.update { it.copy(isCapturing = false) }
                if (event.error != null) {
                    showBanner(event.error)
                } else {
                    if (_uiState.value.timelapseRunning && event.jpegUri != null) {
                        timelapseCapturedUris.add(event.jpegUri)
                    }
                    if (_uiState.value.lightenStackRunning && event.jpegUri != null) {
                        lightenStackCapturedUris.add(event.jpegUri)
                    }
                    val msg = when {
                        event.processedUri != null && event.rawUri != null -> "Saved Original + Graded Copy + RAW DNG"
                        event.processedUri != null -> "Saved Original + Non-Destructive Graded Copy"
                        event.jpegUri != null && event.rawUri != null -> "Saved JPEG + RAW DNG"
                        event.rawUri != null -> "Saved RAW DNG"
                        else -> "Saved to Pictures/VijaysView"
                    }
                    if (!_uiState.value.timelapseRunning && !_uiState.value.lightenStackRunning) {
                        showBanner(msg)
                    }
                    refreshGallery()
                }
            }

            is CameraControllerEvent.ErrorOccurred -> {
                _uiState.update { it.copy(isCapturing = false) }
                showBanner(event.message)
            }

            is CameraControllerEvent.StateMessage -> {
                showBanner(event.message)
            }
        }
    }

    private fun showBanner(message: String) {
        bannerJob?.cancel()
        _uiState.update { it.copy(statusBanner = message) }
        bannerJob = viewModelScope.launch {
            delay(2600L)
            _uiState.update { if (it.statusBanner == message) it.copy(statusBanner = null) else it }
        }
    }

    override fun onCleared() {
        super.onCleared()
        cancelTimer()
        stopTimelapse(assembleVideo = false)
        stopLightenStack(assemble = false)
        stopDollyZoomRamp()
        videoController.release()
        audioRecordingController.release()
        cameraController.release()
    }
}
