package com.phoneuse.ui.chat

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phoneuse.agent.AppMasteryEngine
import com.phoneuse.agent.ConnectorPowerRouter
import com.phoneuse.agent.DirectActionEngine
import com.phoneuse.agent.FailureLearningEngine
import com.phoneuse.agent.HopeMemoryStore
import com.phoneuse.agent.VisualBriefingEngine
import com.phoneuse.agent.WebAppManualEngine
import com.phoneuse.mesh.WifiMeshEngine
import com.phoneuse.ui.glass.AccordionTile
import com.phoneuse.ui.glass.ConfirmSuccessMorphCard
import com.phoneuse.ui.glass.DynamicDotStatusPill
import com.phoneuse.ui.glass.ElasticPerformanceSlider
import com.phoneuse.ui.glass.FluidPlasmaVoiceRing
import com.phoneuse.ui.glass.GooeyMeltStatusPair
import com.phoneuse.ui.glass.GraphicsSettings
import com.phoneuse.ui.glass.HolographicBriefingOverlay
import com.phoneuse.ui.glass.HopeJarvisCameraHud
import com.phoneuse.ui.glass.HopeLiveHumanoidStage
import com.phoneuse.ui.glass.HopeLivingBackground
import com.phoneuse.ui.glass.HopeModuleAccordion
import com.phoneuse.ui.glass.MorphingCreateMenu
import com.phoneuse.ui.glass.VoiceAuroraGlowCard
import com.phoneuse.ui.glass.borderBeam
import com.phoneuse.ui.glass.hudCorners
import com.phoneuse.ui.glass.liquidGlass
import com.phoneuse.ui.glass.rememberDeviceTilt
import com.phoneuse.ui.glass.sciFiSweep
import com.phoneuse.ui.theme.PuMono
import com.phoneuse.ui.theme.PuSans
import com.phoneuse.ui.theme.pu
import kotlinx.coroutines.launch

/**
 * HOPE v21 Rebuilt 120 FPS Command HUD Screen.
 * Mounts all 10 Video-1 High-Craft UI effects, Video-2 JARVIS Spatial Camera + 3D Earth HUD,
 * Video-3 In-App Humanoid Live Stage, Echo Music direct control, 14-Connector Power Deck,
 * Wi-Fi Mesh telemetry, Failure Guard, and Google Web Intel.
 */
