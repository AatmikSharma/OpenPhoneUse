package com.phoneuse.agent

import com.phoneuse.service.SettleSpeed
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class HopeV23TurboTest {

    private var savedScale: Double = 1.0
    private var savedSpec: Boolean = false

    @Before
    fun setUp() {
        savedScale = SettleSpeed.scale
        savedSpec = Speculation.enabled
        HopeTurboEngine.setEnabled(true)
    }

    @After
    fun tearDown() {
        SettleSpeed.scale = savedScale
        Speculation.enabled = savedSpec
        HopeTurboEngine.setEnabled(true)
    }

    @Test
    fun turboAcceleratesNormalAndFastWhileRespectingSlow() {
        assertEquals(HopeTurboEngine.TURBO_SETTLE_SCALE, HopeTurboEngine.effectiveSettleScale(1.0), 0.001)
        assertEquals(HopeTurboEngine.TURBO_SETTLE_SCALE, HopeTurboEngine.effectiveSettleScale(0.6), 0.001)
        assertEquals(1.5, HopeTurboEngine.effectiveSettleScale(1.5), 0.001)
    }

    @Test
    fun applyRuntimeBoostActivatesSpeculationAndFastSettleScale() {
        SettleSpeed.scale = 1.0
        Speculation.enabled = false

        HopeTurboEngine.applyRuntimeBoost(1.0)

        assertEquals(HopeTurboEngine.TURBO_SETTLE_SCALE, SettleSpeed.scale, 0.001)
        assertTrue(Speculation.enabled)
        assertTrue(HopeTurboEngine.promptSuffix().contains("batch"))
    }

    @Test
    fun disablingTurboRestoresStandardScaleAndEmptyPrompt() {
        HopeTurboEngine.setEnabled(false)
        assertEquals(1.0, HopeTurboEngine.effectiveSettleScale(1.0), 0.001)
        assertEquals("", HopeTurboEngine.promptSuffix())
    }
}
