package com.phoneuse.agent

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/**
 * HOPE v21 Self-Learning From Failure Engine (pure JVM-safe).
 */
object FailureLearningEngine {

    private const val STORE_FILE = "hope_failure_lessons_v21.tsv"
    private const val MAX_LESSONS = 250

    data class FailureLesson(
        val app: String,
        val action: String,
        val target: String,
        val reason: String,
        val workingFix: String = "",
        val hits: Int = 1,
        val timestampMs: Long = System.currentTimeMillis(),
    ) {
        val resolved: Boolean get() = workingFix.isNotBlank()
    }

    private val lock = Any()
    @Volatile private var storageDir: File? = null
    private val lessons = ArrayList<FailureLesson>()

    private val _count = MutableStateFlow(0)
    val count: StateFlow<Int> = _count.asStateFlow()

    fun init(dir: File) {
        synchronized(lock) {
            storageDir = dir
            dir.mkdirs()
            loadLocked()
        }
    }

    fun reset() {
        synchronized(lock) {
            lessons.clear()
            _count.value = 0
            storageDir?.let { File(it, STORE_FILE).delete() }
        }
    }

    fun recordFailure(app: String, action: String, target: String, reason: String): FailureLesson {
        val cApp = clean(app); val cAction = clean(action); val cTarget = clean(target); val cReason = clean(reason)
        val now = System.currentTimeMillis()
        synchronized(lock) {
            val idx = lessons.indexOfFirst { sameKey(it, cApp, cAction, cTarget) }
            val updated = if (idx >= 0) {
                val prev = lessons[idx]
                prev.copy(reason = cReason.ifBlank { prev.reason }, hits = prev.hits + 1, timestampMs = now)
                    .also { lessons[idx] = it }
            } else {
                FailureLesson(cApp, cAction, cTarget, cReason, hits = 1, timestampMs = now)
                    .also { lessons.add(0, it) }
            }
            while (lessons.size > MAX_LESSONS) lessons.removeAt(lessons.lastIndex)
            _count.value = lessons.size
            saveLocked()
            return updated
        }
    }

    fun attachWorkingFix(app: String, action: String, target: String, workingFix: String): Boolean {
        val cApp = clean(app); val cAction = clean(action); val cTarget = clean(target); val cFix = clean(workingFix)
        if (cFix.isBlank()) return false
        synchronized(lock) {
            val idx = lessons.indexOfFirst { sameKey(it, cApp, cAction, cTarget) }
            if (idx >= 0) {
                lessons[idx] = lessons[idx].copy(workingFix = cFix, timestampMs = System.currentTimeMillis())
            } else {
                lessons.add(0, FailureLesson(cApp, cAction, cTarget, "recovered", cFix, 1, System.currentTimeMillis()))
            }
            while (lessons.size > MAX_LESSONS) lessons.removeAt(lessons.lastIndex)
            _count.value = lessons.size
            saveLocked()
            return true
        }
    }

    fun lookupFix(app: String, action: String, target: String): FailureLesson? = synchronized(lock) {
        lessons.firstOrNull { sameKey(it, clean(app), clean(action), clean(target)) }
    }

    fun recentLessons(limit: Int = 20): List<FailureLesson> = synchronized(lock) {
        lessons.sortedByDescending { it.timestampMs }.take(limit)
    }

    fun summaryBadge(): String = synchronized(lock) {
        "${lessons.size} LESSONS · ${lessons.count { it.resolved }} FIXES"
    }

    fun promptGuardBlock(appFilter: String? = null, maxItems: Int = 8): String = synchronized(lock) {
        val filtered = lessons
            .filter { appFilter.isNullOrBlank() || it.app.equals(appFilter, ignoreCase = true) }
            .sortedWith(compareByDescending<FailureLesson> { it.resolved }.thenByDescending { it.hits })
            .take(maxItems)
        if (filtered.isEmpty()) return ""
        buildString {
            append("=== HOPE Failure Guard ===\n")
            for (l in filtered) {
                append("- [${l.app}] ${l.action} '${l.target}' failed (${l.reason})")
                if (l.resolved) append(" -> FIX: ${l.workingFix}")
                append("\n")
            }
        }.trim()
    }

    private fun sameKey(l: FailureLesson, app: String, action: String, target: String): Boolean =
        l.app.equals(app, true) && l.action.equals(action, true) && l.target.equals(target, true)

    private fun clean(s: String): String = s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim()

    private fun loadLocked() {
        lessons.clear()
        val file = storageDir?.let { File(it, STORE_FILE) } ?: return
        if (!file.exists()) { _count.value = 0; return }
        runCatching {
            file.forEachLine { line ->
                val p = line.split('\t')
                if (p.size >= 7) {
                    lessons.add(FailureLesson(p[0], p[1], p[2], p[3], p[4], p[5].toIntOrNull() ?: 1, p[6].toLongOrNull() ?: 0L))
                }
            }
        }
        _count.value = lessons.size
    }

    private fun saveLocked() {
        val dir = storageDir ?: return
        runCatching {
            dir.mkdirs()
            val tmp = File(dir, "$STORE_FILE.tmp")
            val dst = File(dir, STORE_FILE)
            tmp.writeText(lessons.joinToString("\n") { l ->
                listOf(clean(l.app), clean(l.action), clean(l.target), clean(l.reason), clean(l.workingFix), l.hits.toString(), l.timestampMs.toString()).joinToString("\t")
            })
            tmp.renameTo(dst)
        }
    }
}
