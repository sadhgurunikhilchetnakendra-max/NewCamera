package com.vijay.view

/** Top-level capture modes shown in the swipeable mode row. */
enum class CaptureMode(val label: String) {
    AUTO("AUTO"),
    PRO("PRO"),
    SHOTS("SHOTS"),
    VIDEO("VIDEO")
}

/** Selectable preview / capture aspect ratios. */
enum class AspectRatio(val label: String, val ratio: Float) {
    RATIO_4_3("4:3", 4f / 3f),
    RATIO_16_9("16:9", 16f / 9f),
    RATIO_9_16("9:16", 9f / 16f)
}

/** Flash behaviour exposed by the top bar toggle. */
enum class FlashSetting(val label: String) {
    OFF("Off"),
    AUTO("Auto"),
    ON("On"),
    TORCH("Torch")
}

/** Self timer intervals. */
enum class SelfTimer(val label: String, val seconds: Int) {
    OFF("Off", 0),
    THREE("3s", 3),
    TEN("10s", 10)
}

/** Grid / framing guide drawn by [OverlayCanvas]. */
enum class GridGuide(val label: String) {
    NONE("None"),
    THIRDS("Rule of thirds"),
    GOLDEN("Golden grid"),
    HORIZON("Horizon"),
    EDGE_DETECT("Edge detect"),
    SAFE_ZONES("9:16 safe zones"),
    PUDDLE("Puddle framing"),
    VERTICALS("Vertical guides")
}

/** Small result type used by the toast / pill channel. */
data class UiToast(val message: String, val id: Long = System.nanoTime())
