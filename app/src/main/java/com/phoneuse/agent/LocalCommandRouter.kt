package com.phoneuse.agent

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.SystemClock
import android.provider.AlarmClock
import com.phoneuse.service.PhoneUseAccessibilityService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Phase 1 Speed Foundation: On-device Zero-LLM Local Command Router.
 * - Executes simple deterministic commands (open app, torch/flashlight, volume, mute/vibrate/ring,
 *   silent media play/pause/next/prev, ReVanced song playback, timer, alarm, math, battery/RAM status,
 *   focus shield, clipboard read) locally in < 500 ms with ZERO cloud LLM call (works offline too!).
 * - HARD RULE 4 GUARANTEE: Strictly refuses ANY command mentioning payments, sending messages,
 *   deletions, security settings, or multi-step conjunctions—routing them to the full agent loop.
 */
object LocalCommandRouter {

    sealed class ParsedIntent {
        data class OpenApp(val appQuery: String) : ParsedIntent()
        data class Torch(val on: Boolean) : ParsedIntent()
        data class VolumePercent(val percent: Int) : ParsedIntent()
        data class VolumeStep(val up: Boolean) : ParsedIntent()
        data class Ringer(val mode: String) : ParsedIntent() // "silent", "vibrate", "normal"
        data class MediaKey(val action: String) : ParsedIntent()
        data class PlaySongRevanced(val query: String) : ParsedIntent()
        data class SetTimer(val seconds: Int, val label: String) : ParsedIntent()
        data class SetAlarm(val hour: Int, val minute: Int, val label: String) : ParsedIntent()
        data class MathCalc(val expression: String) : ParsedIntent()
        data object SystemStatus : ParsedIntent()
        data class FocusShield(val mediaPct: Int) : ParsedIntent()
        data object ReadClipboard : ParsedIntent()
    }

    data class ExecutionResult(
        val commandName: String,
        val reply: String,
        val elapsedMs: Long,
        val stayInApp: Boolean = false,
    )

    private val MULTI_STEP_JOINERS = listOf(
        " and ", " then ", " after ", " aur ", " fir ", " phir ", " uske baad ", " & ", ";",
    )

    private val OPEN_APP_PREFIX = Regex(
        "^(?:please\\s+)?(?:open|launch|start|kholo|khol\\s+do|khol|chalu\\s+karo|chalu\\s+kar)\\s+(.+)$",
        RegexOption.IGNORE_CASE,
    )
    private val OPEN_APP_SUFFIX = Regex(
        "^(.+?)\\s+(?:kholo|khol\\s+do|khol|open\\s+karo|open\\s+kar|chalu\\s+karo)$",
        RegexOption.IGNORE_CASE,
    )
    private val PLAY_SONG_REGEX = Regex(
        "^(?:please\\s+)?(?:play|chalao|bajao|gaana\\s+chalao|song\\s+chalao)\\s+(.+)$",
        RegexOption.IGNORE_CASE,
    )
    private val VOLUME_PCT_REGEX = Regex(
        "\\b(?:volume|awaz|aawaz|sound)\\b.*?(\\d{1,3})\\s*%?",
        RegexOption.IGNORE_CASE,
    )
    private val TIMER_REGEX = Regex(
        "\\btimer\\b.*?(\\d{1,3})\\s*(hours?|hrs?|hr|h|minutes?|mins?|min|m|seconds?|secs?|sec|s|ghante|minute|second)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val ALARM_REGEX = Regex(
        "\\balarm\\b.*?(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm|a\\.m\\.|p\\.m\\.|baje)?\\b",
        RegexOption.IGNORE_CASE,
    )
    private val CALC_PREFIX_REGEX = Regex(
        "^(?:calculate|calc|solve|compute|what\\s+is|kitna\\s+hota\\s+hai)\\s+(.+)$",
        RegexOption.IGNORE_CASE,
    )
    private val PURE_MATH_REGEX = Regex(
        "^(?:sqrt\\s*)?[0-9(][0-9+\\-*/^%.()\\s]*(?:[+\\-*/^%])[0-9+\\-*/^%.()\\s]*$",
        RegexOption.IGNORE_CASE,
    )

