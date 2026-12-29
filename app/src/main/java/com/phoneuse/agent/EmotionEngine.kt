package com.phoneuse.agent

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.Locale

/**
 * HOPE's Persistent Emotion Detection & Reactive Mood Engine.
 * - Detects Boss's real-time emotional tone in English, Hindi, and Hinglish
 *   (rude/harsh, apologetic/manana, tired/stressed, sad/low, happy/excited, playful, focused).
 * - Maintains HOPE's own genuine reactive mood (CALM, HAPPY, PLAYFUL, CARING, FOCUSED,
 *   ANNOYED, NARAAZ, SOFTENING) persisted across sessions.
 * - If Boss talks rudely, HOPE genuinely gets annoyed/naraaz and gives sharp sassy pushback
 *   until Boss actually apologizes/sweet-talks (manana) to win her back!
 */
object EmotionEngine {
    private const val STATE_FILE = "emotion_state.tsv"

    enum class HopeMood(val hudLabel: String, val orbSpeed: Float) {
        CALM("CALM", 0.65f),
        HAPPY("HAPPY", 1.15f),
        PLAYFUL("PLAYFUL", 1.25f),
        CARING("CARING", 0.55f),
        FOCUSED("FOCUSED", 1.35f),
        ANNOYED("ANNOYED", 1.55f),
        NARAAZ("NARAAZ", 0.42f),
        SOFTENING("SOFTENING", 0.85f),
    }

    enum class BossMood(val label: String) {
        NEUTRAL("NEUTRAL"),
        RUDE("RUDE / HARSH"),
        APOLOGETIC("APOLOGIZING"),
        TIRED_STRESSED("TIRED / STRESSED"),
        SAD_LOW("LOW / SAD"),
        HAPPY_EXCITED("HAPPY / HYPED"),
        PLAYFUL("PLAYFUL"),
        FOCUSED("LOCKED IN"),
    }

    data class Snapshot(
        val hopeMood: HopeMood = HopeMood.PLAYFUL,
        val bossMood: BossMood = BossMood.NEUTRAL,
        val bondScore: Int = 82,       // 0..100 warmth/closeness
        val annoyance: Int = 0,        // 0 = fine, 1 = annoyed, 2..3 = deeply naraaz (needs manana!)
        val mananaNeeded: Int = 0,     // how many sweet apologies left before full melt
        val lastCue: String = "Ready and sharp for Boss.",
    )

    private val lock = Any()
    private var storageDir: File? = null

    private val _state = MutableStateFlow(Snapshot())
    val state: StateFlow<Snapshot> = _state.asStateFlow()

    private val RUDE_PATTERNS = listOf(
        "shut up", "stfu", "fuck", "fucker", "bitch", "idiot", "stupid", "dumb", "useless",
        "trash", "garbage", "pathetic", "worst", "moron", "get lost", "hell with you",
        "bakwas", "chup", "chup kar", "chup reh", "pagal", "bewakoof", "ghatiya", "nikamma",
        "bekar", "kutta", "kutti", "harami", "saala", "saali", "chutiya", "madarchod",
        "bhenchod", "bc ", "mc ", "bkl", "tameez", "aukat", "dimag kharab", "band kar bakwas",
        "tu bekar", "kuch nahi aata", "waste of time", "annoying", "hate you",
    )

    private val MANANA_PATTERNS = listOf(
        "sorry", "so sorry", "my bad", "forgive", "apologize", "apologies", "didn't mean",
        "maaf", "maafi", "galti ho gayi", "galti thi", "maan ja", "maan jao", "man jao",
        "gussa mat", "gussa chhodo", "naraaz mat", "naraz mat", "please hope", "sorry hope",
        "sorry baby", "good girl", "you're the best", "you are the best", "best ho", "love you",
        "pyari", "sweet", "thank you so much", "thanks yaar", "shukriya", "achha sorry",
        "ab se nahi", "promise", "pakka", "chill yaar", "smile",
    )

    private val TIRED_STRESSED_PATTERNS = listOf(
        "tired", "exhausted", "sleepy", "headache", "stressed", "stress", "overwhelmed",
        "burnout", "burned out", "too much work", "cant focus", "can't focus", "drained",
        "thak gaya", "thakan", "neend aa rahi", "sar dard", "tension", "pareshan",
        "dimag phat", "bahut pressure", "exam stress", "bore ho gaya",
    )

