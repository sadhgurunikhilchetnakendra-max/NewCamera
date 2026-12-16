package com.example.processing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import com.example.hardware.CameraHardwareProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

// ==================== LAYER A: CAMERA2 / OEM EXTENSIONS ====================

@Serializable
enum class LayerAExtensionPreference(val label: String) {
    NONE("None"),
    HDR("HDR"),
    NIGHT("Night"),
    BOKEH("Bokeh")
}

data class LayerAExtensionStatus(
    val requested: LayerAExtensionPreference,
    val resolvedExtensionName: String?,
    val isSupportedByHardware: Boolean,
    val note: String
)

// ==================== LAYER B: HARDWARE SENSOR PROCESSING ====================

data class SensorProcessingConfig(
    val noiseReductionMode: Int? = null,
    val edgeMode: Int? = null,
    val tonemapMode: Int? = null,
    val enableFaceDetection: Boolean = false,
    val preferOis: Boolean = true
)

// ==================== LAYER C: NON-DESTRUCTIVE COMPUTATIONAL POST-PROCESSING ====================

@Serializable
enum class FilmGradeStyle(val label: String) {
    NONE("Natural"),
    ANALOG_WARM("Analog 35mm"),
    DIGICAM_90S("90s CCD"),
    GOLDEN_HOUR("Golden Hour"),
    EDITORIAL_BW("Editorial B&W"),
    BLUE_HOUR_COOL("Blue Hour")
}

@Serializable
enum class SpotColorHue(
    val label: String,
    val centerHueDeg: Float,
    val halfWidthDeg: Float
) {
    NONE("Off", 0f, 0f),
    RED("Red", 0f, 24f),
    YELLOW("Yellow", 55f, 26f),
    GREEN("Green", 125f, 38f),
    BLUE("Blue", 215f, 38f);

    companion object {
        val selectableHues: List<SpotColorHue> = listOf(RED, YELLOW, BLUE, GREEN)
    }
}

@Serializable
data class OpticalCorrectionMetadata(
    val vignetteCorrectionStrength: Float = 0f,
    val distortionCorrectionApplied: Boolean = false,
    val chromaticAberrationCorrectionApplied: Boolean = false,
    val lensFocalLengthMm: Float? = null,
    val lensAperture: Float? = null
)

@Serializable
data class PostProcessRecipe(
    val exposureEv: Float = 0f,          // -2.0 .. +2.0
    val temperature: Float = 0f,         // -1.0 (cool) .. +1.0 (warm)
    val tint: Float = 0f,                // -1.0 (green) .. +1.0 (magenta)
    val contrast: Float = 0f,            // -1.0 .. +1.0
    val highlights: Float = 0f,          // -1.0 .. +1.0
    val shadows: Float = 0f,             // -1.0 .. +1.0
    val whites: Float = 0f,              // -1.0 .. +1.0
    val blacks: Float = 0f,              // -1.0 .. +1.0
    val saturation: Float = 0f,          // -1.0 .. +1.0
    val vibrance: Float = 0f,            // -1.0 .. +1.0
    val sharpness: Float = 0f,           // 0.0 .. 1.0
    val noiseReduction: Float = 0f,      // 0.0 .. 1.0
    val vignette: Float = 0f,            // -1.0 (darken) .. +1.0 (brighten)
    val filmGrain: Float = 0f,           // 0.0 .. 1.0
    val filmGrade: FilmGradeStyle = FilmGradeStyle.NONE,
    val softBackgroundBokehHint: Boolean = false,
    val tiltShiftBlurStrength: Float = 0f,
    val tiltShiftCenterNorm: Float = 0.5f,
    val tiltShiftBandHalfWidthNorm: Float = 0.16f,
    val spotColorHue: SpotColorHue = SpotColorHue.NONE,
    val opticalCorrection: OpticalCorrectionMetadata = OpticalCorrectionMetadata()
) {
    val isIdentity: Boolean
        get() = exposureEv == 0f &&
            temperature == 0f &&
            tint == 0f &&
            contrast == 0f &&
            highlights == 0f &&
            shadows == 0f &&
            whites == 0f &&
            blacks == 0f &&
            saturation == 0f &&
            vibrance == 0f &&
            sharpness == 0f &&
            noiseReduction == 0f &&
            vignette == 0f &&
            filmGrain == 0f &&
            filmGrade == FilmGradeStyle.NONE &&
            tiltShiftBlurStrength == 0f &&
            spotColorHue == SpotColorHue.NONE
}

enum class MultiFrameBlendMode {
    NOISE_REDUCTION_AVERAGE,
    EXPOSURE_FUSION,
    LIGHTEN_MAX_LUMINANCE
}

