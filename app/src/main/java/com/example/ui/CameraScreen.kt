package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Cameraswitch
import androidx.compose.material.icons.outlined.FlashAuto
import androidx.compose.material.icons.outlined.FlashOff
import androidx.compose.material.icons.outlined.FlashOn
import androidx.compose.material.icons.outlined.FlashlightOn
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.camera.AutoFitTextureView
import com.example.camera.ExposureController
import com.example.camera.FocusPeakingOverlay
import com.example.camera.LiveHistogramOverlay
import com.example.camera.ShotModifier
import com.example.camera.ShotPresetEngine
import com.example.hardware.CameraHardwareProfile
import com.example.hardware.FlashMode
import com.example.processing.SpotColorHue
import com.example.ui.theme.AmberAccent
import com.example.ui.theme.AmberGlow
import com.example.ui.theme.CameraBlack
import com.example.ui.theme.GlassHairline
import com.example.ui.theme.GlassPanel
import com.example.ui.theme.GlassPanelHeavy
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.StatusUnavailableColor
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.VijaysViewMotion
import com.example.util.CameraPermissionState
import com.example.video.CinemaProfileId
import com.example.video.DollyZoomDirection
import com.example.video.VideoResolutionTier
import com.example.video.VideoStabilizationMode
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun CameraScreen(
    uiState: CameraUiState,
    displayRotation: Int,
    onAttachTextureView: (AutoFitTextureView, Int) -> Unit,
    onRequestCameraPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onPickOverlayImage: () -> Unit,
    onSelectMode: (CameraMode) -> Unit,
    onCycleFlash: () -> Unit,
    onCycleAspectRatio: () -> Unit,
    onCycleTimer: () -> Unit,
    onToggleOverlayControls: () -> Unit,
    onOverlayOpacityChange: (Float) -> Unit,
    onOverlayModeCycle: () -> Unit,
    onOverlayLockToggle: () -> Unit,
    onOverlayReset: () -> Unit,
    onOverlayRemove: () -> Unit,
    onOverlayTransformDelta: (Float, Float, Float, Float) -> Unit,
    onTapToFocus: (Float, Float) -> Unit,
    onPinchZoom: (Float) -> Unit,
    onSelectZoom: (Float) -> Unit,
    onShutterClick: () -> Unit,
    onFlipCamera: () -> Unit,
    onOpenGallery: () -> Unit,
    onOpenSettings: () -> Unit,
    onSelectProPreset: (com.example.camera.ProPreset) -> Unit,
    onManualIsoChange: (Int) -> Unit,
    onManualShutterChange: (Long) -> Unit,
    onResetAutoExposure: () -> Unit,
    onManualFocusChange: (Float) -> Unit,
    onResetAutoFocus: () -> Unit,
    onEvChange: (Int) -> Unit,
    onAwbModeChange: (Int) -> Unit,
    onToggleAeLock: () -> Unit,
    onToggleAfLock: () -> Unit,
    onToggleAwbLock: () -> Unit,
    onToggleRaw: () -> Unit,
    onOpenShotsSheet: () -> Unit = {},
    onToggleShotModifier: (ShotModifier) -> Unit = {},
    onSelectSpotColorHue: (SpotColorHue) -> Unit = {},
    onClearActiveShot: () -> Unit = {},
    onSelectCinemaProfile: (CinemaProfileId) -> Unit = {},
    onSelectVideoResolution: (VideoResolutionTier) -> Unit = {},
    onSelectVideoFps: (Int) -> Unit = {},
    onCycleVideoCodec: () -> Unit = {},
    onSelectVideoStabilization: (VideoStabilizationMode) -> Unit = {},
    onToggleVideoAudioMute: () -> Unit = {},
    onCycleVideoAudioSource: () -> Unit = {},
    onToggleFocusPeaking: () -> Unit = {},
    onApply180DegreeRule: () -> Unit = {},
    onToggleVideoPauseResume: () -> Unit = {},
    onSetDollyDirection: (DollyZoomDirection) -> Unit = {},
    onSetDollyDuration: (Float) -> Unit = {},
    onToggleDollyRamp: () -> Unit = {},
    onRequestCoach: () -> Unit = {},
    onApplyCoachSettings: () -> Unit = {},
    onDismissCoachSheet: () -> Unit = {}
) {
    val profile = uiState.activeProfile
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    var showReticle by remember { mutableStateOf(false) }
    var showShutterFlash by remember { mutableStateOf(false) }

    LaunchedEffect(uiState.focusReticle?.id) {
        if (uiState.focusReticle != null) {
            showReticle = true
            delay(1100L)
            showReticle = false
        }
    }

    LaunchedEffect(uiState.captureFlashPulse) {
        if (uiState.captureFlashPulse > 0L) {
            showShutterFlash = true
            delay(140L)
            showShutterFlash = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CameraBlack)
            .testTag("camera_screen_root")
    ) {
        if (uiState.permissionState != CameraPermissionState.GRANTED) {
            CameraPermissionGate(
                permissionState = uiState.permissionState,
                onRequestPermission = onRequestCameraPermission,
                onOpenSettings = onOpenAppSettings
            )
        } else if (uiState.matrix != null && uiState.matrix.cameras.isEmpty()) {
            NoCameraDetectedState(onOpenSettings = onOpenSettings)
        } else {
            // 1. Distortion-Free Camera2 Viewfinder
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { viewportSize = it }
                    .pointerInput(uiState.overlayState.isActive, uiState.overlayState.isLocked) {
                        detectTapGestures { offset ->
                            if (viewportSize.width > 0 && viewportSize.height > 0) {
                                onTapToFocus(
                                    (offset.x / viewportSize.width.toFloat()).coerceIn(0f, 1f),
                                    (offset.y / viewportSize.height.toFloat()).coerceIn(0f, 1f)
                                )
                            }
                        }
                    }
                    .pointerInput(Unit) {
                        detectTransformGestures { _, _, zoom, _ ->
                            if (abs(zoom - 1f) > 0.005f) {
                                onPinchZoom(zoom)
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                AndroidView(
                    factory = { ctx ->
                        AutoFitTextureView(ctx).also { tv ->
                            tv.setAspectRatioMode(uiState.settings.aspectRatio)
                            onAttachTextureView(tv, displayRotation)
                        }
                    },
                    update = { tv ->
                        tv.setAspectRatioMode(uiState.settings.aspectRatio)
                        onAttachTextureView(tv, displayRotation)
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("camera_viewfinder_texture")
                )

                // Live Sobel Focus Peaking Overlay (auto-enabled in Manual Focus or Settings)
                FocusPeakingOverlay(
                    data = uiState.focusPeakingData,
                    enabled = uiState.showFocusPeaking || uiState.settings.isManualFocus
                )

                // Composition & Shot-Specific Viewfinder Guides
                ViewfinderGuideCanvas(guide = uiState.effectiveGuideOverlay)

                // Live Pitch & Roll Horizon Level Indicator
                HorizonLevelOverlay(enabled = uiState.showHorizonLevel)

                // Ghost Reference Pose Overlay
                OverlayCanvas(
                    state = uiState.overlayState,
                    onTransformDelta = onOverlayTransformDelta,
                    modifier = Modifier.fillMaxSize()
                )

                // Tap-to-Focus Reticle
                val reticle = uiState.focusReticle
                if (showReticle && reticle != null && viewportSize.width > 0 && viewportSize.height > 0) {
                    FocusReticleIndicator(
                        normX = reticle.normX,
                        normY = reticle.normY,
                        viewportSize = viewportSize
                    )
                }

                // Subtle 140ms shutter capture blink
                AnimatedVisibility(
                    visible = showShutterFlash,
                    enter = fadeIn(VijaysViewMotion.fastTween()),
                    exit = fadeOut(VijaysViewMotion.fastTween())
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(CameraBlack.copy(alpha = 0.65f))
                    )
                }
            }

            // 2. Top Translucent Glass Control Bar
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TopControlBar(
                    profile = profile,
                    flashMode = uiState.settings.flashMode,
                    aspectRatioLabel = uiState.settings.aspectRatio.label,
                    selfTimer = uiState.selfTimer,
                    overlayActive = uiState.overlayState.isActive,
                    onCycleFlash = onCycleFlash,
                    onCycleTimer = onCycleTimer,
                    onCycleAspectRatio = onCycleAspectRatio,
                    onOverlayButtonClick = {
                        if (uiState.overlayState.imageUri == null) {
                            onPickOverlayImage()
                        } else {
                            onToggleOverlayControls()
                        }
                    },
                    onOpenSettings = onOpenSettings
                )

                // Subtle Live Telemetry Pill in AUTO / SHOTS mode
                if (uiState.showTelemetryHud && uiState.activeMode != CameraMode.PRO && profile != null) {
                    CompactTelemetryPill(
                        profile = profile,
                        telemetry = uiState.telemetry,
                        rawEnabled = uiState.settings.rawEnabled,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )
                }

                // Status / Compatibility Feedback Toast Pill
                AnimatedVisibility(
                    visible = uiState.statusBanner != null,
                    enter = fadeIn(VijaysViewMotion.fastTween()),
                    exit = fadeOut(VijaysViewMotion.fastTween()),
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    uiState.statusBanner?.let { banner ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(18.dp))
                                .background(GlassPanelHeavy)
                                .border(0.75.dp, AmberAccent.copy(alpha = 0.5f), RoundedCornerShape(18.dp))
                                .padding(horizontal = 14.dp, vertical = 6.dp)
                                .testTag("camera_status_banner")
                        ) {
                            Text(
                                text = banner,
                                style = MaterialTheme.typography.labelMedium,
                                color = InkPrimary
                            )
                        }
                    }
                }
            }

            // Live Luminance & RGB Histogram Overlay (top-right below control bar)
            AnimatedVisibility(
                visible = uiState.showHistogram && uiState.histogramData.hasData,
                enter = fadeIn(VijaysViewMotion.fastTween()),
                exit = fadeOut(VijaysViewMotion.fastTween()),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = 66.dp, end = 12.dp)
            ) {
                LiveHistogramOverlay(data = uiState.histogramData)
            }

            // Self-Timer Countdown Center Overlay
            uiState.timerCountdownSeconds?.let { remaining ->
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(112.dp)
                        .clip(CircleShape)
                        .background(GlassPanelHeavy)
                        .border(1.5.dp, AmberAccent, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = remaining.toString(),
                        style = MaterialTheme.typography.displaySmall,
                        fontWeight = FontWeight.Medium,
                        color = AmberAccent
                    )
                }
            }

            // 3. Bottom Control Stack (Overlay Controls / Pro Panel / Zoom Pills / Mode Row / Shutter Dock)
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(GlassPanelHeavy.copy(alpha = 0.72f))
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Ghost Overlay Controls Bar
                OverlayControlsBar(
                    state = uiState.overlayState,
                    visible = uiState.showOverlayControls && uiState.overlayState.imageUri != null,
                    onOpacityChange = onOverlayOpacityChange,
                    onCycleMode = onOverlayModeCycle,
                    onToggleLock = onOverlayLockToggle,
                    onResetTransform = onOverlayReset,
                    onPickImage = onPickOverlayImage,
                    onRemove = onOverlayRemove
                )

                // Active Shot + 8 Modifier Chips (shown ONLY after a shot preset is selected)
                ShotModifiersBar(
                    activeShot = uiState.activeShot,
                    activeModifiers = uiState.activeModifiers,
                    disabledModifiers = uiState.disabledModifiers,
                    timelapseRunning = uiState.timelapseRunning,
                    timelapseFrameCount = uiState.timelapseFrameCount,
                    onToggleModifier = onToggleShotModifier,
                    onChangeShot = onOpenShotsSheet,
                    onClearShot = onClearActiveShot,
                    selectedSpotColorHue = uiState.selectedSpotColorHue,
                    onSelectSpotColorHue = onSelectSpotColorHue,
                    lightenStackRunning = uiState.lightenStackRunning,
                    lightenStackFrameCount = uiState.lightenStackFrameCount
                )

                // SHOTS mode selector + pose overlay pills (shown when no shot preset is active yet)
                AnimatedVisibility(
                    visible = uiState.activeMode == CameraMode.SHOTS && uiState.activeShot == null,
                    enter = fadeIn(VijaysViewMotion.standardTween()),
                    exit = fadeOut(VijaysViewMotion.fastTween())
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .clip(RoundedCornerShape(24.dp))
                                .background(AmberGlow)
                                .border(0.75.dp, AmberAccent, RoundedCornerShape(24.dp))
                                .clickable(role = Role.Button, onClick = onOpenShotsSheet)
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                                .testTag("shots_browse_button"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AutoAwesome,
                                contentDescription = null,
                                tint = AmberAccent,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Browse ${ShotPresetEngine.allPresets.size} Shots",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium,
                                color = AmberAccent
                            )
                        }

                        if (uiState.overlayState.imageUri == null) {
                            Row(
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clip(RoundedCornerShape(24.dp))
                                    .background(GlassPanel)
                                    .border(0.75.dp, GlassHairline, RoundedCornerShape(24.dp))
                                    .clickable(role = Role.Button, onClick = onPickOverlayImage)
                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                                    .testTag("shots_pick_reference_button"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Image,
                                    contentDescription = null,
                                    tint = InkPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Pose Guide",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = InkPrimary
                                )
                            }
                        }
                    }
                }

                // VIDEO mode Pro Cinematography HUD (15 profiles, live timer, dB meter, 180° rule, zebra/ND warnings)
                AnimatedVisibility(
                    visible = uiState.activeMode == CameraMode.VIDEO && profile != null,
                    enter = fadeIn(VijaysViewMotion.standardTween()),
                    exit = fadeOut(VijaysViewMotion.fastTween())
                ) {
                    VideoPanel(
                        videoCaps = uiState.videoCapabilities,
                        resolvedConfig = uiState.resolvedVideoConfig,
                        recordingState = uiState.videoRecordingState,
                        shutterGuidance = uiState.videoShutterGuidance,
                        stabInfo = uiState.videoStabInfo,
                        audioState = uiState.audioMeterState,
                        focusPeakingActive = uiState.showFocusPeaking || uiState.settings.isManualFocus,
                        isProVideoManual = uiState.settings.isManualExposure,
                        onSelectCinemaProfile = onSelectCinemaProfile,
                        onSelectResolution = onSelectVideoResolution,
                        onSelectFps = onSelectVideoFps,
                        onCycleCodec = onCycleVideoCodec,
                        onSelectStabilization = onSelectVideoStabilization,
                        onToggleMute = onToggleVideoAudioMute,
                        onCycleAudioSource = onCycleVideoAudioSource,
                        onToggleFocusPeaking = onToggleFocusPeaking,
                        onApply180Rule = onApply180DegreeRule,
                        onTogglePauseResume = onToggleVideoPauseResume,
                        dollyZoomState = uiState.dollyZoomState,
                        onSetDollyDirection = onSetDollyDirection,
                        onSetDollyDuration = onSetDollyDuration,
                        onToggleDollyRamp = onToggleDollyRamp
                    )
                }

                // PRO mode manual control bar
                AnimatedVisibility(
                    visible = uiState.activeMode == CameraMode.PRO,
                    enter = fadeIn(VijaysViewMotion.standardTween()),
                    exit = fadeOut(VijaysViewMotion.fastTween())
                ) {
                    ProPanel(
                        profile = profile,
                        settings = uiState.settings,
                        telemetry = uiState.telemetry,
                        activePreset = uiState.activePreset,
                        presetEvaluations = uiState.presetEvaluations,
                        onSelectPreset = onSelectProPreset,
                        onManualIsoChange = onManualIsoChange,
                        onManualShutterChange = onManualShutterChange,
                        onResetAutoExposure = onResetAutoExposure,
                        onManualFocusChange = onManualFocusChange,
                        onResetAutoFocus = onResetAutoFocus,
                        onEvChange = onEvChange,
                        onAwbModeChange = onAwbModeChange,
                        onZoomChange = onSelectZoom,
                        onToggleAeLock = onToggleAeLock,
                        onToggleAfLock = onToggleAfLock,
                        onToggleAwbLock = onToggleAwbLock,
                        onToggleRaw = onToggleRaw
                    )
                }

                // Non-blocking AI Sparkle Pill above shutter on hardware/modifier/exposure conflict or pro tuning
                val showCoachPill = !uiState.videoRecordingState.isActive &&
                    (uiState.coachTriggerReason != null || uiState.activeMode != CameraMode.AUTO)
                val coachPillLabel = when {
                    uiState.coachTriggerReason != null -> "AI Coach · Fix Conflict"
                    uiState.activeMode == CameraMode.VIDEO -> "AI Coach · 180° & Exposure"
                    uiState.activeShot != null -> "AI Coach · ${uiState.activeShot.name}"
                    else -> "AI Shot Coach"
                }
                CoachSparklePill(
                    visible = showCoachPill,
                    label = coachPillLabel,
                    isLoading = uiState.isLoadingCoach,
                    onClick = onRequestCoach
                )

                // Floating Zoom Pills (strictly clamped to hardware range)
                if (profile != null && profile.lensProfile.zoomRatioRange.value.hasRange) {
                    FloatingZoomPills(
                        currentZoom = uiState.settings.zoomRatio,
                        minZoom = profile.lensProfile.zoomRatioRange.value.min,
                        maxZoom = profile.lensProfile.zoomRatioRange.value.max,
                        onSelectZoom = onSelectZoom
                    )
                }

                // Swipeable Mode Row (AUTO · PRO · SHOTS · VIDEO) — locked while recording
                if (!uiState.videoRecordingState.isLockedForConfig) {
                    SwipeableModeRow(
                        activeMode = uiState.activeMode,
                        onSelectMode = onSelectMode
                    )
                }

                // Bottom Capture Dock (Gallery Thumbnail Left · 76dp Shutter/Record Center · Camera Flip Right)
                BottomCaptureDock(
                    latestThumbnailUri = uiState.latestThumbnailUri,
                    isCapturing = uiState.isCapturing,
                    isTimerRunning = uiState.timerCountdownSeconds != null,
                    isTimelapseRunning = uiState.timelapseRunning || uiState.lightenStackRunning,
                    isVideoMode = uiState.activeMode == CameraMode.VIDEO,
                    isVideoRecording = uiState.videoRecordingState.isActive,
                    isRawEnabled = uiState.settings.rawEnabled,
                    canFlipCamera = uiState.canFlipCamera && !uiState.videoRecordingState.isLockedForConfig,
                    onOpenGallery = onOpenGallery,
                    onShutterClick = onShutterClick,
                    onFlipCamera = onFlipCamera
                )
            }

            // 4. Shot Coach Bottom Sheet Overlay (Gemini 2.5 Flash / Offline Math Engine)
            if (uiState.showCoachSheet) {
                ShotCoachSheet(
                    advice = uiState.coachAdvice,
                    isLoading = uiState.isLoadingCoach,
                    onApplySettings = onApplyCoachSettings,
                    onDismiss = onDismissCoachSheet
                )
            }
        }
    }
}

