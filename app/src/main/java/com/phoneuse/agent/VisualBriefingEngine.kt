package com.phoneuse.agent

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

object VisualBriefingEngine {

    private const val CACHE_FILE = "hope_briefings_v21.tsv"

    data class HolographicBriefing(
        val query: String,
        val title: String,
        val category: String,
        val subtitle: String,
        val summary: String,
        val facts: List<String>,
        val source: String,
        val cachedAtMs: Long = System.currentTimeMillis(),
    )

    private val lock = Any()
    @Volatile private var storageDir: File? = null
    private val cache = LinkedHashMap<String, HolographicBriefing>()

    private val _activeBriefing = MutableStateFlow<HolographicBriefing?>(null)
    val activeBriefing: StateFlow<HolographicBriefing?> = _activeBriefing.asStateFlow()

    private val PERSON_PREFIXES = listOf("who is ", "who was ", "about ", "kaun hai ", "briefing on ")
    private val TOPIC_PREFIXES = listOf("what is ", "explain ", "tell me about ", "overview of ", "kya hai ")

    fun init(dir: File) {
        synchronized(lock) { storageDir = dir; dir.mkdirs(); loadLocked() }
    }

    fun dismiss() { _activeBriefing.value = null }
    fun show(briefing: HolographicBriefing) { _activeBriefing.value = briefing }

    fun extractSubject(query: String): Pair<String, String>? {
        val trimmed = query.trim().trimEnd('?', '.', '!')
        if (trimmed.length < 3) return null
        val lower = trimmed.lowercase(Locale.ROOT)
        for (p in PERSON_PREFIXES) {
            if (lower.startsWith(p)) {
                val subj = trimmed.substring(p.length).trim()
                if (subj.length >= 2) return subj to "PERSON"
            }
        }
        for (p in TOPIC_PREFIXES) {
            if (lower.startsWith(p)) {
                val subj = trimmed.substring(p.length).trim()
                if (subj.length >= 2) return subj to "TOPIC"
            }
        }
        return null
    }

    suspend fun fetchBriefing(
        rawQuery: String,
        fetcher: (suspend (String) -> String?)? = null,
    ): HolographicBriefing = withContext(Dispatchers.IO) {
        val parsed = extractSubject(rawQuery)
        val subject = parsed?.first ?: rawQuery.trim()
        val category = parsed?.second ?: "TOPIC"
        val key = subject.lowercase(Locale.ROOT)

        synchronized(lock) {
            cache[key]?.let {
                _activeBriefing.value = it
                return@withContext it
            }
        }

        val wikiSlug = URLEncoder.encode(subject.replace(' ', '_'), "UTF-8")
        val url = "https://en.wikipedia.org/api/rest_v1/page/summary/$wikiSlug"
        val body = if (fetcher != null) fetcher(url) else httpGet(url)

        val briefing = if (!body.isNullOrBlank()) {
            parseWikiSummaryJson(rawQuery, subject, category, body, url)
        } else {
            val web = GoogleWebIntelEngine.search(subject)
            HolographicBriefing(
                query = rawQuery,
                title = subject,
                category = category,
                subtitle = "Google Web Intel Dossier",
                summary = web.summary,
                facts = web.hits.take(3).map { "${it.title} (${it.source})" }.ifEmpty { listOf("Offline Cache Ready") },
                source = "Google Web Intel",
            )
        }

        synchronized(lock) { cache[key] = briefing; saveLocked() }
        _activeBriefing.value = briefing
        briefing
    }

    internal fun parseWikiSummaryJson(query: String, subject: String, category: String, json: String, sourceUrl: String): HolographicBriefing {
        val title = extractJsonString(json, "title") ?: subject
        val desc = extractJsonString(json, "description") ?: "$category Dossier"
        val extract = extractJsonString(json, "extract") ?: "Summary ready for $title."
        val sentences = extract.split(Regex("(?<=[.!?])\\s+")).map { it.trim() }.filter { it.isNotBlank() }
        return HolographicBriefing(
            query = query,
            title = title,
            category = category,
            subtitle = desc,
            summary = sentences.firstOrNull() ?: extract,
            facts = sentences.drop(1).take(3).ifEmpty { listOf(desc) },
            source = sourceUrl,
        )
    }

    private fun extractJsonString(json: String, key: String): String? {
        val m = Regex("\"$key\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").find(json) ?: return null
        return m.groupValues[1].replace("\\\"", "\"").replace("\\n", " ").replace("\\/", "/").trim()
    }

    private fun httpGet(urlStr: String): String? = runCatching {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"; connectTimeout = 2500; readTimeout = 3000
            setRequestProperty("User-Agent", "HOPE/21.0 (Android)")
        }
        try {
            if (conn.responseCode !in 200..299) return@runCatching null
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText().take(24_000) }
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    private fun clean(s: String): String = s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim()

    private fun loadLocked() {
        cache.clear()
        val file = storageDir?.let { File(it, CACHE_FILE) } ?: return
        if (!file.exists()) return
        runCatching {
            file.forEachLine { line ->
                val p = line.split('\t')
                if (p.size >= 8) {
                    val b = HolographicBriefing(p[0], p[1], p[2], p[3], p[4], p[5].split("||").filter { it.isNotBlank() }, p[6], p[7].toLongOrNull() ?: 0L)
                    cache[b.title.lowercase(Locale.ROOT)] = b
                }
            }
        }
    }

    private fun saveLocked() {
        val dir = storageDir ?: return
        runCatching {
            dir.mkdirs()
            val tmp = File(dir, "$CACHE_FILE.tmp")
            val dst = File(dir, CACHE_FILE)
            tmp.writeText(cache.values.take(60).joinToString("\n") { b ->
                listOf(clean(b.query), clean(b.title), clean(b.category), clean(b.subtitle), clean(b.summary), b.facts.joinToString("||") { clean(it) }, clean(b.source), b.cachedAtMs.toString()).joinToString("\t")
            })
            tmp.renameTo(dst)
        }
    }
}
