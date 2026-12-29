package com.phoneuse.agent

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.Calendar
import java.util.Locale

/**
 * F3 Proactive Help Engine:
 * - STRICTLY opt-in per source (notifications, calendar, location, battery — all OFF by default).
 * - SUGGEST ONLY, NEVER AUTO-ACTS (Hard Rule 4).
 * - Enforces quiet hours, daily suggestion cap, and an explicit "Why am I seeing this" line.
 */
object ProactiveEngine {
    private const val STORE_FILE = "proactive_config.tsv"

    data class Config(
        val notificationsOn: Boolean = false,
        val calendarOn: Boolean = false,
        val locationOn: Boolean = false,
        val batteryOn: Boolean = false,
        val quietStartHour: Int = 23,
        val quietEndHour: Int = 7,
        val dailyLimit: Int = 5,
    )

    data class Suggestion(
        val id: String,
        val source: String, // "BATTERY", "CALENDAR", "NOTIFICATIONS", "LOCATION"
        val title: String,
        val detail: String,
        val whyAmISeeingThis: String,
        val suggestedPrompt: String,
    )

    private val lock = Any()
    private var storageDir: File? = null
    private var shownDayKey: String = ""
    private var shownCountToday: Int = 0
    private val dismissedIds = HashSet<String>()

    private val _config = MutableStateFlow(Config())
    val config: StateFlow<Config> = _config.asStateFlow()

    private val _suggestions = MutableStateFlow<List<Suggestion>>(emptyList())
    val suggestions: StateFlow<List<Suggestion>> = _suggestions.asStateFlow()

    fun init(dir: File) {
        synchronized(lock) {
            storageDir = dir
            runCatching { dir.mkdirs() }
            loadLocked()
        }
    }

    fun updateConfig(transform: (Config) -> Config) {
        synchronized(lock) {
            val next = transform(_config.value).let {
                it.copy(
                    quietStartHour = it.quietStartHour.coerceIn(0, 23),
                    quietEndHour = it.quietEndHour.coerceIn(0, 23),
                    dailyLimit = it.dailyLimit.coerceIn(1, 20),
                )
            }
            _config.value = next
            saveLocked()
        }
    }

    fun dismiss(id: String) {
        synchronized(lock) {
            dismissedIds.add(id)
            _suggestions.value = _suggestions.value.filterNot { it.id == id }
        }
    }

    fun isQuietHour(hour: Int, cfg: Config = _config.value): Boolean {
        val h = hour.coerceIn(0, 23)
        return if (cfg.quietStartHour == cfg.quietEndHour) {
            false
        } else if (cfg.quietStartHour < cfg.quietEndHour) {
            h in cfg.quietStartHour until cfg.quietEndHour
        } else {
            h >= cfg.quietStartHour || h < cfg.quietEndHour
        }
    }

    fun remainingToday(dayKey: String = todayKey()): Int = synchronized(lock) {
        if (shownDayKey != dayKey) _config.value.dailyLimit
        else (_config.value.dailyLimit - shownCountToday).coerceAtLeast(0)
    }

