package com.phoneuse.agent

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.Calendar
import java.util.Locale

/**
 * On-device self-learning intelligence & Teach-by-Guiding Workflow Engine for HOPE.
 * - Learns Boss's language mix, pacing, time-of-day apps, task recipes, and missed-tap corrections.
 * - Records explicit step-by-step workflows when Boss guides HOPE to open/use any feature,
 *   then replays them automatically on command next time.
 */
object AdaptiveBrain {
    private const val STATE_FILE = "brain.tsv"
    private const val MAX_PREFS = 40
    private const val MAX_CHAINS = 40
    private const val MAX_RECIPES = 30
    private const val MAX_CORRECTIONS = 30
    private const val MAX_WORKFLOWS = 30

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

    /** One executable step in a Boss-taught step-by-step workflow. */
    data class WorkflowStep(
        val tool: String,   // open_app, tap_target, type_in_field, scroll, press_key, open_uri, device_control
        val target: String, // app name, visible label, direction, key, uri, or control action
        val value: String = "", // typed text or control value
    )

    data class TaughtWorkflow(
        val name: String,
        val trigger: String,
        val steps: List<WorkflowStep>,
        val runs: Int,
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
    private val workflows = ArrayList<TaughtWorkflow>()

    // Active step-by-step teaching recorder state
    private var recordingName: String? = null
    private val recordingSteps = ArrayList<WorkflowStep>()

    private val _teachingWorkflow = MutableStateFlow<String?>(null)
    val teachingWorkflow: StateFlow<String?> = _teachingWorkflow.asStateFlow()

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

    // ---- Teach-by-Guiding Step-by-Step Workflow Recorder ----

    fun startTeaching(name: String): String = synchronized(lock) {
        val cleanName = clean(name).take(60).ifBlank { "Custom Workflow ${workflows.size + 1}" }
        recordingName = cleanName
        recordingSteps.clear()
        _teachingWorkflow.value = cleanName
        cleanName
    }

    fun isTeaching(): Boolean = synchronized(lock) { recordingName != null }

    /** Records a step by intent & UI element description; NEVER records passwords, OTPs, or payment fields (F2). */
    fun recordGuidedStep(tool: String, target: String, value: String = ""): Boolean {
        if (SensitiveDataFilter.isSensitiveUiField(target) || !SensitiveDataFilter.isSafeToStore(value)) {
            return false
        }
        synchronized(lock) {
            if (recordingName == null) return false
            val step = WorkflowStep(
                tool = clean(tool).take(32),
                target = clean(target).take(100),
                value = clean(value).take(120),
            )
            if (step.tool.isBlank()) return false
            if (recordingSteps.lastOrNull() != step && recordingSteps.size < 20) {
                recordingSteps.add(step)
                return true
            }
            return false
        }
    }

    fun allWorkflows(): List<TaughtWorkflow> = synchronized(lock) { workflows.toList() }

    fun renameWorkflow(oldName: String, newName: String, newTrigger: String? = null): Boolean {
        val cNew = clean(newName).take(60)
        if (cNew.length < 2) return false
        synchronized(lock) {
            val idx = workflows.indexOfFirst { it.name.equals(oldName, ignoreCase = true) }
            if (idx < 0) return false
            val cur = workflows[idx]
            val trig = newTrigger?.let(::clean)?.take(100)?.takeIf { it.isNotBlank() } ?: cur.trigger
            workflows[idx] = cur.copy(name = cNew, trigger = trig)
            saveLocked()
            _version.value += 1
            return true
        }
    }

    fun deleteWorkflow(name: String): Boolean = synchronized(lock) {
        val removed = workflows.removeAll { it.name.equals(name, ignoreCase = true) }
        if (removed) {
            saveLocked()
            _version.value += 1
        }
        removed
    }

    fun updateWorkflowStepValue(workflowName: String, stepIndex: Int, newTarget: String, newValue: String): Boolean {
        if (SensitiveDataFilter.isSensitiveUiField(newTarget) || !SensitiveDataFilter.isSafeToStore(newValue)) return false
        synchronized(lock) {
            val idx = workflows.indexOfFirst { it.name.equals(workflowName, ignoreCase = true) }
            if (idx < 0) return false
            val wf = workflows[idx]
            if (stepIndex !in wf.steps.indices) return false
            val updatedSteps = wf.steps.toMutableList()
            updatedSteps[stepIndex] = updatedSteps[stepIndex].copy(
                target = clean(newTarget).take(100),
                value = clean(newValue).take(120),
            )
            workflows[idx] = wf.copy(steps = updatedSteps)
            saveLocked()
            _version.value += 1
            return true
        }
    }

    /** Substitutes `{value}` or `{key}` placeholders in a taught workflow with fresh runtime values (F2). */
    fun resolveWorkflowSteps(wf: TaughtWorkflow, paramValue: String = ""): List<WorkflowStep> {
        if (paramValue.isBlank()) return wf.steps
        val cleanParam = clean(paramValue).take(120)
        return wf.steps.map { s ->
            val resolvedVal = when {
                s.value.contains("{") -> s.value.replace(Regex("\\{[^}]+\\}"), cleanParam)
                s.tool == "type_in_field" -> cleanParam
                else -> s.value
            }
            val resolvedTarget = if (s.target.contains("{")) s.target.replace(Regex("\\{[^}]+\\}"), cleanParam) else s.target
            s.copy(target = resolvedTarget, value = resolvedVal)
        }
    }

    fun finishTeaching(overrideName: String? = null, triggerPhrase: String = ""): TaughtWorkflow? = synchronized(lock) {
        val name = clean(overrideName?.takeIf { it.isNotBlank() } ?: recordingName ?: "").take(60)
        val stepsCopy = recordingSteps.toList()
        recordingName = null
        recordingSteps.clear()
        _teachingWorkflow.value = null
        if (name.isBlank() || stepsCopy.isEmpty()) return null
        val trigger = clean(triggerPhrase).take(100).ifBlank { name }
        saveWorkflowLocked(name, trigger, stepsCopy)
    }

    /** Also allows saving an executable workflow automatically after any verified multi-step task. */
    fun saveWorkflow(name: String, trigger: String, steps: List<WorkflowStep>): TaughtWorkflow? = synchronized(lock) {
        val cName = clean(name).take(60)
        if (cName.isBlank() || steps.isEmpty()) return null
        saveWorkflowLocked(cName, clean(trigger).take(100).ifBlank { cName }, steps.take(20))
    }

    private fun saveWorkflowLocked(name: String, trigger: String, steps: List<WorkflowStep>): TaughtWorkflow {
        val idx = workflows.indexOfFirst { it.name.equals(name, ignoreCase = true) }
        val prevRuns = if (idx >= 0) workflows.removeAt(idx).runs else 0
        val wf = TaughtWorkflow(name, trigger, steps, prevRuns)
        workflows.add(wf)
        if (workflows.size > MAX_WORKFLOWS) {
            workflows.subList(0, workflows.size - MAX_WORKFLOWS).clear()
        }
        saveLocked()
        _version.value += 1
        return wf
    }

    fun findWorkflow(query: String): TaughtWorkflow? = synchronized(lock) {
        val q = clean(query).lowercase(Locale.US)
        if (q.isBlank() || workflows.isEmpty()) return null
        workflows.firstOrNull { it.name.equals(q, ignoreCase = true) || it.trigger.equals(q, ignoreCase = true) }?.let { return it }
        workflows.firstOrNull { it.name.lowercase(Locale.US).contains(q) || q.contains(it.name.lowercase(Locale.US)) || it.trigger.lowercase(Locale.US).contains(q) }?.let { return it }
        val tokens = q.split(Regex("[^a-z0-9\u0900-\u097F]+")).filter { it.length >= 2 }
        if (tokens.isEmpty()) return null
        workflows.maxByOrNull { wf ->
            val hay = "${wf.name} ${wf.trigger}".lowercase(Locale.US)
            tokens.count { it in hay }
        }?.takeIf { wf ->
            val hay = "${wf.name} ${wf.trigger}".lowercase(Locale.US)
            tokens.count { it in hay } >= maxOf(1, tokens.size / 2)
        }
    }

    fun markWorkflowRun(name: String) = synchronized(lock) {
        val idx = workflows.indexOfFirst { it.name.equals(name, ignoreCase = true) }
        if (idx >= 0) {
            val w = workflows[idx]
            workflows[idx] = w.copy(runs = w.runs + 1)
            saveLocked()
            _version.value += 1
        }
    }

    fun listWorkflowsText(): String = synchronized(lock) {
        if (workflows.isEmpty()) return "No taught step-by-step workflows saved yet. Guide HOPE step by step after saying 'teach workflow' to save one."
        workflows.joinToString("\n") { wf ->
            val seq = wf.steps.joinToString(" -> ") { s ->
                if (s.value.isNotBlank()) "${s.tool}(${s.target}: ${s.value})" else "${s.tool}(${s.target})"
            }
            "- ${wf.name} [trigger: ${wf.trigger}] (${wf.steps.size} steps, ran ${wf.runs}x): $seq"
        }
    }

    // ---- Command, Tool, Recipe & Correction Tracking ----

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
            workflows.clear()
            recordingName = null
            recordingSteps.clear()
            _teachingWorkflow.value = null
            lastActionTag = null
            lastActionAtMs = 0L
            storageDir?.let { runCatching { File(it, STATE_FILE).delete() } }
            _version.value += 1
        }
    }

    fun badgeText(): String = synchronized(lock) {
        "${workflows.size} flows · ${recipes.size} recipes · ${HopeMemoryStore.compactCount()} mem"
    }

    fun compactHudStatus(): String = synchronized(lock) {
        "${workflows.size} FLOWS · ${recipes.size} RECIPES · ${HopeMemoryStore.compactCount()} MEM"
    }

    fun promptBlock(): String = synchronized(lock) {
        if (totalCommands == 0 && appTimeCounts.isEmpty() && preferences.isEmpty() &&
            recipes.isEmpty() && corrections.isEmpty() && workflows.isEmpty()
        ) return ""

        val sb = StringBuilder()
        sb.appendLine("Adaptive Playbook & Taught Workflows (Auto-learned from Boss):")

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
        sb.appendLine("- Learned style ($totalCommands interactions): $langPref; pacing is $pacing.")

        if (workflows.isNotEmpty()) {
            sb.appendLine("- Taught Step-by-Step Workflows (call run_workflow(name) immediately when Boss asks for these):")
            workflows.takeLast(12).forEach { wf ->
                val seq = wf.steps.joinToString(" -> ") { "${it.tool}(${it.target})" }
                sb.appendLine("  * '${wf.name}' (trigger: '${wf.trigger}'): $seq")
            }
        }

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
            sb.appendLine("- Proven task recipes:")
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

        if (preferences.isNotEmpty()) {
            sb.appendLine("- Saved Boss preferences:")
            preferences.takeLast(8).forEach { sb.appendLine("  * $it") }
        }
        sb.toString().trimEnd()
    }

    fun summaryReport(): String = synchronized(lock) {
        val sb = StringBuilder()
        sb.appendLine("=== HOPE Adaptive Brain & Workflows ===")
        sb.appendLine("Commands learned: $totalCommands | Taught workflows: ${workflows.size}")
        sb.appendLine("Language split: EN=$englishCount | Hinglish=$hinglishCount | Hindi=$hindiCount")
        val avg = if (totalCommands > 0) String.format(Locale.US, "%.1f", totalWords.toDouble() / totalCommands) else "0.0"
        sb.appendLine("Avg command length: $avg words")
        sb.appendLine()
        sb.appendLine("[Taught Step-by-Step Workflows (${workflows.size})]")
        if (workflows.isEmpty()) {
            sb.appendLine("(none saved yet — say 'teach me how to open X' in Live Mode and guide HOPE step by step)")
        } else {
            workflows.forEachIndexed { idx, wf ->
                val seq = wf.steps.joinToString(" -> ") { s ->
                    if (s.value.isNotBlank()) "${s.tool}(${s.target}: ${s.value})" else "${s.tool}(${s.target})"
                }
                sb.appendLine("  ${idx + 1}. ${wf.name} (${wf.runs}x): $seq")
            }
        }
        sb.appendLine()
        sb.appendLine("[Learned Task Recipes (${recipes.size})]")
        if (recipes.isEmpty()) {
            sb.appendLine("(none saved yet)")
        } else {
            recipes.sortedByDescending { it.hits }.take(8).forEachIndexed { idx, r ->
                sb.appendLine("  ${idx + 1}. [${r.app}] ${r.intent} (${r.hits}x) -> ${r.steps}")
            }
        }
        sb.appendLine()
        sb.appendLine("[Tap Accuracy Corrections (${corrections.size})]")
        if (corrections.isEmpty()) {
            sb.appendLine("(none recorded yet)")
        } else {
            corrections.sortedByDescending { it.hits }.take(6).forEach { c ->
                sb.appendLine("  [${c.app}] ${c.failedHint} -> ${c.workingLabel} (${c.hits}x)")
            }
        }
        sb.appendLine()
        sb.appendLine(HopeMemoryStore.summaryReport())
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
        s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').replace('|', '/').replace(';', ',').trim()

    private fun encodeSteps(steps: List<WorkflowStep>): String =
        steps.joinToString(";;") { s ->
            "${clean(s.tool)}||${clean(s.target)}||${clean(s.value)}"
        }

    private fun decodeSteps(raw: String): List<WorkflowStep> {
        if (raw.isBlank()) return emptyList()
        return raw.split(";;").mapNotNull { chunk ->
            val p = chunk.split("||")
            if (p.size >= 2 && p[0].isNotBlank()) {
                WorkflowStep(p[0], p[1], p.getOrElse(2) { "" })
            } else null
        }
    }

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
                for (wf in workflows) {
                    out.append("WORKFLOW\t").append(clean(wf.name)).append('\t')
                        .append(clean(wf.trigger)).append('\t')
                        .append(encodeSteps(wf.steps)).append('\t')
                        .append(wf.runs.toString()).append('\n')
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
        workflows.clear()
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
                    "WORKFLOW" -> if (parts.size >= 5) {
                        val steps = decodeSteps(parts[3])
                        val runs = parts[4].toIntOrNull() ?: 0
                        if (steps.isNotEmpty()) workflows.add(TaughtWorkflow(parts[1], parts[2], steps, runs))
                    }
                }
            }
        }
    }
}
