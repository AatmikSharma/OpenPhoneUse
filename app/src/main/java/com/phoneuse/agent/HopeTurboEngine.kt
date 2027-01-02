package com.phoneuse.agent

import com.phoneuse.service.SettleSpeed
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * HOPE v23 Turbo Speed Engine.
 * Accelerates all agentic tasks (Chat AgentLoop + Live Mode) without breaking
 * baseline unit-test defaults or safety confirmations:
 *  1. Compresses runtime UI settle waits to 0.42x (unless user explicitly chose Slow).
 *  2. Enables Speculation overlap so the next LLM turn starts while UI animations settle.
 *  3. Injects a concise multi-action batching + direct-intent directive to cut LLM round-trips.
 */
object HopeTurboEngine {

    const val TURBO_SETTLE_SCALE: Double = 0.42
    const val STANDARD_SETTLE_SCALE: Double = 1.0

    const val TURBO_PROMPT_DIRECTIVE: String =
        "\n\n[HOPE TURBO SPEED MODE]\n" +
        "- Minimize LLM round-trips: whenever 2+ consecutive actions are deterministic on the current screen " +
        "(e.g., tap field + type text + press enter, or open menu + tap option), combine them in ONE `batch` call.\n" +
        "- Always prefer direct 1-shot intents (`launch_app`, `open_uri`, `open_panel`) over tapping through launcher pages or settings menus.\n" +
        "- Never repeat unnecessary verification reads once the screen already confirms success; finish immediately with a concise answer."

    private val _enabled = MutableStateFlow(true)
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    fun isEnabled(): Boolean = _enabled.value

    fun setEnabled(value: Boolean) {
        _enabled.value = value
        if (value) {
            applyRuntimeBoost()
        } else {
            runCatching { SettleSpeed.scale = STANDARD_SETTLE_SCALE }.getOrNull()
        }
    }

    /**
     * Returns the runtime settle multiplier.
     * - Turbo ON + Normal/Fast speed (baseScale <= 1.0): clamps to 0.42x for snappy execution.
     * - Turbo ON + explicit Slow speed (baseScale > 1.0): respects user's Slow setting.
     * - Turbo OFF: returns baseScale unchanged.
     */
    fun effectiveSettleScale(baseScale: Double): Double {
        if (!_enabled.value) return baseScale
        return if (baseScale <= 1.0) minOf(baseScale, TURBO_SETTLE_SCALE) else baseScale
    }

    /**
     * Activates Turbo runtime speed knobs (SettleSpeed + Speculation overlap).
     * Safe to call from AgentRunner, LiveService, and UI toggles.
     */
    fun applyRuntimeBoost(baseScale: Double = SettleSpeed.scale) {
        if (!_enabled.value) return
        runCatching {
            SettleSpeed.scale = effectiveSettleScale(baseScale)
        }.getOrNull()
        runCatching {
            Speculation.enabled = true
        }.getOrNull()
    }

    /**
     * Appends the compact batching & direct-intent directive when Turbo is active.
     */
    fun promptSuffix(): String = if (_enabled.value) TURBO_PROMPT_DIRECTIVE else ""
}
