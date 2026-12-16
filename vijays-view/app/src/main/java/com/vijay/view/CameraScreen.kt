package com.vijay.view

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FlashAuto
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
fun CameraScreen(
    viewModel: CameraViewModel,
    hasPermission: Boolean,
    onRequestPermission: () -> Unit,
    sharedImageUri: Uri?
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptic = LocalHapticFeedback.current
    val levelRoll = rememberLevelRoll()

    var showShots by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var poseOpacity by remember { mutableFloatStateOf(0.4f) }
    var poseEdge by remember { mutableStateOf(false) }
    var poseLocked by remember { mutableStateOf(false) }
    var poseReset by remember { mutableIntStateOf(0) }
    var showEvSlider by remember { mutableStateOf(false) }

    val posePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri -> viewModel.setPoseImage(uri) }

    LaunchedEffect(sharedImageUri) {
        if (sharedImageUri != null) viewModel.setPoseImage(sharedImageUri)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> viewModel.onResume()
                Lifecycle.Event.ON_PAUSE -> viewModel.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            viewModel.onResume()
        }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.onPause()
        }
    }

    LaunchedEffect(hasPermission) { if (hasPermission) viewModel.onResume() }

    // First run onboarding.
    if (!state.onboardingDone) {
        Onboarding(onSkip = { viewModel.finishOnboarding() })
        return
    }

    Box(modifier = Modifier.fillMaxSize().background(Ink)) {
        if (!hasPermission) {
            PermissionView(onRequestPermission = onRequestPermission)
            return@Box
        }

        // 1. Live preview.
        AndroidView(
            factory = { ctx -> AutoFitTextureView(ctx).also { viewModel.attachPreview(it) } },
            modifier = Modifier.fillMaxSize()
        )

        // 2. Framing guides + level + histogram.
        ViewfinderOverlay(
            guide = state.selectedShot?.let { ConflictEngine.validate(it, state.modifiers, state.profile ?: return@let null).request.guide }
                ?: GridGuide.THIRDS,
            levelRollDegrees = levelRoll,
            histogram = state.histogram,
            showHistogram = state.mode == CaptureMode.PRO,
            modifier = Modifier.fillMaxSize()
        )

        // 3. Ghost pose overlay.
        PoseOverlay(
            imageUri = state.poseOverlayUri,
            opacity = poseOpacity,
            edgeMode = poseEdge,
            locked = poseLocked,
            resetSignal = poseReset,
            modifier = Modifier.fillMaxSize()
        )

        // 4. Touch layer: tap to focus (with exposure slider) and pinch to zoom.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        viewModel.focusAt(offset.x / size.width, offset.y / size.height)
                        showEvSlider = true
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    }
                }
                .pointerInput(state.zoomRatio) {
                    detectTransformGestures { _, _, zoom, _ ->
                        viewModel.setZoom(state.zoomRatio * zoom)
                    }
                }
        )

        // Top bar.
        TopBar(
            flash = state.flash,
            aspect = state.aspect,
            selfTimer = state.selfTimer,
            showSparkle = state.conflict?.hasConflict == true,
            onFlash = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); viewModel.cycleFlash() },
            onAspect = { viewModel.setAspect(nextAspect(state.aspect)) },
            onTimer = { viewModel.cycleSelfTimer() },
            onSparkle = { viewModel.requestAdvice() },
            onSettings = { showSettings = true },
            onImportPose = {
                posePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            modifier = Modifier.align(Alignment.TopCenter)
        )

        // Exposure slider (tap-to-focus companion).
        AnimatedVisibility(
            visible = showEvSlider,
            modifier = Modifier.align(Alignment.CenterEnd).padding(end = 12.dp)
        ) {
            ExposureSlider(ev = state.proEv, onEv = viewModel::setEv, onClose = { showEvSlider = false })
        }

        // Pose controls.
        AnimatedVisibility(
            visible = state.poseOverlayUri != null,
            modifier = Modifier.align(Alignment.CenterStart).padding(start = 8.dp)
        ) {
            PoseControls(
                opacity = poseOpacity,
                edgeMode = poseEdge,
                locked = poseLocked,
                onOpacity = { poseOpacity = it },
                onEdge = { poseEdge = !poseEdge },
                onLock = { poseLocked = !poseLocked },
                onReset = { poseReset++ },
                onClear = { viewModel.setPoseImage(null) }
            )
        }

        // Bottom stack.
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (state.mode == CaptureMode.PRO) {
                val p = state.profile
                ProPanel(
                    iso = state.proIso,
                    isoMin = p?.isoMin ?: 100,
                    isoMax = p?.isoMax ?: 3200,
                    shutterNs = state.proShutterNs,
                    shutterMinNs = p?.exposureTimeMinNs ?: 100_000L,
                    shutterMaxNs = p?.exposureTimeMaxNs ?: 1_000_000_000L,
                    ev = state.proEv,
                    evMin = p?.aeCompMin ?: -2f,
                    evMax = p?.aeCompMax ?: 2f,
                    focusDiopter = state.proFocusDiopter,
                    focusMax = p?.minFocusDistanceDiopters ?: 1f,
                    histogram = state.histogram,
                    onIsoChange = { viewModel.updatePro(iso = it) },
                    onShutterChange = { viewModel.updatePro(shutterNs = it) },
                    onEvChange = { viewModel.updatePro(ev = it) },
                    onFocusChange = { viewModel.updatePro(focus = it) }
                )
                Spacer(Modifier.height(8.dp))
            }

            // Modifier chips for the selected shot.
            if (state.selectedShot != null) {
                ModifierStrip(
                    shot = state.selectedShot!!,
                    selected = state.modifiers,
                    onToggle = { viewModel.toggleModifier(it) }
                )
                Spacer(Modifier.height(8.dp))
            }

            // Coach glass pill.
            if (state.coach != null) {
                CoachPill(headline = state.coach!!.headline, onClick = { viewModel.showCoach() })
                Spacer(Modifier.height(8.dp))
            }

            ZoomPills(
                pills = state.profile?.zoomPills ?: listOf(ZoomPill("1x", 1f)),
                current = state.zoomRatio,
                onSelect = { viewModel.setZoom(it) }
            )

            Spacer(Modifier.height(10.dp))

            ModeRow(current = state.mode, onSelect = { viewModel.setMode(it) })

            Spacer(Modifier.height(12.dp))

            Dock(
                thumbnail = state.lastThumbnail,
                selfTimer = state.selfTimer,
                onShutter = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); viewModel.capture() },
                onFlip = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); viewModel.flipCamera() },
                onOpenShots = { showShots = true }
            )
        }

        // Toast.
        state.toast?.let { toast ->
            ToastPill(toast.message, modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp))
            LaunchedEffect(toast.id) {
                delay(1600)
                viewModel.consumeToast()
            }
        }

        // Error banner.
        state.errorMessage?.let { message ->
            ErrorBanner(message = message, onDismiss = { viewModel.consumeError() })
        }
    }

    if (showShots) {
        ShotsSheet(
            onDismiss = { showShots = false },
            onSelect = {
                viewModel.selectShot(it)
                showShots = false
            }
        )
    }

    if (showSettings) {
        SettingsSheet(
            hasApiKey = state.hasApiKey,
            rawEnabled = state.rawEnabled,
            canShootRaw = state.profile?.rawCapable == true,
            onSaveKey = { viewModel.setApiKey(it) },
            onClearKey = { viewModel.clearApiKey() },
            onToggleRaw = { viewModel.setRawEnabled(it) },
            onDismiss = { showSettings = false }
        )
    }

    if (state.coachVisible) {
        CoachSheet(
            advice = state.coach,
            busy = state.busyCoach,
            onApply = { viewModel.applyCoach() },
            onDismiss = { viewModel.dismissCoach() }
        )
    }
}

