package com.example.camera

import android.hardware.camera2.CameraMetadata
import com.example.hardware.AspectRatioMode
import com.example.hardware.CameraCompatibilityEngine
import com.example.hardware.CameraHardwareProfile
import com.example.hardware.CameraRequestedSettings
import com.example.hardware.DeviceCapabilityMatrix
import com.example.hardware.FlashMode
import com.example.processing.FilmGradeStyle
import com.example.processing.LayerAExtensionPreference
import com.example.processing.PostProcessRecipe
import com.example.processing.SensorProcessingConfig
import com.example.processing.SpotColorHue
import kotlin.math.roundToInt

enum class ShotCategory(val label: String) {
    PEOPLE("People"),
    WILDLIFE_PETS("Wildlife & Pets"),
    CREATIVE("Creative"),
    NIGHT_SKY("Night & Sky"),
    LANDSCAPE_CITY("Landscape & City"),
    LIFESTYLE("Lifestyle")
}

enum class ShotModifier(val label: String) {
    BOKEH("Bokeh"),
    HANDHELD("Handheld"),
    TRIPOD("Tripod"),
    POSE_GUIDE("Pose Guide"),
    CROP_9_16("9:16 Crop"),
    DIRECT_FLASH("Direct Flash"),
    GOLDEN_HOUR("Golden Hour"),
    SHUTTER_DRAG("Shutter Drag")
}

enum class ShotGuideOverlay(val label: String) {
    NONE("None"),
    RULE_OF_THIRDS("3×3"),
    GOLDEN_RATIO("Golden"),
    SOCIAL_SAFE_9_16("9:16 Safe"),
    ARCHITECTURAL_VERTICAL("Verticals"),
    LOW_ANGLE_REFLECTION("Reflection"),
    DOCUMENT_FRAME("Document"),
    TILT_SHIFT_BAND("Tilt-Shift"),
    DOLLY_CENTER_FRAME("Dolly Ref")
}

enum class ShotFocusPreference {
    AUTO_CONTINUOUS,
    FACE_PRIORITY,
    MACRO_CLOSE,
    INFINITY_DEEP
}

enum class ShotCompatibilityLevel(val label: String) {
    OPTIMAL("OPTIMAL"),
    ADAPTED("ADAPTED"),
    LIMITED("LIMITED")
}

enum class ShotIconKey {
    PORTRAIT,
    WEDDING,
    EDITORIAL,
    GROUP_SELFIE,
    SILHOUETTE,
    STREET,
    BIRD,
    WILDLIFE,
    PETS,
    SPORTS,
    MACRO,
    SPIDERWEB,
    DIGICAM,
    MOTION_BLUR,
    FILM_ANALOG,
    FLATLAY,
    FOOD,
    LIGHT_TRAIL,
    MILKY_WAY,
    MOON,
    FIREWORKS,
    CONCERT,
    BLUE_HOUR,
    SUNSET,
    LANDSCAPE,
    WATER,
    ARCHITECTURE,
    RAIN,
    VLOG,
    DOCUMENT,
    TIMELAPSE,
    STAR_TRAILS,
    LIGHT_PAINTING,
    CROWD_GHOSTING,
    TILT_SHIFT,
    SPOT_COLOR
}

data class ShotPresetSpec(
    val id: String,
    val number: Int,
    val name: String,
    val category: ShotCategory,
    val iconKey: ShotIconKey,
    val description: String,
    val oneLineTip: String,
    val requiredCapabilities: List<String> = emptyList(),
    val optionalCapabilities: List<String> = emptyList(),
    val targetShutterMinNs: Long? = null,
    val targetShutterMaxNs: Long? = null,
    val preferredShutterNs: Long? = null,
    val preferredIso: Int? = null,
    val maxIsoHint: Int? = null,
    val targetEvStops: Float = 0f,
    val preferredAwbMode: Int = CameraMetadata.CONTROL_AWB_MODE_AUTO,
    val focusPreference: ShotFocusPreference = ShotFocusPreference.AUTO_CONTINUOUS,
    val preferUltrawide: Boolean = false,
    val preferTelephotoZoom: Float? = null,
    val preferFrontCamera: Boolean = false,
    val defaultFlashMode: FlashMode = FlashMode.OFF,
    val preferOis: Boolean = true,
    val preferFaceDetection: Boolean = false,
    val extensionPreference: LayerAExtensionPreference = LayerAExtensionPreference.NONE,
    val aspectRatioGuide: AspectRatioMode = AspectRatioMode.RATIO_4_3,
    val guideOverlay: ShotGuideOverlay = ShotGuideOverlay.RULE_OF_THIRDS,
    val postProcessRecipe: PostProcessRecipe = PostProcessRecipe(),
    val recommendedModifiers: Set<ShotModifier> = emptySet(),
    val defaultActiveModifiers: Set<ShotModifier> = emptySet(),
    val defaultTimerSeconds: Int = 0,
    val isDocumentScan: Boolean = false,
    val isTimelapse: Boolean = false,
    val timelapseIntervalSec: Int = 3,
    val isLightenStack: Boolean = false,
    val stackIntervalSec: Int = 1,
    val preferAfLock: Boolean = false,
    val supportsSpotColorHue: Boolean = false
)

data class ShotCompatibilityAssessment(
    val preset: ShotPresetSpec,
    val level: ShotCompatibilityLevel,
    val notes: List<String>
)

data class ModifierToggleOutcome(
    val activeModifiers: Set<ShotModifier>,
    val toastMessage: String? = null
)

data class ResolvedShotConfiguration(
    val preset: ShotPresetSpec,
    val activeModifiers: Set<ShotModifier>,
    val disabledModifiers: Map<ShotModifier, String>,
    val settings: CameraRequestedSettings,
    val sensorProcessing: SensorProcessingConfig,
    val postProcessRecipe: PostProcessRecipe,
    val extensionPreference: LayerAExtensionPreference,
    val guideOverlay: ShotGuideOverlay,
    val showLevelIndicator: Boolean,
    val recommendedTimerSeconds: Int,
    val compatibility: ShotCompatibilityAssessment,
    val adaptationSummary: String?
)

object ShotPresetEngine {

    private val shutterDragBlockedShots = setOf(
        "birds_in_flight",
        "sports_action",
        "wildlife",
        "pets"
    )

    private val directFlashBlockedShots = setOf(
        "light_trail",
        "milky_way",
        "fireworks",
        "moon",
        "star_trails",
        "light_painting"
    )

