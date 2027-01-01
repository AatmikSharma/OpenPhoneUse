package com.phoneuse.mesh

import org.json.JSONObject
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
        val opPayload = JSONObject().apply {
            put("instance_id", "inst-oneplus-12r")
            put("device_name", "OnePlus 12R")
            put("model", "OnePlus 12R")
            put("battery_pct", 84)
            put("charging", true)
            put("ram_used_pct", 52)
            put("accessibility_on", true)
            put("foreground_app", "WhatsApp")
        }
        val op = WifiMeshEngine.applyPingResult("192.168.1.42", 47822, opPayload, 14L)
        assertTrue(op.online)
        assertEquals(84, op.batteryPct)

        val pocoPayload = JSONObject().apply {
            put("instance_id", "inst-poco-c61")
            put("device_name", "POCO C61")
            put("model", "POCO C61")
            put("battery_pct", 37)
            put("charging", false)
            put("ram_used_pct", 68)
            put("accessibility_on", false)
            put("foreground_app", "YouTube")
        }
        val poco = WifiMeshEngine.applyPingResult("192.168.1.42", 47822, pocoPayload, 19L)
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
        val hdr = WifiMeshEngine.computeAuthHeader(body, tsSec = 1_700_000_000L)
        assertTrue(WifiMeshEngine.verifyAuthHeader(hdr, body, nowSec = 1_700_000_010L))
        assertFalse(WifiMeshEngine.verifyAuthHeader(hdr, body, nowSec = 1_700_000_500L))
    }
}
