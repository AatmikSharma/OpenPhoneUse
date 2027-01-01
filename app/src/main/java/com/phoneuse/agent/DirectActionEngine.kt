package com.phoneuse.agent

import android.app.ActivityManager
import android.app.NotificationManager
import android.app.SearchManager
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
import android.os.SystemClock
import android.provider.MediaStore
import android.view.KeyEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.util.Locale
import kotlin.math.pow

/**
 * HOPE v21 Direct Action Engine.
 * - Routes ALL music playback directly to Echo Music (echo.music.iad1tya).
 * - Upgrades webSearchInstant to multi-source parallel GoogleWebIntelEngine.
 * - Keeps 100% v19 binary/source signatures intact (including compatibility shim for legacy callers).
 */
object DirectActionEngine {

    data class SystemTelemetry(
        val batteryPct: Int,
        val ramUsedMb: Long,
        val ramTotalMb: Long,
        val ramUsedPct: Int,
        val batteryTempC: Float,
        val charging: Boolean,
        val storageFreeGb: Float,
        val storageTotalGb: Float,
        val networkLabel: String,
        val accessibilityOn: Boolean,
    )

    fun readTelemetry(context: Context): SystemTelemetry {
        var batPct = -1
        var batTemp = 0f
        var charging = false
        runCatching {
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            if (intent != null) {
                val lvl = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                if (lvl >= 0) batPct = (lvl * 100) / scale
                batTemp = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f
                val st = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                charging = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL
            }
        }

        var ramUsedMb = 0L
        var ramTotalMb = 0L
        var ramPct = 0
        runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            if (am != null) {
                val mi = ActivityManager.MemoryInfo()
                am.getMemoryInfo(mi)
                ramTotalMb = mi.totalMem / (1024L * 1024L)
                ramUsedMb = (mi.totalMem - mi.availMem) / (1024L * 1024L)
                if (mi.totalMem > 0L) ramPct = (((mi.totalMem - mi.availMem) * 100L) / mi.totalMem).toInt()
            }
        }

        var freeGb = 0f
        var totalGb = 0f
        runCatching {
            val stat = StatFs(Environment.getDataDirectory().path)
            val blockSize = stat.blockSizeLong
            freeGb = (stat.availableBlocksLong * blockSize) / (1024f * 1024f * 1024f)
            totalGb = (stat.blockCountLong * blockSize) / (1024f * 1024f * 1024f)
        }

