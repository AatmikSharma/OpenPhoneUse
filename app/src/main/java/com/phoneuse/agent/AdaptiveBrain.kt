package com.phoneuse.agent

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.Calendar
import java.util.Locale

/**
 * On-device self-learning intelligence for HOPE (exclusively for Boss / Aatmik Sharma).
 * Learns Boss's language mix (Hindi/Hinglish/English), pacing, apps by time of day,
 * action chains, verified per-task recipes, and missed-tap label corrections—and feeds
 * them back into both Chat and Live Mode so HOPE gets sharper after every task.
 */
object AdaptiveBrain {
    private const val STATE_FILE = "brain.tsv"
    private const val MAX_PREFS = 40
    private const val MAX_CHAINS = 40
    private const val MAX_RECIPES = 30
    private const val MAX_CORRECTIONS = 30

    data class TaskRecipe(
        val app: String,
        val intent: String,
        val steps: String,
        val hits: Int,
    )

    data class TapCorrection(
        val app: String,
        val failedHint: String,
        val workingLabel: String,
        val hits: Int,
    )

    private val lock = Any()
    private var storageDir: File? = null

    @Volatile
    private var attached: Boolean = false

    private var totalCommands: Int = 0
    private var englishCount: Int = 0
    private var hinglishCount: Int = 0
    private var hindiCount: Int = 0
    private var totalWords: Long = 0L

    private val appTimeCounts = LinkedHashMap<String, Int>()
    private val chainCounts = LinkedHashMap<String, Int>()
    private val preferences = ArrayList<String>()
    private val recipes = ArrayList<TaskRecipe>()
    private val corrections = ArrayList<TapCorrection>()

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
        "bol", "bolo", "dekh", "dekho", "likh", "likho", "bhej", "bhejo", "arre", "ekdam",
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

    /** Saves a verified task workflow so repeat commands succeed faster and accurately. */
    fun recordTaskRecipe(app: String, intent: String, steps: String): Boolean {
        val cApp = clean(app).take(50)
        val cIntent = clean(intent).take(80)
        val cSteps = clean(steps).take(180)
        if (cIntent.length < 3 || cSteps.length < 3) return false
        synchronized(lock) {
            val idx = recipes.indexOfFirst {
                it.app.equals(cApp, ignoreCase = true) && it.intent.equals(cIntent, ignoreCase = true)
            }
            val updated = if (idx >= 0) {
                val old = recipes.removeAt(idx)
                TaskRecipe(cApp, cIntent, cSteps, old.hits + 1)
            } else {
                TaskRecipe(cApp, cIntent, cSteps, 1)
            }
            recipes.add(updated)
            if (recipes.size > MAX_RECIPES) {
                recipes.subList(0, recipes.size - MAX_RECIPES).clear()
            }
            saveLocked()
            _version.value += 1
        }
        return true
    }