    /**
     * Pure deterministic parser (unit-testable on JVM without Android Context).
     * Returns null for complex, ambiguous, conversational, or risky commands so the full agent handles them.
     */
    fun parse(rawText: String): ParsedIntent? {
        val text = rawText.trim().replace(Regex("\\s+"), " ")
        if (text.length < 2 || text.length > 90) return null
        val lower = text.lowercase(Locale.US)

        // HARD RULE 4: Never shortcut payments, sending messages, deleting anything, or security settings.
        if (SensitiveDataFilter.isRiskyActionText(lower) || !SensitiveDataFilter.isSafeToStore(text)) {
            return null
        }

        // Never shortcut multi-step commands — let the full planner chain them safely.
        if (MULTI_STEP_JOINERS.any { it in " $lower " }) return null

        // 1. Flashlight / Torch
        if (lower.contains("torch") || lower.contains("flashlight") || lower.contains("flash light")) {
            val turnOff = lower.contains("off") || lower.contains("band") || lower.contains("close") || lower.contains("stop")
            val turnOn = lower.contains("on") || lower.contains("jalao") || lower.contains("chalu") || lower.contains("start")
            if (turnOff && !turnOn) return ParsedIntent.Torch(false)
            if (turnOn && !turnOff) return ParsedIntent.Torch(true)
        }

        // 2. Ringer modes (mute / silent / vibrate / ring)
        if (lower in setOf("mute", "silent", "silent mode", "mute phone", "mute tablet", "mute karo", "silent karo")) {
            return ParsedIntent.Ringer("silent")
        }
        if (lower in setOf("vibrate", "vibrate mode", "vibration on", "vibrate karo")) {
            return ParsedIntent.Ringer("vibrate")
        }
        if (lower in setOf("unmute", "ring mode", "sound on", "unmute karo")) {
            return ParsedIntent.Ringer("normal")
        }

        // 3. Volume controls
        VOLUME_PCT_REGEX.find(lower)?.let { m ->
            val pct = m.groupValues[1].toIntOrNull()
            if (pct != null && pct in 0..100) return ParsedIntent.VolumePercent(pct)
        }
        if (lower.contains("volume") || lower.contains("awaz") || lower.contains("aawaz")) {
            if (lower.contains("max") || lower.contains("full")) return ParsedIntent.VolumePercent(100)
            if (lower.contains("mute") || lower.contains("zero")) return ParsedIntent.VolumePercent(0)
            if (lower.contains("up") || lower.contains("increase") || lower.contains("badhao") || lower.contains("zyada")) {
                return ParsedIntent.VolumeStep(up = true)
            }
            if (lower.contains("down") || lower.contains("decrease") || lower.contains("kam") || lower.contains("lower")) {
                return ParsedIntent.VolumeStep(up = false)
            }
        }

        // 4. Silent background media keys (NO app opened!)
        when (lower) {
            "pause", "pause music", "pause song", "music pause", "gaana roko", "pause karo" -> return ParsedIntent.MediaKey("pause")
            "resume", "resume music", "play music", "resume song", "play pause" -> return ParsedIntent.MediaKey("play_pause")
            "next", "next song", "next track", "skip", "skip song", "agla gaana" -> return ParsedIntent.MediaKey("next")
            "previous", "prev", "previous song", "last song", "pichla gaana" -> return ParsedIntent.MediaKey("previous")
            "stop music", "stop song", "gaana band karo" -> return ParsedIntent.MediaKey("stop")
        }

        // 5. Timer
        TIMER_REGEX.find(lower)?.let { m ->
            val qty = m.groupValues[1].toIntOrNull() ?: return@let
            val unit = m.groupValues[2].lowercase(Locale.US)
            val secs = when {
                unit.startsWith("h") || unit.startsWith("gh") -> qty * 3600
                unit.startsWith("m") -> qty * 60
                else -> qty
            }
            if (secs in 1..86400) return ParsedIntent.SetTimer(secs, "HOPE Timer")
        }

        // 6. Alarm
        ALARM_REGEX.find(lower)?.let { m ->
            var hour = m.groupValues[1].toIntOrNull() ?: return@let
            val min = m.groupValues[2].toIntOrNull() ?: 0
            val ampm = m.groupValues[3].lowercase(Locale.US)
            if (ampm.startsWith("p") && hour in 1..11) hour += 12
            if (ampm.startsWith("a") && hour == 12) hour = 0
            if (hour in 0..23 && min in 0..59) return ParsedIntent.SetAlarm(hour, min, "HOPE Alarm")
        }

        // 7. System diagnostics / battery / RAM / storage
        if (lower.contains("battery") || lower.contains("ram status") || lower.contains("ram usage") ||
            lower.contains("system diagnostics") || lower.contains("device status") || lower.contains("storage left")
        ) {
            if (!lower.contains("open") && !lower.contains("settings")) return ParsedIntent.SystemStatus
        }

        // 8. Focus / Study shield
        if (lower in setOf("focus mode", "study mode", "clat study mode", "focus shield", "padhai mode")) {
            return ParsedIntent.FocusShield(25)
        }

        // 9. Clipboard read
        if (lower in setOf("read clipboard", "what is on my clipboard", "clipboard", "paste what i copied")) {
            return ParsedIntent.ReadClipboard
        }

        // 10. Quick math (pure arithmetic/trig/sqrt)
        CALC_PREFIX_REGEX.find(text)?.let { m ->
            val expr = m.groupValues[1].trim().trimEnd('?')
            if (expr.any { it.isDigit() } && expr.any { it in "+-*/^%" || expr.lowercase(Locale.US).startsWith("sqrt") }) {
                return ParsedIntent.MathCalc(expr)
            }
        }
        if (PURE_MATH_REGEX.matches(text)) {
            return ParsedIntent.MathCalc(text)
        }

        // 11. Play specific song -> strictly YouTube Music ReVanced
        PLAY_SONG_REGEX.find(text)?.let { m ->
            val q = m.groupValues[1].trim()
            if (q.length in 2..60 && !q.lowercase(Locale.US).startsWith("game")) {
                return ParsedIntent.PlaySongRevanced(q)
            }
        }

        // 12. Open app (single app name only, <= 4 words)
        val appCandidate = OPEN_APP_PREFIX.find(text)?.groupValues?.getOrNull(1)?.trim()
            ?: OPEN_APP_SUFFIX.find(text)?.groupValues?.getOrNull(1)?.trim()
        if (!appCandidate.isNullOrBlank()) {
            val words = appCandidate.split(Regex("\\s+"))
            val badTargets = setOf("it", "this", "that", "link", "page", "file", "photo", "image", "chat", "message", "email", "notification")
            if (words.size in 1..4 && appCandidate.lowercase(Locale.US) !in badTargets && !appCandidate.contains("http")) {
                return ParsedIntent.OpenApp(appCandidate)
            }
        }

        return null
    }

