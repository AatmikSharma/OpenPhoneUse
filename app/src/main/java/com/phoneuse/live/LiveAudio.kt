package com.phoneuse.live

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.sqrt

/**
 * Full-duplex low-latency voice engine for HOPE Live:
 * - Configures AudioManager MODE_IN_COMMUNICATION + speakerphone routing so hardware AEC works cleanly on tablets.
 * - Attaches hardware AcousticEchoCanceler, NoiseSuppressor, and AutomaticGainControl to the capture session.
 * - Shares the capture audioSessionId with AudioTrack (USAGE_VOICE_COMMUNICATION + PERFORMANCE_MODE_LOW_LATENCY).
 * - Runs a lightweight 20ms-frame adaptive RMS voice activity detector (VAD) for local barge-in (<120ms):
 *   speaking while HOPE is talking flushes playback immediately without waiting for a server round-trip.
 */
internal class LiveAudio(private val context: Context? = null) {
    private val output = Channel<ByteArray>(capacity = 256, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private val sessionId = AtomicInteger(AudioManager.AUDIO_SESSION_ID_GENERATE)

    @Volatile private var generation = 0
    @Volatile private var lastPlaybackWriteAt = 0L
    @Volatile private var lastBargeInAt = 0L
    @Volatile var inputLevel: Float = 0f
        private set
    @Volatile var isSpeaking: Boolean = false
        private set

    fun enqueue(pcm: ByteArray) {
        output.trySend(pcm)
    }

    fun interrupt() {
        while (output.tryReceive().isSuccess) { /* discard queued speech */ }
        generation++
        isSpeaking = false
    }

    /** Enters full-duplex voice communication mode for the duration of [block], restoring previous audio state on exit. */
    suspend fun <T> withVoiceMode(block: suspend () -> T): T {
        val am = context?.getSystemService(AudioManager::class.java) ?: return block()
        val prevMode = runCatching { am.mode }.getOrDefault(AudioManager.MODE_NORMAL)
        @Suppress("DEPRECATION")
        val prevSpeaker = runCatching { am.isSpeakerphoneOn }.getOrDefault(false)
        runCatching {
            am.mode = AudioManager.MODE_IN_COMMUNICATION
            @Suppress("DEPRECATION")
            if (!am.isBluetoothScoOn && !am.isWiredHeadsetOn) {
                am.isSpeakerphoneOn = true
            }
        }
        return try {
            block()
        } finally {
            runCatching {
                @Suppress("DEPRECATION")
                am.isSpeakerphoneOn = prevSpeaker
                am.mode = prevMode
            }
        }
    }

    @SuppressLint("MissingPermission") // Checked by the microphone foreground service.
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

            // 20ms PCM16 frames @ 16kHz = 320 samples = 640 bytes -> crisp streaming & <120ms barge-in
            val chunk = ByteArray(640)
            var noiseFloor = 220.0
            var hotFrames = 0

            while (isActive) {
                val n = recorder.read(chunk, 0, chunk.size, AudioRecord.READ_NON_BLOCKING)
                check(n >= 0)
                if (n > 0) {
                    val rms = computeRms(chunk, n)
                    // Smoothly normalize level (0..1) for the Liquid Glass Live Orb
                    val norm = ((rms - 120.0) / 3600.0).coerceIn(0.0, 1.0).toFloat()
                    inputLevel = if (norm > inputLevel) norm else inputLevel * 0.78f + norm * 0.22f

                    val now = SystemClock.uptimeMillis()
                    val assistantTalking = isSpeaking || (now - lastPlaybackWriteAt) < 280L
                    if (!assistantTalking) {
                        // Track ambient room noise slowly when HOPE is quiet
                        noiseFloor = (noiseFloor * 0.96 + rms * 0.04).coerceIn(140.0, 1200.0)
                        hotFrames = 0
                    } else {
                        // Local VAD barge-in: 3 consecutive 20ms frames (~60ms) above adaptive threshold
                        val threshold = maxOf(1050.0, noiseFloor * 3.1)
                        if (rms > threshold) {
                            hotFrames++
                            if (hotFrames >= 3 && (now - lastBargeInAt) > 350L) {
                                lastBargeInAt = now
                                hotFrames = 0
                                interrupt()
                                onBargeIn()
                            }
                        } else {
                            hotFrames = (hotFrames - 1).coerceAtLeast(0)
                        }
                    }

                    if (VoiceAuthEngine.shouldAllowChunk(chunk, n, rms)) {
                        send(chunk.copyOf(n))
                    } else {
                        // Gate non-Boss speech cleanly so HOPE responds only to Boss's enrolled voice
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
        // Give recorder a brief moment to publish its audioSessionId so hardware AEC binds cleanly.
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
                while (isActive && offset < pcm.size && playing == generation) {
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
