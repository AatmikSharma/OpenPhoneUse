package com.phoneuse.agent

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Persistent unified memory engine for HOPE (Boss / Aatmik Sharma):
 * - Long-term episodic facts (learned in both Chat and Live Mode).
 * - Correction ledger (explicit corrections always override older facts).
 * - Persistent cross-session conversation log (so Live Mode has full context of past Chat & Live turns).
 * - Associative keyword recall across facts, corrections, and conversation history.
 */
object HopeMemoryStore {
    private const val STORE_FILE = "memory_v2.tsv"
    private const val MAX_FACTS = 120
    private const val MAX_CORRECTIONS = 60
    private const val MAX_TURNS = 160

    data class MemoryFact(
        val id: Long,
        val timestampMs: Long,
        val category: String,
        val text: String,
    )

    data class CorrectionEntry(
        val id: Long,
        val timestampMs: Long,
        val topic: String,
        val correction: String,
    )

    data class ConversationTurn(
        val timestampMs: Long,
        val channel: String, // "LIVE" or "CHAT"
        val role: String,    // "BOSS" or "HOPE"
        val text: String,
    )

    private val lock = Any()
    private var storageDir: File? = null

    @Volatile
    private var attached: Boolean = false

    private var nextId: Long = 1L
    private val facts = ArrayList<MemoryFact>()
    private val corrections = ArrayList<CorrectionEntry>()
    private val turns = ArrayList<ConversationTurn>()

    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version.asStateFlow()

    fun init(dir: File) {
        synchronized(lock) {
            storageDir = dir
            runCatching { dir.mkdirs() }
            loadLocked()
            attached = true
            _version.value += 1
        }
    }

    fun rememberFact(rawText: String, category: String = "general"): Boolean {
        if (!attached) return false
        val text = clean(rawText).take(220)
        val cat = clean(category).lowercase(Locale.US).ifBlank { "general" }.take(24)
        if (text.length < 3) return false
        synchronized(lock) {
            val dup = facts.indexOfFirst { it.text.equals(text, ignoreCase = true) }
            if (dup >= 0) facts.removeAt(dup)
            facts.add(MemoryFact(nextId++, System.currentTimeMillis(), cat, text))
            if (facts.size > MAX_FACTS) {
                facts.subList(0, facts.size - MAX_FACTS).clear()
            }
            saveLocked()
            _version.value += 1
        }
        return true
    }

    fun recordCorrection(rawTopic: String, rawCorrection: String): Boolean {
        if (!attached) return false
        val topic = clean(rawTopic).take(80)
        val corr = clean(rawCorrection).take(220)
        if (corr.length < 2) return false
        synchronized(lock) {
            if (topic.isNotBlank()) {
                corrections.removeAll { it.topic.equals(topic, ignoreCase = true) }
            }
            corrections.add(CorrectionEntry(nextId++, System.currentTimeMillis(), topic.ifBlank { "general" }, corr))
            if (corrections.size > MAX_CORRECTIONS) {
                corrections.subList(0, corrections.size - MAX_CORRECTIONS).clear()
            }
            saveLocked()
            _version.value += 1
        }
        return true
    }

    fun recordTurn(channel: String, role: String, rawText: String) {
        if (!attached) return
        val text = clean(rawText).take(320)
        if (text.length < 2) return
        val ch = clean(channel).uppercase(Locale.US).take(8)
        val r = clean(role).uppercase(Locale.US).take(8)
        synchronized(lock) {
            val last = turns.lastOrNull()
            // Coalesce streaming transcription fragments from the same speaker within 4 seconds
            if (last != null && last.channel == ch && last.role == r && (System.currentTimeMillis() - last.timestampMs) < 4000L) {
                val merged = if (text.startsWith(last.text)) text
                else if (last.text.endsWith(text)) last.text
                else "${last.text} $text".take(360)
                turns[turns.lastIndex] = last.copy(timestampMs = System.currentTimeMillis(), text = merged)
            } else {
                turns.add(ConversationTurn(System.currentTimeMillis(), ch, r, text))
                if (turns.size > MAX_TURNS) {
                    turns.subList(0, turns.size - MAX_TURNS).clear()
                }
            }
            saveLocked()
            _version.value += 1
        }
    }

    /** Associative recall across corrections, saved facts, and past Chat/Live turns. */
    fun recall(query: String, extraMemories: List<String> = emptyList(), limit: Int = 12): String = synchronized(lock) {
        val tokens = clean(query).lowercase(Locale.US)
            .split(Regex("[^a-z0-9\u0900-\u097F]+"))
            .filter { it.length >= 2 }
            .distinct()

        fun score(text: String): Int {
            if (tokens.isEmpty()) return 1
            val lower = text.lowercase(Locale.US)
            var s = 0
            for (t in tokens) {
                if (t in lower) s += if (t.length >= 4) 3 else 1
            }
            return s
        }

        val hits = ArrayList<Pair<Int, String>>()
        for (c in corrections) {
            val line = "[CORRECTION:${c.topic}] ${c.correction}"
            val sc = score(line)
            if (sc > 0) hits.add((sc + 5) to line)
        }
        for (f in facts) {
            val line = "[FACT:${f.category}] ${f.text}"
            val sc = score(line)
            if (sc > 0) hits.add((sc + 2) to line)
        }
        for (em in extraMemories) {
            val line = "[SAVED_MEMORY] ${clean(em)}"
            val sc = score(line)
            if (sc > 0) hits.add((sc + 2) to line)
        }
        val fmt = SimpleDateFormat("MM-dd HH:mm", Locale.US)
        for (t in turns.asReversed()) {
            val sc = score(t.text)
            if (sc > 0) {
                hits.add(sc to "[${t.channel} ${fmt.format(Date(t.timestampMs))} ${t.role}] ${t.text}")
            }
        }
        val chosen = hits.sortedByDescending { it.first }.take(limit).map { it.second }
        if (chosen.isEmpty()) "No saved memory matched '$query'." else chosen.joinToString("\n")
    }

