package com.example.hardware

import android.content.Context
import android.hardware.camera2.CameraManager
import android.os.Build
import kotlinx.serialization.Serializable

@Serializable
data class DeviceIdentity(
    val manufacturer: String,
    val brand: String,
    val model: String,
    val codename: String,
    val product: String,
    val hardware: String,
    val board: String,
    val socModel: String?,
    val androidVersion: String,
    val apiLevel: Int,
    val buildId: String,
    val buildDisplay: String,
    val buildFingerprint: String,
    val cameraIds: List<String>,
    val detectedAtMs: Long
) {
    val displayTitle: String
        get() {
            val cleanManufacturer = manufacturer.trim()
            val cleanModel = model.trim()
            return if (cleanModel.startsWith(cleanManufacturer, ignoreCase = true)) {
                cleanModel
            } else {
                "$cleanManufacturer $cleanModel".trim()
            }
        }
}

object DeviceIdentityDetector {

    fun detect(context: Context): DeviceIdentity {
        val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
        val cameraIds = runCatching {
            cameraManager?.cameraIdList?.toList().orEmpty()
        }.getOrDefault(emptyList())

        val socModel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Build.SOC_MODEL?.takeIf { it.isNotBlank() && it != Build.UNKNOWN }
        } else {
            null
        }

        return DeviceIdentity(
            manufacturer = Build.MANUFACTURER.orEmpty(),
            brand = Build.BRAND.orEmpty(),
            model = Build.MODEL.orEmpty(),
            codename = Build.DEVICE.orEmpty(),
            product = Build.PRODUCT.orEmpty(),
            hardware = Build.HARDWARE.orEmpty(),
            board = Build.BOARD.orEmpty(),
            socModel = socModel,
            androidVersion = Build.VERSION.RELEASE.orEmpty(),
            apiLevel = Build.VERSION.SDK_INT,
            buildId = Build.ID.orEmpty(),
            buildDisplay = Build.DISPLAY.orEmpty(),
            buildFingerprint = Build.FINGERPRINT.orEmpty(),
            cameraIds = cameraIds,
            detectedAtMs = System.currentTimeMillis()
        )
    }
}