private fun nextAspect(current: AspectRatio): AspectRatio = when (current) {
    AspectRatio.RATIO_4_3 -> AspectRatio.RATIO_16_9
    AspectRatio.RATIO_16_9 -> AspectRatio.RATIO_9_16
    AspectRatio.RATIO_9_16 -> AspectRatio.RATIO_4_3
}

/**
 * Accelerometer-driven horizon roll in degrees. The overlay turns amber when the value
 * is within ~1.2 degrees of level. Best-effort: returns 0f when no sensor is present.
 */
@Composable
private fun rememberLevelRoll(): Float {
    val context = LocalContext.current
    var roll by remember { mutableFloatStateOf(0f) }
    DisposableEffect(context) {
        val manager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val x = event.values[0]
                val y = event.values[1]
                roll = Math.toDegrees(kotlin.math.atan2(x.toDouble(), y.toDouble())).toFloat()
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        if (manager != null && sensor != null) {
            manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        }
        onDispose {
            if (manager != null) manager.unregisterListener(listener)
        }
    }
    return roll
}

@Composable
private fun TopBar(
    flash: FlashSetting,
    aspect: AspectRatio,
    selfTimer: SelfTimer,
    showSparkle: Boolean,
    onFlash: () -> Unit,
    onAspect: () -> Unit,
    onTimer: () -> Unit,
    onSparkle: () -> Unit,
    onSettings: () -> Unit,
    onImportPose: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val flashIcon = when (flash) {
            FlashSetting.OFF -> Icons.Rounded.FlashOff
            FlashSetting.AUTO -> Icons.Rounded.FlashAuto
            FlashSetting.ON -> Icons.Rounded.FlashOn
            FlashSetting.TORCH -> Icons.Rounded.FlashlightOn
        }
        TopIcon(flashIcon, "Flash ${flash.label}", onFlash)
        TopIcon(Icons.Rounded.AspectRatio, "Aspect ${aspect.label}", onAspect)
        TopIcon(Icons.Rounded.Timer, "Self timer ${selfTimer.label}", onTimer)

        Spacer(Modifier.weight(1f))

        if (showSparkle) {
            TopIcon(Icons.Rounded.AutoAwesome, "Shot Coach", onSparkle, tint = Accent)
        }
        TopIcon(Icons.Rounded.AddPhotoAlternate, "Import pose reference", onImportPose)
        TopIcon(Icons.Rounded.Settings, "Settings", onSettings)
    }
}

