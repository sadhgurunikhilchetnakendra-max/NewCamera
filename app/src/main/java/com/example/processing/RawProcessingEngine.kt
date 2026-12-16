package com.example.processing

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.example.hardware.CameraHardwareProfile
import com.example.util.MediaStoreRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.File

@Serializable
data class RawDevelopmentSidecar(
    val sourceUri: String,
    val sourceDisplayName: String,
    val isRawDng: Boolean,
    val updatedAtMs: Long,
    val sourceIso: Int? = null,
    val sourceExposureSeconds: Double? = null,
    val sourceAperture: Float? = null,
    val sourceFocalLengthMm: Float? = null,
    val recipe: PostProcessRecipe = PostProcessRecipe()
)

data class DevelopedExportResult(
    val exportedUri: Uri?,
    val sidecarSaved: Boolean,
    val message: String
)

class RawProcessingEngine(
    private val context: Context,
    private val processingEngine: CameraProcessingEngine,
    private val mediaStoreRepository: MediaStoreRepository
) {
    private val sidecarDir: File
        get() = File(context.filesDir, "raw_sidecars").apply { if (!exists()) mkdirs() }

    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    suspend fun loadOrCreateSidecar(
        uri: Uri,
        displayName: String,
        isRawDng: Boolean,
        activeProfile: CameraHardwareProfile?
    ): RawDevelopmentSidecar = withContext(Dispatchers.IO) {
        val file = sidecarFileFor(uri)
        if (file.exists()) {
            runCatching { json.decodeFromString<RawDevelopmentSidecar>(file.readText()) }.getOrNull()
                ?.let { return@withContext it }
        }

        val exifData = runCatching {
            val exif = if (uri.scheme == "file") {
                ExifInterface(requireNotNull(uri.path))
            } else {
                context.contentResolver.openInputStream(uri)?.use { ExifInterface(it) }
            }
            if (exif != null) {
                val iso = exif.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)?.toIntOrNull()
                val exp = exif.getAttributeDouble(ExifInterface.TAG_EXPOSURE_TIME, -1.0).takeIf { it > 0.0 }
                val ap = exif.getAttributeDouble(ExifInterface.TAG_F_NUMBER, -1.0).takeIf { it > 0.0 }?.toFloat()
                val fl = exif.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, -1.0).takeIf { it > 0.0 }?.toFloat()
                QuadExif(iso, exp, ap, fl)
            } else {
                QuadExif(null, null, null, null)
            }
        }.getOrDefault(QuadExif(null, null, null, null))

        val opticalMeta = OpticalCorrectionMetadata(
            vignetteCorrectionStrength = 0f,
            distortionCorrectionApplied = false,
            chromaticAberrationCorrectionApplied = false,
            lensFocalLengthMm = exifData.focalLength ?: activeProfile?.lensProfile?.focalLengthsMm?.value?.firstOrNull(),
            lensAperture = exifData.aperture ?: activeProfile?.lensProfile?.apertures?.value?.firstOrNull()
        )

        RawDevelopmentSidecar(
            sourceUri = uri.toString(),
            sourceDisplayName = displayName,
            isRawDng = isRawDng,
            updatedAtMs = System.currentTimeMillis(),
            sourceIso = exifData.iso,
            sourceExposureSeconds = exifData.exposure,
            sourceAperture = exifData.aperture,
            sourceFocalLengthMm = exifData.focalLength,
            recipe = PostProcessRecipe(opticalCorrection = opticalMeta)
        )
    }

    suspend fun saveSidecar(sidecar: RawDevelopmentSidecar): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val updated = sidecar.copy(updatedAtMs = System.currentTimeMillis())
            sidecarFileFor(Uri.parse(sidecar.sourceUri)).writeText(json.encodeToString(updated))
            true
        }.getOrDefault(false)
    }

    suspend fun decodePreviewBitmap(uri: Uri, maxDimension: Int = 1080): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            openStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

            var sampleSize = 1
            while ((bounds.outWidth / sampleSize) > maxDimension || (bounds.outHeight / sampleSize) > maxDimension) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            openStream(uri)?.use { BitmapFactory.decodeStream(it, null, decodeOpts) }
        }.getOrNull()
    }

    suspend fun renderPreview(
        basePreview: Bitmap,
        recipe: PostProcessRecipe
    ): Bitmap = processingEngine.processNonDestructive(basePreview, recipe)

    /**
     * Non-destructively exports a newly developed JPEG copy to Pictures/VijaysView
     * and persists the JSON sidecar. Never overwrites the original JPEG or RAW DNG!
     */
    suspend fun exportDevelopedCopy(
        uri: Uri,
        sidecar: RawDevelopmentSidecar,
        applyDocumentScan: Boolean = false
    ): DevelopedExportResult = withContext(Dispatchers.IO) {
        val fullBitmap = decodePreviewBitmap(uri, maxDimension = 2560)
            ?: return@withContext DevelopedExportResult(
                exportedUri = null,
                sidecarSaved = false,
                message = "Unable to decode source image for development"
            )

        val developed = try {
            if (applyDocumentScan) {
                processingEngine.processDocumentScan(fullBitmap).bitmap
            } else {
                processingEngine.processNonDestructive(fullBitmap, sidecar.recipe)
            }
        } finally {
            fullBitmap.recycle()
        }

        val bytes = try {
            ByteArrayOutputStream().use { out ->
                developed.compress(Bitmap.CompressFormat.JPEG, 95, out)
                out.toByteArray()
            }
        } finally {
            developed.recycle()
        }

        val savedUri = mediaStoreRepository.saveJpeg(
            jpegBytes = bytes,
            orientationDegrees = 0,
            timestampMs = System.currentTimeMillis()
        )
        val sidecarOk = saveSidecar(sidecar)

        DevelopedExportResult(
            exportedUri = savedUri,
            sidecarSaved = sidecarOk,
            message = if (savedUri != null) {
                "Developed non-destructive copy saved to Pictures/VijaysView"
            } else {
                "Failed saving developed copy"
            }
        )
    }

    /**
     * Applies Layer C creative post-processing automatically right after capture (e.g., Film Analog,
     * 90s Digicam, Document Scan) and returns the processed JPEG bytes while keeping original untouched.
     */
    suspend fun processCapturedJpegNonDestructive(
        jpegBytes: ByteArray,
        recipe: PostProcessRecipe,
        isDocumentScan: Boolean
    ): ByteArray? = withContext(Dispatchers.Default) {
        if (!isDocumentScan && recipe.isIdentity) return@withContext null
        val decoded = BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size) ?: return@withContext null
        val processed = try {
            if (isDocumentScan) {
                processingEngine.processDocumentScan(decoded).bitmap
            } else {
                processingEngine.processNonDestructive(decoded, recipe)
            }
        } finally {
            decoded.recycle()
        }
        try {
            ByteArrayOutputStream().use { out ->
                processed.compress(Bitmap.CompressFormat.JPEG, 95, out)
                out.toByteArray()
            }
        } finally {
            processed.recycle()
        }
    }

    /**
     * Memory-safe incremental Lighten (maximum-luminance pixel blending) stacker for
     * Star Trails and Light Painting. Decodes frames one at a time, accumulates the brightest
     * pixel at each coordinate without sky overexposure, and saves the composite JPEG to Pictures/VijaysView.
     */
    suspend fun stackLightenFramesToMediaStore(
        frameUris: List<Uri>,
        maxDimension: Int = 2048
    ): Uri? = withContext(Dispatchers.IO) {
        if (frameUris.isEmpty()) return@withContext null
        val first = decodePreviewBitmap(frameUris.first(), maxDimension = maxDimension) ?: return@withContext null
        val w = first.width
        val h = first.height
        val accPixels = IntArray(w * h)
        first.getPixels(accPixels, 0, w, 0, 0, w, h)
        first.recycle()

        val nextPixels = IntArray(w * h)
        for (i in 1 until frameUris.size) {
            val bmp = decodePreviewBitmap(frameUris[i], maxDimension = maxDimension) ?: continue
            val aligned = if (bmp.width == w && bmp.height == h) {
                bmp
            } else {
                Bitmap.createScaledBitmap(bmp, w, h, true).also { bmp.recycle() }
            }
            aligned.getPixels(nextPixels, 0, w, 0, 0, w, h)
            aligned.recycle()
            processingEngine.blendLightenMaxLuminanceInPlace(accPixels, nextPixels)
        }

        val composite = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(accPixels, 0, w, 0, 0, w, h)
        }
        val jpegBytes = try {
            ByteArrayOutputStream().use { out ->
                composite.compress(Bitmap.CompressFormat.JPEG, 95, out)
                out.toByteArray()
            }
        } finally {
            composite.recycle()
        }

        mediaStoreRepository.saveJpeg(
            jpegBytes = jpegBytes,
            orientationDegrees = 0,
            timestampMs = System.currentTimeMillis()
        )
    }

    private fun openStream(uri: Uri) = if (uri.scheme == "file") {
        File(requireNotNull(uri.path)).inputStream()
    } else {
        context.contentResolver.openInputStream(uri)
    }

    private fun sidecarFileFor(uri: Uri): File {
        val safeKey = uri.toString().hashCode().toUInt().toString(16)
        return File(sidecarDir, "sidecar_$safeKey.json")
    }

    private data class QuadExif(
        val iso: Int?,
        val exposure: Double?,
        val aperture: Float?,
        val focalLength: Float?
    )
}
