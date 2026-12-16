package com.example.util

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

enum class CameraPermissionState {
    GRANTED,
    NOT_REQUESTED,
    DENIED_CAN_RETRY,
    PERMANENTLY_DENIED
}

class PermissionManager(private val context: Context) {

    private val prefs by lazy {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun isCameraGranted(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED

    fun markCameraPermissionRequested() {
        prefs.edit().putBoolean(KEY_CAMERA_REQUESTED, true).apply()
    }

    fun hasRequestedCameraPermissionBefore(): Boolean =
        prefs.getBoolean(KEY_CAMERA_REQUESTED, false)

    fun evaluateCameraPermissionState(activity: Activity?): CameraPermissionState {
        if (isCameraGranted()) return CameraPermissionState.GRANTED
        if (!hasRequestedCameraPermissionBefore()) return CameraPermissionState.NOT_REQUESTED

        val showRationale = activity?.let {
            ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.CAMERA)
        } ?: false

        return if (showRationale) {
            CameraPermissionState.DENIED_CAN_RETRY
        } else {
            CameraPermissionState.PERMANENTLY_DENIED
        }
    }

    fun isRecordAudioGranted(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    fun markAudioPermissionRequested() {
        prefs.edit().putBoolean(KEY_AUDIO_REQUESTED, true).apply()
    }

    fun hasRequestedAudioPermissionBefore(): Boolean =
        prefs.getBoolean(KEY_AUDIO_REQUESTED, false)

    fun evaluateAudioPermissionState(activity: Activity?): CameraPermissionState {
        if (isRecordAudioGranted()) return CameraPermissionState.GRANTED
        if (!hasRequestedAudioPermissionBefore()) return CameraPermissionState.NOT_REQUESTED

        val showRationale = activity?.let {
            ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.RECORD_AUDIO)
        } ?: false

        return if (showRationale) {
            CameraPermissionState.DENIED_CAN_RETRY
        } else {
            CameraPermissionState.PERMANENTLY_DENIED
        }
    }

    fun isOnboardingCompleted(): Boolean =
        prefs.getBoolean(KEY_ONBOARDING_DONE, false)

    fun setOnboardingCompleted(completed: Boolean = true) {
        prefs.edit().putBoolean(KEY_ONBOARDING_DONE, completed).apply()
    }

    fun createAppSettingsIntent(): Intent =
        Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null)
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    companion object {
        private const val PREFS_NAME = "vijays_view_permissions"
        private const val KEY_CAMERA_REQUESTED = "camera_requested_once"
        private const val KEY_AUDIO_REQUESTED = "audio_requested_once"
        private const val KEY_ONBOARDING_DONE = "onboarding_completed_v1"
    }
}
