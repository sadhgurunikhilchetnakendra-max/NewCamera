package com.example.hardware

import android.hardware.camera2.CameraMetadata

enum class FlashMode(val label: String) {
    OFF("OFF"),
    AUTO("AUTO"),
    ON("ON"),
    TORCH("TORCH");

    fun next(): FlashMode = entries[(ordinal + 1) % entries.size]
}

data class CameraRequestedSettings(
    val cameraId: String,
    val isManualExposure: Boolean = false,
    val iso: Int? = null,
    val exposureTimeNs: Long? = null,
    val isManualFocus: Boolean = false,
    val focusDistanceDiopters: Float? = null,
    val exposureCompensationIndex: Int = 0,
    val awbMode: Int = CameraMetadata.CONTROL_AWB_MODE_AUTO,
    val zoomRatio: Float = 1f,
    val aeLock: Boolean = false,
    val afLock: Boolean = false,
    val awbLock: Boolean = false,
    val rawEnabled: Boolean = false,
    val flashMode: FlashMode = FlashMode.OFF,
    val aspectRatio: AspectRatioMode = AspectRatioMode.RATIO_4_3
)

data class CompatibilityAdjustment(
    val parameter: String,
    val requested: String,
    val applied: String,
    val status: CapabilityStatus,
    val reason: String
)

data class CompatibilityReport(
    val cameraId: String,
    val isFullySupported: Boolean,
    val validatedSettings: CameraRequestedSettings,
    val adjustments: List<CompatibilityAdjustment>,
    val unavailableControls: Set<String>
)

class CameraCompatibilityEngine {

    fun validate(
        matrix: DeviceCapabilityMatrix,
        requested: CameraRequestedSettings
    ): CompatibilityReport {
        val profile = matrix.cameraById(requested.cameraId)
            ?: return CompatibilityReport(
                cameraId = requested.cameraId,
                isFullySupported = false,
                validatedSettings = requested.copy(
                    isManualExposure = false,
                    iso = null,
                    exposureTimeNs = null,
                    isManualFocus = false,
                    focusDistanceDiopters = null,
                    exposureCompensationIndex = 0,
                    zoomRatio = 1f,
                    aeLock = false,
                    afLock = false,
                    awbLock = false,
                    rawEnabled = false,
                    flashMode = FlashMode.OFF
                ),
                adjustments = listOf(
                    CompatibilityAdjustment(
                        parameter = "cameraId",
                        requested = requested.cameraId,
                        applied = "none",
                        status = CapabilityStatus.UNAVAILABLE,
                        reason = "Camera ID not present in DeviceCapabilityMatrix"
                    )
                ),
                unavailableControls = setOf("ALL")
            )

        return validateAgainstProfile(profile, requested)
    }

