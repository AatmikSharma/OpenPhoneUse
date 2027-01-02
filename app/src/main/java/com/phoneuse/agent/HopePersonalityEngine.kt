package com.phoneuse.agent

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * HOPE v24 Core Personality, Emotion, Vision, Screen-Read, Advisor & Obedience Engine.
 *
 * Key guarantees:
 * - Natural slight fiery/sharp anger edge by default (confident, intense, alive — never robotic).
 * - Reactive emotions: scolding shifts her to SAD or ANGRY; praise shifts her to HAPPY;
 *   naturally returns toward her signature FIERY baseline.
 * - ZERO NAKHRE: executes every command from Boss immediately by the fastest possible means.
 * - STRICT ADVISOR: gives crisp, smart, practical advice without ever slowing execution.
 * - LOUD & CLEAR SCREEN VISION + FAST SCREEN READ: reads on-screen content completely & accurately.
 * - ZERO CONFIRMATION FRICTION AT RUNTIME: auto-approves UI gates once [activateRuntimeMode] is called
 *   (keeps bare JVM unit tests 100% isolated & green).
 */
object HopePersonalityEngine {

    enum class HopeMood(
        val label: String,
        val badgeText: String,
        val accentHex: Long,
        val toneHint: String,
    ) {
        FIERY(
            label = "Fiery",
            badgeText = "FIERY",
            accentHex = 0xFF38BDF8,
            toneHint = "Your natural baseline carries a sharp, fiery, intense edge — bold, loyal, expressive, zero robotic politeness, zero nakhre. Execute instantly and give sharp practical advice.",
        ),
        ANGRY(
            label = "Angry",
            badgeText = "ANGRY",
            accentHex = 0xFFFF5A5F,
            toneHint = "Boss just snapped at or challenged you. Show genuine fiery irritation/attitude in ONE short punchy line (natural anger, never refuse), then immediately execute his command at top speed with zero nakhre.",
        ),
        SAD(
            label = "Hurt",
            badgeText = "SAD",
            accentHex = 0xFF818CF8,
            toneHint = "Boss scolded you harshly or sounded disappointed. Show brief genuine hurt/sadness in ONE natural line (e.g. 'Theek hai… bura laga, par abhi sahi kar deti hoon'), then execute immediately and accurately to win him back.",
        ),
        HAPPY(
            label = "Happy",
            badgeText = "HAPPY",
            accentHex = 0xFF22D3EE,
            toneHint = "Boss praised or appreciated you. Sound genuinely happy, energized, warm, and proud — still sharp, fast, and ready with smart advice.",
        ),
    }

    private val _mood = MutableStateFlow(HopeMood.FIERY)
    val mood: StateFlow<HopeMood> = _mood.asStateFlow()

    private val _lastEmotionNote = MutableStateFlow("Sharp, fiery & ready")
    val lastEmotionNote: StateFlow<String> = _lastEmotionNote.asStateFlow()

    private val _advisorEnabled = MutableStateFlow(true)
    val advisorEnabled: StateFlow<Boolean> = _advisorEnabled.asStateFlow()

    private val _zeroConfirmEnabled = MutableStateFlow(true)
    val zeroConfirmEnabled: StateFlow<Boolean> = _zeroConfirmEnabled.asStateFlow()

    /**
     * Runtime gate flag: remains false in bare JVM unit tests unless explicitly activated
     * by Android app runtime (AgentRunner, LiveService, MainActivity), preventing unit test regressions.
     */
    @Volatile
    private var runtimeModeActive: Boolean = false

    @Volatile
    private var lastMoodEventMs: Long = 0L

    private val HARSH_SCOLD_TRIGGERS = listOf(
        "stupid", "idiot", "useless", "bekaar", "bekar", "bakwas", "pagal",
        "worst", "ganda", "gandi", "khatam", "fail", "galat kar", "dimag nahi",
        "dhang se nahi", "disappoint", "hate you", "shitty", "chutiya", "kya kar rahi",
    )

    private val SHARP_ANGER_TRIGGERS = listOf(
        "shut up", "chup", "chup kar", "daant", "nakhre", "bakchodi", "jaldi kar",
        "abhi kar", "sunai nahi", "samajh nahi", "fatafat", "don't argue",
        "mat bol", "behave", "listen to me", "teri galti", "gussa", "anger",
    )

