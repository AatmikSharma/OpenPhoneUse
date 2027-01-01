package com.phoneuse.agent

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/**
 * HOPE v21 Internet App-Manual Engine (background fetch + offline TSV cache).
 */
object WebAppManualEngine {

    private const val CACHE_FILE = "hope_web_manuals_v21.tsv"
    private const val DEFAULT_TTL_MS = 7L * 24L * 60L * 60L * 1000L

    data class ManualSummary(
        val appKey: String,
        val appName: String,
        val title: String,
        val sourceUrl: String,
        val keySteps: List<String>,
        val tips: List<String>,
        val fetchedAtMs: Long = System.currentTimeMillis(),
    )

    private val lock = Any()
    @Volatile private var storageDir: File? = null
    private val cache = LinkedHashMap<String, ManualSummary>()

    fun init(dir: File) {
        synchronized(lock) {
            storageDir = dir
            dir.mkdirs()
            loadLocked()
        }
    }

    fun reset() {
        synchronized(lock) {
            cache.clear()
            storageDir?.let { File(it, CACHE_FILE).delete() }
        }
    }

    fun canonicalKey(appName: String): String =
        appName.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "app" }

    fun getCached(appName: String, nowMs: Long = System.currentTimeMillis()): ManualSummary? = synchronized(lock) {
        cache[canonicalKey(appName)]?.takeIf { nowMs - it.fetchedAtMs <= DEFAULT_TTL_MS }
    }

    fun putCached(summary: ManualSummary) {
        synchronized(lock) {
            cache[summary.appKey] = summary
            saveLocked()
        }
    }

    suspend fun fetchOrLoadManual(
        appName: String,
        topic: String = "",
        forceRefresh: Boolean = false,
        fetcher: (suspend (String) -> String?)? = null,
    ): ManualSummary? = withContext(Dispatchers.IO) {
        val key = canonicalKey(if (topic.isBlank()) appName else "${appName}_${topic}")
        if (!forceRefresh) {
            synchronized(lock) { cache[key]?.let { return@withContext it } }
        }

        // First check built-in rich playbooks (Echo Music, Instagram, Chrome/Google, HyperOS 2)
        if (fetcher == null && topic.isBlank()) {
            AppMasteryEngine.findPlaybook(appName)?.let { pb ->
                val builtIn = ManualSummary(
                    appKey = key,
                    appName = pb.displayName,
                    title = "${pb.displayName} Complete Manual",
                    sourceUrl = "hope://mastery/${pb.id}",
                    keySteps = pb.uiSteps,
                    tips = pb.edgeCases,
                )
                putCached(builtIn)
                return@withContext builtIn
            }
        }

        val query = listOf(appName, topic, "android app guide features").filter { it.isNotBlank() }.joinToString(" ")
        val wikiUrl = "https://en.wikipedia.org/api/rest_v1/page/summary/${URLEncoder.encode(appName.trim().replace(' ', '_'), "UTF-8")}"
        val fallbackUrl = "https://lite.duckduckgo.com/lite/?q=${URLEncoder.encode(query, "UTF-8")}"

        val raw = if (fetcher != null) fetcher(wikiUrl) ?: fetcher(fallbackUrl) else httpGet(wikiUrl) ?: httpGet(fallbackUrl)
        if (raw.isNullOrBlank()) return@withContext synchronized(lock) { cache[key] }

        val summary = summarizeRawContent(key, appName.trim(), if (raw.trimStart().startsWith("{")) wikiUrl else fallbackUrl, raw)
        putCached(summary)
        summary
    }

    internal fun stripHtml(raw: String): String = raw
        .replace(Regex("<script[\\s\\S]*?</script>", RegexOption.IGNORE_CASE), " ")
        .replace(Regex("<style[\\s\\S]*?</style>", RegexOption.IGNORE_CASE), " ")
        .replace(Regex("<[^>]+>"), " ")
        .replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'")
        .replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ")
        .replace(Regex("\\s+"), " ").trim()

    internal fun summarizeRawContent(appKey: String, appName: String, sourceUrl: String, raw: String): ManualSummary {
        val text = if (raw.trimStart().startsWith("{")) {
            Regex("\"extract\"\\s*:\\s*\"([^\"]+)\"").find(raw)?.groupValues?.getOrNull(1)
                ?.replace("\\n", " ")?.replace("\\\"", "\"") ?: stripHtml(raw)
        } else stripHtml(raw)

        val sentences = text.split(Regex("(?<=[.!?])\\s+")).map { clean(it) }.filter { it.length in 18..220 }
        return ManualSummary(
            appKey = appKey,
            appName = appName,
            title = "$appName Guide",
            sourceUrl = sourceUrl,
            keySteps = sentences.take(4).ifEmpty { listOf("Open $appName and follow on-screen navigation.") },
            tips = sentences.drop(4).take(2),
            fetchedAtMs = System.currentTimeMillis(),
        )
    }

    private fun httpGet(urlStr: String): String? = runCatching {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"; connectTimeout = 2500; readTimeout = 3500
            setRequestProperty("User-Agent", "HOPE/21.0 (Android)")
        }
        try {
            if (conn.responseCode !in 200..299) return@runCatching null
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText().take(48_000) }
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    private fun clean(s: String): String = s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').replace('|', '/').trim()

    private fun loadLocked() {
        cache.clear()
        val file = storageDir?.let { File(it, CACHE_FILE) } ?: return
        if (!file.exists()) return
        runCatching {
            file.forEachLine { line ->
                val p = line.split('\t')
                if (p.size >= 7) {
                    val m = ManualSummary(p[0], p[1], p[2], p[3], p[4].split("||").filter { it.isNotBlank() }, p[5].split("||").filter { it.isNotBlank() }, p[6].toLongOrNull() ?: 0L)
                    cache[m.appKey] = m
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
            tmp.writeText(cache.values.joinToString("\n") { m ->
                listOf(clean(m.appKey), clean(m.appName), clean(m.title), clean(m.sourceUrl), m.keySteps.joinToString("||") { clean(it) }, m.tips.joinToString("||") { clean(it) }, m.fetchedAtMs.toString()).joinToString("\t")
            })
            tmp.renameTo(dst)
        }
    }
}
