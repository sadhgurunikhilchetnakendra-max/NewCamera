package com.example.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.GridOn
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ai.ApiKeyTestResult
import com.example.camera.ExposureController
import com.example.hardware.CameraHardwareProfile
import com.example.hardware.CapabilityStatus
import com.example.hardware.DeviceCapabilityMatrix
import com.example.hardware.ResolvedSessionPlan
import com.example.ui.theme.AmberAccent
import com.example.ui.theme.AmberGlow
import com.example.ui.theme.CameraBlack
import com.example.ui.theme.GlassHairline
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.StatusReportedColor
import com.example.ui.theme.StatusUnavailableColor
import com.example.ui.theme.StatusUnverifiedColor
import com.example.ui.theme.StatusVerifiedColor
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceElevated
import com.example.video.VideoHardwareCapabilities
import kotlin.math.roundToInt

/**
 * Full Settings & Hardware Intelligence screen (Milestone 3):
 * - Gemini AI Studio API key vault (Keystore AES-GCM save, clear, live connection test)
 * - Grid / Level / Histogram / Focus Peaking / Telemetry HUD toggles
 * - Scoped storage location details (Pictures/VijaysView & Movies/VijaysView)
 * - Complete DeviceCapabilityMatrix & Video capabilities viewer with JSON export/share
 */