@Composable
private fun TopControlBar(
    profile: CameraHardwareProfile?,
    flashMode: FlashMode,
    aspectRatioLabel: String,
    selfTimer: SelfTimerOption,
    overlayActive: Boolean,
    onCycleFlash: () -> Unit,
    onCycleTimer: () -> Unit,
    onCycleAspectRatio: () -> Unit,
    onOverlayButtonClick: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(GlassPanel)
            .border(0.75.dp, GlassHairline, RoundedCornerShape(24.dp))
            .padding(horizontal = 4.dp, vertical = 2.dp)
            .testTag("camera_top_bar"),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (profile?.photoCapabilities?.flashAvailable?.value == true) {
            val flashIcon = when (flashMode) {
                FlashMode.OFF -> Icons.Outlined.FlashOff
                FlashMode.AUTO -> Icons.Outlined.FlashAuto
                FlashMode.ON -> Icons.Outlined.FlashOn
                FlashMode.TORCH -> Icons.Outlined.FlashlightOn
            }
            IconButton(
                onClick = onCycleFlash,
                modifier = Modifier.testTag("top_flash_button")
            ) {
                Icon(
                    imageVector = flashIcon,
                    contentDescription = stringResource(R.string.cd_flash_toggle),
                    tint = if (flashMode != FlashMode.OFF) AmberAccent else InkPrimary,
                    modifier = Modifier.size(21.dp)
                )
            }
        } else {
            Spacer(modifier = Modifier.size(48.dp))
        }

        // Self-timer toggle
        Box(
            modifier = Modifier
                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                .clickable(role = Role.Button, onClick = onCycleTimer)
                .semantics { contentDescription = "Self timer ${selfTimer.label}" }
                .testTag("top_timer_button"),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Timer,
                    contentDescription = null,
                    tint = if (selfTimer != SelfTimerOption.OFF) AmberAccent else InkPrimary,
                    modifier = Modifier.size(19.dp)
                )
                if (selfTimer != SelfTimerOption.OFF) {
                    Text(
                        text = selfTimer.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = AmberAccent
                    )
                }
            }
        }

        // Aspect ratio cycle pill
        Box(
            modifier = Modifier
                .defaultMinSize(minWidth = 52.dp, minHeight = 48.dp)
                .clickable(role = Role.Button, onClick = onCycleAspectRatio)
                .semantics { contentDescription = "Aspect ratio $aspectRatioLabel" }
                .testTag("top_aspect_ratio_button"),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = aspectRatioLabel,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = InkPrimary
            )
        }

        // Ghost Pose Overlay button
        IconButton(
            onClick = onOverlayButtonClick,
            modifier = Modifier.testTag("top_overlay_button")
        ) {
            Icon(
                imageVector = Icons.Outlined.Layers,
                contentDescription = stringResource(R.string.cd_overlay_toggle),
                tint = if (overlayActive) AmberAccent else InkPrimary,
                modifier = Modifier.size(21.dp)
            )
        }

        // Hardware Intelligence & Settings button
        IconButton(
            onClick = onOpenSettings,
            modifier = Modifier.testTag("top_settings_button")
        ) {
            Icon(
                imageVector = Icons.Outlined.Tune,
                contentDescription = stringResource(R.string.cd_open_settings),
                tint = InkPrimary,
                modifier = Modifier.size(21.dp)
            )
        }
    }
}