@Composable
private fun TopIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    onClick: () -> Unit,
    tint: Color = Color.White
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(48.dp).semantics { contentDescription = description }
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
    }
}

@Composable
private fun ExposureSlider(ev: Float, onEv: (Float) -> Unit, onClose: () -> Unit) {
    Column(
        modifier = Modifier
            .width(48.dp)
            .height(220.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(GlassPanel)
            .border(1.dp, PanelStroke, RoundedCornerShape(24.dp))
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            Icons.Rounded.Close,
            contentDescription = "Close exposure slider",
            tint = MutedText,
            modifier = Modifier.size(18.dp).clickable(onClick = onClose)
        )
        Text("EV", color = MutedText, fontSize = 10.sp)
        Slider(
            value = ev,
            onValueChange = onEv,
            valueRange = -2f..2f,
            colors = SliderDefaults.colors(
                thumbColor = Accent,
                activeTrackColor = Accent,
                inactiveTrackColor = PanelStroke
            )
        )
        Text(
            text = if (ev >= 0f) "+%.1f".format(ev) else "%.1f".format(ev),
            color = Color.White,
            fontSize = 10.sp
        )
    }
}

@Composable
private fun ModifierStrip(
    shot: ShotPreset,
    selected: Set<com.vijay.view.Modifier>,
    onToggle: (com.vijay.view.Modifier) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ConflictEngine.allowedModifiers(shot.id).forEach { modifier ->
            val isOn = modifier in selected
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (isOn) Accent.copy(alpha = 0.2f) else GlassPanel)
                    .border(1.dp, if (isOn) Accent else PanelStroke, RoundedCornerShape(50))
                    .clickable { onToggle(modifier) }
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .semantics { contentDescription = "Modifier ${modifier.label}" }
            ) {
                Text(
                    modifier.label,
                    color = if (isOn) Accent else Color.White,
                    fontSize = 12.sp,
                    fontWeight = if (isOn) FontWeight.Medium else FontWeight.Normal
                )
            }
        }
    }
}

@Composable
private fun CoachPill(headline: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(GlassPanel)
            .border(1.dp, Accent, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp)
            .semantics { contentDescription = "Shot Coach: $headline" },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = Accent, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Text(headline, color = Color.White, fontSize = 12.sp)
    }
}

@Composable
private fun ZoomPills(pills: List<ZoomPill>, current: Float, onSelect: (Float) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        pills.forEach { pill ->
            val active = kotlin.math.abs(pill.zoomRatio - current) < 0.05f
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(if (active) Accent else GlassPanel)
                    .border(1.dp, if (active) Accent else PanelStroke, CircleShape)
                    .clickable { onSelect(pill.zoomRatio) }
                    .semantics { contentDescription = "Zoom ${pill.label}" },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    pill.label,
                    color = if (active) Ink else Color.White,
                    fontSize = 11.sp,
                    fontWeight = if (active) FontWeight.Medium else FontWeight.Normal
                )
            }
        }
    }
}

@Composable
private fun ModeRow(current: CaptureMode, onSelect: (CaptureMode) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 24.dp),
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        CaptureMode.entries.forEach { mode ->
            val active = mode == current
            Text(
                text = mode.label,
                color = if (active) Accent else MutedText,
                fontSize = 12.sp,
                fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                modifier = Modifier
                    .padding(horizontal = 14.dp, vertical = 8.dp)
                    .clickable { onSelect(mode) }
                    .semantics { contentDescription = "${mode.label} mode" }
            )
        }
    }
}

@Composable
private fun Dock(
    thumbnail: Uri?,
    selfTimer: SelfTimer,
    onShutter: () -> Unit,
    onFlip: () -> Unit,
    onOpenShots: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // Gallery thumbnail.
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(GlassPanel)
                .border(1.dp, PanelStroke, RoundedCornerShape(12.dp))
                .clickable(onClick = onOpenShots)
                .semantics { contentDescription = "Open Shots" }
        ) {
            if (thumbnail != null) {
                AsyncImage(
                    model = thumbnail,
                    contentDescription = "Last photo",
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        // Big shutter.
        Box(
            modifier = Modifier
                .size(76.dp)
                .clip(CircleShape)
                .background(Color(0x33FFFFFF))
                .border(4.dp, Color.White, CircleShape)
                .padding(8.dp)
                .clip(CircleShape)
                .background(Color.White)
                .clickable(onClick = onShutter)
                .semantics { contentDescription = "Shutter. Timer ${selfTimer.label}" }
        )

        // Flip camera.
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(GlassPanel)
                .clickable(onClick = onFlip)
                .semantics { contentDescription = "Flip camera" },
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.Cameraswitch, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
        }
    }
}