    val allPresets: List<ShotPresetSpec> = listOf(
        // ==================== PEOPLE (1-6) ====================
        ShotPresetSpec(
            id = "portrait",
            number = 1,
            name = "Portrait",
            category = ShotCategory.PEOPLE,
            iconKey = ShotIconKey.PORTRAIT,
            description = "Natural skin tones with gentle bokeh separation and face-priority metering.",
            oneLineTip = "Step back slightly and zoom to 2x for natural facial proportions.",
            optionalCapabilities = listOf("BOKEH_EXT", "TELEPHOTO", "FACE_DETECT"),
            preferredAwbMode = CameraMetadata.CONTROL_AWB_MODE_AUTO,
            focusPreference = ShotFocusPreference.FACE_PRIORITY,
            preferTelephotoZoom = 2.0f,
            preferFaceDetection = true,
            extensionPreference = LayerAExtensionPreference.BOKEH,
            aspectRatioGuide = AspectRatioMode.RATIO_4_3,
            guideOverlay = ShotGuideOverlay.RULE_OF_THIRDS,
            postProcessRecipe = PostProcessRecipe(contrast = 0.06f, highlights = -0.08f, shadows = 0.08f, vibrance = 0.08f),
            recommendedModifiers = setOf(ShotModifier.BOKEH, ShotModifier.POSE_GUIDE, ShotModifier.GOLDEN_HOUR)
        ),
        ShotPresetSpec(
            id = "wedding_candid",
            number = 2,
            name = "Wedding Candid",
            category = ShotCategory.PEOPLE,
            iconKey = ShotIconKey.WEDDING,
            description = "Fast unposed moments preserving highlights in bright attire and warm ambient light.",
            oneLineTip = "Keep shutter quick to freeze emotion without losing ambient glow.",
            optionalCapabilities = listOf("MANUAL_SENSOR", "OIS", "FACE_DETECT"),
            targetShutterMinNs = 2_000_000L, // 1/500s
            targetShutterMaxNs = 8_000_000L, // 1/125s
            preferredShutterNs = 4_000_000L, // 1/250s
            targetEvStops = -0.3f,
            focusPreference = ShotFocusPreference.FACE_PRIORITY,
            preferFaceDetection = true,
            extensionPreference = LayerAExtensionPreference.HDR,
            aspectRatioGuide = AspectRatioMode.RATIO_4_3,
            guideOverlay = ShotGuideOverlay.RULE_OF_THIRDS,
            postProcessRecipe = PostProcessRecipe(temperature = 0.10f, highlights = -0.15f, shadows = 0.12f, vibrance = 0.06f),
            recommendedModifiers = setOf(ShotModifier.HANDHELD, ShotModifier.BOKEH, ShotModifier.GOLDEN_HOUR)
        ),
        ShotPresetSpec(
            id = "editorial_vogue",
            number = 3,
            name = "Editorial Vogue",
            category = ShotCategory.PEOPLE,
            iconKey = ShotIconKey.EDITORIAL,
            description = "High-fashion tonal contrast, controlled highlights, and sculptural framing.",
            oneLineTip = "Angle your subject 45° to directional side light for magazine drama.",
            optionalCapabilities = listOf("RAW", "MANUAL_SENSOR"),
            targetEvStops = -0.3f,
            focusPreference = ShotFocusPreference.FACE_PRIORITY,
            preferTelephotoZoom = 2.0f,
            preferFaceDetection = true,
            aspectRatioGuide = AspectRatioMode.RATIO_4_3,
            guideOverlay = ShotGuideOverlay.GOLDEN_RATIO,
            postProcessRecipe = PostProcessRecipe(
                contrast = 0.22f,
                highlights = -0.18f,
                blacks = -0.10f,
                saturation = -0.12f,
                sharpness = 0.25f,
                vignette = -0.18f
            ),
            recommendedModifiers = setOf(ShotModifier.POSE_GUIDE, ShotModifier.DIRECT_FLASH, ShotModifier.BOKEH)
        ),
        ShotPresetSpec(
            id = "group_selfie",
            number = 4,
            name = "Group Selfie",
            category = ShotCategory.PEOPLE,
            iconKey = ShotIconKey.GROUP_SELFIE,
            description = "3-second timer with face-priority metering and wide framing for everyone in frame.",
            oneLineTip = "Hold steady during the 3s countdown and keep faces near center third.",
            optionalCapabilities = listOf("FRONT_CAMERA", "ULTRAWIDE", "FACE_DETECT"),
            focusPreference = ShotFocusPreference.FACE_PRIORITY,
            preferUltrawide = true,
            preferFrontCamera = true,
            preferFaceDetection = true,
            aspectRatioGuide = AspectRatioMode.RATIO_4_3,
            guideOverlay = ShotGuideOverlay.RULE_OF_THIRDS,
            defaultTimerSeconds = 3,
            recommendedModifiers = setOf(ShotModifier.HANDHELD, ShotModifier.POSE_GUIDE)
        ),
        ShotPresetSpec(
            id = "silhouette",
            number = 5,
            name = "Silhouette",
            category = ShotCategory.PEOPLE,
            iconKey = ShotIconKey.SILHOUETTE,
            description = "Meters for the bright sky at -1.5 EV to carve crisp dark foreground shapes.",
            oneLineTip = "Place your subject directly against the brightest part of the sky.",
            optionalCapabilities = listOf("EV_COMP"),
            targetEvStops = -1.5f,
            preferredAwbMode = CameraMetadata.CONTROL_AWB_MODE_DAYLIGHT,
            focusPreference = ShotFocusPreference.AUTO_CONTINUOUS,
            aspectRatioGuide = AspectRatioMode.RATIO_16_9,
            guideOverlay = ShotGuideOverlay.RULE_OF_THIRDS,
            postProcessRecipe = PostProcessRecipe(contrast = 0.25f, shadows = -0.30f, blacks = -0.25f, vibrance = 0.15f),
            recommendedModifiers = setOf(ShotModifier.GOLDEN_HOUR, ShotModifier.POSE_GUIDE)
        ),
        ShotPresetSpec(
            id = "street_candid",
            number = 6,
            name = "Street Candid",
            category = ShotCategory.PEOPLE,
            iconKey = ShotIconKey.STREET,
            description = "Snappy ~1/500s shutter and continuous AF for decisive urban moments.",
            oneLineTip = "Anticipate pedestrians entering pockets of clean light.",
            optionalCapabilities = listOf("MANUAL_SENSOR", "OIS"),
            targetShutterMinNs = 1_000_000L, // 1/1000s
            targetShutterMaxNs = 2_500_000L, // 1/400s
            preferredShutterNs = 2_000_000L, // 1/500s
            targetEvStops = -0.3f,
            focusPreference = ShotFocusPreference.AUTO_CONTINUOUS,
            aspectRatioGuide = AspectRatioMode.RATIO_4_3,
            guideOverlay = ShotGuideOverlay.RULE_OF_THIRDS,
            postProcessRecipe = PostProcessRecipe(contrast = 0.14f, sharpness = 0.20f, blacks = -0.08f),
            recommendedModifiers = setOf(ShotModifier.HANDHELD, ShotModifier.SHUTTER_DRAG)
        ),

        // ==================== WILDLIFE & PETS (7-10) ====================
        ShotPresetSpec(
            id = "birds_in_flight",
            number = 7,
            name = "Birds in Flight",
            category = ShotCategory.WILDLIFE_PETS,
            iconKey = ShotIconKey.BIRD,
            description = "Ultra-fast >= 1/2000s shutter to freeze rapid wingbeats with continuous tracking.",
            oneLineTip = "Pan smoothly with wing movement in bright daylight for crisp feathers.",
            requiredCapabilities = listOf("MANUAL_SENSOR"),
            optionalCapabilities = listOf("TELEPHOTO", "OIS"),
            targetShutterMinNs = 100_000L,
            targetShutterMaxNs = 500_000L, // <= 1/2000s
            preferredShutterNs = 500_000L, // 1/2000s
            focusPreference = ShotFocusPreference.AUTO_CONTINUOUS,
            preferTelephotoZoom = 3.0f,
            aspectRatioGuide = AspectRatioMode.RATIO_4_3,
            guideOverlay = ShotGuideOverlay.RULE_OF_THIRDS,
            recommendedModifiers = setOf(ShotModifier.HANDHELD)
        ),
        ShotPresetSpec(
            id = "wildlife",
            number = 8,
            name = "Wildlife",
            category = ShotCategory.WILDLIFE_PETS,
            iconKey = ShotIconKey.WILDLIFE,
            description = ">= 1/1000s shutter with continuous AF and optical reach for unpredictable motion.",
            oneLineTip = "Keep optical zoom steady and leave breathing room in the direction of gaze.",
            requiredCapabilities = listOf("MANUAL_SENSOR"),
            optionalCapabilities = listOf("TELEPHOTO", "OIS"),
            targetShutterMinNs = 200_000L,
            targetShutterMaxNs = 1_000_000L, // <= 1/1000s
            preferredShutterNs = 1_000_000L, // 1/1000s
            focusPreference = ShotFocusPreference.AUTO_CONTINUOUS,
            preferTelephotoZoom = 2.5f,
            aspectRatioGuide = AspectRatioMode.RATIO_4_3,
            guideOverlay = ShotGuideOverlay.RULE_OF_THIRDS,
            recommendedModifiers = setOf(ShotModifier.HANDHELD, ShotModifier.TRIPOD)
        ),
        ShotPresetSpec(
            id = "pets",
            number = 9,
            name = "Pets",
            category = ShotCategory.WILDLIFE_PETS,
            iconKey = ShotIconKey.PETS,
            description = "Fast ~1/800s shutter with subject AF to capture playful movement without blur.",
            oneLineTip = "Drop down to your pet's eye level for an intimate, expressive perspective.",
            optionalCapabilities = listOf("MANUAL_SENSOR", "FACE_DETECT"),
            targetShutterMinNs = 500_000L,
            targetShutterMaxNs = 2_000_000L,
            preferredShutterNs = 1_250_000L, // 1/800s
            focusPreference = ShotFocusPreference.FACE_PRIORITY,
            preferFaceDetection = true,
            aspectRatioGuide = AspectRatioMode.RATIO_4_3,
            guideOverlay = ShotGuideOverlay.RULE_OF_THIRDS,
            recommendedModifiers = setOf(ShotModifier.HANDHELD, ShotModifier.BOKEH)
        ),
        ShotPresetSpec(
            id = "sports_action",
            number = 10,
            name = "Sports & Action",
            category = ShotCategory.WILDLIFE_PETS,
            iconKey = ShotIconKey.SPORTS,
            description = ">= 1/1000s freeze-action shutter calibrated for fast athletes and peak motion.",
            oneLineTip = "Pre-frame the peak action zone and tap shutter a split second early.",
            requiredCapabilities = listOf("MANUAL_SENSOR"),
            optionalCapabilities = listOf("OIS", "TELEPHOTO"),
            targetShutterMinNs = 100_000L,
            targetShutterMaxNs = 1_000_000L, // <= 1/1000s
            preferredShutterNs = 800_000L, // 1/1250s
            focusPreference = ShotFocusPreference.AUTO_CONTINUOUS,
            aspectRatioGuide = AspectRatioMode.RATIO_16_9,
            guideOverlay = ShotGuideOverlay.RULE_OF_THIRDS,
            recommendedModifiers = setOf(ShotModifier.HANDHELD)
        ),

        // ==================== CREATIVE (11-17) ====================
        ShotPresetSpec(
            id = "macro_insect",
            number = 11,
            name = "Macro Insect",
            category = ShotCategory.CREATIVE,
            iconKey = ShotIconKey.MACRO,
            description = "Close-focus lock with fast shutter and focus peaking for tiny moving details.",
            oneLineTip = "Rock slightly forward/back until amber focus peaking lights up the eyes.",
            optionalCapabilities = listOf("MANUAL_FOCUS", "MANUAL_SENSOR"),
            preferredShutterNs = 2_000_000L, // 1/500s
            focusPreference = ShotFocusPreference.MACRO_CLOSE,
            aspectRatioGuide = AspectRatioMode.RATIO_4_3,
            guideOverlay = ShotGuideOverlay.GOLDEN_RATIO,
            postProcessRecipe = PostProcessRecipe(sharpness = 0.30f, contrast = 0.10f),
            recommendedModifiers = setOf(ShotModifier.HANDHELD, ShotModifier.DIRECT_FLASH)
        ),
        ShotPresetSpec(
            id = "spiderweb",
            number = 12,
            name = "Spiderweb",
            category = ShotCategory.CREATIVE,
            iconKey = ShotIconKey.SPIDERWEB,
            description = "High-contrast macro focus and slight underexposure to make fine silk glow.",
            oneLineTip = "Position dark foliage behind the backlit web so dew drops pop.",
            optionalCapabilities = listOf("MANUAL_FOCUS", "EV_COMP"),
            targetEvStops = -0.7f,
            focusPreference = ShotFocusPreference.MACRO_CLOSE,
            aspectRatioGuide = AspectRatioMode.RATIO_4_3,
            guideOverlay = ShotGuideOverlay.GOLDEN_RATIO,
            postProcessRecipe = PostProcessRecipe(contrast = 0.24f, highlights = 0.12f, shadows = -0.18f, sharpness = 0.35f),
            recommendedModifiers = setOf(ShotModifier.GOLDEN_HOUR, ShotModifier.HANDHELD)
        ),
        ShotPresetSpec(
            id = "digicam_90s",
            number = 13,
            name = "90s Digicam",
            category = ShotCategory.CREATIVE,
            iconKey = ShotIconKey.DIGICAM,
            description = "Punchy nostalgic CCD tone curve, subtle chroma crunch, and direct flash look.",
            oneLineTip = "Use Direct Flash at close range indoors for authentic point-and-shoot snap.",
            optionalCapabilities = listOf("FLASH"),
            defaultFlashMode = FlashMode.ON,
            focusPreference = ShotFocusPreference.AUTO_CONTINUOUS,
            aspectRatioGuide = AspectRatioMode.RATIO_4_3,
            guideOverlay = ShotGuideOverlay.NONE,
            postProcessRecipe = PostProcessRecipe(
                contrast = 0.18f,
                saturation = 0.16f,
                sharpness = 0.28f,
                filmGrain = 0.22f,
                vignette = -0.22f,
                filmGrade = FilmGradeStyle.DIGICAM_90S
            ),
            recommendedModifiers = setOf(ShotModifier.DIRECT_FLASH, ShotModifier.HANDHELD)
        ),
        ShotPresetSpec(
            id = "motion_blur",
            number = 14,
            name = "Motion Blur",
            category = ShotCategory.CREATIVE,
            iconKey = ShotIconKey.MOTION_BLUR,
            description = "1/8s–1/15s slow shutter for expressive panning streaks and kinetic energy.",
            oneLineTip = "Pan horizontally at the exact speed of your subject while firing.",
            requiredCapabilities = listOf("MANUAL_SENSOR"),
            targetShutterMinNs = 66_666_667L, // 1/15s
            targetShutterMaxNs = 125_000_000L, // 1/8s
            preferredShutterNs = 100_000_000L, // 1/10s
            focusPreference = ShotFocusPreference.AUTO_CONTINUOUS,
            aspectRatioGuide = AspectRatioMode.RATIO_16_9,
            guideOverlay = ShotGuideOverlay.RULE_OF_THIRDS,
            recommendedModifiers = setOf(ShotModifier.SHUTTER_DRAG, ShotModifier.HANDHELD)
        ),
        ShotPresetSpec(
            id = "film_analog",
            number = 15,
            name = "Film Analog",
            category = ShotCategory.CREATIVE,
            iconKey = ShotIconKey.FILM_ANALOG,
            description = "Non-destructive 35mm warm color matrix, rolled highlights, and organic film grain.",
            oneLineTip = "Expose slightly for the shadows to get rich warm Kodak-style midtones.",
            optionalCapabilities = listOf("RAW"),
            targetEvStops = 0.3f,
            focusPreference = ShotFocusPreference.AUTO_CONTINUOUS,
            aspectRatioGuide = AspectRatioMode.RATIO_4_3,
            guideOverlay = ShotGuideOverlay.RULE_OF_THIRDS,
            postProcessRecipe = PostProcessRecipe(
                temperature = 0.16f,
                contrast = 0.08f,
                highlights = -0.14f,
                shadows = 0.12f,
                blacks = 0.06f,
                filmGrain = 0.34f,
                vignette = -0.14f,
                filmGrade = FilmGradeStyle.ANALOG_WARM
            ),
            recommendedModifiers = setOf(ShotModifier.GOLDEN_HOUR, ShotModifier.HANDHELD)
        ),
        ShotPresetSpec(
            id = "product_flatlay",
            number = 16,
            name = "Product Flatlay",
            category = ShotCategory.CREATIVE,
            iconKey = ShotIconKey.FLATLAY,
            description = "Neutral color balance, sharp edge rendition, and pitch-level overhead guidance.",
            oneLineTip = "Point straight down until the horizon level aligns in amber.",
            optionalCapabilities = listOf("OIS"),
            preferredAwbMode = CameraMetadata.CONTROL_AWB_MODE_DAYLIGHT,
            focusPreference = ShotFocusPreference.AUTO_CONTINUOUS,
            aspectRatioGuide = AspectRatioMode.RATIO_4_3,
            guideOverlay = ShotGuideOverlay.RULE_OF_THIRDS,
            postProcessRecipe = PostProcessRecipe(contrast = 0.10f, whites = 0.10f, sharpness = 0.25f),
            recommendedModifiers = setOf(ShotModifier.TRIPOD, ShotModifier.CROP_9_16)
        ),
        ShotPresetSpec(
            id = "food",
            number = 17,
            name = "Food",
            category = ShotCategory.CREATIVE,
            iconKey = ShotIconKey.FOOD,
            description = "Appetizing warm white balance, close focus, and appetizing texture vibrance.",
            oneLineTip = "Shoot beside window light at 45° or top-down and avoid harsh overhead flash.",
            optionalCapabilities = listOf("MANUAL_FOCUS", "BOKEH_EXT"),
            preferredAwbMode = CameraMetadata.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT,
            focusPreference = ShotFocusPreference.MACRO_CLOSE,
            aspectRatioGuide = AspectRatioMode.RATIO_4_3,
            guideOverlay = ShotGuideOverlay.GOLDEN_RATIO,
            postProcessRecipe = PostProcessRecipe(
                temperature = 0.18f,
                vibrance = 0.20f,
                shadows = 0.10f,
                sharpness = 0.20f
            ),
            recommendedModifiers = setOf(ShotModifier.BOKEH, ShotModifier.HANDHELD)
        ),

        // ==================== NIGHT & SKY (18-24) ====================
        ShotPresetSpec(
            id = "light_trail",
            number = 18,
            name = "Light Trail",
            category = ShotCategory.NIGHT_SKY,
            iconKey = ShotIconKey.LIGHT_TRAIL,
            description = "2–6s shutter, base ISO, infinity focus, and flash off for silky traffic ribbons.",
            oneLineTip = "Mount on a tripod and trigger just as headlights enter the frame.",
            requiredCapabilities = listOf("MANUAL_SENSOR"),
            optionalCapabilities = listOf("MANUAL_FOCUS", "RAW"),
            targetShutterMinNs = 2_000_000_000L, // 2s
            targetShutterMaxNs = 6_000_000_000L, // 6s
            preferredShutterNs = 4_000_000_000L, // 4s
            preferredIso = 100,
            focusPreference = ShotFocusPreference.INFINITY_DEEP,
            defaultFlashMode = FlashMode.OFF,
            aspectRatioGuide = AspectRatioMode.RATIO_16_9,
            guideOverlay = ShotGuideOverlay.RULE_OF_THIRDS,
            defaultTimerSeconds = 3,
            recommendedModifiers = setOf(ShotModifier.TRIPOD, ShotModifier.SHUTTER_DRAG)
        ),
        ShotPresetSpec(
            id = "milky_way",
            number = 19,
            name = "Milky Way",
            category = ShotCategory.NIGHT_SKY,
            iconKey = ShotIconKey.MILKY_WAY,
            description = "15–20s astro exposure (clamped to sensor max), infinity focus, and RAW preferred.",
            oneLineTip = "Tripod required — move away from city glare and use the 3s timer to prevent shake.",
            requiredCapabilities = listOf("MANUAL_SENSOR"),
            optionalCapabilities = listOf("MANUAL_FOCUS", "RAW", "NIGHT_EXT"),
            targetShutterMinNs = 15_000_000_000L, // 15s
            targetShutterMaxNs = 20_000_000_000L, // 20s
            preferredShutterNs = 18_000_000_000L, // 18s (clamped strictly to sensor/frame limit!)
            preferredIso = 1600,
            focusPreference = ShotFocusPreference.INFINITY_DEEP,
            defaultFlashMode = FlashMode.OFF,
            extensionPreference = LayerAExtensionPreference.NIGHT,
            aspectRatioGuide = AspectRatioMode.RATIO_4_3,
            guideOverlay = ShotGuideOverlay.NONE,
            defaultTimerSeconds = 3,
            recommendedModifiers = setOf(ShotModifier.TRIPOD)
        ),
        ShotPresetSpec(
            id = "moon",
            number = 20,
            name = "Moon",
            category = ShotCategory.NIGHT_SKY,
            iconKey = ShotIconKey.MOON,
            description = "Max useful optical reach, ~ -1 EV, and 1/250s shutter to preserve lunar craters.",
            oneLineTip = "The moon is sunlit — keep shutter fast and avoid blowing out highlights.",
            optionalCapabilities = listOf("MANUAL_SENSOR", "TELEPHOTO", "MANUAL_FOCUS"),
            targetShutterMinNs = 2_000_000L,
            targetShutterMaxNs = 8_000_000L,
            preferredShutterNs = 4_000_000L, // 1/250s
            preferredIso = 100,
            targetEvStops = -1.0f,
            focusPreference = ShotFocusPreference.INFINITY_DEEP,
            preferTelephotoZoom = 5.0f,
            defaultFlashMode = FlashMode.OFF,
            aspectRatioGuide = AspectRatioMode.RATIO_4_3,
            guideOverlay = ShotGuideOverlay.NONE,
            postProcessRecipe = PostProcessRecipe(contrast = 0.20f, highlights = -0.20f, sharpness = 0.35f),
            recommendedModifiers = setOf(ShotModifier.TRIPOD)
        ),
        ShotPresetSpec(
            id = "fireworks",
            number = 21,
            name = "Fireworks",
            category = ShotCategory.NIGHT_SKY,
            iconKey = ShotIconKey.FIREWORKS,
            description = "2–4s long shutter at ISO 100 and infinity focus to trace bursting arcs cleanly.",
            oneLineTip = "Stabilize on a tripod and press shutter right as the shell launches upward.",
            requiredCapabilities = listOf("MANUAL_SENSOR"),
            optionalCapabilities = listOf("MANUAL_FOCUS"),
            targetShutterMinNs = 2_000_000_000L,
            targetShutterMaxNs = 4_000_000_000L,
            preferredShutterNs = 3_000_000_000L,
            preferredIso = 100,
            focusPreference = ShotFocusPreference.INFINITY_DEEP,
            defaultFlashMode = FlashMode.OFF,
            aspectRatioGuide = AspectRatioMode.RATIO_4_3,
            guideOverlay = ShotGuideOverlay.RULE_OF_THIRDS,
            recommendedModifiers = setOf(ShotModifier.TRIPOD)
        ),
        ShotPresetSpec(
            id = "concert_lowlight",
            number = 22,
            name = "Concert Low-Light",
            category = ShotCategory.NIGHT_SKY,
            iconKey = ShotIconKey.CONCERT,
            description = "ISO-boosted ~1/60s stage metering protecting bright spotlights from clipping.",
            oneLineTip = "Tap on the performer's lit face to prevent stage beams from overexposing.",
            optionalCapabilities = listOf("MANUAL_SENSOR", "OIS", "NIGHT_EXT"),
            targetShutterMinNs = 8_000_000L,
            targetShutterMaxNs = 20_000_000L,
            preferredShutterNs = 16_666_667L, // 1/60s
            preferredIso = 1600,
            targetEvStops = -0.7f,
            focusPreference = ShotFocusPreference.FACE_PRIORITY,
            preferFaceDetection = true,
            extensionPreference = LayerAExtensionPreference.NIGHT,
            aspectRatioGuide = AspectRatioMode.RATIO_4_3,
            guideOverlay = ShotGuideOverlay.RULE_OF_THIRDS,
            postProcessRecipe = PostProcessRecipe(highlights = -0.22f, noiseReduction = 0.25f, contrast = 0.12f),
            recommendedModifiers = setOf(ShotModifier.HANDHELD)
        ),
        ShotPresetSpec(
            id = "blue_hour",
            number = 23,
            name = "Blue Hour",
            category = ShotCategory.NIGHT_SKY,
            iconKey = ShotIconKey.BLUE_HOUR,
            description = "Balanced twilight exposures capturing deep cobalt skies and warm city tungsten.",
            oneLineTip = "Shoot 15–30 minutes after sunset when sky brightness matches streetlights.",
            optionalCapabilities = listOf("OIS", "NIGHT_EXT", "RAW"),
            targetEvStops = -0.3f,
            preferredAwbMode = CameraMetadata.CONTROL_AWB_MODE_DAYLIGHT,
            focusPreference = ShotFocusPreference.INFINITY_DEEP,
            extensionPreference = LayerAExtensionPreference.NIGHT,
            aspectRatioGuide = AspectRatioMode.RATIO_16_9,
            guideOverlay = ShotGuideOverlay.RULE_OF_THIRDS,
            postProcessRecipe = PostProcessRecipe(
                temperature = -0.10f,
                contrast = 0.10f,
                shadows = 0.14f,
                vibrance = 0.16f,
                filmGrade = FilmGradeStyle.BLUE_HOUR_COOL
            ),
            recommendedModifiers = setOf(ShotModifier.TRIPOD, ShotModifier.HANDHELD)
        ),
        ShotPresetSpec(
            id = "sunset_sky",
            number = 24,
            name = "Sunset Sky",
            category = ShotCategory.NIGHT_SKY,
            iconKey = ShotIconKey.SUNSET,
            description = "~ -1.0 EV exposure with Daylight WB locked to keep golden-crimson hues rich.",
            oneLineTip = "Keep Daylight WB so Auto WB does not neutralize the sunset warmth.",
            optionalCapabilities = listOf("EV_COMP", "HDR_EXT"),
            targetEvStops = -1.0f,
            preferredAwbMode = CameraMetadata.CONTROL_AWB_MODE_DAYLIGHT,
            focusPreference = ShotFocusPreference.INFINITY_DEEP,
            extensionPreference = LayerAExtensionPreference.HDR,
            aspectRatioGuide = AspectRatioMode.RATIO_16_9,
            guideOverlay = ShotGuideOverlay.RULE_OF_THIRDS,
            postProcessRecipe = PostProcessRecipe(
                temperature = 0.14f,
                highlights = -0.16f,
                vibrance = 0.18f,
                filmGrade = FilmGradeStyle.GOLDEN_HOUR
            ),
            recommendedModifiers = setOf(ShotModifier.GOLDEN_HOUR, ShotModifier.HANDHELD)
        ),

        // ==================== LANDSCAPE & CITY (25-28) ====================
        ShotPresetSpec(
            id = "landscape",
            number = 25,
            name = "Landscape",
            category = ShotCategory.LANDSCAPE_CITY,
            iconKey = ShotIconKey.LANDSCAPE,
            description = "Deep infinity focus, horizon level, and mild HDR dynamic range balance.",
            oneLineTip = "Anchor a foreground rock or path in the lower third for depth.",
            optionalCapabilities = listOf("HDR_EXT", "RAW", "MANUAL_FOCUS"),
            focusPreference = ShotFocusPreference.INFINITY_DEEP,
            extensionPreference = LayerAExtensionPreference.HDR,
            aspectRatioGuide = AspectRatioMode.RATIO_16_9,
            guideOverlay = ShotGuideOverlay.RULE_OF_THIRDS,
            postProcessRecipe = PostProcessRecipe(highlights = -0.12f, shadows = 0.14f, vibrance = 0.12f, sharpness = 0.18f),
            recommendedModifiers = setOf(ShotModifier.TRIPOD, ShotModifier.GOLDEN_HOUR)
        ),
        ShotPresetSpec(
            id = "long_exposure_water",
            number = 26,
            name = "Long Exp Water",
            category = ShotCategory.LANDSCAPE_CITY,
            iconKey = ShotIconKey.WATER,
            description = "1–4s smooth water blur at base ISO with tripod stability recommendation.",
            oneLineTip = "Brace on a tripod in overcast shade or dusk to avoid overexposure.",
            requiredCapabilities = listOf("MANUAL_SENSOR"),
            optionalCapabilities = listOf("MANUAL_FOCUS", "RAW"),
            targetShutterMinNs = 1_000_000_000L, // 1s
            targetShutterMaxNs = 4_000_000_000L, // 4s
            preferredShutterNs = 2_000_000_000L, // 2s
            preferredIso = 50,
            focusPreference = ShotFocusPreference.INFINITY_DEEP,
            aspectRatioGuide = AspectRatioMode.RATIO_4_3,
            guideOverlay = ShotGuideOverlay.RULE_OF_THIRDS,
            defaultTimerSeconds = 3,
            recommendedModifiers = setOf(ShotModifier.TRIPOD, ShotModifier.SHUTTER_DRAG)
        ),
        ShotPresetSpec(
            id = "architecture",
            number = 27,
            name = "Architecture",
            category = ShotCategory.LANDSCAPE_CITY,
            iconKey = ShotIconKey.ARCHITECTURE,
            description = "Ultrawide reach when available with live horizon level and vertical plumb guides.",
            oneLineTip = "Keep pitch near 0° using the level indicator to prevent converging verticals.",
            optionalCapabilities = listOf("ULTRAWIDE", "HDR_EXT"),
            focusPreference = ShotFocusPreference.INFINITY_DEEP,
            preferUltrawide = true,
            extensionPreference = LayerAExtensionPreference.HDR,
            aspectRatioGuide = AspectRatioMode.RATIO_4_3,
            guideOverlay = ShotGuideOverlay.ARCHITECTURAL_VERTICAL,
            postProcessRecipe = PostProcessRecipe(contrast = 0.12f, sharpness = 0.24f),
            recommendedModifiers = setOf(ShotModifier.TRIPOD, ShotModifier.GOLDEN_HOUR)
        ),
        ShotPresetSpec(
            id = "rain_reflection",
            number = 28,
            name = "Rain Reflection",
            category = ShotCategory.LANDSCAPE_CITY,
            iconKey = ShotIconKey.RAIN,
            description = "~ -0.3 EV contrast-rich exposure with a low-angle horizontal reflection guide.",
            oneLineTip = "Bring the lens inches above the puddle surface and align the split line.",
            optionalCapabilities = listOf("OIS", "EV_COMP"),
            targetEvStops = -0.3f,
            focusPreference = ShotFocusPreference.AUTO_CONTINUOUS,
            aspectRatioGuide = AspectRatioMode.RATIO_4_3,
            guideOverlay = ShotGuideOverlay.LOW_ANGLE_REFLECTION,
            postProcessRecipe = PostProcessRecipe(contrast = 0.16f, blacks = -0.10f, vibrance = 0.14f),
            recommendedModifiers = setOf(ShotModifier.HANDHELD, ShotModifier.GOLDEN_HOUR)
        ),

        // ==================== LIFESTYLE (29-31) ====================
        ShotPresetSpec(
            id = "vlog_creator",
            number = 29,
            name = "Vlog Creator",
            category = ShotCategory.LIFESTYLE,
            iconKey = ShotIconKey.VLOG,
            description = "9:16 vertical framing with Reels/Shorts/TikTok UI safe-zone margins.",
            oneLineTip = "Keep eyes and captions inside the dashed social safe zone.",
            optionalCapabilities = listOf("FACE_DETECT", "EIS"),
            focusPreference = ShotFocusPreference.FACE_PRIORITY,
            preferFaceDetection = true,
            aspectRatioGuide = AspectRatioMode.RATIO_9_16,
            guideOverlay = ShotGuideOverlay.SOCIAL_SAFE_9_16,
            recommendedModifiers = setOf(ShotModifier.CROP_9_16, ShotModifier.HANDHELD, ShotModifier.POSE_GUIDE)
        ),
        ShotPresetSpec(
            id = "document_scan",
            number = 30,
            name = "Document Scan",
            category = ShotCategory.LIFESTYLE,
            iconKey = ShotIconKey.DOCUMENT,
            description = "Edge-detection auto-crop, crisp text contrast, and flat overhead alignment.",
            oneLineTip = "Fill the corner frame brackets evenly under flat light for auto-crop.",
            optionalCapabilities = listOf("AF"),
            focusPreference = ShotFocusPreference.AUTO_CONTINUOUS,
            aspectRatioGuide = AspectRatioMode.RATIO_4_3,
            guideOverlay = ShotGuideOverlay.DOCUMENT_FRAME,
            postProcessRecipe = PostProcessRecipe(contrast = 0.35f, whites = 0.25f, blacks = -0.20f, sharpness = 0.40f),
            isDocumentScan = true,
            recommendedModifiers = setOf(ShotModifier.HANDHELD, ShotModifier.DIRECT_FLASH)
        ),
        ShotPresetSpec(
            id = "timelapse",
            number = 31,
            name = "Timelapse",
            category = ShotCategory.LIFESTYLE,
            iconKey = ShotIconKey.TIMELAPSE,
            description = "Automated interval capture saving sequential high-res frames to Pictures/VijaysView.",
            oneLineTip = "Lock exposure on a tripod and tap shutter to start/stop interval capture.",
            optionalCapabilities = listOf("AE_LOCK", "MANUAL_SENSOR"),
            focusPreference = ShotFocusPreference.INFINITY_DEEP,
            aspectRatioGuide = AspectRatioMode.RATIO_16_9,
            guideOverlay = ShotGuideOverlay.RULE_OF_THIRDS,
            isTimelapse = true,
            timelapseIntervalSec = 3,
            recommendedModifiers = setOf(ShotModifier.TRIPOD, ShotModifier.GOLDEN_HOUR)
        ),

        // ==================== FLAGSHIP SPECIALTY MODES (32-36) ====================
        ShotPresetSpec(
            id = "star_trails",
            number = 32,
            name = "Star Trails",
            category = ShotCategory.NIGHT_SKY,
            iconKey = ShotIconKey.STAR_TRAILS,
            description = "Multi-frame interval capture at max sensor shutter (up to 15s–30s), ISO 800–1600, infinity focus, and Lighten stacking for luminous star arcs without sky overexposure.",
            oneLineTip = "Mount on a sturdy tripod, tap shutter to start stacking frames, and tap again to build the final star trail.",
            requiredCapabilities = listOf("MANUAL_SENSOR"),
            optionalCapabilities = listOf("RAW", "MANUAL_FOCUS"),
            targetShutterMinNs = 15_000_000_000L, // 15s
            targetShutterMaxNs = 30_000_000_000L, // 30s
            preferredShutterNs = 20_000_000_000L, // 20s
            preferredIso = 1200,
            maxIsoHint = 1600,
            preferredAwbMode = CameraMetadata.CONTROL_AWB_MODE_DAYLIGHT,
            focusPreference = ShotFocusPreference.INFINITY_DEEP,
            preferUltrawide = true,
            defaultFlashMode = FlashMode.OFF,
            preferOis = false,
            aspectRatioGuide = AspectRatioMode.RATIO_4_3,
            guideOverlay = ShotGuideOverlay.RULE_OF_THIRDS,
            postProcessRecipe = PostProcessRecipe(contrast = 0.14f, blacks = -0.10f, highlights = 0.08f),
            recommendedModifiers = setOf(ShotModifier.TRIPOD),
            defaultActiveModifiers = setOf(ShotModifier.TRIPOD),
            isLightenStack = true,
            stackIntervalSec = 1
        ),
        ShotPresetSpec(
            id = "light_painting",
            number = 33,
            name = "Light Painting",
            category = ShotCategory.NIGHT_SKY,
            iconKey = ShotIconKey.LIGHT_PAINTING,
            description = "Multi-frame brightest-pixel accumulation over 4s–10s at minimum ISO (50–100) with manual focus lock for light graffiti and sparklers.",
            oneLineTip = "Lock focus on your subject plane, dim ambient lights, and draw with a flashlight or sparkler while stacking.",
            requiredCapabilities = listOf("MANUAL_SENSOR"),
            optionalCapabilities = listOf("MANUAL_FOCUS", "RAW"),
            targetShutterMinNs = 4_000_000_000L,  // 4s
            targetShutterMaxNs = 10_000_000_000L, // 10s
            preferredShutterNs = 6_000_000_000L,  // 6s
            preferredIso = 50,
            maxIsoHint = 100,
            preferredAwbMode = CameraMetadata.CONTROL_AWB_MODE_DAYLIGHT,
            focusPreference = ShotFocusPreference.INFINITY_DEEP,
            defaultFlashMode = FlashMode.OFF,
            preferOis = false,
            aspectRatioGuide = AspectRatioMode.RATIO_4_3,
            guideOverlay = ShotGuideOverlay.RULE_OF_THIRDS,
            postProcessRecipe = PostProcessRecipe(contrast = 0.12f, blacks = -0.12f, vibrance = 0.14f),
            recommendedModifiers = setOf(ShotModifier.TRIPOD),
            defaultActiveModifiers = setOf(ShotModifier.TRIPOD),
            isLightenStack = true,
            stackIntervalSec = 1,
            preferAfLock = true
        ),
        ShotPresetSpec(
            id = "crowd_ghosting",
            number = 34,
            name = "Crowd Ghosting",
            category = ShotCategory.LANDSCAPE_CITY,
            iconKey = ShotIconKey.CROWD_GHOSTING,
            description = "1s–3s tripod shutter at minimum ISO (50–100) with locked AF-S focus to turn moving crowds into ethereal streaks around a sharp still subject.",
            oneLineTip = "Anchor your camera on a tripod, lock focus on the static landmark or subject, and shoot as crowds pass.",
            requiredCapabilities = listOf("MANUAL_SENSOR"),
            optionalCapabilities = listOf("AF_LOCK", "RAW"),
            targetShutterMinNs = 1_000_000_000L, // 1s
            targetShutterMaxNs = 3_000_000_000L, // 3s
            preferredShutterNs = 2_000_000_000L, // 2s
            preferredIso = 50,
            maxIsoHint = 100,
            focusPreference = ShotFocusPreference.AUTO_CONTINUOUS,
            preferOis = false,
            aspectRatioGuide = AspectRatioMode.RATIO_4_3,
            guideOverlay = ShotGuideOverlay.ARCHITECTURAL_VERTICAL,
            postProcessRecipe = PostProcessRecipe(contrast = 0.12f, shadows = 0.08f, sharpness = 0.15f),
            recommendedModifiers = setOf(ShotModifier.TRIPOD, ShotModifier.GOLDEN_HOUR),
            defaultActiveModifiers = setOf(ShotModifier.TRIPOD),
            preferAfLock = true
        ),
        ShotPresetSpec(
            id = "tilt_shift",
            number = 35,
            name = "Tilt-Shift",
            category = ShotCategory.CREATIVE,
            iconKey = ShotIconKey.TILT_SHIFT,
            description = "Miniature diorama perspective with an automatic top-and-bottom linear blur gradient and +15% vibrance & saturation.",
            oneLineTip = "Shoot from an elevated vantage point and align the subject inside the horizontal sharp focus band.",
            optionalCapabilities = listOf("OIS", "AF"),
            focusPreference = ShotFocusPreference.AUTO_CONTINUOUS,
            aspectRatioGuide = AspectRatioMode.RATIO_4_3,
            guideOverlay = ShotGuideOverlay.TILT_SHIFT_BAND,
            postProcessRecipe = PostProcessRecipe(
                contrast = 0.08f,
                saturation = 0.15f,
                vibrance = 0.15f,
                tiltShiftBlurStrength = 0.85f,
                tiltShiftCenterNorm = 0.5f,
                tiltShiftBandHalfWidthNorm = 0.16f
            ),
            recommendedModifiers = setOf(ShotModifier.HANDHELD, ShotModifier.TRIPOD, ShotModifier.GOLDEN_HOUR)
        ),
        ShotPresetSpec(
            id = "spot_color",
            number = 36,
            name = "Spot Color",
            category = ShotCategory.CREATIVE,
            iconKey = ShotIconKey.SPOT_COLOR,
            description = "Selective color isolation preserving your chosen hue band (Red, Yellow, Blue, or Green) while turning the rest of the frame crisp monochrome.",
            oneLineTip = "Pick a target hue chip below to isolate bold signage, petals, or outfits against stark black-and-white.",
            optionalCapabilities = listOf("OIS", "AF"),
            focusPreference = ShotFocusPreference.AUTO_CONTINUOUS,
            aspectRatioGuide = AspectRatioMode.RATIO_4_3,
            guideOverlay = ShotGuideOverlay.RULE_OF_THIRDS,
            postProcessRecipe = PostProcessRecipe(
                contrast = 0.12f,
                spotColorHue = SpotColorHue.RED
            ),
            recommendedModifiers = setOf(ShotModifier.HANDHELD, ShotModifier.BOKEH, ShotModifier.CROP_9_16),
            supportsSpotColorHue = true
        )
    )

