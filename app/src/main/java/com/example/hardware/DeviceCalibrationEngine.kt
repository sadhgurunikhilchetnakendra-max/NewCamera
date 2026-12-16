package com.example.hardware

import android.content.Context
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.os.Build
import java.io.File
import kotlin.math.abs

class DeviceCalibrationEngine(private val context: Context) {

    private val storageFile: File
        get() = File(context.filesDir, CALIBRATION_FILENAME)

    fun loadPersistedMatrixIfMatching(freshMatrix: DeviceCapabilityMatrix): DeviceCapabilityMatrix {
        val cached = runCatching {
            if (!storageFile.exists()) return freshMatrix
            DeviceCapabilityMatrix.fromJson(storageFile.readText())
        }.getOrNull() ?: return freshMatrix

        // Verify same OS build and camera set before merging historical verification statuses
        val sameDevice = cached.deviceIdentity.buildFingerprint == freshMatrix.deviceIdentity.buildFingerprint &&
            cached.deviceIdentity.cameraIds == freshMatrix.deviceIdentity.cameraIds
        if (!sameDevice) return freshMatrix

        val cachedById = cached.cameras.associateBy { it.cameraId }
        val mergedCameras = freshMatrix.cameras.map { fresh ->
            val old = cachedById[fresh.cameraId] ?: return@map fresh
            mergeVerificationStatuses(fresh, old)
        }

        val summary = CameraHardwareProfiler.computeSummary(
            cameras = mergedCameras,
            lastCalibratedAtMs = cached.calibrationSummary.lastCalibratedAtMs
        )

        return freshMatrix.copy(
            cameras = mergedCameras,
            calibrationSummary = summary,
            lastKnownGoodConfigs = cached.lastKnownGoodConfigs
        )
    }

    fun recordRuntimeCaptureObservation(
        matrix: DeviceCapabilityMatrix,
        cameraId: String,
        result: TotalCaptureResult,
        requestedSettings: CameraRequestedSettings
    ): DeviceCapabilityMatrix {
        val index = matrix.cameras.indexOfFirst { it.cameraId == cameraId }
        if (index == -1) return matrix

        val existing = matrix.cameras[index]
        var photo = existing.photoCapabilities
        var lens = existing.lensProfile
        var changed = false

        val observedIso = result.get(CaptureResult.SENSOR_SENSITIVITY)
        val observedExposure = result.get(CaptureResult.SENSOR_EXPOSURE_TIME)
        val observedFocus = result.get(CaptureResult.LENS_FOCUS_DISTANCE)
        val observedAeMode = result.get(CaptureResult.CONTROL_AE_MODE)
        val observedAeLock = result.get(CaptureResult.CONTROL_AE_LOCK)
        val observedAwbLock = result.get(CaptureResult.CONTROL_AWB_LOCK)
        val observedZoom = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            result.get(CaptureResult.CONTROL_ZOOM_RATIO)
        } else {
            null
        }

        // Verify readSensorSettings if ISO & exposure are actively reported
        if (observedIso != null && observedExposure != null && photo.readSensorSettings.status != CapabilityStatus.VERIFIED) {
            photo = photo.copy(readSensorSettings = photo.readSensorSettings.copy(status = CapabilityStatus.VERIFIED))
            changed = true
        }

        // Verify manual exposure responsiveness non-intrusively when user engages manual controls
        if (requestedSettings.isManualExposure && observedAeMode == CaptureResult.CONTROL_AE_MODE_OFF) {
            if (photo.aeModeOff.status != CapabilityStatus.VERIFIED) {
                photo = photo.copy(aeModeOff = photo.aeModeOff.copy(status = CapabilityStatus.VERIFIED))
                changed = true
            }
            val reqIso = requestedSettings.iso
            if (reqIso != null && observedIso != null && abs(observedIso - reqIso) <= (reqIso * 0.12f).coerceAtLeast(15f)) {
                if (photo.isoRange.status != CapabilityStatus.VERIFIED || photo.manualSensor.status != CapabilityStatus.VERIFIED) {
                    photo = photo.copy(
                        isoRange = photo.isoRange.copy(status = CapabilityStatus.VERIFIED),
                        manualSensor = photo.manualSensor.copy(status = CapabilityStatus.VERIFIED)
                    )
                    changed = true
                }
            }
            val reqExp = requestedSettings.exposureTimeNs
            if (reqExp != null && observedExposure != null) {
                val tolerance = (reqExp * 0.12).toLong().coerceAtLeast(100_000L)
                if (abs(observedExposure - reqExp) <= tolerance && photo.exposureTimeRangeNs.status != CapabilityStatus.VERIFIED) {
                    photo = photo.copy(
                        exposureTimeRangeNs = photo.exposureTimeRangeNs.copy(status = CapabilityStatus.VERIFIED)
                    )
                    changed = true
                }
            }
        }

