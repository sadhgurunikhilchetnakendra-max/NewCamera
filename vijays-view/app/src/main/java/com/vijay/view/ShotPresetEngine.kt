package com.vijay.view

import android.hardware.camera2.CameraMetadata
import kotlinx.serialization.Serializable

/** Filter tabs shown above the shot grid. */
@Serializable
enum class ShotCategory(val label: String) {
    ALL("ALL"),
    PEOPLE("PEOPLE"),
    WILDLIFE_PETS("WILDLIFE & PETS"),
    CREATIVE("CREATIVE"),
    NIGHT_SKY("NIGHT & SKY"),
    LANDSCAPE_CITY("LANDSCAPE & CITY"),
    LIFESTYLE("LIFESTYLE")
}

/** Toggle chips revealed once a shot is selected. */
@Serializable
enum class Modifier(val label: String) {
    BOKEH("Bokeh"),
    HANDHELD("Handheld"),
    TRIPOD("Tripod"),
    POSE_GUIDE("Pose Guide"),
    CROP_9_16("9:16 Crop"),
    DIRECT_FLASH("Direct Flash"),
    GOLDEN_HOUR("Golden Hour"),
    SHUTTER_DRAG("Shutter Drag")
}

/** Fully-resolved capture parameters produced by a shot preset for a given camera. */
@Serializable
data class ShotRequest(
    val aeMode: Int = CameraMetadata.CONTROL_AE_MODE_ON,
    val afMode: Int = CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE,
    val awbMode: Int = CameraMetadata.CONTROL_AWB_MODE_AUTO,
    val ev: Float = 0f,
    val iso: Int? = null,
    val shutterNs: Long? = null,
    val focusDiopter: Float? = null,
    val zoomRatio: Float? = null,
    val flash: Boolean = false,
    val stabilization: Boolean = false,
    val aspect: AspectRatio = AspectRatio.RATIO_4_3,
    val guide: GridGuide = GridGuide.THIRDS,
    val applyWarmOverlay: Boolean = false,
    val applyGrain: Boolean = false,
    val timelapseIntervalMs: Long? = null
) {
    val isManualExposure: Boolean get() = iso != null && shutterNs != null
}

/** A single shot preset. [config] maps the live [HardwareProfile] to a concrete request. */
data class ShotPreset(
    val id: String,
    val name: String,
    val category: ShotCategory,
    val icon: String,
    val hint: String,
    val config: (HardwareProfile) -> ShotRequest
)

private const val INFINITY = 0f

/** The full library of shots. */
object ShotLibrary {

    private fun shot(
        id: String,
        name: String,
        category: ShotCategory,
        icon: String,
        hint: String,
        block: (HardwareProfile) -> ShotRequest
    ) = ShotPreset(id, name, category, icon, hint, block)

