package com.phoneuse.agent

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Persistent unified memory engine & Person-Sorted Memory Vault for HOPE (Boss / Aatmik Sharma):
 * - Automatically sorts facts into dedicated Person Folders (Boss, Mom, Dad, Brother, Sister,
 *   Aaradhya, Aarsh, Chiya, Family, or any custom person/friend name Boss mentions!).
 * - Correction Ledger (Boss's latest corrections always take top priority).
 * - Persistent cross-session Chat & Live conversation log.
 * - Associative keyword recall across all folders, corrections, and turns.
 */
object HopeMemoryStore {
    private const val STORE_FILE = "memory_v3.tsv"
    private const val LEGACY_FILE = "memory_v2.tsv"
    private const val MAX_FACTS = 220
    private const val MAX_CORRECTIONS = 80
    private const val MAX_TURNS = 180

    data class MemoryFact(
        val id: Long,
        val timestampMs: Long,
        val personFolder: String,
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
        val channel: String,
        val role: String,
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

    private val PERSON_KEYWORDS: List<Pair<Regex, String>> = listOf(
        Regex("\\b(my brother|mera bhai|mere bhai|bhai|bhaiya|chota bhai|bada bhai)\\b", RegexOption.IGNORE_CASE) to "Brother",
        Regex("\\b(my sister|meri behen|behen|bahan|didi|sis)\\b", RegexOption.IGNORE_CASE) to "Sister",
        Regex("\\b(my mom|my mother|mummy|maa|mata|preeti|preety)\\b", RegexOption.IGNORE_CASE) to "Mom",
        Regex("\\b(my dad|my father|papa|pitaji|abhishek)\\b", RegexOption.IGNORE_CASE) to "Dad",
        Regex("\\b(aaradhya|aradhya)\\b", RegexOption.IGNORE_CASE) to "Aaradhya",
        Regex("\\b(aarsh|arsh)\\b", RegexOption.IGNORE_CASE) to "Aarsh",
        Regex("\\b(chiya)\\b", RegexOption.IGNORE_CASE) to "Chiya",
        Regex("\\b(ramswaroop|mithilesh|grandpa|grandma|dada|dadi|nana|nani)\\b", RegexOption.IGNORE_CASE) to "Grandparents",
        Regex("\\b(kunal|archana|arpita|navneet|kanupriya|family|parivar|ghar)\\b", RegexOption.IGNORE_CASE) to "Family",
    )

    private val CUSTOM_FRIEND_REGEX = Regex(
        "\\b(?:my friend|mera dost|dost|cousin|teacher|sir|ma'am)\\s+([A-Z][a-z]{2,18})\\b",
    )

    fun init(dir: File) {
        synchronized(lock) {
            storageDir = dir
            runCatching { dir.mkdirs() }
            loadLocked()
            seedInitialFamilyIfEmptyLocked()
            attached = true
            _version.value += 1
        }
    }

    /** Detects which person's folder a statement belongs to based on relationship keywords & names. */
    fun detectPersonFolder(text: String, explicitPerson: String? = null): String {
        val given = explicitPerson?.let(::clean)?.take(32)?.takeIf { it.isNotBlank() }
        if (given != null) return normalizeFolderName(given)
        for ((rx, folder) in PERSON_KEYWORDS) {
            if (rx.containsMatchIn(text)) return folder
        }
        CUSTOM_FRIEND_REGEX.find(text)?.groupValues?.getOrNull(1)?.let { name ->
            return normalizeFolderName(name)
        }
        return "Boss"
    }

    private fun normalizeFolderName(raw: String): String {
        val l = raw.trim().lowercase(Locale.US)
        return when (l) {
            "brother", "bhai", "bhaiya", "my brother", "mera bhai" -> "Brother"
            "sister", "behen", "bahan", "didi", "my sister", "meri behen" -> "Sister"
            "mom", "mother", "mummy", "maa", "preeti", "preety", "preety gautam" -> "Mom"
            "dad", "father", "papa", "abhishek", "abhishek sharma" -> "Dad"
            "boss", "me", "myself", "aatmik", "aatmik sharma" -> "Boss"
            "family", "parivar", "home" -> "Family"
            "grandparents", "dada", "dadi" -> "Grandparents"
            else -> raw.trim().replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }.take(28)
        }
    }

    fun rememberFact(rawText: String, category: String = "general", personFolder: String? = null): Boolean {
        if (!attached) return false
        val text = clean(rawText).take(240)
        val cat = clean(category).lowercase(Locale.US).ifBlank { "general" }.take(24)
        if (text.length < 3) return false
        val folder = detectPersonFolder(text, personFolder)
        synchronized(lock) {
            val dup = facts.indexOfFirst { it.text.equals(text, ignoreCase = true) && it.personFolder.equals(folder, ignoreCase = true) }
            if (dup >= 0) facts.removeAt(dup)
            facts.add(MemoryFact(nextId++, System.currentTimeMillis(), folder, cat, text))
            if (facts.size > MAX_FACTS) {
                facts.subList(0, facts.size - MAX_FACTS).clear()
            }
            saveLocked()
            _version.value += 1
        }
        return true
    }

    /** Automatically inspects Boss's messages for person-related preference/trait notes and sorts them into folders. */
    fun autoCapturePersonHint(rawText: String) {
        if (!attached) return
        val text = clean(rawText)
        if (text.length < 10) return
        val lower = text.lowercase(Locale.US)
        val looksLikeFact = lower.contains(" like ") || lower.contains(" likes ") || lower.contains(" loves ") ||
            lower.contains(" pasand") || lower.contains(" birthday") || lower.contains(" name is ") ||
            lower.contains(" naam ") || lower.contains(" is my ") || lower.contains(" lives in ") ||
            lower.contains(" studies ") || lower.contains(" favorite ") || lower.contains(" favourite ") ||
            lower.contains(" hates ") || lower.contains(" remembers ") || lower.startsWith("remember ")
        if (!looksLikeFact) return
        val folder = detectPersonFolder(text)
        if (folder != "Boss" || lower.startsWith("remember ")) {
            rememberFact(text, category = "person", personFolder = folder)
        }
    }

    fun deleteFact(id: Long): Boolean = synchronized(lock) {
        val removed = facts.removeAll { it.id == id }
        if (removed) {
            saveLocked()
            _version.value += 1
        }
        removed
    }

    /** Returns sorted list of (folderName, itemCount) for the interactive Memory Vault UI. */
    fun listFolders(): List<Pair<String, Int>> = synchronized(lock) {
        val counts = LinkedHashMap<String, Int>()
        val priority = listOf("Boss", "Mom", "Dad", "Brother", "Sister", "Aaradhya", "Family", "Grandparents")
        for (p in priority) {
            val c = facts.count { it.personFolder.equals(p, ignoreCase = true) }
            if (c > 0) counts[p] = c
        }
        for (f in facts) {
            if (counts.keys.none { it.equals(f.personFolder, ignoreCase = true) }) {
                counts[f.personFolder] = facts.count { it.personFolder.equals(f.personFolder, ignoreCase = true) }
            }
        }
        counts.entries.map { it.key to it.value }
    }

    fun factsForFolder(folder: String?): List<MemoryFact> = synchronized(lock) {
        if (folder.isNullOrBlank() || folder.equals("All", ignoreCase = true)) {
            facts.asReversed()
        } else {
            facts.filter { it.personFolder.equals(folder, ignoreCase = true) }.asReversed()
        }
    }

    fun folderReportText(person: String): String = synchronized(lock) {
        val norm = normalizeFolderName(person)
        val matched = facts.filter {
            it.personFolder.equals(norm, ignoreCase = true) ||
                it.text.contains(person, ignoreCase = true)
        }
        if (matched.isEmpty()) return "No memories saved in folder '$norm' yet."
        buildString {
            appendLine("[Folder: $norm (${matched.size} memories)]")
            matched.forEachIndexed { idx, f ->
                appendLine("${idx + 1}. (${f.category}) ${f.text}")
            }
        }.trimEnd()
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
        if (r == "BOSS") autoCapturePersonHint(text)
    }

    fun recall(query: String, extraMemories: List<String> = emptyList(), limit: Int = 14): String = synchronized(lock) {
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
            val line = "[FOLDER:${f.personFolder}/${f.category}] ${f.text}"
            val sc = score(line)
            if (sc > 0) hits.add((sc + 3) to line)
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
        val grouped = facts.groupBy { it.personFolder }
        if (grouped.isNotEmpty()) {
            sb.appendLine("Person-Sorted Memory Folders (auto-organized by HOPE):")
            for ((folder, list) in grouped) {
                val items = list.takeLast(4).joinToString("; ") { it.text }
                sb.appendLine("- [$folder] $items")
            }
        }
        if (savedDbMemories.isNotEmpty()) {
            sb.appendLine("Additional Saved Memories:")
            savedDbMemories.take(12).forEach { sb.appendLine("- ${clean(it)}") }
        }
        val recentLines = ArrayList<String>()
        recentChatTurns.takeLast(10).forEach { recentLines.add(clean(it)) }
        turns.takeLast(14).forEach { t ->
            recentLines.add("[${t.channel}/${t.role}] ${t.text}")
        }
        if (recentLines.isNotEmpty()) {
            sb.appendLine("Recent Cross-Session Conversation Context (continue naturally):")
            recentLines.takeLast(16).forEach { sb.appendLine("- $it") }
        }
        sb.toString().trimEnd()
    }

    fun compactCount(): Int = synchronized(lock) { facts.size + corrections.size }

    fun summaryReport(): String = synchronized(lock) {
        val sb = StringBuilder()
        sb.appendLine("=== HOPE Person Memory Vault ===")
        sb.appendLine("Folders: ${listFolders().size} | Facts: ${facts.size} | Corrections: ${corrections.size} | Turns: ${turns.size}")
        for ((folder, count) in listFolders()) {
            sb.appendLine()
            sb.appendLine("[$folder ($count)]")
            facts.filter { it.personFolder.equals(folder, ignoreCase = true) }.takeLast(6).forEach { f ->
                sb.appendLine("  * ${f.text}")
            }
        }
        if (corrections.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("[Correction Ledger]")
            corrections.takeLast(8).forEach { sb.appendLine("  * [${it.topic}] ${it.correction}") }
        }
        sb.toString().trimEnd()
    }

    fun reset() {
        synchronized(lock) {
            facts.clear()
            corrections.clear()
            turns.clear()
            nextId = 1L
            storageDir?.let {
                runCatching { File(it, STORE_FILE).delete() }
                runCatching { File(it, LEGACY_FILE).delete() }
            }
            seedInitialFamilyIfEmptyLocked()
            _version.value += 1
        }
    }

    private fun seedInitialFamilyIfEmptyLocked() {
        if (facts.isNotEmpty()) return
        val now = System.currentTimeMillis()
        facts.add(MemoryFact(nextId++, now, "Boss", "profile", "Aatmik Sharma — Kota, Rajasthan; Class 11 Commerce, CLAT 2028 (PW Zenith Pro), Xiaomi Pad 6 builder, Godot (crown-of-glyphs), Pixar Lab YouTube Shorts."))
        facts.add(MemoryFact(nextId++, now, "Mom", "family", "Preeti (Preety Gautam) — Boss's mother in the Sharma household in Kota."))
        facts.add(MemoryFact(nextId++, now, "Family", "family", "Known Sharma family & household members: Abhishek Sharma, Aaradhya, Ramswaroop Sharma, Mithilesh, Archana, Arpita, Kunal, Navneet, Aarsh, Kanupriya, Chiya (update exact roles via Correction Ledger anytime Boss clarifies)."))
        saveLocked()
    }

    private fun clean(s: String): String =
        s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim()

    private fun saveLocked() {
        val dir = storageDir ?: return
        runCatching {
            File(dir, STORE_FILE).bufferedWriter().use { out ->
                for (f in facts) {
                    out.append("FACT3\t").append(f.id.toString()).append('\t')
                        .append(f.timestampMs.toString()).append('\t')
                        .append(clean(f.personFolder)).append('\t')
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
        val dir = storageDir ?: return
        val file = File(dir, STORE_FILE).takeIf { it.isFile } ?: File(dir, LEGACY_FILE).takeIf { it.isFile } ?: return
        runCatching {
            file.forEachLine { line ->
                val p = line.split('\t')
                when (p.firstOrNull()) {
                    "FACT3" -> if (p.size >= 6) {
                        val id = p[1].toLongOrNull() ?: nextId++
                        if (id >= nextId) nextId = id + 1
                        val ts = p[2].toLongOrNull() ?: 0L
                        facts.add(MemoryFact(id, ts, p[3], p[4], p[5]))
                    }
                    "FACT" -> if (p.size >= 5) {
                        val id = p[1].toLongOrNull() ?: nextId++
                        if (id >= nextId) nextId = id + 1
                        val ts = p[2].toLongOrNull() ?: 0L
                        val folder = detectPersonFolder(p[4])
                        facts.add(MemoryFact(id, ts, folder, p[3], p[4]))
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
