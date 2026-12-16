package com.example.video

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.CamcorderProfile
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaRecorder
import android.os.Build
import com.example.camera.ShotGuideOverlay
import com.example.hardware.AspectRatioMode
import com.example.hardware.CameraHardwareProfile
import com.example.hardware.SizeSpec
import kotlinx.serialization.Serializable

@Serializable
enum class VideoCodecOption(val label: String, val mimeType: String, val recorderEncoder: Int) {
    H264("H.264", MediaFormat.MIMETYPE_VIDEO_AVC, MediaRecorder.VideoEncoder.H264),
    H265_HEVC("H.265", MediaFormat.MIMETYPE_VIDEO_HEVC, MediaRecorder.VideoEncoder.HEVC)
}

@Serializable
enum class VideoResolutionTier(
    val label: String,
    val nominalWidth: Int,
    val nominalHeight: Int
) {
    HD_720P("720p", 1280, 720),
    FHD_1080P("1080p", 1920, 1080),
    QHD_1440P("1440p", 2560, 1440),
    UHD_4K("4K", 3840, 2160),
    UHD_8K("8K", 7680, 4320)
}

@Serializable
data class VideoFormatSupport(
    val tier: VideoResolutionTier,
    val actualSize: SizeSpec,
    val supportedFps: List<Int>,
    val recommendedBitrateBps: Int,
    val supportsHevc: Boolean,
    val supportsHdr10: Boolean
)

@Serializable
data class VideoHardwareCapabilities(
    val cameraId: String,
    val formats: List<VideoFormatSupport>,
    val supportedCodecs: List<VideoCodecOption>,
    val supportsHdrVideo: Boolean,
    val supportsHighSpeedSlowMo: Boolean,
    val maxSlowMoFps: Int,
    val audioInputLabels: List<String>,
    val supportsStereoAudio: Boolean,
    val preferredSampleRateHz: Int
) {
    fun bestFormatFor(preferredTier: VideoResolutionTier, preferredFps: Int): VideoFormatSupport? {
        if (formats.isEmpty()) return null
        val exact = formats.firstOrNull { it.tier == preferredTier && preferredFps in it.supportedFps }
        if (exact != null) return exact
        val tierMatch = formats.firstOrNull { it.tier == preferredTier }
        if (tierMatch != null) return tierMatch
        val fpsMatch = formats.lastOrNull { preferredFps in it.supportedFps }
        if (fpsMatch != null) return fpsMatch
        return formats.lastOrNull()
    }
}