        // Verify manual focus responsiveness
        if (requestedSettings.isManualFocus && observedFocus != null && requestedSettings.focusDistanceDiopters != null) {
            if (abs(observedFocus - requestedSettings.focusDistanceDiopters) <= 0.35f) {
                if (photo.manualFocus.status != CapabilityStatus.VERIFIED) {
                    photo = photo.copy(manualFocus = photo.manualFocus.copy(status = CapabilityStatus.VERIFIED))
                    lens = lens.copy(
                        minimumFocusDistanceDiopters = lens.minimumFocusDistanceDiopters.copy(status = CapabilityStatus.VERIFIED)
                    )
                    changed = true
                }
            }
        }

        // Verify AE & AWB locks
        if (requestedSettings.aeLock && observedAeLock == true && photo.aeLockAvailable.status != CapabilityStatus.VERIFIED) {
            photo = photo.copy(aeLockAvailable = photo.aeLockAvailable.copy(status = CapabilityStatus.VERIFIED))
            changed = true
        }
        if (requestedSettings.awbLock && observedAwbLock == true && photo.awbLockAvailable.status != CapabilityStatus.VERIFIED) {
            photo = photo.copy(awbLockAvailable = photo.awbLockAvailable.copy(status = CapabilityStatus.VERIFIED))
            changed = true
        }

        // Verify zoom ratio
        if (observedZoom != null && requestedSettings.zoomRatio > 1.05f &&
            abs(observedZoom - requestedSettings.zoomRatio) <= 0.15f &&
            lens.zoomRatioRange.status != CapabilityStatus.VERIFIED
        ) {
            lens = lens.copy(zoomRatioRange = lens.zoomRatioRange.copy(status = CapabilityStatus.VERIFIED))
            changed = true
        }

        if (!changed) return matrix

        val updatedCameras = matrix.cameras.toMutableList()
        updatedCameras[index] = existing.copy(
            lensProfile = lens,
            photoCapabilities = photo
        )

