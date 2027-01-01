package com.phoneuse.agent

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.os.Build
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import android.view.KeyEvent
import com.phoneuse.service.PhoneUseAccessibilityService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * HOPE's Silent Direct-Execution Engine:
 * Completes Boss's requests directly in the background WITHOUT wasting time or battery
 * opening unnecessary apps—unless Boss explicitly says "open the app" or UI work is required.
 */
object DirectActionEngine {
    fun resolveEchoMusicPackage(context: android.content.Context): String? {
        val pm = context.packageManager
        for (pkg in AppMasteryEngine.ECHO_MUSIC_PACKAGES) {
            if (pm.getLaunchIntentForPackage(pkg) != null) return pkg
        }
        return null
    }

    fun triggerDirectEchoMusicPlayIntent(
        context: android.content.Context,
        packageName: String = "",
        query: String = "",
    ): Boolean {
        val pkg = packageName.takeIf { it.isNotBlank() && it in AppMasteryEngine.ECHO_MUSIC_PACKAGES }
            ?: resolveEchoMusicPackage(context)
            ?: return false
        val cleanQ = query.trim()
        if (cleanQ.isNotBlank()) {
            val mediaIntent = android.content.Intent(android.provider.MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
                setPackage(pkg)
                putExtra(android.provider.MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
                putExtra(android.app.SearchManager.QUERY, cleanQ)
                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_NO_ANIMATION)
            }
            if (runCatching { context.startActivity(mediaIntent); true }.getOrDefault(false)) return true
        }
        val launch = context.packageManager.getLaunchIntentForPackage(pkg)?.apply {
            addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_NO_ANIMATION)
        } ?: return false
        return runCatching { context.startActivity(launch); true }.getOrDefault(false)
    }


    data class SystemTelemetry(
        val ramUsedPct: Int,
        val ramUsedMb: Long,
        val ramTotalMb: Long,
        val batteryPct: Int,
        val batteryTempC: Float,
        val charging: Boolean,
        val storageFreeGb: Float,
        val storageTotalGb: Float,
        val networkLabel: String,
        val accessibilityOn: Boolean,
    )

    @SuppressLint("UnspecifiedRegisterReceiverFlag", "MissingPermission")
    fun readTelemetry(context: Context): SystemTelemetry {
        val am = context.getSystemService(ActivityManager::class.java)
        val mi = ActivityManager.MemoryInfo()
        runCatching { am?.getMemoryInfo(mi) }
        val totalMb = (mi.totalMem / (1024L * 1024L)).coerceAtLeast(1L)
        val availMb = (mi.availMem / (1024L * 1024L)).coerceIn(0L, totalMb)
        val usedMb = (totalMb - availMb).coerceAtLeast(0L)
        val ramPct = ((usedMb * 100L) / totalMb).toInt().coerceIn(0, 100)

        val battIntent = runCatching {
            val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(null, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                context.registerReceiver(null, filter)
            }
        }.getOrNull()
        val level = battIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = battIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val battPct = if (level >= 0 && scale > 0) ((level * 100) / scale).coerceIn(0, 100) else 0
        val tempTenths = battIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val tempC = tempTenths / 10f
        val status = battIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL

        val stat = runCatching { StatFs(Environment.getDataDirectory().path) }.getOrNull()
        val freeGb = if (stat != null) (stat.availableBytes / (1024.0 * 1024.0 * 1024.0)).toFloat() else 0f
        val totalGb = if (stat != null) (stat.totalBytes / (1024.0 * 1024.0 * 1024.0)).toFloat() else 0f

        val netLabel = runCatching {
            val cm = context.getSystemService(ConnectivityManager::class.java)
            val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
            when {
                caps == null -> "OFFLINE"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WIFI"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "5G/4G"
                else -> "ONLINE"
            }
        }.getOrDefault("ONLINE")

        return SystemTelemetry(
            ramUsedPct = ramPct,
            ramUsedMb = usedMb,
            ramTotalMb = totalMb,
            batteryPct = battPct,
            batteryTempC = tempC,
            charging = charging,
            storageFreeGb = freeGb,
            storageTotalGb = totalGb,
            networkLabel = netLabel,
            accessibilityOn = PhoneUseAccessibilityService.connected.value,
        )
    }

    fun formatDiagnostics(context: Context): String {
        val t = readTelemetry(context)
        val chg = if (t.charging) " (charging)" else ""
        return buildString {
            appendLine("HOPE System Diagnostics (Xiaomi Pad 6):")
            appendLine("- Battery: ${t.batteryPct}%$chg | Temp: ${String.format(Locale.US, "%.1f", t.batteryTempC)}°C")
            appendLine("- RAM: ${t.ramUsedPct}% used (${t.ramUsedMb}MB / ${t.ramTotalMb}MB)")
            appendLine("- Storage: ${String.format(Locale.US, "%.1f", t.storageFreeGb)}GB free / ${String.format(Locale.US, "%.1f", t.storageTotalGb)}GB")
            appendLine("- Network: ${t.networkLabel} | Accessibility: ${if (t.accessibilityOn) "ACTIVE" else "OFF"}")
            appendLine("- Mood: ${EmotionEngine.state.value.hopeMood.hudLabel} | Memory: ${HopeMemoryStore.compactCount()} facts | Custom Features: ${FeatureForge.features.value.size}")
        }.trimEnd()
    }

    /**
     * Silent background media key dispatch (play/pause/next/previous/stop) — NEVER opens any app UI!
     */
    fun sendBackgroundMediaKey(context: Context, action: String): String {
        val am = context.getSystemService(AudioManager::class.java) ?: return "AudioManager unavailable."
        val keyCode = when (action.lowercase(Locale.US).trim()) {
            "play" -> KeyEvent.KEYCODE_MEDIA_PLAY
            "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE
            "play_pause", "toggle" -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            "next", "skip" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "previous", "prev", "back" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            "stop" -> KeyEvent.KEYCODE_MEDIA_STOP
            else -> return "Unknown background media action: $action"
        }
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        return "Dispatched background media '$action' silently (no app opened)."
    }

    /**
     * Direct song playback intent strictly scoped to YouTube Music ReVanced using
     * MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH so the song starts playing directly!
     */
    fun triggerDirectRevancedPlayIntent(context: Context, revancedPkg: String, query: String): Boolean {
        if (triggerDirectEchoMusicPlayIntent(context, "", query)) return true
        val cleanQ = query.trim()
        if (cleanQ.isEmpty()) return false
        val playIntent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
            setPackage(revancedPkg)
            putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
            putExtra(android.app.SearchManager.QUERY, cleanQ)
            putExtra(MediaStore.EXTRA_MEDIA_TITLE, cleanQ)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        }
        return runCatching {
            context.startActivity(playIntent)
            true
        }.getOrDefault(false)
    }

    /**
     * Silent Study / Focus Shield: silences ringer, lowers media volume gently, zero app UI opened.
     */
    fun activateFocusShield(context: Context, mediaPct: Int = 25): String {
        val am = context.getSystemService(AudioManager::class.java)
        runCatching {
            if (am != null) {
                val maxMedia = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                am.setStreamVolume(AudioManager.STREAM_MUSIC, (maxMedia * mediaPct / 100).coerceIn(0, maxMedia), 0)
                am.ringerMode = AudioManager.RINGER_MODE_VIBRATE
            }
        }
        return "Focus Shield armed silently: ringer set to vibrate, media volume at $mediaPct%."
    }

    /** Silent clipboard read/write/clear without switching apps. */
    fun clipboardAction(context: Context, action: String, text: String = ""): String {
        val cm = context.getSystemService(ClipboardManager::class.java) ?: return "Clipboard unavailable."
        return when (action.lowercase(Locale.US).trim()) {
            "read", "get" -> {
                val clip = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
                if (clip.isNullOrBlank()) "Clipboard is empty." else "Clipboard: ${clip.take(600)}"
            }
            "write", "copy", "set" -> {
                if (text.isBlank()) return "Nothing to copy."
                cm.setPrimaryClip(ClipData.newPlainText("HOPE", text))
                "Copied to clipboard silently."
            }
            "clear" -> {
                cm.setPrimaryClip(ClipData.newPlainText("HOPE", ""))
                "Clipboard cleared."
            }
            else -> "Unsupported clipboard action: $action"
        }
    }

    /**
     * Direct Live Web Intel (NO Chrome opening!): queries DuckDuckGo Instant Answer + Wikipedia summary
     * cleanly over OkHttp so HOPE can search the internet and answer Boss directly in Live Mode & HUD.
     */
    suspend fun webSearchInstant(http: OkHttpClient, rawQuery: String): String = withContext(Dispatchers.IO) {
        val query = rawQuery.trim()
        if (query.isBlank()) return@withContext "Empty search query."
        val encoded = URLEncoder.encode(query, "UTF-8")
        val results = ArrayList<String>()

        // Source 1: DuckDuckGo Instant Answer API
        runCatching {
            val req = Request.Builder()
                .url("https://api.duckduckgo.com/?q=$encoded&format=json&no_html=1&skip_disambig=1")
                .header("User-Agent", "HOPE/1.0 (Android)")
                .build()
            http.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val body = resp.body.string()
                    val obj = Json.parseToJsonElement(body).jsonObject
                    val heading = obj["Heading"]?.jsonPrimitive?.content.orEmpty()
                    val abs = obj["AbstractText"]?.jsonPrimitive?.content.orEmpty()
                    val ans = obj["Answer"]?.jsonPrimitive?.content.orEmpty()
                    if (ans.isNotBlank()) results.add("Direct Answer: $ans")
                    if (abs.isNotBlank()) results.add(if (heading.isNotBlank()) "$heading: $abs" else abs)
                    if (results.isEmpty()) {
                        val related = obj["RelatedTopics"]?.jsonArray.orEmpty().take(3)
                        for (item in related) {
                            val t = item.jsonObject["Text"]?.jsonPrimitive?.content
                            if (!t.isNullOrBlank()) results.add("- $t")
                        }
                    }
                }
            }
        }

        // Source 2: Wikipedia Search + Summary fallback
        if (results.isEmpty()) {
            runCatching {
                val searchReq = Request.Builder()
                    .url("https://en.wikipedia.org/w/api.php?action=opensearch&search=$encoded&limit=2&namespace=0&format=json")
                    .header("User-Agent", "HOPE/1.0 (Android)")
                    .build()
                var title: String? = null
                http.newCall(searchReq).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val arr = Json.parseToJsonElement(resp.body.string()).jsonArray
                        if (arr.size >= 2) {
                            title = arr[1].jsonArray.firstOrNull()?.jsonPrimitive?.content
                        }
                    }
                }
                if (!title.isNullOrBlank()) {
                    val sumReq = Request.Builder()
                        .url("https://en.wikipedia.org/api/rest_v1/page/summary/${URLEncoder.encode(title.replace(' ', '_'), "UTF-8")}")
                        .header("User-Agent", "HOPE/1.0 (Android)")
                        .build()
                    http.newCall(sumReq).execute().use { resp ->
                        if (resp.isSuccessful) {
                            val obj = Json.parseToJsonElement(resp.body.string()).jsonObject
                            val extract = obj["extract"]?.jsonPrimitive?.content.orEmpty()
                            if (extract.isNotBlank()) results.add("$title: ${extract.take(650)}")
                        }
                    }
                }
            }
        }

        if (results.isEmpty()) {
            "Instant web lookup returned no direct abstract for '$query'. Answer from knowledge or offer to open a browser only if Boss wants."
        } else {
            "WEB_INTEL('$query'):\n${results.joinToString("\n").take(1400)}"
        }
    }

    /** Instant tactical briefing for Boss (time, date, diagnostics, Kota weather/lookup, memory & mood). */
    suspend fun buildBriefing(context: Context, http: OkHttpClient): String {
        val now = SimpleDateFormat("EEEE, dd MMM yyyy · hh:mm a", Locale.US).format(Date())
        val diag = formatDiagnostics(context)
        val weather = runCatching { webSearchInstant(http, "Kota Rajasthan weather") }.getOrDefault("")
        return buildString {
            appendLine("=== HOPE BRIEFING FOR BOSS ===")
            appendLine("Time: $now")
            appendLine(diag)
            if (weather.startsWith("WEB_INTEL")) {
                appendLine()
                appendLine(weather.take(360))
            }
            appendLine()
            appendLine("Taught Workflows: ${AdaptiveBrain.badgeText()}")
        }.trimEnd()
    }

    /** On-device exact math calculator (zero Calculator app opening!). */
    fun evaluateMath(rawExpr: String): String {
        val expr = rawExpr.replace("×", "*").replace("÷", "/").replace(",", "").trim()
        if (expr.isBlank()) return "Empty expression."
        return runCatching {
            val value = MathParser(expr).parse()
            val formatted = if (value == value.toLong().toDouble()) value.toLong().toString()
            else String.format(Locale.US, "%.6f", value).trimEnd('0').trimEnd('.')
            "$expr = $formatted"
        }.getOrElse { "Could not evaluate '$rawExpr': ${it.message}" }
    }

    private class MathParser(private val s: String) {
        private var pos = -1
        private var ch = 0

        fun parse(): Double {
            nextChar()
            val x = parseExpression()
            if (pos < s.length) throw IllegalArgumentException("Unexpected '${ch.toChar()}'")
            return x
        }

        private fun nextChar() {
            ch = if (++pos < s.length) s[pos].code else -1
        }

        private fun eat(charToEat: Int): Boolean {
            while (ch == ' '.code) nextChar()
            if (ch == charToEat) {
                nextChar()
                return true
            }
            return false
        }

        private fun parseExpression(): Double {
            var x = parseTerm()
            while (true) {
                x = when {
                    eat('+'.code) -> x + parseTerm()
                    eat('-'.code) -> x - parseTerm()
                    else -> return x
                }
            }
        }

        private fun parseTerm(): Double {
            var x = parseFactor()
            while (true) {
                x = when {
                    eat('*'.code) -> x * parseFactor()
                    eat('/'.code) -> x / parseFactor()
                    eat('%'.code) -> x % parseFactor()
                    else -> return x
                }
            }
        }

        private fun parseFactor(): Double {
            if (eat('+'.code)) return parseFactor()
            if (eat('-'.code)) return -parseFactor()
            var x: Double
            val startPos = pos
            if (eat('('.code)) {
                x = parseExpression()
                if (!eat(')'.code)) throw IllegalArgumentException("Missing ')'")
            } else if ((ch in '0'.code..'9'.code) || ch == '.'.code) {
                while ((ch in '0'.code..'9'.code) || ch == '.'.code) nextChar()
                x = s.substring(startPos, pos).toDouble()
            } else if (ch in 'a'.code..'z'.code || ch in 'A'.code..'Z'.code) {
                while (ch in 'a'.code..'z'.code || ch in 'A'.code..'Z'.code) nextChar()
                val func = s.substring(startPos, pos).lowercase(Locale.US)
                x = parseFactor()
                x = when (func) {
                    "sqrt" -> sqrt(x)
                    "sin" -> sin(Math.toRadians(x))
                    "cos" -> cos(Math.toRadians(x))
                    "ln" -> ln(x)
                    "log" -> log10(x)
                    else -> throw IllegalArgumentException("Unknown function $func")
                }
            } else {
                throw IllegalArgumentException("Unexpected char")
            }
            if (eat('^'.code)) x = x.pow(parseFactor())
            return x
        }
    }
}
