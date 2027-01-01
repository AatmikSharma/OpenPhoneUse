package com.phoneuse.mesh

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.nio.file.Files

class WifiMeshV21Test {

    @Before
    fun setUp() {
        val tmpDir = Files.createTempDirectory("hope_mesh_test").toFile()
        WifiMeshEngine.initForTest(tmpDir, instanceId = "hope-local-pad6")
    }

    @Test
    fun peerBindingByInstanceIdPreventsCrossDeviceBleedAndClearsOfflineStats() {
        val op = WifiMeshEngine.applyPingFields(
            ip = "192.168.1.42",
            port = 47822,
            remoteInstanceId = "inst-oneplus-12r",
            remoteName = "OnePlus 12R",
            remoteModel = "OnePlus 12R",
            batteryPct = 84,
            charging = true,
            ramUsedPct = 52,
            accessibilityOn = true,
            foregroundApp = "WhatsApp",
            rttMs = 14L,
        )
        assertTrue(op.online)
        assertEquals(84, op.batteryPct)

        val poco = WifiMeshEngine.applyPingFields(
            ip = "192.168.1.42",
            port = 47822,
            remoteInstanceId = "inst-poco-c61",
            remoteName = "POCO C61",
            remoteModel = "POCO C61",
            batteryPct = 37,
            charging = false,
            ramUsedPct = 68,
            accessibilityOn = false,
            foregroundApp = "YouTube",
            rttMs = 19L,
        )
        assertTrue(poco.online)
        assertEquals(37, poco.batteryPct)

        val opAfter = WifiMeshEngine.resolveDevice("OnePlus 12R")!!
        assertFalse(opAfter.online)
        assertEquals("", opAfter.ip)
        assertEquals(-1, opAfter.batteryPct)
        assertEquals(-1, opAfter.ramUsedPct)
        assertEquals("", opAfter.foregroundApp)
        assertEquals(-1L, opAfter.pingMs)
    }

    @Test
    fun authHeaderVerificationPassesAndRejectsExpiredTimestamps() {
        val body = """{"cmd":"ping"}"""
        val hdr = WifiMeshEngine.computeAuthHeader(body, timestampSec = 1_700_000_000L)
        assertTrue(WifiMeshEngine.verifyAuthHeader(hdr, body, nowSec = 1_700_000_010L))
        assertFalse(WifiMeshEngine.verifyAuthHeader(hdr, body, nowSec = 1_700_000_500L))
    }
}