    /** Records a missed-tap -> working-label correction so HOPE does not repeat the same mis-tap. */
    fun recordMistakeCorrection(app: String, failedHint: String, workingLabel: String) {
        if (!attached) return
        val cApp = clean(app).take(50)
        val cFail = clean(failedHint).take(60)
        val cWork = clean(workingLabel).take(60)
        if (cApp.isEmpty() || cFail.isEmpty() || cWork.isEmpty()) return
        synchronized(lock) {
            val idx = corrections.indexOfFirst {
                it.app.equals(cApp, ignoreCase = true) && it.workingLabel.equals(cWork, ignoreCase = true)
            }
            val updated = if (idx >= 0) {
                val old = corrections.removeAt(idx)
                TapCorrection(cApp, cFail, cWork, old.hits + 1)
            } else {
                TapCorrection(cApp, cFail, cWork, 1)
            }
            corrections.add(updated)
            if (corrections.size > MAX_CORRECTIONS) {
                corrections.subList(0, corrections.size - MAX_CORRECTIONS).clear()
            }
            saveLocked()
            _version.value += 1
        }
    }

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
            recipes.clear()
            corrections.clear()
            lastActionTag = null
            lastActionAtMs = 0L
            storageDir?.let { runCatching { File(it, STATE_FILE).delete() } }
            _version.value += 1
        }
    }

    fun badgeText(): String = synchronized(lock) {
        "$totalCommands cmds · ${recipes.size} recipes · ${preferences.size} habits"
    }

    fun compactHudStatus(): String = synchronized(lock) {
        "${recipes.size} RECIPES · ${preferences.size} HABITS"
    }

    /** Compact prompt section injected into Chat & Live Mode so HOPE continuously adapts to Boss. */
    fun promptBlock(): String = synchronized(lock) {
        if (totalCommands == 0 && appTimeCounts.isEmpty() && preferences.isEmpty() && recipes.isEmpty() && corrections.isEmpty()) {
            return ""
        }
        val sb = StringBuilder()
        sb.appendLine("Adaptive Playbook (Auto-learned from Boss):")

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
        val pacing = if (avgWords in 1..8) "ultra-concise rapid commands (execute fast, skip fluff)"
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

        if (recipes.isNotEmpty()) {
            sb.appendLine("- Proven task recipes (reuse these exact working steps):")
            recipes.sortedByDescending { it.hits }.take(6).forEach { r ->
                val appTag = if (r.app.isNotBlank()) "[${r.app}] " else ""
                sb.appendLine("  * $appTag${r.intent} => ${r.steps}")
            }
        }

        if (corrections.isNotEmpty()) {
            sb.appendLine("- Learned tap fixes (avoid past mis-taps):")
            corrections.sortedByDescending { it.hits }.take(5).forEach { c ->
                sb.appendLine("  * [${c.app}] avoid '${c.failedHint}' -> use tap_target '${c.workingLabel}'")
            }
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
        sb.appendLine("[Learned Task Recipes (${recipes.size})]")
        if (recipes.isEmpty()) {
            sb.appendLine("(none saved yet — automatically saved after completed tasks)")
        } else {
            recipes.sortedByDescending { it.hits }.take(10).forEachIndexed { idx, r ->
                sb.appendLine("  ${idx + 1}. [${r.app}] ${r.intent} (${r.hits}x) -> ${r.steps}")
            }
        }
        sb.appendLine()
        sb.appendLine("[Tap Accuracy Corrections (${corrections.size})]")
        if (corrections.isEmpty()) {
            sb.appendLine("(none recorded yet)")
        } else {
            corrections.sortedByDescending { it.hits }.take(8).forEach { c ->
                sb.appendLine("  [${c.app}] ${c.failedHint} -> ${c.workingLabel} (${c.hits}x)")
            }
        }
        sb.appendLine()
        sb.appendLine("[Top Apps by Time of Day]")
        if (appTimeCounts.isEmpty()) {
            sb.appendLine("(none learned yet)")
        } else {
            appTimeCounts.entries.sortedByDescending { it.value }.take(8).forEach {
                sb.appendLine("  ${it.key} -> ${it.value}x")
            }
        }
        sb.appendLine()
        sb.appendLine("[Saved Preferences (${preferences.size})]")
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
                for (r in recipes) {
                    out.append("RECIPE\t").append(clean(r.app)).append('\t')
                        .append(clean(r.intent)).append('\t')
                        .append(clean(r.steps)).append('\t')
                        .append(r.hits.toString()).append('\n')
                }
                for (c in corrections) {
                    out.append("FIX\t").append(clean(c.app)).append('\t')
                        .append(clean(c.failedHint)).append('\t')
                        .append(clean(c.workingLabel)).append('\t')
                        .append(c.hits.toString()).append('\n')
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
        recipes.clear()
        corrections.clear()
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
                    "RECIPE" -> if (parts.size >= 5) {
                        val hits = parts[4].toIntOrNull() ?: 1
                        recipes.add(TaskRecipe(parts[1], parts[2], parts[3], hits))
                    }
                    "FIX" -> if (parts.size >= 5) {
                        val hits = parts[4].toIntOrNull() ?: 1
                        corrections.add(TapCorrection(parts[1], parts[2], parts[3], hits))
                    }
                }
            }
        }
    }
}
