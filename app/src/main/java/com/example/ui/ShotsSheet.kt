package com.example.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.BlurOn
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.CameraRoll
import androidx.compose.material.icons.outlined.Celebration
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DirectionsRun
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.FilterHdr
import androidx.compose.material.icons.outlined.FlutterDash
import androidx.compose.material.icons.outlined.Grain
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.NightsStay
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PeopleOutline
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Pets
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Timelapse
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.outlined.Water
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material.icons.outlined.WbTwilight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.camera.ShotCategory
import com.example.camera.ShotCompatibilityAssessment
import com.example.camera.ShotCompatibilityLevel
import com.example.camera.ShotIconKey
import com.example.processing.SpotColorHue
import com.example.camera.ShotModifier
import com.example.camera.ShotPresetEngine
import com.example.camera.ShotPresetSpec
import com.example.hardware.CameraHardwareProfile
import com.example.ui.theme.AmberAccent
import com.example.ui.theme.AmberGlow
import com.example.ui.theme.CameraBlack
import com.example.ui.theme.GlassHairline
import com.example.ui.theme.GlassPanel
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.StatusUnverifiedColor
import com.example.ui.theme.StatusVerifiedColor
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.VijaysViewMotion

@Composable
fun ShotsSheet(
    profile: CameraHardwareProfile?,
    selectedShotId: String?,
    onSelectShot: (ShotPresetSpec) -> Unit,
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)

    var selectedCategory by remember { mutableStateOf<ShotCategory?>(null) }
    var searchQuery by remember { mutableStateOf("") }

    val assessments = remember(profile) {
        ShotPresetEngine.allPresets.map { preset ->
            ShotPresetEngine.assessCompatibility(preset, profile)
        }
    }

    val filtered = remember(assessments, selectedCategory, searchQuery) {
        val q = searchQuery.trim().lowercase()
        assessments.filter { item ->
            val catMatch = selectedCategory == null || item.preset.category == selectedCategory
            val queryMatch = q.isEmpty() ||
                item.preset.name.lowercase().contains(q) ||
                item.preset.category.label.lowercase().contains(q) ||
                item.preset.description.lowercase().contains(q) ||
                item.preset.oneLineTip.lowercase().contains(q)
            catMatch && queryMatch
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CameraBlack)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("shots_sheet")
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.padding(start = 6.dp)) {
                Text(
                    text = "Photography Shots",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Medium,
                    color = InkPrimary
                )
                Text(
                    text = "${ShotPresetEngine.allPresets.size} hardware-adapted presets",
                    style = MaterialTheme.typography.labelSmall,
                    color = InkMuted
                )
            }
            IconButton(
                onClick = onClose,
                modifier = Modifier.testTag("shots_sheet_close")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = stringResource(R.string.cd_close),
                    tint = InkPrimary,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        // Search Bar
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = {
                Text(
                    text = "Search 31 shots (portrait, milky way, scan…)",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkMuted
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Outlined.Search,
                    contentDescription = null,
                    tint = InkSecondary,
                    modifier = Modifier.size(18.dp)
                )
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Clear search",
                            tint = InkMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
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
                .padding(horizontal = 14.dp, vertical = 6.dp)
                .testTag("shots_search_input")
        )

        // Category Tabs
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CategoryChip(
                label = "All (${ShotPresetEngine.allPresets.size})",
                selected = selectedCategory == null,
                onClick = { selectedCategory = null },
                testTagName = "shots_cat_all"
            )
            ShotCategory.entries.forEach { cat ->
                CategoryChip(
                    label = cat.label,
                    selected = selectedCategory == cat,
                    onClick = { selectedCategory = cat },
                    testTagName = "shots_cat_${cat.name.lowercase()}"
                )
            }
        }

        HorizontalDivider(color = GlassHairline, thickness = 0.5.dp, modifier = Modifier.padding(top = 4.dp))

        // 2-Column Shot Grid
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            contentPadding = PaddingValues(14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .weight(1f)
                .testTag("shots_grid")
        ) {
            items(filtered, key = { it.preset.id }) { assessment ->
                ShotPresetCard(
                    assessment = assessment,
                    isSelected = assessment.preset.id == selectedShotId,
                    onClick = { onSelectShot(assessment.preset) }
                )
            }
        }
    }
}

@Composable
private fun CategoryChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTagName: String
) {
    Box(
        modifier = Modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clickable(role = Role.Tab, onClick = onClick)
            .testTag(testTagName),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(18.dp))
                .background(if (selected) AmberGlow else SurfaceElevated)
                .border(0.75.dp, if (selected) AmberAccent else GlassHairline, RoundedCornerShape(18.dp))
                .padding(horizontal = 12.dp, vertical = 7.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                color = if (selected) AmberAccent else InkPrimary
            )
        }
    }
}

