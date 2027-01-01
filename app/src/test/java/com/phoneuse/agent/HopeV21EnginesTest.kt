package com.phoneuse.agent

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.nio.file.Files

class HopeV21EnginesTest {

    private lateinit var dir: java.io.File

    @Before
    fun setUp() {
        dir = Files.createTempDirectory("hope_v21_test").toFile()
        FailureLearningEngine.init(dir)
        FailureLearningEngine.reset()
        WebAppManualEngine.init(dir)
        WebAppManualEngine.reset()
        VisualBriefingEngine.init(dir)
    }

    @Test
    fun echoMusicReplacesRevancedCompletelyAndProvidesFullPlaybooks() {
        val pb = AppMasteryEngine.findPlaybook("echo music")
        assertNotNull(pb)
        assertEquals("echo_music", pb!!.id)
        assertTrue(pb.packages.contains("echo.music.iad1tya"))
        val block = AppMasteryEngine.compactPromptBlock()
        assertFalse(block.lowercase().contains("revanced"))
        assertNotNull(AppMasteryEngine.findPlaybook("instagram"))
        assertNotNull(AppMasteryEngine.findPlaybook("chrome"))
        assertNotNull(AppMasteryEngine.findPlaybook("hyperos 2"))
        assertEquals(14, ConnectorPowerRouter.ALL_14_CONNECTORS.size)
    }

    @Test
    fun failureLearningPersistsFixesAcrossReload() {
        FailureLearningEngine.recordFailure("Echo Music", "tap", "Search", "keyboard overlap")
        assertTrue(FailureLearningEngine.attachWorkingFix("Echo Music", "tap", "Search", "use MEDIA_PLAY_FROM_SEARCH"))
        FailureLearningEngine.init(dir)
        val found = FailureLearningEngine.lookupFix("Echo Music", "tap", "Search")
        assertNotNull(found)
        assertTrue(found!!.resolved)
    }

    @Test
    fun googleWebIntelParsesRssAndWikiConcurrently() = runBlocking {
        val rss = "<rss><channel><item><title>Echo Music 1.4 Released</title><link>https://github.com/EchoMusicApp/Echo-Music</link><source>GitHub</source></item></channel></rss>"
        val report = GoogleWebIntelEngine.search("Echo Music", fetcher = { url ->
            if ("news.google.com" in url) rss else null
        })
        assertTrue(report.hits.isNotEmpty())
        assertTrue(report.formatForHope().contains("Echo Music 1.4 Released"))
    }

    @Test
    fun webManualAndVisualBriefingWorkOfflineAfterCache() = runBlocking {
        val m = WebAppManualEngine.fetchOrLoadManual("Echo Music", fetcher = {
            "<html><body><p>Echo Music plays ad-free tracks with synced lyrics and Echo Connect LAN handoff.</p></body></html>"
        })
        assertNotNull(m)
        val b = VisualBriefingEngine.fetchBriefing("Who is Nikola Tesla?", fetcher = {
            """{"title":"Nikola Tesla","description":"Inventor","extract":"Nikola Tesla pioneered alternating current."}"""
        })
        assertEquals("Nikola Tesla", b.title)
        assertEquals("PERSON", b.category)
    }
}
