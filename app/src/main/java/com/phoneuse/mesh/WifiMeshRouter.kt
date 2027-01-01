package com.phoneuse.mesh

import com.phoneuse.agent.LocalCommandRouter
import com.phoneuse.agent.SensitiveDataFilter
import com.phoneuse.risk.RiskCategory
import java.util.Locale

/**
 * Parses natural-language English, Hindi, and Hinglish cross-device commands in Chat Mode
 * targeting Boss's Wi-Fi ecosystem (Moto Pad 60 Neo, OnePlus 12R, POCO C61, custom peers,
 * or "all devices") and routes them directly over local Wi-Fi (< 150ms, works offline!).
 *
 * HARD RULE 4: Never skips confirmation for payments, sending messages, deleting, or security!
 */
object WifiMeshRouter {

    data class ParsedMeshCommand(
        val deviceQuery: String, // device name or "ALL"
        val isBroadcast: Boolean,
        val action: String,
        val target: String,
        val value: String = "",
        val rawInnerCommand: String = "",
    )

    private val BROADCAST_PHRASES = listOf(
        "all my devices", "all devices", "every device", "all phones",
        "sab devices", "saare devices", "sabhi devices", "mere sab devices", "mere saare devices",
    )

    private val LIST_DEVICES_PHRASES = listOf(
        "list my devices", "list wifi devices", "list wi-fi devices", "show my devices",
        "connected devices", "wifi ecosystem", "wi-fi ecosystem", "mesh devices",
        "mere devices dikhao", "kaunse devices connected", "scan wifi devices", "scan my devices",
    )

