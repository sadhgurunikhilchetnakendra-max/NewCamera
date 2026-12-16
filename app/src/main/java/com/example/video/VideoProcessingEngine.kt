package com.example.video

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

enum class DeviceThermalLevel(val label: String, val shouldWarn: Boolean, val shouldStop: Boolean) {
    NORMAL("Normal", false, false),
    MODERATE("Warm", true, false),
    SEVERE("Hot — consider stopping", true, false),
    CRITICAL("Critical heat — stopping recording", true, true)
}

data class RecordingHealthSnapshot(
    val thermalLevel: DeviceThermalLevel = DeviceThermalLevel.NORMAL,
    val batteryPercent: Int = 100,
    val isBatteryLow: Boolean = false,
    val warningMessage: String? = null
)

data class TimelapseAssemblyResult(
    val videoUri: Uri?,
    val frameCount: Int,
    val message: String
)

/**
 * Monitors device thermal and battery conditions during long video/timelapse captures,
 * and assembles captured timelapse JPEG frames into an H.264 MP4 saved in Movies/VijaysView
 * on a background dispatcher.
 */
class VideoProcessingEngine(
    private val context: Context,
    private val metadataManager: VideoMetadataManager
) {

    fun inspectDeviceHealth(): RecordingHealthSnapshot {
        val thermal = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val pm = runCatching { context.getSystemService(Context.POWER_SERVICE) as? PowerManager }.getOrNull()
            when (pm?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE) {
                PowerManager.THERMAL_STATUS_CRITICAL,
                PowerManager.THERMAL_STATUS_EMERGENCY,
                PowerManager.THERMAL_STATUS_SHUTDOWN -> DeviceThermalLevel.CRITICAL
                PowerManager.THERMAL_STATUS_SEVERE -> DeviceThermalLevel.SEVERE
                PowerManager.THERMAL_STATUS_MODERATE -> DeviceThermalLevel.MODERATE
                else -> DeviceThermalLevel.NORMAL
            }
        } else {
            DeviceThermalLevel.NORMAL
        }

        val batteryIntent = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val batteryPct = if (level >= 0 && scale > 0) ((level * 100) / scale).coerceIn(0, 100) else 100
        val batteryLow = batteryPct <= 10

        val warning = when {
            thermal.shouldStop -> thermal.label
            thermal.shouldWarn -> "Thermal notice: ${thermal.label}"
            batteryLow -> "Low battery ($batteryPct%) — video saved safely if interrupted"
            else -> null
        }

        return RecordingHealthSnapshot(
            thermalLevel = thermal,
            batteryPercent = batteryPct,
            isBatteryLow = batteryLow,
            warningMessage = warning
        )
    }

    /**
     * Encodes captured timelapse still frames into a 24fps H.264 MP4 in Movies/VijaysView
     * using native MediaCodec + MediaMuxer on Dispatchers.Default.
     */
    suspend fun assembleTimelapseFromUris(
        frameUris: List<Uri>,
        outputFps: Int = 24
    ): TimelapseAssemblyResult = withContext(Dispatchers.Default) {
        if (frameUris.size < 2) {
            return@withContext TimelapseAssemblyResult(
                videoUri = null,
                frameCount = frameUris.size,
                message = "Captured ${frameUris.size} frame(s); at least 2 frames needed for MP4 assembly"
            )
        }

        val pending = metadataManager.createPendingVideoOutput(
            profileId = CinemaProfileId.CINEMATIC_24,
            fps = outputFps,
            isTimelapse = true
        ) ?: return@withContext TimelapseAssemblyResult(
            videoUri = null,
            frameCount = frameUris.size,
            message = "Could not create Movies/VijaysView output file"
        )

        val targetW = 1280
        val targetH = 720
        val tempFile = File(context.cacheDir, "vv_tl_${System.currentTimeMillis()}.mp4")
        var codec: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false

        try {
            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, targetW, targetH).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
                setInteger(MediaFormat.KEY_BIT_RATE, 10_000_000)
                setInteger(MediaFormat.KEY_FRAME_RATE, outputFps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }

            codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()

            muxer = MediaMuxer(tempFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            var trackIndex = -1
            val bufferInfo = MediaCodec.BufferInfo()
            val frameDurationUs = 1_000_000L / outputFps.coerceAtLeast(1)
            var encodedFrames = 0

            for ((index, uri) in frameUris.withIndex()) {
                val bmp = decodeScaledBitmap(uri, targetW, targetH) ?: continue
                val yuv = bitmapToNv12(bmp, targetW, targetH)
                bmp.recycle()

                val inIdx = codec.dequeueInputBuffer(10_000L)
                if (inIdx >= 0) {
                    val inBuf = codec.getInputBuffer(inIdx)
                    if (inBuf != null) {
                        inBuf.clear()
                        inBuf.put(yuv, 0, minOf(yuv.size, inBuf.capacity()))
                        codec.queueInputBuffer(inIdx, 0, minOf(yuv.size, inBuf.capacity()), index * frameDurationUs, 0)
                        encodedFrames++
                    }
                }

                trackIndex = drainEncoder(codec, muxer, bufferInfo, trackIndex, muxerStarted) { started ->
                    muxerStarted = started
                }
            }

            val eosIdx = codec.dequeueInputBuffer(10_000L)
            if (eosIdx >= 0) {
                codec.queueInputBuffer(eosIdx, 0, 0, encodedFrames * frameDurationUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            }
            drainEncoder(codec, muxer, bufferInfo, trackIndex, muxerStarted, endOfStream = true) { started ->
                muxerStarted = started
            }

            runCatching { codec.stop() }
            runCatching { codec.release() }
            codec = null
            if (muxerStarted) runCatching { muxer.stop() }
            runCatching { muxer.release() }
            muxer = null

            if (tempFile.exists() && tempFile.length() > 0L) {
                if (pending.parcelFileDescriptor != null) {
                    android.os.ParcelFileDescriptor.AutoCloseOutputStream(pending.parcelFileDescriptor).use { out ->
                        tempFile.inputStream().use { input -> input.copyTo(out) }
                    }
                } else if (pending.legacyFile != null) {
                    tempFile.copyTo(pending.legacyFile, overwrite = true)
                }
                val durationMs = (encodedFrames * 1000L) / outputFps.coerceAtLeast(1)
                val finalUri = metadataManager.finalizePendingOutput(pending, durationMs)
                TimelapseAssemblyResult(
                    videoUri = finalUri,
                    frameCount = encodedFrames,
                    message = "Timelapse MP4 ($encodedFrames frames) saved to Movies/VijaysView"
                )
            } else {
                metadataManager.cleanupFailedOutput(pending)
                TimelapseAssemblyResult(null, frameUris.size, "Frames saved in Pictures/VijaysView")
            }
        } catch (_: Throwable) {
            metadataManager.cleanupFailedOutput(pending)
            TimelapseAssemblyResult(
                videoUri = null,
                frameCount = frameUris.size,
                message = "Saved ${frameUris.size} timelapse frames in Pictures/VijaysView"
            )
        } finally {
            runCatching { codec?.release() }
            runCatching { muxer?.release() }
            runCatching { tempFile.delete() }
        }
    }

    private fun drainEncoder(
        codec: MediaCodec,
        muxer: MediaMuxer,
        bufferInfo: MediaCodec.BufferInfo,
        initialTrackIndex: Int,
        initialStarted: Boolean,
        endOfStream: Boolean = false,
        onStartedChanged: (Boolean) -> Unit
    ): Int {
        var trackIndex = initialTrackIndex
        var started = initialStarted
        val timeoutUs = if (endOfStream) 25_000L else 5_000L
        var loops = 0
        while (loops < 32) {
            loops++
            val outIdx = codec.dequeueOutputBuffer(bufferInfo, timeoutUs)
            if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER) {
                if (!endOfStream) break
            } else if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                if (!started) {
                    trackIndex = muxer.addTrack(codec.outputFormat)
                    muxer.start()
                    started = true
                    onStartedChanged(true)
                }
            } else if (outIdx >= 0) {
                val outBuf = codec.getOutputBuffer(outIdx)
                if (outBuf != null && (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && bufferInfo.size > 0 && started) {
                    outBuf.position(bufferInfo.offset)
                    outBuf.limit(bufferInfo.offset + bufferInfo.size)
                    muxer.writeSampleData(trackIndex, outBuf, bufferInfo)
                }
                codec.releaseOutputBuffer(outIdx, false)
                if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
            }
        }
        return trackIndex
    }

    private fun decodeScaledBitmap(uri: Uri, targetW: Int, targetH: Int): Bitmap? {
        return runCatching {
            val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
            val raw = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            } ?: return null
            val scaled = Bitmap.createScaledBitmap(raw, targetW, targetH, true)
            if (scaled !== raw) raw.recycle()
            scaled
        }.getOrNull()
    }

    private fun bitmapToNv12(bitmap: Bitmap, width: Int, height: Int): ByteArray {
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val yuv = ByteArray(width * height * 3 / 2)
        var yIdx = 0
        var uvIdx = width * height
        for (j in 0 until height) {
            for (i in 0 until width) {
                val px = pixels[j * width + i]
                val r = (px shr 16) and 0xFF
                val g = (px shr 8) and 0xFF
                val b = px and 0xFF
                val y = ((66 * r + 129 * g + 25 * b + 128) shr 8) + 16
                yuv[yIdx++] = y.coerceIn(0, 255).toByte()
                if (j % 2 == 0 && i % 2 == 0 && uvIdx + 1 < yuv.size) {
                    val u = ((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128
                    val v = ((112 * r - 94 * g - 18 * b + 128) shr 8) + 128
                    yuv[uvIdx++] = u.coerceIn(0, 255).toByte()
                    yuv[uvIdx++] = v.coerceIn(0, 255).toByte()
                }
            }
        }
        return yuv
    }
}
