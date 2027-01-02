package com.phoneuse.agent

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.regex.Pattern

/**
 * HOPE v24 100x Built-In Web Intelligence & Exact Temporal Engine.
 *
 * Works completely without opening Chrome or Google browser:
 *  - <1ms local exact Date/Time/Day/Year answers
 *  - 5 parallel live web sources:
 *      1. Wikipedia REST Summary (instant hero facts + photo)
 *      2. Wikipedia Search + Extracts + PageImages (fuzzy queries + multiple real photos)
 *      3. Wikimedia Commons Image Search (up to 4 high-res real photos for Search Deck)
 *      4. DuckDuckGo Instant Answer API (definitions, infobox stats, related topics)
 *      5. Google News RSS (real-time headlines, current affairs, breaking updates)
 *  - Progressive [onPartial] streaming callback so UI panels & spoken narration start
 *    immediately (~200-400ms) while images & secondary sources keep streaming in background.
 */
object HopeWebIntelTurboEngine {

    private const val CACHE_TTL_MS = 300_000L
    private const val MAX_CACHE_ENTRIES = 48
    private const val USER_AGENT = "HOPE-AI-Tablet/24.0 (Android; Educational Research)"

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    data class MediaCard(
        val title: String,
        val imageUrl: String,
        val caption: String,
        val source: String,
    )

    data class NewsItem(
        val title: String,
        val source: String,
        val pubDate: String,
    )

    data class RichSearchDossier(
        val query: String,
        val title: String,
        val subtitle: String,
        val heroStat: String,
        val heroStatLabel: String,
        val summary: String,
        val keyFacts: List<String>,
        val images: List<MediaCard>,
        val news: List<NewsItem>,
        val relatedTopics: List<String>,
        val advisorTake: String,
        val sources: List<String>,
        val elapsedMs: Long,
        val isComplete: Boolean,
        val clockStamp: String = HopePersonalityEngine.formatCompactClock(),
    ) {
        fun spokenScript(): String = buildString {
            if (summary.isNotBlank()) {
                append(summary.take(420))
            } else if (keyFacts.isNotEmpty()) {
                append(keyFacts.take(3).joinToString(". "))
            } else {
                append("Scanning live intelligence for $query.")
            }
            if (advisorTake.isNotBlank()) {
                append(" Quick take: ").append(advisorTake)
            }
        }

        fun formatForChat(): String = buildString {
            append(title)
            if (heroStat.isNotBlank()) append(" [").append(heroStat).append("]")
            append("\n")
            if (summary.isNotBlank()) append(summary).append("\n")
            if (keyFacts.isNotEmpty()) {
                append("\nKey Facts:\n")
                keyFacts.take(5).forEach { append("• ").append(it).append("\n") }
            }
            if (news.isNotEmpty()) {
                append("\nLatest Updates:\n")
                news.take(3).forEach { n ->
                    append("• ").append(n.title)
                    if (n.source.isNotBlank()) append(" (").append(n.source).append(")")
                    append("\n")
                }
            }
            if (advisorTake.isNotBlank()) {
                append("\nHOPE's Advice: ").append(advisorTake)
            }
        }.trim()
    }

    private data class CacheEntry(val savedAtMs: Long, val dossier: RichSearchDossier)

