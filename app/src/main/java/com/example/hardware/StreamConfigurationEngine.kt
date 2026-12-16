package com.example.hardware

import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraMetadata
import android.os.Build
import kotlin.math.abs

enum class AspectRatioMode(val label: String, val ratioWidth: Int, val ratioHeight: Int) {
    RATIO_4_3("4:3", 4, 3),
    RATIO_16_9("16:9", 16, 9),
    RATIO_9_16("9:16", 9, 16),
    FULL_SCREEN("FULL", 0, 0);

    fun targetLandscapeRatio(viewportWidth: Int, viewportHeight: Int): Float = when (this) {
        RATIO_4_3 -> 4f / 3f
        RATIO_16_9 -> 16f / 9f
        RATIO_9_16 -> 16f / 9f
        FULL_SCREEN -> {
            val longSide = maxOf(viewportWidth, viewportHeight).coerceAtLeast(1)
            val shortSide = minOf(viewportWidth, viewportHeight).coerceAtLeast(1)
            longSide.toFloat() / shortSide.toFloat()
        }
    }

    fun next(): AspectRatioMode {
        val entries = entries
        return entries[(ordinal + 1) % entries.size]
    }
}

data class ResolvedSessionPlan(
    val combinationId: String,
    val previewSize: SizeSpec,
    val jpegSize: SizeSpec,
    val rawSize: SizeSpec?,
    val yuvSize: SizeSpec?,
    val downgradedFromRaw: Boolean,
    val note: String
)

class StreamConfigurationEngine {

    fun inspectStreamCapabilities(
        c: CameraCharacteristics,
        hardwareLevel: Int,
        rawSupported: Boolean
    ): StreamCapabilities {
        val map = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val maxProc = c.get(CameraCharacteristics.REQUEST_MAX_NUM_OUTPUT_PROC) ?: 1
        val maxStalling = c.get(CameraCharacteristics.REQUEST_MAX_NUM_OUTPUT_PROC_STALLING) ?: 1
        val maxRaw = c.get(CameraCharacteristics.REQUEST_MAX_NUM_OUTPUT_RAW) ?: 0

        val previewSizes = map?.getOutputSizes(SurfaceTexture::class.java)
            ?.map { SizeSpec(it.width, it.height) }
            ?.sortedByDescending { it.width.toLong() * it.height.toLong() }
            .orEmpty()

        val jpegSizes = map?.getOutputSizes(ImageFormat.JPEG)
            ?.map { SizeSpec(it.width, it.height) }
            ?.sortedByDescending { it.width.toLong() * it.height.toLong() }
            .orEmpty()

        val rawSizes = if (rawSupported) {
            map?.getOutputSizes(ImageFormat.RAW_SENSOR)
                ?.map { SizeSpec(it.width, it.height) }
                ?.sortedByDescending { it.width.toLong() * it.height.toLong() }
                .orEmpty()
        } else {
            emptyList()
        }

        val yuvSizes = map?.getOutputSizes(ImageFormat.YUV_420_888)
            ?.map { SizeSpec(it.width, it.height) }
            ?.sortedByDescending { it.width.toLong() * it.height.toLong() }
            .orEmpty()

        val heicSizes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            map?.getOutputSizes(ImageFormat.HEIC)
                ?.map { SizeSpec(it.width, it.height) }
                ?.sortedByDescending { it.width.toLong() * it.height.toLong() }
                .orEmpty()
        } else {
            emptyList()
        }

        val minJpegDuration = jpegSizes.firstOrNull()?.let { s ->
            runCatching {
                map?.getOutputMinFrameDuration(ImageFormat.JPEG, android.util.Size(s.width, s.height))
            }.getOrNull()
        }
        val minRawDuration = rawSizes.firstOrNull()?.let { s ->
            runCatching {
                map?.getOutputMinFrameDuration(ImageFormat.RAW_SENSOR, android.util.Size(s.width, s.height))
            }.getOrNull()
        }

        val combinations = evaluateCombinations(
            hardwareLevel = hardwareLevel,
            maxProc = maxProc,
            maxStalling = maxStalling,
            maxRaw = maxRaw,
            previewSizes = previewSizes,
            jpegSizes = jpegSizes,
            rawSizes = rawSizes,
            yuvSizes = yuvSizes
        )