        val now = System.currentTimeMillis()
        val updatedMatrix = matrix.copy(
            cameras = updatedCameras,
            calibrationSummary = CameraHardwareProfiler.computeSummary(updatedCameras, now)
        )
        persist(updatedMatrix)
        return updatedMatrix
    }

    fun recordSessionVerification(
        matrix: DeviceCapabilityMatrix,
        cameraId: String,
        plan: ResolvedSessionPlan,
        aspectRatio: AspectRatioMode,
        succeeded: Boolean
    ): DeviceCapabilityMatrix {
        val index = matrix.cameras.indexOfFirst { it.cameraId == cameraId }
        if (index == -1) return matrix

        val existing = matrix.cameras[index]
        val updatedCombos = existing.streamCapabilities.combinations.map { combo ->
            if (combo.combinationId == plan.combinationId) {
                combo.copy(
                    status = if (succeeded) CapabilityStatus.VERIFIED else CapabilityStatus.UNAVAILABLE,
                    reason = if (succeeded) "Verified by active CameraCaptureSession" else "Rejected by HAL during session configuration"
                )
            } else {
                combo
            }
        }

        var updatedPhoto = existing.photoCapabilities
        if (plan.combinationId == StreamConfigurationEngine.COMBO_PREVIEW_JPEG_RAW) {
            updatedPhoto = updatedPhoto.copy(
                rawCapture = updatedPhoto.rawCapture.copy(
                    status = if (succeeded) CapabilityStatus.VERIFIED else CapabilityStatus.UNVERIFIED
                )
            )
        }

        val updatedCameras = matrix.cameras.toMutableList()
        updatedCameras[index] = existing.copy(
            photoCapabilities = updatedPhoto,
            streamCapabilities = existing.streamCapabilities.copy(combinations = updatedCombos)
        )

        val now = System.currentTimeMillis()
        val updatedLastGood = matrix.lastKnownGoodConfigs.toMutableMap()
        if (succeeded) {
            updatedLastGood[cameraId] = LastKnownGoodConfig(
                cameraId = cameraId,
                aspectRatioName = aspectRatio.name,
                previewSize = plan.previewSize,
                jpegSize = plan.jpegSize,
                rawSize = plan.rawSize,
                verifiedAtMs = now
            )
        }

        val updatedMatrix = matrix.copy(
            cameras = updatedCameras,
            calibrationSummary = CameraHardwareProfiler.computeSummary(updatedCameras, now),
            lastKnownGoodConfigs = updatedLastGood
        )
        persist(updatedMatrix)
        return updatedMatrix
    }

    fun persist(matrix: DeviceCapabilityMatrix) {
        runCatching {
            storageFile.writeText(matrix.toPrettyJson())
        }
    }

    private fun mergeVerificationStatuses(
        fresh: CameraHardwareProfile,
        old: CameraHardwareProfile
    ): CameraHardwareProfile {
        fun <T> preferVerified(newEntry: CapabilityEntry<T>, oldEntry: CapabilityEntry<T>): CapabilityEntry<T> {
            return if (newEntry.status != CapabilityStatus.UNAVAILABLE && oldEntry.status == CapabilityStatus.VERIFIED) {
                newEntry.copy(status = CapabilityStatus.VERIFIED)
            } else {
                newEntry
            }
        }

        val mergedPhoto = fresh.photoCapabilities.copy(
            manualSensor = preferVerified(fresh.photoCapabilities.manualSensor, old.photoCapabilities.manualSensor),
            readSensorSettings = preferVerified(fresh.photoCapabilities.readSensorSettings, old.photoCapabilities.readSensorSettings),
            rawCapture = preferVerified(fresh.photoCapabilities.rawCapture, old.photoCapabilities.rawCapture),
            aeModeOff = preferVerified(fresh.photoCapabilities.aeModeOff, old.photoCapabilities.aeModeOff),
            manualFocus = preferVerified(fresh.photoCapabilities.manualFocus, old.photoCapabilities.manualFocus),
            isoRange = preferVerified(fresh.photoCapabilities.isoRange, old.photoCapabilities.isoRange),
            exposureTimeRangeNs = preferVerified(fresh.photoCapabilities.exposureTimeRangeNs, old.photoCapabilities.exposureTimeRangeNs),
            aeLockAvailable = preferVerified(fresh.photoCapabilities.aeLockAvailable, old.photoCapabilities.aeLockAvailable),
            awbLockAvailable = preferVerified(fresh.photoCapabilities.awbLockAvailable, old.photoCapabilities.awbLockAvailable)
        )

        val mergedLens = fresh.lensProfile.copy(
            minimumFocusDistanceDiopters = preferVerified(
                fresh.lensProfile.minimumFocusDistanceDiopters,
                old.lensProfile.minimumFocusDistanceDiopters
            ),
            zoomRatioRange = preferVerified(fresh.lensProfile.zoomRatioRange, old.lensProfile.zoomRatioRange)
        )

        val oldCombosById = old.streamCapabilities.combinations.associateBy { it.combinationId }
        val mergedCombos = fresh.streamCapabilities.combinations.map { combo ->
            val prev = oldCombosById[combo.combinationId]
            if (prev != null && prev.status == CapabilityStatus.VERIFIED && combo.status != CapabilityStatus.UNAVAILABLE) {
                combo.copy(status = CapabilityStatus.VERIFIED, reason = prev.reason)
            } else {
                combo
            }
        }

        return fresh.copy(
            lensProfile = mergedLens,
            photoCapabilities = mergedPhoto,
            streamCapabilities = fresh.streamCapabilities.copy(combinations = mergedCombos)
        )
    }

    companion object {
        private const val CALIBRATION_FILENAME = "vijays_view_calibration_v1.json"
    }
}