    private val cacheLock = Any()
    private val cache = object : LinkedHashMap<String, CacheEntry>(MAX_CACHE_ENTRIES + 1, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CacheEntry>?): Boolean =
            size > MAX_CACHE_ENTRIES
    }

    /**
     * Ultra-fast (<1ms) exact answer for any local date, time, day, month, or year question.
     */
    fun tryInstantClockAnswer(query: String, nowMs: Long = System.currentTimeMillis()): String? {
        val q = query.trim().lowercase(Locale.ROOT)
        if (q.isBlank() || q.length > 80) return null

        val tz = TimeZone.getDefault()
        val cal = Calendar.getInstance(tz).apply { timeInMillis = nowMs }
        val dateFmt = SimpleDateFormat("EEEE, MMMM d, yyyy", Locale.US).apply { timeZone = tz }
        val timeFmt = SimpleDateFormat("h:mm a", Locale.US).apply { timeZone = tz }
        val dayFmt = SimpleDateFormat("EEEE", Locale.US).apply { timeZone = tz }
        val nowDate = Date(nowMs)

        val asksTime = q in setOf("time", "current time", "what time is it", "what's the time", "whats the time", "samay", "kya time hai", "time kya hai", "kitne baje hain", "kitne baje hai", "abhi kya time hai") ||
            (q.contains("what time") && q.length < 40) ||
            (q.contains("kitne baje") && q.length < 40)

        val asksDate = q in setOf("date", "today's date", "todays date", "what is today's date", "what date is it", "aaj kya date hai", "aaj ki tarikh", "aaj kya tarikh hai", "today date") ||
            (q.contains("today's date") || q.contains("aaj kya date") || q.contains("aaj ki date"))

        val asksDay = q in setOf("what day is it", "what day is today", "aaj kaun sa din hai", "aaj kya din hai", "today day")

        val asksTomorrow = q.contains("tomorrow's date") || q.contains("kal kya date hogi") || q.contains("kal kya din")
        val asksYesterday = q.contains("yesterday's date") || q.contains("kal kya date thi")

        return when {
            asksTime && asksDate -> "It is ${timeFmt.format(nowDate)} on ${dateFmt.format(nowDate)} (${tz.id})."
            asksTime -> "It's ${timeFmt.format(nowDate)} right now (${dateFmt.format(nowDate)})."
            asksDate -> "Today is ${dateFmt.format(nowDate)}."
            asksDay -> "Today is ${dayFmt.format(nowDate)}, ${dateFmt.format(nowDate)}."
            asksTomorrow -> {
                val tom = (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, 1) }
                "Tomorrow is ${dateFmt.format(tom.time)}."
            }
            asksYesterday -> {
                val yest = (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
                "Yesterday was ${dateFmt.format(yest.time)}."
            }
            else -> null
        }
    }

    /**
     * Builds an instant (<2ms) starter dossier so spatial panels open immediately with zero blank wait.
     */
    fun buildInstantStarter(query: String): RichSearchDossier {
        val cleanQ = cleanTopicQuery(query)
        val clockAns = tryInstantClockAnswer(query)
        if (clockAns != null) {
            val tz = TimeZone.getDefault()
            val timeHero = SimpleDateFormat("h:mm a", Locale.US).apply { timeZone = tz }.format(Date())
            return RichSearchDossier(
                query = query,
                title = "Live System Clock",
                subtitle = tz.id,
                heroStat = timeHero,
                heroStatLabel = "EXACT LOCAL TIME",
                summary = clockAns,
                keyFacts = listOf(
                    clockAns,
                    "Timezone: ${tz.displayName} (${tz.id})",
                ),
                images = emptyList(),
                news = emptyList(),
                relatedTopics = listOf("Exact Date", "Timezone", "Live Sync"),
                advisorTake = "Clock is synced directly to your tablet — zero web latency.",
                sources = listOf("Device RTC"),
                elapsedMs = 1L,
                isComplete = true,
            )
        }

        val displayTitle = cleanQ.split(" ")
            .filter { it.isNotBlank() }
            .joinToString(" ") { w -> w.replaceFirstChar { it.titlecase(Locale.ROOT) } }
            .ifBlank { query.trim() }

        return RichSearchDossier(
            query = query,
            title = displayTitle,
            subtitle = "Live multi-source scan active",
            heroStat = "LIVE",
            heroStatLabel = "INTEL STREAM",
            summary = "Pulling live intelligence, verified facts, and visual frames for $displayTitle right now.",
            keyFacts = listOf(
                "Querying Wikipedia, Wikimedia Visuals, DuckDuckGo & Google News in parallel.",
                "Visuals load asynchronously in background while narration streams.",
            ),
            images = emptyList(),
            news = emptyList(),
            relatedTopics = emptyList(),
            advisorTake = "",
            sources = listOf("HOPE 100x Web Intel"),
            elapsedMs = 0L,
            isComplete = false,
        )
    }

    /**
     * Executes the 5-source parallel web intelligence search with progressive streaming updates.
     */
    suspend fun searchDossier(
        rawQuery: String,
        onPartial: ((RichSearchDossier) -> Unit)? = null,
    ): RichSearchDossier = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val query = rawQuery.trim()
        if (query.isBlank()) return@withContext buildInstantStarter("HOPE")

        // 1. Instant local clock check
        tryInstantClockAnswer(query)?.let {
            val instant = buildInstantStarter(query)
            onPartial?.invoke(instant)
            return@withContext instant
        }

        // 2. Check 5-minute memory cache
        val cacheKey = query.lowercase(Locale.ROOT)
        synchronized(cacheLock) {
            val hit = cache[cacheKey]
            if (hit != null && start - hit.savedAtMs < CACHE_TTL_MS) {
                onPartial?.invoke(hit.dossier)
                return@withContext hit.dossier
            }
        }

        val topic = cleanTopicQuery(query)
        val starter = buildInstantStarter(query)
        onPartial?.invoke(starter)

        // 3. Parallel 5-source fan-out
        val merged = coroutineScope {
            val wikiSummaryJob = async { fetchWikiRestSummary(topic) }
            val wikiSearchJob = async { fetchWikiSearchWithImages(topic) }
            val commonsJob = async { fetchWikimediaCommonsImages(topic) }
            val ddgJob = async { fetchDuckDuckGoInstant(topic) }
            val newsJob = async { fetchGoogleNewsRss(query) }

            // Emit fast partial update as soon as Wikipedia summary OR DDG finishes!
            val wikiSum = wikiSummaryJob.await()
            if (wikiSum != null && wikiSum.summary.isNotBlank()) {
                val quickPartial = RichSearchDossier(
                    query = query,
                    title = wikiSum.title.ifBlank { starter.title },
                    subtitle = wikiSum.description.ifBlank { "Verified encyclopedia brief" },
                    heroStat = extractHeroStat(wikiSum.summary),
                    heroStatLabel = extractHeroStatLabel(wikiSum.summary),
                    summary = wikiSum.summary,
                    keyFacts = splitIntoCrispFacts(wikiSum.summary, 4),
                    images = wikiSum.imageUrl?.let {
                        listOf(MediaCard(wikiSum.title, it, wikiSum.description.ifBlank { wikiSum.title }, "Wikipedia"))
                    } ?: emptyList(),
                    news = emptyList(),
                    relatedTopics = emptyList(),
                    advisorTake = buildAdvisorTake(topic, wikiSum.summary, emptyList()),
                    sources = listOf("Wikipedia"),
                    elapsedMs = System.currentTimeMillis() - start,
                    isComplete = false,
                )
                onPartial?.invoke(quickPartial)
            }

            val wikiMulti = wikiSearchJob.await()
            val commonsImgs = commonsJob.await()
            val ddg = ddgJob.await()
            val news = newsJob.await()

            assembleDossier(
                query = query,
                topic = topic,
                fallbackTitle = starter.title,
                wikiSum = wikiSum,
                wikiMulti = wikiMulti,
                commonsImgs = commonsImgs,
                ddg = ddg,
                news = news,
                elapsedMs = System.currentTimeMillis() - start,
            )
        }

        synchronized(cacheLock) {
            cache[cacheKey] = CacheEntry(System.currentTimeMillis(), merged)
        }
        onPartial?.invoke(merged)
        merged
    }

    suspend fun searchFormatted(query: String): String = searchDossier(query).formatForChat()

    internal fun cleanTopicQuery(raw: String): String {
        var s = raw.trim()
        val prefixes = listOf(
            "what do we know about ", "tell me about ", "who is ", "who was ",
            "what is ", "what are ", "explain ", "search for ", "search ",
            "find info on ", "info about ", "latest news on ", "latest on ",
            "mujhe batao ", "batao ", "ke baare mein batao ", "kya hai ",
        )
        val lower = s.lowercase(Locale.ROOT)
        for (p in prefixes) {
            if (lower.startsWith(p)) {
                s = s.substring(p.length).trim()
                break
            }
        }
        s = s.replace(Regex("[?!.]+$"), "").trim()
        return s.ifBlank { raw.trim() }
    }

    private data class WikiSummaryRes(
        val title: String,
        val description: String,
        val summary: String,
        val imageUrl: String?,
    )

    private data class WikiMultiRes(
        val bestTitle: String,
        val extracts: List<String>,
        val images: List<MediaCard>,
        val titles: List<String>,
    )

    private data class DdgRes(
        val heading: String,
        val abstractText: String,
        val imageUrl: String?,
        val related: List<String>,
    )

    private fun assembleDossier(
        query: String,
        topic: String,
        fallbackTitle: String,
        wikiSum: WikiSummaryRes?,
        wikiMulti: WikiMultiRes?,
        commonsImgs: List<MediaCard>,
        ddg: DdgRes?,
        news: List<NewsItem>,
        elapsedMs: Long,
    ): RichSearchDossier {
        val bestTitle = wikiSum?.title?.takeIf { it.isNotBlank() }
            ?: ddg?.heading?.takeIf { it.isNotBlank() }
            ?: wikiMulti?.bestTitle?.takeIf { it.isNotBlank() }
            ?: fallbackTitle

        val summary = listOfNotNull(
            wikiSum?.summary?.takeIf { it.length > 40 },
            ddg?.abstractText?.takeIf { it.length > 40 },
            wikiMulti?.extracts?.firstOrNull()?.takeIf { it.length > 30 },
            news.firstOrNull()?.let { "Latest headline: ${it.title} (${it.source})." },
        ).firstOrNull().orEmpty().ifBlank {
            "Live scan completed for $bestTitle. Check the latest updates and related intel panels."
        }

        val subtitle = wikiSum?.description?.takeIf { it.isNotBlank() }
            ?: news.firstOrNull()?.source?.takeIf { it.isNotBlank() }?.let { "Live news & web dossier · $it" }
            ?: "Multi-source live dossier"

        val facts = LinkedHashSet<String>()
        splitIntoCrispFacts(summary, 3).forEach { facts.add(it) }
        wikiMulti?.extracts?.drop(1)?.take(2)?.forEach { ext ->
            splitIntoCrispFacts(ext, 1).forEach { facts.add(it) }
        }
        ddg?.related?.take(3)?.forEach { if (it.length in 15..160) facts.add(it) }
        news.take(2).forEach { n ->
            val line = if (n.source.isNotBlank()) "${n.title} — ${n.source}" else n.title
            facts.add(line)
        }

        // Deduplicated real high-res image gallery (up to 6 images)
        val seenUrls = LinkedHashSet<String>()
        val gallery = ArrayList<MediaCard>()
        fun addImg(card: MediaCard) {
            val u = card.imageUrl.trim()
            if (u.startsWith("http") && !u.endsWith(".svg", ignoreCase = true) && seenUrls.add(u)) {
                gallery.add(card)
            }
        }
        wikiSum?.imageUrl?.let { addImg(MediaCard(bestTitle, it, subtitle, "Wikipedia")) }
        wikiMulti?.images?.forEach { addImg(it) }
        commonsImgs.forEach { addImg(it) }
        ddg?.imageUrl?.let { addImg(MediaCard(bestTitle, it, "Reference", "DuckDuckGo")) }

        val related = LinkedHashSet<String>()
        wikiMulti?.titles?.forEach { if (!it.equals(bestTitle, ignoreCase = true)) related.add(it) }
        ddg?.related?.forEach {
            val head = it.substringBefore(" - ").trim()
            if (head.length in 3..42) related.add(head)
        }

        val sources = ArrayList<String>()
        if (wikiSum != null || wikiMulti != null) sources.add("Wikipedia")
        if (commonsImgs.isNotEmpty()) sources.add("Wikimedia")
        if (ddg != null && (ddg.abstractText.isNotBlank() || ddg.related.isNotEmpty())) sources.add("DuckDuckGo")
        if (news.isNotEmpty()) sources.add("Google News")
        if (sources.isEmpty()) sources.add("Web Intel")

        val heroStat = extractHeroStat(summary + " " + facts.joinToString(" "))
        val heroStatLabel = extractHeroStatLabel(summary + " " + facts.joinToString(" "))
        val advice = buildAdvisorTake(topic, summary, news)

        return RichSearchDossier(
            query = query,
            title = bestTitle,
            subtitle = subtitle,
            heroStat = heroStat,
            heroStatLabel = heroStatLabel,
            summary = summary,
            keyFacts = facts.take(6).toList(),
            images = gallery.take(6),
            news = news.take(4),
            relatedTopics = related.take(5).toList(),
            advisorTake = advice,
            sources = sources,
            elapsedMs = elapsedMs,
            isComplete = true,
        )
    }

    private fun extractHeroStat(text: String): String {
        val yearMatch = Regex("\\b(1[5-9]\\d{2}|20[0-2]\\d)\\b").find(text)
        if (yearMatch != null) return yearMatch.value
        val metricMatch = Regex("\\b(\\d+(?:\\.\\d+)?\\s?(?:billion|million|%|km|GB|MP|Hz|nm))\\b", RegexOption.IGNORE_CASE).find(text)
        if (metricMatch != null) return metricMatch.value.uppercase(Locale.ROOT)
        return SimpleDateFormat("yyyy", Locale.US).format(Date())
    }

    private fun extractHeroStatLabel(text: String): String {
        if (Regex("\\b(1[5-9]\\d{2}|20[0-2]\\d)\\b").containsMatchIn(text)) return "KEY TIMELINE"
        if (Regex("\\b\\d+(?:\\.\\d+)?\\s?(?:billion|million|%|km|GB|MP|Hz|nm)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text)) return "KEY METRIC"
        return "LIVE BRIEFING"
    }

    private fun splitIntoCrispFacts(text: String, limit: Int): List<String> =
        text.replace(Regex("\\s+"), " ")
            .split(Regex("(?<=[.!?])\\s+"))
            .map { it.trim() }
            .filter { it.length >= 22 }
            .take(limit)

    private fun buildAdvisorTake(topic: String, summary: String, news: List<NewsItem>): String = when {
        news.isNotEmpty() -> "Fresh developments are moving fast on $topic — ask me to break down the latest headline or compare key angles."
        summary.length > 180 -> "If you're studying or researching $topic, ask me for a rapid 3-point breakdown or quiz to lock it in fast."
        else -> "Say 'deep dive $topic' or tap any photo card to inspect more angles without leaving Live Mode."
    }

    private fun httpGet(urlStr: String, connectMs: Int = 2200, readMs: Int = 3200): String? = runCatching {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = connectMs
            readTimeout = readMs
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "application/json, application/xml, text/xml, */*")
        }
        try {
            if (conn.responseCode in 200..299) {
                conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } else null
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    private fun encodeUrl(s: String): String = URLEncoder.encode(s, "UTF-8")

    private fun fetchWikiRestSummary(topic: String): WikiSummaryRes? {
        val slug = encodeUrl(topic.replace(" ", "_"))
        val raw = httpGet("https://en.wikipedia.org/api/rest_v1/page/summary/$slug") ?: return null
        return runCatching {
            val obj = json.parseToJsonElement(raw).jsonObject
            val type = obj["type"]?.jsonPrimitive?.contentOrNull.orEmpty()
            if (type == "disambiguation") return null
            val title = obj["title"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val desc = obj["description"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val extract = obj["extract"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val thumb = obj["thumbnail"]?.jsonObject?.get("source")?.jsonPrimitive?.contentOrNull
                ?: obj["originalimage"]?.jsonObject?.get("source")?.jsonPrimitive?.contentOrNull
            if (extract.isBlank()) null else WikiSummaryRes(title, desc, extract, thumb)
        }.getOrNull()
    }

    private fun fetchWikiSearchWithImages(topic: String): WikiMultiRes? {
        val url = "https://en.wikipedia.org/w/api.php?action=query&format=json" +
            "&generator=search&gsrsearch=${encodeUrl(topic)}&gsrlimit=5" +
            "&prop=extracts|pageimages&exintro=1&explaintext=1&exsentences=3" +
            "&piprop=thumbnail&pithumbsize=900"
        val raw = httpGet(url) ?: return null
        return runCatching {
            val root = json.parseToJsonElement(raw).jsonObject
            val pages = root["query"]?.jsonObject?.get("pages")?.jsonObject ?: return null
            val sorted = pages.values.map { it.jsonObject }.sortedBy {
                it["index"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 99
            }
            val extracts = ArrayList<String>()
            val images = ArrayList<MediaCard>()
            val titles = ArrayList<String>()
            var bestTitle = ""
            for (p in sorted) {
                val t = p["title"]?.jsonPrimitive?.contentOrNull.orEmpty()
                if (bestTitle.isBlank() && t.isNotBlank()) bestTitle = t
                if (t.isNotBlank()) titles.add(t)
                val ex = p["extract"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
                if (ex.length > 25) extracts.add(ex)
                val src = p["thumbnail"]?.jsonObject?.get("source")?.jsonPrimitive?.contentOrNull
                if (!src.isNullOrBlank()) {
                    images.add(MediaCard(t.ifBlank { topic }, src, ex.take(100), "Wikipedia"))
                }
            }
            WikiMultiRes(bestTitle, extracts, images, titles)
        }.getOrNull()
    }

    private fun fetchWikimediaCommonsImages(topic: String): List<MediaCard> {
        val url = "https://commons.wikimedia.org/w/api.php?action=query&format=json" +
            "&generator=search&gsrnamespace=6&gsrsearch=${encodeUrl(topic)}&gsrlimit=5" +
            "&prop=imageinfo&iiprop=url|mime&iiurlwidth=800"
        val raw = httpGet(url) ?: return emptyList()
        return runCatching {
            val root = json.parseToJsonElement(raw).jsonObject
            val pages = root["query"]?.jsonObject?.get("pages")?.jsonObject ?: return emptyList()
            val out = ArrayList<MediaCard>()
            for (entry in pages.values) {
                val obj = entry.jsonObject
                val title = obj["title"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    .removePrefix("File:")
                    .substringBeforeLast('.')
                    .replace('_', ' ')
                val infoArr = obj["imageinfo"] as? JsonArray ?: continue
                val info = infoArr.firstOrNull()?.jsonObject ?: continue
                val mime = info["mime"]?.jsonPrimitive?.contentOrNull.orEmpty()
                if (!mime.startsWith("image/") || "svg" in mime) continue
                val thumbUrl = info["thumburl"]?.jsonPrimitive?.contentOrNull
                    ?: info["url"]?.jsonPrimitive?.contentOrNull
                    ?: continue
                out.add(MediaCard(title.ifBlank { topic }, thumbUrl, title, "Wikimedia Commons"))
            }
            out.take(4)
        }.getOrDefault(emptyList())
    }

    private fun fetchDuckDuckGoInstant(topic: String): DdgRes? {
        val url = "https://api.duckduckgo.com/?q=${encodeUrl(topic)}&format=json&no_html=1&skip_disambig=1"
        val raw = httpGet(url) ?: return null
        return runCatching {
            val obj = json.parseToJsonElement(raw).jsonObject
            val heading = obj["Heading"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val abs = obj["AbstractText"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val imgRaw = obj["Image"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val img = when {
                imgRaw.startsWith("http") -> imgRaw
                imgRaw.startsWith("/") -> "https://duckduckgo.com$imgRaw"
                else -> null
            }
            val rel = ArrayList<String>()
            val relArr = obj["RelatedTopics"] as? JsonArray
            relArr?.forEach { el ->
                val o = el as? JsonObject ?: return@forEach
                val txt = o["Text"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
                if (txt.isNotBlank()) rel.add(txt)
            }
            if (abs.isBlank() && rel.isEmpty()) null else DdgRes(heading, abs, img, rel)
        }.getOrNull()
    }

    private fun fetchGoogleNewsRss(query: String): List<NewsItem> {
        val url = "https://news.google.com/rss/search?q=${encodeUrl(query)}&hl=en-IN&gl=IN&ceid=IN:en"
        val xml = httpGet(url) ?: return emptyList()
        return runCatching {
            val items = ArrayList<NewsItem>()
            val itemPat = Pattern.compile("<item>(.*?)</item>", Pattern.DOTALL)
            val titlePat = Pattern.compile("<title>(?:<!\\[CDATA\\[)?(.*?)(?:\\]\\]>)?</title>", Pattern.DOTALL)
            val sourcePat = Pattern.compile("<source[^>]*>(.*?)</source>", Pattern.DOTALL)
            val pubPat = Pattern.compile("<pubDate>(.*?)</pubDate>", Pattern.DOTALL)

            val m = itemPat.matcher(xml)
            while (m.find() && items.size < 4) {
                val block = m.group(1) ?: continue
                val tm = titlePat.matcher(block)
                if (!tm.find()) continue
                val rawTitle = decodeXmlEntities(tm.group(1).orEmpty().trim())
                val sm = sourcePat.matcher(block)
                val src = if (sm.find()) decodeXmlEntities(sm.group(1).orEmpty().trim()) else ""
                val pm = pubPat.matcher(block)
                val pub = if (pm.find()) pm.group(1).orEmpty().trim().take(16) else ""
                val cleanTitle = if (src.isNotBlank() && rawTitle.endsWith(" - $src")) {
                    rawTitle.removeSuffix(" - $src").trim()
                } else rawTitle
                if (cleanTitle.isNotBlank()) {
                    items.add(NewsItem(cleanTitle, src, pub))
                }
            }
            items
        }.getOrDefault(emptyList())
    }

    private fun decodeXmlEntities(s: String): String = s
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&apos;", "'")
        .replace("&#39;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
}
