package com.phoneuse.mesh

import com.phoneuse.live.LivePanel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.ServerSocket

class HopeV18WifiMeshTest {

    @Test
    fun resolvesBossWifiEcosystemDevicesByNameAndAlias() {
        val defaults = WifiMeshEngine.defaultEcosystemDevices()
        assertEquals(3, defaults.size)
        assertEquals("Moto Pad 60 Neo", WifiMeshEngine.resolveDevice("motopad 60 neo")?.name)
        assertEquals("Moto Pad 60 Neo", WifiMeshEngine.resolveDevice("moto pad")?.name)
        assertEquals("OnePlus 12R", WifiMeshEngine.resolveDevice("one plus 12r")?.name)
        assertEquals("OnePlus 12R", WifiMeshEngine.resolveDevice("12r")?.name)
        assertEquals("POCO C61", WifiMeshEngine.resolveDevice("poco c61")?.name)
        assertEquals("POCO C61", WifiMeshEngine.resolveDevice("c61")?.name)
    }

    @Test
    fun parsesNaturalLanguageCrossDeviceCommandsInEnglishAndHinglish() {
        val p1 = WifiMeshRouter.parse("OnePlus 12R ka torch on karo")
        assertNotNull(p1)
        assertEquals("OnePlus 12R", p1!!.deviceQuery)
        assertEquals("device_control", p1.action)
        assertEquals("flashlight_on", p1.target)

        val p2 = WifiMeshRouter.parse("play Kesariya on Moto Pad 60 Neo")
        assertNotNull(p2)
        assertEquals("Moto Pad 60 Neo", p2!!.deviceQuery)
        assertEquals("play_music", p2.action)
        assertEquals("Kesariya", p2.target)

        val p3 = WifiMeshRouter.parse("open YouTube on POCO C61")
        assertNotNull(p3)
        assertEquals("POCO C61", p3!!.deviceQuery)
        assertEquals("open_app", p3.action)
        assertEquals("YouTube", p3.target)

        val p4 = WifiMeshRouter.parse("mute all my devices")
        assertNotNull(p4)
        assertTrue(p4!!.isBroadcast)
        assertEquals("device_control", p4.action)
        assertEquals("silent", p4.target)

        val p5 = WifiMeshRouter.parse("on OnePlus 12R open YouTube and search CLAT 2028")
        assertNotNull(p5)
        assertEquals("OnePlus 12R", p5!!.deviceQuery)
        assertEquals("agent_task", p5.action)

        assertNull(WifiMeshRouter.parse("torch on"))
        assertNull(WifiMeshRouter.parse("open Termux"))
    }

    @Test
    fun hmacAuthAcceptsValidSignatureAndRejectsTamperedOrExpired() {
        val body = """{"action":"ping"}"""
        val now = 1_750_000_000L
        val auth = WifiMeshEngine.computeAuthHeader(body, timestampSec = now, secretOverride = "test-secret")
        assertTrue(WifiMeshEngine.verifyAuthHeader(auth, body, nowSec = now + 5, secretOverride = "test-secret"))
        assertFalse(WifiMeshEngine.verifyAuthHeader(auth, """{"action":"status"}""", nowSec = now + 5, secretOverride = "test-secret"))
        assertFalse(WifiMeshEngine.verifyAuthHeader(auth, body, nowSec = now + 300, secretOverride = "test-secret"))
        assertFalse(WifiMeshEngine.verifyAuthHeader("bad:sig", body, nowSec = now, secretOverride = "test-secret"))
    }

    @Test
    fun riskyRemoteCommandsAreFlaggedForHardRule4Confirmation() {
        assertTrue(WifiMeshEngine.isRiskyMeshCommand("agent_task", "pay 500 rupees on UPI", ""))
        assertTrue(WifiMeshEngine.isRiskyMeshCommand("agent_task", "send WhatsApp message to Mom", ""))
        assertTrue(WifiMeshEngine.isRiskyMeshCommand("tap_target", "Delete all photos", ""))
        assertTrue(WifiMeshEngine.isRiskyMeshCommand("type_in_field", "Enter password", "secret"))
        assertFalse(WifiMeshEngine.isRiskyMeshCommand("open_app", "YouTube", ""))
        assertFalse(WifiMeshEngine.isRiskyMeshCommand("read_screen", "", ""))
    }

    @Test
    fun liveDockStartsCompactOrbOnlyAndCanBeHidden() {
        val panel = LivePanel(control = true, handsFree = true)
        assertFalse(panel.dockExpanded.value)
        assertFalse(panel.dockHidden.value)
        panel.dockHidden.value = true
        assertTrue(panel.dockHidden.value)
        panel.dockHidden.value = false
        panel.dockExpanded.value = true
        assertTrue(panel.dockExpanded.value)
    }

    @Test
    fun endToEndLoopbackTcpRoundTripAuthenticatesAndRejectsUnconfirmedRiskyAction() = runBlocking {
        val server = ServerSocket(0)
        server.soTimeout = 5000
        val port = server.localPort
        val serverJob = launch(Dispatchers.IO) {
            repeat(3) {
                val sock = server.accept()
                sock.use { s ->
                    val r = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))
                    val w = BufferedWriter(OutputStreamWriter(s.getOutputStream(), Charsets.UTF_8))
                    val line = r.readLine() ?: return@use
                    val resp = try {
                        WifiMeshEngine.processWireRequest(line, secretOverride = "loopback-key")
                    } catch (t: Throwable) {
                        """{"ok":false,"output":"${t.message}"}"""
                    }
                    w.write(resp)
                    w.newLine()
                    w.flush()
                }
            }
        }
        try {
            val pingFrame = WifiMeshEngine.wrapSignedFrame(buildJsonObject { put("action", "ping") }.toString(), secretOverride = "loopback-key")
            val pingResp = WifiMeshEngine.sendRawTcp("127.0.0.1", port, pingFrame)
            assertNotNull(pingResp)
            assertTrue(Json.parseToJsonElement(pingResp!!).jsonObject["ok"]?.jsonPrimitive?.booleanOrNull == true)

            val badFrame = WifiMeshEngine.wrapSignedFrame(buildJsonObject { put("action", "ping") }.toString(), secretOverride = "wrong-key")
            val badResp = WifiMeshEngine.sendRawTcp("127.0.0.1", port, badFrame)
            assertNotNull(badResp)
            assertFalse(Json.parseToJsonElement(badResp!!).jsonObject["ok"]?.jsonPrimitive?.booleanOrNull == true)

            val riskyPayload = buildJsonObject {
                put("action", "agent_task")
                put("target", "delete all photos")
                put("confirmed", false)
            }.toString()
            val riskyFrame = WifiMeshEngine.wrapSignedFrame(riskyPayload, secretOverride = "loopback-key")
            val riskyResp = WifiMeshEngine.sendRawTcp("127.0.0.1", port, riskyFrame)
            assertNotNull(riskyResp)
            val riskyObj = Json.parseToJsonElement(riskyResp!!).jsonObject
            assertFalse(riskyObj["ok"]?.jsonPrimitive?.booleanOrNull == true)
            assertTrue(riskyObj["output"]?.jsonPrimitive?.content.orEmpty().contains("Confirmation required"))
        } finally {
            serverJob.join()
            server.close()
        }
    }
}
