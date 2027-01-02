package com.phoneuse.ui.glass

import android.content.Context
import android.graphics.BitmapFactory
import android.speech.tts.TextToSpeech
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.phoneuse.agent.HopePersonalityEngine
import com.phoneuse.agent.HopeWebIntelTurboEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/**
 * HOPE v24 Live-Only Search Deck State & Background Asset Engine.
 *
 * Implements the zero-wait JARVIS spatial canvas flow:
 *  1. Opens spatial windows immediately (<50ms) on pitch-black canvas.
 *  2. Speaks immediately while web intelligence & real photos load asynchronously on Dispatchers.IO.
 *  3. Streams decoded ImageBitmaps into an LRU cache so photos fade smoothly into panels with zero freeze.
 */
object HopeSearchDeckEngine {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _dossier = MutableStateFlow<HopeWebIntelTurboEngine.RichSearchDossier?>(null)
    val dossier: StateFlow<HopeWebIntelTurboEngine.RichSearchDossier?> = _dossier.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _narrationLine = MutableStateFlow("Speak or ask anything — panels will bloom live.")
    val narrationLine: StateFlow<String> = _narrationLine.asStateFlow()

    private val _bitmaps = MutableStateFlow<Map<String, ImageBitmap>>(emptyMap())
    val bitmaps: StateFlow<Map<String, ImageBitmap>> = _bitmaps.asStateFlow()

    private val _selectedImageIdx = MutableStateFlow(0)
    val selectedImageIdx: StateFlow<Int> = _selectedImageIdx.asStateFlow()

    private val _searchDeckVisible = MutableStateFlow(false)
    val searchDeckVisible: StateFlow<Boolean> = _searchDeckVisible.asStateFlow()

    @Volatile private var activeSearchJob: Job? = null
    @Volatile private var tts: TextToSpeech? = null
    @Volatile private var ttsReady: Boolean = false
    @Volatile private var pendingSpeech: String? = null

    private val bitmapLock = Any()
    private val bitmapCache = object : LinkedHashMap<String, ImageBitmap>(24, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?): Boolean =
            size > 20
    }

    fun setSearchDeckVisible(visible: Boolean) {
        _searchDeckVisible.value = visible
    }

    fun selectImage(index: Int) {
        _selectedImageIdx.value = index.coerceAtLeast(0)
    }

    fun clearDeck() {
        activeSearchJob?.cancel()
        _dossier.value = null
        _loading.value = false
        _selectedImageIdx.value = 0
        _narrationLine.value = "Speak or ask anything — panels will bloom live."
        stopNarration()
    }

    fun ensureTts(context: Context) {
        if (tts != null) return
        runCatching {
            val appCtx = context.applicationContext
            tts = TextToSpeech(appCtx) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    runCatching { tts?.language = Locale.US }.getOrNull()
                    runCatching { tts?.setSpeechRate(1.12f) }.getOrNull()
                    ttsReady = true
                    val queued = pendingSpeech
                    pendingSpeech = null
                    if (!queued.isNullOrBlank()) {
                        speakImmediate(queued, flush = true)
                    }
                }
            }
        }.getOrNull()
    }

    fun speakImmediate(text: String, flush: Boolean = true) {
        val clean = text.trim()
        if (clean.isBlank()) return
        _narrationLine.value = clean
        val engine = tts
        if (engine == null || !ttsReady) {
            pendingSpeech = clean
            return
        }
        runCatching {
            val mode = if (flush) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            engine.speak(clean, mode, null, "hope_deck_${System.currentTimeMillis()}")
        }.getOrNull()
    }

    fun stopNarration() {
        pendingSpeech = null
        runCatching { tts?.stop() }.getOrNull()
    }

    /**
     * Triggers an immediate zero-wait Live Search Deck spatial briefing.
     * - Reacts emotionally to Boss's phrasing.
     * - Opens windows instantly & begins narrating before images finish loading.
     * - Streams real web images asynchronously into [_bitmaps].
     */
    fun triggerLiveSearch(
        context: Context?,
        query: String,
        speakLocally: Boolean = true,
    ) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return

        HopePersonalityEngine.reactToUserMessage(trimmed)
        if (context != null && speakLocally) ensureTts(context)

        activeSearchJob?.cancel()
        _selectedImageIdx.value = 0
        _loading.value = true

        // 1. Instant starter dossier (<2ms) so panels pop open immediately with ZERO waiting
        val starter = HopeWebIntelTurboEngine.buildInstantStarter(trimmed)
        _dossier.value = starter
        val opener = if (starter.isComplete) {
            starter.summary
        } else {
            "Pulling up ${starter.title} right now — watch the panels while I break it down for you."
        }
        if (speakLocally) speakImmediate(opener, flush = true) else _narrationLine.value = opener

        if (starter.isComplete) {
            _loading.value = false
            return
        }

        // 2. Stream live 5-source web intel + background photos
        activeSearchJob = scope.launch {
            var narratedBody = false
            val finalDossier = HopeWebIntelTurboEngine.searchDossier(trimmed) { partial ->
                _dossier.value = partial
                // Start narrating the real summary the moment the first text source returns!
                if (!narratedBody && partial.summary.length > 45 && !partial.summary.startsWith("Pulling live intelligence")) {
                    narratedBody = true
                    val script = partial.spokenScript()
                    if (speakLocally) speakImmediate(script, flush = true) else _narrationLine.value = script
                }
                // Kick off non-blocking background downloads for every discovered image URL
                prefetchImagesAsync(partial.images.map { it.imageUrl })
            }

            _dossier.value = finalDossier
            _loading.value = false
            if (!narratedBody) {
                val script = finalDossier.spokenScript()
                if (speakLocally) speakImmediate(script, flush = true) else _narrationLine.value = script
            }
            prefetchImagesAsync(finalDossier.images.map { it.imageUrl })
        }
    }

    private fun prefetchImagesAsync(urls: List<String>) {
        urls.distinct().take(6).forEach { url ->
            val alreadyLoaded = synchronized(bitmapLock) { bitmapCache.containsKey(url) }
            if (alreadyLoaded) return@forEach
            scope.launch {
                val bmp = downloadScaledBitmap(url) ?: return@launch
                val snapshot = synchronized(bitmapLock) {
                    bitmapCache[url] = bmp
                    HashMap(bitmapCache)
                }
                _bitmaps.value = snapshot
            }
        }
    }

    private fun downloadScaledBitmap(urlStr: String): ImageBitmap? = runCatching {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 2800
            readTimeout = 4000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "HOPE-AI-Tablet/24.0")
        }
        try {
            if (conn.responseCode !in 200..299) return null
            val bytes = conn.inputStream.use { it.readBytes() }
            if (bytes.isEmpty() || bytes.size > 6_000_000) return null

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (bounds.outWidth / sample > 960 || bounds.outHeight / sample > 960) {
                sample *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts) ?: return null
            decoded.asImageBitmap()
        } finally {
            conn.disconnect()
        }
    }.getOrNull()
}