@Composable
private fun CompactTelemetryPill(
    profile: CameraHardwareProfile,
    telemetry: com.example.camera.ExposureTelemetry,
    rawEnabled: Boolean,
    modifier: Modifier = Modifier
) {
    val parts = buildList {
        add(profile.hardwareLevelName)
        telemetry.confirmedIso?.let { add("ISO $it") }
        telemetry.confirmedExposureTimeNs?.let { add(ExposureController.formatShutterSpeed(it)) }
        if (rawEnabled) add("RAW")
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(GlassPanel)
            .border(0.5.dp, GlassHairline, RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            text = parts.joinToString("  ·  "),
            style = MaterialTheme.typography.labelSmall,
            color = InkSecondary
        )
    }
}

@Composable
private fun VideoCapabilitiesStrip(profile: CameraHardwareProfile) {
    val video = profile.videoCapabilities
    val stab = profile.stabilizationCapabilities
    val maxFps = video.supportedFpsRanges.value.maxOfOrNull { it.max } ?: 30
    val maxSize = video.maxVideoSize.value
    val resLabel = maxSize?.let { "${it.width}×${it.height}" } ?: "16:9"
    val stabLabel = buildList {
        if (stab.hasOis.value) add("OIS")
        if (stab.hasEis.value) add("EIS")
    }.joinToString("+").ifEmpty { "NO STAB" }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(GlassPanel)
            .border(0.75.dp, GlassHairline, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "CINE 16:9 · $resLabel · ${maxFps}fps · $stabLabel",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            color = AmberAccent
        )
        Text(
            text = "STILL FRAME",
            style = MaterialTheme.typography.labelSmall,
            color = InkMuted
        )
    }
}