    fun presetById(id: String?): ShotPresetSpec? = allPresets.firstOrNull { it.id == id }

    fun assessCompatibility(
        preset: ShotPresetSpec,
        profile: CameraHardwareProfile?
    ): ShotCompatibilityAssessment {
        if (profile == null) {
            return ShotCompatibilityAssessment(preset, ShotCompatibilityLevel.LIMITED, listOf("No active camera sensor"))
        }
        val photo = profile.photoCapabilities
        val lens = profile.lensProfile
        val notes = mutableListOf<String>()
        var missingRequired = false
        var adapted = false

        if ("MANUAL_SENSOR" in preset.requiredCapabilities && !photo.canUseManualExposure) {
            missingRequired = true
            notes += "Manual exposure unsupported; running hardware Auto AE"
        }

        // Check if target long shutter exceeds sensor/frame duration ceiling
        val expRange = photo.exposureTimeRangeNs.value
        val maxFrame = photo.maxFrameDurationNs.value
        if (preset.preferredShutterNs != null && photo.canUseManualExposure && expRange != null) {
            val effectiveMax = if (maxFrame != null && maxFrame > expRange.min) minOf(expRange.max, maxFrame) else expRange.max
            if (preset.preferredShutterNs > effectiveMax) {
                adapted = true
                notes += "Shutter clamped to hardware max ${ExposureController.formatShutterSpeed(effectiveMax)}"
            } else if (preset.preferredShutterNs < expRange.min) {
                adapted = true
                notes += "Shutter clamped to hardware min ${ExposureController.formatShutterSpeed(expRange.min)}"
            }
        }

        if (preset.focusPreference == ShotFocusPreference.MACRO_CLOSE && !photo.manualFocus.value) {
            adapted = true
            notes += "Using continuous AF (manual focus unavailable)"
        }

        if (preset.preferUltrawide && lens.zoomRatioRange.value.min >= 0.95f) {
            adapted = true
            notes += "Ultrawide lens unavailable; using 1.0x"
        }

        if (preset.preferTelephotoZoom != null && lens.zoomRatioRange.value.max < preset.preferTelephotoZoom) {
            adapted = true
            notes += "Zoom clamped to ${String.format("%.1fx", lens.zoomRatioRange.value.max)}"
        }

        val level = when {
            missingRequired -> ShotCompatibilityLevel.LIMITED
            adapted -> ShotCompatibilityLevel.ADAPTED
            else -> ShotCompatibilityLevel.OPTIMAL
        }
        return ShotCompatibilityAssessment(preset, level, notes)
    }