    val shots: List<ShotPreset> = listOf(
        // ---------------- PEOPLE ----------------
        shot("PORTRAIT", "Portrait", ShotCategory.PEOPLE, "\uD83E\uDDD1", "Stand 1.5m away, tap the eyes to focus.") {
            ShotRequest(ev = 0f, guide = GridGuide.THIRDS, focusDiopter = 1.0f)
        },
        shot("WEDDING_CANDID", "Wedding Candid", ShotCategory.PEOPLE, "\uD83D\uDC8D", "Expose for the faces, not the dress.") {
            ShotRequest(ev = 0.3f, guide = GridGuide.THIRDS, focusDiopter = 1.2f)
        },
        shot("EDITORIAL_VOGUE", "Editorial Vogue", ShotCategory.PEOPLE, "\uD83D\uDC84", "Slightly underexpose for rich colour.") {
            ShotRequest(ev = -0.3f, guide = GridGuide.GOLDEN, focusDiopter = 1.5f)
        },
        shot("GROUP_SELFIE", "Group Selfie", ShotCategory.PEOPLE, "\uD83E\uDD32", "Use the 3s timer and face auto-focus.") {
            ShotRequest(ev = 0.0f, guide = GridGuide.THIRDS, aspect = AspectRatio.RATIO_4_3)
        },
        shot("SILHOUETTE", "Silhouette", ShotCategory.PEOPLE, "\uD83C\uDF05", "Tap the sky so the subject goes dark.") {
            ShotRequest(ev = -1.5f, guide = GridGuide.HORIZON)
        },
        shot("STREET_CANDID", "Street Candid", ShotCategory.PEOPLE, "\uD83D\uDEB6", "1/500s freezes the walk.") {
            ShotRequest(ev = -0.3f, shutterNs = 2_000_000L, guide = GridGuide.THIRDS)
        },

        // ---------------- WILDLIFE & PETS ----------------
        shot("BIRDS_IN_FLIGHT", "Birds in Flight", ShotCategory.WILDLIFE_PETS, "\uD83D\uDC26", "1/2000s pans with the wings.") {
            ShotRequest(shutterNs = 500_000L, stabilization = true, guide = GridGuide.THIRDS)
        },
        shot("WILDLIFE", "Wildlife", ShotCategory.WILDLIFE_PETS, "\uD83E\uDD8C", "1/1000s with continuous AF.") {
            ShotRequest(shutterNs = 1_000_000L, guide = GridGuide.THIRDS)
        },
        shot("PETS", "Pets", ShotCategory.WILDLIFE_PETS, "\uD83D\uDC36", "Fast shutter, focus on the eyes.") {
            ShotRequest(shutterNs = 2_000_000L, guide = GridGuide.THIRDS)
        },
        shot("SPORTS_ACTION", "Sports Action", ShotCategory.WILDLIFE_PETS, "\u26BD", "1/1000s keeps the action sharp.") {
            ShotRequest(shutterNs = 1_000_000L, stabilization = true, guide = GridGuide.THIRDS)
        },

        // ---------------- CREATIVE ----------------
        shot("MACRO_INSECT", "Macro Insect", ShotCategory.CREATIVE, "\uD83D\uDC1C", "Get close, hold steady, gentle light.") {
            ShotRequest(afMode = CameraMetadata.CONTROL_AF_MODE_MACRO, focusDiopter = it.minFocusDistanceDiopters, guide = GridGuide.THIRDS)
        },
        shot("SPIDERWEB", "Spiderweb", ShotCategory.CREATIVE, "\uD83D\uDD78\uFE0F", "Shoot across the light for sparkle.") {
            ShotRequest(ev = 0.3f, afMode = CameraMetadata.CONTROL_AF_MODE_MACRO, focusDiopter = it.minFocusDistanceDiopters, guide = GridGuide.NONE)
        },
        shot("DIGICAM_90S", "Digicam 90s", ShotCategory.CREATIVE, "\uD83D\uDCF7", "Harsh flash, slight grain, embrace the blur.") {
            ShotRequest(aeMode = CameraMetadata.CONTROL_AE_MODE_ON_AUTO_FLASH, ev = -0.3f, applyGrain = true, guide = GridGuide.NONE)
        },
        shot("MOTION_BLUR", "Motion Blur", ShotCategory.CREATIVE, "\uD83D\uDCA8", "1/10s drags the movement.") {
            ShotRequest(shutterNs = 100_000_000L, afMode = CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE, guide = GridGuide.NONE)
        },
        shot("FILM_ANALOG", "Film Analog", ShotCategory.CREATIVE, "\uD83C\uDF9E\uFE0F", "Warm tone with a soft grain overlay.") {
            ShotRequest(awbMode = CameraMetadata.CONTROL_AWB_MODE_DAYLIGHT, applyWarmOverlay = true, applyGrain = true, guide = GridGuide.NONE)
        },
        shot("PRODUCT_FLATLAY", "Product Flatlay", ShotCategory.CREATIVE, "\uD83D\uDCE6", "Shoot straight down, soften the shadows.") {
            ShotRequest(ev = 0.3f, guide = GridGuide.THIRDS)
        },
        shot("FOOD", "Food", ShotCategory.CREATIVE, "\uD83C\uDF5C", "Warm white balance, get close.") {
            ShotRequest(awbMode = CameraMetadata.CONTROL_AWB_MODE_DAYLIGHT, ev = 0.3f, guide = GridGuide.GOLDEN, focusDiopter = 2.0f)
        },

        // ---------------- NIGHT & SKY ----------------
        shot("LIGHT_TRAIL", "Light Trail", ShotCategory.NIGHT_SKY, "\uD83D\uDE97", "Tripod, 2-6s, focus at infinity.") {
            ShotRequest(iso = 100, shutterNs = 3_000_000_000L, focusDiopter = INFINITY, afMode = CameraMetadata.CONTROL_AF_MODE_OFF, flash = false, guide = GridGuide.NONE)
        },
        shot("MILKY_WAY", "Milky Way", ShotCategory.NIGHT_SKY, "\uD83C\uDF0C", "Tripod, 15-20s, look away from towns.") {
            ShotRequest(iso = 1600, shutterNs = 18_000_000_000L, focusDiopter = INFINITY, afMode = CameraMetadata.CONTROL_AF_MODE_OFF, awbMode = CameraMetadata.CONTROL_AWB_MODE_AUTO, guide = GridGuide.NONE)
        },
        shot("MOON", "Moon", ShotCategory.NIGHT_SKY, "\uD83C\uDF19", "Max zoom, -1 EV, tap the moon.") {
            ShotRequest(iso = 100, shutterNs = 4_000_000L, ev = -1f, zoomRatio = it.maxZoom, focusDiopter = INFINITY, afMode = CameraMetadata.CONTROL_AF_MODE_OFF, guide = GridGuide.NONE)
        },
        shot("FIREWORKS", "Fireworks", ShotCategory.NIGHT_SKY, "\uD83C\uDF86", "2-4s, ISO 100, focus infinity.") {
            ShotRequest(iso = 100, shutterNs = 3_000_000_000L, focusDiopter = INFINITY, afMode = CameraMetadata.CONTROL_AF_MODE_OFF, guide = GridGuide.NONE)
        },
        shot("CONCERT_LOWLIGHT", "Concert Lowlight", ShotCategory.NIGHT_SKY, "\uD83C\uDFB6", "1/60s, boost ISO, hold steady.") {
            ShotRequest(iso = 1600, shutterNs = 16_666_667L, guide = GridGuide.NONE)
        },
        shot("BLUE_HOUR", "Blue Hour", ShotCategory.NIGHT_SKY, "\uD83C\uDF06", "City lights just after sunset.") {
            ShotRequest(ev = -0.3f, guide = GridGuide.HORIZON)
        },
        shot("SUNSET_SKY", "Sunset Sky", ShotCategory.NIGHT_SKY, "\uD83C\uDF07", "-1 EV keeps the colour alive.") {
            ShotRequest(awbMode = CameraMetadata.CONTROL_AWB_MODE_DAYLIGHT, ev = -1f, guide = GridGuide.HORIZON)
        },

        // ---------------- LANDSCAPE & CITY ----------------
        shot("LANDSCAPE", "Landscape", ShotCategory.LANDSCAPE_CITY, "\uD83C\uDFD4\uFE0F", "Deep focus, keep the horizon level.") {
            ShotRequest(focusDiopter = 0.3f, guide = GridGuide.THIRDS)
        },
        shot("LONG_EXPOSURE_WATER", "Long Exposure Water", ShotCategory.LANDSCAPE_CITY, "\uD83C\uDF0A", "Tripod, 1-4s silk for the water.") {
            ShotRequest(iso = 100, shutterNs = 2_000_000_000L, focusDiopter = 0.6f, guide = GridGuide.HORIZON)
        },
        shot("ARCHITECTURE", "Architecture", ShotCategory.LANDSCAPE_CITY, "\uD83C\uDFDB\uFE0F", "Widest lens, keep verticals straight.") {
            ShotRequest(zoomRatio = it.minZoom, focusDiopter = 0.4f, guide = GridGuide.VERTICALS)
        },
        shot("RAIN_REFLECTION", "Rain Reflection", ShotCategory.LANDSCAPE_CITY, "\u2614", "Frame the puddle for a mirror shot.") {
            ShotRequest(ev = -0.3f, guide = GridGuide.PUDDLE)
        },

        // ---------------- LIFESTYLE ----------------
        shot("VLOG_CREATOR", "Vlog Creator", ShotCategory.LIFESTYLE, "\uD83C\uDFA5", "9:16 with Reels-safe framing.") {
            ShotRequest(aspect = AspectRatio.RATIO_9_16, stabilization = true, guide = GridGuide.SAFE_ZONES)
        },
        shot("DOCUMENT_SCAN", "Document Scan", ShotCategory.LIFESTYLE, "\uD83D\uDCC4", "Fill the frame, keep it flat and lit.") {
            ShotRequest(ev = 0f, guide = GridGuide.EDGE_DETECT, focusDiopter = 0.8f)
        },
        shot("TIMELAPSE", "Timelapse", ShotCategory.LIFESTYLE, "\u23F1\uFE0F", "Lock the tripod, we shoot every 2s.") {
            ShotRequest(ev = 0f, guide = GridGuide.THIRDS, timelapseIntervalMs = 2000L)
        }
    )

