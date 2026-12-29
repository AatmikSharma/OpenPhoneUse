package com.phoneuse.agent

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * F1 Task Execution Guard & Readable Action Log:
 * - Enforces hard step ceilings and per-step timeout budgets.
 * - Detects infinite loops (same action repeated 3x OR screen unchanged 3 consecutive steps)
 *   so HOPE stops and asks Boss instead of spinning.
 * - Records every real executed step for the 3D Task Timeline UI (zero fake data).
 */
object TaskLoopGuard {
    const val MAX_STEPS_PER_TASK = 20
    const val STEP_TIMEOUT_MS = 12_000L
    const val MAX_REPEAT_ACTION = 3
    const val MAX_UNCHANGED_STREAK = 3
    private const val MAX_LOG_ENTRIES = 120

    data class ActionLogEntry(
        val id: Long,
        val step: Int,
        val timestampMs: Long,
        val tool: String,
        val target: String,
        val app: String,
        val durationMs: Long,
        val screenChanged: Boolean,
        val status: String, // "VERIFIED", "NO_EFFECT", "BLOCKED", "LOOP_STOP", "TIMEOUT"
        val note: String = "",
    )

    sealed class GuardVerdict {
        data object Continue : GuardVerdict()
        data class StopAndAsk(val reason: String) : GuardVerdict()
    }

    private val lock = Any()
    private var nextId = 1L
    private var stepCount = 0
    private var unchangedStreak = 0
    private val recentSignatures = ArrayDeque<String>()
    private val entries = ArrayList<ActionLogEntry>()

    private val _log = MutableStateFlow<List<ActionLogEntry>>(emptyList())
    val log: StateFlow<List<ActionLogEntry>> = _log.asStateFlow()

    fun resetTask() {
        synchronized(lock) {
            stepCount = 0
            unchangedStreak = 0
            recentSignatures.clear()
        }
    }

    fun clearLog() {
        synchronized(lock) {
            entries.clear()
            _log.value = emptyList()
        }
    }

    fun currentStepCount(): Int = synchronized(lock) { stepCount }

    /**
     * Records a real executed step and evaluates loop / ceiling safety.
     */
    fun recordStep(
        tool: String,
        target: String,
        app: String,
        durationMs: Long,
        screenChanged: Boolean,
        ok: Boolean,
        note: String = "",
    ): GuardVerdict = synchronized(lock) {
        stepCount++
        val sig = "${tool.lowercase(Locale.US)}::${target.lowercase(Locale.US)}::${app.lowercase(Locale.US)}"
        recentSignatures.addLast(sig)
        while (recentSignatures.size > 6) recentSignatures.removeFirst()

        if (screenChanged) unchangedStreak = 0 else unchangedStreak++

        val repeatCount = recentSignatures.count { it == sig }
        val verdict: GuardVerdict
        val status: String

        when {
            !ok -> {
                status = "BLOCKED"
                verdict = if (unchangedStreak >= MAX_UNCHANGED_STREAK) {
                    GuardVerdict.StopAndAsk("Action '$tool($target)' failed repeatedly ($unchangedStreak times). Stopping to ask Boss.")
                } else {
                    GuardVerdict.Continue
                }
            }
            repeatCount >= MAX_REPEAT_ACTION -> {
                status = "LOOP_STOP"
                verdict = GuardVerdict.StopAndAsk("Loop detected: '$tool($target)' repeated $repeatCount times on $app. Stopping to ask Boss.")
            }
            unchangedStreak >= MAX_UNCHANGED_STREAK -> {
                status = "LOOP_STOP"
                verdict = GuardVerdict.StopAndAsk("Screen did not change across $unchangedStreak consecutive actions on $app. Stopping to ask Boss.")
            }
            stepCount >= MAX_STEPS_PER_TASK -> {
                status = "VERIFIED"
                verdict = GuardVerdict.StopAndAsk("Reached step limit ($MAX_STEPS_PER_TASK steps). Summarize progress and ask Boss whether to continue.")
            }
            !screenChanged -> {
                status = "NO_EFFECT"
                verdict = GuardVerdict.Continue
            }
            else -> {
                status = "VERIFIED"
                verdict = GuardVerdict.Continue
            }
        }

        entries.add(
            ActionLogEntry(
                id = nextId++,
                step = stepCount,
                timestampMs = System.currentTimeMillis(),
                tool = tool,
                target = target.take(80),
                app = app.ifBlank { "system" }.take(40),
                durationMs = durationMs.coerceAtLeast(0L),
                screenChanged = screenChanged,
                status = status,
                note = note.take(140),
            ),
        )
        if (entries.size > MAX_LOG_ENTRIES) {
            entries.subList(0, entries.size - MAX_LOG_ENTRIES).clear()
        }
        _log.value = entries.asReversed()
        verdict
    }

    fun readableLogText(limit: Int = 25): String = synchronized(lock) {
        if (entries.isEmpty()) return "No actions logged yet. Execute a task in Live Mode or Chat to populate the real timeline."
        val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)
        entries.takeLast(limit).asReversed().joinToString("\n") { e ->
            "[${fmt.format(Date(e.timestampMs))}] #${e.step} ${e.status} · ${e.tool}(${e.target}) on ${e.app} (${e.durationMs}ms)"
        }
    }
}