enum class CinemaProfileId(
    val title: String,
    val subtitle: String,
    val preferredTier: VideoResolutionTier,
    val preferredFps: Int,
    val preferHevc: Boolean,
    val preferHdr: Boolean,
    val preferredStab: VideoStabilizationMode,
    val bitrateMultiplier: Float,
    val targetEvStops: Float,
    val preferAwbMode: Int,
    val aspectRatioMode: AspectRatioMode,
    val guideOverlay: ShotGuideOverlay,
    val oneLineTip: String,
    val isFlatLogProfile: Boolean = false,
    val isDollyZoomProfile: Boolean = false
) {
    CINEMATIC_24(
        title = "Cinematic 24",
        subtitle = "24fps film cadence · 180° shutter",
        preferredTier = VideoResolutionTier.UHD_4K,
        preferredFps = 24,
        preferHevc = true,
        preferHdr = true,
        preferredStab = VideoStabilizationMode.OPTICAL,
        bitrateMultiplier = 1.2f,
        targetEvStops = -0.3f,
        preferAwbMode = CameraMetadata.CONTROL_AWB_MODE_DAYLIGHT,
        aspectRatioMode = AspectRatioMode.RATIO_16_9,
        guideOverlay = ShotGuideOverlay.RULE_OF_THIRDS,
        oneLineTip = "Keep shutter near 1/48s for natural cinema motion blur."
    ),
    NATURAL_25(
        title = "Natural 25",
        subtitle = "25fps PAL anti-flicker cadence",
        preferredTier = VideoResolutionTier.UHD_4K,
        preferredFps = 25,
        preferHevc = true,
        preferHdr = false,
        preferredStab = VideoStabilizationMode.OPTICAL,
        bitrateMultiplier = 1.1f,
        targetEvStops = 0f,
        preferAwbMode = CameraMetadata.CONTROL_AWB_MODE_AUTO,
        aspectRatioMode = AspectRatioMode.RATIO_16_9,
        guideOverlay = ShotGuideOverlay.RULE_OF_THIRDS,
        oneLineTip = "Use 1/50s shutter under 50Hz European/Asian indoor lighting."
    ),
    STANDARD_30(
        title = "Standard 30",
        subtitle = "Crisp everyday 30fps video",
        preferredTier = VideoResolutionTier.FHD_1080P,
        preferredFps = 30,
        preferHevc = false,
        preferHdr = false,
        preferredStab = VideoStabilizationMode.AUTOMATIC,
        bitrateMultiplier = 1.0f,
        targetEvStops = 0f,
        preferAwbMode = CameraMetadata.CONTROL_AWB_MODE_AUTO,
        aspectRatioMode = AspectRatioMode.RATIO_16_9,
        guideOverlay = ShotGuideOverlay.RULE_OF_THIRDS,
        oneLineTip = "Balanced 1/60s cadence with universal H.264 compatibility."
    ),
    SMOOTH_60(
        title = "Smooth 60",
        subtitle = "Fluid 60fps pans & 2.5x slow-down",
        preferredTier = VideoResolutionTier.UHD_4K,
        preferredFps = 60,
        preferHevc = true,
        preferHdr = false,
        preferredStab = VideoStabilizationMode.AUTOMATIC,
        bitrateMultiplier = 1.35f,
        targetEvStops = 0f,
        preferAwbMode = CameraMetadata.CONTROL_AWB_MODE_AUTO,
        aspectRatioMode = AspectRatioMode.RATIO_16_9,
        guideOverlay = ShotGuideOverlay.RULE_OF_THIRDS,
        oneLineTip = "Target 1/120s shutter for crisp 60fps playback or 24fps conform."
    ),
    SLOW_MOTION(
        title = "Slow Motion",
        subtitle = "High-FPS 120fps+ capture",
        preferredTier = VideoResolutionTier.FHD_1080P,
        preferredFps = 120,
        preferHevc = true,
        preferHdr = false,
        preferredStab = VideoStabilizationMode.OPTICAL,
        bitrateMultiplier = 1.6f,
        targetEvStops = 0f,
        preferAwbMode = CameraMetadata.CONTROL_AWB_MODE_AUTO,
        aspectRatioMode = AspectRatioMode.RATIO_16_9,
        guideOverlay = ShotGuideOverlay.RULE_OF_THIRDS,
        oneLineTip = "Shoot in bright daylight to maintain clean ISO at high frame rates."
    ),
    ACTION_VIDEO(
        title = "Action Video",
        subtitle = "Fast motion + peak stabilization",
        preferredTier = VideoResolutionTier.FHD_1080P,
        preferredFps = 60,
        preferHevc = true,
        preferHdr = false,
        preferredStab = VideoStabilizationMode.ELECTRONIC,
        bitrateMultiplier = 1.3f,
        targetEvStops = 0f,
        preferAwbMode = CameraMetadata.CONTROL_AWB_MODE_AUTO,
        aspectRatioMode = AspectRatioMode.RATIO_16_9,
        guideOverlay = ShotGuideOverlay.RULE_OF_THIRDS,
        oneLineTip = "EIS adds slight crop — frame subjects slightly wider while moving."
    ),
    LOW_LIGHT_VIDEO(
        title = "Low Light Video",
        subtitle = "24/30fps maximum light gathering",
        preferredTier = VideoResolutionTier.FHD_1080P,
        preferredFps = 24,
        preferHevc = true,
        preferHdr = false,
        preferredStab = VideoStabilizationMode.OPTICAL,
        bitrateMultiplier = 1.15f,
        targetEvStops = 0f,
        preferAwbMode = CameraMetadata.CONTROL_AWB_MODE_AUTO,
        aspectRatioMode = AspectRatioMode.RATIO_16_9,
        guideOverlay = ShotGuideOverlay.RULE_OF_THIRDS,
        oneLineTip = "24fps gives 1/48s exposure — twice the light of 60fps."
    ),
    NIGHT_CITY(
        title = "Night City",
        subtitle = "Protected neon highlights & clean shadows",
        preferredTier = VideoResolutionTier.UHD_4K,
        preferredFps = 24,
        preferHevc = true,
        preferHdr = true,
        preferredStab = VideoStabilizationMode.OPTICAL,
        bitrateMultiplier = 1.25f,
        targetEvStops = -0.7f,
        preferAwbMode = CameraMetadata.CONTROL_AWB_MODE_INCANDESCENT,
        aspectRatioMode = AspectRatioMode.RATIO_16_9,
        guideOverlay = ShotGuideOverlay.ARCHITECTURAL_VERTICAL,
        oneLineTip = "Underexpose -0.7 EV so street signs and car headlights keep detail."
    ),
    VLOG_CREATOR(
        title = "Vlog Creator",
        subtitle = "Handheld voice-ready creator setup",
        preferredTier = VideoResolutionTier.FHD_1080P,
        preferredFps = 30,
        preferHevc = false,
        preferHdr = false,
        preferredStab = VideoStabilizationMode.AUTOMATIC,
        bitrateMultiplier = 1.0f,
        targetEvStops = 0f,
        preferAwbMode = CameraMetadata.CONTROL_AWB_MODE_AUTO,
        aspectRatioMode = AspectRatioMode.RATIO_16_9,
        guideOverlay = ShotGuideOverlay.RULE_OF_THIRDS,
        oneLineTip = "Keep audio peaks between -12 dB and -6 dB for clean dialogue."
    ),
    PORTRAIT_VIDEO(
        title = "Portrait Video",
        subtitle = "Flattering skin cadence & soft motion",
        preferredTier = VideoResolutionTier.UHD_4K,
        preferredFps = 24,
        preferHevc = true,
        preferHdr = false,
        preferredStab = VideoStabilizationMode.OPTICAL,
        bitrateMultiplier = 1.15f,
        targetEvStops = 0f,
        preferAwbMode = CameraMetadata.CONTROL_AWB_MODE_AUTO,
        aspectRatioMode = AspectRatioMode.RATIO_16_9,
        guideOverlay = ShotGuideOverlay.GOLDEN_RATIO,
        oneLineTip = "Place your subject near window light and keep eyes on the upper third."
    ),
    PRODUCT_VIDEO(
        title = "Product Video",
        subtitle = "Crisp macro detail & locked WB",
        preferredTier = VideoResolutionTier.UHD_4K,
        preferredFps = 60,
        preferHevc = true,
        preferHdr = false,
        preferredStab = VideoStabilizationMode.OFF,
        bitrateMultiplier = 1.4f,
        targetEvStops = 0f,
        preferAwbMode = CameraMetadata.CONTROL_AWB_MODE_DAYLIGHT,
        aspectRatioMode = AspectRatioMode.RATIO_16_9,
        guideOverlay = ShotGuideOverlay.GOLDEN_RATIO,
        oneLineTip = "Lock focus and WB on a tripod/slider for consistent B-roll cuts."
    ),
    FOOD_CINEMATIC(
        title = "Food Cinematic",
        subtitle = "Warm 60fps slow-pour B-roll",
        preferredTier = VideoResolutionTier.UHD_4K,
        preferredFps = 60,
        preferHevc = true,
        preferHdr = false,
        preferredStab = VideoStabilizationMode.OPTICAL,
        bitrateMultiplier = 1.35f,
        targetEvStops = 0.3f,
        preferAwbMode = CameraMetadata.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT,
        aspectRatioMode = AspectRatioMode.RATIO_16_9,
        guideOverlay = ShotGuideOverlay.GOLDEN_RATIO,
        oneLineTip = "Use warm cloudy WB and side-backlight to highlight steam and glaze."
    ),
    LANDSCAPE_FILM(
        title = "Landscape Film",
        subtitle = "High-bitrate 4K wide establishing shots",
        preferredTier = VideoResolutionTier.UHD_4K,
        preferredFps = 24,
        preferHevc = true,
        preferHdr = true,
        preferredStab = VideoStabilizationMode.OPTICAL,
        bitrateMultiplier = 1.4f,
        targetEvStops = -0.3f,
        preferAwbMode = CameraMetadata.CONTROL_AWB_MODE_DAYLIGHT,
        aspectRatioMode = AspectRatioMode.RATIO_16_9,
        guideOverlay = ShotGuideOverlay.RULE_OF_THIRDS,
        oneLineTip = "Use horizon level and pan slowly (7+ seconds across frame) at 24fps."
    ),
    DOCUMENTARY(
        title = "Documentary",
        subtitle = "Run-and-gun reliable audio & auto-stab",
        preferredTier = VideoResolutionTier.FHD_1080P,
        preferredFps = 30,
        preferHevc = false,
        preferHdr = false,
        preferredStab = VideoStabilizationMode.AUTOMATIC,
        bitrateMultiplier = 1.05f,
        targetEvStops = 0f,
        preferAwbMode = CameraMetadata.CONTROL_AWB_MODE_AUTO,
        aspectRatioMode = AspectRatioMode.RATIO_16_9,
        guideOverlay = ShotGuideOverlay.RULE_OF_THIRDS,
        oneLineTip = "Reliable 1080p30 H.264 minimizes thermal load on long takes."
    ),
    SOCIAL_REELS_9_16(
        title = "Social Reels 9:16",
        subtitle = "Vertical framing + UI safe zones",
        preferredTier = VideoResolutionTier.FHD_1080P,
        preferredFps = 60,
        preferHevc = false,
        preferHdr = false,
        preferredStab = VideoStabilizationMode.AUTOMATIC,
        bitrateMultiplier = 1.2f,
        targetEvStops = 0f,
        preferAwbMode = CameraMetadata.CONTROL_AWB_MODE_AUTO,
        aspectRatioMode = AspectRatioMode.RATIO_9_16,
        guideOverlay = ShotGuideOverlay.SOCIAL_SAFE_9_16,
        oneLineTip = "Keep captions and faces inside the amber Reels/Shorts safe frame."
    ),
    FLAT_LOG_VIDEO(
        title = "Flat Log Video",
        subtitle = "Lowest flat tonemap, saturation & edge sharpening",
        preferredTier = VideoResolutionTier.UHD_4K,
        preferredFps = 24,
        preferHevc = true,
        preferHdr = false,
        preferredStab = VideoStabilizationMode.OPTICAL,
        bitrateMultiplier = 1.45f,
        targetEvStops = -0.3f,
        preferAwbMode = CameraMetadata.CONTROL_AWB_MODE_DAYLIGHT,
        aspectRatioMode = AspectRatioMode.RATIO_16_9,
        guideOverlay = ShotGuideOverlay.RULE_OF_THIRDS,
        oneLineTip = "Hardware flat curve & minimal sharpening preserve highlights for grading — pair with 180° shutter.",
        isFlatLogProfile = true
    ),
    DOLLY_ZOOM(
        title = "Dolly Zoom",
        subtitle = "Vertigo constant-speed zoom ramp + subject frame",
        preferredTier = VideoResolutionTier.UHD_4K,
        preferredFps = 24,
        preferHevc = true,
        preferHdr = false,
        preferredStab = VideoStabilizationMode.AUTOMATIC,
        bitrateMultiplier = 1.25f,
        targetEvStops = 0f,
        preferAwbMode = CameraMetadata.CONTROL_AWB_MODE_AUTO,
        aspectRatioMode = AspectRatioMode.RATIO_16_9,
        guideOverlay = ShotGuideOverlay.DOLLY_CENTER_FRAME,
        oneLineTip = "Keep your subject locked inside the center reference box while walking opposite the zoom ramp.",
        isDollyZoomProfile = true
    )
}