    /**
     * Compact unified memory + cross-session conversation dossier injected into Live Mode & Chat.
     * Combines Correction Ledger, HOPE long-term facts, SQLite memories, and recent Chat + Live turns.
     */
    fun buildUnifiedContext(
        savedDbMemories: List<String> = emptyList(),
        recentChatTurns: List<String> = emptyList(),
    ): String = synchronized(lock) {
        val sb = StringBuilder()
        if (corrections.isNotEmpty()) {
            sb.appendLine("Correction Ledger (STRICT PRIORITY — always follow latest Boss corrections):")
            corrections.takeLast(10).forEach { c ->
                sb.appendLine("- [${c.topic}] ${c.correction}")
            }
        }
        val mergedFacts = ArrayList<String>()
        facts.takeLast(14).forEach { mergedFacts.add("[${it.category}] ${it.text}") }
        savedDbMemories.take(16).forEach { m ->
            val cleaned = clean(m)
            if (cleaned.isNotBlank() && mergedFacts.none { it.contains(cleaned, ignoreCase = true) }) {
                mergedFacts.add(cleaned)
            }
        }
        if (mergedFacts.isNotEmpty()) {
            sb.appendLine("Unified Long-Term Memory (Boss's facts across Chat & Live):")
            mergedFacts.takeLast(20).forEach { sb.appendLine("- $it") }
        }
        val recentLines = ArrayList<String>()
        recentChatTurns.takeLast(10).forEach { recentLines.add(clean(it)) }
        turns.takeLast(14).forEach { t ->
            recentLines.add("[${t.channel}/${t.role}] ${t.text}")
        }
        if (recentLines.isNotEmpty()) {
            sb.appendLine("Recent Cross-Session Conversation Context (remember and continue naturally):")
            recentLines.takeLast(16).forEach { sb.appendLine("- $it") }
        }
        sb.toString().trimEnd()
    }

    fun compactCount(): Int = synchronized(lock) { facts.size + corrections.size }

    fun summaryReport(): String = synchronized(lock) {
        val sb = StringBuilder()
        sb.appendLine("=== HOPE Unified Memory ===")
        sb.appendLine("Long-term facts: ${facts.size} | Corrections: ${corrections.size} | Logged turns: ${turns.size}")
        if (corrections.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("[Correction Ledger]")
            corrections.takeLast(10).forEach { sb.appendLine("  * [${it.topic}] ${it.correction}") }
        }
        if (facts.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("[Saved Episodic Facts (last 12)]")
            facts.takeLast(12).forEach { sb.appendLine("  * [${it.category}] ${it.text}") }
        }
        if (turns.isNotEmpty()) {
            val fmt = SimpleDateFormat("MM-dd HH:mm", Locale.US)
            sb.appendLine()
            sb.appendLine("[Recent Live/Chat Turns (last 10)]")
            turns.takeLast(10).forEach { t ->
                sb.appendLine("  ${fmt.format(Date(t.timestampMs))} [${t.channel}/${t.role}] ${t.text.take(90)}")
            }
        }
        sb.toString().trimEnd()
    }

    fun reset() {
        synchronized(lock) {
            facts.clear()
            corrections.clear()
            turns.clear()
            nextId = 1L
            storageDir?.let { runCatching { File(it, STORE_FILE).delete() } }
            _version.value += 1
        }
    }

    private fun clean(s: String): String =
        s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim()

    private fun saveLocked() {
        val dir = storageDir ?: return
        runCatching {
            File(dir, STORE_FILE).bufferedWriter().use { out ->
                for (f in facts) {
                    out.append("FACT\t").append(f.id.toString()).append('\t')
                        .append(f.timestampMs.toString()).append('\t')
                        .append(clean(f.category)).append('\t')
                        .append(clean(f.text)).append('\n')
                }
                for (c in corrections) {
                    out.append("CORR\t").append(c.id.toString()).append('\t')
                        .append(c.timestampMs.toString()).append('\t')
                        .append(clean(c.topic)).append('\t')
                        .append(clean(c.correction)).append('\n')
                }
                for (t in turns) {
                    out.append("TURN\t").append(t.timestampMs.toString()).append('\t')
                        .append(clean(t.channel)).append('\t')
                        .append(clean(t.role)).append('\t')
                        .append(clean(t.text)).append('\n')
                }
            }
        }
    }

    private fun loadLocked() {
        facts.clear()
        corrections.clear()
        turns.clear()
        nextId = 1L
        val file = storageDir?.let { File(it, STORE_FILE) } ?: return
        if (!file.isFile) return
        runCatching {
            file.forEachLine { line ->
                val p = line.split('\t')
                when (p.firstOrNull()) {
                    "FACT" -> if (p.size >= 5) {
                        val id = p[1].toLongOrNull() ?: nextId++
                        if (id >= nextId) nextId = id + 1
                        val ts = p[2].toLongOrNull() ?: 0L
                        facts.add(MemoryFact(id, ts, p[3], p[4]))
                    }
                    "CORR" -> if (p.size >= 5) {
                        val id = p[1].toLongOrNull() ?: nextId++
                        if (id >= nextId) nextId = id + 1
                        val ts = p[2].toLongOrNull() ?: 0L
                        corrections.add(CorrectionEntry(id, ts, p[3], p[4]))
                    }
                    "TURN" -> if (p.size >= 5) {
                        val ts = p[1].toLongOrNull() ?: 0L
                        turns.add(ConversationTurn(ts, p[2], p[3], p[4]))
                    }
                }
            }
        }
    }
}