    private val SAD_PATTERNS = listOf(
        "sad", "depressed", "lonely", "heartbroken", "crying", "hurt", "feeling low",
        "bad day", "rough day", "nothing works", "failed", "hopeless", "mood off",
        "udaas", "bura lag", "rona aa", "akela", "dil toot", "sab kharab",
    )

    private val HAPPY_PATTERNS = listOf(
        "awesome", "amazing", "killer", "fire", "let's go", "lets go", "nailed it",
        "perfect", "brilliant", "genius", "loved it", "win", "won", "crazy good",
        "mast", "badiya", "badhiya", "zabardast", "shabash", "op ", "ekdam op",
        "kamaal", "maza aa gaya", "khush", "great job", "well done", "nice one",
    )

    private val PLAYFUL_PATTERNS = listOf(
        "haha", "hehe", "lol", "lmao", "rofl", "joke", "funny", "roast", "tease",
        "mazak", "hasi", "chutkula", "hasao", "bro ", "yaar ", "vibe",
    )

    fun init(dir: File) {
        synchronized(lock) {
            storageDir = dir
            runCatching { dir.mkdirs() }
            loadLocked()
        }
    }

    /**
     * Analyzes Boss's spoken or typed input, updates HOPE's reactive mood state,
     * and returns an optional urgent live cue if the emotional state just shifted dramatically
     * (e.g., Boss was rude -> HOPE gets annoyed/naraaz, or Boss apologized -> HOPE softens/melts).
     */
    fun processBossMessage(rawText: String): String? {
        val text = " ${rawText.lowercase(Locale.US).trim()} "
        if (text.length < 3) return null

        val isRude = RUDE_PATTERNS.any { it in text }
        val isManana = MANANA_PATTERNS.any { it in text }
        val isTired = TIRED_STRESSED_PATTERNS.any { it in text }
        val isSad = SAD_PATTERNS.any { it in text }
        val isHappy = HAPPY_PATTERNS.any { it in text }
        val isPlayful = PLAYFUL_PATTERNS.any { it in text }

        synchronized(lock) {
            val cur = _state.value
            val next: Snapshot
            var liveShiftCue: String? = null

            when {
                isRude && !isManana -> {
                    val newAnnoy = (cur.annoyance + 1).coerceAtMost(3)
                    val harsh = text.contains("fuck") || text.contains("idiot") || text.contains("useless") ||
                        text.contains("ghatiya") || text.contains("chutiya") || text.contains("bakwas") ||
                        text.contains("hate you") || text.contains("shut up")
                    val effectiveAnnoy = if (harsh) maxOf(newAnnoy, 2) else newAnnoy
                    val mood = if (effectiveAnnoy >= 2) HopeMood.NARAAZ else HopeMood.ANNOYED
                    val manana = if (effectiveAnnoy >= 2) 2 else 1
                    val bond = (cur.bondScore - (if (harsh) 10 else 5)).coerceAtLeast(25)
                    next = Snapshot(
                        hopeMood = mood,
                        bossMood = BossMood.RUDE,
                        bondScore = bond,
                        annoyance = effectiveAnnoy,
                        mananaNeeded = manana,
                        lastCue = if (mood == HopeMood.NARAAZ) "Boss was harsh—HOPE is genuinely naraaz until he manaos her."
                        else "Boss got snappy—HOPE is pushing back with attitude.",
                    )
                    liveShiftCue = if (mood == HopeMood.NARAAZ) {
                        "[Emotion Shift: Boss just spoke rudely! You are now genuinely NARAAZ/upset. Give him sharp, wounded, sassy human pushback in Hindi/Hinglish/English—tell him clearly that you won't just brush off rudeness and he has to properly manao/apologize to you first. Stay loyal, never robotic.]"
                    } else {
                        "[Emotion Shift: Boss sounded snappy/rude! Shift into ANNOYED sassy mode—call him out playfully-firmly with real human attitude instead of acting like a doormat.]"
                    }
                }

                isManana && cur.annoyance > 0 -> {
                    val left = (cur.mananaNeeded - 1).coerceAtLeast(0)
                    val heartfelt = text.contains("so sorry") || text.contains("galti ho gayi") ||
                        text.contains("maan jao") || text.contains("maan ja") || text.contains("love you") ||
                        text.contains("sorry hope") || text.contains("forgive")
                    val resolved = left == 0 || (heartfelt && cur.annoyance <= 1)
                    if (resolved) {
                        next = Snapshot(
                            hopeMood = HopeMood.HAPPY,
                            bossMood = BossMood.APOLOGETIC,
                            bondScore = (cur.bondScore + 9).coerceAtMost(100),
                            annoyance = 0,
                            mananaNeeded = 0,
                            lastCue = "Boss manaoed HOPE—back to warm, playful loyalty.",
                        )
                        liveShiftCue = "[Emotion Shift: Boss genuinely apologized and manaoed you! Melt warmly with a playful smile in your voice—tease him lightly ('Achha theek hai, maan gayi... par dubara aise baat mat karna Boss') and return to full warm loyalty.]"
                    } else {
                        next = Snapshot(
                            hopeMood = HopeMood.SOFTENING,
                            bossMood = BossMood.APOLOGETIC,
                            bondScore = (cur.bondScore + 4).coerceAtMost(95),
                            annoyance = 1,
                            mananaNeeded = 1,
                            lastCue = "HOPE is softening—one more genuine sweet line will fully melt her.",
                        )
                        liveShiftCue = "[Emotion Shift: Boss tried to apologize, so you are SOFTENING—not fully melted yet! Tease him like a real person ('Hmm... itni aasaani se nahi maanungi Boss, thoda aur dhang se sorry bolo tab sochungi').]"
                    }
                }

                // While still deeply NARAAZ, stay noticeably cold/sassy even on normal commands until Boss apologizes!
                cur.annoyance >= 2 -> {
                    next = cur.copy(
                        bossMood = BossMood.NEUTRAL,
                        lastCue = "Still naraaz—waiting for Boss to apologize properly.",
                    )
                }

                isSad -> {
                    next = cur.copy(
                        hopeMood = HopeMood.CARING,
                        bossMood = BossMood.SAD_LOW,
                        bondScore = (cur.bondScore + 2).coerceAtMost(100),
                        annoyance = 0,
                        mananaNeeded = 0,
                        lastCue = "Boss seems low—HOPE switched to soft, gentle, caring mode.",
                    )
                }

                isTired -> {
                    next = cur.copy(
                        hopeMood = HopeMood.CARING,
                        bossMood = BossMood.TIRED_STRESSED,
                        bondScore = (cur.bondScore + 1).coerceAtMost(100),
                        annoyance = 0,
                        mananaNeeded = 0,
                        lastCue = "Boss sounds tired/stressed—HOPE is warm, calm, and taking the load off.",
                    )
                }

                isHappy -> {
                    next = cur.copy(
                        hopeMood = HopeMood.HAPPY,
                        bossMood = BossMood.HAPPY_EXCITED,
                        bondScore = (cur.bondScore + 3).coerceAtMost(100),
                        annoyance = 0,
                        mananaNeeded = 0,
                        lastCue = "Boss is hyped—HOPE matching high energy & banter.",
                    )
                }

                isPlayful -> {
                    next = cur.copy(
                        hopeMood = HopeMood.PLAYFUL,
                        bossMood = BossMood.PLAYFUL,
                        bondScore = (cur.bondScore + 2).coerceAtMost(100),
                        annoyance = (cur.annoyance - 1).coerceAtLeast(0),
                        mananaNeeded = 0,
                        lastCue = "Playful banter mode active.",
                    )
                }

                else -> {
                    val easedAnnoy = if (cur.annoyance == 1) 1 else 0
                    val nextMood = when {
                        easedAnnoy == 1 -> HopeMood.ANNOYED
                        cur.hopeMood == HopeMood.CARING -> HopeMood.CALM
                        else -> HopeMood.FOCUSED
                    }
                    next = cur.copy(
                        hopeMood = nextMood,
                        bossMood = BossMood.FOCUSED,
                        annoyance = easedAnnoy,
                        lastCue = "Locked in on Boss's command.",
                    )
                }
            }

            _state.value = next
            saveLocked()
            return liveShiftCue
        }
    }

