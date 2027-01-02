package com.phoneuse.agent

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class HopeV24PersonalityAndSearchTest {

    @Before
    fun setUp() {
        HopePersonalityEngine.deactivateRuntimeModeForTest()
        HopePersonalityEngine.setMood(HopePersonalityEngine.HopeMood.FIERY)
        HopePersonalityEngine.setZeroConfirmEnabled(true)
        HopePersonalityEngine.setAdvisorEnabled(true)
    }

    @After
    fun tearDown() {
        HopePersonalityEngine.deactivateRuntimeModeForTest()
        HopePersonalityEngine.setMood(HopePersonalityEngine.HopeMood.FIERY)
    }

    @Test
    fun emotionsReactToScoldingPraiseAndKeepFieryDefault() {
        assertEquals(HopePersonalityEngine.HopeMood.FIERY, HopePersonalityEngine.mood.value)

        assertEquals(
            HopePersonalityEngine.HopeMood.ANGRY,
            HopePersonalityEngine.reactToUserMessage("chup kar aur jaldi kar ye kaam"),
        )
        assertEquals(
            HopePersonalityEngine.HopeMood.SAD,
            HopePersonalityEngine.reactToUserMessage("you are useless and worst"),
        )
        assertEquals(
            HopePersonalityEngine.HopeMood.HAPPY,
            HopePersonalityEngine.reactToUserMessage("shabash awesome work thank you"),
        )
    }

    @Test
    fun promptBlockIncludesLiveClockAdvisorZeroNakhreAndScreenRead() {
        val block = HopePersonalityEngine.buildMasterPromptBlock()
        assertTrue(block.contains("EXACT LIVE CLOCK"))
        assertTrue(block.contains("ZERO CONFIRMATIONS"))
        assertTrue(block.contains("STRICT ADVISOR MODE"))
        assertTrue(block.contains("LOUD & CLEAR SCREEN VISION"))
        assertTrue(HopePersonalityEngine.isScreenReadRequest("screen read karo jaldi"))
    }

    @Test
    fun autoConfirmStaysIsolatedInJvmTestsAndActivatesAtRuntime() {
        assertFalse(HopePersonalityEngine.isAutoConfirmActive())
        HopePersonalityEngine.activateRuntimeMode()
        assertTrue(HopePersonalityEngine.isAutoConfirmActive())
    }

    @Test
    fun instantClockAnswersExactTimeAndDateOffline() {
        val timeAns = HopeWebIntelTurboEngine.tryInstantClockAnswer("what time is it")
        val dateAns = HopeWebIntelTurboEngine.tryInstantClockAnswer("aaj kya date hai")
        assertNotNull(timeAns)
        assertNotNull(dateAns)
        assertEquals("Bruce Wayne", HopeWebIntelTurboEngine.cleanTopicQuery("What do we know about Bruce Wayne?"))
    }
}