@Composable
private fun ShotPresetCard(
    assessment: ShotCompatibilityAssessment,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val preset = assessment.preset
    val compatColor = when (assessment.level) {
        ShotCompatibilityLevel.OPTIMAL -> StatusVerifiedColor
        ShotCompatibilityLevel.ADAPTED -> StatusUnverifiedColor
        ShotCompatibilityLevel.LIMITED -> InkMuted
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 114.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (isSelected) AmberGlow else SurfaceCard)
            .border(
                width = if (isSelected) 1.dp else 0.75.dp,
                color = if (isSelected) AmberAccent else GlassHairline,
                shape = RoundedCornerShape(14.dp)
            )
            .clickable(role = Role.Button, onClick = onClick)
            .padding(12.dp)
            .semantics { contentDescription = "${preset.name}, ${assessment.level.label}, ${preset.oneLineTip}" }
            .testTag("shot_card_${preset.id}"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = shotIconFor(preset.iconKey),
                contentDescription = null,
                tint = if (isSelected) AmberAccent else InkPrimary,
                modifier = Modifier.size(21.dp)
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(compatColor)
                )
                Text(
                    text = assessment.level.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = compatColor
                )
            }
        }

        Text(
            text = preset.name,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Medium,
            color = if (isSelected) AmberAccent else InkPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Text(
            text = preset.oneLineTip,
            style = MaterialTheme.typography.labelSmall,
            color = InkSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Shown on CameraScreen ONLY after a shot is selected.
 * Renders the active shot badge + one-line tip + all 8 Modifier toggle chips with strict conflict states.
 */
@Composable
fun ShotModifiersBar(
    activeShot: ShotPresetSpec?,
    activeModifiers: Set<ShotModifier>,
    disabledModifiers: Map<ShotModifier, String>,
    timelapseRunning: Boolean,
    timelapseFrameCount: Int,
    onToggleModifier: (ShotModifier) -> Unit,
    onChangeShot: () -> Unit,
    onClearShot: () -> Unit,
    selectedSpotColorHue: SpotColorHue = SpotColorHue.RED,
    onSelectSpotColorHue: (SpotColorHue) -> Unit = {},
    lightenStackRunning: Boolean = false,
    lightenStackFrameCount: Int = 0,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = activeShot != null,
        enter = fadeIn(VijaysViewMotion.standardTween()),
        exit = fadeOut(VijaysViewMotion.fastTween()),
        modifier = modifier
    ) {
        val shot = activeShot ?: return@AnimatedVisibility
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(GlassPanel)
                .border(0.75.dp, GlassHairline, RoundedCornerShape(16.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp)
                .testTag("shot_modifiers_bar"),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Active Shot Header & One-Line Tip
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .clickable(role = Role.Button, onClick = onChangeShot)
                        .testTag("active_shot_change_button"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = shotIconFor(shot.iconKey),
                        contentDescription = null,
                        tint = AmberAccent,
                        modifier = Modifier.size(19.dp)
                    )
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = shot.name.uppercase(),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium,
                                color = AmberAccent
                            )
                            if (shot.isTimelapse) {
                                Text(
                                    text = if (timelapseRunning) "REC · $timelapseFrameCount frames" else "${shot.timelapseIntervalSec}s int",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (timelapseRunning) AmberAccent else InkMuted
                                )
                            }
                            if (shot.isLightenStack) {
                                Text(
                                    text = if (lightenStackRunning) "STACK · $lightenStackFrameCount frames" else "LIGHTEN",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (lightenStackRunning) AmberAccent else InkMuted,
                                    modifier = Modifier.testTag("lighten_stack_status_badge")
                                )
                            }
                        }
                        Text(
                            text = shot.oneLineTip,
                            style = MaterialTheme.typography.labelSmall,
                            color = InkSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(
                    onClick = onClearShot,
                    modifier = Modifier.testTag("active_shot_clear_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Clear shot preset",
                        tint = InkMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Interactive Target-Hue Selector Chips for Spot Color preset
            if (shot.supportsSpotColorHue) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .testTag("spot_color_hue_selector_row"),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "HUE",
                        style = MaterialTheme.typography.labelSmall,
                        color = InkMuted
                    )
                    SpotColorHue.selectableHues.forEach { hue ->
                        val isSelected = selectedSpotColorHue == hue
                        val swatchColor = when (hue) {
                            SpotColorHue.RED -> Color(0xFFE53935)
                            SpotColorHue.YELLOW -> Color(0xFFFDD835)
                            SpotColorHue.BLUE -> Color(0xFF1E88E5)
                            SpotColorHue.GREEN -> Color(0xFF43A047)
                            SpotColorHue.NONE -> InkMuted
                        }
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .clickable(role = Role.RadioButton) { onSelectSpotColorHue(hue) }
                                .semantics { contentDescription = "Spot color target hue ${hue.label}" }
                                .testTag("spot_color_chip_${hue.name.lowercase()}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(if (isSelected) AmberGlow else SurfaceElevated.copy(alpha = 0.78f))
                                    .border(
                                        width = 0.75.dp,
                                        color = if (isSelected) AmberAccent else GlassHairline,
                                        shape = RoundedCornerShape(18.dp)
                                    )
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(swatchColor)
                                )
                                Text(
                                    text = hue.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal,
                                    color = if (isSelected) AmberAccent else InkPrimary
                                )
                            }
                        }
                    }
                }
            }

            // All 8 Modifier Toggle Chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ShotModifier.entries.forEach { mod ->
                    val isSelected = mod in activeModifiers
                    val disabledReason = disabledModifiers[mod]
                    val isDisabled = disabledReason != null

                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .alpha(if (isDisabled) 0.42f else 1f)
                            .clickable(role = Role.Checkbox) { onToggleModifier(mod) }
                            .semantics {
                                contentDescription = if (isDisabled) "${mod.label} unavailable: $disabledReason" else mod.label
                            }
                            .testTag("modifier_chip_${mod.name.lowercase()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(18.dp))
                                .background(
                                    when {
                                        isSelected -> AmberGlow
                                        else -> SurfaceElevated.copy(alpha = 0.78f)
                                    }
                                )
                                .border(
                                    width = 0.75.dp,
                                    color = when {
                                        isSelected -> AmberAccent
                                        else -> GlassHairline
                                    },
                                    shape = RoundedCornerShape(18.dp)
                                )
                                .padding(horizontal = 11.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = mod.label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal,
                                color = if (isSelected) AmberAccent else InkPrimary
                            )
                        }
                    }
                }
            }
        }
    }
}

