package com.phoneuse.agent

import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.provider.AlarmClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * HOPE v21 Lightning-Fast Local Command Router.
 * - Caches installed apps in memory for <2ms app open & close resolution.
 * - Strictly routes music playback to Echo Music (echo.music.iad1tya).
 * - Preserves exact v19 ParsedIntent & ExecutionResult signatures.
 */
object LocalCommandRouter {

    data class ExecutionResult(
        val commandName: String,
        val reply: String,
        val elapsedMs: Long,
        val stayInApp: Boolean = false,
    )

    sealed class ParsedIntent {
        data class OpenApp(val appQuery: String) : ParsedIntent()
        data class CloseApp(val appQuery: String) : ParsedIntent()
        data class PlaySongRevanced(val query: String) : ParsedIntent() // Routes strictly to Echo Music
        data class MediaKey(val action: String) : ParsedIntent()
        data class Torch(val on: Boolean) : ParsedIntent()
        data class VolumePercent(val percent: Int) : ParsedIntent()
        data class VolumeStep(val up: Boolean) : ParsedIntent()
        data class Ringer(val mode: String) : ParsedIntent()
        data class SetTimer(val seconds: Int, val label: String) : ParsedIntent()
        data class SetAlarm(val hour: Int, val minute: Int, val label: String) : ParsedIntent()
        data class MathCalc(val expression: String) : ParsedIntent()
        data class FocusShield(val mediaPct: Int) : ParsedIntent()
        data class QuickGoogleSearch(val query: String) : ParsedIntent()
        data object SystemStatus : ParsedIntent()
        data object ReadClipboard : ParsedIntent()
    }

    private val MULTI_STEP_JOINERS = listOf(" and then ", " then ", " aur phir ", " uske baad ")
    private val OPEN_APP_PREFIX = Regex("^(?:open|launch|start|kholo|khol)\\s+(.+)$", RegexOption.IGNORE_CASE)
    private val OPEN_APP_SUFFIX = Regex("^(.+?)\\s+(?:kholo|khol|open karo|chalao)$", RegexOption.IGNORE_CASE)
    private val CLOSE_APP_REGEX = Regex("^(?:close|exit|minimize|band karo|band kar)\\s+(.+)$", RegexOption.IGNORE_CASE)
    private val PLAY_SONG_REGEX = Regex("^(?:play|bajao|chala do)\\s+(.+?)(?:\\s+(?:on|in|pe)\\s+(?:echo|echo music|music))?$", RegexOption.IGNORE_CASE)
    private val VOLUME_PCT_REGEX = Regex("volume\\s+(?:to\\s+)?(\\d{1,3})\\s*%?", RegexOption.IGNORE_CASE)
    private val TIMER_REGEX = Regex("timer\\s+(?:for\\s+)?(\\d+)\\s*(sec|second|seconds|min|minute|minutes|hr|hour|hours)", RegexOption.IGNORE_CASE)
    private val ALARM_REGEX = Regex("alarm\\s+(?:for\\s+|at\\s+)?(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?", RegexOption.IGNORE_CASE)
    private val CALC_PREFIX_REGEX = Regex("^(?:calc|calculate|what is)\\s+([0-9.+\\-*/x×÷()^\\s]+)$", RegexOption.IGNORE_CASE)
    private val PURE_MATH_REGEX = Regex("^[0-9.\\s()+\\-*/x×÷^]+$")
    private val GOOGLE_SEARCH_REGEX = Regex("^(?:google|search google for|search web for|google pe search karo)\\s+(.+)$", RegexOption.IGNORE_CASE)

    // Fast in-memory app cache for zero-lag app opening (<2ms lookup)
    private val cachedAppList = ConcurrentHashMap<String, String>()
    @Volatile private var cacheUpdatedMs: Long = 0L