@Serializable
data class FlatLogHardwareConfig(
    val tonemapMode: Int? = null,
    val useFlatLogCurve: Boolean = false,
    val edgeMode: Int? = null,
    val noiseReductionMode: Int? = null,
    val useFlatColorMatrix: Boolean = false,
    val summaryLabel: String = "Hardware Flat"
)

@Serializable
enum class DollyZoomDirection(val label: String) {
    ZOOM_IN("Zoom In"),
    ZOOM_OUT("Zoom Out")
}

@Serializable
data class DollyZoomState(
    val direction: DollyZoomDirection = DollyZoomDirection.ZOOM_IN,
    val durationSeconds: Float = 5.0f,
    val isRunning: Boolean = false,
    val progress: Float = 0f,
    val startZoom: Float = 1.0f,
    val endZoom: Float = 2.5f
)

data class ResolvedVideoConfig(
    val profileId: CinemaProfileId,
    val resolutionTier: VideoResolutionTier,
    val videoSize: SizeSpec,
    val fps: Int,
    val codec: VideoCodecOption,
    val bitrateBps: Int,
    val hdrEnabled: Boolean,
    val stabilizationMode: VideoStabilizationMode,
    val adaptationNotes: List<String>,
    val flatLogConfig: FlatLogHardwareConfig? = null
)