@Composable
private fun FloatingZoomPills(
    currentZoom: Float,
    minZoom: Float,
    maxZoom: Float,
    onSelectZoom: (Float) -> Unit
) {
    val stops = remember(minZoom, maxZoom) {
        buildList {
            if (minZoom <= 0.85f) add(minZoom)
            if (1.0f in minZoom..maxZoom) add(1.0f)
            if (2.0f <= maxZoom) add(2.0f)
            if (5.0f <= maxZoom) add(5.0f)
        }.distinct()
    }
    if (stops.size <= 1) return

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(24.dp))
            .background(GlassPanel)
            .border(0.75.dp, GlassHairline, RoundedCornerShape(24.dp))
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        stops.forEach { stop ->
            val isActive = abs(currentZoom - stop) < 0.15f
            val label = if (stop < 1f) {
                String.format(Locale.US, ".%dx", (stop * 10f).roundToInt())
            } else if (abs(stop - stop.roundToInt()) < 0.05f) {
                "${stop.roundToInt()}x"
            } else {
                String.format(Locale.US, "%.1fx", stop)
            }

            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .clickable(role = Role.Button) { onSelectZoom(stop) }
                    .semantics { contentDescription = "Zoom $label" }
                    .testTag("zoom_pill_$label"),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(if (isActive) AmberGlow else Color.Transparent)
                        .border(
                            width = if (isActive) 1.dp else 0.dp,
                            color = if (isActive) AmberAccent else Color.Transparent,
                            shape = CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (isActive) FontWeight.Medium else FontWeight.Normal,
                        color = if (isActive) AmberAccent else InkPrimary
                    )
                }
            }
        }
    }
}