@Composable
private fun PoseControls(
    opacity: Float,
    edgeMode: Boolean,
    locked: Boolean,
    onOpacity: (Float) -> Unit,
    onEdge: () -> Unit,
    onLock: () -> Unit,
    onReset: () -> Unit,
    onClear: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(56.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(GlassPanel)
            .border(1.dp, PanelStroke, RoundedCornerShape(24.dp))
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text("OP", color = MutedText, fontSize = 9.sp)
        Slider(
            value = opacity,
            onValueChange = onOpacity,
            valueRange = 0f..0.85f,
            colors = SliderDefaults.colors(
                thumbColor = Accent,
                activeTrackColor = Accent,
                inactiveTrackColor = PanelStroke
            )
        )
        PoseIcon(if (edgeMode) Icons.Rounded.AutoAwesome else Icons.Rounded.AutoAwesome, "Outline edge mode", onEdge, edgeMode)
        PoseIcon(if (locked) Icons.Rounded.Lock else Icons.Rounded.LockOpen, "Lock overlay", onLock, locked)
        PoseIcon(Icons.Rounded.RestartAlt, "Reset overlay", onReset, false)
        PoseIcon(Icons.Rounded.Close, "Remove overlay", onClear, false)
    }
}

@Composable
private fun PoseIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    onClick: () -> Unit,
    active: Boolean
) {
    Icon(
        icon,
        contentDescription = description,
        tint = if (active) Accent else Color.White,
        modifier = Modifier.size(22.dp).clickable(onClick = onClick).semantics { contentDescription = description }
    )
}

@Composable
private fun PermissionView(onRequestPermission: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(
            painter = androidx.compose.ui.res.painterResource(R.drawable.ic_launcher_foreground),
            contentDescription = null,
            modifier = Modifier.size(72.dp)
        )
        Spacer(Modifier.height(16.dp))
        Text("Camera access needed", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(8.dp))
        Text(
            "Vijay's View needs the camera to show the viewfinder and save photos.",
            color = MutedText,
            fontSize = 14.sp
        )
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = onRequestPermission,
            colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Ink),
            shape = RoundedCornerShape(50)
        ) { Text("Grant permission") }
    }
}

@Composable
private fun ToastPill(message: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(GlassPanel)
            .border(1.dp, PanelStroke, RoundedCornerShape(50))
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Text(message, color = Color.White, fontSize = 12.sp)
    }
}

@Composable
private fun ErrorBanner(message: String, onDismiss: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .clip(RoundedCornerShape(20.dp))
                .background(GlassPanel)
                .border(1.dp, PanelStroke, RoundedCornerShape(20.dp))
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Something went wrong", color = Accent, fontWeight = FontWeight.Medium, fontSize = 16.sp)
            Spacer(Modifier.height(8.dp))
            Text(message, color = MutedText, fontSize = 13.sp)
            Spacer(Modifier.height(14.dp))
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Ink),
                shape = RoundedCornerShape(50)
            ) { Text("Dismiss") }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CoachSheet(
    advice: CoachAdvice?,
    busy: Boolean,
    onApply: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xF20B0B0C),
        contentColor = Color.White
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Shot Coach", color = Accent, fontWeight = FontWeight.Medium, fontSize = 16.sp)

            if (busy || advice == null) {
                Text("Thinking about your hardware...", color = MutedText, fontSize = 13.sp)
            } else {
                Text(advice.headline, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                advice.tips.forEach { tip ->
                    Text("- $tip", color = MutedText, fontSize = 13.sp)
                }
                val f = advice.settings
                Text(
                    "ISO ${f.iso}  Shutter ${ConflictEngine.formatShutter(f.shutterNs)}  " +
                        "EV ${f.evStep}  Focus ${f.focusDiopter}  Zoom ${f.zoomRatio}x",
                    color = Color.White,
                    fontSize = 12.sp
                )
                Text(
                    if (advice.fromAi) "From Gemini" else "Offline coach (safe settings)",
                    color = MutedText,
                    fontSize = 11.sp
                )
            }

            Button(
                onClick = onApply,
                enabled = advice != null && !busy,
                colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Ink),
                shape = RoundedCornerShape(50)
            ) { Text("1-Tap Apply AI Settings") }

            Spacer(Modifier.height(20.dp))
        }
    }
}
