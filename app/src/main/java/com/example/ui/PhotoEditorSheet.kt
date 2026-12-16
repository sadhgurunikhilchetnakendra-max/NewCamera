package com.example.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.processing.FilmGradeStyle
import com.example.processing.PostProcessRecipe
import com.example.processing.RawDevelopmentSidecar
import com.example.processing.RawProcessingEngine
import com.example.ui.theme.AmberAccent
import com.example.ui.theme.AmberGlow
import com.example.ui.theme.CameraBlack
import com.example.ui.theme.GlassHairline
import com.example.ui.theme.GlassPanel
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceElevated
import com.example.util.CapturedMediaItem
import kotlinx.coroutines.delay
import java.util.Locale

private enum class EditorParam(val label: String, val min: Float, val max: Float) {
    EXPOSURE("Exposure", -2.0f, 2.0f),
    TEMP("Temp", -1.0f, 1.0f),
    TINT("Tint", -1.0f, 1.0f),
    CONTRAST("Contrast", -1.0f, 1.0f),
    HIGHLIGHTS("Highlights", -1.0f, 1.0f),
    SHADOWS("Shadows", -1.0f, 1.0f),
    WHITES("Whites", -1.0f, 1.0f),
    BLACKS("Blacks", -1.0f, 1.0f),
    SATURATION("Saturation", -1.0f, 1.0f),
    VIBRANCE("Vibrance", -1.0f, 1.0f),
    SHARPNESS("Sharpness", 0.0f, 1.0f),
    NR("Denoise", 0.0f, 1.0f),
    VIGNETTE("Vignette", -1.0f, 1.0f),
    GRAIN("Grain", 0.0f, 1.0f)
}

@Composable
fun PhotoEditorSheet(
    item: CapturedMediaItem,
    sidecar: RawDevelopmentSidecar?,
    rawProcessingEngine: RawProcessingEngine,
    isSaving: Boolean,
    onUpdateRecipe: (PostProcessRecipe) -> Unit,
    onExportCopy: (applyDocumentScan: Boolean) -> Unit,
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)

    val recipe = sidecar?.recipe ?: PostProcessRecipe()
    var activeParam by remember { mutableStateOf(EditorParam.EXPOSURE) }
    var baseBitmap by remember(item.uri) { mutableStateOf<Bitmap?>(null) }
    var renderedBitmap by remember(item.uri) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(item.uri) {
        val decoded = rawProcessingEngine.decodePreviewBitmap(item.uri, maxDimension = 960)
        baseBitmap = decoded
        renderedBitmap = decoded
    }

    LaunchedEffect(baseBitmap, recipe) {
        val src = baseBitmap ?: return@LaunchedEffect
        delay(60L)
        val processed = rawProcessingEngine.renderPreview(src, recipe)
        val previous = renderedBitmap
        renderedBitmap = processed
        if (previous != null && previous !== src && !previous.isRecycled) {
            previous.recycle()
        }
    }

    DisposableEffect(item.uri) {
        onDispose {
            val r = renderedBitmap
            val b = baseBitmap
            if (r != null && r !== b && !r.isRecycled) r.recycle()
            if (b != null && !b.isRecycled) b.recycle()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CameraBlack)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("photo_editor_sheet")
    ) {
        // Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onClose,
                modifier = Modifier.testTag("editor_close_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = "Close editor",
                    tint = InkPrimary,
                    modifier = Modifier.size(22.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (item.isRawDng) "RAW Develop (Non-Destructive)" else "Develop Copy",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    color = InkPrimary
                )
                val meta = listOfNotNull(
                    sidecar?.sourceIso?.let { "ISO $it" },
                    sidecar?.sourceAperture?.let { String.format(Locale.US, "f/%.1f", it) },
                    sidecar?.sourceFocalLengthMm?.let { String.format(Locale.US, "%.1fmm", it) }
                ).joinToString(" · ")
                Text(
                    text = meta.ifEmpty { "Original preserved in Pictures/VijaysView" },
                    style = MaterialTheme.typography.labelSmall,
                    color = InkMuted
                )
            }

            IconButton(
                onClick = { onUpdateRecipe(PostProcessRecipe(opticalCorrection = recipe.opticalCorrection)) },
                modifier = Modifier.testTag("editor_reset_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.RestartAlt,
                    contentDescription = "Reset adjustments",
                    tint = InkSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }

            IconButton(
                onClick = { if (!isSaving) onExportCopy(true) },
                modifier = Modifier.testTag("editor_doc_scan_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.DocumentScanner,
                    contentDescription = "Document auto-crop and enhance",
                    tint = InkPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }

            IconButton(
                onClick = { if (!isSaving) onExportCopy(false) },
                modifier = Modifier.testTag("editor_save_copy_button")
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        color = AmberAccent,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.SaveAlt,
                        contentDescription = "Save non-destructive copy",
                        tint = AmberAccent,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }

        HorizontalDivider(color = GlassHairline, thickness = 0.5.dp)

        // Live Non-Destructive Preview
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(12.dp),
            contentAlignment = Alignment.Center
        ) {
            val bmp = renderedBitmap
            if (bmp != null && !bmp.isRecycled) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Non-destructive edit preview",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(10.dp))
                )
            } else {
                CircularProgressIndicator(color = AmberAccent, strokeWidth = 2.dp)
            }
        }

        // Bottom Adjustment Deck
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(SurfaceCard)
                .border(0.75.dp, GlassHairline)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Film Grade Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilmGradeStyle.entries.forEach { grade ->
                    val selected = recipe.filmGrade == grade
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .clickable(role = Role.Button) {
                                onUpdateRecipe(recipe.copy(filmGrade = grade))
                            }
                            .testTag("editor_grade_${grade.name.lowercase()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (selected) AmberGlow else SurfaceElevated)
                                .border(0.75.dp, if (selected) AmberAccent else GlassHairline, RoundedCornerShape(16.dp))
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = grade.label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                                color = if (selected) AmberAccent else InkPrimary
                            )
                        }
                    }
                }
            }

            // Active Parameter Slider
            val currentVal = valueForParam(recipe, activeParam)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = activeParam.label.uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    color = AmberAccent
                )
                Text(
                    text = String.format(Locale.US, "%+.2f", currentVal),
                    style = MaterialTheme.typography.labelMedium,
                    color = InkPrimary
                )
            }

            Slider(
                value = currentVal.coerceIn(activeParam.min, activeParam.max),
                onValueChange = { v -> onUpdateRecipe(updateRecipeParam(recipe, activeParam, v)) },
                valueRange = activeParam.min..activeParam.max,
                colors = SliderDefaults.colors(
                    thumbColor = AmberAccent,
                    activeTrackColor = AmberAccent,
                    inactiveTrackColor = GlassHairline
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("editor_active_slider")
            )

            // Parameter Selector Strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                EditorParam.entries.forEach { param ->
                    val isSelected = activeParam == param
                    val isModified = kotlin.math.abs(valueForParam(recipe, param)) > 0.01f
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 56.dp, minHeight = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSelected) AmberGlow else GlassPanel)
                            .border(0.75.dp, if (isSelected) AmberAccent else GlassHairline, RoundedCornerShape(10.dp))
                            .clickable(role = Role.Tab) { activeParam = param }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                            .testTag("editor_param_${param.name.lowercase()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = param.label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (isSelected || isModified) FontWeight.Medium else FontWeight.Normal,
                            color = if (isSelected || isModified) AmberAccent else InkSecondary
                        )
                    }
                }
            }
        }
    }
}

