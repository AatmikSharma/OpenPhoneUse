package com.phoneuse.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phoneuse.agent.ConnectorPowerRouter
import com.phoneuse.agent.DirectActionEngine
import com.phoneuse.agent.HopeMemoryStore
import com.phoneuse.agent.HopePersonalityEngine
import com.phoneuse.agent.HopeTurboEngine
import com.phoneuse.agent.VisualBriefingEngine
import com.phoneuse.agent.WebAppManualEngine
import com.phoneuse.live.HopeLiveBridge
import com.phoneuse.live.LiveDialog
import com.phoneuse.mesh.WifiMeshEngine
import com.phoneuse.ui.glass.DynamicDotStatusPill
import com.phoneuse.ui.glass.FloatingGlassDock
import com.phoneuse.ui.glass.GraphicsSettings
import com.phoneuse.ui.glass.HolographicBriefingOverlay
import com.phoneuse.ui.glass.HopeIceAccent
import com.phoneuse.ui.glass.HopeJarvisCameraHud
import com.phoneuse.ui.glass.HopeLiveHumanoidStage
import com.phoneuse.ui.glass.HopeLivingBackground
import com.phoneuse.ui.glass.HopeSearchDeckOverlay
import com.phoneuse.ui.glass.HopeVoiceOrb
import com.phoneuse.ui.glass.QuietUtilityCard
import com.phoneuse.ui.glass.SegmentedGlassNav
import com.phoneuse.ui.glass.liquidGlass
import com.phoneuse.ui.glass.rememberDeviceTilt
import com.phoneuse.ui.theme.PuIcons
import com.phoneuse.ui.theme.PuSans
import com.phoneuse.ui.theme.pu
import kotlinx.coroutines.launch
import java.util.Calendar

/**
 * HOPE v24 VisionOS Monochrome Command Center (Xiaomi Pad 6 Landscape & Portrait).
 * - Recreated 3D volumetric holographic neural sphere orb.
 * - Dedicated Live-Mode-Only "Search Deck" menu tab.
 * - Reactive emotion status, Turbo Speed, Read Screen shortcut, and clean 70% negative space.
 * - Exact v19 parameter signature matching MainActivity.kt.
 */