@Composable
fun HopeHudScreen(
    setup: SetupNeeds,
    onSend: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenLive: () -> Unit,
    onOpenDrawer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = pu
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tilt by rememberDeviceTilt()
    val graphics by GraphicsSettings.state.collectAsState()
    val meshDevices by WifiMeshEngine.devices.collectAsState()
    val lessonCount by FailureLearningEngine.count.collectAsState()
    val activeBriefing by VisualBriefingEngine.activeBriefing.collectAsState()

    var showMeshDialog by remember { mutableStateOf(false) }
    var showJarvisCameraHud by remember { mutableStateOf(false) }
    var showInAppHumanoidLive by remember { mutableStateOf(false) }
    var showConfirmPreview by remember { mutableStateOf(false) }
    var gooeyMerged by remember { mutableStateOf(false) }
    var isSearching by remember { mutableStateOf(false) }
    var statusBanner by remember { mutableStateOf("Working...") }

    val onlinePeers = remember(meshDevices) {
        meshDevices.filter { !WifiMeshEngine.isSelfDevice(it) }
    }

    val accordionTiles = remember {
        listOf(
            AccordionTile("echo_music", "ECHO MUSIC", "Ad-free YTM · Lyrics+ · Echo Find · Echo Connect", Color(0xFF38BDF8)),
            AccordionTile("instagram", "INSTAGRAM", "Stories · Reels · DMs · Tablet Rail Mastery", Color(0xFFE879F9)),
            AccordionTile("chrome_google", "GOOGLE + CHROME", "Parallel Search · Lens · Tablet Tab Groups", Color(0xFFFBBF24)),
            AccordionTile("hyperos_2", "HYPEROS 2", "Workstation · 120/144Hz · Floating Windows", Color(0xFF34D399)),
        )
    }

    Box(modifier = modifier.fillMaxSize()) {
        HopeLivingBackground(tilt = tilt)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Top bar: Menu, Dynamic Status Pill, ECO/STILL, Settings
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                InstrumentPill(label = "MENU", active = false, onClick = onOpenDrawer)
                DynamicDotStatusPill(
                    label = if (isSearching) "Searching..." else statusBanner,
                    searching = isSearching,
                    modifier = Modifier.weight(1f),
                )
                InstrumentPill(
                    label = if (graphics.lowPowerMode) "ECO ON" else "ECO",
                    active = graphics.lowPowerMode,
                    onClick = { GraphicsSettings.setLowPowerMode(!graphics.lowPowerMode) },
                )
                InstrumentPill(
                    label = if (graphics.reducedMotion) "STILL ON" else "STILL",
                    active = graphics.reducedMotion,
                    onClick = { GraphicsSettings.setReducedMotion(!graphics.reducedMotion) },
                )
                InstrumentPill(label = "CFG", active = setup.any, onClick = onOpenSettings)
            }

            if (setup.any) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .liquidGlass(cornerRadius = 18.dp, elevated = true, amber = true, tilt = tilt)
                        .clickable(onClick = onOpenSettings)
                        .padding(14.dp),
                ) {
                    val missing = buildList {
                        if (setup.accessibility) add("Accessibility Service")
                        if (setup.account) add("AI Account / Key")
                    }.joinToString(" + ")
                    Text(
                        text = "SETUP NEEDED: $missing — Tap to configure",
                        fontFamily = PuMono,
                        fontSize = 11.sp,
                        color = colors.text,
                    )
                }
            }

            // Centerpiece Reactive Plasma Ring + In-App Live Humanoid & JARVIS Camera Launchers
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(212.dp)
                    .liquidGlass(cornerRadius = 28.dp, interactive = true, tilt = tilt)
                    .borderBeam(cornerRadius = 28.dp, enabled = !graphics.lowPowerMode)
                    .hudCorners(length = 14.dp, active = !graphics.lowPowerMode)
                    .sciFiSweep(enabled = !graphics.reducedMotion && !graphics.lowPowerMode)
                    .clickable { showInAppHumanoidLive = true },
                contentAlignment = Alignment.Center,
            ) {
                FluidPlasmaVoiceRing(audioLevel = 0.28f, size = 146.dp)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "HOPE v21",
                        fontFamily = PuMono,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.text,
                    )
                    Text(
                        text = "TAP FOR LIVE HOLOGRAM",
                        fontFamily = PuMono,
                        fontSize = 9.sp,
                        color = colors.textSub,
                    )
                }

                // Bottom-left Morphing Create Menu + Bottom-right JARVIS Spatial Camera HUD pill
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom,
                ) {
                    GooeyMeltStatusPair(
                        leftLabel = "120 FPS",
                        rightLabel = "${WifiMeshEngine.onlineCount()} MESH",
                        merged = gooeyMerged,
                        onToggle = { gooeyMerged = !gooeyMerged },
                    )
                    InstrumentPill(
                        label = "JARVIS CAM HUD",
                        active = true,
                        onClick = { showJarvisCameraHud = true },
                    )
                }
            }

            // Voice Aurora Glow Bar (Video 1 Effect #2)
            VoiceAuroraGlowCard(
                caption = "Ask HOPE anything — Google Intel, Echo Music, 14 Connectors, or LAN Mesh",
                modeLabel = "HOPE (auto · 14 connectors)",
                onMicClick = { showInAppHumanoidLive = true },
                onCloseClick = { showConfirmPreview = !showConfirmPreview },
            )

            // Video 1 Effect #3: Expanding App Mastery Accordion (Echo Music, Instagram, Chrome/Google, HyperOS 2)
            HopeModuleAccordion(
                tiles = accordionTiles,
                onSelect = { tile ->
                    when (tile.id) {
                        "echo_music" -> {
                            val ok = DirectActionEngine.triggerDirectEchoMusicPlayIntent(context)
                            statusBanner = if (ok) "Echo Music Launched" else "Install Echo Music"
                        }
                        "hyperos_2" -> {
                            statusBanner = AppMasteryEngine.openHyperOsPanel(context, "display")
                        }
                        else -> {
                            scope.launch {
                                isSearching = true
                                val m = WebAppManualEngine.fetchOrLoadManual(tile.id)
                                isSearching = false
                                statusBanner = m?.title ?: "Manual Ready"
                                if (m != null) {
                                    VisualBriefingEngine.show(
                                        VisualBriefingEngine.HolographicBriefing(
                                            query = tile.title,
                                            title = m.title,
                                            category = "APP MANUAL",
                                            subtitle = m.appName,
                                            summary = m.keySteps.firstOrNull().orEmpty(),
                                            facts = m.keySteps.drop(1).take(4),
                                            source = m.sourceUrl,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                },
            )

            // 14-Connector Power Strip (100% visibility & instant invocation)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "14 CONNECTORS · 100% READY",
                        fontFamily = PuMono,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.text2,
                    )
                    MorphingCreateMenu(
                        items = listOf(
                            "Echo Music Play" to { onSend("Play trending songs on Echo Music") },
                            "Google Web Search" to {
                                scope.launch {
                                    isSearching = true
                                    VisualBriefingEngine.fetchBriefing("What is HyperOS 2 Workstation mode")
                                    isSearching = false
                                }
                            },
                            "Failure Guard ($lessonCount)" to { onSend("Show my failure guard lessons") },
                            "JARVIS Camera HUD" to { showJarvisCameraHud = true },
                        ),
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                ) {
                    ConnectorPowerRouter.ALL_14_CONNECTORS.forEach { slot ->
                        InstrumentPill(
                            label = slot.name.uppercase(),
                            active = slot.category == "GOOGLE" || slot.category == "MCP",
                            onClick = { onSend(slot.quickPrompt) },
                        )
                    }
                }
            }

            // Wi-Fi Ecosystem Mesh Telemetry Card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .liquidGlass(cornerRadius = 22.dp, tilt = tilt)
                    .clickable { showMeshDialog = true }
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "WI-FI ECOSYSTEM MESH",
                        fontFamily = PuMono,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.text,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "${WifiMeshEngine.onlineCount()} ONLINE",
                        fontFamily = PuMono,
                        fontSize = 10.sp,
                        color = colors.textSub,
                    )
                }
                onlinePeers.forEach { dev ->
                    val detail = if (dev.online) {
                        val bat = if (dev.batteryPct >= 0) "${dev.batteryPct}%" else "—"
                        val ping = if (dev.pingMs >= 0) "${dev.pingMs}ms" else ""
                        "ONLINE · $bat · $ping"
                    } else "OFFLINE"
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(text = dev.name, fontFamily = PuSans, fontSize = 13.sp, color = colors.text)
                        Text(
                            text = detail,
                            fontFamily = PuMono,
                            fontSize = 11.sp,
                            color = if (dev.online) colors.text else colors.textSub,
                        )
                    }
                }
            }

            // Elastic Compare Slider (Video 1 Effect #8)
            ElasticPerformanceSlider(
                leftTitle = "LOCAL FAST ROUTE (<2ms)",
                rightTitle = "CLOUD + 14 CONNECTORS",
            )

            // Confirm -> Success Morph Preview (Video 1 Effect #10)
            if (showConfirmPreview) {
                ConfirmSuccessMorphCard(
                    title = "Echo Music + Mesh Sync",
                    detail = "Ready to verify LAN peers & Echo Music routing",
                    onConfirmed = {
                        scope.launch { WifiMeshEngine.refreshKnownPeers() }
                        statusBanner = "Verified!"
                    },
                )
            }

            InstrumentSparkDivider()
            Spacer(Modifier.height(12.dp))
        }

        if (showMeshDialog) {
            WifiMeshDialog(onDismiss = { showMeshDialog = false })
        }

        if (showJarvisCameraHud) {
            HopeJarvisCameraHud(
                onDismiss = { showJarvisCameraHud = false },
                onRequestCommand = { cmd ->
                    showJarvisCameraHud = false
                    onSend(cmd)
                },
            )
        }

        if (showInAppHumanoidLive) {
            HopeLiveHumanoidStage(
                audioLevel = 0.42f,
                statusText = "HOPE LIVE · READY",
                onStartLiveSession = {
                    showInAppHumanoidLive = false
                    onOpenLive()
                },
                onDismiss = { showInAppHumanoidLive = false },
            )
        }

        HolographicBriefingOverlay(
            briefing = activeBriefing,
            onDismiss = { VisualBriefingEngine.dismiss() },
            onSaveToMemory = { b ->
                HopeMemoryStore.autoCapturePersonHint(b.title, b.summary)
                VisualBriefingEngine.dismiss()
            },
        )
    }
}