        return StreamCapabilities(
            maxOutputProc = maxProc,
            maxOutputProcStalling = maxStalling,
            maxOutputRaw = maxRaw,
            previewSizes = previewSizes,
            jpegSizes = jpegSizes,
            rawSizes = rawSizes,
            yuvSizes = yuvSizes,
            heicSizes = heicSizes,
            minJpegFrameDurationNs = minJpegDuration,
            minRawFrameDurationNs = minRawDuration,
            combinations = combinations
        )
    }

    private fun evaluateCombinations(
        hardwareLevel: Int,
        maxProc: Int,
        maxStalling: Int,
        maxRaw: Int,
        previewSizes: List<SizeSpec>,
        jpegSizes: List<SizeSpec>,
        rawSizes: List<SizeSpec>,
        yuvSizes: List<SizeSpec>
    ): List<StreamCombinationSupport> {
        val result = mutableListOf<StreamCombinationSupport>()

        val bestPreview = chooseBestPreviewSize(previewSizes, 4f / 3f, 1920, 1080)
        val bestJpeg = chooseBestCaptureSize(jpegSizes, 4f / 3f)
        val bestRaw = rawSizes.firstOrNull()
        val bestYuv = chooseBestYuvAnalysisSize(yuvSizes, 4f / 3f)

        // 1. Preview + JPEG (Mandatory across LEGACY, LIMITED, FULL, LEVEL_3)
        val previewJpegOk = bestPreview != null && bestJpeg != null && maxProc >= 1 && maxStalling >= 1
        result += StreamCombinationSupport(
            combinationId = COMBO_PREVIEW_JPEG,
            description = "Preview (PRIV) + Still Capture (JPEG)",
            previewSize = bestPreview,
            jpegSize = bestJpeg,
            rawSize = null,
            yuvSize = null,
            status = if (previewJpegOk) CapabilityStatus.REPORTED else CapabilityStatus.UNAVAILABLE,
            reason = if (previewJpegOk) "Guaranteed baseline Camera2 combination" else "Missing PRIV or JPEG output sizes"
        )

        // 2. Preview + JPEG + RAW_SENSOR (Guaranteed on FULL/LEVEL_3 with RAW cap; conditional on LIMITED)
        val rawComboSupported = bestPreview != null &&
            bestJpeg != null &&
            bestRaw != null &&
            maxRaw >= 1 &&
            maxProc >= 1 &&
            maxStalling >= 1 &&
            hardwareLevel != CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY
        val rawStatus = when {
            !rawComboSupported -> CapabilityStatus.UNAVAILABLE
            hardwareLevel == CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_FULL ||
                hardwareLevel == CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> CapabilityStatus.REPORTED
            else -> CapabilityStatus.UNVERIFIED
        }
        result += StreamCombinationSupport(
            combinationId = COMBO_PREVIEW_JPEG_RAW,
            description = "Preview (PRIV) + Still (JPEG) + RAW (DNG)",
            previewSize = bestPreview,
            jpegSize = bestJpeg,
            rawSize = bestRaw,
            yuvSize = null,
            status = rawStatus,
            reason = when (rawStatus) {
                CapabilityStatus.REPORTED -> "Guaranteed on FULL/LEVEL_3 hardware with RAW capability"
                CapabilityStatus.UNVERIFIED -> "LIMITED hardware requires runtime session verification"
                else -> "RAW_SENSOR stream unsupported on this camera"
            }
        )

        // 3. Preview + YUV_420_888 analysis + JPEG
        val yuvComboSupported = bestPreview != null && bestJpeg != null && bestYuv != null && maxProc >= 2 && maxStalling >= 1
        val yuvStatus = when {
            !yuvComboSupported -> CapabilityStatus.UNAVAILABLE
            hardwareLevel == CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY -> CapabilityStatus.UNVERIFIED
            else -> CapabilityStatus.REPORTED
        }
        result += StreamCombinationSupport(
            combinationId = COMBO_PREVIEW_YUV_JPEG,
            description = "Preview (PRIV) + Analysis (YUV) + Still (JPEG)",
            previewSize = bestPreview,
            jpegSize = bestJpeg,
            rawSize = null,
            yuvSize = bestYuv,
            status = yuvStatus,
            reason = when (yuvStatus) {
                CapabilityStatus.REPORTED -> "Supported with maxOutputProc=$maxProc"
                CapabilityStatus.UNVERIFIED -> "LEGACY HAL may reject simultaneous YUV + JPEG"
                else -> "Requires at least 2 processed outputs and YUV_420_888 support"
            }
        )

        return result
    }

    fun resolveSessionPlan(
        profile: CameraHardwareProfile,
        aspectRatio: AspectRatioMode,
        viewportWidth: Int,
        viewportHeight: Int,
        requestRaw: Boolean,
        forceNoRawFallback: Boolean = false,
        requestYuvAnalysis: Boolean = false,
        forceNoYuvFallback: Boolean = false
    ): ResolvedSessionPlan? {
        val streams = profile.streamCapabilities
        if (streams.previewSizes.isEmpty() || streams.jpegSizes.isEmpty()) return null

        val targetRatio = aspectRatio.targetLandscapeRatio(viewportWidth, viewportHeight)
        val preview = chooseBestPreviewSize(
            sizes = streams.previewSizes,
            targetLandscapeRatio = targetRatio,
            maxLongEdge = maxOf(viewportWidth, viewportHeight).coerceIn(1280, 1920),
            maxShortEdge = minOf(viewportWidth, viewportHeight).coerceIn(720, 1440)
        ) ?: return null

        val jpeg = chooseBestCaptureSize(streams.jpegSizes, targetRatio) ?: streams.jpegSizes.first()

        val rawCombo = streams.combinations.firstOrNull { it.combinationId == COMBO_PREVIEW_JPEG_RAW }
        val allowRaw = requestRaw &&
            !forceNoRawFallback &&
            profile.photoCapabilities.rawCapture.value &&
            streams.rawSizes.isNotEmpty() &&
            rawCombo?.status != CapabilityStatus.UNAVAILABLE

        val chosenRaw = if (allowRaw) streams.rawSizes.first() else null
        val downgraded = requestRaw && chosenRaw == null

        val yuvCombo = streams.combinations.firstOrNull { it.combinationId == COMBO_PREVIEW_YUV_JPEG }
        val allowYuv = requestYuvAnalysis &&
            !forceNoYuvFallback &&
            chosenRaw == null &&
            streams.yuvSizes.isNotEmpty() &&
            yuvCombo?.status != CapabilityStatus.UNAVAILABLE

        val chosenYuv = if (allowYuv) chooseCompactYuvAnalysisSize(streams.yuvSizes) else null

        val comboId = when {
            chosenRaw != null -> COMBO_PREVIEW_JPEG_RAW
            chosenYuv != null -> COMBO_PREVIEW_YUV_JPEG
            else -> COMBO_PREVIEW_JPEG
        }

        return ResolvedSessionPlan(
            combinationId = comboId,
            previewSize = preview,
            jpegSize = jpeg,
            rawSize = chosenRaw,
            yuvSize = chosenYuv,
            downgradedFromRaw = downgraded,
            note = when {
                chosenRaw != null -> "Preview ${preview.width}x${preview.height} + JPEG ${jpeg.width}x${jpeg.height} + RAW ${chosenRaw.width}x${chosenRaw.height}"
                chosenYuv != null -> "Preview ${preview.width}x${preview.height} + YUV ${chosenYuv.width}x${chosenYuv.height} + JPEG ${jpeg.width}x${jpeg.height}"
                downgraded -> "Recovered safely to Preview + JPEG (RAW stream unavailable or rejected)"
                else -> "Preview ${preview.width}x${preview.height} + JPEG ${jpeg.width}x${jpeg.height}"
            }
        )
    }

    private fun chooseCompactYuvAnalysisSize(sizes: List<SizeSpec>): SizeSpec? {
        if (sizes.isEmpty()) return null
        val compact = sizes.filter { it.width in 240..640 && it.height in 180..480 }
        return compact.minByOrNull { it.width.toLong() * it.height.toLong() }
            ?: sizes.minByOrNull { it.width.toLong() * it.height.toLong() }
    }

    fun chooseBestPreviewSize(
        sizes: List<SizeSpec>,
        targetLandscapeRatio: Float,
        maxLongEdge: Int,
        maxShortEdge: Int
    ): SizeSpec? {
        if (sizes.isEmpty()) return null
        val bounded = sizes.filter {
            maxOf(it.width, it.height) <= maxLongEdge.coerceAtLeast(1280) &&
                minOf(it.width, it.height) <= maxShortEdge.coerceAtLeast(720)
        }.ifEmpty { sizes }

        return bounded.minWithOrNull(
            compareBy<SizeSpec> { size ->
                val landscapeRatio = maxOf(size.width, size.height).toFloat() /
                    minOf(size.width, size.height).coerceAtLeast(1).toFloat()
                abs(landscapeRatio - targetLandscapeRatio)
            }.thenByDescending { it.width.toLong() * it.height.toLong() }
        )
    }

    fun chooseBestCaptureSize(
        sizes: List<SizeSpec>,
        targetLandscapeRatio: Float
    ): SizeSpec? {
        if (sizes.isEmpty()) return null
        val matchingRatio = sizes.filter { size ->
            val landscapeRatio = maxOf(size.width, size.height).toFloat() /
                minOf(size.width, size.height).coerceAtLeast(1).toFloat()
            abs(landscapeRatio - targetLandscapeRatio) < 0.08f
        }
        val pool = matchingRatio.ifEmpty { sizes }
        return pool.maxByOrNull { it.width.toLong() * it.height.toLong() }
    }

    private fun chooseBestYuvAnalysisSize(
        sizes: List<SizeSpec>,
        targetLandscapeRatio: Float
    ): SizeSpec? {
        if (sizes.isEmpty()) return null
        val reasonable = sizes.filter { it.width <= 1280 && it.height <= 960 }.ifEmpty { sizes }
        return reasonable.minByOrNull { size ->
            val r = maxOf(size.width, size.height).toFloat() / minOf(size.width, size.height).coerceAtLeast(1).toFloat()
            abs(r - targetLandscapeRatio)
        }
    }

    companion object {
        const val COMBO_PREVIEW_JPEG = "PREVIEW_JPEG"
        const val COMBO_PREVIEW_JPEG_RAW = "PREVIEW_JPEG_RAW"
        const val COMBO_PREVIEW_YUV_JPEG = "PREVIEW_YUV_JPEG"
    }
}