    /**
     * Pure parser (unit-testable on JVM).
     * Returns null when the message is for the local device only (not naming a Wi-Fi peer or all devices).
     */
    fun parse(rawText: String, knownDevices: List<WifiMeshEngine.MeshDevice> = WifiMeshEngine.devices.value): ParsedMeshCommand? {
        val text = rawText.trim().replace(Regex("\\s+"), " ")
        if (text.length < 4) return null
        val lower = text.lowercase(Locale.US)

        // 0. List or scan Wi-Fi devices
        if (LIST_DEVICES_PHRASES.any { it in lower }) {
            val scan = lower.contains("scan") || lower.contains("find") || lower.contains("discover")
            return ParsedMeshCommand("ALL", isBroadcast = false, action = if (scan) "scan" else "list", target = "")
        }

        // 1. Check broadcast phrases ("all my devices", "sab devices")
        var matchedDeviceName: String? = null
        var isBroadcast = false
        var matchedPhrase = ""

        for (bp in BROADCAST_PHRASES) {
            if (bp in lower) {
                matchedDeviceName = "ALL"
                isBroadcast = true
                matchedPhrase = bp
                break
            }
        }

        // 2. Otherwise check specific ecosystem device names & aliases (longest match wins!)
        if (matchedDeviceName == null) {
            val aliasPairs = knownDevices.flatMap { d ->
                (listOf(d.name.lowercase(Locale.US)) + d.aliases).distinct().map { alias -> alias to d.name }
            }.sortedByDescending { it.first.length }

            for ((alias, canonicalName) in aliasPairs) {
                if (alias.length < 3) continue
                val boundary = Regex("(?<![a-z0-9])${Regex.escape(alias)}(?![a-z0-9])", RegexOption.IGNORE_CASE)
                if (boundary.containsMatchIn(lower)) {
                    matchedDeviceName = canonicalName
                    matchedPhrase = alias
                    break
                }
            }
        }

        if (matchedDeviceName == null) return null

        // 3. Strip ONLY the device phrase and prepositions/postpositions directly adjacent to it
        //    (so command words like "torch on" or "turn on" are never stripped!)
        val escaped = Regex.escape(matchedPhrase)
        val deviceWithPrep = Regex(
            "(?:(?<![a-z0-9])(?:on|in|from|of|to)\\s+)?" +
                "(?:(?<![a-z0-9])(?:my|mere|meri|mera)\\s+)?" +
                "(?<![a-z0-9])$escaped(?![a-z0-9])" +
                "(?:\\s+(?:pe|par|mein|me|ka|ki|ke|ko|se)(?![a-z0-9]))?",
            RegexOption.IGNORE_CASE,
        )
        var inner = text.replace(deviceWithPrep, " ")
        inner = inner.replace(Regex("[,:]+"), " ").replace(Regex("\\s+"), " ").trim()
        if (inner.isBlank()) {
            return ParsedMeshCommand(matchedDeviceName, isBroadcast, action = "status", target = "", rawInnerCommand = text)
        }

        val innerLower = inner.lowercase(Locale.US)

        // 4. Map inner command to the fastest exact remote action
        return when {
            innerLower.contains("read screen") || innerLower.contains("what is on screen") || innerLower.contains("screen dekho") ->
                ParsedMeshCommand(matchedDeviceName, isBroadcast, "read_screen", "", rawInnerCommand = inner)

            innerLower.contains("list apps") || innerLower.contains("installed apps") ->
                ParsedMeshCommand(matchedDeviceName, isBroadcast, "list_apps", "", rawInnerCommand = inner)

            innerLower in setOf("back", "go back", "piche jao") ->
                ParsedMeshCommand(matchedDeviceName, isBroadcast, "press_key", "back", rawInnerCommand = inner)

            innerLower in setOf("home", "go home", "home screen") ->
                ParsedMeshCommand(matchedDeviceName, isBroadcast, "press_key", "home", rawInnerCommand = inner)

            innerLower in setOf("recents", "recent apps") ->
                ParsedMeshCommand(matchedDeviceName, isBroadcast, "press_key", "recents", rawInnerCommand = inner)

            innerLower.startsWith("scroll ") -> {
                val dir = innerLower.removePrefix("scroll ").trim().ifBlank { "down" }
                ParsedMeshCommand(matchedDeviceName, isBroadcast, "scroll", dir, rawInnerCommand = inner)
            }

            innerLower.startsWith("tap ") || innerLower.startsWith("click ") -> {
                val lbl = inner.substringAfter(' ').trim()
                ParsedMeshCommand(matchedDeviceName, isBroadcast, "tap_target", lbl, rawInnerCommand = inner)
            }

            innerLower.startsWith("type ") -> {
                val toType = inner.substringAfter(' ').trim()
                ParsedMeshCommand(matchedDeviceName, isBroadcast, "type_in_field", "", value = toType, rawInnerCommand = inner)
            }

            // Try fast deterministic LocalCommandRouter parsing first!
            else -> {
                when (val parsedLocal = LocalCommandRouter.parse(inner)) {
                    is LocalCommandRouter.ParsedIntent.Torch ->
                        ParsedMeshCommand(matchedDeviceName, isBroadcast, "device_control", if (parsedLocal.on) "flashlight_on" else "flashlight_off", rawInnerCommand = inner)
                    is LocalCommandRouter.ParsedIntent.VolumePercent ->
                        ParsedMeshCommand(matchedDeviceName, isBroadcast, "device_control", "volume_media", value = parsedLocal.percent.toString(), rawInnerCommand = inner)
                    is LocalCommandRouter.ParsedIntent.Ringer ->
                        ParsedMeshCommand(matchedDeviceName, isBroadcast, "device_control", parsedLocal.mode, rawInnerCommand = inner)
                    is LocalCommandRouter.ParsedIntent.MediaKey ->
                        ParsedMeshCommand(matchedDeviceName, isBroadcast, "device_control", parsedLocal.action, rawInnerCommand = inner)
                    is LocalCommandRouter.ParsedIntent.PlaySongRevanced ->
                        ParsedMeshCommand(matchedDeviceName, isBroadcast, "play_music", parsedLocal.query, rawInnerCommand = inner)
                    is LocalCommandRouter.ParsedIntent.OpenApp ->
                        ParsedMeshCommand(matchedDeviceName, isBroadcast, "open_app", parsedLocal.appQuery, rawInnerCommand = inner)
                    is LocalCommandRouter.ParsedIntent.SetTimer ->
                        ParsedMeshCommand(matchedDeviceName, isBroadcast, "set_timer", parsedLocal.seconds.toString(), rawInnerCommand = inner)
                    is LocalCommandRouter.ParsedIntent.SystemStatus ->
                        ParsedMeshCommand(matchedDeviceName, isBroadcast, "status", "", rawInnerCommand = inner)
                    is LocalCommandRouter.ParsedIntent.FocusShield ->
                        ParsedMeshCommand(matchedDeviceName, isBroadcast, "focus_mode", parsedLocal.mediaPct.toString(), rawInnerCommand = inner)
                    is LocalCommandRouter.ParsedIntent.ReadClipboard ->
                        ParsedMeshCommand(matchedDeviceName, isBroadcast, "clipboard", "read", rawInnerCommand = inner)
                    is LocalCommandRouter.ParsedIntent.VolumeStep,
                    is LocalCommandRouter.ParsedIntent.SetAlarm,
                    is LocalCommandRouter.ParsedIntent.MathCalc ->
                        ParsedMeshCommand(matchedDeviceName, isBroadcast, "local_command", inner, rawInnerCommand = inner)
                    null ->
                        // Complex multi-step task -> dispatch directly to the remote device's full HOPE agent!
                        ParsedMeshCommand(matchedDeviceName, isBroadcast, "agent_task", inner, rawInnerCommand = inner)
                }
            }
        }
    }

