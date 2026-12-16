package com.example.util

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.DngCreator
import android.hardware.camera2.TotalCaptureResult
import android.media.Image
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class CapturedMediaItem(
    val id: Long,
    val uri: Uri,
    val displayName: String,
    val dateTakenMs: Long,
    val width: Int,
    val height: Int,
    val sizeBytes: Long,
    val mimeType: String,
    val isRawDng: Boolean
)

data class PhotoExifMetadata(
    val iso: String?,
    val shutterSpeed: String?,
    val aperture: String?,
    val focalLength: String?,
    val deviceModel: String?,
    val dimensions: String?,
    val dateTaken: String?
)

class MediaStoreRepository(private val context: Context) {

    private val fileTimestampFormat = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US)

    suspend fun saveJpeg(
        jpegBytes: ByteArray,
        orientationDegrees: Int,
        timestampMs: Long = System.currentTimeMillis()
    ): Uri? = withContext(Dispatchers.IO) {
        val fileName = "VV_${fileTimestampFormat.format(Date(timestampMs))}.jpg"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.DATE_TAKEN, timestampMs)
                put(MediaStore.Images.Media.RELATIVE_PATH, RELATIVE_PICTURES_PATH)
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }

            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: return@withContext null

            val wroteSuccessfully = runCatching {
                resolver.openOutputStream(uri)?.use { out ->
                    out.write(jpegBytes)
                    out.flush()
                } ?: error("Unable to open MediaStore output stream")

                // Ensure EXIF orientation tag is explicitly consistent
                runCatching {
                    resolver.openFileDescriptor(uri, "rw")?.use { pfd ->
                        val exif = ExifInterface(pfd.fileDescriptor)
                        val existingOrientation = exif.getAttributeInt(
                            ExifInterface.TAG_ORIENTATION,
                            ExifInterface.ORIENTATION_UNDEFINED
                        )
                        if (existingOrientation == ExifInterface.ORIENTATION_UNDEFINED ||
                            existingOrientation == ExifInterface.ORIENTATION_NORMAL
                        ) {
                            val tag = degreesToExifOrientation(orientationDegrees)
                            if (tag != ExifInterface.ORIENTATION_NORMAL) {
                                exif.setAttribute(ExifInterface.TAG_ORIENTATION, tag.toString())
                                exif.saveAttributes()
                            }
                        }
                    }
                }
            }.isSuccess

            if (wroteSuccessfully) {
                val finalizeValues = ContentValues().apply {
                    put(MediaStore.Images.Media.IS_PENDING, 0)
                }
                resolver.update(uri, finalizeValues, null, null)
                uri
            } else {
                runCatching { resolver.delete(uri, null, null) }
                null
            }
        } else {
            val dir = legacyCaptureDir()
            val file = File(dir, fileName)
            runCatching {
                FileOutputStream(file).use { out ->
                    out.write(jpegBytes)
                    out.flush()
                }
                runCatching {
                    val exif = ExifInterface(file.absolutePath)
                    val existing = exif.getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_UNDEFINED
                    )
                    if (existing == ExifInterface.ORIENTATION_UNDEFINED || existing == ExifInterface.ORIENTATION_NORMAL) {
                        val tag = degreesToExifOrientation(orientationDegrees)
                        if (tag != ExifInterface.ORIENTATION_NORMAL) {
                            exif.setAttribute(ExifInterface.TAG_ORIENTATION, tag.toString())
                            exif.saveAttributes()
                        }
                    }
                }
                Uri.fromFile(file)
            }.getOrNull()
        }
    }

    suspend fun saveRawDng(
        characteristics: CameraCharacteristics,
        captureResult: TotalCaptureResult,
        rawImage: Image,
        orientationDegrees: Int,
        timestampMs: Long = System.currentTimeMillis()
    ): Uri? = withContext(Dispatchers.IO) {
        val fileName = "VV_${fileTimestampFormat.format(Date(timestampMs))}.dng"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/x-adobe-dng")
                put(MediaStore.Images.Media.DATE_TAKEN, timestampMs)
                put(MediaStore.Images.Media.RELATIVE_PATH, RELATIVE_PICTURES_PATH)
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }

            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: return@withContext null

            val wroteSuccessfully = runCatching {
                DngCreator(characteristics, captureResult).use { dngCreator ->
                    dngCreator.setOrientation(degreesToExifOrientation(orientationDegrees))
                    resolver.openOutputStream(uri)?.use { out ->
                        dngCreator.writeImage(out, rawImage)
                        out.flush()
                    } ?: error("Unable to open DNG output stream")
                }
            }.isSuccess

            if (wroteSuccessfully) {
                val finalizeValues = ContentValues().apply {
                    put(MediaStore.Images.Media.IS_PENDING, 0)
                }
                resolver.update(uri, finalizeValues, null, null)
                uri
            } else {
                runCatching { resolver.delete(uri, null, null) }
                null
            }
        } else {
            val dir = legacyCaptureDir()
            val file = File(dir, fileName)
            runCatching {
                DngCreator(characteristics, captureResult).use { dngCreator ->
                    dngCreator.setOrientation(degreesToExifOrientation(orientationDegrees))
                    FileOutputStream(file).use { out ->
                        dngCreator.writeImage(out, rawImage)
                        out.flush()
                    }
                }
                Uri.fromFile(file)
            }.getOrNull()
        }
    }

    suspend fun loadCapturedMedia(): List<CapturedMediaItem> = withContext(Dispatchers.IO) {
        val items = mutableListOf<CapturedMediaItem>()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val projection = arrayOf(
                MediaStore.Images.Media._ID,
                MediaStore.Images.Media.DISPLAY_NAME,
                MediaStore.Images.Media.DATE_TAKEN,
                MediaStore.Images.Media.DATE_ADDED,
                MediaStore.Images.Media.WIDTH,
                MediaStore.Images.Media.HEIGHT,
                MediaStore.Images.Media.SIZE,
                MediaStore.Images.Media.MIME_TYPE,
                MediaStore.Images.Media.RELATIVE_PATH
            )

            val selection = "${MediaStore.Images.Media.RELATIVE_PATH} LIKE ? AND ${MediaStore.Images.Media.IS_PENDING} = 0"
            val selectionArgs = arrayOf("%VijaysView%")
            val sortOrder = "${MediaStore.Images.Media.DATE_TAKEN} DESC, ${MediaStore.Images.Media.DATE_ADDED} DESC"

            runCatching {
                context.contentResolver.query(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    projection,
                    selection,
                    selectionArgs,
                    sortOrder
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                    val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                    val dateTakenCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_TAKEN)
                    val dateAddedCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
                    val widthCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.WIDTH)
                    val heightCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.HEIGHT)
                    val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE)
                    val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.MIME_TYPE)

                    while (cursor.moveToNext()) {
                        val id = cursor.getLong(idCol)
                        val name = cursor.getString(nameCol) ?: "VV_$id.jpg"
                        val taken = cursor.getLong(dateTakenCol).takeIf { it > 0L }
                            ?: (cursor.getLong(dateAddedCol) * 1000L)
                        val mime = cursor.getString(mimeCol) ?: "image/jpeg"
                        val isRaw = mime.contains("dng", ignoreCase = true) ||
                            name.endsWith(".dng", ignoreCase = true)
                        val contentUri = ContentUris.withAppendedId(
                            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                            id
                        )
                        items += CapturedMediaItem(
                            id = id,
                            uri = contentUri,
                            displayName = name,
                            dateTakenMs = taken,
                            width = cursor.getInt(widthCol),
                            height = cursor.getInt(heightCol),
                            sizeBytes = cursor.getLong(sizeCol),
                            mimeType = mime,
                            isRawDng = isRaw
                        )
                    }
                }
            }
        } else {
            val dir = legacyCaptureDir()
            dir.listFiles()
                ?.filter { it.isFile && (it.name.endsWith(".jpg", true) || it.name.endsWith(".dng", true)) }
                ?.sortedByDescending { it.lastModified() }
                ?.forEach { file ->
                    val isRaw = file.name.endsWith(".dng", true)
                    items += CapturedMediaItem(
                        id = file.absolutePath.hashCode().toLong(),
                        uri = Uri.fromFile(file),
                        displayName = file.name,
                        dateTakenMs = file.lastModified(),
                        width = 0,
                        height = 0,
                        sizeBytes = file.length(),
                        mimeType = if (isRaw) "image/x-adobe-dng" else "image/jpeg",
                        isRawDng = isRaw
                    )
                }
        }

        items
    }

    suspend fun readExifMetadata(uri: Uri): PhotoExifMetadata = withContext(Dispatchers.IO) {
        runCatching {
            val exif = if (uri.scheme == "file") {
                ExifInterface(requireNotNull(uri.path))
            } else {
                context.contentResolver.openInputStream(uri)?.use { ExifInterface(it) }
            } ?: return@withContext emptyExif()

            val iso = exif.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)
                ?: exif.getAttribute(ExifInterface.TAG_ISO_SPEED)
            val expRaw = exif.getAttributeDouble(ExifInterface.TAG_EXPOSURE_TIME, -1.0)
            val expLabel = if (expRaw > 0.0) {
                if (expRaw >= 1.0) {
                    String.format(Locale.US, "%.1fs", expRaw)
                } else {
                    val denom = (1.0 / expRaw).toInt().coerceAtLeast(1)
                    "1/${denom}s"
                }
            } else null

            val fNumber = exif.getAttributeDouble(ExifInterface.TAG_F_NUMBER, -1.0)
            val apertureLabel = if (fNumber > 0.0) String.format(Locale.US, "f/%.1f", fNumber) else null

            val focalRaw = exif.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, -1.0)
            val focalLabel = if (focalRaw > 0.0) String.format(Locale.US, "%.1fmm", focalRaw) else null

            val width = exif.getAttributeInt(ExifInterface.TAG_IMAGE_WIDTH, 0)
            val height = exif.getAttributeInt(ExifInterface.TAG_IMAGE_LENGTH, 0)
            val dims = if (width > 0 && height > 0) "${width} × ${height}" else null

            PhotoExifMetadata(
                iso = iso?.let { "ISO $it" },
                shutterSpeed = expLabel,
                aperture = apertureLabel,
                focalLength = focalLabel,
                deviceModel = exif.getAttribute(ExifInterface.TAG_MODEL),
                dimensions = dims,
                dateTaken = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                    ?: exif.getAttribute(ExifInterface.TAG_DATETIME)
            )
        }.getOrDefault(emptyExif())
    }

    suspend fun deleteMedia(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            if (uri.scheme == "file") {
                File(requireNotNull(uri.path)).delete()
            } else {
                context.contentResolver.delete(uri, null, null) > 0
            }
        }.getOrDefault(false)
    }

    private fun legacyCaptureDir(): File {
        val base = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: context.filesDir
        return File(base, "VijaysView").apply { if (!exists()) mkdirs() }
    }

    private fun emptyExif() = PhotoExifMetadata(null, null, null, null, null, null, null)

    companion object {
        private val RELATIVE_PICTURES_PATH = "${Environment.DIRECTORY_PICTURES}/VijaysView"

        fun degreesToExifOrientation(degrees: Int): Int = when (((degrees % 360) + 360) % 360) {
            90 -> ExifInterface.ORIENTATION_ROTATE_90
            180 -> ExifInterface.ORIENTATION_ROTATE_180
            270 -> ExifInterface.ORIENTATION_ROTATE_270
            else -> ExifInterface.ORIENTATION_NORMAL
        }
    }
}
