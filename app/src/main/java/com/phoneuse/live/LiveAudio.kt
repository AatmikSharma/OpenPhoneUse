package com.phoneuse.live

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import androidx.annotation.RequiresApi
import android.os.SystemClock
import com.phoneuse.agent.StepProfiler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.sqrt

/**
 * F5 Full-duplex voice engine for HOPE Live:
 * - Requests proper AudioFocus (USAGE_VOICE_COMMUNICATION) and pauses mic/playback cleanly during
 *   incoming phone calls or audio-focus loss, resuming automatically on focus regain.
 * - Routes Bluetooth SCO / BLE Audio / Wired headsets cleanly on Android 12+ via setCommunicationDevice,
 *   falling back to speakerphone only when no headset is attached.
 * - Hardware AcousticEchoCanceler, NoiseSuppressor, and AutomaticGainControl bound to shared audioSessionId.
 * - Local 20ms-frame adaptive RMS VAD barge-in (<120ms) + optional VoiceAuthEngine speaker lock.
 */
internal class LiveAudio(private val context: Context? = null) {
    private val output = Channel<ByteArray>(capacity = 256, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private val sessionId = AtomicInteger(AudioManager.AUDIO_SESSION_ID_GENERATE)

    @Volatile private var generation = 0
    @Volatile private var lastPlaybackWriteAt = 0L
    @Volatile private var lastBargeInAt = 0L
    @Volatile var pausedByFocusLoss: Boolean = false
        private set
    @Volatile var activeRouteLabel: String = "SPEAKER"
        private set
    @Volatile var inputLevel: Float = 0f
        private set
    @Volatile var isSpeaking: Boolean = false
        private set

    fun enqueue(pcm: ByteArray) {
        if (!pausedByFocusLoss) output.trySend(pcm)
    }

    fun interrupt() {
        while (output.tryReceive().isSuccess) { /* discard queued speech */ }
        generation++
        isSpeaking = false
    }

    /** Enters full-duplex voice communication mode with AudioFocus & Bluetooth routing, restoring cleanly on exit. */
    suspend fun <T> withVoiceMode(block: suspend () -> T): T {
        val am = context?.getSystemService(AudioManager::class.java) ?: return block()
        val prevMode = runCatching { am.mode }.getOrDefault(AudioManager.MODE_NORMAL)
        @Suppress("DEPRECATION")
        val prevSpeaker = runCatching { am.isSpeakerphoneOn }.getOrDefault(false)

        val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
            when (change) {
                AudioManager.AUDIOFOCUS_LOSS,
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                    pausedByFocusLoss = true
                    interrupt()
                }
                AudioManager.AUDIOFOCUS_GAIN -> {
                    pausedByFocusLoss = false
                }
            }
        }

        val focusReq = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            .setOnAudioFocusChangeListener(focusListener)
            .build()

        runCatching {
            am.requestAudioFocus(focusReq)
            am.mode = AudioManager.MODE_IN_COMMUNICATION
            routeCommunicationAudio(am)
        }

