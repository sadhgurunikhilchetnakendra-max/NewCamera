package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MicOff
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.ShutterSpeed
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AmberAccent
import com.example.ui.theme.AmberGlow
import com.example.ui.theme.GlassHairline
import com.example.ui.theme.GlassPanel
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.StatusUnavailableColor
import com.example.ui.theme.StatusVerifiedColor
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.VijaysViewMotion
import com.example.video.AudioMeterState
import com.example.video.CinemaProfileId
import com.example.video.DollyZoomDirection
import com.example.video.DollyZoomState
import com.example.video.ResolvedVideoConfig
import com.example.video.StabilizationStatusInfo
import com.example.video.VideoCodecOption
import com.example.video.VideoController
import com.example.video.VideoExposureWarningLevel
import com.example.video.VideoHardwareCapabilities
import com.example.video.VideoProfileEngine
import com.example.video.VideoRecordingPhase
import com.example.video.VideoRecordingState
import com.example.video.VideoResolutionTier
import com.example.video.VideoShutterGuidance
import com.example.video.VideoStabilizationMode
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Pro Video Cinematography HUD shown in VIDEO mode.
 * Displays live recording timer, active FPS/bitrate/codec telemetry, live dB audio meter,
 * 180° shutter & zebra exposure warnings, 15 adaptive cinema profiles, and hardware-verified
 * resolution/FPS/stabilization selectors — automatically locked during active recording.
 */