@Composable
private fun SwipeableModeRow(
    activeMode: CameraMode,
    onSelectMode: (CameraMode) -> Unit
) {
    var accumulatedDrag by remember { mutableFloatStateOf(0f) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(activeMode) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        val modes = CameraMode.entries
                        val currentIndex = modes.indexOf(activeMode)
                        if (accumulatedDrag < -45f && currentIndex < modes.lastIndex) {
                            onSelectMode(modes[currentIndex + 1])
                        } else if (accumulatedDrag > 45f && currentIndex > 0) {
                            onSelectMode(modes[currentIndex - 1])
                        }
                        accumulatedDrag = 0f
                    },
                    onDragCancel = { accumulatedDrag = 0f },
                    onHorizontalDrag = { _, dragAmount ->
                        accumulatedDrag += dragAmount
                    }
                )
            }
            .testTag("camera_mode_row"),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        CameraMode.entries.forEach { mode ->
            val isSelected = mode == activeMode
            Column(
                modifier = Modifier
                    .defaultMinSize(minWidth = 64.dp, minHeight = 48.dp)
                    .clickable(role = Role.Tab) { onSelectMode(mode) }
                    .semantics { contentDescription = "${mode.label} mode" }
                    .testTag("mode_tab_${mode.name.lowercase()}"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = mode.label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal,
                    color = if (isSelected) AmberAccent else InkSecondary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .size(if (isSelected) 4.dp else 0.dp)
                        .clip(CircleShape)
                        .background(AmberAccent)
                )
            }
        }
    }
}