        return try {
            block()
        } finally {
            pausedByFocusLoss = false
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    am.clearCommunicationDevice()
                } else {
                    @Suppress("DEPRECATION")
                    am.isSpeakerphoneOn = prevSpeaker
                }
                am.mode = prevMode
                am.abandonAudioFocusRequest(focusReq)
            }
        }
    }

    private fun routeCommunicationAudio(am: AudioManager) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && routeCommunicationAudioApi31(am)) {
            return
        }
        @Suppress("DEPRECATION")
        if (am.isBluetoothScoOn) {
            activeRouteLabel = "BLUETOOTH"
        } else if (am.isWiredHeadsetOn) {
            activeRouteLabel = "HEADSET"
        } else {
            @Suppress("DEPRECATION")
            am.isSpeakerphoneOn = true
            activeRouteLabel = "SPEAKER"
        }
    }


    @RequiresApi(Build.VERSION_CODES.S)
    private fun routeCommunicationAudioApi31(am: AudioManager): Boolean {
        val devices = am.availableCommunicationDevices
        val preferred = devices.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
        } ?: devices.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_USB_HEADSET
        } ?: devices.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
        }
        if (preferred != null && am.setCommunicationDevice(preferred)) {
            activeRouteLabel = when (preferred.type) {
                AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "BLUETOOTH"
                AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET -> "HEADSET"
                else -> "SPEAKER"
            }
            return true
        }
        return false
    }

    @SuppressLint("MissingPermission")
    suspend fun record(
        onBargeIn: () -> Unit = {},
        send: (ByteArray) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val sampleRate = 16000
        val input = AudioFormat.CHANNEL_IN_MONO
        val encoding = AudioFormat.ENCODING_PCM_16BIT
        val minBuf = AudioRecord.getMinBufferSize(sampleRate, input, encoding)
        val recorder = AudioRecord(
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            sampleRate,
            input,
            encoding,
            maxOf(6400, minBuf * 2),
        )
        sessionId.set(recorder.audioSessionId)

        var echo: AcousticEchoCanceler? = null
        var noise: NoiseSuppressor? = null
        var agc: AutomaticGainControl? = null
        try {
            if (AcousticEchoCanceler.isAvailable()) {
                echo = runCatching { AcousticEchoCanceler.create(recorder.audioSessionId) }.getOrNull()
                echo?.enabled = true
            }
            if (NoiseSuppressor.isAvailable()) {
                noise = runCatching { NoiseSuppressor.create(recorder.audioSessionId) }.getOrNull()
                noise?.enabled = true
            }
            if (AutomaticGainControl.isAvailable()) {
                agc = runCatching { AutomaticGainControl.create(recorder.audioSessionId) }.getOrNull()
                agc?.enabled = true
            }

            VoiceAuthEngine.resetLiveWindow()
            recorder.startRecording()
            check(recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING)

            val chunk = ByteArray(640)
            var noiseFloor = 220.0
            var hotFrames = 0

            while (isActive) {
                if (pausedByFocusLoss) {
                    inputLevel = 0f
                    delay(40)
                    continue
                }
                val n = recorder.read(chunk, 0, chunk.size, AudioRecord.READ_NON_BLOCKING)
                check(n >= 0)
                if (n > 0) {
                    val rms = computeRms(chunk, n)
                    val norm = ((rms - 120.0) / 3600.0).coerceIn(0.0, 1.0).toFloat()
                    inputLevel = if (norm > inputLevel) norm else inputLevel * 0.78f + norm * 0.22f

                    val now = SystemClock.uptimeMillis()
                    val assistantTalking = isSpeaking || (now - lastPlaybackWriteAt) < 280L
                    if (!assistantTalking) {
                        noiseFloor = (noiseFloor * 0.96 + rms * 0.04).coerceIn(140.0, 1200.0)
                        hotFrames = 0
                    } else {
                        val threshold = maxOf(1050.0, noiseFloor * 3.1)
                        if (rms > threshold) {
                            hotFrames++
                            if (hotFrames >= 3 && (now - lastBargeInAt) > 350L) {
                                val bargeStartNs = SystemClock.elapsedRealtimeNanos()
                                lastBargeInAt = now
                                hotFrames = 0
                                interrupt()
                                onBargeIn()
                                // Include ~60ms VAD 3-frame detection window + actual flush time (real measurement)
                                val flushMs = (SystemClock.elapsedRealtimeNanos() - bargeStartNs) / 1_000_000L
                                StepProfiler.recordBargeInStop(60L + flushMs)
                            }
                        } else {
                            hotFrames = (hotFrames - 1).coerceAtLeast(0)
                        }
                    }

                    if (VoiceAuthEngine.shouldAllowChunk(chunk, n, rms)) {
                        send(chunk.copyOf(n))
                    } else {
                        send(ByteArray(n))
                    }
                } else {
                    delay(3)
                }
            }
        } finally {
            inputLevel = 0f
            agc?.release()
            noise?.release()
            echo?.release()
            recorder.release()
        }
    }

    suspend fun playback() = withContext(Dispatchers.IO) {
        val waitUntil = SystemClock.uptimeMillis() + 250L
        while (sessionId.get() == AudioManager.AUDIO_SESSION_ID_GENERATE && SystemClock.uptimeMillis() < waitUntil) {
            delay(10)
        }
        val boundSession = sessionId.get()
        val sampleRate = 24000
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        val builder = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .setBufferSizeInBytes(maxOf(4800, minBuf))
        if (boundSession != AudioManager.AUDIO_SESSION_ID_GENERATE && boundSession > 0) {
            builder.setSessionId(boundSession)
        }
        val track = builder.build()
        try {
            var playing = generation
            track.play()
            while (isActive) {
                if (pausedByFocusLoss) {
                    isSpeaking = false
                    delay(40)
                    continue
                }
                if (playing != generation) {
                    track.pause()
                    track.flush()
                    track.play()
                    playing = generation
                    isSpeaking = false
                }
                val pcm = output.tryReceive().getOrNull()
                if (pcm == null) {
                    if (isSpeaking && (SystemClock.uptimeMillis() - lastPlaybackWriteAt) > 220L) {
                        isSpeaking = false
                    }
                    delay(3)
                    continue
                }
                isSpeaking = true
                var offset = 0
                while (isActive && offset < pcm.size && playing == generation && !pausedByFocusLoss) {
                    val n = track.write(pcm, offset, pcm.size - offset, AudioTrack.WRITE_NON_BLOCKING)
                    check(n >= 0)
                    if (n > 0) {
                        offset += n
                        lastPlaybackWriteAt = SystemClock.uptimeMillis()
                    } else {
                        delay(3)
                    }
                }
            }
        } finally {
            isSpeaking = false
            track.release()
        }
    }

    private fun computeRms(pcm16: ByteArray, length: Int): Double {
        val samples = length / 2
        if (samples <= 0) return 0.0
        var sumSq = 0.0
        var i = 0
        while (i + 1 < length) {
            val lo = pcm16[i].toInt() and 0xFF
            val hi = pcm16[i + 1].toInt()
            val sample = (hi shl 8) or lo
            sumSq += sample.toDouble() * sample.toDouble()
            i += 2
        }
        return sqrt(sumSq / samples)
    }
}
