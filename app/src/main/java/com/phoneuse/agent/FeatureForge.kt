package com.phoneuse.agent

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.Locale

/**
 * HOPE Self-Modification & Feature Forge Engine:
 * 1. Live UI Customization: HOPE can alter corner style, HUD callsign, orb scale/speed,
 *    micro-grid visibility, latency/telemetry graph visibility, and glass contrast live in 0ms.
 * 2. Dynamic Feature Creation: Boss can ask HOPE to build any custom mini-feature or macro
 *    ("make a CLAT Study button", "create a Chill Music button", "build a Quick News button")
 *    and HOPE creates, persists, and mounts it immediately as a working Liquid Glass tile on the HUD!
 */
object FeatureForge {
    private const val STORE_FILE = "feature_forge.tsv"
    private const val MAX_FEATURES = 24

    data class DynamicUiConfig(
        val callsign: String = "HOPE // CORE",
        val cornerRadiusDp: Int = 22,       // 10 (sharp cyber) .. 30 (smooth pill)
        val orbScale: Float = 1.0f,         // 0.75f .. 1.25f
        val orbSpeedMult: Float = 1.0f,     // 0.5f .. 2.0f
        val showGrid: Boolean = true,
        val showGraphs: Boolean = true,
        val showMoodCard: Boolean = true,
        val glassOpacityBoost: Float = 1.0f, // 0.8f .. 1.2f
    )

    data class CustomFeature(
        val id: String,
        val name: String,
        val subtitle: String,
        val actionType: String, // "BRIEFING", "FOCUS", "WEB_SEARCH", "PLAY_MUSIC", "OPEN_APP", "OPEN_URI", "WORKFLOW", "DEVICE_CONTROL", "MATH", "NOTE"
        val payload: String,
        val runs: Int = 0,
    )

    private val lock = Any()
    private var storageDir: File? = null

    private val _uiConfig = MutableStateFlow(DynamicUiConfig())
    val uiConfig: StateFlow<DynamicUiConfig> = _uiConfig.asStateFlow()

    private val _features = MutableStateFlow<List<CustomFeature>>(emptyList())
    val features: StateFlow<List<CustomFeature>> = _features.asStateFlow()

    fun init(dir: File) {
        synchronized(lock) {
            storageDir = dir
            runCatching { dir.mkdirs() }
            loadLocked()
            seedDefaultSmartFeaturesIfEmptyLocked()
        }
    }

    /** Live UI self-modification callable by HOPE in Live Mode, Chat, or HUD Forge Dialog! */
    fun updateUiSetting(key: String, rawValue: String): String {
        val k = key.trim().lowercase(Locale.US)
        val v = rawValue.trim()
        synchronized(lock) {
            val cur = _uiConfig.value
            val updated = when (k) {
                "callsign", "title", "header" -> cur.copy(callsign = clean(v).take(26).ifBlank { cur.callsign })
                "corners", "corner_radius", "shape" -> {
                    val dp = when (v.lowercase(Locale.US)) {
                        "sharp", "cyber", "square" -> 10
                        "sleek", "medium" -> 18
                        "round", "pill", "soft" -> 28
                        else -> v.toIntOrNull()?.coerceIn(8, 30) ?: cur.cornerRadiusDp
                    }
                    cur.copy(cornerRadiusDp = dp)
                }
                "orb_scale", "orb_size" -> cur.copy(orbScale = (v.toFloatOrNull() ?: cur.orbScale).coerceIn(0.75f, 1.25f))
                "orb_speed" -> cur.copy(orbSpeedMult = (v.toFloatOrNull() ?: cur.orbSpeedMult).coerceIn(0.5f, 2.0f))
                "grid", "show_grid" -> cur.copy(showGrid = parseBool(v, cur.showGrid))
                "graphs", "show_graphs" -> cur.copy(showGraphs = parseBool(v, cur.showGraphs))
                "mood", "show_mood" -> cur.copy(showMoodCard = parseBool(v, cur.showMoodCard))
                "glass", "glass_opacity" -> cur.copy(glassOpacityBoost = (v.toFloatOrNull() ?: cur.glassOpacityBoost).coerceIn(0.8f, 1.2f))
                "reset" -> DynamicUiConfig()
                else -> return "Unknown UI setting '$key'. Valid keys: callsign, corners (sharp/sleek/round/8..30), orb_scale, orb_speed, grid (on/off), graphs (on/off), mood (on/off), reset."
            }
            _uiConfig.value = updated
            saveLocked()
            return "UI updated live: $k = $v"
        }
    }

    /** Builds a brand-new working custom feature tile on Boss's HOPE CORE HUD! */
    fun createFeature(
        name: String,
        subtitle: String,
        actionType: String,
        payload: String,
    ): CustomFeature? {
        val cName = clean(name).take(28)
        if (cName.length < 2) return null
        val cSub = clean(subtitle).take(44).ifBlank { actionType.lowercase(Locale.US).replace('_', ' ') }
        val cType = normalizeActionType(actionType)
        val cPayload = clean(payload).take(240)
        val id = cName.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "feat_${System.currentTimeMillis()}" }