class VideoProfileEngine(private val context: Context) {

    fun inspectCapabilities(
        cameraProfile: CameraHardwareProfile,
        cameraManager: CameraManager? = runCatching {
            context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
        }.getOrNull()
    ): VideoHardwareCapabilities {
        val codecList = runCatching { MediaCodecList(MediaCodecList.REGULAR_CODECS) }.getOrNull()
        val avcEncoders = findVideoEncoders(codecList, MediaFormat.MIMETYPE_VIDEO_AVC)
        val hevcEncoders = findVideoEncoders(codecList, MediaFormat.MIMETYPE_VIDEO_HEVC)

        val supportedCodecs = buildList {
            if (avcEncoders.isNotEmpty() || codecList == null) add(VideoCodecOption.H264)
            if (hevcEncoders.isNotEmpty()) add(VideoCodecOption.H265_HEVC)
        }.ifEmpty { listOf(VideoCodecOption.H264) }

        val supportsHdr10Encoder = hevcEncoders.any { info ->
            runCatching {
                val caps = info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_HEVC)
                caps.profileLevels.any {
                    it.profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10 ||
                        it.profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10 ||
                        it.profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10Plus
                }
            }.getOrDefault(false)
        }

        // Inspect actual Camera2 MediaRecorder output sizes and high-speed FPS ranges
        val characteristics = runCatching {
            cameraManager?.getCameraCharacteristics(cameraProfile.cameraId)
        }.getOrNull()
        val streamMap = characteristics?.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val recorderSizes = runCatching {
            streamMap?.getOutputSizes(MediaRecorder::class.java)?.map { SizeSpec(it.width, it.height) }
        }.getOrNull().orEmpty()

