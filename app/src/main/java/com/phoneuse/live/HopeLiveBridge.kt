package com.phoneuse.live

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * HOPE v22 Live Mode State Bus & Crash-Proof Starter.
 * - Prevents rapid-tap foreground service crashes ("HOPE keeps stopping").
 * - Verifies RECORD_AUDIO permission BEFORE calling startForegroundService (Android 14+/HyperOS).
 * - Keeps Live Mode strictly in-app when inAppOnly = true (suppressing moveTaskToBack).
 */
object HopeLiveBridge {

    const val EXTRA_IN_APP_ONLY = "in_app_only"

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    private val _status = MutableStateFlow("Ready")
    val status: StateFlow<String> = _status.asStateFlow()

    private val _audioLevel = MutableStateFlow(0f)
    val audioLevel: StateFlow<Float> = _audioLevel.asStateFlow()

    private val _speaking = MutableStateFlow(false)
    val speaking: StateFlow<Boolean> = _speaking.asStateFlow()

    private val _micMuted = MutableStateFlow(false)
    val micMuted: StateFlow<Boolean> = _micMuted.asStateFlow()

    private val _inAppOnly = MutableStateFlow(true)
    val inAppOnly: StateFlow<Boolean> = _inAppOnly.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    @Volatile private var lastStartAttemptMs: Long = 0L
    @Volatile private var micToggleHook: ((Boolean) -> Unit)? = null

    fun hasRecordAudioPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    fun setInAppOnly(value: Boolean) {
        _inAppOnly.value = value
    }

    fun clearError() {
        _lastError.value = null
    }

    fun reportError(message: String) {
        _lastError.value = message
        _status.value = message
        _running.value = false
        _speaking.value = false
        _audioLevel.value = 0f
    }

    fun markStarting(inApp: Boolean) {
        _inAppOnly.value = inApp
        _lastError.value = null
        _running.value = true
        _status.value = "Connecting…"
    }

    fun updateTelemetry(
        statusText: String? = null,
        level: Float? = null,
        isSpeaking: Boolean? = null,
        isMicOn: Boolean? = null,
    ) {
        if (!statusText.isNullOrBlank()) _status.value = statusText
        if (level != null) _audioLevel.value = level.coerceIn(0f, 1f)
        if (isSpeaking != null) _speaking.value = isSpeaking
        if (isMicOn != null) _micMuted.value = !isMicOn
    }

    fun markStopped(finalStatus: String = "Ready") {
        _running.value = false
        _speaking.value = false
        _audioLevel.value = 0f
        _status.value = finalStatus
        micToggleHook = null
    }

    fun bindMicToggle(hook: (Boolean) -> Unit) {
        micToggleHook = hook
    }

    fun toggleMic(): Boolean {
        val nextMuted = !_micMuted.value
        _micMuted.value = nextMuted
        runCatching { micToggleHook?.invoke(!nextMuted) }
        return nextMuted
    }

    fun startLiveSafely(
        context: Context,
        control: Boolean = true,
        handsFree: Boolean = true,
        shareScreen: Boolean = false,
        inAppOnly: Boolean = true,
    ): Boolean {
        val now = System.currentTimeMillis()
        if (_running.value && now - lastStartAttemptMs < 2000L) {
            return true
        }
        if (now - lastStartAttemptMs < 1100L) {
            return false
        }
        lastStartAttemptMs = now

        if (!hasRecordAudioPermission(context)) {
            reportError("Microphone permission is required for HOPE Live.")
            return false
        }

        _inAppOnly.value = inAppOnly
        _lastError.value = null
        _status.value = "Starting HOPE Live…"

        val intent = Intent(context.applicationContext, LiveService::class.java).apply {
            putExtra(LiveService.CONTROL, control)
            putExtra(LiveService.HANDS_FREE, handsFree)
            putExtra(LiveService.SHARE_SCREEN, shareScreen)
            putExtra(EXTRA_IN_APP_ONLY, inAppOnly)
        }

        val launched = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ContextCompat.startForegroundService(context.applicationContext, intent)
            } else {
                context.applicationContext.startService(intent)
            }
            true
        }.getOrElse { err ->
            reportError("Could not start Live service: ${err.message ?: "check permissions"}")
            false
        }

        if (launched) {
            _running.value = true
        }
        return launched
    }

    fun stopLiveSafely(context: Context) {
        runCatching {
            val stopIntent = Intent(context.applicationContext, LiveService::class.java).apply {
                action = "com.phoneuse.live.STOP"
            }
            context.applicationContext.startService(stopIntent)
        }.onFailure {
            runCatching {
                context.applicationContext.stopService(
                    Intent(context.applicationContext, LiveService::class.java),
                )
            }
        }
        markStopped("Ready")
    }
}