    /**
     * Evaluates ONLY user-enabled sources and produces real, suggest-only cards.
     * Never performs any action automatically.
     */
    fun refreshSuggestions(
        batteryPct: Int? = null,
        batteryTempC: Float? = null,
        charging: Boolean = false,
        hourOfDay: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY),
        dayKey: String = todayKey(),
    ): List<Suggestion> = synchronized(lock) {
        val cfg = _config.value
        if (isQuietHour(hourOfDay, cfg)) {
            _suggestions.value = emptyList()
            return emptyList()
        }
        if (shownDayKey != dayKey) {
            shownDayKey = dayKey
            shownCountToday = 0
            dismissedIds.clear()
        }
        val budget = (cfg.dailyLimit - shownCountToday).coerceAtLeast(0)
        if (budget <= 0) {
            _suggestions.value = emptyList()
            return emptyList()
        }

        val candidates = ArrayList<Suggestion>()

        if (cfg.batteryOn && batteryPct != null) {
            if (batteryPct <= 20 && !charging && "bat_low_$dayKey" !in dismissedIds) {
                candidates.add(
                    Suggestion(
                        id = "bat_low_$dayKey",
                        source = "BATTERY",
                        title = "Battery at $batteryPct% — switch to Low-Power HUD?",
                        detail = "Reduces 3D frame rate and tilt polling until you plug in.",
                        whyAmISeeingThis = "Why am I seeing this: Battery source is ON and tablet charge dropped to $batteryPct%.",
                        suggestedPrompt = "Check system diagnostics and suggest power saving steps",
                    ),
                )
            }
            if (batteryTempC != null && batteryTempC >= 40.5f && "bat_hot_$dayKey" !in dismissedIds) {
                candidates.add(
                    Suggestion(
                        id = "bat_hot_$dayKey",
                        source = "BATTERY",
                        title = "Thermal alert (${String.format(Locale.US, "%.1f", batteryTempC)}°C)",
                        detail = "Consider pausing heavy tasks or lowering brightness.",
                        whyAmISeeingThis = "Why am I seeing this: Battery source is ON and thermal sensor read ${String.format(Locale.US, "%.1f", batteryTempC)}°C.",
                        suggestedPrompt = "Run system diagnostics and report thermal status",
                    ),
                )
            }
        }

        if (cfg.calendarOn && "cal_brief_$dayKey" !in dismissedIds && hourOfDay in 7..11) {
            candidates.add(
                Suggestion(
                    id = "cal_brief_$dayKey",
                    source = "CALENDAR",
                    title = "Morning schedule & study check-in",
                    detail = "Review today's calendar items and CLAT study focus.",
                    whyAmISeeingThis = "Why am I seeing this: Calendar source is ON during morning hours (${hourOfDay}:00).",
                    suggestedPrompt = "Check my calendar for today and give me a short plan",
                ),
            )
        }

        if (cfg.notificationsOn && "notif_digest_$dayKey" !in dismissedIds) {
            candidates.add(
                Suggestion(
                    id = "notif_digest_$dayKey",
                    source = "NOTIFICATIONS",
                    title = "Review unread notifications",
                    detail = "Summarize pending alerts without opening each app.",
                    whyAmISeeingThis = "Why am I seeing this: Notifications source is ON in Proactive Help settings.",
                    suggestedPrompt = "Read and summarize my current notifications",
                ),
            )
        }

        if (cfg.locationOn && "loc_kota_$dayKey" !in dismissedIds) {
            candidates.add(
                Suggestion(
                    id = "loc_kota_$dayKey",
                    source = "LOCATION",
                    title = "Local Kota conditions & briefing",
                    detail = "Fetch current weather and quick briefing silently.",
                    whyAmISeeingThis = "Why am I seeing this: Location source is ON in Proactive Help settings.",
                    suggestedPrompt = "Give me a quick Kota weather and status briefing",
                ),
            )
        }

        val capped = candidates.take(budget)
        if (capped.isNotEmpty()) {
            shownCountToday = (shownCountToday + capped.size).coerceAtMost(cfg.dailyLimit)
            saveLocked()
        }
        _suggestions.value = capped
        capped
    }

    fun refreshFromDevice(context: Context): List<Suggestion> {
        val t = DirectActionEngine.readTelemetry(context)
        return refreshSuggestions(
            batteryPct = t.batteryPct,
            batteryTempC = t.batteryTempC,
            charging = t.charging,
        )
    }

    fun enabledSourceCount(): Int {
        val c = _config.value
        return listOf(c.notificationsOn, c.calendarOn, c.locationOn, c.batteryOn).count { it }
    }

    private fun todayKey(): String {
        val cal = Calendar.getInstance()
        return "${cal.get(Calendar.YEAR)}-${cal.get(Calendar.MONTH) + 1}-${cal.get(Calendar.DAY_OF_MONTH)}"
    }

    private fun saveLocked() {
        val dir = storageDir ?: return
        val c = _config.value
        runCatching {
            File(dir, STORE_FILE).writeText(
                "${c.notificationsOn}\t${c.calendarOn}\t${c.locationOn}\t${c.batteryOn}\t${c.quietStartHour}\t${c.quietEndHour}\t${c.dailyLimit}\t$shownDayKey\t$shownCountToday",
            )
        }
    }

    private fun loadLocked() {
        val file = storageDir?.let { File(it, STORE_FILE) } ?: return
        if (!file.isFile) return
        runCatching {
            val p = file.readText().trim().split('\t')
            if (p.size >= 9) {
                _config.value = Config(
                    notificationsOn = p[0].toBoolean(),
                    calendarOn = p[1].toBoolean(),
                    locationOn = p[2].toBoolean(),
                    batteryOn = p[3].toBoolean(),
                    quietStartHour = p[4].toIntOrNull()?.coerceIn(0, 23) ?: 23,
                    quietEndHour = p[5].toIntOrNull()?.coerceIn(0, 23) ?: 7,
                    dailyLimit = p[6].toIntOrNull()?.coerceIn(1, 20) ?: 5,
                )
                shownDayKey = p[7]
                shownCountToday = p[8].toIntOrNull() ?: 0
            }
        }
    }
}
