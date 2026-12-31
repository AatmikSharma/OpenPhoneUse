package com.phoneuse.ui.chat

import android.widget.Toast
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.phoneuse.mesh.WifiMeshEngine
import com.phoneuse.ui.glass.hudCorners
import com.phoneuse.ui.glass.liquidGlass
import com.phoneuse.ui.glass.liquidPress
import com.phoneuse.ui.theme.ButtonKind
import com.phoneuse.ui.theme.IconBtn
import com.phoneuse.ui.theme.PuButton
import com.phoneuse.ui.theme.PuIcons
import com.phoneuse.ui.theme.PuMono
import com.phoneuse.ui.theme.PuSwitch
import com.phoneuse.ui.theme.pu
import kotlinx.coroutines.launch

/**
 * HOPE Wi-Fi Ecosystem Hub:
 * Manage, discover, ping, and directly control Boss's Wi-Fi devices
 * (Moto Pad 60 Neo, OnePlus 12R, POCO C61, and any other HOPE peer on the same Wi-Fi).
 */
@Composable
fun WifiMeshDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val serverOn by WifiMeshEngine.serverRunning.collectAsState()
    val scanning by WifiMeshEngine.scanning.collectAsState()
    val localIp by WifiMeshEngine.localIp.collectAsState()
    val localName by WifiMeshEngine.localDeviceName.collectAsState()
    val devices by WifiMeshEngine.devices.collectAsState()

    var manualName by remember { mutableStateOf("") }
    var manualIp by remember { mutableStateOf("") }
    var selectedTarget by remember { mutableStateOf<String?>(null) }
    var remoteCmd by remember { mutableStateOf("") }
    var lastOutput by remember { mutableStateOf("") }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .widthIn(max = 540.dp)
                .fillMaxWidth()
                .liquidGlass(shape = RoundedCornerShape(18.dp), cornerRadius = 18.dp, elevated = true)
                .hudCorners(amber = true)
                .verticalScroll(rememberScrollState())
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "WI-FI ECOSYSTEM MESH",
                        fontFamily = PuMono,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.3.sp,
                        color = pu.text,
                    )
                    Text(
                        "THIS: $localName · ${localIp.ifBlank { "NO WI-FI" }}:${WifiMeshEngine.DEFAULT_TCP_PORT}",
                        fontFamily = PuMono,
                        fontSize = 10.sp,
                        color = if (serverOn) pu.accentText else pu.textSub,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconBtn(PuIcons.Close, "Close", onDismiss)
            }

            // Server ON/OFF + Scan Wi-Fi Row
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(pu.sunken)
                    .border(1.dp, pu.line, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Allow Wi-Fi Control", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = pu.text)
                    Text("HMAC-authenticated · Boss devices only", fontSize = 11.sp, color = pu.textSub)
                }
                PuSwitch(
                    checked = serverOn,
                    onCheckedChange = { WifiMeshEngine.setMeshEnabled(it) },
                    label = "Wi-Fi Mesh Server",
                )
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PuButton(
                    text = if (scanning) "Scanning Wi-Fi…" else "Scan Wi-Fi Devices",
                    onClick = {
                        scope.launch {
                            WifiMeshEngine.scanWifiEcosystem()
                            val online = WifiMeshEngine.onlineCount()
                            Toast.makeText(context, "Scan complete: $online peer(s) online", Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier.weight(1f),
                    enabled = !scanning,
                    height = 42.dp,
                    fontSize = 13,
                )
                PuButton(
                    text = "Mute All",
                    onClick = {
                        scope.launch {
                            lastOutput = WifiMeshEngine.broadcastCommand("device_control", "mute")
                        }
                    },
                    modifier = Modifier.weight(0.55f),
                    kind = ButtonKind.OUTLINE,
                    height = 42.dp,
                    fontSize = 12,
                )
            }

            // Device Cards (Moto Pad 60 Neo, OnePlus 12R, POCO C61 + discovered peers)
            for (dev in devices) {
                val isSelf = WifiMeshEngine.isSelfDevice(dev, localIp, localName)
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(pu.sunken)
                        .border(1.dp, if (dev.online || isSelf) pu.accentBorder else pu.line, RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (dev.online || isSelf) pu.accent else pu.textSub.copy(alpha = 0.4f)),
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (isSelf) "${dev.name} (This Device)" else dev.name,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = pu.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val meta = buildString {
                                append(if (isSelf) localIp.ifBlank { "local" } else dev.ip.ifBlank { "No IP yet" })
                                if (dev.online && dev.pingMs >= 0) append(" · ${dev.pingMs}ms")
                                if (dev.batteryPct >= 0) append(" · ${dev.batteryPct}%")
                                if (dev.foregroundApp.isNotBlank()) append(" · ${dev.foregroundApp}")
                            }
                            Text(meta, fontFamily = PuMono, fontSize = 10.sp, color = pu.textSub, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (!isSelf) {
                            MeshPill("PING", false) {
                                scope.launch {
                                    val p = WifiMeshEngine.pingAndUpdatePeer(dev)
                                    lastOutput = if (p.online) "${p.name}: ONLINE (${p.pingMs}ms, BAT ${p.batteryPct}%)" else "${p.name}: OFFLINE"
                                }
                            }
                        }
                    }

                    if (!isSelf) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            MeshPill("TORCH", false) {
                                scope.launch {
                                    val res = WifiMeshEngine.sendCommand(dev.name, "device_control", "flashlight_on")
                                    lastOutput = "${dev.name}: ${res.output}"
                                }
                            }
                            MeshPill("OFF", false) {
                                scope.launch {
                                    val res = WifiMeshEngine.sendCommand(dev.name, "device_control", "flashlight_off")
                                    lastOutput = "${dev.name}: ${res.output}"
                                }
                            }
                            MeshPill("MUTE", false) {
                                scope.launch {
                                    val res = WifiMeshEngine.sendCommand(dev.name, "device_control", "mute")
                                    lastOutput = "${dev.name}: ${res.output}"
                                }
                            }
                            MeshPill("SCREEN", false) {
                                scope.launch {
                                    val res = WifiMeshEngine.sendCommand(dev.name, "read_screen")
                                    lastOutput = "${dev.name}:\n${res.output.take(450)}"
                                }
                            }
                            MeshPill("CMD", selectedTarget == dev.name) {
                                selectedTarget = if (selectedTarget == dev.name) null else dev.name
                            }
                        }
                    }
                }
            }

            if (selectedTarget != null) {
                OutlinedTextField(
                    value = remoteCmd,
                    onValueChange = { remoteCmd = it.take(180) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Command for $selectedTarget (e.g. open YouTube / play Kesariya)") },
                )
                PuButton(
                    text = "Run on $selectedTarget",
                    onClick = {
                        val targetDev = selectedTarget ?: return@PuButton
                        val cmd = remoteCmd.trim()
                        if (cmd.isNotEmpty()) {
                            remoteCmd = ""
                            scope.launch {
                                val res = WifiMeshEngine.sendCommand(targetDev, "local_command", cmd)
                                lastOutput = "$targetDev (${res.elapsedMs}ms): ${res.output}"
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = remoteCmd.isNotBlank(),
                    height = 42.dp,
                    fontSize = 13,
                )
            }

            if (lastOutput.isNotBlank()) {
                Text(
                    lastOutput,
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(pu.surface)
                        .border(1.dp, pu.line, RoundedCornerShape(10.dp))
                        .padding(10.dp),
                    fontFamily = PuMono,
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    color = pu.text2,
                )
            }

            // Manual IP pairing fallback (works even if router blocks broadcast)
            Text("PAIR BY IP (OPTIONAL)", fontFamily = PuMono, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = pu.textSub)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MeshPill("Moto Pad 60 Neo", manualName == "Moto Pad 60 Neo") { manualName = "Moto Pad 60 Neo" }
                MeshPill("OnePlus 12R", manualName == "OnePlus 12R") { manualName = "OnePlus 12R" }
                MeshPill("POCO C61", manualName == "POCO C61") { manualName = "POCO C61" }
            }
            OutlinedTextField(
                value = manualName,
                onValueChange = { manualName = it.take(28) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Device Name") },
            )
            OutlinedTextField(
                value = manualIp,
                onValueChange = { manualIp = it.take(20) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Local Wi-Fi IP (e.g. 192.168.1.42)") },
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PuButton(
                    text = "Save & Ping IP",
                    onClick = {
                        if (manualName.isNotBlank() && manualIp.isNotBlank()) {
                            val d = WifiMeshEngine.upsertDevice(manualName.trim(), manualIp.trim())
                            manualIp = ""
                            scope.launch {
                                val res = WifiMeshEngine.pingAndUpdatePeer(d)
                                lastOutput = if (res.online) "Paired ${res.name} (${res.pingMs}ms)!" else "Saved ${res.name}, waiting for HOPE to open on ${res.ip}."
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                    enabled = manualName.isNotBlank() && manualIp.isNotBlank(),
                    height = 42.dp,
                    fontSize = 13,
                )
                PuButton("Close", onDismiss, Modifier.weight(0.6f), kind = ButtonKind.OUTLINE, height = 42.dp, fontSize = 13)
            }
        }
    }
}

@Composable
private fun MeshPill(label: String, active: Boolean, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val bg = if (active) pu.accent else pu.surface
    val fg = if (active) pu.onAccent else pu.text
    Box(
        Modifier
            .liquidPress(src, intensity = 0.9f, cornerRadius = 8.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .border(1.dp, if (active) pu.accent else pu.line, RoundedCornerShape(8.dp))
            .clickable(src, LocalIndication.current, role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontFamily = PuMono, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, color = fg, maxLines = 1)
    }
}