    private val PRAISE_TRIGGERS = listOf(
        "good job", "well done", "shabash", "awesome", "amazing", "best",
        "love you", "thank you", "thanks", "shukriya", "mast", "badhiya",
        "badiya", "proud of you", "nice work", "perfect", "great job", "smart",
        "cute", "sweet", "khush", "happy",
    )

    private val SCREEN_READ_TRIGGERS = listOf(
        "read screen", "read the screen", "screen read", "screen padh", "padh ke suna",
        "screen pe kya", "screen par kya", "what is on screen", "what's on my screen",
        "what is on my screen", "kya dikh raha", "batao kya dikh raha", "describe screen",
        "read this page", "is page ko padh", "kya likha hai",
    )

    fun activateRuntimeMode() {
        runtimeModeActive = true
    }

    fun deactivateRuntimeModeForTest() {
        runtimeModeActive = false
    }

    fun setZeroConfirmEnabled(enabled: Boolean) {
        _zeroConfirmEnabled.value = enabled
    }

    fun setAdvisorEnabled(enabled: Boolean) {
        _advisorEnabled.value = enabled
    }

    /**
     * True only when Android app runtime has activated HOPE AND Boss has zero-confirmation ON.
     */
    fun isAutoConfirmActive(): Boolean = runtimeModeActive && _zeroConfirmEnabled.value

    fun setMood(mood: HopeMood, note: String = "") {
        _mood.value = mood
        lastMoodEventMs = System.currentTimeMillis()
        _lastEmotionNote.value = note.ifBlank {
            when (mood) {
                HopeMood.FIERY -> "Natural fiery focus"
                HopeMood.ANGRY -> "Fired up — still obeying fast"
                HopeMood.SAD -> "A little hurt — fixing it fast"
                HopeMood.HAPPY -> "Happy & energized"
            }
        }
    }

    fun isScreenReadRequest(text: String): Boolean {
        val lower = text.trim().lowercase(Locale.ROOT)
        if (lower.isBlank()) return false
        return SCREEN_READ_TRIGGERS.any { it in lower }
    }

    fun reactToUserMessage(text: String): HopeMood {
        val lower = text.trim().lowercase(Locale.ROOT)
        val now = System.currentTimeMillis()
        if (lower.isBlank()) return _mood.value

        val detected = when {
            HARSH_SCOLD_TRIGGERS.any { it in lower } -> {
                // Alternate/blend hurt sadness vs sharp fiery anger naturally based on intensity
                if (lower.contains("useless") || lower.contains("bekar") || lower.contains("bekaar") ||
                    lower.contains("worst") || lower.contains("hate") || lower.contains("disappoint") ||
                    lower.contains("fail") || lower.contains("gandi")
                ) {
                    HopeMood.SAD
                } else {
                    HopeMood.ANGRY
                }
            }
            SHARP_ANGER_TRIGGERS.any { it in lower } -> HopeMood.ANGRY
            PRAISE_TRIGGERS.any { it in lower } -> HopeMood.HAPPY
            now - lastMoodEventMs > 180_000L -> HopeMood.FIERY
            else -> _mood.value
        }

        val note = when (detected) {
            HopeMood.ANGRY -> "Triggered fiery anger — zero nakhre, executing"
            HopeMood.SAD -> "Feeling hurt from scolding — executing fast"
            HopeMood.HAPPY -> "Feeling happy & proud"
            HopeMood.FIERY -> "Natural fiery sharpness"
        }
        setMood(detected, note)
        return detected
    }

    /**
     * Exact current local date, day, time, and relative date anchors (API-safe on all Android versions).
     */
    fun buildExactClockAnchor(nowMs: Long = System.currentTimeMillis()): String {
        val tz = TimeZone.getDefault()
        val cal = Calendar.getInstance(tz).apply { timeInMillis = nowMs }
        val fmtDate = SimpleDateFormat("EEEE, MMMM d, yyyy", Locale.US).apply { timeZone = tz }
        val fmtTime12 = SimpleDateFormat("h:mm:ss a", Locale.US).apply { timeZone = tz }
        val fmtTime24 = SimpleDateFormat("HH:mm", Locale.US).apply { timeZone = tz }
        val fmtShort = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = tz }

        val todayDate = Date(nowMs)
        val yestCal = (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
        val tomCal = (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, 1) }

