package com.phoneuse.agent

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.Calendar
import java.util.Locale

/**
 * On-device self-learning intelligence for HOPE (Boss / Aatmik Sharma).
 * Automatically learns Boss's language mix (Hindi/Hinglish/English), brevity,
 * time-of-day app habits, recurring action sequences, and explicit preferences,
 * then injects a compact high-signal profile into both Chat and Live Mode.
 */
object AdaptiveBrain {
    private const val STATE_FILE = "brain.tsv"
    private const val MAX_PREFS = 40
    private const val MAX_CHAINS = 40

    private val lock = Any()
    private var storageDir: File? = null

    @Volatile
    private var attached: Boolean = false

    private var totalCommands: Int = 0
    private var englishCount: Int = 0
    private var hinglishCount: Int = 0
    private var hindiCount: Int = 0
    private var totalWords: Long = 0L

    // "bucket:appLabel" -> count (buckets: morning, afternoon, evening, night)
    private val appTimeCounts = LinkedHashMap<String, Int>()
    // "prevTool -> nextTool" -> count
    private val chainCounts = LinkedHashMap<String, Int>()
    // Explicit learned habits/preferences
    private val preferences = ArrayList<String>()

    @Volatile
    private var lastActionTag: String? = null
    @Volatile
    private var lastActionAtMs: Long = 0L

    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version.asStateFlow()

    private val HINGLISH_HINTS = setOf(
        "bhai", "bro", "yaar", "kar", "karo", "kardo", "kholo", "khol", "chalao", "chala",
        "bata", "batao", "sun", "suno", "haan", "nahi", "mat", "kya", "kaise", "abhi",
        "jaldi", "gaana", "gaane", "band", "padhai", "mera", "meri", "mere", "acha", "theek",
        "bol", "bolo", "dekh", "dekho", "likh", "likho", "bhej", "bhejo", "bhai", "arre",
    )

    fun init(dir: File) {
        synchronized(lock) {
            storageDir = dir
            runCatching { dir.mkdirs() }
            loadLocked()
            attached = true
            _version.value += 1
        }
    }

    /** Call whenever Boss sends a typed or spoken command. */
    fun recordCommand(rawText: String) {
        if (!attached) return
        val text = clean(rawText)
        if (text.length < 2) return
        val words = text.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.isEmpty()) return

        val hasDevanagari = text.any { it in '\u0900'..'\u097F' }
        val lowerWords = words.map { it.lowercase(Locale.US).trim(',', '.', '?', '!', '"', '\'') }
        val hasHinglish = lowerWords.any { it in HINGLISH_HINTS }

