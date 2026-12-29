package com.phoneuse.app

import android.content.Context
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import com.phoneuse.agent.StepProfiler
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Streams Chat replies aloud sentence-by-sentence as tokens arrive from the model,
 * instead of waiting for the entire response to complete.
 * Uses TextToSpeech.QUEUE_ADD so earlier clauses finish smoothly without clipping,
 * and records real first-spoken-response latency into [StepProfiler].
 */
object StreamingSpeaker {
    private val lock = Any()
    private var tts: TextToSpeech? = null
    @Volatile private var ready = false
    private val pendingBeforeReady = ArrayList<Pair<String, String>>()
    private val firstClauseLogged = AtomicBoolean(false)
    @Volatile private var turnStartElapsedMs: Long = 0L

    private val CLAUSE_BOUNDARY = Regex("[.!?।\\n]")

    fun beginTurn(context: Context, startElapsedMs: Long = SystemClock.elapsedRealtime()) {
        stop()
        turnStartElapsedMs = startElapsedMs
        firstClauseLogged.set(false)
        ensureInit(context.applicationContext)
    }

    /** Extracts complete speakable clauses from streaming text and returns the remaining unsent buffer. */
    fun pushDelta(context: Context, buffer: String, langTag: String?): String {
        if (buffer.length < 22) return buffer
        val match = CLAUSE_BOUNDARY.findAll(buffer).lastOrNull() ?: return buffer
        val cutAt = match.range.last + 1
        if (cutAt < 18) return buffer
        val speakable = cleanForSpeech(buffer.substring(0, cutAt))
        val remainder = buffer.substring(cutAt)
        if (speakable.length >= 4) {
            enqueueClause(context.applicationContext, speakable, langTag.orEmpty())
        }
        return remainder
    }

    fun flushRemainder(context: Context, remainder: String, langTag: String?) {
        val speakable = cleanForSpeech(remainder)
        if (speakable.length >= 2) {
            enqueueClause(context.applicationContext, speakable, langTag.orEmpty())
        }
    }

    fun stop() {
        synchronized(lock) {
            pendingBeforeReady.clear()
            runCatching { tts?.stop() }
        }
    }

    private fun ensureInit(appContext: Context) {
        synchronized(lock) {
            if (tts != null) return
            tts = TextToSpeech(appContext) { status ->
                synchronized(lock) {
                    if (status == TextToSpeech.SUCCESS) {
                        ready = true
                        for ((clause, tag) in pendingBeforeReady) {
                            speakNowLocked(clause, tag)
                        }
                        pendingBeforeReady.clear()
                    } else {
                        pendingBeforeReady.clear()
                    }
                }
            }
        }
    }

    private fun enqueueClause(appContext: Context, clause: String, langTag: String) {
        ensureInit(appContext)
        synchronized(lock) {
            if (!ready) {
                pendingBeforeReady.add(clause to langTag)
                return
            }
            speakNowLocked(clause, langTag)
        }
    }

    private fun speakNowLocked(clause: String, langTag: String) {
        val engine = tts ?: return
        if (langTag.isNotBlank()) {
            runCatching { engine.language = Locale.forLanguageTag(langTag) }
        }
        if (firstClauseLogged.compareAndSet(false, true) && turnStartElapsedMs > 0L) {
            val latencyMs = (SystemClock.elapsedRealtime() - turnStartElapsedMs).coerceAtLeast(1L)
            StepProfiler.recordFirstSpokenResponse("CHAT", latencyMs)
        }
        runCatching {
            engine.speak(clause, TextToSpeech.QUEUE_ADD, null, "hope_${System.nanoTime()}")
        }
    }

    internal fun cleanForSpeech(raw: String): String = raw
        .replace(Regex("```[\\s\\S]*?```"), " ")
        .replace(Regex("[*_`#~]+"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
}