@Composable
private fun BottomCaptureDock(
    latestThumbnailUri: android.net.Uri?,
    isCapturing: Boolean,
    isTimerRunning: Boolean,
    isTimelapseRunning: Boolean,
    isVideoMode: Boolean,
    isVideoRecording: Boolean,
    isRawEnabled: Boolean,
    canFlipCamera: Boolean,
    onOpenGallery: () -> Unit,
    onShutterClick: () -> Unit,
    onFlipCamera: () -> Unit
) {
    val context = LocalContext.current
    val shutterInnerScale by animateFloatAsState(
        targetValue = if (isCapturing) 0.82f else 1f,
        animationSpec = VijaysViewMotion.fastTween(),
        label = "shutter_scale"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .testTag("camera_bottom_dock"),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Left: Circular Gallery Thumbnail
        Box(
            modifier = Modifier
                .size(52.dp)
                .clickable(role = Role.Button, onClick = onOpenGallery)
                .semantics { contentDescription = "Open captured gallery" }
                .testTag("dock_gallery_button"),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(SurfaceCard)
                    .border(1.25.dp, GlassHairline, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (latestThumbnailUri != null) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(latestThumbnailUri)
                            .size(160)
                            .crossfade(150)
                            .build(),
                        contentDescription = stringResource(R.string.cd_open_gallery),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.PhotoLibrary,
                        contentDescription = stringResource(R.string.cd_open_gallery),
                        tint = InkSecondary,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }
        }

        // Center: 76dp Precision Shutter / Cinema Record Button
        val ringColor = when {
            isVideoRecording -> StatusUnavailableColor
            isVideoMode -> InkPrimary
            isTimerRunning || isTimelapseRunning || isRawEnabled -> AmberAccent
            else -> InkPrimary
        }
        Box(
            modifier = Modifier
                .size(76.dp)
                .clip(CircleShape)
                .border(3.dp, ringColor, CircleShape)
                .clickable(
                    enabled = !isCapturing || isTimelapseRunning || isVideoRecording,
                    role = Role.Button,
                    onClick = onShutterClick
                )
                .semantics {
                    contentDescription = when {
                        isVideoRecording -> "Stop video recording"
                        isVideoMode -> "Start video recording"
                        isTimelapseRunning -> "Stop timelapse capture"
                        else -> "Capture photo"
                    }
                }
                .testTag("dock_shutter_button"),
            contentAlignment = Alignment.Center
        ) {
            when {
                isVideoRecording -> {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(StatusUnavailableColor)
                    )
                }
                isVideoMode -> {
                    Box(
                        modifier = Modifier
                            .size(60.dp)
                            .clip(CircleShape)
                            .background(StatusUnavailableColor)
                    )
                }
                isTimelapseRunning -> {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(AmberAccent)
                    )
                }
                else -> {
                    Box(
                        modifier = Modifier
                            .size(62.dp)
                            .scale(shutterInnerScale)
                            .clip(CircleShape)
                            .background(if (isTimerRunning) AmberAccent else InkPrimary)
                    )
                }
            }
        }

        // Right: Camera Flip Button
        if (canFlipCamera) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(GlassPanel)
                    .border(0.75.dp, GlassHairline, CircleShape)
                    .clickable(role = Role.Button, onClick = onFlipCamera)
                    .semantics { contentDescription = "Switch camera lens facing" }
                    .testTag("dock_flip_camera_button"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Cameraswitch,
                    contentDescription = stringResource(R.string.cd_flip_camera),
                    tint = InkPrimary,
                    modifier = Modifier.size(24.dp)
                )
            }
        } else {
            Spacer(modifier = Modifier.size(52.dp))
        }
    }
}