@Composable
fun VideoPanel(
    videoCaps: VideoHardwareCapabilities?,
    resolvedConfig: ResolvedVideoConfig?,
    recordingState: VideoRecordingState,
    shutterGuidance: VideoShutterGuidance?,
    stabInfo: StabilizationStatusInfo?,
    audioState: AudioMeterState,
    focusPeakingActive: Boolean,
    isProVideoManual: Boolean,
    onSelectCinemaProfile: (CinemaProfileId) -> Unit,
    onSelectResolution: (VideoResolutionTier) -> Unit,
    onSelectFps: (Int) -> Unit,
    onCycleCodec: () -> Unit,
    onSelectStabilization: (VideoStabilizationMode) -> Unit,
    onToggleMute: () -> Unit,
    onCycleAudioSource: () -> Unit,
    onToggleFocusPeaking: () -> Unit,
    onApply180Rule: () -> Unit,
    onTogglePauseResume: () -> Unit,
    dollyZoomState: DollyZoomState = DollyZoomState(),
    onSetDollyDirection: (DollyZoomDirection) -> Unit = {},
    onSetDollyDuration: (Float) -> Unit = {},
    onToggleDollyRamp: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val locked = recordingState.isLockedForConfig

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(GlassPanel)
            .border(0.75.dp, GlassHairline, RoundedCornerShape(16.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag("video_pro_panel"),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        // 1. Live Recording Telemetry + Timer + Audio Level Meter Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Recording Status / Timer Badge
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(
                            when (recordingState.phase) {
                                VideoRecordingPhase.RECORDING -> StatusUnavailableColor
                                VideoRecordingPhase.PAUSED -> AmberAccent
                                else -> InkMuted
                            }
                        )
                )
                Text(
                    text = if (recordingState.isActive) {
                        VideoController.formatDuration(recordingState.elapsedMs)
                    } else {
                        resolvedConfig?.let {
                            "${it.resolutionTier.label} · ${it.fps}fps · ${it.codec.label}"
                        } ?: "VIDEO READY"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    color = if (recordingState.isActive) InkPrimary else AmberAccent
                )
                if (resolvedConfig != null) {
                    Text(
                        text = VideoProfileEngine.formatBitrateMbps(resolvedConfig.bitrateBps),
                        style = MaterialTheme.typography.labelSmall,
                        color = InkMuted
                    )
                }
                if (resolvedConfig?.hdrEnabled == true) {
                    Text(
                        text = "HDR10",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = AmberAccent
                    )
                }
                if (resolvedConfig?.flatLogConfig != null) {
                    Text(
                        text = "FLAT LOG",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = AmberAccent,
                        modifier = Modifier.testTag("video_flat_log_badge")
                    )
                }
            }

            // Pause/Resume button during active recording OR Lock indicator
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (recordingState.isActive && recordingState.isPauseSupported) {
                    IconButton(
                        onClick = onTogglePauseResume,
                        modifier = Modifier.testTag("video_pause_resume_button")
                    ) {
                        Icon(
                            imageVector = if (recordingState.phase == VideoRecordingPhase.PAUSED) {
                                Icons.Outlined.PlayArrow
                            } else {
                                Icons.Outlined.Pause
                            },
                            contentDescription = if (recordingState.phase == VideoRecordingPhase.PAUSED) {
                                "Resume recording"
                            } else {
                                "Pause recording"
                            },
                            tint = AmberAccent,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                } else if (locked) {
                    Icon(
                        imageVector = Icons.Outlined.Lock,
                        contentDescription = "Settings locked while recording",
                        tint = AmberAccent,
                        modifier = Modifier.size(16.dp)
                    )
                }

                // Focus Peaking quick toggle
                IconButton(
                    onClick = onToggleFocusPeaking,
                    modifier = Modifier.testTag("video_focus_peaking_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CenterFocusStrong,
                        contentDescription = "Toggle focus peaking",
                        tint = if (focusPeakingActive) AmberAccent else InkSecondary,
                        modifier = Modifier.size(19.dp)
                    )
                }

                // Audio Mute toggle
                IconButton(
                    onClick = { if (!locked) onToggleMute() },
                    modifier = Modifier
                        .alpha(if (locked) 0.5f else 1f)
                        .testTag("video_audio_mute_button")
                ) {
                    Icon(
                        imageVector = if (audioState.isMuted) Icons.Outlined.MicOff else Icons.Outlined.Mic,
                        contentDescription = if (audioState.isMuted) "Unmute microphone" else "Mute microphone",
                        tint = if (audioState.isMuted) InkMuted else InkPrimary,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }

        // 2. Audio dB Level Meter + Audio Source + 180° Shutter Rule Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Live Audio Level Meter Bar
            AudioDbMeterPill(
                audioState = audioState,
                locked = locked,
                onCycleSource = onCycleAudioSource,
                modifier = Modifier.weight(1f)
            )

            // 180° Shutter Rule / Manual Lock button
            if (shutterGuidance != null) {
                Row(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isProVideoManual) AmberGlow else SurfaceElevated.copy(alpha = 0.78f))
                        .border(
                            0.75.dp,
                            if (shutterGuidance.isWithin180Tolerance) AmberAccent.copy(alpha = 0.7f) else GlassHairline,
                            RoundedCornerShape(12.dp)
                        )
                        .clickable(role = Role.Button, onClick = onApply180Rule)
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .semantics { contentDescription = "Apply 180 degree shutter rule ${shutterGuidance.idealShutterLabel}" }
                        .testTag("video_180_rule_button"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ShutterSpeed,
                        contentDescription = null,
                        tint = AmberAccent,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "${shutterGuidance.shutterAngleDegrees.roundToInt()}° · ${shutterGuidance.activeShutterLabel}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = InkPrimary
                    )
                }
            }
        }

        // 3. Warnings Row (Zebra / ND Filter / EIS Crop / Thermal / Mic Interruption)
        val activeWarning = listOfNotNull(
            recordingState.health.warningMessage,
            audioState.interruptedWarning,
            if (shutterGuidance?.zebraWarningActive == true) {
                "ZEBRA: ${shutterGuidance.warningMessage ?: "Highlights clipping"}"
            } else if (shutterGuidance?.warningLevel == VideoExposureWarningLevel.OVEREXPOSED_ND_SUGGESTED) {
                shutterGuidance.warningMessage
            } else null,
            stabInfo?.eisCropWarning
        ).firstOrNull()

        AnimatedVisibility(
            visible = activeWarning != null,
            enter = fadeIn(VijaysViewMotion.fastTween()),
            exit = fadeOut(VijaysViewMotion.fastTween())
        ) {
            activeWarning?.let { msg ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(AmberGlow)
                        .border(0.5.dp, AmberAccent.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 5.dp)
                        .testTag("video_warning_banner"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.WarningAmber,
                        contentDescription = null,
                        tint = AmberAccent,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.labelSmall,
                        color = InkPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // 3b. Dolly Zoom Constant-Speed Zoom Ramp Controls (usable both before & during recording)
        if (resolvedConfig?.profileId == CinemaProfileId.DOLLY_ZOOM) {
            DollyZoomControlStrip(
                state = dollyZoomState,
                onSetDirection = onSetDollyDirection,
                onSetDuration = onSetDollyDuration,
                onToggleRamp = onToggleDollyRamp
            )
        }

        // 4. Hardware-Verified Resolution / FPS / Codec / Stabilization Selectors (locked during recording)
        if (!locked && videoCaps != null && resolvedConfig != null) {
            val activeFormat = videoCaps.formats.firstOrNull { it.tier == resolvedConfig.resolutionTier }
                ?: videoCaps.formats.firstOrNull()

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Resolution pills (only real supported tiers)
                videoCaps.formats.forEach { fmt ->
                    VideoChip(
                        label = fmt.tier.label,
                        selected = fmt.tier == resolvedConfig.resolutionTier,
                        onClick = { onSelectResolution(fmt.tier) },
                        testTagName = "video_res_${fmt.tier.label.lowercase()}"
                    )
                }

                Spacer(modifier = Modifier.width(4.dp))

                // FPS pills for the selected resolution
                activeFormat?.supportedFps?.forEach { fps ->
                    VideoChip(
                        label = "${fps}p",
                        selected = fps == resolvedConfig.fps,
                        onClick = { onSelectFps(fps) },
                        testTagName = "video_fps_$fps"
                    )
                }

                // Codec toggle if HEVC supported
                if (videoCaps.supportedCodecs.size > 1) {
                    Spacer(modifier = Modifier.width(4.dp))
                    VideoChip(
                        label = resolvedConfig.codec.label,
                        selected = resolvedConfig.codec == VideoCodecOption.H265_HEVC,
                        onClick = onCycleCodec,
                        testTagName = "video_codec_toggle"
                    )
                }

                // Stabilization modes (only hardware-supported modes)
                stabInfo?.supportedModes?.let { modes ->
                    if (modes.size > 1) {
                        Spacer(modifier = Modifier.width(4.dp))
                        modes.forEach { mode ->
                            VideoChip(
                                label = "Stab:${mode.label}",
                                selected = mode == stabInfo.activeMode,
                                onClick = { onSelectStabilization(mode) },
                                testTagName = "video_stab_${mode.name.lowercase()}"
                            )
                        }
                    }
                }
            }

            // 5. All 15 Adaptive Cinematography Profiles Strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .testTag("cinema_profiles_strip"),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                VideoProfileEngine.allCinemaProfiles.forEach { profileId ->
                    val selected = resolvedConfig.profileId == profileId
                    VideoChip(
                        label = profileId.title,
                        selected = selected,
                        onClick = { onSelectCinemaProfile(profileId) },
                        testTagName = "cinema_profile_${profileId.name.lowercase()}"
                    )
                }
            }
        }
    }
}

