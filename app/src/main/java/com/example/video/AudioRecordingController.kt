package com.example.video

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioRecordingConfiguration
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.log10
import kotlin.math.sqrt

enum class VideoAudioSource(val label: String, val mediaRecorderSource: Int) {
    CAMCORDER("Camcorder", MediaRecorder.AudioSource.CAMCORDER),
    MIC("Default Mic", MediaRecorder.AudioSource.MIC),
    VOICE("Voice Focus", MediaRecorder.AudioSource.VOICE_RECOGNITION),
    UNPROCESSED("Raw Mic", MediaRecorder.AudioSource.UNPROCESSED)
}

data class AudioMeterState(
    val isMuted: Boolean = false,
    val selectedSource: VideoAudioSource = VideoAudioSource.CAMCORDER,
    val levelDb: Float = -60f,         // -60 dB (silent) .. 0 dB (peak)
    val normalizedLevel: Float = 0f,   // 0.0 .. 1.0 for UI meter bars
    val isClipping: Boolean = false,
    val sampleRateHz: Int = 48000,
    val isStereo: Boolean = false,
    val bitRateBps: Int = 192_000,
    val interruptedWarning: String? = null
)

/**
 * Manages microphone selection, AAC audio parameters, live dB audio metering,
 * mute toggle, and graceful microphone interruption recovery.
 * Never activates or requires RECORD_AUDIO unless recording/monitoring with sound enabled.
 */
class AudioRecordingController(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(AudioMeterState())
    val state: StateFlow<AudioMeterState> = _state.asStateFlow()

    private var previewMonitorJob: Job? = null
    private var recorderMeterJob: Job? = null
    private var recordingCallback: AudioManager.AudioRecordingCallback? = null

    fun configureHardwareAudio(sampleRateHz: Int, supportsStereo: Boolean) {
        val channels = if (supportsStereo) 2 else 1
        _state.update {
            it.copy(
                sampleRateHz = sampleRateHz,
                isStereo = supportsStereo,
                bitRateBps = if (channels == 2) 256_000 else 192_000
            )
        }
    }

    fun setMuted(muted: Boolean) {
        _state.update {
            it.copy(
                isMuted = muted,
                levelDb = if (muted) -60f else it.levelDb,
                normalizedLevel = if (muted) 0f else it.normalizedLevel,
                isClipping = if (muted) false else it.isClipping
            )
        }
        if (muted) {
            stopPreviewMonitoring()
        }
    }

    fun toggleMute() = setMuted(!_state.value.isMuted)

    fun selectSource(source: VideoAudioSource) {
        _state.update { it.copy(selectedSource = source) }
    }

    fun cycleSource() {
        val entries = VideoAudioSource.entries
        val next = entries[(entries.indexOf(_state.value.selectedSource) + 1) % entries.size]
        selectSource(next)
    }

    fun hasAudioPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    /**
     * Lightweight pre-recording audio meter using AudioRecord.
     * Stopped automatically before MediaRecorder acquires the microphone to avoid mic contention.
     */
    @SuppressLint("MissingPermission")
    fun startPreviewMonitoring() {
        if (_state.value.isMuted || !hasAudioPermission()) {
            stopPreviewMonitoring()
            return
        }
        if (previewMonitorJob?.isActive == true || recorderMeterJob?.isActive == true) return

        registerInterruptionCallback()
        previewMonitorJob = scope.launch {
            val sampleRate = _state.value.sampleRateHz.coerceIn(16000, 48000)
            val channelConfig = AudioFormat.CHANNEL_IN_MONO
            val minBuf = AudioRecord.getMinBufferSize(
                sampleRate,
                channelConfig,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuf <= 0) return@launch

            val buffer = ShortArray((minBuf / 2).coerceAtLeast(512))
            val recorder = runCatching {
                AudioRecord(
                    _state.value.selectedSource.mediaRecorderSource,
                    sampleRate,
                    channelConfig,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf * 2
                )
            }.getOrNull() ?: return@launch

            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                runCatching { recorder.release() }
                return@launch
            }

            try {
                recorder.startRecording()
                while (isActive && !_state.value.isMuted) {
                    val read = recorder.read(buffer, 0, buffer.size)
                    if (read > 0) {
                        var sumSq = 0.0
                        for (i in 0 until read) {
                            val v = buffer[i].toDouble()
                            sumSq += v * v
                        }
                        val rms = sqrt(sumSq / read.toDouble())
                        updateMeterFromAmplitude(rms)
                    } else if (read < 0) {
                        _state.update { it.copy(interruptedWarning = "Microphone temporarily interrupted — recovering") }
                        delay(400L)
                    }
                    delay(70L)
                }
            } catch (_: Throwable) {
                _state.update { it.copy(interruptedWarning = "Audio monitor paused") }
            } finally {
                runCatching { recorder.stop() }
                runCatching { recorder.release() }
            }
        }
    }

    fun stopPreviewMonitoring() {
        previewMonitorJob?.cancel()
        previewMonitorJob = null
    }

    /**
     * During active MediaRecorder capture, polls MediaRecorder.maxAmplitude on a background loop
     * so the live dB meter remains responsive without opening a second AudioRecord session.
     */
    fun attachLiveRecorderMeter(recorderProvider: () -> MediaRecorder?) {
        stopPreviewMonitoring()
        recorderMeterJob?.cancel()
        if (_state.value.isMuted) return

        registerInterruptionCallback()
        recorderMeterJob = scope.launch {
            while (isActive && !_state.value.isMuted) {
                val amp = runCatching { recorderProvider()?.maxAmplitude ?: 0 }.getOrDefault(0)
                updateMeterFromAmplitude(amp.toDouble())
                delay(85L)
            }
        }
    }

    fun detachLiveRecorderMeter() {
        recorderMeterJob?.cancel()
        recorderMeterJob = null
        _state.update { it.copy(levelDb = -60f, normalizedLevel = 0f, isClipping = false) }
    }

    fun release() {
        stopPreviewMonitoring()
        detachLiveRecorderMeter()
        unregisterInterruptionCallback()
    }

    private fun updateMeterFromAmplitude(amplitude: Double) {
        val db = if (amplitude > 1.0) {
            (20.0 * log10(amplitude / 32767.0)).toFloat().coerceIn(-60f, 0f)
        } else {
            -60f
        }
        val norm = ((db + 60f) / 60f).coerceIn(0f, 1f)
        _state.update {
            it.copy(
                levelDb = db,
                normalizedLevel = norm,
                isClipping = db >= -2.0f,
                interruptedWarning = null
            )
        }
    }

    private fun registerInterruptionCallback() {
        if (recordingCallback != null) return
        val am = runCatching { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }.getOrNull() ?: return
        val cb = object : AudioManager.AudioRecordingCallback() {
            override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>?) {
                val silenced = configs?.any {
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                        it.isClientSilenced
                    } else false
                } == true
                if (silenced) {
                    _state.update { it.copy(interruptedWarning = "Mic silenced by another app — video continues") }
                } else {
                    _state.update { it.copy(interruptedWarning = null) }
                }
            }
        }
        recordingCallback = cb
        runCatching { am.registerAudioRecordingCallback(cb, null) }
    }

    private fun unregisterInterruptionCallback() {
        val cb = recordingCallback ?: return
        recordingCallback = null
        val am = runCatching { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }.getOrNull()
        runCatching { am?.unregisterAudioRecordingCallback(cb) }
    }
}