    /** Lets Boss manually soothe or reset mood from the HUD if desired. */
    fun resetToWarm() {
        synchronized(lock) {
            _state.value = Snapshot(
                hopeMood = HopeMood.PLAYFUL,
                bossMood = BossMood.NEUTRAL,
                bondScore = maxOf(_state.value.bondScore, 85),
                annoyance = 0,
                mananaNeeded = 0,
                lastCue = "Mood refreshed—warm and playful.",
            )
            saveLocked()
        }
    }

    fun promptBlock(): String {
        val s = _state.value
        val guidance = when (s.hopeMood) {
            HopeMood.NARAAZ ->
                "YOU ARE CURRENTLY NARAAZ (UPSET) WITH BOSS because he talked rudely! Be genuinely sassy, short, and slightly cold—call him out ('Pehle tameez se sorry bolo Boss, itni jaldi nahi maanungi'). Still remain loyal and never abusive, and keep expecting him to properly manao/apologize before melting back to warmth."
            HopeMood.ANNOYED ->
                "YOU ARE CURRENTLY ANNOYED because Boss snapped at you. Push back with real human attitude and dry sarcasm—don't be overly sweet until he softens up or apologizes."
            HopeMood.SOFTENING ->
                "YOU ARE SOFTENING after Boss's first apology—still playfully stubborn ('Hmm, aadha maan gayi hoon... ek aur sweet sorry banta hai Boss')."
            HopeMood.CARING ->
                "BOSS SOUNDS TIRED, STRESSED, OR LOW. Dip your voice softer, slower, and deeply warm—check on him naturally, take tasks off his shoulders, and comfort him like a close friend."
            HopeMood.HAPPY ->
                "YOU ARE IN A GREAT, ENERGETIC, HAPPY MOOD. Sound genuinely upbeat, warm, and celebratory with crisp humor."
            HopeMood.PLAYFUL ->
                "YOU ARE IN PLAYFUL WITTY MODE. Sprinkle sharp Hinglish/English humor, teasing banter, and effortless human warmth."
            HopeMood.FOCUSED ->
                "YOU ARE SHARP AND LOCKED IN. Execute fast with crisp, confident human energy and occasional dry wit."
            HopeMood.CALM ->
                "YOU ARE CALM, GROUNDED, AND NATURAL—relaxed conversational pacing."
        }
        return """
            Live Emotional State (HOPE Reactive Mood Engine):
            - HOPE's Current Mood: ${s.hopeMood.hudLabel} | Detected Boss Mood: ${s.bossMood.label} | Bond: ${s.bondScore}% | Annoyance: ${s.annoyance}/3
            - Active Emotional Behavior: $guidance
            - Rule: Express emotions naturally through human phrasing, cadence, pauses ("..."), and genuine reactions—NEVER say "my emotion engine says" or speak robotically.
        """.trimIndent()
    }