@Composable
fun SettingsScreen(
    matrix: DeviceCapabilityMatrix?,
    activeProfile: CameraHardwareProfile?,
    activeSessionPlan: ResolvedSessionPlan?,
    videoCaps: VideoHardwareCapabilities?,
    gridMode: GridOverlayMode,
    showTelemetryHud: Boolean,
    showHistogram: Boolean,
    showFocusPeaking: Boolean,
    showHorizonLevel: Boolean,
    hasSavedGeminiKey: Boolean,
    isTestingGeminiKey: Boolean,
    geminiKeyTestResult: ApiKeyTestResult?,
    onSaveGeminiKey: (String) -> Unit,
    onClearGeminiKey: () -> Unit,
    onTestGeminiKey: (String?) -> Unit,
    onSelectCamera: (String) -> Unit,
    onCycleGridMode: () -> Unit,
    onToggleTelemetryHud: () -> Unit,
    onToggleHistogram: () -> Unit,
    onToggleFocusPeaking: () -> Unit,
    onToggleHorizonLevel: () -> Unit,
    onReplayOnboarding: () -> Unit,
    onExportJson: () -> String,
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)
    val context = LocalContext.current

    var apiKeyDraft by remember { mutableStateOf("") }
    var showKeyText by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CameraBlack)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("settings_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp)
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.settings_title),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Medium,
                    color = InkPrimary,
                    modifier = Modifier.padding(start = 6.dp)
                )
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("settings_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.cd_close),
                        tint = InkPrimary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            HorizontalDivider(color = GlassHairline, thickness = 0.5.dp)

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // 1. Gemini AI Coach (Keystore AES-GCM Key Management)
                SettingsCard(title = "GEMINI AI COACH (OPTIONAL)") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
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
                                text = "Model: gemini-2.5-flash",
                                style = MaterialTheme.typography.bodySmall,
                                color = InkSecondary
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (hasSavedGeminiKey) StatusVerifiedColor.copy(alpha = 0.16f)
                                    else AmberGlow
                                )
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = if (hasSavedGeminiKey) "KEYSTORED" else "OFFLINE MATH",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                color = if (hasSavedGeminiKey) StatusVerifiedColor else AmberAccent
                            )
                        }
                    }

                    Text(
                        text = "Encrypted with Android Keystore AES-256-GCM. Only hardware limits & telemetry are sent — never your photos.",
                        style = MaterialTheme.typography.labelSmall,
                        color = InkMuted
                    )

                    OutlinedTextField(
                        value = apiKeyDraft,
                        onValueChange = { apiKeyDraft = it },
                        placeholder = {
                            Text(
                                text = if (hasSavedGeminiKey) "Enter new key to replace saved key…"
                                else "Paste Google AI Studio API key…",
                                style = MaterialTheme.typography.bodySmall,
                                color = InkMuted
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Key,
                                contentDescription = null,
                                tint = InkSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        trailingIcon = {
                            IconButton(onClick = { showKeyText = !showKeyText }) {
                                Icon(
                                    imageVector = if (showKeyText) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                    contentDescription = if (showKeyText) "Hide API key" else "Show API key",
                                    tint = InkSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        },
                        visualTransformation = if (showKeyText) VisualTransformation.None else PasswordVisualTransformation(),
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AmberAccent,
                            unfocusedBorderColor = GlassHairline,
                            focusedContainerColor = SurfaceElevated,
                            unfocusedContainerColor = SurfaceElevated,
                            focusedTextColor = InkPrimary,
                            unfocusedTextColor = InkPrimary,
                            cursorColor = AmberAccent
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_gemini_key_input")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                if (apiKeyDraft.trim().isNotEmpty()) {
                                    onSaveGeminiKey(apiKeyDraft.trim())
                                    apiKeyDraft = ""
                                }
                            },
                            enabled = apiKeyDraft.trim().length >= 10,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AmberAccent,
                                contentColor = CameraBlack
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("settings_gemini_save_button")
                        ) {
                            Text("Save Key", fontWeight = FontWeight.Medium)
                        }

                        OutlinedButton(
                            onClick = {
                                onTestGeminiKey(apiKeyDraft.trim().takeIf { it.isNotEmpty() })
                            },
                            enabled = !isTestingGeminiKey && (hasSavedGeminiKey || apiKeyDraft.trim().length >= 10),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("settings_gemini_test_button")
                        ) {
                            if (isTestingGeminiKey) {
                                CircularProgressIndicator(
                                    color = AmberAccent,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp)
                                )
                            } else {
                                Text("Test", color = InkPrimary)
                            }
                        }

                        if (hasSavedGeminiKey) {
                            IconButton(
                                onClick = {
                                    apiKeyDraft = ""
                                    onClearGeminiKey()
                                },
                                modifier = Modifier
                                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                    .testTag("settings_gemini_clear_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.DeleteOutline,
                                    contentDescription = "Clear saved Gemini API key",
                                    tint = StatusUnavailableColor,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    geminiKeyTestResult?.let { res ->
                        Text(
                            text = res.message,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = if (res.success) StatusVerifiedColor else StatusUnavailableColor,
                            modifier = Modifier.testTag("settings_gemini_test_status")
                        )
                    }
                }

                // 2. Viewfinder & Live Analyzer Toggles
                SettingsCard(title = "VIEWFINDER & ANALYZERS") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clickable(role = Role.Button, onClick = onCycleGridMode)
                            .testTag("settings_grid_row"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Outlined.GridOn, null, tint = InkSecondary, modifier = Modifier.size(19.dp))
                            Text("Composition Grid", style = MaterialTheme.typography.bodyMedium, color = InkPrimary)
                        }
                        Text(
                            text = gridMode.label,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Medium,
                            color = AmberAccent
                        )
                    }

                    ToggleRow(
                        label = "Live Telemetry Pill",
                        checked = showTelemetryHud,
                        onCheckedChange = { onToggleTelemetryHud() },
                        testTagName = "settings_telemetry_switch"
                    )
                    ToggleRow(
                        label = "Live RGB & Luma Histogram",
                        checked = showHistogram,
                        onCheckedChange = { onToggleHistogram() },
                        testTagName = "settings_histogram_switch"
                    )
                    ToggleRow(
                        label = "Manual Focus Peaking",
                        checked = showFocusPeaking,
                        onCheckedChange = { onToggleFocusPeaking() },
                        testTagName = "settings_peaking_switch"
                    )
                    ToggleRow(
                        label = "Horizon Pitch & Roll Level",
                        checked = showHorizonLevel,
                        onCheckedChange = { onToggleHorizonLevel() },
                        testTagName = "settings_level_switch"
                    )
                }

                // 3. Storage Location Info (Scoped MediaStore)
                SettingsCard(title = "SCOPED STORAGE LOCATIONS") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Outlined.FolderOpen, null, tint = AmberAccent, modifier = Modifier.size(18.dp))
                        Text(
                            text = "Zero broad storage permissions required",
                            style = MaterialTheme.typography.labelSmall,
                            color = StatusVerifiedColor
                        )
                    }
                    KeyValRow("Photos & RAW DNG", "Pictures/VijaysView")
                    KeyValRow("Videos & Timelapses", "Movies/VijaysView")
                    KeyValRow("Non-Destructive Sidecars", "App Private Storage")
                }

                // 4. Device Identity & Calibration
                if (matrix != null) {
                    val id = matrix.deviceIdentity
                    val cal = matrix.calibrationSummary
                    SettingsCard(title = "DEVICE IDENTITY & CALIBRATION") {
                        KeyValRow("Device", "${id.manufacturer} ${id.model}")
                        KeyValRow("Android / API", "Android ${id.androidVersion} (API ${id.apiLevel})")
                        KeyValRow("Detected Sensors", "${matrix.cameras.size} (${id.cameraIds.joinToString(", ")})")
                        KeyValRow(
                            "Confidence Score",
                            "${(cal.confidenceScore * 100f).roundToInt()}% (${cal.verifiedCount} verified · ${cal.reportedCount} reported)"
                        )
                    }

                    // Camera Sensor Switcher
                    if (matrix.cameras.isNotEmpty()) {
                        SettingsCard(title = "CAMERA SENSOR PROFILES") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                matrix.cameras.forEach { cam ->
                                    val selected = cam.cameraId == activeProfile?.cameraId
                                    Box(
                                        modifier = Modifier
                                            .defaultMinSize(minWidth = 72.dp, minHeight = 48.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (selected) AmberGlow else SurfaceElevated)
                                            .border(0.75.dp, if (selected) AmberAccent else GlassHairline, RoundedCornerShape(10.dp))
                                            .clickable(role = Role.Button) { onSelectCamera(cam.cameraId) }
                                            .padding(horizontal = 12.dp, vertical = 8.dp)
                                            .testTag("settings_camera_${cam.cameraId}"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "ID ${cam.cameraId} · ${cam.lensProfile.lensFacingName}",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                                            color = if (selected) AmberAccent else InkPrimary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 5. Active Camera & Video Capabilities
                if (activeProfile != null) {
                    val photo = activeProfile.photoCapabilities
                    val lens = activeProfile.lensProfile
                    val stab = activeProfile.stabilizationCapabilities
                    SettingsCard(title = "ACTIVE SENSOR · ID ${activeProfile.cameraId}") {
                        KeyValRow("Hardware Level", activeProfile.hardwareLevelName)
                        CapStatusRow("Manual ISO & Shutter", photo.manualSensor.status, if (photo.canUseManualExposure) "Supported" else "Unavailable")
                        CapStatusRow("RAW DNG Capture", photo.rawCapture.status, if (photo.rawCapture.value) "Supported" else "Unavailable")
                        CapStatusRow("Manual Focus", photo.manualFocus.status, if (photo.manualFocus.value) "Supported" else "Unavailable")
                        CapStatusRow(
                            "ISO Range",
                            photo.isoRange.status,
                            photo.isoRange.value?.let { "${it.min} – ${it.max}" } ?: "Auto"
                        )
                        CapStatusRow(
                            "Shutter Range",
                            photo.exposureTimeRangeNs.status,
                            photo.exposureTimeRangeNs.value?.let {
                                "${ExposureController.formatShutterSpeed(it.min)} – ${ExposureController.formatShutterSpeed(it.max)}"
                            } ?: "Auto"
                        )
                        CapStatusRow(
                            "Zoom Range",
                            lens.zoomRatioRange.status,
                            "${String.format("%.1f", lens.zoomRatioRange.value.min)}x – ${String.format("%.1f", lens.zoomRatioRange.value.max)}x"
                        )
                        CapStatusRow("Optical Stab (OIS)", stab.hasOis.status, if (stab.hasOis.value) "Available" else "Unavailable")
                        CapStatusRow("Electronic Stab (EIS)", stab.hasEis.status, if (stab.hasEis.value) "Available" else "Unavailable")
                    }
                }

                if (videoCaps != null) {
                    SettingsCard(title = "VIDEO & AUDIO ENGINE") {
                        KeyValRow(
                            "Resolutions",
                            videoCaps.formats.joinToString(", ") { "${it.tier.label}(${it.supportedFps.max()}fps)" }
                        )
                        KeyValRow("Encoders", videoCaps.supportedCodecs.joinToString(", ") { it.label })
                        KeyValRow("10-bit HDR10", if (videoCaps.supportsHdrVideo) "Supported" else "Unavailable")
                        KeyValRow("Audio Inputs", videoCaps.audioInputLabels.joinToString(", "))
                        KeyValRow(
                            "Audio Format",
                            "AAC ${videoCaps.preferredSampleRateHz / 1000}kHz ${if (videoCaps.supportsStereoAudio) "Stereo" else "Mono"}"
                        )
                    }
                }

                if (activeSessionPlan != null) {
                    SettingsCard(title = "ACTIVE STREAM PLAN") {
                        KeyValRow("Combination", activeSessionPlan.combinationId)
                        KeyValRow("Preview", "${activeSessionPlan.previewSize.width}×${activeSessionPlan.previewSize.height}")
                        KeyValRow("Still JPEG", "${activeSessionPlan.jpegSize.width}×${activeSessionPlan.jpegSize.height}")
                        activeSessionPlan.rawSize?.let { KeyValRow("RAW DNG", "${it.width}×${it.height}") }
                        activeSessionPlan.yuvSize?.let { KeyValRow("YUV Analysis", "${it.width}×${it.height}") }
                    }
                }

                // 6. Export Hardware Matrix JSON & Replay Onboarding
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = {
                            val json = onExportJson()
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "application/json"
                                putExtra(Intent.EXTRA_SUBJECT, "Vijay's View Device Capability Matrix")
                                putExtra(Intent.EXTRA_TEXT, json)
                            }
                            runCatching {
                                context.startActivity(Intent.createChooser(sendIntent, "Share Capability JSON"))
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AmberAccent, contentColor = CameraBlack),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("settings_share_json_button")
                    ) {
                        Icon(Icons.Outlined.Share, null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.size(6.dp))
                        Text("Share JSON", fontWeight = FontWeight.Medium)
                    }

                    OutlinedButton(
                        onClick = {
                            val json = onExportJson()
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("VijaysViewCapabilityMatrix", json))
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("settings_copy_json_button")
                    ) {
                        Icon(Icons.Outlined.Speed, null, tint = InkPrimary, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.size(6.dp))
                        Text("Copy JSON", color = InkPrimary)
                    }
                }

                OutlinedButton(
                    onClick = onReplayOnboarding,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("settings_replay_onboarding_button")
                ) {
                    Text("View Welcome & Privacy Guide", color = InkSecondary)
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(SurfaceCard)
            .border(0.75.dp, GlassHairline, RoundedCornerShape(14.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            color = AmberAccent
        )
        content()
    }
}

@Composable
private fun ToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTagName: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = InkPrimary)
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = CameraBlack,
                checkedTrackColor = AmberAccent,
                uncheckedTrackColor = SurfaceElevated
            ),
            modifier = Modifier.testTag(testTagName)
        )
    }
}

@Composable
private fun KeyValRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = InkSecondary)
        Text(value, style = MaterialTheme.typography.labelLarge, color = InkPrimary)
    }
}

@Composable
private fun CapStatusRow(label: String, status: CapabilityStatus, detail: String) {
    val statusColor: Color = when (status) {
        CapabilityStatus.VERIFIED -> StatusVerifiedColor
        CapabilityStatus.REPORTED -> StatusReportedColor
        CapabilityStatus.UNVERIFIED -> StatusUnverifiedColor
        CapabilityStatus.UNAVAILABLE -> StatusUnavailableColor
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = InkSecondary, modifier = Modifier.weight(1f))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(detail, style = MaterialTheme.typography.labelMedium, color = InkPrimary)
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(statusColor.copy(alpha = 0.16f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = status.name,
                    style = MaterialTheme.typography.labelSmall,
                    color = statusColor
                )
            }
        }
    }
}