    fun byId(id: String): ShotPreset? = shots.firstOrNull { it.id == id }

    fun forCategory(category: ShotCategory): List<ShotPreset> =
        if (category == ShotCategory.ALL) shots else shots.filter { it.category == category }

    fun search(category: ShotCategory, query: String): List<ShotPreset> {
        val base = forCategory(category)
        if (query.isBlank()) return base
        val q = query.trim().lowercase()
        return base.filter { it.name.lowercase().contains(q) || it.hint.lowercase().contains(q) }
    }
}

/** Result of validating a shot + modifiers against the hardware. */
data class ConflictCheck(
    val request: ShotRequest,
    val reasons: List<String>
) {
    val hasConflict: Boolean get() = reasons.isNotEmpty()
}

/**
 * Implements the explicit conflict-priority rules:
 * 1. Hardware limits override everything (surfaced as [ConflictCheck.reasons]).
 * 2. Tripod and Handheld are mutually exclusive; the last tap wins.
 * 3. Shutter Drag is disabled on freeze shots.
 * 4. Direct Flash is disabled on light-emission-averse shots.
 */
object ConflictEngine {

    val freezeShots = setOf("BIRDS_IN_FLIGHT", "SPORTS_ACTION", "WILDLIFE", "PETS")
    val noFlashShots = setOf("LIGHT_TRAIL", "MILKY_WAY", "FIREWORKS", "MOON")