@Composable
fun HopeHudScreen(
    setup: SetupNeeds,
    onSendToChat: (String) -> Unit,
    onOpenChat: () -> Unit,
    onOpenSettings: () -> Unit,
    onSetupAccessibility: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = pu
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tilt by rememberDeviceTilt()
    val graphics by GraphicsSettings.state.collectAsState()
    val turboOn by HopeTurboEngine.enabled.collectAsState()
    val mood by HopePersonalityEngine.mood.collectAsState()
    val meshDevices by WifiMeshEngine.devices.collectAsState()
    val activeBriefing by VisualBriefingEngine.activeBriefing.collectAsState()
    val liveRunning by HopeLiveBridge.running.collectAsState()
    val liveLevel by HopeLiveBridge.audioLevel.collectAsState()

    var promptText by remember { mutableStateOf("") }
    var dockMenuOpen by remember { mutableStateOf(false) }
    var showConnectorsDrawer by remember { mutableStateOf(false) }
    var showMeshDialog by remember { mutableStateOf(false) }
    var showJarvisCameraHud by remember { mutableStateOf(false) }
    var showInAppLiveStage by remember { mutableStateOf(false) }
    var openLiveDirectlyInDeck by remember { mutableStateOf(false) }
    var showSearchDeckGate by remember { mutableStateOf(false) }
    var showLiveDialog by remember { mutableStateOf(false) }
    var isSearching by remember { mutableStateOf(false) }
    var statusBanner by remember { mutableStateOf("HOPE · Ready") }

    LaunchedEffect(Unit) {
        HopePersonalityEngine.activateRuntimeMode()
    }

    val onlinePeersCount = remember(meshDevices) {
        meshDevices.count { it.online && !WifiMeshEngine.isSelfDevice(it) }
    }

    val greeting = remember {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        when (hour) {
            in 5..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            in 17..21 -> "Good evening"
            else -> "Ready whenever you are"
        }
    }

    val moodAccent = Color(mood.accentHex)

    Box(modifier = modifier.fillMaxSize()) {
        HopeLivingBackground(tilt = tilt, accentGlow = liveRunning || isSearching)

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 24.dp, vertical = 16.dp),
        ) {
            val isWideTablet = maxWidth >= 680.dp
            val orbSize = if (isWideTablet) 204.dp else 178.dp

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxSize(),
            ) {
                // 1. Minimal Floating Header
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    DynamicDotStatusPill(
                        label = when {
                            liveRunning -> "HOPE · Live · ${mood.label}"
                            isSearching -> "Searching…"
                            else -> "$statusBanner · ${mood.label}"
                        },
                        searching = isSearching,
                        liveActive = liveRunning,
                        accentOverride = moodAccent,
                    )

                    if (isWideTablet) {
                        SegmentedGlassNav(
                            items = listOf("Home", "Chat", "Search Deck", "Vision"),
                            selectedIndex = 0,
                            onSelect = { idx ->
                                when (idx) {
                                    1 -> onOpenChat()
                                    2 -> {
                                        if (liveRunning) {
                                            openLiveDirectlyInDeck = true
                                            showInAppLiveStage = true
                                        } else {
                                            showSearchDeckGate = true
                                        }
                                    }
                                    3 -> showJarvisCameraHud = true
                                }
                            },
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (!isWideTablet) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(40.dp)
                                    .liquidGlass(cornerRadius = 999.dp)
                                    .clickable {
                                        if (liveRunning) {
                                            openLiveDirectlyInDeck = true
                                            showInAppLiveStage = true
                                        } else {
                                            showSearchDeckGate = true
                                        }
                                    },
                            ) {
                                Icon(
                                    imageVector = PuIcons.Search,
                                    contentDescription = "Search Deck",
                                    tint = moodAccent,
                                    modifier = Modifier.size(17.dp),
                                )
                            }
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(40.dp)
                                    .liquidGlass(cornerRadius = 999.dp)
                                    .clickable(onClick = onOpenChat),
                            ) {
                                Icon(
                                    imageVector = PuIcons.Chat,
                                    contentDescription = "Chat",
                                    tint = colors.text,
                                    modifier = Modifier.size(17.dp),
                                )
                            }
                        }

                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(40.dp)
                                .liquidGlass(cornerRadius = 999.dp)
                                .clickable(onClick = onOpenSettings),
                        ) {
                            Icon(
                                imageVector = PuIcons.Gear,
                                contentDescription = "Settings",
                                tint = colors.text,
                                modifier = Modifier.size(17.dp),
                            )
                            if (setup.any) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(8.dp)
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFFFBBF24)),
                                )
                            }
                        }
                    }
                }

                // Compact centered setup pill (only when Accessibility or AI Key is missing)
                if (setup.any) {
                    Spacer(Modifier.height(12.dp))
                    val missing = buildList {
                        if (setup.accessibility) add("Accessibility")
                        if (setup.account) add("AI Key")
                    }.joinToString(" & ")
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .liquidGlass(cornerRadius = 999.dp, amber = true)
                            .clickable {
                                if (setup.accessibility) onSetupAccessibility() else onOpenSettings()
                            }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Icon(
                            imageVector = PuIcons.Shield,
                            contentDescription = "Setup",
                            tint = Color(0xFFFBBF24),
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = "Finish setup: $missing",
                            fontFamily = PuSans,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.text,
                        )
                    }
                }

                // 2. Hero Center Stage — 70% Open Negative Space + Recreated 3D Neural Orb
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clickable(enabled = dockMenuOpen) { dockMenuOpen = false },
                ) {
                    HopeVoiceOrb(
                        audioLevel = if (liveRunning) maxOf(liveLevel, 0.28f) else 0.10f,
                        active = liveRunning,
                        size = orbSize,
                        moodAccent = moodAccent,
                        modifier = Modifier.clickable {
                            dockMenuOpen = false
                            openLiveDirectlyInDeck = false
                            showInAppLiveStage = true
                        },
                    )

                    Spacer(Modifier.height(22.dp))

                    Text(
                        text = if (liveRunning) "HOPE Live is active" else greeting,
                        fontFamily = PuSans,
                        fontSize = if (isWideTablet) 30.sp else 24.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.text,
                        textAlign = TextAlign.Center,
                    )

                    Spacer(Modifier.height(6.dp))

                    Text(
                        text = if (liveRunning) "Tap the orb for Live · Open Search Deck for live visual panels" else "Tap the orb for Live, or command anything below",
                        fontFamily = PuSans,
                        fontSize = 13.sp,
                        color = colors.textSub,
                        textAlign = TextAlign.Center,
                    )
                }

                // 3. Quiet 2-Card Utility Strip (Echo Music + Wi-Fi Mesh)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 640.dp)
                        .padding(bottom = 14.dp),
                ) {
                    QuietUtilityCard(
                        icon = PuIcons.Spark,
                        title = "Echo Music",
                        subtitle = "Launch player",
                        active = false,
                        onClick = {
                            val ok = DirectActionEngine.triggerDirectEchoMusicPlayIntent(context)
                            statusBanner = if (ok) "Echo Music opened" else "Install Echo Music"
                        },
                        modifier = Modifier.weight(1f),
                    )
                    QuietUtilityCard(
                        icon = PuIcons.Globe,
                        title = "Wi-Fi Mesh",
                        subtitle = if (onlinePeersCount > 0) "$onlinePeersCount online" else "Tap to scan",
                        active = onlinePeersCount > 0,
                        onClick = { showMeshDialog = true },
                        modifier = Modifier.weight(1f),
                    )
                }

                // 4. Elevated (+) Morphing Tools Popover
                AnimatedVisibility(
                    visible = dockMenuOpen,
                    enter = fadeIn() + expandVertically(expandFrom = Alignment.Bottom),
                    exit = fadeOut() + shrinkVertically(shrinkTowards = Alignment.Bottom),
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 640.dp)
                            .padding(bottom = 10.dp)
                            .liquidGlass(cornerRadius = 22.dp, elevated = true)
                            .padding(14.dp),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            DockToolChip(
                                icon = PuIcons.Search,
                                label = "Search Deck",
                                active = liveRunning,
                                onClick = {
                                    dockMenuOpen = false
                                    if (liveRunning) {
                                        openLiveDirectlyInDeck = true
                                        showInAppLiveStage = true
                                    } else {
                                        showSearchDeckGate = true
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            )
                            DockToolChip(
                                icon = PuIcons.Screen,
                                label = "Read Screen",
                                active = false,
                                onClick = {
                                    dockMenuOpen = false
                                    onSendToChat("Read everything clearly on my screen right now and give me a quick summary.")
                                },
                                modifier = Modifier.weight(1f),
                            )
                            DockToolChip(
                                icon = PuIcons.Camera,
                                label = "Vision HUD",
                                active = false,
                                onClick = {
                                    dockMenuOpen = false
                                    showJarvisCameraHud = true
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            DockToolChip(
                                icon = PuIcons.Bolt,
                                label = if (turboOn) "Turbo On" else "Turbo Off",
                                active = turboOn,
                                onClick = { HopeTurboEngine.setEnabled(!turboOn) },
                                modifier = Modifier.weight(1f),
                            )
                            DockToolChip(
                                icon = PuIcons.Plug,
                                label = "14 Connectors",
                                active = showConnectorsDrawer,
                                onClick = { showConnectorsDrawer = !showConnectorsDrawer },
                                modifier = Modifier.weight(1f),
                            )
                            DockToolChip(
                                icon = PuIcons.Sun,
                                label = if (graphics.reducedMotion) "Still On" else "Manuals",
                                active = graphics.reducedMotion,
                                onClick = {
                                    dockMenuOpen = false
                                    scope.launch {
                                        isSearching = true
                                        val m = WebAppManualEngine.fetchOrLoadManual("hyperos_2")
                                        isSearching = false
                                        if (m != null) {
                                            VisualBriefingEngine.show(
                                                VisualBriefingEngine.HolographicBriefing(
                                                    query = m.appName,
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
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }

                        AnimatedVisibility(visible = showConnectorsDrawer) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(top = 4.dp),
                            ) {
                                ConnectorPowerRouter.ALL_14_CONNECTORS.forEach { slot ->
                                    InstrumentPill(
                                        label = slot.name,
                                        active = false,
                                        onClick = {
                                            dockMenuOpen = false
                                            showConnectorsDrawer = false
                                            onSendToChat(slot.quickPrompt)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                // 5. Centered VisionOS Floating Glass Dock
                FloatingGlassDock(
                    query = promptText,
                    onQueryChange = { promptText = it },
                    onSend = { text ->
                        dockMenuOpen = false
                        HopePersonalityEngine.reactToUserMessage(text)
                        onSendToChat(text)
                    },
                    onOpenLive = {
                        dockMenuOpen = false
                        openLiveDirectlyInDeck = false
                        showInAppLiveStage = true
                    },
                    menuExpanded = dockMenuOpen,
                    onToggleMenu = { dockMenuOpen = !dockMenuOpen },
                    liveRunning = liveRunning,
                )
            }
        }

        if (showMeshDialog) {
            WifiMeshDialog(onDismiss = { showMeshDialog = false })
        }

        if (showJarvisCameraHud) {
            HopeJarvisCameraHud(
                onDismiss = { showJarvisCameraHud = false },
                onRequestCommand = { cmd ->
                    showJarvisCameraHud = false
                    onSendToChat(cmd)
                },
            )
        }

        if (showSearchDeckGate) {
            HopeSearchDeckOverlay(
                liveActive = liveRunning,
                onActivateLive = {
                    showSearchDeckGate = false
                    openLiveDirectlyInDeck = true
                    showInAppLiveStage = true
                },
                onSwitchToOrb = {
                    showSearchDeckGate = false
                    openLiveDirectlyInDeck = false
                    showInAppLiveStage = true
                },
                onReadScreenNow = {
                    showSearchDeckGate = false
                    onSendToChat("Read everything clearly on my screen right now and summarize it fast.")
                },
                onClose = { showSearchDeckGate = false },
            )
        }

        if (showInAppLiveStage) {
            HopeLiveHumanoidStage(
                audioLevel = liveLevel,
                statusText = "HOPE Live",
                initialShowSearchDeck = openLiveDirectlyInDeck,
                onStartLiveSession = {
                    showInAppLiveStage = false
                    showLiveDialog = true
                },
                onReadScreenCommand = {
                    showInAppLiveStage = false
                    onSendToChat("Read everything clearly on my screen right now and tell me loudly and clearly.")
                },
                onDismiss = {
                    showInAppLiveStage = false
                    openLiveDirectlyInDeck = false
                },
            )
        }

        if (showLiveDialog) {
            LiveDialog(close = { showLiveDialog = false })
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
private fun DockToolChip(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = pu
    val bg = when {
        active -> HopeIceAccent.copy(alpha = 0.16f)
        colors.dark -> Color.White.copy(alpha = 0.06f)
        else -> Color.Black.copy(alpha = 0.05f)
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) HopeIceAccent else colors.text2,
            modifier = Modifier.size(15.dp),
        )
        Text(
            text = label,
            fontFamily = PuSans,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = if (active) HopeIceAccent else colors.text,
            maxLines = 1,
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
            .liquidGlass(cornerRadius = 999.dp, strong = active)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontFamily = PuSans,
            fontSize = 11.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            color = if (active) HopeIceAccent else colors.text2,
        )
    }
}

@Composable
fun FeatureForgeDialog(onDismiss: () -> Unit) {
    val colors = pu
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.54f))
            .clickable(onClick = onDismiss)
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 480.dp)
                .liquidGlass(cornerRadius = 24.dp, elevated = true)
                .clickable(enabled = false) {}
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Feature Forge",
                fontFamily = PuSans,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.text,
            )
            Text(
                text = "Ask HOPE in Chat or Live mode to build and mount custom modules directly inside your workspace.",
                fontFamily = PuSans,
                fontSize = 13.sp,
                color = colors.text2,
            )
            InstrumentPill(label = "Close", active = true, onClick = onDismiss)
        }
    }
}