private fun valueForParam(recipe: PostProcessRecipe, param: EditorParam): Float = when (param) {
    EditorParam.EXPOSURE -> recipe.exposureEv
    EditorParam.TEMP -> recipe.temperature
    EditorParam.TINT -> recipe.tint
    EditorParam.CONTRAST -> recipe.contrast
    EditorParam.HIGHLIGHTS -> recipe.highlights
    EditorParam.SHADOWS -> recipe.shadows
    EditorParam.WHITES -> recipe.whites
    EditorParam.BLACKS -> recipe.blacks
    EditorParam.SATURATION -> recipe.saturation
    EditorParam.VIBRANCE -> recipe.vibrance
    EditorParam.SHARPNESS -> recipe.sharpness
    EditorParam.NR -> recipe.noiseReduction
    EditorParam.VIGNETTE -> recipe.vignette
    EditorParam.GRAIN -> recipe.filmGrain
}

private fun updateRecipeParam(recipe: PostProcessRecipe, param: EditorParam, v: Float): PostProcessRecipe = when (param) {
    EditorParam.EXPOSURE -> recipe.copy(exposureEv = v)
    EditorParam.TEMP -> recipe.copy(temperature = v)
    EditorParam.TINT -> recipe.copy(tint = v)
    EditorParam.CONTRAST -> recipe.copy(contrast = v)
    EditorParam.HIGHLIGHTS -> recipe.copy(highlights = v)
    EditorParam.SHADOWS -> recipe.copy(shadows = v)
    EditorParam.WHITES -> recipe.copy(whites = v)
    EditorParam.BLACKS -> recipe.copy(blacks = v)
    EditorParam.SATURATION -> recipe.copy(saturation = v)
    EditorParam.VIBRANCE -> recipe.copy(vibrance = v)
    EditorParam.SHARPNESS -> recipe.copy(sharpness = v)
    EditorParam.NR -> recipe.copy(noiseReduction = v)
    EditorParam.VIGNETTE -> recipe.copy(vignette = v)
    EditorParam.GRAIN -> recipe.copy(filmGrain = v)
}