    fun validateAgainstProfile(
        profile: CameraHardwareProfile,
        requested: CameraRequestedSettings
    ): CompatibilityReport {
        val photo = profile.photoCapabilities
        val lens = profile.lensProfile
        val adjustments = mutableListOf<CompatibilityAdjustment>()
        val unavailable = mutableSetOf<String>()

        if (!photo.canUseManualExposure) {
            unavailable += "ISO"
            unavailable += "SHUTTER"
        }
        if (!photo.manualFocus.value) unavailable += "FOCUS"
        if (photo.exposureCompensationRange.value?.hasRange != true) unavailable += "EV"
        if (photo.awbModes.value.size <= 1) unavailable += "AWB"
        if (!lens.zoomRatioRange.value.hasRange) unavailable += "ZOOM"
        if (!photo.aeLockAvailable.value) unavailable += "AE_LOCK"
        if (!photo.awbLockAvailable.value) unavailable += "AWB_LOCK"
        if (!photo.rawCapture.value) unavailable += "RAW"
        if (!photo.flashAvailable.value) unavailable += "FLASH"

        // 1. Manual exposure (ISO & Shutter)
        var outManualExposure = requested.isManualExposure
        var outIso = requested.iso
        var outShutter = requested.exposureTimeNs

        if (requested.isManualExposure) {
            if (!photo.canUseManualExposure) {
                outManualExposure = false
                outIso = null
                outShutter = null
                adjustments += CompatibilityAdjustment(
                    parameter = "Manual Exposure",
                    requested = "ISO=${requested.iso}, t=${requested.exposureTimeNs}",
                    applied = "AUTO AE",
                    status = CapabilityStatus.UNAVAILABLE,
                    reason = "Hardware does not support MANUAL_SENSOR + CONTROL_AE_MODE_OFF"
                )
            } else {
                val isoRange = photo.isoRange.value!!
                val expRange = photo.exposureTimeRangeNs.value!!
                val maxFrame = photo.maxFrameDurationNs.value
                val effectiveMaxExp = if (maxFrame != null && maxFrame > expRange.min) {
                    minOf(expRange.max, maxFrame)
                } else {
                    expRange.max
                }

                if (outIso != null) {
                    val clampedIso = outIso.coerceIn(isoRange.min, isoRange.max)
                    if (clampedIso != outIso) {
                        adjustments += CompatibilityAdjustment(
                            parameter = "ISO",
                            requested = outIso.toString(),
                            applied = clampedIso.toString(),
                            status = photo.isoRange.status,
                            reason = "Clamped to sensor sensitivity range [${isoRange.min}, ${isoRange.max}]"
                        )
                    }
                    outIso = clampedIso
                }

                if (outShutter != null) {
                    val clampedExp = outShutter.coerceIn(expRange.min, effectiveMaxExp)
                    if (clampedExp != outShutter) {
                        adjustments += CompatibilityAdjustment(
                            parameter = "Shutter",
                            requested = "${outShutter}ns",
                            applied = "${clampedExp}ns",
                            status = photo.exposureTimeRangeNs.status,
                            reason = "Clamped to sensor exposure & frame duration limits"
                        )
                    }
                    outShutter = clampedExp
                }
            }
        } else {
            outIso = null
            outShutter = null
        }

        // 2. Manual focus
        var outManualFocus = requested.isManualFocus
        var outFocusDistance = requested.focusDistanceDiopters
        if (requested.isManualFocus) {
            if (!photo.manualFocus.value) {
                outManualFocus = false
                outFocusDistance = null
                adjustments += CompatibilityAdjustment(
                    parameter = "Manual Focus",
                    requested = "${requested.focusDistanceDiopters}D",
                    applied = "AUTO AF",
                    status = CapabilityStatus.UNAVAILABLE,
                    reason = "Fixed-focus lens or CONTROL_AF_MODE_OFF unavailable"
                )
            } else {
                val maxDiopters = lens.minimumFocusDistanceDiopters.value
                val requestedDist = requested.focusDistanceDiopters ?: 0f
                val clamped = requestedDist.coerceIn(0f, maxDiopters)
                if (clamped != requestedDist) {
                    adjustments += CompatibilityAdjustment(
                        parameter = "Focus Distance",
                        requested = String.format("%.2fD", requestedDist),
                        applied = String.format("%.2fD", clamped),
                        status = lens.minimumFocusDistanceDiopters.status,
                        reason = "Clamped to [0.00D, ${String.format("%.2fD", maxDiopters)}]"
                    )
                }
                outFocusDistance = clamped
            }
        } else {
            outFocusDistance = null
        }

        // 3. EV compensation (only meaningful in AE auto mode)
        val evRange = photo.exposureCompensationRange.value
        val outEv = if (outManualExposure) {
            0
        } else if (evRange != null && evRange.hasRange) {
            val clampedEv = requested.exposureCompensationIndex.coerceIn(evRange.min, evRange.max)
            if (clampedEv != requested.exposureCompensationIndex) {
                adjustments += CompatibilityAdjustment(
                    parameter = "EV",
                    requested = requested.exposureCompensationIndex.toString(),
                    applied = clampedEv.toString(),
                    status = photo.exposureCompensationRange.status,
                    reason = "Clamped to AE compensation range [${evRange.min}, ${evRange.max}]"
                )
            }
            clampedEv
        } else {
            if (requested.exposureCompensationIndex != 0) {
                adjustments += CompatibilityAdjustment(
                    parameter = "EV",
                    requested = requested.exposureCompensationIndex.toString(),
                    applied = "0",
                    status = CapabilityStatus.UNAVAILABLE,
                    reason = "Exposure compensation unsupported by camera HAL"
                )
            }
            0
        }

        // 4. White Balance
        val supportedAwb = photo.awbModes.value
        val outAwb = if (supportedAwb.contains(requested.awbMode)) {
            requested.awbMode
        } else {
            val fallback = supportedAwb.firstOrNull { it == CameraMetadata.CONTROL_AWB_MODE_AUTO }
                ?: supportedAwb.firstOrNull()
                ?: CameraMetadata.CONTROL_AWB_MODE_AUTO
            adjustments += CompatibilityAdjustment(
                parameter = "AWB",
                requested = requested.awbMode.toString(),
                applied = fallback.toString(),
                status = CapabilityStatus.UNAVAILABLE,
                reason = "Requested white balance mode not listed in CONTROL_AWB_AVAILABLE_MODES"
            )
            fallback
        }

        // 5. Zoom Ratio
        val zRange = lens.zoomRatioRange.value
        val outZoom = requested.zoomRatio.coerceIn(zRange.min, zRange.max)
        if (kotlin.math.abs(outZoom - requested.zoomRatio) > 0.001f) {
            adjustments += CompatibilityAdjustment(
                parameter = "Zoom",
                requested = String.format("%.2fx", requested.zoomRatio),
                applied = String.format("%.2fx", outZoom),
                status = lens.zoomRatioRange.status,
                reason = "Clamped to supported zoom range [${zRange.min}x, ${zRange.max}x]"
            )
        }

        // 6. AE/AF/AWB Locks
        val outAeLock = requested.aeLock && photo.aeLockAvailable.value && !outManualExposure
        if (requested.aeLock && !photo.aeLockAvailable.value) {
            adjustments += CompatibilityAdjustment(
                parameter = "AE Lock",
                requested = "ON",
                applied = "OFF",
                status = CapabilityStatus.UNAVAILABLE,
                reason = "CONTROL_AE_LOCK_AVAILABLE is false"
            )
        }
        val outAwbLock = requested.awbLock && photo.awbLockAvailable.value
        if (requested.awbLock && !photo.awbLockAvailable.value) {
            adjustments += CompatibilityAdjustment(
                parameter = "AWB Lock",
                requested = "ON",
                applied = "OFF",
                status = CapabilityStatus.UNAVAILABLE,
                reason = "CONTROL_AWB_LOCK_AVAILABLE is false"
            )
        }
        val hasAf = photo.afModes.value.any { it != CameraMetadata.CONTROL_AF_MODE_OFF }
        val outAfLock = requested.afLock && hasAf && !outManualFocus

        // 7. RAW capture
        val outRaw = requested.rawEnabled && photo.rawCapture.value && profile.streamCapabilities.rawSizes.isNotEmpty()
        if (requested.rawEnabled && !outRaw) {
            adjustments += CompatibilityAdjustment(
                parameter = "RAW DNG",
                requested = "ON",
                applied = "OFF",
                status = CapabilityStatus.UNAVAILABLE,
                reason = "RAW_SENSOR capability or output sizes unavailable"
            )
        }

        // 8. Flash / Torch
        val outFlash = if (photo.flashAvailable.value) {
            requested.flashMode
        } else {
            if (requested.flashMode != FlashMode.OFF) {
                adjustments += CompatibilityAdjustment(
                    parameter = "Flash",
                    requested = requested.flashMode.label,
                    applied = FlashMode.OFF.label,
                    status = CapabilityStatus.UNAVAILABLE,
                    reason = "FLASH_INFO_AVAILABLE is false"
                )
            }
            FlashMode.OFF
        }

        val validated = requested.copy(
            isManualExposure = outManualExposure,
            iso = outIso,
            exposureTimeNs = outShutter,
            isManualFocus = outManualFocus,
            focusDistanceDiopters = outFocusDistance,
            exposureCompensationIndex = outEv,
            awbMode = outAwb,
            zoomRatio = outZoom,
            aeLock = outAeLock,
            afLock = outAfLock,
            awbLock = outAwbLock,
            rawEnabled = outRaw,
            flashMode = outFlash
        )

        return CompatibilityReport(
            cameraId = profile.cameraId,
            isFullySupported = adjustments.isEmpty(),
            validatedSettings = validated,
            adjustments = adjustments,
            unavailableControls = unavailable
        )
    }
}