@Composable
fun InstrumentPill(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    val colors = pu
    Box(
        modifier = Modifier
            .liquidGlass(cornerRadius = 12.dp, strong = active)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontFamily = PuMono,
            fontSize = 10.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            color = if (active) colors.text else colors.text2,
        )
    }
}

@Composable
fun FeatureForgeDialog(onDismiss: () -> Unit) {
    val colors = pu
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(onClick = onDismiss)
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .liquidGlass(cornerRadius = 22.dp, elevated = true)
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "HOPE // FEATURE FORGE",
                fontFamily = PuMono,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.text,
            )
            Text(
                text = "Ask HOPE in Chat or Live mode to build and mount custom HUD modules instantly.",
                fontFamily = PuSans,
                fontSize = 13.sp,
                color = colors.text2,
            )
            InstrumentPill(label = "CLOSE", active = true, onClick = onDismiss)
        }
    }
}

@Composable
private fun InstrumentSparkDivider() {
    val colors = pu
    val dividerColor: Color = if (colors.dark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.12f)
    Canvas(modifier = Modifier.fillMaxWidth().height(2.dp)) {
        drawLine(
            color = dividerColor,
            start = Offset(0f, size.height / 2f),
            end = Offset(size.width, size.height / 2f),
            strokeWidth = 1.5f,
        )
    }
}
