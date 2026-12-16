package com.example.video

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class PendingVideoOutput(
    val uri: Uri,
    val displayName: String,
    val parcelFileDescriptor: ParcelFileDescriptor?,
    val legacyFile: File?
)

/**
 * Manages scoped MediaStore video creation in Movies/VijaysView using IS_PENDING,
 * atomic finalization, and guaranteed cleanup on failed or aborted recordings.
 * Requires zero broad external storage permissions.
 */
class VideoMetadataManager(private val context: Context) {

    private val timestampFormat = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)

    fun createPendingVideoOutput(
        profileId: CinemaProfileId,
        fps: Int,
        isTimelapse: Boolean = false
    ): PendingVideoOutput? {
        val prefix = if (isTimelapse) "VV_TL" else "VV_VID"
        val stamp = timestampFormat.format(Date())
        val tag = profileId.name.lowercase(Locale.US).take(12)
        val fileName = "${prefix}_${stamp}_${tag}_${fps}fps.mp4"

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.DATE_TAKEN, System.currentTimeMillis())
                put(MediaStore.Video.Media.RELATIVE_PATH, RELATIVE_MOVIES_PATH)
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return null
            val pfd = runCatching { resolver.openFileDescriptor(uri, "rw") }.getOrNull()
            if (pfd == null) {
                runCatching { resolver.delete(uri, null, null) }
                return null
            }
            PendingVideoOutput(
                uri = uri,
                displayName = fileName,
                parcelFileDescriptor = pfd,
                legacyFile = null
            )
        } else {
            val dir = legacyMoviesDir()
            val file = File(dir, fileName)
            PendingVideoOutput(
                uri = Uri.fromFile(file),
                displayName = fileName,
                parcelFileDescriptor = null,
                legacyFile = file
            )
        }
    }

    fun finalizePendingOutput(output: PendingVideoOutput, durationMs: Long): Uri? {
        runCatching { output.parcelFileDescriptor?.close() }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.IS_PENDING, 0)
                if (durationMs > 0L) {
                    put(MediaStore.Video.Media.DURATION, durationMs)
                }
            }
            return runCatching {
                resolver.update(output.uri, values, null, null)
                output.uri
            }.getOrElse {
                cleanupFailedOutput(output)
                null
            }
        } else {
            val file = output.legacyFile
            return if (file != null && file.exists() && file.length() > 0L) {
                output.uri
            } else {
                cleanupFailedOutput(output)
                null
            }
        }
    }

    fun cleanupFailedOutput(output: PendingVideoOutput?) {
        if (output == null) return
        runCatching { output.parcelFileDescriptor?.close() }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { context.contentResolver.delete(output.uri, null, null) }
        } else {
            runCatching { output.legacyFile?.delete() }
        }
    }

    private fun legacyMoviesDir(): File {
        val base = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir
        return File(base, "VijaysView").apply { if (!exists()) mkdirs() }
    }

    companion object {
        val RELATIVE_MOVIES_PATH: String = "${Environment.DIRECTORY_MOVIES}/VijaysView"
    }
}