data class DocumentScanResult(
    val bitmap: Bitmap,
    val detectedBoundsLeftNorm: Float,
    val detectedBoundsTopNorm: Float,
    val detectedBoundsRightNorm: Float,
    val detectedBoundsBottomNorm: Float,
    val wasCropped: Boolean
)

class CameraProcessingEngine {

    /**
     * Layer A resolution: strictly checks hardware-reported Camera2 Extensions.
     * Never simulates or claims an OEM extension when unsupported.
     */
    fun resolveLayerAExtension(
        preference: LayerAExtensionPreference,
        profile: CameraHardwareProfile?
    ): LayerAExtensionStatus {
        if (preference == LayerAExtensionPreference.NONE || profile == null) {
            return LayerAExtensionStatus(
                requested = preference,
                resolvedExtensionName = null,
                isSupportedByHardware = false,
                note = "Direct Camera2 pipeline active"
            )
        }
        val supported = profile.processingCapabilities.supportedExtensions.value
        val match = supported.firstOrNull { it.equals(preference.name, ignoreCase = true) }
        return if (match != null) {
            LayerAExtensionStatus(
                requested = preference,
                resolvedExtensionName = match,
                isSupportedByHardware = true,
                note = "Hardware Camera2 Extension available: $match"
            )
        } else {
            LayerAExtensionStatus(
                requested = preference,
                resolvedExtensionName = null,
                isSupportedByHardware = false,
                note = "${preference.label} OEM extension unavailable — using Layer B/C pipeline"
            )
        }
    }

