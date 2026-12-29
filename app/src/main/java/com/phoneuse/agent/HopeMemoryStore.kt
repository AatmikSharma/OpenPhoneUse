package com.phoneuse.agent

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.security.KeyStore
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Date
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * F4 Encrypted Long-Term Memory Vault for HOPE (Boss / Aatmik Sharma):
 * - Encrypted at rest with Android Keystore AES-256-GCM (safe fallback in JVM unit tests).
 * - Stores people, preferences, habits, and past tasks with explicit source, date, and pin flag.
 * - Full view, search, edit, pin, and delete support.
 * - Newer facts automatically replace older ones on the same topic/person key.
 * - Strictly blocks passwords, OTPs, PINs, API keys, and payment card numbers via [SensitiveDataFilter].
 */
object HopeMemoryStore {
    private const val ENC_FILE = "memory_v4.enc"
    private const val PLAIN_FALLBACK_FILE = "memory_v4.tsv"
    private const val LEGACY_V3 = "memory_v3.tsv"
    private const val LEGACY_V2 = "memory_v2.tsv"
    private const val KEY_ALIAS = "hope_memory_aes256_gcm_v1"
    private const val MAX_FACTS = 260
    private const val MAX_CORRECTIONS = 80
    private const val MAX_TURNS = 180