@Composable
private fun DollyZoomControlStrip(
    state: DollyZoomState,
    onSetDirection: (DollyZoomDirection) -> Unit,
    onSetDuration: (Float) -> Unit,
    onToggleRamp: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceElevated.copy(alpha = 0.80f))
            .border(
                0.75.dp,
                if (state.isRunning) AmberAccent else GlassHairline,
                RoundedCornerShape(12.dp)
            )
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .testTag("dolly_zoom_control_strip"),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DollyZoomDirection.entries.forEach { dir ->
                    VideoChip(
                        label = dir.label,
                        selected = state.direction == dir,
                        onClick = { onSetDirection(dir) },
                        testTagName = "dolly_dir_${dir.name.lowercase()}"
                    )
                }
            }

            // Start / Stop Zoom Ramp action button (48dp min touch target)
            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = 76.dp, minHeight = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (state.isRunning) StatusUnavailableColor.copy(alpha = 0.25f) else AmberGlow)
                    .border(
                        1.dp,
                        if (state.isRunning) StatusUnavailableColor else AmberAccent,
                        RoundedCornerShape(12.dp)
                    )
                    .clickable(role = Role.Button, onClick = onToggleRamp)
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .semantics {
                        contentDescription = if (state.isRunning) "Stop Dolly Zoom ramp" else "Start Dolly Zoom ramp"
                    }
                    .testTag("dolly_ramp_toggle_button"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (state.isRunning) {
                        "STOP ${(state.progress * 100f).roundToInt()}%"
                    } else {
                        "RAMP"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = if (state.isRunning) StatusUnavailableColor else AmberAccent
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = String.format(Locale.US, "Speed %.1fs", state.durationSeconds),
                style = MaterialTheme.typography.labelSmall,
                color = InkSecondary
            )
            Slider(
                value = state.durationSeconds,
                onValueChange = onSetDuration,
                valueRange = 2f..12f,
                enabled = !state.isRunning,
                colors = SliderDefaults.colors(
                    thumbColor = AmberAccent,
                    activeTrackColor = AmberAccent,
                    inactiveTrackColor = GlassHairline
                ),
                modifier = Modifier
                    .weight(1f)
                    .testTag("dolly_duration_slider")
            )
            Text(
                text = String.format(Locale.US, "%.1fx→%.1fx", state.startZoom, state.endZoom),
                style = MaterialTheme.typography.labelSmall,
                color = InkMuted
            )
        }
    }
}

@Composable
private fun AudioDbMeterPill(
    audioState: AudioMeterState,
    locked: Boolean,
    onCycleSource: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dbText = if (audioState.isMuted) "MUTED" else String.format(Locale.US, "%+.0f dB", audioState.levelDb)
    val barColor = when {
        audioState.isMuted -> InkMuted
        audioState.isClipping -> StatusUnavailableColor
        audioState.normalizedLevel > 0.72f -> AmberAccent
        else -> StatusVerifiedColor
    }

    Column(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceElevated.copy(alpha = 0.75f))
            .border(0.75.dp, GlassHairline, RoundedCornerShape(12.dp))
            .clickable(enabled = !locked, role = Role.Button, onClick = onCycleSource)
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .testTag("video_audio_meter"),
        verticalArrangement = Arrangement.Center
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = audioState.selectedSource.label,
                style = MaterialTheme.typography.labelSmall,
                color = InkSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = dbText,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = if (audioState.isClipping) StatusUnavailableColor else InkPrimary
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Color.White.copy(alpha = 0.12f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(audioState.normalizedLevel.coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .background(barColor)
            )
        }
    }
}

@Composable
private fun VideoChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTagName: String
) {
    Box(
        modifier = Modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .testTag(testTagName),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(16.dp))
                .background(if (selected) AmberGlow else SurfaceElevated.copy(alpha = 0.78f))
                .border(0.75.dp, if (selected) AmberAccent else GlassHairline, RoundedCornerShape(16.dp))
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                color = if (selected) AmberAccent else InkPrimary
            )
        }
    }
}
