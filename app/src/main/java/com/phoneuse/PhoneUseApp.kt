package com.phoneuse

import android.app.Application
import android.os.SystemClock
import com.phoneuse.agent.AdaptiveBrain
import com.phoneuse.agent.EmotionEngine
import com.phoneuse.agent.FeatureForge
import com.phoneuse.agent.HopeMemoryStore
import com.phoneuse.agent.ProactiveEngine
import com.phoneuse.agent.StepProfiler
import com.phoneuse.app.AppGraph
import com.phoneuse.i18n.Lang
import com.phoneuse.live.VoiceAuthEngine
import com.phoneuse.mesh.WifiMeshEngine
import com.phoneuse.ui.glass.GraphicsSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import org.osmdroid.config.Configuration
import java.io.File

class PhoneUseApp : Application() {
    private val bootScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        val bootStartNs = SystemClock.elapsedRealtimeNanos()
        super.onCreate()
        updateLanguage(resources.configuration)
        AppGraph.init(this)

        // Move all disk I/O & Android Keystore AES-GCM engine init off the main thread in parallel!
        val dir = filesDir
        val cache = cacheDir
        bootScope.launch {
            StepProfiler.init(File(dir, "step_profiler"))
            val tasks = listOf(
                async { AdaptiveBrain.init(File(dir, "adaptive_brain")) },
                async { HopeMemoryStore.init(File(dir, "hope_memory")) },
                async { VoiceAuthEngine.init(File(dir, "voice_auth")) },
                async { EmotionEngine.init(File(dir, "emotion_engine")) },
                async { FeatureForge.init(File(dir, "feature_forge")) },
                async { ProactiveEngine.init(File(dir, "proactive_help")) },
                async { GraphicsSettings.init(File(dir, "graphics_prefs")) },
                async { WifiMeshEngine.init(this@PhoneUseApp, File(dir, "wifi_mesh")) },
                async {
                    Configuration.getInstance().apply {
                        userAgentValue = "PhoneUse/${BuildConfig.VERSION_NAME}"
                        osmdroidBasePath = File(cache, "osmdroid")
                        osmdroidTileCache = File(cache, "osmdroid/tiles")
                    }
                },
            )
            tasks.awaitAll()
            val bootMs = ((SystemClock.elapsedRealtimeNanos() - bootStartNs) / 1_000_000L).coerceAtLeast(1L)
            StepProfiler.recordColdStart(bootMs)
        }
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        updateLanguage(newConfig)
    }

    /** A per-app language (Android 13+) wins: a configuration change can carry the system's languages instead. */
    private fun updateLanguage(config: android.content.res.Configuration) {
        val perApp = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            getSystemService(android.app.LocaleManager::class.java).applicationLocales
        } else {
            android.os.LocaleList.getEmptyLocaleList()
        }
        Lang.update(if (perApp.isEmpty) config.locales else perApp)
        com.phoneuse.i18n.Region.update(android.content.res.Resources.getSystem().configuration.locales)
    }
}
