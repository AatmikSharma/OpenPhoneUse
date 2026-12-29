package com.phoneuse.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class HopeV14SpeedFoundationTest {

    @Test
    fun localRouterParsesSimpleCommandsOffline() {
        assertEquals(LocalCommandRouter.ParsedIntent.Torch(true), LocalCommandRouter.parse("torch on"))
        assertEquals(LocalCommandRouter.ParsedIntent.Torch(false), LocalCommandRouter.parse("flashlight band kar"))
        assertEquals(LocalCommandRouter.ParsedIntent.VolumePercent(45), LocalCommandRouter.parse("set volume 45%"))
        assertEquals(LocalCommandRouter.ParsedIntent.VolumeStep(true), LocalCommandRouter.parse("volume badhao"))
        assertEquals(LocalCommandRouter.ParsedIntent.Ringer("vibrate"), LocalCommandRouter.parse("vibrate mode"))
        assertEquals(LocalCommandRouter.ParsedIntent.MediaKey("next"), LocalCommandRouter.parse("next song"))
        assertEquals(LocalCommandRouter.ParsedIntent.SetTimer(300, "HOPE Timer"), LocalCommandRouter.parse("set timer 5 minutes"))
        assertEquals(LocalCommandRouter.ParsedIntent.SetAlarm(18, 30, "HOPE Alarm"), LocalCommandRouter.parse("set alarm 6:30 pm"))
        assertEquals(LocalCommandRouter.ParsedIntent.MathCalc("245 * 18"), LocalCommandRouter.parse("calculate 245 * 18"))
        assertEquals(LocalCommandRouter.ParsedIntent.SystemStatus, LocalCommandRouter.parse("battery kitni hai"))
        assertEquals(LocalCommandRouter.ParsedIntent.PlaySongRevanced("Kesariya"), LocalCommandRouter.parse("play Kesariya"))
        assertEquals(LocalCommandRouter.ParsedIntent.OpenApp("Termux"), LocalCommandRouter.parse("open Termux"))
        assertEquals(LocalCommandRouter.ParsedIntent.OpenApp("Chrome"), LocalCommandRouter.parse("Chrome kholo"))
    }

    @Test
    fun localRouterStrictlyRefusesRiskyAndMultiStepCommands() {
        // Hard Rule 4: Payments, sending messages, deleting, and security must NEVER shortcut locally!
        assertNull(LocalCommandRouter.parse("pay 500 rupees on UPI"))
        assertNull(LocalCommandRouter.parse("send WhatsApp message to Mom"))
        assertNull(LocalCommandRouter.parse("delete my photos"))
        assertNull(LocalCommandRouter.parse("change lock screen password"))
        // Multi-step commands must go to the full planner
        assertNull(LocalCommandRouter.parse("open YouTube and search CLAT"))
        assertNull(LocalCommandRouter.parse("Termux kholo aur git status run karo"))
    }

    @Test
    fun localRouterResolvesRevancedForMusicQueries() {
        val apps = listOf(
            AppInfo("com.spotify.music", "Spotify"),
            AppInfo("app.revanced.android.apps.youtube.music", "YT Music ReVanced"),
            AppInfo("com.termux", "Termux"),
        )
        assertEquals("app.revanced.android.apps.youtube.music", LocalCommandRouter.resolveSingleAppPackage("music", apps))
        assertEquals("com.termux", LocalCommandRouter.resolveSingleAppPackage("Termux", apps))
    }

    @Test
    fun screenDiffCacheCompressesUnchangedControlsAndCachesPaths() {
        ScreenDiffCache.resetSession()
        val full1 = "[1] Button \"Home\"\n[2] Button \"Search\"\n[3] Button \"Library\"\n[4] Text \"Song A\""
        val out1 = ScreenDiffCache.formatCompactOrDelta("com.music", 1080, 2400, full1)
        assertTrue(out1.contains("[1] Button \"Home\""))

        val full2 = "[1] Button \"Home\"\n[2] Button \"Search\"\n[3] Button \"Library\"\n[4] Text \"Song B\""
        val out2 = ScreenDiffCache.formatCompactOrDelta("com.music", 1080, 2400, full2)
        assertTrue(out2.startsWith("DELTA_SCREEN(com.music"))
        assertTrue(out2.contains("Song B"))
        assertTrue(!out2.contains("Home"))

        ScreenDiffCache.recordVerifiedPath("com.music", "Search", "com.music:id/search_btn", "ImageButton")
        val hint = ScreenDiffCache.getPathHint("com.music", "search")
        assertNotNull(hint)
        assertEquals("com.music:id/search_btn", hint!!.viewId)
    }

    @Test
    fun stepProfilerTracksAllFourTargetsAndBeforeAfterDelta() {
        val dir = File.createTempFile("hope_prof_v14", "").apply { delete(); mkdirs() }
        try {
            StepProfiler.init(dir)
            StepProfiler.recordLocalCommand("Torch", 42L)
            StepProfiler.recordBargeInStop(85L)
            StepProfiler.recordFirstSpokenResponse("LIVE", 920L)
            StepProfiler.saveBaseline()

            StepProfiler.clearCurrent()
            StepProfiler.recordLocalCommand("Torch", 28L)
            StepProfiler.recordBargeInStop(70L)
            StepProfiler.recordFirstSpokenResponse("LIVE", 740L)

            val report = StepProfiler.reportText()
            assertTrue(report.contains("Local commands: 28ms [PASS"))
            assertTrue(report.contains("Voice barge-in stop: 70ms [PASS"))
            assertTrue(report.contains("First spoken reply: 740ms [PASS"))
            assertTrue(report.contains("[Before vs After Comparison]"))
        } finally {
            dir.deleteRecursively()
        }
    }
}
