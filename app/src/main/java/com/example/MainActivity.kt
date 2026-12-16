package com.example

import android.Manifest
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Surface
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.CameraScreen
import com.example.ui.CameraViewModel
import com.example.ui.GalleryScreen
import com.example.ui.OnboardingFlow
import com.example.ui.PhotoEditorSheet
import com.example.ui.SettingsScreen
import com.example.ui.ShotsSheet
import com.example.ui.theme.VijaysViewTheme

class MainActivity : ComponentActivity() {

    private val viewModel: CameraViewModel by viewModels()

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
        val state = viewModel.permissionManager.evaluateCameraPermissionState(this)
        viewModel.updatePermissionState(state)
    }

    private val audioPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.onAudioPermissionResult(granted, currentDisplayRotation())
    }

    private val photoPickerLauncher = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.setOverlayImage(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )

        handleIncomingShareIntent(intent)

        val initialPermission = viewModel.permissionManager.evaluateCameraPermissionState(this)
        viewModel.updatePermissionState(initialPermission)

        setContent {
            VijaysViewTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                val rotation = currentDisplayRotation()

                // Request RECORD_AUDIO strictly on-demand when starting video recording with sound
                LaunchedEffect(uiState.pendingAudioPermissionRequest) {
                    if (uiState.pendingAudioPermissionRequest) {
                        viewModel.permissionManager.markAudioPermissionRequested()
                        audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                }

                when {
                    uiState.showOnboarding -> {
                        OnboardingFlow(
                            hasSavedGeminiKey = uiState.hasSavedGeminiKey,
                            onSaveGeminiKey = viewModel::saveGeminiApiKey,
                            onFinish = viewModel::completeOnboarding
                        )
                    }

                    uiState.editingMediaItem != null -> {
                        val editingItem = uiState.editingMediaItem
                        if (editingItem != null) {
                            PhotoEditorSheet(
                                item = editingItem,
                                sidecar = uiState.editingSidecar,
                                rawProcessingEngine = viewModel.rawProcessingEngine,
                                isSaving = uiState.isExportingEdit,
                                onUpdateRecipe = viewModel::updateEditorRecipe,
                                onExportCopy = viewModel::exportEditedCopy,
                                onClose = viewModel::closePhotoEditor
                            )
                        }
                    }

                    uiState.showGallery -> {
                        GalleryScreen(
                            mediaItems = uiState.capturedMedia,
                            selectedItem = uiState.selectedGalleryItem,
                            exifMetadata = uiState.selectedExifMetadata,
                            onSelectItem = viewModel::selectGalleryItem,
                            onUseAsOverlay = { item ->
                                viewModel.setOverlayImage(item.uri)
                                viewModel.onResumeCamera()
                            },
                            onEditItem = viewModel::openPhotoEditor,
                            onDeleteItem = viewModel::deleteGalleryItem,
                            onClose = viewModel::closeGallery
                        )
                    }

                    uiState.showShotsSheet -> {
                        ShotsSheet(
                            profile = uiState.activeProfile,
                            selectedShotId = uiState.activeShot?.id,
                            onSelectShot = viewModel::selectShotPreset,
                            onClose = viewModel::closeShotsSheet
                        )
                    }

                    uiState.showSettings -> {
                        SettingsScreen(
                            matrix = uiState.matrix,
                            activeProfile = uiState.activeProfile,
                            activeSessionPlan = uiState.activeSessionPlan,
                            videoCaps = uiState.videoCapabilities,
                            gridMode = uiState.gridMode,
                            showTelemetryHud = uiState.showTelemetryHud,
                            showHistogram = uiState.showHistogram,
                            showFocusPeaking = uiState.showFocusPeaking,
                            showHorizonLevel = uiState.showHorizonLevel,
                            hasSavedGeminiKey = uiState.hasSavedGeminiKey,
                            isTestingGeminiKey = uiState.isTestingGeminiKey,
                            geminiKeyTestResult = uiState.geminiKeyTestResult,
                            onSaveGeminiKey = viewModel::saveGeminiApiKey,
                            onClearGeminiKey = viewModel::clearGeminiApiKey,
                            onTestGeminiKey = viewModel::testGeminiApiKey,
                            onSelectCamera = viewModel::switchCamera,
                            onCycleGridMode = viewModel::cycleGridMode,
                            onToggleTelemetryHud = viewModel::toggleTelemetryHud,
                            onToggleHistogram = viewModel::toggleHistogram,
                            onToggleFocusPeaking = viewModel::toggleFocusPeaking,
                            onToggleHorizonLevel = viewModel::toggleHorizonLevel,
                            onReplayOnboarding = viewModel::replayOnboarding,
                            onExportJson = viewModel::buildCapabilityReportJson,
                            onClose = viewModel::closeSettings
                        )
                    }

                    else -> {
                        CameraScreen(
                            uiState = uiState,
                            displayRotation = rotation,
                            onAttachTextureView = viewModel::attachTextureView,
                            onRequestCameraPermission = {
                                viewModel.permissionManager.markCameraPermissionRequested()
                                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                            },
                            onOpenAppSettings = {
                                startActivity(viewModel.permissionManager.createAppSettingsIntent())
                            },
                            onPickOverlayImage = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            onSelectMode = viewModel::selectMode,
                            onCycleFlash = viewModel::cycleFlashMode,
                            onCycleAspectRatio = viewModel::cycleAspectRatio,
                            onCycleTimer = viewModel::cycleSelfTimer,
                            onToggleOverlayControls = viewModel::toggleOverlayControls,
                            onOverlayOpacityChange = viewModel::setOverlayOpacity,
                            onOverlayModeCycle = viewModel::cycleOverlayRenderMode,
                            onOverlayLockToggle = viewModel::toggleOverlayLock,
                            onOverlayReset = viewModel::resetOverlayTransform,
                            onOverlayRemove = viewModel::removeOverlay,
                            onOverlayTransformDelta = viewModel::updateOverlayTransform,
                            onTapToFocus = viewModel::onViewfinderTap,
                            onPinchZoom = viewModel::onPinchZoomScale,
                            onSelectZoom = viewModel::setZoomRatio,
                            onShutterClick = { viewModel.triggerCapture(currentDisplayRotation()) },
                            onFlipCamera = viewModel::flipCamera,
                            onOpenGallery = viewModel::openGallery,
                            onOpenSettings = viewModel::openSettings,
                            onSelectProPreset = viewModel::selectProPreset,
                            onManualIsoChange = viewModel::setManualIso,
                            onManualShutterChange = viewModel::setManualShutter,
                            onResetAutoExposure = viewModel::resetAutoExposure,
                            onManualFocusChange = viewModel::setManualFocus,
                            onResetAutoFocus = viewModel::resetAutoFocus,
                            onEvChange = viewModel::setEvIndex,
                            onAwbModeChange = viewModel::setAwbMode,
                            onToggleAeLock = viewModel::toggleAeLock,
                            onToggleAfLock = viewModel::toggleAfLock,
                            onToggleAwbLock = viewModel::toggleAwbLock,
                            onToggleRaw = viewModel::toggleRawCapture,
                            onOpenShotsSheet = viewModel::openShotsSheet,
                            onToggleShotModifier = viewModel::toggleShotModifier,
                            onSelectSpotColorHue = viewModel::selectSpotColorHue,
                            onClearActiveShot = viewModel::clearActiveShot,
                            onSelectCinemaProfile = viewModel::selectCinemaProfile,
                            onSelectVideoResolution = viewModel::selectVideoResolution,
                            onSelectVideoFps = viewModel::selectVideoFps,
                            onCycleVideoCodec = viewModel::cycleVideoCodec,
                            onSelectVideoStabilization = viewModel::selectVideoStabilization,
                            onToggleVideoAudioMute = viewModel::toggleVideoAudioMute,
                            onCycleVideoAudioSource = viewModel::cycleVideoAudioSource,
                            onToggleFocusPeaking = viewModel::toggleFocusPeaking,
                            onApply180DegreeRule = viewModel::apply180DegreeShutterRule,
                            onToggleVideoPauseResume = viewModel::toggleVideoPauseResume,
                            onSetDollyDirection = viewModel::setDollyZoomDirection,
                            onSetDollyDuration = viewModel::setDollyZoomDuration,
                            onToggleDollyRamp = viewModel::toggleDollyZoomRamp,
                            onRequestCoach = { viewModel.requestCoachAdvice() },
                            onApplyCoachSettings = viewModel::applyCoachSettings,
                            onDismissCoachSheet = viewModel::dismissCoachSheet
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingShareIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        val permState = viewModel.permissionManager.evaluateCameraPermissionState(this)
        viewModel.updatePermissionState(permState)
        viewModel.updateDisplayRotation(currentDisplayRotation())
        viewModel.onResumeCamera()
    }

    override fun onPause() {
        viewModel.onPauseCamera()
        super.onPause()
    }

    private fun handleIncomingShareIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        if (intent.type?.startsWith("image/") != true) return

        val sharedUri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_STREAM)
        }

        if (sharedUri != null) {
            runCatching {
                contentResolver.takePersistableUriPermission(
                    sharedUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            viewModel.setOverlayImage(sharedUri)
        }
    }

    private fun currentDisplayRotation(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            display?.rotation ?: Surface.ROTATION_0
        } else {
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay?.rotation ?: Surface.ROTATION_0
        }
    }
}
