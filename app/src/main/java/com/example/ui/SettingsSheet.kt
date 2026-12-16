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
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.GridOn
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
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
import kotlin.math.roundToInt

@Composable
fun SettingsSheet(
    matrix: DeviceCapabilityMatrix?,
    activeProfile: CameraHardwareProfile?,
    activeSessionPlan: ResolvedSessionPlan?,
    gridMode: GridOverlayMode,
    showTelemetryHud: Boolean,
    showHistogram: Boolean = true,
    showFocusPeaking: Boolean = false,
    showHorizonLevel: Boolean = false,
    onSelectCamera: (String) -> Unit,
    onCycleGridMode: () -> Unit,
    onToggleTelemetryHud: () -> Unit,
    onToggleHistogram: () -> Unit = {},
    onToggleFocusPeaking: () -> Unit = {},
    onToggleHorizonLevel: () -> Unit = {},
    onExportJson: () -> String,
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)
    val context = LocalContext.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CameraBlack)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("settings_sheet"),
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
                    modifier = Modifier.padding(start = 8.dp)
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

            HorizontalDivider(color = GlassHairline, thickness = 0.75.dp)

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Viewfinder Preferences
                SectionCard(title = "VIEWFINDER") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clickable(role = Role.Button, onClick = onCycleGridMode)
                            .testTag("settings_grid_row"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.GridOn,
                                contentDescription = null,
                                tint = InkSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Composition Grid",
                                style = MaterialTheme.typography.bodyMedium,
                                color = InkPrimary
                            )
                        }
                        Text(
                            text = gridMode.label,
                            style = MaterialTheme.typography.titleSmall,
                            color = if (gridMode != GridOverlayMode.OFF) AmberAccent else InkMuted
                        )
                    }

                    HorizontalDivider(color = GlassHairline, thickness = 0.5.dp)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Speed,
                                contentDescription = null,
                                tint = InkSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Live Telemetry HUD",
                                style = MaterialTheme.typography.bodyMedium,
                                color = InkPrimary
                            )
                        }
                        Switch(
                            checked = showTelemetryHud,
                            onCheckedChange = { onToggleTelemetryHud() },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = CameraBlack,
                                checkedTrackColor = AmberAccent,
                                uncheckedThumbColor = InkSecondary,
                                uncheckedTrackColor = SurfaceCard
                            ),
                            modifier = Modifier.testTag("settings_hud_switch")
                        )
                    }

                    HorizontalDivider(color = GlassHairline, thickness = 0.5.dp)

                    TogglePreferenceRow(
                        label = "Live RGB Histogram",
                        checked = showHistogram,
                        onToggle = onToggleHistogram,
                        testTagName = "settings_histogram_switch"
                    )

                    HorizontalDivider(color = GlassHairline, thickness = 0.5.dp)

                    TogglePreferenceRow(
                        label = "Focus Peaking (Edge Contrast)",
                        checked = showFocusPeaking,
                        onToggle = onToggleFocusPeaking,
                        testTagName = "settings_peaking_switch"
                    )

                    HorizontalDivider(color = GlassHairline, thickness = 0.5.dp)

                    TogglePreferenceRow(
                        label = "Horizon Pitch & Roll Level",
                        checked = showHorizonLevel,
                        onToggle = onToggleHorizonLevel,
                        testTagName = "settings_level_switch"
                    )
                }

                // Device Identity & Calibration Summary
                if (matrix != null) {
                    val id = matrix.deviceIdentity
                    val cal = matrix.calibrationSummary
                    SectionCard(title = "DEVICE IDENTITY & CALIBRATION") {
                        KeyValueLine("Device", id.displayTitle)
                        KeyValueLine("Codename / Product", "${id.codename} · ${id.product}")
                        if (id.socModel != null) {
                            KeyValueLine("SoC", id.socModel)
                        }
                        KeyValueLine("Android", "${id.androidVersion} (API ${id.apiLevel})")
                        KeyValueLine("Enumerated Cameras", id.cameraIds.joinToString(", ").ifEmpty { "None" })
                        KeyValueLine(
                            "Calibration Confidence",
                            "${(cal.confidenceScore * 100f).roundToInt()}% (${cal.verifiedCount} verified · ${cal.reportedCount} reported)"
                        )
                    }

                    // Camera Sensor Selector
                    if (matrix.cameras.isNotEmpty()) {
                        SectionCard(title = "DETECTED CAMERA SENSORS") {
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
                                            .defaultMinSize(minWidth = 64.dp, minHeight = 48.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (selected) AmberGlow else SurfaceElevated)
                                            .border(
                                                0.75.dp,
                                                if (selected) AmberAccent else GlassHairline,
                                                RoundedCornerShape(10.dp)
                                            )
                                            .clickable(role = Role.Button) { onSelectCamera(cam.cameraId) }
                                            .padding(horizontal = 12.dp, vertical = 8.dp)
                                            .testTag("settings_camera_${cam.cameraId}"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Text(
                                                text = "ID ${cam.cameraId} · ${cam.lensProfile.lensFacingName}",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                                                color = if (selected) AmberAccent else InkPrimary
                                            )
                                            Text(
                                                text = cam.hardwareLevelName,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = InkMuted
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Active Camera Capability Matrix
                    if (activeProfile != null) {
                        val photo = activeProfile.photoCapabilities
                        val lens = activeProfile.lensProfile
                        val stab = activeProfile.stabilizationCapabilities

                        SectionCard(title = "CAMERA ${activeProfile.cameraId} CAPABILITY MATRIX") {
                            KeyValueLine("Hardware Level", activeProfile.hardwareLevelName)
                            KeyValueLine("Optics", activeProfile.primaryFocalLengthLabel)
                            lens.activeArraySize?.let {
                                KeyValueLine("Active Sensor Array", "${it.width} × ${it.height}")
                            }
                            photo.isoRange.value?.let {
                                KeyValueLine("ISO Range", "${it.min} – ${it.max}")
                            }
                            photo.exposureTimeRangeNs.value?.let {
                                KeyValueLine(
                                    "Shutter Range",
                                    "${ExposureController.formatShutterSpeed(it.min)} – ${ExposureController.formatShutterSpeed(it.max)}"
                                )
                            }
                            if (activeSessionPlan != null) {
                                KeyValueLine("Active Session", activeSessionPlan.note)
                            }

                            Spacer(modifier = Modifier.height(4.dp))
                            HorizontalDivider(color = GlassHairline, thickness = 0.5.dp)
                            Spacer(modifier = Modifier.height(4.dp))

                            CapabilityRow("Manual Sensor", photo.manualSensor.status)
                            CapabilityRow("AE Mode OFF", photo.aeModeOff.status)
                            CapabilityRow("RAW_SENSOR (DNG)", photo.rawCapture.status)
                            CapabilityRow("Manual Focus", photo.manualFocus.status)
                            CapabilityRow("Optical Stabilization (OIS)", stab.hasOis.status)
                            CapabilityRow("Video Stabilization (EIS)", stab.hasEis.status)
                            CapabilityRow("Flash / Torch", photo.flashAvailable.status)
                            CapabilityRow("AE / AWB Locks", if (photo.aeLockAvailable.value || photo.awbLockAvailable.value) photo.aeLockAvailable.status else CapabilityStatus.UNAVAILABLE)
                            CapabilityRow("Logical Multi-Camera", lens.isLogicalMultiCamera.status)
                            CapabilityRow("HEIC Output", photo.heicSupported.status)

                            if (activeProfile.processingCapabilities.supportedExtensions.value.isNotEmpty()) {
                                KeyValueLine(
                                    "Camera2 Extensions",
                                    activeProfile.processingCapabilities.supportedExtensions.value.joinToString(", ")
                                )
                            }
                        }

                        // Stream Combination Validation
                        SectionCard(title = "STREAM COMBINATIONS") {
                            activeProfile.streamCapabilities.combinations.forEach { combo ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = combo.description,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = InkPrimary,
                                            modifier = Modifier.weight(1f)
                                        )
                                        StatusBadge(combo.status)
                                    }
                                    Text(
                                        text = combo.reason,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = InkMuted
                                    )
                                }
                            }
                        }
                    }

                    // Export JSON Capability Report
                    Button(
                        onClick = {
                            val json = onExportJson()
                            copyAndShareCapabilityReport(context, json)
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AmberAccent,
                            contentColor = CameraBlack
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 52.dp)
                            .testTag("export_json_report_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Share,
                            contentDescription = stringResource(R.string.cd_export_json),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.size(8.dp))
                        Text(
                            text = "Export Capability Matrix JSON",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionCard(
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
private fun TogglePreferenceRow(
    label: String,
    checked: Boolean,
    onToggle: () -> Unit,
    testTagName: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = InkPrimary
        )
        Switch(
            checked = checked,
            onCheckedChange = { onToggle() },
            colors = SwitchDefaults.colors(
                checkedThumbColor = CameraBlack,
                checkedTrackColor = AmberAccent,
                uncheckedThumbColor = InkSecondary,
                uncheckedTrackColor = SurfaceCard
            ),
            modifier = Modifier.testTag(testTagName)
        )
    }
}

@Composable
private fun KeyValueLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = InkMuted,
            modifier = Modifier.padding(end = 12.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = InkPrimary
        )
    }
}

@Composable
private fun CapabilityRow(label: String, status: CapabilityStatus) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = InkPrimary
        )
        StatusBadge(status)
    }
}

@Composable
private fun StatusBadge(status: CapabilityStatus) {
    val tint: Color = when (status) {
        CapabilityStatus.VERIFIED -> StatusVerifiedColor
        CapabilityStatus.REPORTED -> StatusReportedColor
        CapabilityStatus.UNVERIFIED -> StatusUnverifiedColor
        CapabilityStatus.UNAVAILABLE -> StatusUnavailableColor
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(tint.copy(alpha = 0.14f))
            .border(0.5.dp, tint.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = status.name,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = tint
        )
    }
}

private fun copyAndShareCapabilityReport(context: Context, json: String) {
    runCatching {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("Vijay's View Capability Matrix", json))
    }
    val shareIntent = Intent(Intent.ACTION_SEND).apply {
        type = "application/json"
        putExtra(Intent.EXTRA_SUBJECT, "Vijay's View — Device Capability Matrix")
        putExtra(Intent.EXTRA_TEXT, json)
    }
    runCatching {
        context.startActivity(Intent.createChooser(shareIntent, "Export Capability Matrix JSON"))
    }
}
