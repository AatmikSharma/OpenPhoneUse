package com.phoneuse.ui.glass

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/**
 * Spacecraft Instrument Graphics & Power Controls:
 * - lowPowerMode: caps 3D orb lattice density & frame cadence (~20fps), disables tilt sensor & AGSL shaders.
 * - reducedMotion: freezes orbital rotation & tilt shifts while preserving crisp state indicators.
 */
object GraphicsSettings {
    private const val STORE_FILE = "graphics_prefs.tsv"

    data class State(
        val lowPowerMode: Boolean = false,
        val reducedMotion: Boolean = false,
    )

    private val lock = Any()
    private var storageDir: File? = null

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    fun init(dir: File) {
        synchronized(lock) {
            storageDir = dir
            runCatching { dir.mkdirs() }
            val file = File(dir, STORE_FILE)
            if (file.isFile) {
                runCatching {
                    val p = file.readText().trim().split('\t')
                    if (p.size >= 2) {
                        _state.value = State(
                            lowPowerMode = p[0].toBoolean(),
                            reducedMotion = p[1].toBoolean(),
                        )
                    }
                }
            }
        }
    }

    fun setLowPowerMode(enabled: Boolean) {
        synchronized(lock) {
            _state.value = _state.value.copy(lowPowerMode = enabled)
            saveLocked()
        }
    }

    fun setReducedMotion(enabled: Boolean) {
        synchronized(lock) {
            _state.value = _state.value.copy(reducedMotion = enabled)
            saveLocked()
        }
    }

    private fun saveLocked() {
        val dir = storageDir ?: return
        val s = _state.value
        runCatching { File(dir, STORE_FILE).writeText("${s.lowPowerMode}\t${s.reducedMotion}") }
    }
}