        synchronized(lock) {
            val list = _features.value.toMutableList()
            val existingIdx = list.indexOfFirst { it.id == id || it.name.equals(cName, ignoreCase = true) }
            val prevRuns = if (existingIdx >= 0) list.removeAt(existingIdx).runs else 0
            val feat = CustomFeature(id, cName, cSub, cType, cPayload, prevRuns)
            list.add(0, feat)
            if (list.size > MAX_FEATURES) list.subList(MAX_FEATURES, list.size).clear()
            _features.value = list.toList()
            saveLocked()
            return feat
        }
    }

    fun deleteFeature(nameOrId: String): Boolean {
        val q = clean(nameOrId)
        synchronized(lock) {
            val list = _features.value.toMutableList()
            val removed = list.removeAll { it.id.equals(q, ignoreCase = true) || it.name.equals(q, ignoreCase = true) }
            if (removed) {
                _features.value = list.toList()
                saveLocked()
            }
            return removed
        }
    }

    fun findFeature(query: String): CustomFeature? {
        val q = clean(query).lowercase(Locale.US)
        if (q.isBlank()) return null
        val list = _features.value
        return list.firstOrNull { it.name.equals(q, ignoreCase = true) || it.id.equals(q, ignoreCase = true) }
            ?: list.firstOrNull { it.name.lowercase(Locale.US).contains(q) || q.contains(it.name.lowercase(Locale.US)) }
    }

    fun markRun(id: String) {
        synchronized(lock) {
            _features.value = _features.value.map { if (it.id == id) it.copy(runs = it.runs + 1) else it }
            saveLocked()
        }
    }

    fun listFeaturesText(): String {
        val list = _features.value
        if (list.isEmpty()) return "No custom forged features yet."
        return list.joinToString("\n") { "- ${it.name} [${it.actionType}: ${it.payload}] (${it.runs}x)" }
    }

    private fun normalizeActionType(raw: String): String = when (raw.trim().uppercase(Locale.US)) {
        "BRIEFING", "MORNING_BRIEFING" -> "BRIEFING"
        "FOCUS", "STUDY", "FOCUS_MODE" -> "FOCUS"
        "WEB_SEARCH", "SEARCH", "WEB", "NEWS", "WEATHER" -> "WEB_SEARCH"
        "PLAY_MUSIC", "MUSIC", "SONG" -> "PLAY_MUSIC"
        "OPEN_APP", "APP" -> "OPEN_APP"
        "OPEN_URI", "URI", "URL", "LINK", "SETTINGS" -> "OPEN_URI"
        "WORKFLOW", "RUN_WORKFLOW", "MACRO" -> "WORKFLOW"
        "DEVICE_CONTROL", "CONTROL", "HARDWARE" -> "DEVICE_CONTROL"
        "MATH", "CALCULATE" -> "MATH"
        else -> "WEB_SEARCH"
    }

    private fun seedDefaultSmartFeaturesIfEmptyLocked() {
        if (_features.value.isNotEmpty()) return
        _features.value = listOf(
            CustomFeature("clat_study", "CLAT Study Shield", "Vibrate + 25% vol + focus", "FOCUS", "25"),
            CustomFeature("revanced_vibe", "ReVanced Play", "Direct YouTube Music ReVanced", "PLAY_MUSIC", "lo-fi hindi beats"),
            CustomFeature("kota_intel", "Kota Briefing", "Live weather & system report", "BRIEFING", "Kota Rajasthan"),
        )
        saveLocked()
    }

    private fun parseBool(v: String, fallback: Boolean): Boolean = when (v.lowercase(Locale.US)) {
        "true", "1", "on", "yes", "show", "enable" -> true
        "false", "0", "off", "no", "hide", "disable" -> false
        else -> fallback
    }

    private fun clean(s: String): String =
        s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim()

    private fun saveLocked() {
        val dir = storageDir ?: return
        val u = _uiConfig.value
        runCatching {
            File(dir, STORE_FILE).bufferedWriter().use { out ->
                out.append("UI\t${clean(u.callsign)}\t${u.cornerRadiusDp}\t${u.orbScale}\t${u.orbSpeedMult}\t${u.showGrid}\t${u.showGraphs}\t${u.showMoodCard}\t${u.glassOpacityBoost}\n")
                for (f in _features.value) {
                    out.append("FEAT\t${clean(f.id)}\t${clean(f.name)}\t${clean(f.subtitle)}\t${clean(f.actionType)}\t${clean(f.payload)}\t${f.runs}\n")
                }
            }
        }
    }

    private fun loadLocked() {
        val file = storageDir?.let { File(it, STORE_FILE) } ?: return
        if (!file.isFile) return
        val loadedFeats = ArrayList<CustomFeature>()
        runCatching {
            file.forEachLine { line ->
                val p = line.split('\t')
                when (p.firstOrNull()) {
                    "UI" -> if (p.size >= 9) {
                        _uiConfig.value = DynamicUiConfig(
                            callsign = p[1].ifBlank { "HOPE // CORE" },
                            cornerRadiusDp = p[2].toIntOrNull()?.coerceIn(8, 30) ?: 22,
                            orbScale = p[3].toFloatOrNull()?.coerceIn(0.75f, 1.25f) ?: 1.0f,
                            orbSpeedMult = p[4].toFloatOrNull()?.coerceIn(0.5f, 2.0f) ?: 1.0f,
                            showGrid = p[5].toBooleanStrictOrNull() ?: true,
                            showGraphs = p[6].toBooleanStrictOrNull() ?: true,
                            showMoodCard = p[7].toBooleanStrictOrNull() ?: true,
                            glassOpacityBoost = p[8].toFloatOrNull()?.coerceIn(0.8f, 1.2f) ?: 1.0f,
                        )
                    }
                    "FEAT" -> if (p.size >= 7) {
                        loadedFeats.add(
                            CustomFeature(
                                id = p[1],
                                name = p[2],
                                subtitle = p[3],
                                actionType = p[4],
                                payload = p[5],
                                runs = p[6].toIntOrNull() ?: 0,
                            ),
                        )
                    }
                }
            }
        }
        if (loadedFeats.isNotEmpty()) _features.value = loadedFeats
    }
}