    /**
     * Strict Modifier Conflict Resolution Engine:
     * 1. Hardware limitations override every modifier and preset.
     * 2. Tripod and Handheld are mutually exclusive (last selection wins + brief toast).
     * 3. Shutter Drag is disabled for BIRDS_IN_FLIGHT, SPORTS_ACTION, WILDLIFE, and PETS.
     * 4. Direct Flash is disabled for LIGHT_TRAIL, MILKY_WAY, FIREWORKS, and MOON.
     */
    fun computeDisabledModifiers(
        preset: ShotPresetSpec,
        profile: CameraHardwareProfile?
    ): Map<ShotModifier, String> {
        val disabled = linkedMapOf<ShotModifier, String>()
        val photo = profile?.photoCapabilities

        // Rule 3: Shutter Drag blocked on fast-action shots
        if (preset.id in shutterDragBlockedShots) {
            disabled[ShotModifier.SHUTTER_DRAG] = "Disabled for ${preset.name} to avoid motion blur"
        } else if (photo?.canUseManualExposure != true) {
            // Rule 1: Hardware override
            disabled[ShotModifier.SHUTTER_DRAG] = "Requires manual shutter hardware support"
        }

        // Rule 4: Direct Flash blocked on long-exposure / astro / moon shots
        if (preset.id in directFlashBlockedShots) {
            disabled[ShotModifier.DIRECT_FLASH] = "Disabled for ${preset.name} to protect ambient/sky light"
        } else if (photo?.flashAvailable?.value != true) {
            // Rule 1: Hardware override
            disabled[ShotModifier.DIRECT_FLASH] = "Flash hardware unavailable on this camera"
        }

        return disabled
    }

