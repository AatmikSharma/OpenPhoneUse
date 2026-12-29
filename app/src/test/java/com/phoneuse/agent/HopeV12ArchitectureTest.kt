package com.phoneuse.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class HopeV12ArchitectureTest {

    @Test
    fun ownerProfileBindsExclusivelyToAatmikSharma() {
        assertEquals("HOPE", OwnerProfile.ASSISTANT_NAME)
        assertEquals("Aatmik Sharma", OwnerProfile.OWNER_NAME)
        assertTrue(OwnerProfile.verifyOwnerBinding("Aatmik Sharma"))
        assertFalse(OwnerProfile.verifyOwnerBinding("Other Person"))
    }

    @Test
    fun sensitiveDataFilterBlocksPasswordsOtpsAndCards() {
        assertFalse(SensitiveDataFilter.isSafeToStore("My bank password is secret123"))
        assertFalse(SensitiveDataFilter.isSafeToStore("OTP is 482910"))
        assertFalse(SensitiveDataFilter.isSafeToStore("Card 4532 0151 1283 0366"))
        assertFalse(SensitiveDataFilter.isSafeToStore("sk-1234567890abcdef1234567890"))
        assertTrue(SensitiveDataFilter.isSafeToStore("My brother likes cricket and biryani"))
        assertTrue(SensitiveDataFilter.isSensitiveUiField("Enter UPI PIN"))
        assertTrue(SensitiveDataFilter.isRiskyActionText("Pay Rs 500 now"))
        assertFalse(SensitiveDataFilter.isRiskyActionText("Open YouTube Music ReVanced"))
    }

    @Test
    fun taskLoopGuardDetectsRepeatedLoopAndLogsRealSteps() {
        TaskLoopGuard.resetTask()
        TaskLoopGuard.clearLog()
        val v1 = TaskLoopGuard.recordStep("tap_target", "Search", "music", 40L, screenChanged = true, ok = true)
        assertTrue(v1 is TaskLoopGuard.GuardVerdict.Continue)
        val v2 = TaskLoopGuard.recordStep("tap_target", "Search", "music", 45L, screenChanged = true, ok = true)
        assertTrue(v2 is TaskLoopGuard.GuardVerdict.Continue)
        val v3 = TaskLoopGuard.recordStep("tap_target", "Search", "music", 50L, screenChanged = true, ok = true)
        assertTrue(v3 is TaskLoopGuard.GuardVerdict.StopAndAsk)
        assertEquals(3, TaskLoopGuard.log.value.size)
    }

    @Test
    fun memoryStoreSupportsEditPinReplaceAndRejectsSecrets() {
        val dir = File.createTempFile("hope_mem_test", "").apply { delete(); mkdirs() }
        try {
            HopeMemoryStore.init(dir)
            assertFalse(HopeMemoryStore.rememberFact("My OTP is 998877", "general"))
            assertTrue(HopeMemoryStore.rememberFact("Favorite drink: Cold Coffee", "preference", "Boss", "Test"))
            assertTrue(HopeMemoryStore.rememberFact("Favorite drink: Masala Chai", "preference", "Boss", "Test"))

            val bossFacts = HopeMemoryStore.queryFacts(folder = "Boss", search = "Favorite drink")
            assertEquals(1, bossFacts.size)
            assertTrue(bossFacts.first().text.contains("Masala Chai"))

            val id = bossFacts.first().id
            assertTrue(HopeMemoryStore.togglePin(id))
            assertTrue(HopeMemoryStore.editFact(id, "Favorite drink: Iced Matcha"))
            val edited = HopeMemoryStore.queryFacts(folder = "Boss", search = "Iced Matcha").single()
            assertTrue(edited.pinned)
            assertEquals("Edited", edited.source)
            assertTrue(HopeMemoryStore.deleteFact(id))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun teachModeBlocksSecretsAndSupportsParameterizedReplay() {
        val dir = File.createTempFile("hope_brain_test", "").apply { delete(); mkdirs() }
        try {
            AdaptiveBrain.init(dir)
            AdaptiveBrain.startTeaching("Play Mood")
            assertTrue(AdaptiveBrain.recordGuidedStep("open_app", "YouTube Music ReVanced"))
            assertFalse(AdaptiveBrain.recordGuidedStep("type_in_field", "Enter password", "hunter2"))
            assertTrue(AdaptiveBrain.recordGuidedStep("type_in_field", "Search", "{song}"))
            val saved = AdaptiveBrain.finishTeaching("Play Mood", "play mood")
            assertNotNull(saved)
            assertEquals(2, saved!!.steps.size)

            val resolved = AdaptiveBrain.resolveWorkflowSteps(saved, "Kesariya")
            assertEquals("Kesariya", resolved[1].value)
            assertTrue(AdaptiveBrain.renameWorkflow("Play Mood", "Play Track"))
            assertNotNull(AdaptiveBrain.findWorkflow("Play Track"))
            assertTrue(AdaptiveBrain.deleteWorkflow("Play Track"))
            assertNull(AdaptiveBrain.findWorkflow("Play Track"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun proactiveEngineRespectsOptInQuietHoursAndDailyCap() {
        val dir = File.createTempFile("hope_proactive_test", "").apply { delete(); mkdirs() }
        try {
            ProactiveEngine.init(dir)
            // All sources default OFF -> zero suggestions
            val off = ProactiveEngine.refreshSuggestions(batteryPct = 10, hourOfDay = 14, dayKey = "2026-12-29")
            assertTrue(off.isEmpty())

            // Enable battery only + test quiet hours suppression
            ProactiveEngine.updateConfig { it.copy(batteryOn = true, quietStartHour = 23, quietEndHour = 7, dailyLimit = 2) }
            val quiet = ProactiveEngine.refreshSuggestions(batteryPct = 12, hourOfDay = 2, dayKey = "2026-12-29")
            assertTrue(quiet.isEmpty())

            val active = ProactiveEngine.refreshSuggestions(batteryPct = 12, hourOfDay = 14, dayKey = "2026-12-29")
            assertEquals(1, active.size)
            assertTrue(active.first().whyAmISeeingThis.startsWith("Why am I seeing this:"))
        } finally {
            dir.deleteRecursively()
        }
    }
}