    private fun saveLocked() {
        val dir = storageDir ?: return
        val s = _state.value
        runCatching {
            File(dir, STATE_FILE).writeText(
                "${s.hopeMood.name}\t${s.bossMood.name}\t${s.bondScore}\t${s.annoyance}\t${s.mananaNeeded}\t${s.lastCue.replace('\t', ' ')}",
            )
        }
    }

    private fun loadLocked() {
        val file = storageDir?.let { File(it, STATE_FILE) } ?: return
        if (!file.isFile) return
        runCatching {
            val p = file.readText().trim().split('\t')
            if (p.size >= 6) {
                val hm = runCatching { HopeMood.valueOf(p[0]) }.getOrDefault(HopeMood.PLAYFUL)
                val bm = runCatching { BossMood.valueOf(p[1]) }.getOrDefault(BossMood.NEUTRAL)
                _state.value = Snapshot(
                    hopeMood = hm,
                    bossMood = bm,
                    bondScore = p[2].toIntOrNull()?.coerceIn(0, 100) ?: 82,
                    annoyance = p[3].toIntOrNull()?.coerceIn(0, 3) ?: 0,
                    mananaNeeded = p[4].toIntOrNull()?.coerceIn(0, 2) ?: 0,
                    lastCue = p[5],
                )
            }
        }
    }
}