    data class MemoryFact(
        val id: Long,
        val timestampMs: Long,
        val personFolder: String,
        val category: String, // "person", "preference", "habit", "task", "family", "profile", "general"
        val text: String,
        val source: String = "Chat",
        val pinned: Boolean = false,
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

    @Volatile
    var encryptedAtRest: Boolean = false
        private set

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

    /**
     * Saves a fact if it passes [SensitiveDataFilter].
     * Automatically replaces older facts with the same exact text OR same topic key ("key: value" / "key is value").
     */
    fun rememberFact(
        rawText: String,
        category: String = "general",
        personFolder: String? = null,
        source: String = "Live",
        pinned: Boolean = false,
    ): Boolean {
        if (!attached) return false
        if (!SensitiveDataFilter.isSafeToStore(rawText)) return false
        val text = clean(rawText).take(240)
        val cat = clean(category).lowercase(Locale.US).ifBlank { "general" }.take(24)
        val src = clean(source).ifBlank { "Live" }.take(24)
        if (text.length < 3) return false
        val folder = detectPersonFolder(text, personFolder)
        val newTopicKey = extractTopicKey(text)

        synchronized(lock) {
            var inheritPin = pinned
            val it = facts.iterator()
            while (it.hasNext()) {
                val existing = it.next()
                val sameFolder = existing.personFolder.equals(folder, ignoreCase = true)
                val sameText = existing.text.equals(text, ignoreCase = true)
                val sameTopic = sameFolder && newTopicKey != null && extractTopicKey(existing.text) == newTopicKey
                if (sameText || sameTopic) {
                    if (existing.pinned) inheritPin = true
                    it.remove()
                }
            }
            facts.add(MemoryFact(nextId++, System.currentTimeMillis(), folder, cat, text, src, inheritPin))
            if (facts.size > MAX_FACTS) {
                // Evict oldest unpinned fact first
                val victim = facts.indexOfFirst { !it.pinned }
                if (victim >= 0) facts.removeAt(victim) else facts.removeAt(0)
            }
            saveLocked()
            _version.value += 1
        }
        return true
    }

    /** Edits an existing memory fact in-place (rejects secrets via SensitiveDataFilter). */
    fun editFact(id: Long, newText: String, newFolder: String? = null, newCategory: String? = null): Boolean {
        if (!SensitiveDataFilter.isSafeToStore(newText)) return false
        val cleaned = clean(newText).take(240)
        if (cleaned.length < 3) return false
        synchronized(lock) {
            val idx = facts.indexOfFirst { it.id == id }
            if (idx < 0) return false
            val old = facts[idx]
            val updatedFolder = newFolder?.let { normalizeFolderName(it) }?.takeIf { it.isNotBlank() } ?: old.personFolder
            val updatedCat = newCategory?.let(::clean)?.lowercase(Locale.US)?.takeIf { it.isNotBlank() } ?: old.category
            facts[idx] = old.copy(
                timestampMs = System.currentTimeMillis(),
                personFolder = updatedFolder,
                category = updatedCat,
                text = cleaned,
                source = "Edited",
            )
            saveLocked()
            _version.value += 1
            return true
        }
    }

    fun togglePin(id: Long): Boolean = synchronized(lock) {
        val idx = facts.indexOfFirst { it.id == id }
        if (idx < 0) return false
        val old = facts[idx]
        facts[idx] = old.copy(pinned = !old.pinned)
        saveLocked()
        _version.value += 1
        facts[idx].pinned
    }

    fun autoCapturePersonHint(rawText: String, source: String = "Live") {
        if (!attached || !SensitiveDataFilter.isSafeToStore(rawText)) return
        val text = clean(rawText)
        if (text.length < 10) return
        val lower = text.lowercase(Locale.US)
        val looksLikeFact = lower.contains(" like ") || lower.contains(" likes ") || lower.contains(" loves ") ||
            lower.contains(" pasand") || lower.contains(" birthday") || lower.contains(" name is ") ||
            lower.contains(" naam ") || lower.contains(" is my ") || lower.contains(" lives in ") ||
            lower.contains(" studies ") || lower.contains(" favorite ") || lower.contains(" favourite ") ||
            lower.contains(" hates ") || lower.startsWith("remember ")
        if (!looksLikeFact) return
        val folder = detectPersonFolder(text)
        if (folder != "Boss" || lower.startsWith("remember ")) {
            rememberFact(text, category = "person", personFolder = folder, source = source)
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

    /** Returns facts sorted with pinned entries first, then newest first; optionally filtered by folder and search query. */
    fun queryFacts(folder: String? = null, search: String = ""): List<MemoryFact> = synchronized(lock) {
        val q = clean(search).lowercase(Locale.US)
        facts
            .filter { f ->
                val folderOk = folder.isNullOrBlank() || folder.equals("All", ignoreCase = true) ||
                    f.personFolder.equals(folder, ignoreCase = true)
                val searchOk = q.isBlank() ||
                    f.text.lowercase(Locale.US).contains(q) ||
                    f.personFolder.lowercase(Locale.US).contains(q) ||
                    f.category.lowercase(Locale.US).contains(q) ||
                    f.source.lowercase(Locale.US).contains(q)
                folderOk && searchOk
            }
            .sortedWith(compareByDescending<MemoryFact> { it.pinned }.thenByDescending { it.timestampMs })
    }

    fun factsForFolder(folder: String?): List<MemoryFact> = queryFacts(folder = folder, search = "")

    fun folderReportText(person: String): String = synchronized(lock) {
        val norm = normalizeFolderName(person)
        val matched = facts.filter {
            it.personFolder.equals(norm, ignoreCase = true) ||
                it.text.contains(person, ignoreCase = true)
        }
        if (matched.isEmpty()) return "No memories saved in folder '$norm' yet."
        val fmt = SimpleDateFormat("dd MMM yyyy", Locale.US)
        buildString {
            appendLine("[Folder: $norm (${matched.size} memories)]")
            matched.forEachIndexed { idx, f ->
                val pin = if (f.pinned) "[PIN] " else ""
                appendLine("${idx + 1}. $pin(${f.category} · ${f.source} · ${fmt.format(Date(f.timestampMs))}) ${f.text}")
            }
        }.trimEnd()
    }

    fun recordCorrection(rawTopic: String, rawCorrection: String): Boolean {
        if (!attached || !SensitiveDataFilter.isSafeToStore(rawCorrection)) return false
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
        if (!attached || !SensitiveDataFilter.isSafeToStore(rawText)) return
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
        if (r == "BOSS") autoCapturePersonHint(text, source = ch)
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
            val pinBoost = if (f.pinned) 3 else 0
            val line = "[FOLDER:${f.personFolder}/${f.category} · ${f.source}] ${f.text}"
            val sc = score(line)
            if (sc > 0) hits.add((sc + 3 + pinBoost) to line)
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
            sb.appendLine("Encrypted Long-Term Memory (pinned & newest facts per person):")
            for ((folder, list) in grouped) {
                val ordered = list.sortedWith(compareByDescending<MemoryFact> { it.pinned }.thenByDescending { it.timestampMs })
                val items = ordered.take(4).joinToString("; ") { it.text }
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
            sb.appendLine("Recent Cross-Session Conversation Context:")
            recentLines.takeLast(16).forEach { sb.appendLine("- $it") }
        }
        sb.toString().trimEnd()
    }

    fun compactCount(): Int = synchronized(lock) { facts.size + corrections.size }

    fun summaryReport(): String = synchronized(lock) {
        val sb = StringBuilder()
        val encTag = if (encryptedAtRest) "AES-256-GCM" else "LOCAL"
        sb.appendLine("=== HOPE Memory Vault ($encTag) ===")
        sb.appendLine("Folders: ${listFolders().size} | Facts: ${facts.size} | Corrections: ${corrections.size} | Turns: ${turns.size}")
        for ((folder, count) in listFolders()) {
            sb.appendLine()
            sb.appendLine("[$folder ($count)]")
            queryFacts(folder).take(6).forEach { f ->
                val pin = if (f.pinned) "[PIN] " else ""
                sb.appendLine("  * $pin(${f.source}) ${f.text}")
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
                runCatching { File(it, ENC_FILE).delete() }
                runCatching { File(it, PLAIN_FALLBACK_FILE).delete() }
                runCatching { File(it, LEGACY_V3).delete() }
                runCatching { File(it, LEGACY_V2).delete() }
            }
            seedInitialFamilyIfEmptyLocked()
            _version.value += 1
        }
    }

    private fun extractTopicKey(text: String): String? {
        val colonIdx = text.indexOf(':')
        if (colonIdx in 3..32) {
            return text.substring(0, colonIdx).trim().lowercase(Locale.US)
        }
        val m = Regex("^([A-Za-z ]{3,28})\\s+(?:is|are|likes|prefers)\\s+", RegexOption.IGNORE_CASE).find(text)
        return m?.groupValues?.getOrNull(1)?.trim()?.lowercase(Locale.US)
    }

    private fun seedInitialFamilyIfEmptyLocked() {
        if (facts.isNotEmpty()) return
        val now = System.currentTimeMillis()
        facts.add(MemoryFact(nextId++, now, "Boss", "profile", "Aatmik Sharma — Kota, Rajasthan; Class 11 Commerce, CLAT 2028 (PW Zenith Pro), Xiaomi Pad 6 builder, Godot (crown-of-glyphs), Pixar Lab.", "OwnerProfile", pinned = true))
        facts.add(MemoryFact(nextId++, now, "Mom", "family", "Preeti (Preety Gautam) — Boss's mother in Kota.", "OwnerProfile", pinned = true))
        facts.add(MemoryFact(nextId++, now, "Family", "family", "Sharma household & family circle: Abhishek Sharma, Aaradhya, Ramswaroop Sharma, Mithilesh, Archana, Arpita, Kunal, Navneet, Aarsh, Kanupriya, Chiya.", "OwnerProfile", pinned = false))
        saveLocked()
    }

    private fun clean(s: String): String =
        s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim()

    private fun getOrCreateKeystoreKey(): SecretKey? = runCatching {
        val ks = KeyStore.getInstance("AndroidKeyStore")
        ks.load(null)
        (ks.getKey(KEY_ALIAS, null) as? SecretKey) ?: run {
            val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            val spec = KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
            gen.init(spec)
            gen.generateKey()
        }
    }.getOrNull()

    private fun serializePayload(): String = buildString {
        for (f in facts) {
            append("FACT4\t").append(f.id).append('\t')
                .append(f.timestampMs).append('\t')
                .append(clean(f.personFolder)).append('\t')
                .append(clean(f.category)).append('\t')
                .append(clean(f.source)).append('\t')
                .append(f.pinned).append('\t')
                .append(clean(f.text)).append('\n')
        }
        for (c in corrections) {
            append("CORR\t").append(c.id).append('\t')
                .append(c.timestampMs).append('\t')
                .append(clean(c.topic)).append('\t')
                .append(clean(c.correction)).append('\n')
        }
        for (t in turns) {
            append("TURN\t").append(t.timestampMs).append('\t')
                .append(clean(t.channel)).append('\t')
                .append(clean(t.role)).append('\t')
                .append(clean(t.text)).append('\n')
        }
    }

    private fun saveLocked() {
        val dir = storageDir ?: return
        val payload = serializePayload()
        val key = getOrCreateKeystoreKey()
        if (key != null) {
            val savedEncrypted = runCatching {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, key)
                val iv = cipher.iv
                val ct = cipher.doFinal(payload.toByteArray(Charsets.UTF_8))
                val blob = Base64.getEncoder().encodeToString(iv) + ":" + Base64.getEncoder().encodeToString(ct)
                File(dir, ENC_FILE).writeText(blob)
                // Remove unencrypted legacy files once encrypted store succeeds
                File(dir, PLAIN_FALLBACK_FILE).delete()
                File(dir, LEGACY_V3).delete()
                File(dir, LEGACY_V2).delete()
                true
            }.getOrDefault(false)
            if (savedEncrypted) {
                encryptedAtRest = true
                return
            }
        }
        encryptedAtRest = false
        runCatching { File(dir, PLAIN_FALLBACK_FILE).writeText(payload) }
    }

    private fun loadLocked() {
        facts.clear()
        corrections.clear()
        turns.clear()
        nextId = 1L
        val dir = storageDir ?: return

        val encFile = File(dir, ENC_FILE)
        var rawText: String? = null
        if (encFile.isFile) {
            val key = getOrCreateKeystoreKey()
            if (key != null) {
                rawText = runCatching {
                    val parts = encFile.readText().trim().split(':')
                    if (parts.size == 2) {
                        val iv = Base64.getDecoder().decode(parts[0])
                        val ct = Base64.getDecoder().decode(parts[1])
                        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
                        encryptedAtRest = true
                        String(cipher.doFinal(ct), Charsets.UTF_8)
                    } else null
                }.getOrNull()
            }
        }
        if (rawText == null) {
            val fallback = File(dir, PLAIN_FALLBACK_FILE).takeIf { it.isFile }
                ?: File(dir, LEGACY_V3).takeIf { it.isFile }
                ?: File(dir, LEGACY_V2).takeIf { it.isFile }
            rawText = fallback?.let { runCatching { it.readText() }.getOrNull() }
        }
        if (rawText.isNullOrBlank()) return

        for (line in rawText.lineSequence()) {
            val p = line.split('\t')
            when (p.firstOrNull()) {
                "FACT4" -> if (p.size >= 8) {
                    val id = p[1].toLongOrNull() ?: nextId++
                    if (id >= nextId) nextId = id + 1
                    val ts = p[2].toLongOrNull() ?: 0L
                    facts.add(MemoryFact(id, ts, p[3], p[4], p[7], source = p[5], pinned = p[6].toBoolean()))
                }
                "FACT3" -> if (p.size >= 6) {
                    val id = p[1].toLongOrNull() ?: nextId++
                    if (id >= nextId) nextId = id + 1
                    val ts = p[2].toLongOrNull() ?: 0L
                    facts.add(MemoryFact(id, ts, p[3], p[4], p[5], source = "Migrated"))
                }
                "FACT" -> if (p.size >= 5) {
                    val id = p[1].toLongOrNull() ?: nextId++
                    if (id >= nextId) nextId = id + 1
                    val ts = p[2].toLongOrNull() ?: 0L
                    facts.add(MemoryFact(id, ts, detectPersonFolder(p[4]), p[3], p[4], source = "Migrated"))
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