    /** Rule 2: mutual exclusivity with a toast for the auto-cleared chip. */
    fun resolveModifierTap(current: Set<Modifier>, tapped: Modifier): Pair<Set<Modifier>, String?> {
        val next = current.toMutableSet()
        var toast: String? = null
        when (tapped) {
            Modifier.TRIPOD -> {
                if (next.remove(Modifier.HANDHELD)) toast = "Handheld turned off"
                if (!next.add(Modifier.TRIPOD)) next.remove(Modifier.TRIPOD)
            }
            Modifier.HANDHELD -> {
                if (next.remove(Modifier.TRIPOD)) toast = "Tripod turned off"
                if (!next.add(Modifier.HANDHELD)) next.remove(Modifier.HANDHELD)
            }
            else -> if (!next.add(tapped)) next.remove(tapped)
        }
        return next to toast
    }

    /** Rules 3 & 4: whether a modifier may even be shown/enabled for a shot. */
    fun isModifierAllowed(shotId: String, modifier: Modifier): Boolean = when (modifier) {
        Modifier.SHUTTER_DRAG -> shotId !in freezeShots
        Modifier.DIRECT_FLASH -> shotId !in noFlashShots
        else -> true
    }

    /** Modifiers shown in the chip strip for a shot (rules 3 & 4 already applied). */
    fun allowedModifiers(shotId: String): List<Modifier> =
        Modifier.entries.filter { isModifierAllowed(shotId, it) }