    fun parse(text: String): ParsedIntent? {
        val trimmed = text.trim()
        if (trimmed.isBlank()) return null
        val lower = trimmed.lowercase(Locale.ROOT)
        if (MULTI_STEP_JOINERS.any { it in lower }) return null

        GOOGLE_SEARCH_REGEX.find(trimmed)?.let {
            return ParsedIntent.QuickGoogleSearch(it.groupValues[1].trim())
        }

        if (lower in setOf("pause", "pause music", "resume", "play music", "next song", "skip song", "previous song")) {
            val act = when {
                "pause" in lower -> "pause"
                "next" in lower || "skip" in lower -> "next"
                "prev" in lower -> "previous"
                else -> "play"
            }
            return ParsedIntent.MediaKey(act)
        }

        if ("flashlight" in lower || "torch" in lower) {
            val off = "off" in lower || "band" in lower
            return ParsedIntent.Torch(!off)
        }

        VOLUME_PCT_REGEX.find(lower)?.let { m ->
            val pct = m.groupValues[1].toIntOrNull()?.coerceIn(0, 100)
            if (pct != null) return ParsedIntent.VolumePercent(pct)
        }
        if (lower in setOf("volume up", "louder", "awaz badhao")) return ParsedIntent.VolumeStep(true)
        if (lower in setOf("volume down", "quieter", "awaz kam karo")) return ParsedIntent.VolumeStep(false)

        if (lower in setOf("silent mode", "mute phone", "vibrate mode", "normal ringer")) {
            val mode = when {
                "vibrate" in lower -> "vibrate"
                "normal" in lower -> "normal"
                else -> "silent"
            }
            return ParsedIntent.Ringer(mode)
        }

        if ("focus shield" in lower || "study mode" in lower) return ParsedIntent.FocusShield(0)
        if (lower in setOf("system status", "battery status", "diagnostics", "ram status")) return ParsedIntent.SystemStatus
        if (lower in setOf("read clipboard", "clipboard")) return ParsedIntent.ReadClipboard

        TIMER_REGEX.find(lower)?.let { m ->
            val n = m.groupValues[1].toIntOrNull() ?: 0
            val unit = m.groupValues[2]
            val mult = when {
                unit.startsWith("h") -> 3600
                unit.startsWith("m") -> 60
                else -> 1
            }
            if (n > 0) return ParsedIntent.SetTimer(n * mult, "HOPE Timer")
        }

        ALARM_REGEX.find(lower)?.let { m ->
            var h = m.groupValues[1].toIntOrNull() ?: return@let
            val min = m.groupValues[2].toIntOrNull() ?: 0
            val ampm = m.groupValues[3]
            if (ampm == "pm" && h in 1..11) h += 12
            if (ampm == "am" && h == 12) h = 0
            if (h in 0..23 && min in 0..59) return ParsedIntent.SetAlarm(h, min, "HOPE Alarm")
        }

        CALC_PREFIX_REGEX.find(trimmed)?.let { m ->
            return ParsedIntent.MathCalc(m.groupValues[1].trim())
        }
        if (PURE_MATH_REGEX.matches(trimmed) && trimmed.any { it in "+-*/x×÷^" }) {
            return ParsedIntent.MathCalc(trimmed)
        }

        PLAY_SONG_REGEX.find(trimmed)?.let { m ->
            val q = m.groupValues[1].trim()
            if (q.isNotBlank()) return ParsedIntent.PlaySongRevanced(q)
        }

        CLOSE_APP_REGEX.find(trimmed)?.let { m ->
            return ParsedIntent.CloseApp(m.groupValues[1].trim())
        }

        OPEN_APP_PREFIX.find(trimmed)?.let { m ->
            return ParsedIntent.OpenApp(m.groupValues[1].trim())
        }
        OPEN_APP_SUFFIX.find(trimmed)?.let { m ->
            return ParsedIntent.OpenApp(m.groupValues[1].trim())
        }
        return null
    }