    /**
     * Attempts ultra-fast on-device execution (< 500 ms) without calling any cloud AI model.
     * Returns null if the command cannot be resolved cleanly locally (falling back transparently to the agent).
     */
    suspend fun tryExecute(context: Context, rawText: String): ExecutionResult? {
        val intent = parse(rawText) ?: return null
        val startNs = SystemClock.elapsedRealtimeNanos()

        val outcome: Pair<String, Boolean>? = withContext(Dispatchers.IO) {
            when (intent) {
                is ParsedIntent.Torch -> {
                    val msg = setTorch(context, intent.on)
                    msg to false
                }
                is ParsedIntent.VolumePercent -> {
                    val am = context.getSystemService(AudioManager::class.java)
                    if (am == null) null else {
                        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                        val level = (max * intent.percent / 100).coerceIn(0, max)
                        am.setStreamVolume(AudioManager.STREAM_MUSIC, level, 0)
                        "Media volume set to ${intent.percent}%, Boss." to false
                    }
                }
                is ParsedIntent.VolumeStep -> {
                    val am = context.getSystemService(AudioManager::class.java)
                    if (am == null) null else {
                        val dir = if (intent.up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
                        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, 0)
                        (if (intent.up) "Volume turned up, Boss." else "Volume turned down, Boss.") to false
                    }
                }
                is ParsedIntent.Ringer -> {
                    val am = context.getSystemService(AudioManager::class.java)
                    if (am == null) null else {
                        val ok = runCatching {
                            am.ringerMode = when (intent.mode) {
                                "silent" -> AudioManager.RINGER_MODE_SILENT
                                "vibrate" -> AudioManager.RINGER_MODE_VIBRATE
                                else -> AudioManager.RINGER_MODE_NORMAL
                            }
                            true
                        }.getOrDefault(false)
                        if (ok) "Ringer switched to ${intent.mode}, Boss." to false else null
                    }
                }
                is ParsedIntent.MediaKey -> {
                    DirectActionEngine.sendBackgroundMediaKey(context, intent.action) to false
                }
                is ParsedIntent.PlaySongRevanced -> {
                    val apps = loadInstalledAppsFast(context)
                    val pkg = resolveRevancedMusicPackage(apps) ?: return@withContext null
                    val ok = DirectActionEngine.triggerDirectRevancedPlayIntent(context, pkg, intent.query)
                    if (ok) "Playing '${intent.query}' on YouTube Music ReVanced, Boss." to true else null
                }
                is ParsedIntent.SetTimer -> {
                    val timerIntent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
                        putExtra(AlarmClock.EXTRA_LENGTH, intent.seconds)
                        putExtra(AlarmClock.EXTRA_MESSAGE, intent.label)
                        putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    val ok = runCatching { context.startActivity(timerIntent); true }.getOrDefault(false)
                    if (ok) {
                        val mins = intent.seconds / 60
                        val rem = intent.seconds % 60
                        val fmt = if (mins > 0 && rem > 0) "${mins}m ${rem}s" else if (mins > 0) "${mins} min" else "${rem}s"
                        "Timer set for $fmt, Boss." to false
                    } else null
                }
                is ParsedIntent.SetAlarm -> {
                    val alarmIntent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                        putExtra(AlarmClock.EXTRA_HOUR, intent.hour)
                        putExtra(AlarmClock.EXTRA_MINUTES, intent.minute)
                        putExtra(AlarmClock.EXTRA_MESSAGE, intent.label)
                        putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    val ok = runCatching { context.startActivity(alarmIntent); true }.getOrDefault(false)
                    if (ok) String.format(Locale.US, "Alarm set for %02d:%02d, Boss.", intent.hour, intent.minute) to false else null
                }
                is ParsedIntent.MathCalc -> {
                    val res = DirectActionEngine.evaluateMath(intent.expression)
                    if (res.startsWith("Could not evaluate")) null else res to false
                }
                is ParsedIntent.SystemStatus -> {
                    DirectActionEngine.formatDiagnostics(context) to false
                }
                is ParsedIntent.FocusShield -> {
                    DirectActionEngine.activateFocusShield(context, intent.mediaPct) to false
                }
                is ParsedIntent.ReadClipboard -> {
                    DirectActionEngine.clipboardAction(context, "read") to false
                }
                is ParsedIntent.OpenApp -> {
                    val apps = loadInstalledAppsFast(context)
                    val pkg = resolveSingleAppPackage(intent.appQuery, apps) ?: return@withContext null
                    val launched = launchFastZeroAnim(context, pkg)
                    if (launched) {
                        val label = apps.firstOrNull { it.packageName == pkg }?.label ?: intent.appQuery
                        AdaptiveBrain.recordToolUse("open_app", label)
                        "Opened $label, Boss." to true
                    } else null
                }
            }
        } ?: return null

        val elapsedMs = ((SystemClock.elapsedRealtimeNanos() - startNs) / 1_000_000L).coerceAtLeast(1L)
        val cmdName = intent::class.simpleName ?: "Local"
        StepProfiler.recordLocalCommand(cmdName, elapsedMs)
        TaskLoopGuard.recordStep(
            tool = "local:$cmdName",
            target = rawText.take(60),
            app = "local",
            durationMs = elapsedMs,
            screenChanged = outcome.second,
            ok = true,
            note = "Zero-LLM local execution (${elapsedMs}ms)",
        )
        return ExecutionResult(cmdName, outcome.first, elapsedMs, stayInApp = outcome.second)
    }