        val highSpeedFpsMap = mutableMapOf<SizeSpec, MutableSet<Int>>()
        if (streamMap != null) {
            runCatching {
                streamMap.highSpeedVideoSizes?.forEach { hsSize ->
                    val spec = SizeSpec(hsSize.width, hsSize.height)
                    streamMap.getHighSpeedVideoFpsRangesFor(hsSize)?.forEach { r ->
                        if (r.upper >= 60) {
                            highSpeedFpsMap.getOrPut(spec) { mutableSetOf() }.add(r.upper)
                        }
                    }
                }
            }
        }

        val cameraAeFps = cameraProfile.videoCapabilities.supportedFpsRanges.value
        val baseSupportedFps = buildSet {
            val maxAe = cameraAeFps.maxOfOrNull { it.max } ?: 30
            if (cameraAeFps.any { 24 in it.min..it.max } || maxAe >= 24) add(24)
            if (cameraAeFps.any { 25 in it.min..it.max } || maxAe >= 25) add(25)
            add(30)
            if (maxAe >= 60) add(60)
        }

        val cameraNumericId = cameraProfile.cameraId.toIntOrNull()
        val formats = mutableListOf<VideoFormatSupport>()

        for (tier in VideoResolutionTier.entries) {
            val matchedSize = pickMatchingRecorderSize(tier, recorderSizes, cameraProfile) ?: continue
            val avcCaps = avcEncoders.firstNotNullOfOrNull {
                runCatching { it.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC).videoCapabilities }.getOrNull()
            }
            val hevcCaps = hevcEncoders.firstNotNullOfOrNull {
                runCatching { it.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_HEVC).videoCapabilities }.getOrNull()
            }

            val sizeOkInAvc = avcCaps?.isSizeSupported(matchedSize.width, matchedSize.height) ?: (tier.nominalHeight <= 2160)
            val sizeOkInHevc = hevcCaps?.isSizeSupported(matchedSize.width, matchedSize.height) ?: false
            if (!sizeOkInAvc && !sizeOkInHevc) continue

            val tierFps = mutableSetOf<Int>()
            baseSupportedFps.forEach { fps ->
                val encoderAllows = (sizeOkInAvc && (avcCaps?.areSizeAndRateSupported(matchedSize.width, matchedSize.height, fps.toDouble()) ?: true)) ||
                    (sizeOkInHevc && (hevcCaps?.areSizeAndRateSupported(matchedSize.width, matchedSize.height, fps.toDouble()) ?: false))
                if (encoderAllows) {
                    val camcorderOk = checkCamcorderSupport(cameraNumericId, tier, fps)
                    if (camcorderOk || fps <= 30 || (cameraAeFps.any { it.max >= fps })) {
                        tierFps += fps
                    }
                }
            }

            // Include high-speed slow-motion FPS if supported for this size
            highSpeedFpsMap[matchedSize]?.forEach { hsFps ->
                val encoderAllows = (sizeOkInAvc && (avcCaps?.areSizeAndRateSupported(matchedSize.width, matchedSize.height, hsFps.toDouble()) ?: false)) ||
                    (sizeOkInHevc && (hevcCaps?.areSizeAndRateSupported(matchedSize.width, matchedSize.height, hsFps.toDouble()) ?: false))
                if (encoderAllows) {
                    tierFps += hsFps
                }
            }

            if (tierFps.isEmpty()) continue
            val sortedFps = tierFps.sorted()
            val maxFps = sortedFps.max()
            formats += VideoFormatSupport(
                tier = tier,
                actualSize = matchedSize,
                supportedFps = sortedFps,
                recommendedBitrateBps = computeRecommendedBitrate(tier, maxFps.coerceAtMost(60), sizeOkInHevc),
                supportsHevc = sizeOkInHevc,
                supportsHdr10 = sizeOkInHevc && supportsHdr10Encoder && tier.nominalHeight >= 1080
            )
        }

        // Guarantee at least 1080p30 or 720p30 entry if HAL did not expose MediaRecorder sizes on emulator
        if (formats.isEmpty()) {
            val fallbackSize = cameraProfile.videoCapabilities.maxVideoSize.value ?: SizeSpec(1920, 1080)
            val fallbackTier = if (fallbackSize.height >= 1080) VideoResolutionTier.FHD_1080P else VideoResolutionTier.HD_720P
            formats += VideoFormatSupport(
                tier = fallbackTier,
                actualSize = SizeSpec(fallbackTier.nominalWidth, fallbackTier.nominalHeight),
                supportedFps = listOf(24, 30),
                recommendedBitrateBps = computeRecommendedBitrate(fallbackTier, 30, false),
                supportsHevc = VideoCodecOption.H265_HEVC in supportedCodecs,
                supportsHdr10 = false
            )
        }

        val maxSlowMo = formats.flatMap { it.supportedFps }.maxOrNull() ?: 30
        val audioInfo = inspectAudioCapabilities()

        return VideoHardwareCapabilities(
            cameraId = cameraProfile.cameraId,
            formats = formats,
            supportedCodecs = supportedCodecs,
            supportsHdrVideo = formats.any { it.supportsHdr10 },
            supportsHighSpeedSlowMo = maxSlowMo >= 120,
            maxSlowMoFps = maxSlowMo,
            audioInputLabels = audioInfo.first,
            supportsStereoAudio = audioInfo.second,
            preferredSampleRateHz = audioInfo.third
        )
    }

    fun resolveCinemaProfile(
        profileId: CinemaProfileId,
        videoCaps: VideoHardwareCapabilities,
        cameraProfile: CameraHardwareProfile,
        requestedTierOverride: VideoResolutionTier? = null,
        requestedFpsOverride: Int? = null,
        requestedCodecOverride: VideoCodecOption? = null,
        requestedStabOverride: VideoStabilizationMode? = null
    ): ResolvedVideoConfig {
        val notes = mutableListOf<String>()
        val targetTier = requestedTierOverride ?: profileId.preferredTier
        val targetFps = requestedFpsOverride ?: profileId.preferredFps

        val format = videoCaps.bestFormatFor(targetTier, targetFps)
            ?: VideoFormatSupport(
                tier = VideoResolutionTier.FHD_1080P,
                actualSize = SizeSpec(1920, 1080),
                supportedFps = listOf(30),
                recommendedBitrateBps = 16_000_000,
                supportsHevc = false,
                supportsHdr10 = false
            )

        if (format.tier != targetTier) {
            notes += "${targetTier.label} unavailable — adapted to ${format.tier.label}"
        }

        val resolvedFps = when {
            targetFps in format.supportedFps -> targetFps
            else -> format.supportedFps.minByOrNull { kotlin.math.abs(it - targetFps) } ?: 30
        }
        if (resolvedFps != targetFps) {
            notes += "${targetFps}fps unavailable — adapted to ${resolvedFps}fps"
        }

        val desiredCodec = requestedCodecOverride
            ?: if (profileId.preferHevc) VideoCodecOption.H265_HEVC else VideoCodecOption.H264
        val resolvedCodec = if (desiredCodec == VideoCodecOption.H265_HEVC && format.supportsHevc) {
            VideoCodecOption.H265_HEVC
        } else {
            if (desiredCodec == VideoCodecOption.H265_HEVC) {
                notes += "H.265/HEVC unavailable — using H.264"
            }
            VideoCodecOption.H264
        }

        val hdrEnabled = profileId.preferHdr && format.supportsHdr10 && resolvedCodec == VideoCodecOption.H265_HEVC

        val supportedStabModes = VideoStabilizationEngine.detectSupportedModes(cameraProfile)
        val desiredStab = requestedStabOverride ?: profileId.preferredStab
        val resolvedStab = VideoStabilizationEngine.resolveMode(desiredStab, supportedStabModes)
        if (resolvedStab != desiredStab && desiredStab != VideoStabilizationMode.OFF) {
            notes += "${desiredStab.label} stab unavailable — using ${resolvedStab.label}"
        }

        val baseBitrate = computeRecommendedBitrate(
            tier = format.tier,
            fps = resolvedFps,
            isHevc = resolvedCodec == VideoCodecOption.H265_HEVC
        )
        val finalBitrate = (baseBitrate * profileId.bitrateMultiplier).toInt().coerceIn(4_000_000, 120_000_000)

        val flatLogConfig = if (profileId.isFlatLogProfile) {
            val resolvedFlat = resolveFlatLogHardwareConfig(cameraProfile)
            if (!resolvedFlat.useFlatLogCurve) {
                notes += "Contrast curve tonemap unsupported — using lowest available flat ISP settings"
            }
            resolvedFlat
        } else {
            null
        }

        return ResolvedVideoConfig(
            profileId = profileId,
            resolutionTier = format.tier,
            videoSize = format.actualSize,
            fps = resolvedFps,
            codec = resolvedCodec,
            bitrateBps = finalBitrate,
            hdrEnabled = hdrEnabled,
            stabilizationMode = resolvedStab,
            adaptationNotes = notes,
            flatLogConfig = flatLogConfig
        )
    }

    private fun pickMatchingRecorderSize(
        tier: VideoResolutionTier,
        recorderSizes: List<SizeSpec>,
        cameraProfile: CameraHardwareProfile
    ): SizeSpec? {
        val exact = recorderSizes.firstOrNull {
            (it.width == tier.nominalWidth && it.height == tier.nominalHeight) ||
                (it.height == tier.nominalWidth && it.width == tier.nominalHeight)
        }
        if (exact != null) return SizeSpec(maxOf(exact.width, exact.height), minOf(exact.width, exact.height))

        val maxVideo = cameraProfile.videoCapabilities.maxVideoSize.value
        if (recorderSizes.isEmpty() && maxVideo != null) {
            val maxLong = maxOf(maxVideo.width, maxVideo.height)
            val maxShort = minOf(maxVideo.width, maxVideo.height)
            if (maxLong >= tier.nominalWidth && maxShort >= tier.nominalHeight && tier != VideoResolutionTier.UHD_8K) {
                return SizeSpec(tier.nominalWidth, tier.nominalHeight)
            }
        }
        return null
    }

    @Suppress("DEPRECATION")
    private fun checkCamcorderSupport(cameraNumericId: Int?, tier: VideoResolutionTier, fps: Int): Boolean {
        if (cameraNumericId == null) return false
        val quality = when (tier) {
            VideoResolutionTier.HD_720P -> CamcorderProfile.QUALITY_720P
            VideoResolutionTier.FHD_1080P -> CamcorderProfile.QUALITY_1080P
            VideoResolutionTier.QHD_1440P -> CamcorderProfile.QUALITY_QHD
            VideoResolutionTier.UHD_4K -> CamcorderProfile.QUALITY_2160P
            VideoResolutionTier.UHD_8K -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) CamcorderProfile.QUALITY_8KUHD else return false
        }
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val profiles = CamcorderProfile.getAll(cameraNumericId.toString(), quality)
                profiles?.videoProfiles?.any { it.frameRate >= fps } ?: CamcorderProfile.hasProfile(cameraNumericId, quality)
            } else {
                CamcorderProfile.hasProfile(cameraNumericId, quality)
            }
        }.getOrDefault(false)
    }

    private fun findVideoEncoders(codecList: MediaCodecList?, mimeType: String): List<MediaCodecInfo> {
        if (codecList == null) return emptyList()
        return runCatching {
            codecList.codecInfos.filter { info ->
                info.isEncoder && info.supportedTypes.any { it.equals(mimeType, ignoreCase = true) }
            }
        }.getOrDefault(emptyList())
    }

    private fun inspectAudioCapabilities(): Triple<List<String>, Boolean, Int> {
        val am = runCatching { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }.getOrNull()
        val inputs = runCatching { am?.getDevices(AudioManager.GET_DEVICES_INPUTS)?.toList() }.getOrNull().orEmpty()
        val labels = inputs.mapNotNull { dev ->
            when (dev.type) {
                AudioDeviceInfo.TYPE_BUILTIN_MIC -> "Built-in Mic"
                AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Wired Headset"
                AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET -> "USB Audio"
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth Mic"
                else -> dev.productName?.toString()?.takeIf { it.isNotBlank() }
            }
        }.distinct().ifEmpty { listOf("Built-in Mic") }

        val supportsStereo = inputs.any { dev ->
            dev.channelCounts.any { it >= 2 }
        }
        val sampleRate = inputs.firstNotNullOfOrNull { dev ->
            when {
                48000 in dev.sampleRates -> 48000
                44100 in dev.sampleRates -> 44100
                else -> null
            }
        } ?: 48000
        return Triple(labels, supportsStereo, sampleRate)
    }

    companion object {
        val allCinemaProfiles: List<CinemaProfileId> = CinemaProfileId.entries

        fun computeRecommendedBitrate(
            tier: VideoResolutionTier,
            fps: Int,
            isHevc: Boolean
        ): Int {
            val base30Avc = when (tier) {
                VideoResolutionTier.HD_720P -> 8_000_000
                VideoResolutionTier.FHD_1080P -> 18_000_000
                VideoResolutionTier.QHD_1440P -> 30_000_000
                VideoResolutionTier.UHD_4K -> 52_000_000
                VideoResolutionTier.UHD_8K -> 95_000_000
            }
            val fpsScale = when {
                fps >= 120 -> 1.85f
                fps >= 60 -> 1.45f
                fps <= 25 -> 0.90f
                else -> 1.0f
            }
            val codecScale = if (isHevc) 0.78f else 1.0f
            return (base30Avc * fpsScale * codecScale).toInt()
        }

        fun formatBitrateMbps(bps: Int): String {
            val mbps = bps / 1_000_000f
            return if (mbps >= 10f) "${mbps.toInt()} Mbps" else String.format(java.util.Locale.US, "%.1f Mbps", mbps)
        }

        /**
         * Inspects [cameraProfile] to select the lowest hardware-supported tonemap, edge sharpening,
         * noise reduction, and color-matrix settings for Flat Log Video without forcing unsupported modes.
         */
        fun resolveFlatLogHardwareConfig(cameraProfile: CameraHardwareProfile): FlatLogHardwareConfig {
            val proc = cameraProfile.processingCapabilities
            val photo = cameraProfile.photoCapabilities

            val tonemapModes = proc.tonemapModes.value
            val useContrastCurve = tonemapModes.contains(CameraMetadata.TONEMAP_MODE_CONTRAST_CURVE)
            val tonemapMode = when {
                useContrastCurve -> CameraMetadata.TONEMAP_MODE_CONTRAST_CURVE
                tonemapModes.contains(CameraMetadata.TONEMAP_MODE_FAST) -> CameraMetadata.TONEMAP_MODE_FAST
                else -> tonemapModes.firstOrNull()
            }

            val edgeModes = proc.edgeModes.value
            val edgeMode = when {
                edgeModes.contains(CameraMetadata.EDGE_MODE_OFF) -> CameraMetadata.EDGE_MODE_OFF
                edgeModes.contains(CameraMetadata.EDGE_MODE_FAST) -> CameraMetadata.EDGE_MODE_FAST
                else -> edgeModes.firstOrNull()
            }

            val nrModes = proc.noiseReductionModes.value
            val nrMode = when {
                nrModes.contains(CameraMetadata.NOISE_REDUCTION_MODE_MINIMAL) -> CameraMetadata.NOISE_REDUCTION_MODE_MINIMAL
                nrModes.contains(CameraMetadata.NOISE_REDUCTION_MODE_OFF) -> CameraMetadata.NOISE_REDUCTION_MODE_OFF
                nrModes.contains(CameraMetadata.NOISE_REDUCTION_MODE_FAST) -> CameraMetadata.NOISE_REDUCTION_MODE_FAST
                else -> nrModes.firstOrNull()
            }

            val useFlatColorMatrix = photo.manualPostProcessing.value

            val activeParts = buildList {
                if (useContrastCurve) add("Log Curve")
                if (edgeMode == CameraMetadata.EDGE_MODE_OFF) add("Edge 0")
                if (useFlatColorMatrix) add("Flat Sat")
            }
            val label = if (activeParts.isEmpty()) "Flat ISP" else activeParts.joinToString(" · ")

            return FlatLogHardwareConfig(
                tonemapMode = tonemapMode,
                useFlatLogCurve = useContrastCurve,
                edgeMode = edgeMode,
                noiseReductionMode = nrMode,
                useFlatColorMatrix = useFlatColorMatrix,
                summaryLabel = label
            )
        }

        /**
         * Computes a visually constant-apparent-speed exponential Dolly Zoom ratio for normalized
         * [progress] in `[0f, 1f]`, strictly clamped to the sensor's real `[minZoom, maxZoom]` bounds.
         */
        fun computeDollyZoomRatio(
            progress: Float,
            direction: DollyZoomDirection,
            minZoom: Float,
            maxZoom: Float
        ): Float {
            val safeMin = minZoom.coerceAtLeast(0.5f)
            val safeMax = maxZoom.coerceAtLeast(safeMin)
            if (safeMax - safeMin < 0.05f) return safeMin

            val p = progress.coerceIn(0f, 1f)
            val start = if (direction == DollyZoomDirection.ZOOM_IN) safeMin else safeMax
            val end = if (direction == DollyZoomDirection.ZOOM_IN) safeMax else safeMin
            val ratio = start.toDouble() * Math.pow((end / start).toDouble(), p.toDouble())
            return ratio.toFloat().coerceIn(safeMin, safeMax)
        }
    }
}