    /**
     * Layer C: Non-destructive pure-Kotlin Bitmap + ColorMatrix + Canvas post-processing.
     * Always allocates and returns a new Bitmap; never mutates the caller's source Bitmap.
     */
    suspend fun processNonDestructive(
        source: Bitmap,
        recipe: PostProcessRecipe
    ): Bitmap = withContext(Dispatchers.Default) {
        val working = source.copy(Bitmap.Config.ARGB_8888, true)
        if (recipe.isIdentity) return@withContext working

        // Step 1: ColorMatrix pass (Exposure, White Balance temp/tint, Contrast, Saturation, Film LUT)
        val matrix = buildCompositeColorMatrix(recipe)
        val cmBitmap = Bitmap.createBitmap(working.width, working.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(cmBitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(matrix)
        }
        canvas.drawBitmap(working, 0f, 0f, paint)
        working.recycle()

        // Step 2: Pixel-level tonal, spatial, Tilt-Shift & Spot Color passes
        val needsToneCurve = recipe.highlights != 0f || recipe.shadows != 0f ||
            recipe.whites != 0f || recipe.blacks != 0f || recipe.vibrance != 0f
        val needsSpatial = recipe.noiseReduction > 0.02f || recipe.sharpness > 0.02f
        val needsGrain = recipe.filmGrain > 0.02f
        val needsTiltShift = recipe.tiltShiftBlurStrength > 0.02f
        val needsSpotColor = recipe.spotColorHue != SpotColorHue.NONE

        if (needsToneCurve || needsSpatial || needsGrain || needsTiltShift || needsSpotColor) {
            val w = cmBitmap.width
            val h = cmBitmap.height
            val pixels = IntArray(w * h)
            cmBitmap.getPixels(pixels, 0, w, 0, 0, w, h)

            if (needsToneCurve) {
                applyTonalAndVibrancePass(pixels, recipe)
            }
            if (recipe.noiseReduction > 0.02f) {
                applyEdgePreservingNoiseReduction(pixels, w, h, recipe.noiseReduction)
            }
            if (recipe.sharpness > 0.02f) {
                applyUnsharpMask(pixels, w, h, recipe.sharpness)
            }
            if (needsTiltShift) {
                applyTiltShiftLinearBlur(
                    pixels = pixels,
                    width = w,
                    height = h,
                    strength = recipe.tiltShiftBlurStrength,
                    centerNorm = recipe.tiltShiftCenterNorm,
                    bandHalfWidthNorm = recipe.tiltShiftBandHalfWidthNorm
                )
            }
            if (needsSpotColor) {
                applySpotColorPass(pixels, recipe.spotColorHue)
            }
            if (needsGrain) {
                applyOrganicFilmGrain(pixels, w, h, recipe.filmGrain)
            }
            cmBitmap.setPixels(pixels, 0, w, 0, 0, w, h)
        }

        // Step 3: Vignette radial falloff (or optical vignette compensation)
        val effectiveVignette = (recipe.vignette + recipe.opticalCorrection.vignetteCorrectionStrength).coerceIn(-1f, 1f)
        if (abs(effectiveVignette) > 0.02f) {
            applyVignetteCanvas(cmBitmap, effectiveVignette)
        }

        cmBitmap
    }

    /**
     * Multi-frame computational blending (Layer C) for noise reduction stacking or highlight-weighted exposure fusion.
     */
    suspend fun blendMultiFrame(
        frames: List<Bitmap>,
        mode: MultiFrameBlendMode
    ): Bitmap = withContext(Dispatchers.Default) {
        require(frames.isNotEmpty()) { "At least one frame is required for multi-frame blending" }
        if (frames.size == 1) return@withContext frames.first().copy(Bitmap.Config.ARGB_8888, true)

        val base = frames.first()
        val w = base.width
        val h = base.height
        val count = w * h

        if (mode == MultiFrameBlendMode.LIGHTEN_MAX_LUMINANCE) {
            val accPixels = IntArray(count)
            base.getPixels(accPixels, 0, w, 0, 0, w, h)
            val nextPixels = IntArray(count)
            for (idx in 1 until frames.size) {
                val frame = frames[idx]
                val scaled = if (frame.width == w && frame.height == h) {
                    frame
                } else {
                    Bitmap.createScaledBitmap(frame, w, h, true)
                }
                scaled.getPixels(nextPixels, 0, w, 0, 0, w, h)
                if (scaled !== frame) scaled.recycle()
                blendLightenMaxLuminanceInPlace(accPixels, nextPixels)
            }
            return@withContext Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
                setPixels(accPixels, 0, w, 0, 0, w, h)
            }
        }

        val accR = FloatArray(count)
        val accG = FloatArray(count)
        val accB = FloatArray(count)
        val accWeight = FloatArray(count)

        val framePixels = IntArray(count)
        for (frame in frames) {
            val scaled = if (frame.width == w && frame.height == h) {
                frame
            } else {
                Bitmap.createScaledBitmap(frame, w, h, true)
            }
            scaled.getPixels(framePixels, 0, w, 0, 0, w, h)
            if (scaled !== frame) scaled.recycle()

            for (i in 0 until count) {
                val px = framePixels[i]
                val r = (px shr 16) and 0xFF
                val g = (px shr 8) and 0xFF
                val b = px and 0xFF

                val weight = when (mode) {
                    MultiFrameBlendMode.NOISE_REDUCTION_AVERAGE -> 1f
                    MultiFrameBlendMode.EXPOSURE_FUSION -> {
                        // Well-exposedness Gaussian weight peaking at mid-luminance (0.5)
                        val luma = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
                        val diff = luma - 0.5f
                        kotlin.math.exp(-(diff * diff) / 0.08f).coerceAtLeast(0.05f)
                    }
                    MultiFrameBlendMode.LIGHTEN_MAX_LUMINANCE -> 1f
                }
                accR[i] += r * weight
                accG[i] += g * weight
                accB[i] += b * weight
                accWeight[i] += weight
            }
        }

        val outPixels = IntArray(count)
        for (i in 0 until count) {
            val invW = 1f / accWeight[i].coerceAtLeast(0.0001f)
            val r = (accR[i] * invW).roundToInt().coerceIn(0, 255)
            val g = (accG[i] * invW).roundToInt().coerceIn(0, 255)
            val b = (accB[i] * invW).roundToInt().coerceIn(0, 255)
            outPixels[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }

        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(outPixels, 0, w, 0, 0, w, h)
        }
    }

    /**
     * In-place Lighten (maximum-luminance pixel blending) accumulator for Star Trails and Light Painting.
     * Retains the full RGB triplet from whichever frame has higher perceptual luminance at each pixel,
     * letting bright star arcs and light strokes accumulate without sky background overexposure.
     */
    fun blendLightenMaxLuminanceInPlace(accumulator: IntArray, candidate: IntArray) {
        val len = min(accumulator.size, candidate.size)
        for (i in 0 until len) {
            val a = accumulator[i]
            val c = candidate[i]
            val aLuma = 77 * ((a ushr 16) and 0xFF) + 150 * ((a ushr 8) and 0xFF) + 29 * (a and 0xFF)
            val cLuma = 77 * ((c ushr 16) and 0xFF) + 150 * ((c ushr 8) and 0xFF) + 29 * (c and 0xFF)
            if (cLuma > aLuma) {
                accumulator[i] = c
            }
        }
    }