    private fun setTorch(context: Context, on: Boolean): String {
        val cm = context.getSystemService(CameraManager::class.java) ?: return "Flashlight hardware unavailable."
        val id = runCatching {
            cm.cameraIdList.firstOrNull { cam ->
                val chars = cm.getCameraCharacteristics(cam)
                chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                    chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            }
        }.getOrNull() ?: return "No back camera flash found on this device."
        return runCatching {
            cm.setTorchMode(id, on)
            if (on) "Flashlight turned on, Boss." else "Flashlight turned off, Boss."
        }.getOrElse { "Could not toggle flashlight right now." }
    }

    private suspend fun loadInstalledAppsFast(context: Context): List<AppInfo> {
        PhoneUseAccessibilityService.instance?.controller?.let { ctrl ->
            val cached = runCatching { ctrl.installedApps() }.getOrNull()
            if (!cached.isNullOrEmpty()) return cached
        }
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return runCatching {
            pm.queryIntentActivities(intent, 0)
                .distinctBy { it.activityInfo.packageName }
                .map { AppInfo(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
        }.getOrDefault(emptyList())
    }

    internal fun resolveSingleAppPackage(query: String, apps: List<AppInfo>): String? {
        val q = query.trim()
        if (q.isEmpty()) return null
        if (isMusicAppQuery(q)) {
            resolveRevancedMusicPackage(apps)?.let { return it }
        }
        val exact = apps.filter { it.label.equals(q, ignoreCase = true) }.distinctBy { it.packageName }
        if (exact.size == 1) return exact.single().packageName
        val contains = apps.filter { it.label.contains(q, ignoreCase = true) }.distinctBy { it.packageName }
        if (contains.size == 1) return contains.single().packageName
        val norm = q.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")
        if (norm.length >= 3) {
            val fuzzy = apps.filter {
                it.label.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "").contains(norm)
            }.distinctBy { it.packageName }
            if (fuzzy.size == 1) return fuzzy.single().packageName
        }
        return null
    }

    private fun launchFastZeroAnim(context: Context, packageName: String): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        val opts = runCatching { ActivityOptions.makeCustomAnimation(context, 0, 0).toBundle() }.getOrNull()
        return runCatching {
            if (opts != null) context.startActivity(intent, opts) else context.startActivity(intent)
            true
        }.getOrDefault(false)
    }
}
