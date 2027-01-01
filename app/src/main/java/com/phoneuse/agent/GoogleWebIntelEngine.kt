package com.phoneuse.agent

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/**
 * HOPE v21 Upgraded Google Web Search & Intel Engine.
 *
 * Races Google News/Search RSS, Wikipedia REST Summary, and DuckDuckGo HTML Lite
 * concurrently on Dispatchers.IO for sub-second, richly cited answers.
 */
object GoogleWebIntelEngine {

    data class WebHit(
        val title: String,
        val snippet: String,
        val url: String,
        val source: String,
    )

    data class WebSearchReport(
        val query: String,
        val summary: String,
        val hits: List<WebHit>,
        val elapsedMs: Long,
    ) {
        fun formatForHope(): String = buildString {
            append("Google Web Intel for \"$query\" (${elapsedMs}ms):\n")
            if (summary.isNotBlank()) {
                append(summary).append("\n\n")
            }
            hits.take(5).forEachIndexed { idx, h ->
                append("${idx + 1}. ${h.title}")
                if (h.snippet.isNotBlank()) append(" — ${h.snippet}")
                append(" [${h.source}]\n")
            }
        }.trim()
    }

    suspend fun search(
        query: String,
        fetcher: (suspend (String) -> String?)? = null,
    ): WebSearchReport = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val cleanQ = query.trim()
        if (cleanQ.isBlank()) {
            return@withContext WebSearchReport(cleanQ, "Empty search query.", emptyList(), 0L)
        }

        val enc = URLEncoder.encode(cleanQ, "UTF-8")
        val wikiSlug = URLEncoder.encode(cleanQ.replace(' ', '_'), "UTF-8")
        val googleRssUrl = "https://news.google.com/rss/search?q=$enc&hl=en-IN&gl=IN&ceid=IN:en"
        val wikiUrl = "https://en.wikipedia.org/api/rest_v1/page/summary/$wikiSlug"
        val ddgUrl = "https://lite.duckduckgo.com/lite/?q=$enc"

        val (googleRaw, wikiRaw, ddgRaw) = coroutineScope {
            val gDef = async { runFetch(googleRssUrl, fetcher) }
            val wDef = async { runFetch(wikiUrl, fetcher) }
            val dDef = async { runFetch(ddgUrl, fetcher) }
            Triple(gDef.await(), wDef.await(), dDef.await())
        }

        val hits = ArrayList<WebHit>()
        var summary = ""

        if (!wikiRaw.isNullOrBlank() && wikiRaw.trimStart().startsWith("{")) {
            val title = extractJsonField(wikiRaw, "title")
            val extract = extractJsonField(wikiRaw, "extract")
            if (!extract.isNullOrBlank()) {
                summary = extract.take(420)
                hits.add(WebHit(title ?: cleanQ, extract.take(200), wikiUrl, "Wikipedia"))
            }
        }

        if (!googleRaw.isNullOrBlank()) {
            hits.addAll(parseGoogleRss(googleRaw).take(5))
        }

        if (hits.size < 3 && !ddgRaw.isNullOrBlank()) {
            hits.addAll(parseDdgLite(ddgRaw).take(4))
        }

        if (summary.isBlank() && hits.isNotEmpty()) {
            summary = hits.first().let { "${it.title}: ${it.snippet}".trim(':', ' ') }
        }

        val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(1L)
        WebSearchReport(
            query = cleanQ,
            summary = summary.ifBlank { "No live web results reachable right now for \"$cleanQ\"." },
            hits = hits.distinctBy { it.title.lowercase(Locale.ROOT) }.take(6),
            elapsedMs = elapsed,
        )
    }

    internal fun parseGoogleRss(xml: String): List<WebHit> {
        val out = ArrayList<WebHit>()
        val itemRegex = Regex("<item>([\\s\\S]*?)</item>", RegexOption.IGNORE_CASE)
        val titleRegex = Regex("<title>(?:<!\\[CDATA\\[)?([\\s\\S]*?)(?:\\]\\]>)?<\\/title>", RegexOption.IGNORE_CASE)
        val linkRegex = Regex("<link>([\\s\\S]*?)<\\/link>", RegexOption.IGNORE_CASE)
        val sourceRegex = Regex("<source[^>]*>([\\s\\S]*?)<\\/source>", RegexOption.IGNORE_CASE)

        for (m in itemRegex.findAll(xml)) {
            val block = m.groupValues[1]
            val title = decodeEntities(titleRegex.find(block)?.groupValues?.getOrNull(1).orEmpty()).trim()
            val link = linkRegex.find(block)?.groupValues?.getOrNull(1).orEmpty().trim()
            val src = decodeEntities(sourceRegex.find(block)?.groupValues?.getOrNull(1).orEmpty()).ifBlank { "Google" }
            if (title.isNotBlank()) {
                out.add(WebHit(title = title, snippet = "", url = link, source = src))
            }
            if (out.size >= 6) break
        }
        return out
    }

    internal fun parseDdgLite(html: String): List<WebHit> {
        val out = ArrayList<WebHit>()
        val linkRegex = Regex("<a[^>]*class=['\"]result-link['\"][^>]*href=['\"]([^'\"]+)['\"][^>]*>([\\s\\S]*?)</a>", RegexOption.IGNORE_CASE)
        val snipRegex = Regex("<td[^>]*class=['\"]result-snippet['\"][^>]*>([\\s\\S]*?)</td>", RegexOption.IGNORE_CASE)
        val links = linkRegex.findAll(html).toList()
        val snips = snipRegex.findAll(html).toList()
        for (i in links.indices) {
            val url = links[i].groupValues[1].trim()
            val title = stripTags(links[i].groupValues[2])
            val snippet = stripTags(snips.getOrNull(i)?.groupValues?.getOrNull(1).orEmpty())
            if (title.isNotBlank()) {
                out.add(WebHit(title = title, snippet = snippet.take(200), url = url, source = "Web"))
            }
            if (out.size >= 5) break
        }
        return out
    }

    private suspend fun runFetch(url: String, fetcher: (suspend (String) -> String?)?): String? =
        if (fetcher != null) runCatching { fetcher(url) }.getOrNull() else httpGet(url)

    private fun httpGet(urlStr: String): String? = runCatching {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 2200
            readTimeout = 2800
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14; Xiaomi Pad 6) HOPE/21.0")
        }
        try {
            if (conn.responseCode !in 200..299) return@runCatching null
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText().take(48_000) }
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    private fun extractJsonField(json: String, key: String): String? {
        val m = Regex("\"$key\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").find(json) ?: return null
        return m.groupValues[1].replace("\\\"", "\"").replace("\\n", " ").replace("\\/", "/").trim()
    }

    private fun stripTags(s: String): String =
        decodeEntities(s.replace(Regex("<[^>]+>"), " ").replace(Regex("\\s+"), " ").trim())

    private fun decodeEntities(s: String): String = s
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&nbsp;", " ")
}