@Composable
private fun FocusReticleIndicator(
    normX: Float,
    normY: Float,
    viewportSize: IntSize
) {
    val density = LocalDensity.current
    val reticleSizePx = with(density) { 64.dp.roundToPx() }
    val offsetX = (normX * viewportSize.width).roundToInt() - reticleSizePx / 2
    val offsetY = (normY * viewportSize.height).roundToInt() - reticleSizePx / 2

    Box(
        modifier = Modifier
            .fillMaxSize()
    ) {
        Box(
            modifier = Modifier
                .offset { IntOffset(offsetX, offsetY) }
                .size(64.dp)
                .border(1.5.dp, AmberAccent, RoundedCornerShape(10.dp))
        )
    }
}

@Composable
private fun CameraPermissionGate(
    permissionState: CameraPermissionState,
    onRequestPermission: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val isPermanent = permissionState == CameraPermissionState.PERMANENTLY_DENIED

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CameraBlack)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(28.dp)
            .testTag("camera_permission_gate"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(SurfaceCard)
                .border(0.75.dp, GlassHairline, RoundedCornerShape(20.dp))
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(AmberGlow)
                    .border(1.dp, AmberAccent, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.CameraAlt,
                    contentDescription = null,
                    tint = AmberAccent,
                    modifier = Modifier.size(26.dp)
                )
            }
            Text(
                text = stringResource(R.string.permission_camera_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Medium,
                color = InkPrimary,
                textAlign = TextAlign.Center
            )
            Text(
                text = stringResource(
                    if (isPermanent) R.string.permission_camera_permanently_denied
                    else R.string.permission_camera_rationale
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = InkSecondary,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(4.dp))
            Button(
                onClick = if (isPermanent) onOpenSettings else onRequestPermission,
                colors = ButtonDefaults.buttonColors(
                    containerColor = AmberAccent,
                    contentColor = CameraBlack
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 52.dp)
                    .testTag("permission_action_button")
            ) {
                Text(
                    text = stringResource(
                        if (isPermanent) R.string.permission_open_settings
                        else R.string.permission_grant_button
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
private fun NoCameraDetectedState(onOpenSettings: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CameraBlack)
            .padding(28.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.no_camera_detected),
                style = MaterialTheme.typography.bodyMedium,
                color = InkSecondary,
                textAlign = TextAlign.Center
            )
            Button(
                onClick = onOpenSettings,
                colors = ButtonDefaults.buttonColors(containerColor = AmberAccent, contentColor = CameraBlack)
            ) {
                Text("Inspect Hardware Report", fontWeight = FontWeight.Medium)
            }
        }
    }
}