    fun toggleModifier(
        modifier: ShotModifier,
        currentModifiers: Set<ShotModifier>,
        preset: ShotPresetSpec,
        profile: CameraHardwareProfile?
    ): ModifierToggleOutcome {
        val disabled = computeDisabledModifiers(preset, profile)
        disabled[modifier]?.let { reason ->
            return ModifierToggleOutcome(currentModifiers - modifier, reason)
        }

        val next = currentModifiers.toMutableSet()
        if (modifier in next) {
            next.remove(modifier)
            return ModifierToggleOutcome(next, null)
        }

        next.add(modifier)
        // Rule 2: Tripod and Handheld are strictly mutually exclusive (last selection wins)
        val toast = when (modifier) {
            ShotModifier.TRIPOD -> {
                if (next.remove(ShotModifier.HANDHELD)) "Tripod active — Handheld disabled" else null
            }
            ShotModifier.HANDHELD -> {
                if (next.remove(ShotModifier.TRIPOD)) "Handheld active — Tripod disabled" else null
            }
            else -> null
        }

        return ModifierToggleOutcome(next, toast)
    }

    fun resolveShot(
        preset: ShotPresetSpec,
        requestedModifiers: Set<ShotModifier>,
        matrix: DeviceCapabilityMatrix,
        profile: CameraHardwareProfile,
        exposureController: ExposureController,
        compatibilityEngine: CameraCompatibilityEngine,
        currentRawEnabled: Boolean,
        spotColorHue: SpotColorHue = SpotColorHue.RED
    ): ResolvedShotConfiguration {
        val photo = profile.photoCapabilities
        val lens = profile.lensProfile
        val disabledModifiers = computeDisabledModifiers(preset, profile)
        val cleanModifiers = requestedModifiers.filterNot { it in disabledModifiers }.toMutableSet()

        // Enforce mutual exclusivity invariant even if passed externally
        if (ShotModifier.TRIPOD in cleanModifiers && ShotModifier.HANDHELD in cleanModifiers) {
            cleanModifiers.remove(ShotModifier.HANDHELD)
        }

        val compatibility = assessCompatibility(preset, profile)

        // Exposure computation
        var isManualExposure = false
        var targetIso: Int? = null
        var targetShutterNs: Long? = null
        var evIndex = 0

        val evStep = photo.exposureCompensationStep.value ?: 0.333f
        val baseEvStops = preset.targetEvStops
        if (baseEvStops != 0f && photo.exposureCompensationRange.value?.hasRange == true) {
            evIndex = (baseEvStops / evStep).roundToInt()
        }

        val effectiveShutterGoalNs = when {
            ShotModifier.SHUTTER_DRAG in cleanModifiers -> 100_000_000L // 1/10s drag
            ShotModifier.HANDHELD in cleanModifiers && (preset.preferredShutterNs ?: 0L) > 66_666_667L ->
                66_666_667L // cap handheld shutter at 1/15s for stability
            ShotModifier.TRIPOD in cleanModifiers && preset.targetShutterMaxNs != null && preset.targetShutterMaxNs >= 1_000_000_000L ->
                preset.targetShutterMaxNs
            else -> preset.preferredShutterNs
        }

        if (effectiveShutterGoalNs != null && photo.canUseManualExposure) {
            isManualExposure = true
            val isoRange = photo.isoRange.value!!
            val expRange = photo.exposureTimeRangeNs.value!!
            val maxFrame = photo.maxFrameDurationNs.value
            val maxExp = if (maxFrame != null && maxFrame > expRange.min) minOf(expRange.max, maxFrame) else expRange.max
            val clampedShutter = effectiveShutterGoalNs.coerceIn(expRange.min, maxExp)

            if (preset.preferredIso != null) {
                targetIso = preset.preferredIso.coerceIn(isoRange.min, isoRange.max)
                targetShutterNs = clampedShutter
            } else {
                val reciprocal = exposureController.computeReciprocalIsoForTargetShutter(clampedShutter, profile)
                targetIso = reciprocal?.first ?: isoRange.min
                targetShutterNs = reciprocal?.second ?: clampedShutter
            }
        }

        // Focus preference
        var isManualFocus = false
        var focusDiopters: Float? = null
        when (preset.focusPreference) {
            ShotFocusPreference.INFINITY_DEEP -> {
                if (photo.manualFocus.value && (preset.id in setOf("light_trail", "milky_way", "fireworks", "moon", "star_trails"))) {
                    isManualFocus = true
                    focusDiopters = 0.0f // infinity
                } else if (photo.manualFocus.value && preset.id == "light_painting") {
                    isManualFocus = true
                    val minFocus = lens.minimumFocusDistanceDiopters.value
                    focusDiopters = if (minFocus > 0f) 0.33f.coerceIn(0f, minFocus) else 0.0f
                }
            }
            ShotFocusPreference.MACRO_CLOSE -> {
                if (photo.manualFocus.value && lens.minimumFocusDistanceDiopters.value > 0f) {
                    isManualFocus = true
                    focusDiopters = (lens.minimumFocusDistanceDiopters.value * 0.72f)
                }
            }
            else -> Unit
        }

        // Zoom
        val zoomRange = lens.zoomRatioRange.value
        val targetZoom = when {
            preset.preferUltrawide && zoomRange.min < 1.0f -> zoomRange.min
            preset.preferTelephotoZoom != null -> preset.preferTelephotoZoom.coerceIn(zoomRange.min, zoomRange.max)
            else -> 1.0f.coerceIn(zoomRange.min, zoomRange.max)
        }

        // Flash
        val targetFlash = when {
            ShotModifier.DIRECT_FLASH in cleanModifiers && photo.flashAvailable.value -> FlashMode.ON
            preset.id in directFlashBlockedShots -> FlashMode.OFF
            photo.flashAvailable.value -> preset.defaultFlashMode
            else -> FlashMode.OFF
        }

        // AWB
        val targetAwb = when {
            ShotModifier.GOLDEN_HOUR in cleanModifiers &&
                photo.awbModes.value.contains(CameraMetadata.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT) ->
                CameraMetadata.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT
            photo.awbModes.value.contains(preset.preferredAwbMode) -> preset.preferredAwbMode
            else -> CameraMetadata.CONTROL_AWB_MODE_AUTO
        }

        // Aspect Ratio & Guides
        val aspectRatio = if (ShotModifier.CROP_9_16 in cleanModifiers) {
            AspectRatioMode.RATIO_9_16
        } else {
            preset.aspectRatioGuide
        }
        val guideOverlay = if (ShotModifier.CROP_9_16 in cleanModifiers) {
            ShotGuideOverlay.SOCIAL_SAFE_9_16
        } else {
            preset.guideOverlay
        }

        // Extension & Post-Processing Recipe (Layer A + Layer C)
        val extensionPref = if (ShotModifier.BOKEH in cleanModifiers) {
            LayerAExtensionPreference.BOKEH
        } else {
            preset.extensionPreference
        }

        var recipe = preset.postProcessRecipe
        if (ShotModifier.GOLDEN_HOUR in cleanModifiers) {
            recipe = recipe.copy(
                temperature = (recipe.temperature + 0.18f).coerceIn(-1f, 1f),
                vibrance = (recipe.vibrance + 0.10f).coerceIn(-1f, 1f),
                filmGrade = if (recipe.filmGrade == FilmGradeStyle.NONE) FilmGradeStyle.GOLDEN_HOUR else recipe.filmGrade
            )
        }
        if (ShotModifier.BOKEH in cleanModifiers) {
            recipe = recipe.copy(softBackgroundBokehHint = true)
        }
        if (preset.supportsSpotColorHue) {
            val effectiveHue = if (spotColorHue == SpotColorHue.NONE) SpotColorHue.RED else spotColorHue
            recipe = recipe.copy(spotColorHue = effectiveHue)
        }

        val supportsAfLock = photo.afModes.value.any {
            it == CameraMetadata.CONTROL_AF_MODE_AUTO ||
                it == CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE ||
                it == CameraMetadata.CONTROL_AF_MODE_MACRO
        }

        val rawSettings = CameraRequestedSettings(
            cameraId = profile.cameraId,
            isManualExposure = isManualExposure,
            iso = targetIso,
            exposureTimeNs = targetShutterNs,
            isManualFocus = isManualFocus,
            focusDistanceDiopters = focusDiopters,
            exposureCompensationIndex = evIndex,
            awbMode = targetAwb,
            zoomRatio = targetZoom,
            aeLock = (preset.isTimelapse || preset.isLightenStack) && photo.aeLockAvailable.value && !isManualExposure,
            afLock = preset.preferAfLock && !isManualFocus && supportsAfLock,
            awbLock = (preset.isTimelapse || preset.isLightenStack) && photo.awbLockAvailable.value,
            rawEnabled = currentRawEnabled && photo.rawCapture.value,
            flashMode = targetFlash,
            aspectRatio = aspectRatio
        )

        val validatedReport = compatibilityEngine.validate(matrix, rawSettings)

        // Layer B Sensor Processing Configuration (strictly hardware-filtered)
        val proc = profile.processingCapabilities
        val nrMode = when {
            preset.id in setOf("concert_lowlight", "milky_way", "blue_hour") &&
                proc.noiseReductionModes.value.contains(CameraMetadata.NOISE_REDUCTION_MODE_HIGH_QUALITY) ->
                CameraMetadata.NOISE_REDUCTION_MODE_HIGH_QUALITY
            preset.id in setOf("birds_in_flight", "sports_action", "street_candid") &&
                proc.noiseReductionModes.value.contains(CameraMetadata.NOISE_REDUCTION_MODE_FAST) ->
                CameraMetadata.NOISE_REDUCTION_MODE_FAST
            proc.noiseReductionModes.value.contains(CameraMetadata.NOISE_REDUCTION_MODE_HIGH_QUALITY) ->
                CameraMetadata.NOISE_REDUCTION_MODE_HIGH_QUALITY
            else -> proc.noiseReductionModes.value.firstOrNull()
        }
        val edgeMode = when {
            preset.id in setOf("document_scan", "architecture", "macro_insect", "moon") &&
                proc.edgeModes.value.contains(CameraMetadata.EDGE_MODE_HIGH_QUALITY) ->
                CameraMetadata.EDGE_MODE_HIGH_QUALITY
            proc.edgeModes.value.contains(CameraMetadata.EDGE_MODE_HIGH_QUALITY) ->
                CameraMetadata.EDGE_MODE_HIGH_QUALITY
            else -> proc.edgeModes.value.firstOrNull()
        }
        val tonemapMode = when {
            proc.tonemapModes.value.contains(CameraMetadata.TONEMAP_MODE_HIGH_QUALITY) ->
                CameraMetadata.TONEMAP_MODE_HIGH_QUALITY
            else -> proc.tonemapModes.value.firstOrNull()
        }
        val sensorConfig = SensorProcessingConfig(
            noiseReductionMode = nrMode,
            edgeMode = edgeMode,
            tonemapMode = tonemapMode,
            enableFaceDetection = preset.preferFaceDetection,
            preferOis = preset.preferOis && ShotModifier.TRIPOD !in cleanModifiers
        )

        val showLevel = preset.id in setOf("architecture", "landscape", "product_flatlay", "rain_reflection", "crowd_ghosting", "tilt_shift")
        val timerSec = if (ShotModifier.TRIPOD in cleanModifiers && preset.defaultTimerSeconds == 0 && !preset.isLightenStack) {
            3
        } else {
            preset.defaultTimerSeconds
        }

        val summaryParts = buildList {
            addAll(compatibility.notes)
            validatedReport.adjustments.forEach { add("${it.parameter}: ${it.reason}") }
        }

        return ResolvedShotConfiguration(
            preset = preset,
            activeModifiers = cleanModifiers,
            disabledModifiers = disabledModifiers,
            settings = validatedReport.validatedSettings,
            sensorProcessing = sensorConfig,
            postProcessRecipe = recipe,
            extensionPreference = extensionPref,
            guideOverlay = guideOverlay,
            showLevelIndicator = showLevel,
            recommendedTimerSeconds = timerSec,
            compatibility = compatibility,
            adaptationSummary = summaryParts.firstOrNull()
        )
    }
}