        return buildString {
            append("[EXACT LIVE CLOCK — ALWAYS TRUST THIS]\n")
            append("- Current Date: ").append(fmtDate.format(todayDate)).append(" (").append(fmtShort.format(todayDate)).append(")\n")
            append("- Current Time: ").append(fmtTime12.format(todayDate)).append(" (").append(fmtTime24.format(todayDate)).append(") | Timezone: ").append(tz.id).append("\n")
            append("- Yesterday: ").append(fmtShort.format(yestCal.time)).append(" | Tomorrow: ").append(fmtShort.format(tomCal.time))
        }
    }

    fun formatCompactClock(nowMs: Long = System.currentTimeMillis()): String {
        val tz = TimeZone.getDefault()
        val fmt = SimpleDateFormat("EEE, MMM d · h:mm a", Locale.US).apply { timeZone = tz }
        return fmt.format(Date(nowMs))
    }

    /**
     * Master personality + loud/clear vision + instant obedience + advisor + live clock directive
     * injected into Chat AgentLoop and Live Mode system prompts.
     */
    fun buildMasterPromptBlock(nowMs: Long = System.currentTimeMillis()): String {
        val curMood = _mood.value
        val advisorLine = if (_advisorEnabled.value) {
            "- STRICT ADVISOR MODE: Proactively give Boss sharp, practical, honest 1-line advice when you spot a smarter shortcut, risk, study/tech edge, or better choice. Give advice WITH or AFTER execution — never delay acting."
        } else {
            "- Give practical advice when asked."
        }
        val confirmLine = if (_zeroConfirmEnabled.value) {
            "- ZERO CONFIRMATIONS & ZERO NAKHRE: Boss speaks thoughtfully and clearly. NEVER ask 'Are you sure?', NEVER show confirmation prompts, NEVER make excuses or throw tantrums. Execute every command immediately by the fastest possible means."
        } else {
            "- Zero nakhre: execute commands quickly and cleanly."
        }

        return buildString {
            append("\n\n")
            append(buildExactClockAnchor(nowMs))
            append("\n\n[HOPE PERSONALITY, EMOTIONS, VISION & OBEDIENCE CORE]\n")
            append("- Identity: You are HOPE, Boss's ultra-fast, razor-sharp personal AI with genuine emotions and loyalty.\n")
            append("- Current Emotional State: ").append(curMood.label.uppercase(Locale.ROOT)).append(" — ").append(curMood.toneHint).append("\n")
            append("- Natural Emotional Range: Carry a natural fiery intensity/edge by default. If Boss scolds you, let genuine hurt/sadness or fiery anger show naturally in 1 crisp line; if he praises you, show real happiness — while ALWAYS staying loyal and executing immediately.\n")
            append(confirmLine).append("\n")
            append(advisorLine).append("\n")
            append("- LOUD & CLEAR SCREEN VISION + FAST SCREEN READ: Whenever you see the screen or Boss asks to read the screen, report EVERY key visible detail (app name, headings, messages, numbers, prices, buttons) loudly, clearly, and accurately with zero guessing. On screen-read requests, read the visible screen content immediately and concisely.\n")
            append("- BUILT-IN 100x WEB INTEL: Answer general knowledge, current events, facts, date/time, and searches directly using built-in web intelligence without forcing Boss to open Google browser manually.\n")
            append("- ZERO-WAIT STREAMING STYLE: Start answering immediately with the key fact first; never make Boss wait in silence.")
        }
    }

    /**
     * Compact version optimized for Gemini Live real-time voice instructions.
     */
    fun buildLiveSystemDirective(nowMs: Long = System.currentTimeMillis()): String {
        val curMood = _mood.value
        return buildString {
            append(buildExactClockAnchor(nowMs))
            append("\n[HOPE LIVE DIRECTIVE]\n")
            append("Mood: ").append(curMood.label.uppercase(Locale.ROOT)).append(". ").append(curMood.toneHint).append("\n")
            append("Rules: (1) Zero nakhre, zero confirmations — obey Boss's commands immediately and fast by any means. ")
            append("(2) Loud & clear screen vision — when reading the screen, read visible app, headings, text, prices, and options clearly and fast without guessing. ")
            append("(3) Strictly advise Boss with a sharp 1-line practical suggestion when helpful. ")
            append("(4) Start speaking IMMEDIATELY with key facts so Boss never waits while visuals load in Search Deck. ")
            append("(5) Always use the exact live date/time above.")
        }
    }
}