        var netLabel = "Offline"
        runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
            netLabel = when {
                caps == null -> "Offline"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                else -> "Online"
            }
        }

        return SystemTelemetry(
            batteryPct = batPct,
            ramUsedMb = ramUsedMb,
            ramTotalMb = ramTotalMb,
            ramUsedPct = ramPct,
            batteryTempC = batTemp,
            charging = charging,
            storageFreeGb = freeGb,
            storageTotalGb = totalGb,
            networkLabel = netLabel,
            accessibilityOn = true,
        )
    }

    fun formatDiagnostics(context: Context): String {
        val t = readTelemetry(context)
        return buildString {
            append("HOPE System Diagnostics (Xiaomi Pad 6):\n")
            append("• Battery: ${t.batteryPct}% (${"%.1f".format(Locale.US, t.batteryTempC)}°C${if (t.charging) ", Charging" else ""})\n")
            append("• RAM: ${t.ramUsedMb}MB / ${t.ramTotalMb}MB (${t.ramUsedPct}%)\n")
            append("• Storage: ${"%.1f".format(Locale.US, t.storageFreeGb)}GB free / ${"%.1f".format(Locale.US, t.storageTotalGb)}GB\n")
            append("• Network: ${t.networkLabel}")
        }
    }

    fun resolveEchoMusicPackage(context: Context): String? {
        val pm = context.packageManager
        for (pkg in AppMasteryEngine.ECHO_MUSIC_PACKAGES) {
            if (pm.getLaunchIntentForPackage(pkg) != null) return pkg
        }
        return null
    }

    /**
     * Launches Echo Music directly with MEDIA_PLAY_FROM_SEARCH (or instant launch fallback).
     */
    fun triggerDirectEchoMusicPlayIntent(
        context: Context,
        packageName: String = "",
        query: String = "",
    ): Boolean {
        val pkg = packageName.takeIf { it.isNotBlank() && it in AppMasteryEngine.ECHO_MUSIC_PACKAGES }
            ?: resolveEchoMusicPackage(context)
            ?: return false

        val cleanQ = query.trim()
        if (cleanQ.isNotBlank()) {
            val mediaIntent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
                setPackage(pkg)
                putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
                putExtra(SearchManager.QUERY, cleanQ)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            }
            if (runCatching { context.startActivity(mediaIntent); true }.getOrDefault(false)) {
                return true
            }
        }
        val launch = context.packageManager.getLaunchIntentForPackage(pkg)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        } ?: return false
        return runCatching { context.startActivity(launch); true }.getOrDefault(false)
    }

    /**
     * Compatibility bridge for unmodified v19 callers: strictly redirects to Echo Music.
     */
    fun triggerDirectRevancedPlayIntent(
        context: Context,
        packageName: String,
        query: String,
    ): Boolean = triggerDirectEchoMusicPlayIntent(context, "", query)

    fun sendBackgroundMediaKey(context: Context, action: String): String = runCatching {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return "AudioManager unavailable"
        val keyCode = when (action.lowercase(Locale.ROOT)) {
            "next", "skip" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "prev", "previous", "back" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE
            "play", "resume" -> KeyEvent.KEYCODE_MEDIA_PLAY
            "stop" -> KeyEvent.KEYCODE_MEDIA_STOP
            else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        }
        val now = SystemClock.uptimeMillis()
        am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
        am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
        "Echo Music media control ($action) sent."
    }.getOrElse { "Media key failed: ${it.message}" }

    fun activateFocusShield(context: Context, mediaPct: Int = 0): String = runCatching {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (am != null) {
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val target = ((mediaPct.coerceIn(0, 100) / 100f) * max).toInt()
            am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
        }
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        if (nm != null && nm.isNotificationPolicyAccessGranted) {
            nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
        }
        "HOPE Focus Shield active (media ${mediaPct}%)."
    }.getOrElse { "Focus Shield partial: ${it.message}" }

    fun clipboardAction(context: Context, mode: String = "read", text: String = ""): String = runCatching {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: return "Clipboard unavailable"
        if (mode.equals("write", ignoreCase = true) || text.isNotBlank()) {
            cm.setPrimaryClip(ClipData.newPlainText("HOPE", text))
            "Copied to clipboard."
        } else {
            val clip = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
            if (clip.isBlank()) "Clipboard is empty." else "Clipboard: $clip"
        }
    }.getOrElse { "Clipboard failed: ${it.message}" }

    suspend fun webSearchInstant(http: OkHttpClient, query: String): String = withContext(Dispatchers.IO) {
        val report = GoogleWebIntelEngine.search(query)
        report.formatForHope()
    }

    suspend fun buildBriefing(context: Context, http: OkHttpClient): String = withContext(Dispatchers.IO) {
        val diag = formatDiagnostics(context)
        val failBadge = FailureLearningEngine.summaryBadge()
        "=== HOPE BRIEFING FOR BOSS ===\n$diag\n• Failure Guard: $failBadge\n• Music Engine: Echo Music (echo.music.iad1tya)"
    }

    fun evaluateMath(expression: String): String = runCatching {
        val v = MathParser(expression).parse()
        if (v % 1.0 == 0.0) v.toLong().toString() else "%.4f".format(Locale.US, v).trimEnd('0').trimEnd('.')
    }.getOrElse { "Could not evaluate '$expression'" }

    internal class MathParser(private val src: String) {
        private var pos = -1
        private var ch = 0

        private fun nextChar() {
            ch = if (++pos < src.length) src[pos].code else -1
        }

        private fun eat(charToEat: Int): Boolean {
            while (ch == ' '.code) nextChar()
            if (ch == charToEat) {
                nextChar()
                return true
            }
            return false
        }

        fun parse(): Double {
            nextChar()
            val x = parseExpression()
            if (pos < src.length) throw IllegalArgumentException("Unexpected char")
            return x
        }

        private fun parseExpression(): Double {
            var x = parseTerm()
            while (true) {
                when {
                    eat('+'.code) -> x += parseTerm()
                    eat('-'.code) -> x -= parseTerm()
                    else -> return x
                }
            }
        }

        private fun parseTerm(): Double {
            var x = parseFactor()
            while (true) {
                when {
                    eat('*'.code) || eat('x'.code) || eat('×'.code) -> x *= parseFactor()
                    eat('/'.code) || eat('÷'.code) -> x /= parseFactor()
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
                eat(')'.code)
            } else if ((ch in '0'.code..'9'.code) || ch == '.'.code) {
                while ((ch in '0'.code..'9'.code) || ch == '.'.code) nextChar()
                x = src.substring(startPos, pos).toDouble()
            } else {
                throw IllegalArgumentException("Bad math token")
            }
            if (eat('^'.code)) x = x.pow(parseFactor())
            return x
        }
    }
}
