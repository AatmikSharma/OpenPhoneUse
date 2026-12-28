package com.phoneuse.live

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * Pure-Kotlin on-device acoustic voiceprint verification engine for HOPE.
 * Extracts a 20-dimensional normalized speaker signature (16 Mel-spaced Goertzel log-energy bands,
 * autocorrelation pitch F0, spectral centroid, zero-crossing rate, and high/low tilt) from 16kHz PCM16 audio.
 *
 * When Boss enrolls his voice and enables Voice Lock, LiveAudio verifies spoken chunks in real time
 * and gates non-Boss speech so HOPE answers only for Boss.
 */
object VoiceAuthEngine {
    private const val PROFILE_FILE = "boss_voiceprint.tsv"
    private const val SAMPLE_RATE = 16000
    private const val DIM = 20
    private const val DEFAULT_THRESHOLD = 0.84f

    // 16 Mel-spaced center frequencies (Hz) spanning human voice fundamentals & formants (130Hz .. 6200Hz)
    private val BAND_FREQS = floatArrayOf(
        130f, 195f, 270f, 360f, 470f, 600f, 760f, 950f,
        1180f, 1460f, 1800f, 2220f, 2750f, 3400f, 4300f, 5600f,
    )

    private val lock = Any()
    private var storageDir: File? = null
    private var bossTemplate: FloatArray? = null

    private val _enrolled = MutableStateFlow(false)
    val enrolled: StateFlow<Boolean> = _enrolled.asStateFlow()

    private val _lockEnabled = MutableStateFlow(false)
    val lockEnabled: StateFlow<Boolean> = _lockEnabled.asStateFlow()

    private val _enrolling = MutableStateFlow(false)
    val enrolling: StateFlow<Boolean> = _enrolling.asStateFlow()

    private val _enrollProgress = MutableStateFlow(0f)
    val enrollProgress: StateFlow<Float> = _enrollProgress.asStateFlow()

    private val _lastSimilarity = MutableStateFlow(1f)
    val lastSimilarity: StateFlow<Float> = _lastSimilarity.asStateFlow()

    private val _speakerAuthorized = MutableStateFlow(true)
    val speakerAuthorized: StateFlow<Boolean> = _speakerAuthorized.asStateFlow()

    // Rolling 120ms audio window (6 x 20ms frames = 1920 samples) for smooth real-time speaker verification
    private val rollingSamples = ShortArray(1920)
    private var rollingFill = 0
    private var smoothedSim = 1f
    private var rejectedStreak = 0

    fun init(dir: File) {
        synchronized(lock) {
            storageDir = dir
            runCatching { dir.mkdirs() }
            loadLocked()
        }
    }

    fun setLockEnabled(enabled: Boolean) {
        synchronized(lock) {
            val active = enabled && bossTemplate != null
            _lockEnabled.value = active
            if (!active) {
                _speakerAuthorized.value = true
                rejectedStreak = 0
            }
            saveLocked()
        }
    }

    fun clearEnrollment() {
        synchronized(lock) {
            bossTemplate = null
            _enrolled.value = false
            _lockEnabled.value = false
            _speakerAuthorized.value = true
            _lastSimilarity.value = 1f
            storageDir?.let { runCatching { File(it, PROFILE_FILE).delete() } }
        }
    }

    fun resetLiveWindow() {
        synchronized(lock) {
            rollingFill = 0
            smoothedSim = 1f
            rejectedStreak = 0
            _speakerAuthorized.value = true
        }
    }

    fun statusBadge(): String = when {
        _enrolling.value -> "ENROLLING ${(_enrollProgress.value * 100).toInt()}%"
        _lockEnabled.value && _enrolled.value -> "LOCKED · BOSS ONLY"
        _enrolled.value -> "ENROLLED · OFF"
        else -> "UNENROLLED"
    }

    /**
     * Records ~3.2 seconds of voiced speech directly on the tablet microphone,
     * builds Boss's normalized 20D voiceprint, saves it, and enables Voice Lock.
     */
    @SuppressLint("MissingPermission")
    suspend fun enrollFromMic(): Boolean = withContext(Dispatchers.IO) {
        if (_enrolling.value) return@withContext false
        _enrolling.value = true
        _enrollProgress.value = 0f
        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        val recorder = runCatching {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(6400, minBuf * 2),
            )
        }.getOrNull() ?: run {
            _enrolling.value = false
            return@withContext false
        }