        synchronized(lock) {
            totalCommands++
            totalWords += words.size
            when {
                hasDevanagari -> hindiCount++
                hasHinglish -> hinglishCount++
                else -> englishCount++
            }
            // Auto-capture explicit preference hints like "remember I prefer ...", "always use ..."
            val lower = text.lowercase(Locale.US)
            if (lower.startsWith("always ") || lower.startsWith("remember ") ||
                lower.contains("i prefer ") || lower.contains("mujhe pasand") ||
                lower.contains("hamesha ")
            ) {
                addPreferenceLocked(text.take(120))
            }
            saveLocked()
            _version.value += 1
        }
    }

    /** Call whenever HOPE successfully opens an app or executes a key tool. */
    fun recordToolUse(toolName: String, detail: String? = null) {
        if (!attached) return
        val cleanTool = clean(toolName)
        if (cleanTool.isEmpty()) return
        val detailTag = detail?.let(::clean)?.take(40)?.takeIf { it.isNotEmpty() }
        val actionTag = if (detailTag != null) "$cleanTool:$detailTag" else cleanTool
        val now = System.currentTimeMillis()
        val bucket = currentTimeBucket()

        synchronized(lock) {
            if (cleanTool == "open_app" || cleanTool == "play_music") {
                val appKey = "$bucket:${detailTag ?: OwnerProfile.MUSIC_APP_NAME}"
                appTimeCounts[appKey] = (appTimeCounts[appKey] ?: 0) + 1
            }
            val prev = lastActionTag
            if (prev != null && prev != actionTag && (now - lastActionAtMs) in 1..120_000L) {
                val chain = "$prev -> $actionTag"
                chainCounts[chain] = (chainCounts[chain] ?: 0) + 1
                if (chainCounts.size > MAX_CHAINS) {
                    val weakest = chainCounts.minByOrNull { it.value }?.key
                    if (weakest != null) chainCounts.remove(weakest)
                }
            }
            lastActionTag = actionTag
            lastActionAtMs = now
            saveLocked()
            _version.value += 1
        }
    }

    /** Explicitly stores a learned habit or preference about Boss. */
    fun learnPreference(note: String): Boolean {
        val cleaned = clean(note).take(140)
        if (cleaned.length < 3) return false
        synchronized(lock) {
            addPreferenceLocked(cleaned)
            saveLocked()
            _version.value += 1
        }
        return true
    }

    fun reset() {
        synchronized(lock) {
            totalCommands = 0
            englishCount = 0
            hinglishCount = 0
            hindiCount = 0
            totalWords = 0L
            appTimeCounts.clear()
            chainCounts.clear()
            preferences.clear()
            lastActionTag = null
            lastActionAtMs = 0L
            storageDir?.let { runCatching { File(it, STATE_FILE).delete() } }
            _version.value += 1
        }
    }

    fun badgeText(): String = synchronized(lock) {
        "$totalCommands cmds · ${preferences.size} habits"
    }

    /** Compact prompt section injected into Chat & Live Mode so HOPE continuously adapts to Boss. */
    fun promptBlock(): String = synchronized(lock) {
        if (totalCommands == 0 && appTimeCounts.isEmpty() && preferences.isEmpty()) return ""
        val sb = StringBuilder()
        sb.appendLine("Adaptive Intelligence (Auto-learned from Boss):")

        val langPref = when {
            hinglishCount >= englishCount && hinglishCount >= hindiCount && hinglishCount > 0 ->
                "Hinglish-heavy (blend casual Hindi + crisp English naturally)"
            hindiCount > englishCount && hindiCount > hinglishCount ->
                "Hindi-first with natural English tech terms"
            hinglishCount > 0 || hindiCount > 0 ->
                "English-primary with natural Hinglish switch"
            else -> "Direct crisp English"
        }
        val avgWords = if (totalCommands > 0) (totalWords / totalCommands).toInt() else 0
        val pacing = if (avgWords in 1..8) "ultra-concise rapid commands (reply fast, skip fluff)"
        else "conversational & detailed when exploring"
        sb.appendLine("- Learned style ($totalCommands interactions): $langPref; command pacing is $pacing.")

        val bucket = currentTimeBucket()
        val topNow = appTimeCounts.entries
            .filter { it.key.startsWith("$bucket:") }
            .sortedByDescending { it.value }
            .take(4)
            .map { "${it.key.substringAfter(':')} (${it.value}x)" }
        if (topNow.isNotEmpty()) {
            sb.appendLine("- Usual $bucket apps: ${topNow.joinToString(", ")}.")
        }

        val topChains = chainCounts.entries
            .filter { it.value >= 2 }
            .sortedByDescending { it.value }
            .take(4)
            .map { "${it.key} (${it.value}x)" }
        if (topChains.isNotEmpty()) {
            sb.appendLine("- Frequent action sequences: ${topChains.joinToString("; ")}.")
        }

        if (preferences.isNotEmpty()) {
            sb.appendLine("- Saved Boss preferences:")
            preferences.takeLast(8).forEach { sb.appendLine("  * $it") }
        }
        sb.toString().trimEnd()
    }

    fun summaryReport(): String = synchronized(lock) {
        val sb = StringBuilder()
        sb.appendLine("=== HOPE Adaptive Brain ===")
        sb.appendLine("Commands learned: $totalCommands")
        sb.appendLine("Language split: EN=$englishCount | Hinglish=$hinglishCount | Hindi=$hindiCount")
        val avg = if (totalCommands > 0) String.format(Locale.US, "%.1f", totalWords.toDouble() / totalCommands) else "0.0"
        sb.appendLine("Avg command length: $avg words")
        sb.appendLine()
        sb.appendLine("[Top Apps by Time of Day]")
        if (appTimeCounts.isEmpty()) {
            sb.appendLine("(none learned yet)")
        } else {
            appTimeCounts.entries.sortedByDescending { it.value }.take(10).forEach {
                sb.appendLine("  ${it.key} -> ${it.value}x")
            }
        }
        sb.appendLine()
        sb.appendLine("[Frequent Action Chains]")
        if (chainCounts.isEmpty()) {
            sb.appendLine("(none learned yet)")
        } else {
            chainCounts.entries.sortedByDescending { it.value }.take(8).forEach {
                sb.appendLine("  ${it.key} (${it.value}x)")
            }
        }
        sb.appendLine()
        sb.appendLine("[Learned Preferences (${preferences.size})]")
        if (preferences.isEmpty()) {
            sb.appendLine("(none saved yet — tell HOPE 'always...' or 'remember I prefer...')")
        } else {
            preferences.forEachIndexed { idx, p -> sb.appendLine("  ${idx + 1}. $p") }
        }
        sb.toString().trimEnd()
    }

    private fun addPreferenceLocked(note: String) {
        val dup = preferences.indexOfFirst { it.equals(note, ignoreCase = true) }
        if (dup >= 0) preferences.removeAt(dup)
        preferences.add(note)
        if (preferences.size > MAX_PREFS) {
            preferences.subList(0, preferences.size - MAX_PREFS).clear()
        }
    }

    private fun currentTimeBucket(): String {
        val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return when (h) {
            in 5..11 -> "morning"
            in 12..16 -> "afternoon"
            in 17..21 -> "evening"
            else -> "night"
        }
    }

    private fun clean(s: String): String =
        s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim()

    private fun saveLocked() {
        val dir = storageDir ?: return
        runCatching {
            File(dir, STATE_FILE).bufferedWriter().use { out ->
                out.append("META\t$totalCommands\t$englishCount\t$hinglishCount\t$hindiCount\t$totalWords\n")
                for ((k, v) in appTimeCounts) {
                    out.append("APP\t").append(clean(k)).append('\t').append(v.toString()).append('\n')
                }
                for ((k, v) in chainCounts) {
                    out.append("CHAIN\t").append(clean(k)).append('\t').append(v.toString()).append('\n')
                }
                for (p in preferences) {
                    out.append("PREF\t").append(clean(p)).append('\n')
                }
            }
        }
    }

    private fun loadLocked() {
        totalCommands = 0
        englishCount = 0
        hinglishCount = 0
        hindiCount = 0
        totalWords = 0L
        appTimeCounts.clear()
        chainCounts.clear()
        preferences.clear()
        val file = storageDir?.let { File(it, STATE_FILE) } ?: return
        if (!file.isFile) return
        runCatching {
            file.forEachLine { line ->
                val parts = line.split('\t')
                when (parts.firstOrNull()) {
                    "META" -> if (parts.size >= 6) {
                        totalCommands = parts[1].toIntOrNull() ?: 0
                        englishCount = parts[2].toIntOrNull() ?: 0
                        hinglishCount = parts[3].toIntOrNull() ?: 0
                        hindiCount = parts[4].toIntOrNull() ?: 0
                        totalWords = parts[5].toLongOrNull() ?: 0L
                    }
                    "APP" -> if (parts.size >= 3) {
                        val c = parts[2].toIntOrNull() ?: return@forEachLine
                        appTimeCounts[parts[1]] = c
                    }
                    "CHAIN" -> if (parts.size >= 3) {
                        val c = parts[2].toIntOrNull() ?: return@forEachLine
                        chainCounts[parts[1]] = c
                    }
                    "PREF" -> if (parts.size >= 2 && parts[1].isNotBlank()) {
                        preferences.add(parts[1])
                    }
                }
            }
        }
    }
}