fun shotIconFor(key: ShotIconKey): ImageVector = when (key) {
    ShotIconKey.PORTRAIT -> Icons.Outlined.PersonOutline
    ShotIconKey.WEDDING -> Icons.Outlined.FavoriteBorder
    ShotIconKey.EDITORIAL -> Icons.Outlined.AutoAwesome
    ShotIconKey.GROUP_SELFIE -> Icons.Outlined.Groups
    ShotIconKey.SILHOUETTE -> Icons.Outlined.WbTwilight
    ShotIconKey.STREET -> Icons.Outlined.DirectionsRun
    ShotIconKey.BIRD -> Icons.Outlined.FlutterDash
    ShotIconKey.WILDLIFE -> Icons.Outlined.FilterHdr
    ShotIconKey.PETS -> Icons.Outlined.Pets
    ShotIconKey.SPORTS -> Icons.Outlined.Speed
    ShotIconKey.MACRO -> Icons.Outlined.BugReport
    ShotIconKey.SPIDERWEB -> Icons.Outlined.Grain
    ShotIconKey.DIGICAM -> Icons.Outlined.Bolt
    ShotIconKey.MOTION_BLUR -> Icons.Outlined.Speed
    ShotIconKey.FILM_ANALOG -> Icons.Outlined.CameraRoll
    ShotIconKey.FLATLAY -> Icons.Outlined.Inventory2
    ShotIconKey.FOOD -> Icons.Outlined.Restaurant
    ShotIconKey.LIGHT_TRAIL -> Icons.Outlined.Bolt
    ShotIconKey.MILKY_WAY -> Icons.Outlined.NightsStay
    ShotIconKey.MOON -> Icons.Outlined.DarkMode
    ShotIconKey.FIREWORKS -> Icons.Outlined.Celebration
    ShotIconKey.CONCERT -> Icons.Outlined.MusicNote
    ShotIconKey.BLUE_HOUR -> Icons.Outlined.NightsStay
    ShotIconKey.SUNSET -> Icons.Outlined.WbTwilight
    ShotIconKey.LANDSCAPE -> Icons.Outlined.FilterHdr
    ShotIconKey.WATER -> Icons.Outlined.Water
    ShotIconKey.ARCHITECTURE -> Icons.Outlined.AccountBalance
    ShotIconKey.RAIN -> Icons.Outlined.WaterDrop
    ShotIconKey.VLOG -> Icons.Outlined.Videocam
    ShotIconKey.DOCUMENT -> Icons.Outlined.DocumentScanner
    ShotIconKey.TIMELAPSE -> Icons.Outlined.Timelapse
    ShotIconKey.STAR_TRAILS -> Icons.Outlined.AutoFixHigh
    ShotIconKey.LIGHT_PAINTING -> Icons.Outlined.Brush
    ShotIconKey.CROWD_GHOSTING -> Icons.Outlined.PeopleOutline
    ShotIconKey.TILT_SHIFT -> Icons.Outlined.BlurOn
    ShotIconKey.SPOT_COLOR -> Icons.Outlined.Palette
}
