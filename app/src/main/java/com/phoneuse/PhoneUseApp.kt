package com.phoneuse

import android.app.Application
import com.phoneuse.agent.AdaptiveBrain
import com.phoneuse.agent.EmotionEngine
import com.phoneuse.agent.FeatureForge
import com.phoneuse.agent.ProactiveEngine
import com.phoneuse.ui.glass.GraphicsSettings
import com.phoneuse.agent.HopeMemoryStore
import com.phoneuse.live.VoiceAuthEngine
import com.phoneuse.agent.StepProfiler
import com.phoneuse.app.AppGraph
import com.phoneuse.i18n.Lang
import org.osmdroid.config.Configuration
import java.io.File

class PhoneUseApp : Application() {
    override fun onCreate() {
        super.onCreate()
        StepProfiler.init(File(filesDir, "step_profiler"))
        AdaptiveBrain.init(File(filesDir, "adaptive_brain"))
        HopeMemoryStore.init(File(filesDir, "hope_memory"))
        VoiceAuthEngine.init(File(filesDir, "voice_auth"))
        EmotionEngine.init(File(filesDir, "emotion_engine"))
        FeatureForge.init(File(filesDir, "feature_forge"))
        ProactiveEngine.init(File(filesDir, "proactive_help"))
        GraphicsSettings.init(File(filesDir, "graphics_prefs"))
        updateLanguage(resources.configuration)
        // OSM tile policy: identify the app; keep tiles in the cache dir (no storage permission needed).
        Configuration.getInstance().apply {
            userAgentValue = "PhoneUse/${BuildConfig.VERSION_NAME}"
            osmdroidBasePath = File(cacheDir, "osmdroid")
            osmdroidTileCache = File(cacheDir, "osmdroid/tiles")
        }
        AppGraph.init(this)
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