    /**
     * Rule 1: hardware limits override everything. Returns human-readable reasons
     * that the UI + Gemini coach can act upon.
     */
    fun validate(shot: ShotPreset, modifiers: Set<Modifier>, profile: HardwareProfile): ConflictCheck {
        val reasons = mutableListOf<String>()
        var request = shot.config(profile)

        // Rule 4 enforcement (defensive).
        if (Modifier.DIRECT_FLASH in modifiers) {
            if (!isModifierAllowed(shot.id, Modifier.DIRECT_FLASH)) {
                reasons.add("Direct flash is disabled for ${shot.name}.")
            } else if (!profile.flashAvailable) {
                reasons.add("This camera has no flash unit.")
            } else {
                request = request.copy(flash = true, aeMode = CameraMetadata.CONTROL_AE_MODE_ON_ALWAYS_FLASH)
            }
        }

        // Rule 3 enforcement (defensive).
        if (Modifier.SHUTTER_DRAG in modifiers && !isModifierAllowed(shot.id, Modifier.SHUTTER_DRAG)) {
            reasons.add("Shutter Drag is disabled on freeze shots.")
        }

        // Manual exposure requests need MANUAL_SENSOR support.
        if (request.isManualExposure && !profile.manualSensorSupported) {
            reasons.add("Manual ISO + shutter is not supported on this ${profile.hardwareLevel} camera.")
        } else if (request.isManualExposure && profile.isLegacy) {
            reasons.add("LEGACY cameras cannot lock manual exposure.")
        }

        // Exposure-time range checks.
        val shutter = request.shutterNs
        if (shutter != null) {
            if (shutter > profile.exposureTimeMaxNs) {
                reasons.add("Shutter ${formatShutter(shutter)} exceeds the ${profile.maxExposureSeconds}s hardware ceiling.")
            }
            if (shutter < profile.exposureTimeMinNs) {
                reasons.add("Shutter ${formatShutter(shutter)} is faster than the sensor allows.")
            }
        }

        // ISO range checks.
        val iso = request.iso
        if (iso != null && (iso < profile.isoMin || iso > profile.isoMax)) {
            reasons.add("ISO $iso is outside the sensor range ${profile.isoMin}-${profile.isoMax}.")
        }

        // Macro focus check when the lens reports no close-focus capability.
        val isMacroShot = shot.id == "MACRO_INSECT" || shot.id == "SPIDERWEB"
        if (isMacroShot && profile.minFocusDistanceDiopters <= 0f) {
            reasons.add("This lens reports no minimum focus distance, so true macro is unlikely.")
        }

        // Telephoto needs for Wildlife + Bokeh.
        if (shot.category == ShotCategory.WILDLIFE_PETS &&
            Modifier.BOKEH in modifiers && !profile.hasTelephoto
        ) {
            reasons.add("Wildlife + Bokeh wants a telephoto lens, which this camera does not expose.")
        }

        // Zoom request beyond hardware.
        val zoom = request.zoomRatio ?: 1f
        if (zoom > profile.maxZoom + 0.01f) {
            reasons.add("Requested ${zoom}x zoom exceeds the ${profile.maxZoom}x optical ceiling.")
        }
        if (zoom < profile.minZoom - 0.01f) {
            reasons.add("Requested ${zoom}x is wider than the ultrawide lens allows.")
        }

        // Bokeh on a camera without depth control.
        if (Modifier.BOKEH in modifiers && !profile.manualPostProcessingSupported && profile.isLegacy) {
            reasons.add("Bokeh depth processing is not available on this LEGACY camera.")
        }

        // Stabilization requests on non-stabilised hardware are not conflicts, just downgrades.
        return ConflictCheck(request, reasons)
    }

    fun formatShutter(ns: Long): String = when {
        ns >= 1_000_000_000L -> "${"%.1f".format(ns / 1_000_000_000.0)}s"
        ns >= 1_000_000L -> "1/${(1_000_000_000L / ns)}s"
        else -> "1/${(1_000_000_000L / ns)}s"
    }
}
