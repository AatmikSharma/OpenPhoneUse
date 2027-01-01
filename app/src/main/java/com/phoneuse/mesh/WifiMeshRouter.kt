package com.phoneuse.mesh

import com.phoneuse.risk.RiskCategory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

object WifiMeshRouter {

    data class ParsedMeshCommand(
        val deviceQuery: String,
        val isBroadcast: Boolean = false,
        val action: String = "",
        val target: String = "",
        val value: String = "",
        val rawInnerCommand: String = "",
    )

    private val BROADCAST_PHRASES = listOf("all devices", "every device", "sabhi devices", "sab devices")
    private val LIST_DEVICES_PHRASES = listOf("list devices", "mesh status", "wifi devices", "connected devices", "show devices")

    fun classifyRisk(command: String): RiskCategory {
        val lower = command.lowercase(Locale.ROOT)
        return when {
            listOf("delete", "wipe", "factory", "format", "remove").any { it in lower } -> RiskCategory.DELETE
            listOf("pay", "transfer", "upi", "bank", "money", "buy").any { it in lower } -> RiskCategory.MONEY
            listOf("password", "otp", "pin", "lock", "unlock", "root").any { it in lower } -> RiskCategory.SECURITY
            listOf("send", "message", "mail", "sms", "call", "post").any { it in lower } -> RiskCategory.SEND
            else -> RiskCategory.CHANGE
        }
    }

    fun parse(
        text: String,
        knownDevices: List<WifiMeshEngine.MeshDevice> = WifiMeshEngine.devices.value,
    ): ParsedMeshCommand? {
        val trimmed = text.trim()
        if (trimmed.isBlank()) return null
        val lower = trimmed.lowercase(Locale.ROOT)

        if (LIST_DEVICES_PHRASES.any { it in lower }) {
            return ParsedMeshCommand("", isBroadcast = true, action = "list_devices", rawInnerCommand = trimmed)
        }

        if (BROADCAST_PHRASES.any { it in lower }) {
            val action = inferAction(lower)
            return ParsedMeshCommand(
                deviceQuery = "all",
                isBroadcast = true,
                action = action.first,
                target = action.second,
                value = action.third,
                rawInnerCommand = trimmed,
            )
        }

        val matched = knownDevices.firstOrNull { dev ->
            lower.contains(dev.name.lowercase(Locale.ROOT)) ||
                dev.aliases.any { alias -> alias.length >= 3 && Regex("\\b${Regex.escape(alias)}\\b").containsMatchIn(lower) }
        } ?: return null

        val action = inferAction(lower)
        return ParsedMeshCommand(
            deviceQuery = matched.instanceId.ifBlank { matched.name },
            isBroadcast = false,
            action = action.first,
            target = action.second,
            value = action.third,
            rawInnerCommand = trimmed,
        )
    }

    private fun inferAction(lower: String): Triple<String, String, String> = when {
        "flashlight" in lower || "torch" in lower -> {
            val off = "off" in lower || "band" in lower
            Triple("torch", "", if (off) "off" else "on")
        }
        "battery" in lower || "status" in lower || "ping" in lower -> Triple("status", "", "")
        "mute" in lower || "silent" in lower -> Triple("ringer", "silent", "")
        "ring" in lower || "find" in lower -> Triple("find_device", "", "")
        else -> Triple("run_command", lower, "")
    }

    suspend fun tryExecute(
        text: String,
        confirmGate: (suspend (RiskCategory, String) -> Boolean)? = null,
    ): String? = withContext(Dispatchers.IO) {
        val parsed = parse(text) ?: return@withContext null
        if (parsed.action == "list_devices") {
            WifiMeshEngine.refreshKnownPeers()
            return@withContext WifiMeshEngine.formatDeviceList()
        }
        val risky = WifiMeshEngine.isRiskyMeshCommand(parsed.action, parsed.target, parsed.value) ||
            WifiMeshEngine.isRiskyMeshCommand(text)
        var userConfirmed = false
        if (risky && confirmGate != null) {
            val risk = classifyRisk(text)
            val allowed = confirmGate(risk, "Run '${parsed.rawInnerCommand}' on ${parsed.deviceQuery}?")
            if (!allowed) return@withContext "Cancelled LAN mesh command."
            userConfirmed = true
        }
        if (parsed.isBroadcast) {
            return@withContext WifiMeshEngine.broadcastCommand(
                action = parsed.action,
                target = parsed.target,
                value = parsed.value,
                userConfirmed = userConfirmed,
            )
        }
        val res = WifiMeshEngine.sendCommand(
            deviceQuery = parsed.deviceQuery,
            action = parsed.action,
            target = parsed.target,
            value = parsed.value,
            userConfirmed = userConfirmed,
        )
        "${res.deviceName}: ${res.output} (${res.elapsedMs}ms)"
    }

    suspend fun tryExecuteForLive(text: String): String? = tryExecute(text, confirmGate = null)
}