    /**
     * Executes a cross-device command from Chat Mode with full Hard Rule 4 confirmation protection.
     * Returns null if the message does not target a Wi-Fi ecosystem device.
     */
    suspend fun tryExecute(
        rawText: String,
        confirmRisk: suspend (RiskCategory, String) -> Boolean,
    ): String? {
        if (!WifiMeshEngine.isInitialized()) return null
        val cmd = parse(rawText) ?: return null
        if (cmd.action == "list") {
            WifiMeshEngine.refreshKnownPeers()
            return WifiMeshEngine.formatDeviceList()
        }
        if (cmd.action == "scan") {
            WifiMeshEngine.scanWifiEcosystem()
            return "Wi-Fi Ecosystem Scan Complete:\n${WifiMeshEngine.formatDeviceList()}"
        }

        // Hard Rule 4: ALWAYS require Boss's explicit confirmation before any risky remote action!
        val risky = WifiMeshEngine.isRiskyMeshCommand(cmd.action, cmd.target, cmd.value) ||
            SensitiveDataFilter.isRiskyActionText(rawText)
        var confirmed = false
        if (risky) {
            val category = classifyRisk(rawText)
            confirmed = confirmRisk(category, "Run on ${cmd.deviceQuery}: ${cmd.rawInnerCommand.ifBlank { rawText }}")
            if (!confirmed) {
                return "Cancelled remote action on ${cmd.deviceQuery}."
            }
        }

        return if (cmd.isBroadcast) {
            WifiMeshEngine.broadcastCommand(cmd.action, cmd.target, cmd.value, userConfirmed = confirmed)
        } else {
            val res = WifiMeshEngine.sendCommand(cmd.deviceQuery, cmd.action, cmd.target, cmd.value, userConfirmed = confirmed)
            if (res.ok) "${res.output} (${res.elapsedMs}ms via Wi-Fi)" else res.output
        }
    }

    private fun classifyRisk(text: String): RiskCategory {
        val l = text.lowercase(Locale.US)
        return when {
            l.contains("pay") || l.contains("upi") || l.contains("buy") || l.contains("transfer") -> RiskCategory.MONEY
            l.contains("delete") || l.contains("remove") || l.contains("erase") || l.contains("uninstall") -> RiskCategory.DELETE
            l.contains("password") || l.contains("security") || l.contains("permission") || l.contains("lock") -> RiskCategory.SECURITY
            l.contains("send") || l.contains("message") || l.contains("email") || l.contains("post") -> RiskCategory.SEND
            else -> RiskCategory.CHANGE
        }
    }
}