    /**
     * Document Scan pipeline: Sobel edge detection on downsampled luminance map,
     * bounding region auto-crop, and high-contrast document readability enhancement.
     */
    suspend fun processDocumentScan(source: Bitmap): DocumentScanResult = withContext(Dispatchers.Default) {
        val w = source.width
        val h = source.height

        // Downsample for fast Sobel gradient edge bounding box detection
        val sampleW = 160
        val sampleH = ((h.toFloat() / w.coerceAtLeast(1)) * sampleW).roundToInt().coerceIn(90, 240)
        val thumb = Bitmap.createScaledBitmap(source, sampleW, sampleH, true)
        val thumbPixels = IntArray(sampleW * sampleH)
        thumb.getPixels(thumbPixels, 0, sampleW, 0, 0, sampleW, sampleH)
        thumb.recycle()

        val luma = IntArray(sampleW * sampleH) { idx ->
            val p = thumbPixels[idx]
            ((77 * ((p shr 16) and 0xFF) + 150 * ((p shr 8) and 0xFF) + 29 * (p and 0xFF)) shr 8)
        }

        // Compute Sobel gradient magnitude and row/column edge energy projections
        val rowEnergy = IntArray(sampleH)
        val colEnergy = IntArray(sampleW)
        var maxGrad = 1
        val gradMap = IntArray(sampleW * sampleH)

        for (y in 1 until sampleH - 1) {
            for (x in 1 until sampleW - 1) {
                val gx = -luma[(y - 1) * sampleW + (x - 1)] + luma[(y - 1) * sampleW + (x + 1)] -
                    2 * luma[y * sampleW + (x - 1)] + 2 * luma[y * sampleW + (x + 1)] -
                    luma[(y + 1) * sampleW + (x - 1)] + luma[(y + 1) * sampleW + (x + 1)]

                val gy = -luma[(y - 1) * sampleW + (x - 1)] - 2 * luma[(y - 1) * sampleW + x] -
                    luma[(y - 1) * sampleW + (x + 1)] +
                    luma[(y + 1) * sampleW + (x - 1)] + 2 * luma[(y + 1) * sampleW + x] +
                    luma[(y + 1) * sampleW + (x + 1)]

                val mag = abs(gx) + abs(gy)
                gradMap[y * sampleW + x] = mag
                if (mag > maxGrad) maxGrad = mag
            }
        }

        val edgeThreshold = (maxGrad * 0.22f).roundToInt().coerceAtLeast(48)
        for (y in 2 until sampleH - 2) {
            for (x in 2 until sampleW - 2) {
                if (gradMap[y * sampleW + x] >= edgeThreshold) {
                    rowEnergy[y]++
                    colEnergy[x]++
                }
            }
        }

        val minColHits = (sampleH * 0.08f).roundToInt().coerceAtLeast(4)
        val minRowHits = (sampleW * 0.08f).roundToInt().coerceAtLeast(4)

        val leftIdx = (2 until sampleW / 2).firstOrNull { colEnergy[it] >= minColHits } ?: 0
        val rightIdx = (sampleW - 3 downTo sampleW / 2).firstOrNull { colEnergy[it] >= minColHits } ?: (sampleW - 1)
        val topIdx = (2 until sampleH / 2).firstOrNull { rowEnergy[it] >= minRowHits } ?: 0
        val bottomIdx = (sampleH - 3 downTo sampleH / 2).firstOrNull { rowEnergy[it] >= minRowHits } ?: (sampleH - 1)

        val leftNorm = (leftIdx.toFloat() / sampleW).coerceIn(0f, 0.35f)
        val rightNorm = ((rightIdx + 1).toFloat() / sampleW).coerceIn(0.65f, 1f)
        val topNorm = (topIdx.toFloat() / sampleH).coerceIn(0f, 0.35f)
        val bottomNorm = ((bottomIdx + 1).toFloat() / sampleH).coerceIn(0.65f, 1f)

        val cropX = (leftNorm * w).roundToInt().coerceIn(0, w - 1)
        val cropY = (topNorm * h).roundToInt().coerceIn(0, h - 1)
        val cropW = ((rightNorm - leftNorm) * w).roundToInt().coerceIn(1, w - cropX)
        val cropH = ((bottomNorm - topNorm) * h).roundToInt().coerceIn(1, h - cropY)

        val meaningfulCrop = cropW < (w * 0.94f) || cropH < (h * 0.94f)
        val cropped = if (meaningfulCrop && cropW >= w * 0.35f && cropH >= h * 0.35f) {
            Bitmap.createBitmap(source, cropX, cropY, cropW, cropH)
        } else {
            source.copy(Bitmap.Config.ARGB_8888, true)
        }

        val scanRecipe = PostProcessRecipe(
            exposureEv = 0.22f,
            contrast = 0.42f,
            whites = 0.30f,
            blacks = -0.25f,
            saturation = -0.75f,
            sharpness = 0.45f
        )
        val enhanced = processNonDestructive(cropped, scanRecipe)
        cropped.recycle()

        DocumentScanResult(
            bitmap = enhanced,
            detectedBoundsLeftNorm = leftNorm,
            detectedBoundsTopNorm = topNorm,
            detectedBoundsRightNorm = rightNorm,
            detectedBoundsBottomNorm = bottomNorm,
            wasCropped = meaningfulCrop
        )
    }