        val sumVec = FloatArray(DIM)
        var capturedWindows = 0
        val targetWindows = 20 // ~2.4s of active voiced speech (120ms windows)
        val window = ShortArray(1920)
        val deadline = System.currentTimeMillis() + 9000L

        try {
            recorder.startRecording()
            if (recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) return@withContext false
            while (isActive && capturedWindows < targetWindows && System.currentTimeMillis() < deadline) {
                var filled = 0
                while (filled < window.size && isActive && System.currentTimeMillis() < deadline) {
                    val n = recorder.read(window, filled, window.size - filled)
                    if (n > 0) filled += n else break
                }
                if (filled < window.size) break
                val rms = rmsShort(window)
                if (rms > 360.0) {
                    val feat = extractFeatures(window)
                    for (i in 0 until DIM) sumVec[i] += feat[i]
                    capturedWindows++
                    _enrollProgress.value = (capturedWindows.toFloat() / targetWindows).coerceIn(0f, 1f)
                }
            }
            if (capturedWindows < 8) return@withContext false
            val avg = l2Normalize(sumVec)
            synchronized(lock) {
                bossTemplate = avg
                _enrolled.value = true
                _lockEnabled.value = true
                _speakerAuthorized.value = true
                _lastSimilarity.value = 1f
                saveLocked()
            }
            true
        } finally {
            runCatching { recorder.stop() }
            runCatching { recorder.release() }
            _enrolling.value = false
        }
    }

    /**
     * Real-time check called by LiveAudio on every 20ms PCM16 chunk.
     * Returns true if audio should be sent to HOPE Live (Boss's voice or lock disabled),
     * false if another speaker is talking while Boss Voice Lock is active.
     */
    fun shouldAllowChunk(pcm16: ByteArray, length: Int, rms: Double): Boolean {
        if (!_lockEnabled.value) return true
        val template = synchronized(lock) { bossTemplate } ?: return true
        // Quiet background / silence passes as normal low-level room audio (doesn't trigger AI)
        if (rms < 320.0) return _speakerAuthorized.value

        val samples = length / 2
        if (samples <= 0) return _speakerAuthorized.value

        synchronized(lock) {
            var idx = 0
            while (idx < samples) {
                val lo = pcm16[idx * 2].toInt() and 0xFF
                val hi = pcm16[idx * 2 + 1].toInt()
                val s = ((hi shl 8) or lo).toShort()
                if (rollingFill < rollingSamples.size) {
                    rollingSamples[rollingFill++] = s
                }
                if (rollingFill >= rollingSamples.size) {
                    val feat = extractFeatures(rollingSamples)
                    val sim = cosine(feat, template)
                    smoothedSim = smoothedSim * 0.55f + sim * 0.45f
                    _lastSimilarity.value = smoothedSim
                    if (smoothedSim >= DEFAULT_THRESHOLD) {
                        rejectedStreak = 0
                        _speakerAuthorized.value = true
                    } else {
                        rejectedStreak++
                        if (rejectedStreak >= 2) {
                            _speakerAuthorized.value = false
                        }
                    }
                    // 50% hop overlap for fast ~60ms reaction
                    System.arraycopy(rollingSamples, 960, rollingSamples, 0, 960)
                    rollingFill = 960
                }
                idx++
            }
            return _speakerAuthorized.value
        }
    }

    private fun extractFeatures(samples: ShortArray): FloatArray {
        val out = FloatArray(DIM)
        val n = samples.size
        // Pre-emphasized normalized float signal
        val sig = FloatArray(n)
        var prev = 0f
        var zcr = 0
        var totalEnergy = 1e-6
        for (i in 0 until n) {
            val cur = samples[i] / 32768f
            val pe = cur - 0.95f * prev
            prev = cur
            sig[i] = pe
            totalEnergy += (pe * pe).toDouble()
            if (i > 0 && ((samples[i] >= 0 && samples[i - 1] < 0) || (samples[i] < 0 && samples[i - 1] >= 0))) {
                zcr++
            }
        }

        // 16 Mel-spaced Goertzel log-band energies (indices 0..15)
        var weightedFreqSum = 0.0
        var bandPowerSum = 1e-9
        var lowBand = 1e-6
        var highBand = 1e-6
        for (b in BAND_FREQS.indices) {
            val power = goertzelPower(sig, BAND_FREQS[b])
            out[b] = ln(1.0 + power * 120.0).toFloat()
            weightedFreqSum += BAND_FREQS[b] * power
            bandPowerSum += power
            if (b < 6) lowBand += power else if (b >= 10) highBand += power
        }

        // Index 16: Normalized fundamental pitch F0 (75Hz..380Hz via autocorrelation)
        val f0 = estimatePitchHz(samples)
        out[16] = ((f0 - 75f) / 305f).coerceIn(0f, 1f) * 2.2f

        // Index 17: Normalized spectral centroid
        val centroid = (weightedFreqSum / bandPowerSum).toFloat()
        out[17] = (centroid / 4000f).coerceIn(0f, 1.5f) * 1.8f

        // Index 18: Zero-crossing rate
        out[18] = (zcr.toFloat() / n.toFloat()) * 4.0f

        // Index 19: High-to-low spectral tilt
        out[19] = ln(1.0 + (highBand / lowBand)).toFloat().coerceIn(0f, 3f)

        return l2Normalize(out)
    }

    private fun goertzelPower(sig: FloatArray, targetHz: Float): Double {
        val omega = 2.0 * PI * targetHz / SAMPLE_RATE.toDouble()
        val coeff = 2.0 * cos(omega)
        var s0 = 0.0
        var s1 = 0.0
        var s2 = 0.0
        for (v in sig) {
            s0 = v.toDouble() + coeff * s1 - s2
            s2 = s1
            s1 = s0
        }
        val power = s1 * s1 + s2 * s2 - coeff * s1 * s2
        return (power / (sig.size.toDouble() * sig.size.toDouble())).coerceAtLeast(0.0)
    }

    private fun estimatePitchHz(samples: ShortArray): Float {
        // Lag range: 42 samples (~380Hz) to 213 samples (~75Hz) at 16kHz
        val minLag = 42
        val maxLag = 213
        val len = minOf(samples.size, 1024)
        var bestLag = 100
        var bestCorr = -1.0
        for (lag in minLag..maxLag step 2) {
            var corr = 0.0
            val limit = len - lag
            var i = 0
            while (i < limit) {
                corr += samples[i].toDouble() * samples[i + lag].toDouble()
                i += 2
            }
            if (corr > bestCorr) {
                bestCorr = corr
                bestLag = lag
            }
        }
        return SAMPLE_RATE.toFloat() / bestLag.toFloat()
    }

    private fun rmsShort(samples: ShortArray): Double {
        var sum = 0.0
        for (s in samples) sum += s.toDouble() * s.toDouble()
        return sqrt(sum / samples.size)
    }

    private fun l2Normalize(v: FloatArray): FloatArray {
        var sumSq = 0.0
        for (x in v) sumSq += x.toDouble() * x.toDouble()
        val norm = sqrt(sumSq).coerceAtLeast(1e-9).toFloat()
        return FloatArray(v.size) { v[it] / norm }
    }

    private fun cosine(a: FloatArray, b: FloatArray): Float {
        var dot = 0.0
        for (i in a.indices) dot += a[i].toDouble() * b[i].toDouble()
        return dot.toFloat().coerceIn(-1f, 1f)
    }

    private fun saveLocked() {
        val dir = storageDir ?: return
        runCatching {
            val file = File(dir, PROFILE_FILE)
            val t = bossTemplate
            if (t == null) {
                file.delete()
                return
            }
            file.bufferedWriter().use { out ->
                out.append("LOCK\t").append(_lockEnabled.value.toString()).append('\n')
                out.append("VEC\t").append(t.joinToString(",")).append('\n')
            }
        }
    }

    private fun loadLocked() {
        bossTemplate = null
        _enrolled.value = false
        _lockEnabled.value = false
        val file = storageDir?.let { File(it, PROFILE_FILE) } ?: return
        if (!file.isFile) return
        var wantLock = false
        runCatching {
            file.forEachLine { line ->
                val p = line.split('\t')
                when (p.firstOrNull()) {
                    "LOCK" -> if (p.size >= 2) wantLock = p[1].toBoolean()
                    "VEC" -> if (p.size >= 2) {
                        val nums = p[1].split(',').mapNotNull { it.toFloatOrNull() }
                        if (nums.size == DIM) bossTemplate = l2Normalize(nums.toFloatArray())
                    }
                }
            }
        }
        if (bossTemplate != null) {
            _enrolled.value = true
            _lockEnabled.value = wantLock
        }
    }
}