    suspend fun loadInstalledAppsFast(context: Context): List<Pair<String, String>> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (cachedAppList.isNotEmpty() && now - cacheUpdatedMs < 120_000L) {
            return@withContext cachedAppList.entries.map { it.key to it.value }
        }
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN, null).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = runCatching { pm.queryIntentActivities(mainIntent, 0) }.getOrDefault(emptyList())
        val list = resolved.mapNotNull { ri ->
            val pkg = ri.activityInfo?.packageName ?: return@mapNotNull null
            val label = ri.loadLabel(pm)?.toString()?.trim().orEmpty()
            if (label.isBlank()) null else label to pkg
        }
        cachedAppList.clear()
        list.forEach { (label, pkg) -> cachedAppList[label] = pkg }
        cacheUpdatedMs = now
        list
    }

    internal fun resolveSingleAppPackage(query: String, apps: List<Pair<String, String>>): String? {
        val q = query.trim().lowercase(Locale.ROOT)
        if (q.isBlank()) return null
        if (q in setOf("echo", "echo music", "music", "music player")) {
            for (pkg in AppMasteryEngine.ECHO_MUSIC_PACKAGES) {
                if (apps.any { it.second == pkg }) return pkg
            }
        }
        return apps.firstOrNull { it.first.equals(q, ignoreCase = true) }?.second
            ?: apps.firstOrNull { it.first.lowercase(Locale.ROOT).startsWith(q) }?.second
            ?: apps.firstOrNull { it.first.lowercase(Locale.ROOT).contains(q) }?.second
            ?: apps.firstOrNull { it.second.lowercase(Locale.ROOT).contains(q) }?.second
    }

    fun launchFastZeroAnim(context: Context, packageName: String): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        return runCatching { context.startActivity(intent); true }.getOrDefault(false)
    }

    fun setTorch(context: Context, on: Boolean): String = runCatching {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            ?: return "Flashlight service unavailable."
        val id = cm.cameraIdList.firstOrNull() ?: return "No flash hardware detected."
        cm.setTorchMode(id, on)
        if (on) "Flashlight ON, Boss." else "Flashlight OFF, Boss."
    }.getOrElse { "Flashlight error: ${it.message}" }

    suspend fun tryExecute(context: Context, text: String): ExecutionResult? = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val intent = parse(text) ?: return@withContext null

        val result = when (intent) {
            is ParsedIntent.PlaySongRevanced -> {
                val ok = DirectActionEngine.triggerDirectEchoMusicPlayIntent(context, "", intent.query)
                val msg = if (ok) {
                    "Playing '${intent.query}' on Echo Music, Boss."
                } else {
                    "Echo Music (echo.music.iad1tya) was not found. Install it from GitHub EchoMusicApp/Echo-Music."
                }
                ExecutionResult("play_echo_music", msg, System.currentTimeMillis() - start, stayInApp = false)
            }
            is ParsedIntent.OpenApp -> {
                val apps = loadInstalledAppsFast(context)
                val pkg = resolveSingleAppPackage(intent.appQuery, apps)
                if (pkg != null && launchFastZeroAnim(context, pkg)) {
                    ExecutionResult("open_app", "Opened ${intent.appQuery} instantly.", System.currentTimeMillis() - start, stayInApp = false)
                } else {
                    return@withContext null
                }
            }
            is ParsedIntent.CloseApp -> {
                val home = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_HOME)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                }
                runCatching { context.startActivity(home) }
                ExecutionResult("close_app", "Minimized ${intent.appQuery} and returned to Home.", System.currentTimeMillis() - start, stayInApp = false)
            }
            is ParsedIntent.QuickGoogleSearch -> {
                val report = GoogleWebIntelEngine.search(intent.query)
                ExecutionResult("google_search", report.formatForHope(), System.currentTimeMillis() - start, stayInApp = true)
            }
            is ParsedIntent.MediaKey -> {
                val msg = DirectActionEngine.sendBackgroundMediaKey(context, intent.action)
                ExecutionResult("media_key", msg, System.currentTimeMillis() - start, stayInApp = true)
            }
            is ParsedIntent.Torch -> {
                val msg = setTorch(context, intent.on)
                ExecutionResult("torch", msg, System.currentTimeMillis() - start, stayInApp = true)
            }
            is ParsedIntent.VolumePercent -> {
                val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                if (am != null) {
                    val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, (max * intent.percent) / 100, 0)
                }
                ExecutionResult("volume", "Volume set to ${intent.percent}%.", System.currentTimeMillis() - start, stayInApp = true)
            }
            is ParsedIntent.VolumeStep -> {
                val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                val dir = if (intent.up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
                am?.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, 0)
                ExecutionResult("volume_step", if (intent.up) "Volume up." else "Volume down.", System.currentTimeMillis() - start, stayInApp = true)
            }
            is ParsedIntent.Ringer -> {
                val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                val mode = when (intent.mode) {
                    "vibrate" -> AudioManager.RINGER_MODE_VIBRATE
                    "normal" -> AudioManager.RINGER_MODE_NORMAL
                    else -> AudioManager.RINGER_MODE_SILENT
                }
                runCatching { am?.ringerMode = mode }
                ExecutionResult("ringer", "Ringer set to ${intent.mode}.", System.currentTimeMillis() - start, stayInApp = true)
            }
            is ParsedIntent.SetTimer -> {
                val i = Intent(AlarmClock.ACTION_SET_TIMER).apply {
                    putExtra(AlarmClock.EXTRA_LENGTH, intent.seconds)
                    putExtra(AlarmClock.EXTRA_MESSAGE, intent.label)
                    putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                runCatching { context.startActivity(i) }
                ExecutionResult("timer", "Timer set for ${intent.seconds}s.", System.currentTimeMillis() - start, stayInApp = true)
            }
            is ParsedIntent.SetAlarm -> {
                val i = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                    putExtra(AlarmClock.EXTRA_HOUR, intent.hour)
                    putExtra(AlarmClock.EXTRA_MINUTES, intent.minute)
                    putExtra(AlarmClock.EXTRA_MESSAGE, intent.label)
                    putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                runCatching { context.startActivity(i) }
                ExecutionResult("alarm", "Alarm set for %02d:%02d, Boss.".format(intent.hour, intent.minute), System.currentTimeMillis() - start, stayInApp = true)
            }
            is ParsedIntent.MathCalc -> {
                val ans = DirectActionEngine.evaluateMath(intent.expression)
                ExecutionResult("math", "${intent.expression} = $ans", System.currentTimeMillis() - start, stayInApp = true)
            }
            is ParsedIntent.FocusShield -> {
                val msg = DirectActionEngine.activateFocusShield(context, intent.mediaPct)
                ExecutionResult("focus_shield", msg, System.currentTimeMillis() - start, stayInApp = true)
            }
            ParsedIntent.SystemStatus -> {
                ExecutionResult("system_status", DirectActionEngine.formatDiagnostics(context), System.currentTimeMillis() - start, stayInApp = true)
            }
            ParsedIntent.ReadClipboard -> {
                ExecutionResult("clipboard", DirectActionEngine.clipboardAction(context, "read"), System.currentTimeMillis() - start, stayInApp = true)
            }
        }
        result
    }
}