    private fun buildCompositeColorMatrix(recipe: PostProcessRecipe): ColorMatrix {
        val result = ColorMatrix()

        // 1. Exposure EV gain (2^ev)
        if (recipe.exposureEv != 0f) {
            val gain = 2.0.pow(recipe.exposureEv.toDouble()).toFloat().coerceIn(0.25f, 4.0f)
            result.postConcat(ColorMatrix().apply { setScale(gain, gain, gain, 1f) })
        }

        // 2. White Balance Temperature & Tint
        if (recipe.temperature != 0f || recipe.tint != 0f) {
            val rScale = (1f + recipe.temperature * 0.22f + recipe.tint * 0.10f).coerceIn(0.6f, 1.5f)
            val gScale = (1f - recipe.tint * 0.14f).coerceIn(0.6f, 1.5f)
            val bScale = (1f - recipe.temperature * 0.24f + recipe.tint * 0.10f).coerceIn(0.6f, 1.5f)
            result.postConcat(ColorMatrix().apply { setScale(rScale, gScale, bScale, 1f) })
        }

        // 3. Contrast
        if (recipe.contrast != 0f) {
            val c = (1f + recipe.contrast * 0.65f).coerceIn(0.35f, 1.85f)
            val t = (-0.5f * c + 0.5f) * 255f
            result.postConcat(
                ColorMatrix(
                    floatArrayOf(
                        c, 0f, 0f, 0f, t,
                        0f, c, 0f, 0f, t,
                        0f, 0f, c, 0f, t,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        }

        // 4. Saturation
        if (recipe.saturation != 0f) {
            val sat = (1f + recipe.saturation).coerceIn(0f, 2f)
            result.postConcat(ColorMatrix().apply { setSaturation(sat) })
        }

        // 5. Film Grade Matrix / LUT
        filmGradeMatrix(recipe.filmGrade)?.let { grade ->
            result.postConcat(grade)
        }

        return result
    }

    private fun filmGradeMatrix(style: FilmGradeStyle): ColorMatrix? = when (style) {
        FilmGradeStyle.NONE -> null
        FilmGradeStyle.ANALOG_WARM -> ColorMatrix(
            // Warm Kodak Portra-inspired matrix with gentle amber mids and lifted shadow floor
            floatArrayOf(
                1.08f, 0.04f, -0.02f, 0f, 6f,
                0.02f, 1.03f, 0.01f, 0f, 3f,
                -0.02f, 0.02f, 0.91f, 0f, 5f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        FilmGradeStyle.DIGICAM_90S -> ColorMatrix(
            // Punchy early-2000s/90s CCD green-cyan tint and strong highlight punch
            floatArrayOf(
                1.06f, 0.02f, 0f, 0f, 2f,
                0f, 1.07f, 0.02f, 0f, 4f,
                0f, 0.04f, 0.96f, 0f, 6f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        FilmGradeStyle.GOLDEN_HOUR -> ColorMatrix(
            floatArrayOf(
                1.14f, 0.05f, 0f, 0f, 8f,
                0.02f, 1.04f, 0f, 0f, 2f,
                0f, 0f, 0.84f, 0f, -4f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        FilmGradeStyle.EDITORIAL_BW -> ColorMatrix(
            floatArrayOf(
                0.34f, 0.56f, 0.10f, 0f, 0f,
                0.34f, 0.56f, 0.10f, 0f, 0f,
                0.34f, 0.56f, 0.10f, 0f, 0f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        FilmGradeStyle.BLUE_HOUR_COOL -> ColorMatrix(
            floatArrayOf(
                0.94f, 0f, 0.04f, 0f, -2f,
                0f, 0.99f, 0.05f, 0f, 0f,
                0.02f, 0.06f, 1.12f, 0f, 8f,
                0f, 0f, 0f, 1f, 0f
            )
        )
    }

    private fun applyTonalAndVibrancePass(pixels: IntArray, recipe: PostProcessRecipe) {
        val hl = recipe.highlights
        val sh = recipe.shadows
        val wh = recipe.whites
        val bl = recipe.blacks
        val vib = recipe.vibrance

        // Precompute 256-entry luminance tone LUT for O(1) curve application
        val toneLut = FloatArray(256) { i ->
            val x = i / 255f
            var y = x
            // Shadows weight peaks in [0.0..0.45]
            if (sh != 0f) {
                val wSh = (1f - x).pow(2f) * (1f - x)
                y += sh * 0.35f * wSh
            }
            // Highlights weight peaks in [0.55..1.0]
            if (hl != 0f) {
                val wHl = x * x * x
                y += hl * 0.35f * wHl
            }
            // Blacks clip/lift bottom end
            if (bl != 0f) {
                val wBl = (1f - x).pow(4f)
                y += bl * 0.22f * wBl
            }
            // Whites clip/extend top end
            if (wh != 0f) {
                val wWh = x.pow(4f)
                y += wh * 0.22f * wWh
            }
            y.coerceIn(0f, 1f)
        }

        for (i in pixels.indices) {
            val px = pixels[i]
            val a = (px ushr 24) and 0xFF
            var r = ((px ushr 16) and 0xFF) / 255f
            var g = ((px ushr 8) and 0xFF) / 255f
            var b = (px and 0xFF) / 255f

            val lumaIdx = ((0.299f * r + 0.587f * g + 0.114f * b) * 255f).roundToInt().coerceIn(0, 255)
            val baseLuma = (lumaIdx / 255f).coerceAtLeast(0.004f)
            val newLuma = toneLut[lumaIdx]
            val scale = (newLuma / baseLuma).coerceIn(0.25f, 3.0f)

            r = (r * scale).coerceIn(0f, 1f)
            g = (g * scale).coerceIn(0f, 1f)
            b = (b * scale).coerceIn(0f, 1f)

            if (vib != 0f) {
                val maxC = max(r, max(g, b))
                val minC = min(r, min(g, b))
                val sat = maxC - minC
                val avg = (r + g + b) / 3f
                // Vibrance boosts muted colors more than already saturated colors
                val boost = vib * (1f - sat) * 0.85f
                r = (r + (r - avg) * boost).coerceIn(0f, 1f)
                g = (g + (g - avg) * boost).coerceIn(0f, 1f)
                b = (b + (b - avg) * boost).coerceIn(0f, 1f)
            }

            pixels[i] = (a shl 24) or
                ((r * 255f).roundToInt().coerceIn(0, 255) shl 16) or
                ((g * 255f).roundToInt().coerceIn(0, 255) shl 8) or
                (b * 255f).roundToInt().coerceIn(0, 255)
        }
    }

    private fun applyEdgePreservingNoiseReduction(
        pixels: IntArray,
        width: Int,
        height: Int,
        strength: Float
    ) {
        val copy = pixels.copyOf()
        val threshold = (22 + strength * 42f).roundToInt()
        val blend = (strength * 0.65f).coerceIn(0f, 0.7f)

        for (y in 1 until height - 1) {
            val row = y * width
            for (x in 1 until width - 1) {
                val idx = row + x
                val c = copy[idx]
                val cr = (c ushr 16) and 0xFF
                val cg = (c ushr 8) and 0xFF
                val cb = c and 0xFF

                var sumR = cr
                var sumG = cg
                var sumB = cb
                var count = 1

                val neighbors = intArrayOf(
                    copy[idx - 1], copy[idx + 1],
                    copy[idx - width], copy[idx + width]
                )
                for (n in neighbors) {
                    val nr = (n ushr 16) and 0xFF
                    val ng = (n ushr 8) and 0xFF
                    val nb = n and 0xFF
                    if (abs(nr - cr) + abs(ng - cg) + abs(nb - cb) < threshold * 3) {
                        sumR += nr
                        sumG += ng
                        sumB += nb
                        count++
                    }
                }

                val avgR = sumR / count
                val avgG = sumG / count
                val avgB = sumB / count
                val outR = (cr + (avgR - cr) * blend).roundToInt().coerceIn(0, 255)
                val outG = (cg + (avgG - cg) * blend).roundToInt().coerceIn(0, 255)
                val outB = (cb + (avgB - cb) * blend).roundToInt().coerceIn(0, 255)
                pixels[idx] = (0xFF shl 24) or (outR shl 16) or (outG shl 8) or outB
            }
        }
    }

    private fun applyUnsharpMask(
        pixels: IntArray,
        width: Int,
        height: Int,
        strength: Float
    ) {
        val copy = pixels.copyOf()
        val amount = (strength * 1.15f).coerceIn(0f, 1.25f)

        for (y in 1 until height - 1) {
            val row = y * width
            for (x in 1 until width - 1) {
                val idx = row + x
                val c = copy[idx]
                val n1 = copy[idx - 1]
                val n2 = copy[idx + 1]
                val n3 = copy[idx - width]
                val n4 = copy[idx + width]

                val cr = (c ushr 16) and 0xFF
                val cg = (c ushr 8) and 0xFF
                val cb = c and 0xFF

                val blurR = (((n1 ushr 16) and 0xFF) + ((n2 ushr 16) and 0xFF) + ((n3 ushr 16) and 0xFF) + ((n4 ushr 16) and 0xFF)) shr 2
                val blurG = (((n1 ushr 8) and 0xFF) + ((n2 ushr 8) and 0xFF) + ((n3 ushr 8) and 0xFF) + ((n4 ushr 8) and 0xFF)) shr 2
                val blurB = ((n1 and 0xFF) + (n2 and 0xFF) + (n3 and 0xFF) + (n4 and 0xFF)) shr 2

                val outR = (cr + (cr - blurR) * amount).roundToInt().coerceIn(0, 255)
                val outG = (cg + (cg - blurG) * amount).roundToInt().coerceIn(0, 255)
                val outB = (cb + (cb - blurB) * amount).roundToInt().coerceIn(0, 255)
                pixels[idx] = (0xFF shl 24) or (outR shl 16) or (outG shl 8) or outB
            }
        }
    }

    private fun applyOrganicFilmGrain(
        pixels: IntArray,
        width: Int,
        height: Int,
        intensity: Float
    ) {
        val amplitude = intensity * 34f
        var seed = (width * 31 + height * 17) xor 0x5F3759DF
        for (i in pixels.indices) {
            // Fast xorshift32 PRNG for deterministic, organic-feeling silver halide grain
            seed = seed xor (seed shl 13)
            seed = seed xor (seed ushr 17)
            seed = seed xor (seed shl 5)
            val noise = ((seed and 0xFF) / 127.5f) - 1f

            val px = pixels[i]
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF

            // Film grain is strongest in midtones and tapers off in deep blacks and pure highlights
            val luma = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
            val midtoneWeight = (1f - abs(luma - 0.5f) * 1.6f).coerceIn(0.2f, 1f)
            val delta = (noise * amplitude * midtoneWeight).roundToInt()

            pixels[i] = (0xFF shl 24) or
                ((r + delta).coerceIn(0, 255) shl 16) or
                ((g + delta).coerceIn(0, 255) shl 8) or
                (b + delta).coerceIn(0, 255)
        }
    }

    private fun applyVignetteCanvas(bitmap: Bitmap, strength: Float) {
        val w = bitmap.width.toFloat()
        val h = bitmap.height.toFloat()
        val radius = sqrt(w * w + h * h) * 0.55f
        val canvas = Canvas(bitmap)
        val alpha = (abs(strength) * 155f).roundToInt().coerceIn(0, 180)
        val edgeColor = if (strength < 0f) Color.argb(alpha, 0, 0, 0) else Color.argb(alpha / 2, 255, 255, 255)
        val gradient = RadialGradient(
            w / 2f,
            h / 2f,
            radius.coerceAtLeast(1f),
            intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, edgeColor),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP
        )
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = gradient }
        canvas.drawRect(0f, 0f, w, h, paint)
    }

    /**
     * Tilt-Shift miniature linear blur gradient: preserves a sharp central horizontal band
     * and smoothly ramps a separable 2-pass blur across top and bottom regions.
     */
    private fun applyTiltShiftLinearBlur(
        pixels: IntArray,
        width: Int,
        height: Int,
        strength: Float,
        centerNorm: Float,
        bandHalfWidthNorm: Float
    ) {
        if (width < 4 || height < 4) return
        val radius = ((min(width, height) * 0.012f) * strength.coerceIn(0.1f, 1f)).roundToInt().coerceIn(2, 18)
        val blurred = pixels.copyOf()
        val temp = IntArray(pixels.size)

        // Two separable box blur passes approximate a clean Gaussian blur in O(W*H) time
        repeat(2) {
            boxBlurHorizontal(blurred, temp, width, height, radius)
            boxBlurVertical(temp, blurred, width, height, radius)
        }

        val centerY = height * centerNorm.coerceIn(0.2f, 0.8f)
        val halfBand = height * bandHalfWidthNorm.coerceIn(0.08f, 0.30f)
        val rampSpan = (height * 0.28f).coerceAtLeast(1f)

        for (y in 0 until height) {
            val dist = abs(y - centerY) - halfBand
            if (dist <= 0f) continue
            val blend = ((dist / rampSpan) * strength).coerceIn(0f, 1f)
            val inv = 1f - blend
            val row = y * width
            for (x in 0 until width) {
                val idx = row + x
                val s = pixels[idx]
                val b = blurred[idx]
                val r = (((s ushr 16) and 0xFF) * inv + ((b ushr 16) and 0xFF) * blend).roundToInt().coerceIn(0, 255)
                val g = (((s ushr 8) and 0xFF) * inv + ((b ushr 8) and 0xFF) * blend).roundToInt().coerceIn(0, 255)
                val bl = ((s and 0xFF) * inv + (b and 0xFF) * blend).roundToInt().coerceIn(0, 255)
                pixels[idx] = (0xFF shl 24) or (r shl 16) or (g shl 8) or bl
            }
        }
    }

    private fun boxBlurHorizontal(src: IntArray, dst: IntArray, w: Int, h: Int, radius: Int) {
        val window = radius * 2 + 1
        for (y in 0 until h) {
            val row = y * w
            var sumR = 0
            var sumG = 0
            var sumB = 0
            for (dx in -radius..radius) {
                val px = src[row + dx.coerceIn(0, w - 1)]
                sumR += (px ushr 16) and 0xFF
                sumG += (px ushr 8) and 0xFF
                sumB += px and 0xFF
            }
            for (x in 0 until w) {
                dst[row + x] = (0xFF shl 24) or ((sumR / window) shl 16) or ((sumG / window) shl 8) or (sumB / window)
                val removePx = src[row + (x - radius).coerceIn(0, w - 1)]
                val addPx = src[row + (x + radius + 1).coerceIn(0, w - 1)]
                sumR += ((addPx ushr 16) and 0xFF) - ((removePx ushr 16) and 0xFF)
                sumG += ((addPx ushr 8) and 0xFF) - ((removePx ushr 8) and 0xFF)
                sumB += (addPx and 0xFF) - (removePx and 0xFF)
            }
        }
    }

    private fun boxBlurVertical(src: IntArray, dst: IntArray, w: Int, h: Int, radius: Int) {
        val window = radius * 2 + 1
        for (x in 0 until w) {
            var sumR = 0
            var sumG = 0
            var sumB = 0
            for (dy in -radius..radius) {
                val px = src[dy.coerceIn(0, h - 1) * w + x]
                sumR += (px ushr 16) and 0xFF
                sumG += (px ushr 8) and 0xFF
                sumB += px and 0xFF
            }
            for (y in 0 until h) {
                dst[y * w + x] = (0xFF shl 24) or ((sumR / window) shl 16) or ((sumG / window) shl 8) or (sumB / window)
                val removePx = src[(y - radius).coerceIn(0, h - 1) * w + x]
                val addPx = src[(y + radius + 1).coerceIn(0, h - 1) * w + x]
                sumR += ((addPx ushr 16) and 0xFF) - ((removePx ushr 16) and 0xFF)
                sumG += ((addPx ushr 8) and 0xFF) - ((removePx ushr 8) and 0xFF)
                sumB += (addPx and 0xFF) - (removePx and 0xFF)
            }
        }
    }

    /**
     * Spot Color pass: preserves pixels within the selected target hue band (with smooth
     * feathering at band edges) while converting all other colors to perceptual monochrome.
     */
    private fun applySpotColorPass(pixels: IntArray, targetHue: SpotColorHue) {
        if (targetHue == SpotColorHue.NONE) return
        val center = targetHue.centerHueDeg
        val halfWidth = targetHue.halfWidthDeg
        val feather = 12f

        for (i in pixels.indices) {
            val px = pixels[i]
            val a = (px ushr 24) and 0xFF
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF

            val rf = r / 255f
            val gf = g / 255f
            val bf = b / 255f
            val maxC = max(rf, max(gf, bf))
            val minC = min(rf, min(gf, bf))
            val delta = maxC - minC
            val sat = if (maxC > 0f) delta / maxC else 0f

            val luma = (0.299f * r + 0.587f * g + 0.114f * b).roundToInt().coerceIn(0, 255)
            if (sat < 0.14f || delta < 0.04f) {
                pixels[i] = (a shl 24) or (luma shl 16) or (luma shl 8) or luma
                continue
            }

            var hue = when (maxC) {
                rf -> 60f * (((gf - bf) / delta) % 6f)
                gf -> 60f * (((bf - rf) / delta) + 2f)
                else -> 60f * (((rf - gf) / delta) + 4f)
            }
            if (hue < 0f) hue += 360f

            val rawDiff = abs(hue - center)
            val hueDist = min(rawDiff, 360f - rawDiff)

            val keepRatio = when {
                hueDist <= halfWidth -> 1f
                hueDist < halfWidth + feather -> 1f - ((hueDist - halfWidth) / feather)
                else -> 0f
            }

            if (keepRatio >= 0.999f) continue
            val outR = (luma + (r - luma) * keepRatio).roundToInt().coerceIn(0, 255)
            val outG = (luma + (g - luma) * keepRatio).roundToInt().coerceIn(0, 255)
            val outB = (luma + (b - luma) * keepRatio).roundToInt().coerceIn(0, 255)
            pixels[i] = (a shl 24) or (outR shl 16) or (outG shl 8) or outB
        }
    }
}
