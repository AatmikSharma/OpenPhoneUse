package com.phoneuse.ui.chat

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.phoneuse.agent.AdaptiveBrain
import com.phoneuse.agent.DirectActionEngine
import com.phoneuse.agent.EmotionEngine
import com.phoneuse.agent.FeatureForge
import com.phoneuse.agent.HopeMemoryStore
import com.phoneuse.agent.ProactiveEngine
import com.phoneuse.agent.StepProfiler
import com.phoneuse.agent.TaskLoopGuard
import com.phoneuse.agent.resolveRevancedMusicPackage
import com.phoneuse.app.AppGraph
import com.phoneuse.live.LiveDialog
import com.phoneuse.live.VoiceAuthEngine
import com.phoneuse.mesh.WifiMeshEngine
import com.phoneuse.service.PhoneUseAccessibilityService
import com.phoneuse.ui.glass.CoreOrbState
import com.phoneuse.ui.glass.DeviceTilt
import com.phoneuse.ui.glass.GraphicsSettings
import com.phoneuse.ui.glass.HoloCoreOrb
import com.phoneuse.ui.glass.hudCorners
import com.phoneuse.ui.glass.liquidGlass
import com.phoneuse.ui.glass.liquidPress
import com.phoneuse.ui.glass.rememberDeviceTilt
import com.phoneuse.ui.theme.ButtonKind
import com.phoneuse.ui.theme.IconBtn
import com.phoneuse.ui.theme.PuButton
import com.phoneuse.ui.theme.PuIcons
import com.phoneuse.ui.theme.PuMono
import com.phoneuse.ui.theme.pu
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * HOPE Spacecraft Instrument Console:
 * - Industrial graphite & near-black Liquid Glass with ONE signal colour (Amber) and ONE warning colour (Red).
 * - Strict 4/8/16/24dp spacing grid, left-aligned typography, gentle device tilt 3D perspective.
 * - Zero sparkle icons, zero filler HUD strings, zero decorative dead controls.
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
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tilt by rememberDeviceTilt()
    val gfx by GraphicsSettings.state.collectAsState()
    val uiCfg by FeatureForge.uiConfig.collectAsState()
    val customFeatures by FeatureForge.features.collectAsState()
    val moodState by EmotionEngine.state.collectAsState()
    val proactiveSuggestions by ProactiveEngine.suggestions.collectAsState()
    val proactiveCfg by ProactiveEngine.config.collectAsState()
    val taskEntries by TaskLoopGuard.log.collectAsState()
    val profVer by StepProfiler.version.collectAsState()
    val memVer by HopeMemoryStore.version.collectAsState()
    val brainVer by AdaptiveBrain.version.collectAsState()
    val voiceLocked by VoiceAuthEngine.lockEnabled.collectAsState()
    val voiceEnrolled by VoiceAuthEngine.enrolled.collectAsState()
    val accessOn by PhoneUseAccessibilityService.connected.collectAsState()
    val meshDevices by WifiMeshEngine.devices.collectAsState()
    val meshIp by WifiMeshEngine.localIp.collectAsState()
    val meshName by WifiMeshEngine.localDeviceName.collectAsState()
    val meshOnline = meshDevices.count { it.online && !WifiMeshEngine.isSelfDevice(it, meshIp, meshName) }

    var telemetry by remember { mutableStateOf(DirectActionEngine.readTelemetry(context)) }
    val ramHistory = remember { mutableStateListOf<Float>() }
    LaunchedEffect(gfx.lowPowerMode) {
        while (true) {
            val snap = withContext(Dispatchers.IO) { DirectActionEngine.readTelemetry(context) }
            telemetry = snap
            ramHistory.add(snap.ramUsedPct.toFloat())
            if (ramHistory.size > 24) ramHistory.removeAt(0)
            ProactiveEngine.refreshSuggestions(snap.batteryPct, snap.batteryTempC, snap.charging)
            delay(if (gfx.lowPowerMode) 6000L else 2200L)
        }
    }

    val latencyHistory = remember(profVer) { StepProfiler.recentLatencies(16) }
    val avgLatency = remember(profVer) { StepProfiler.avgLatencyMs() }
    val folderCount = remember(memVer) { HopeMemoryStore.listFolders().size }
    val memCount = remember(memVer) { HopeMemoryStore.compactCount() }
    val workflowCount = remember(brainVer) { AdaptiveBrain.allWorkflows().size }

    val corner = uiCfg.cornerRadiusDp.coerceIn(10, 20).dp
    val panelShape = RoundedCornerShape(corner)

    var liveOpen by remember { mutableStateOf(false) }
    var vaultOpen by remember { mutableStateOf(false) }
    var timelineOpen by remember { mutableStateOf(false) }
    var proactiveOpen by remember { mutableStateOf(false) }
    var voiceLockOpen by remember { mutableStateOf(false) }
    var workflowsOpen by remember { mutableStateOf(false) }
    var forgeOpen by remember { mutableStateOf(false) }
    var webIntelOpen by remember { mutableStateOf(false) }
    var meshOpen by remember { mutableStateOf(false) }
    var directResultTitle by remember { mutableStateOf<String?>(null) }
    var directResultBody by remember { mutableStateOf("") }
    var quickCmd by remember { mutableStateOf("") }

    fun showResult(title: String, body: String) {
        directResultTitle = title
        directResultBody = body
    }

    fun executeCustomFeature(feat: FeatureForge.CustomFeature) {
        FeatureForge.markRun(feat.id)
        scope.launch {
            when (feat.actionType) {
                "BRIEFING" -> {
                    showResult("BRIEFING", "Gathering telemetry and local intel…")
                    directResultBody = DirectActionEngine.buildBriefing(context, AppGraph.http)
                }
                "FOCUS" -> {
                    val msg = DirectActionEngine.activateFocusShield(context, feat.payload.toIntOrNull() ?: 25)
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
                "WEB_SEARCH" -> {
                    showResult(feat.name.uppercase(), "Querying silently…")
                    directResultBody = DirectActionEngine.webSearchInstant(AppGraph.http, feat.payload)
                }
                "MATH" -> showResult(feat.name.uppercase(), DirectActionEngine.evaluateMath(feat.payload))
                "PLAY_MUSIC" -> {
                    val ok = withContext(Dispatchers.IO) {
                        val svc = PhoneUseAccessibilityService.instance
                        val apps = runCatching { svc?.controller?.installedApps() }.getOrNull().orEmpty()
                        val pkg = resolveRevancedMusicPackage(apps) ?: "app.revanced.android.apps.youtube.music"
                        DirectActionEngine.triggerDirectRevancedPlayIntent(context, pkg, feat.payload)
                    }
                    if (!ok) onSendToChat("Play ${feat.payload} on YouTube Music ReVanced")
                }
                "OPEN_URI" -> {
                    val launched = runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(feat.payload)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        true
                    }.getOrDefault(false)
                    if (!launched) Toast.makeText(context, "Could not open ${feat.payload}", Toast.LENGTH_SHORT).show()
                }
                else -> onSendToChat("Run ${feat.name}: ${feat.payload}")
            }
        }
    }

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // 1. Instrument Header Bar (left-aligned identity + real hardware status + power/motion pills)
        Row(
            Modifier.widthIn(max = 820.dp).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "HOPE",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.4.sp,
                    color = pu.text,
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(if (accessOn) pu.accent else pu.danger))
                    Text(
                        "${if (accessOn) "Accessibility active" else "Accessibility off"} · ${telemetry.batteryPct}% · ${telemetry.networkLabel}",
                        fontFamily = PuMono,
                        fontSize = 11.sp,
                        color = pu.textSub,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                InstrumentPill(if (gfx.lowPowerMode) "ECO ON" else "ECO", gfx.lowPowerMode) {
                    GraphicsSettings.setLowPowerMode(!gfx.lowPowerMode)
                }
                InstrumentPill(if (gfx.reducedMotion) "STILL" else "3D", !gfx.reducedMotion) {
                    GraphicsSettings.setReducedMotion(!gfx.reducedMotion)
                }
            }
        }

        // 2. Asymmetric Spacecraft Primary Deck: 3D Core Orb (left) + Live Command & Mood Readout (right)
        Row(
            Modifier
                .widthIn(max = 820.dp)
                .fillMaxWidth()
                .liquidGlass(shape = panelShape, cornerRadius = corner, elevated = true, tilt = tilt)
                .hudCorners(amber = moodState.annoyance == 0)
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val orbSrc = remember { MutableInteractionSource() }
            val orbState = when (moodState.hopeMood) {
                EmotionEngine.HopeMood.NARAAZ -> CoreOrbState.ERROR
                EmotionEngine.HopeMood.ANNOYED -> CoreOrbState.CONFIRMING
                EmotionEngine.HopeMood.FOCUSED -> CoreOrbState.ACTING
                EmotionEngine.HopeMood.HAPPY, EmotionEngine.HopeMood.PLAYFUL -> CoreOrbState.SPEAKING
                else -> CoreOrbState.IDLE
            }
            HoloCoreOrb(
                size = (116f * uiCfg.orbScale).coerceIn(92f, 138f).dp,
                voiceLevel = if (moodState.annoyance > 0) 0.42f else 0.16f,
                orbState = orbState,
                tilt = tilt,
                modifier = Modifier
                    .liquidPress(orbSrc, intensity = 1.05f, cornerRadius = 70.dp)
                    .clickable(orbSrc, LocalIndication.current, role = Role.Button) { liveOpen = true },
                dense = true,
            )

            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    if (moodState.hopeMood == EmotionEngine.HopeMood.NARAAZ) "Naraaz — manao first, Boss"
                    else "Ready, Boss",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = pu.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "State: ${orbState.label} · Mood: ${moodState.hopeMood.hudLabel} · Bond ${moodState.bondScore}%",
                    fontFamily = PuMono,
                    fontSize = 10.5.sp,
                    color = if (moodState.annoyance > 0) pu.danger else pu.accentText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    moodState.lastCue,
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp,
                    color = pu.textSub,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    InstrumentPill("START LIVE", true) { liveOpen = true }
                    InstrumentPill("OPEN CHAT", false) { onOpenChat() }
                    if (moodState.annoyance > 0) {
                        InstrumentPill("MANAO", false) {
                            EmotionEngine.processBossMessage("sorry hope maaf kar do maan jao")
                            Toast.makeText(context, "HOPE mood updated", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        }

        // 3. Direct Command Input (executes or routes cleanly to Chat)
        Row(
            Modifier
                .widthIn(max = 820.dp)
                .fillMaxWidth()
                .liquidGlass(shape = panelShape, cornerRadius = corner, elevated = false)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = quickCmd,
                onValueChange = { quickCmd = it.take(500) },
                modifier = Modifier.weight(1f),
                singleLine = true,
                placeholder = { Text("Command HOPE (Hindi / Hinglish / English)", fontSize = 14.sp) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(
                    onSend = {
                        val q = quickCmd.trim()
                        if (q.isNotEmpty()) {
                            quickCmd = ""
                            onSendToChat(q)
                        }
                    },
                ),
            )
            IconBtn(
                PuIcons.Send,
                "Send command",
                onClick = {
                    val q = quickCmd.trim()
                    if (q.isNotEmpty()) {
                        quickCmd = ""
                        onSendToChat(q)
                    }
                },
                enabled = quickCmd.isNotBlank(),
                tint = pu.accent,
            )
        }

        // 4. F3 Proactive Suggestions Tray (Suggest-Only — only shown when opt-in sources produce real items)
        if (proactiveSuggestions.isNotEmpty()) {
            Column(
                Modifier
                    .widthIn(max = 820.dp)
                    .fillMaxWidth()
                    .liquidGlass(shape = panelShape, cornerRadius = corner, elevated = false)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("PROACTIVE SUGGESTIONS", fontFamily = PuMono, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.0.sp, color = pu.accentText)
                for (s in proactiveSuggestions) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(pu.sunken)
                            .border(1.dp, pu.accentBorder, RoundedCornerShape(12.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(s.title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = pu.text)
                        Text(s.detail, fontSize = 12.5.sp, color = pu.text2)
                        Text(s.whyAmISeeingThis, fontFamily = PuMono, fontSize = 10.sp, color = pu.accentText)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            InstrumentPill("ASK HOPE", true) {
                                ProactiveEngine.dismiss(s.id)
                                onSendToChat(s.suggestedPrompt)
                            }
                            InstrumentPill("DISMISS", false) { ProactiveEngine.dismiss(s.id) }
                        }
                    }
                }
            }
        }

        // 5. Real Hardware & Performance Telemetry Graphs (Zero Fake Data)
        if (uiCfg.showGraphs) {
            Row(
                Modifier.widthIn(max = 820.dp).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(
                    Modifier
                        .weight(1f)
                        .liquidGlass(shape = panelShape, cornerRadius = corner, elevated = false, tilt = tilt)
                        .clickable { showResult("SYSTEM DIAGNOSTICS", DirectActionEngine.formatDiagnostics(context)) }
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text("MEMORY LOAD", fontFamily = PuMono, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = pu.textSub)
                    Text("${telemetry.ramUsedPct}% · ${String.format(Locale.US, "%.1f", telemetry.batteryTempC)}°C", fontFamily = PuMono, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = pu.text)
                    InstrumentLineGraph(
                        values = ramHistory.toList(),
                        maxValue = 100f,
                        signal = pu.accent,
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                    )
                    Text("${String.format(Locale.US, "%.1f", telemetry.storageFreeGb)} GB free", fontFamily = PuMono, fontSize = 10.sp, color = pu.textSub)
                }

                Column(
                    Modifier
                        .weight(1f)
                        .liquidGlass(shape = panelShape, cornerRadius = corner, elevated = false, tilt = tilt)
                        .clickable { timelineOpen = true }
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text("STEP LATENCY", fontFamily = PuMono, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = pu.textSub)
                    Text(if (avgLatency > 0) "${avgLatency} ms avg" else "No runs yet", fontFamily = PuMono, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = pu.text)
                    InstrumentBarGraph(
                        values = latencyHistory.map { it.toFloat() },
                        signal = pu.accent,
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                    )
                    Text("${taskEntries.size} logged steps", fontFamily = PuMono, fontSize = 10.sp, color = pu.textSub)
                }
            }
        }

        // 6. Core Instrument Modules (Structured Left-Aligned Grid — Every Button Real & Connected)
        Column(
            Modifier.widthIn(max = 820.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("INSTRUMENTS", fontFamily = PuMono, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp, color = pu.textSub)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                InstrumentModuleCard(PuIcons.Person, "MEMORY (F4)", "3D Constellation", "$folderCount folders · $memCount facts", corner, tilt, Modifier.weight(1f)) { vaultOpen = true }
                InstrumentModuleCard(PuIcons.Chart, "TASK LOG (F1)", "3D Timeline", "${taskEntries.size} verified steps", corner, tilt, Modifier.weight(1f)) { timelineOpen = true }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                InstrumentModuleCard(PuIcons.Clock, "TEACH (F2)", "Workflows", "$workflowCount saved routines", corner, tilt, Modifier.weight(1f)) { workflowsOpen = true }
                InstrumentModuleCard(PuIcons.Bell, "PROACTIVE (F3)", "Suggestions", "${ProactiveEngine.enabledSourceCount()}/4 sources on", corner, tilt, Modifier.weight(1f)) { proactiveOpen = true }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                InstrumentModuleCard(PuIcons.Phone, "WI-FI MESH", "Ecosystem", "$meshOnline/${meshDevices.size} devices online", corner, tilt, Modifier.weight(1f)) { meshOpen = true }
                InstrumentModuleCard(PuIcons.Bolt, "FORGE", "UI & Modules", "${customFeatures.size} custom modules", corner, tilt, Modifier.weight(1f)) { forgeOpen = true }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                InstrumentModuleCard(PuIcons.Lock, "VOICE AUTH", "Speaker Lock", if (voiceLocked && voiceEnrolled) "Boss-only active" else "Not armed", corner, tilt, Modifier.weight(1f)) { voiceLockOpen = true }
                InstrumentModuleCard(PuIcons.Lines, "DIRECT WEB", "Web & Calc", "Zero browser needed", corner, tilt, Modifier.weight(1f)) { webIntelOpen = true }
            }
        }

        // 7. Silent Direct Media & Web Intel Strip (Zero Unnecessary App Opening)
        Row(
            Modifier
                .widthIn(max = 820.dp)
                .fillMaxWidth()
                .liquidGlass(shape = panelShape, cornerRadius = corner, elevated = false)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            InstrumentPill("PREV", false) { Toast.makeText(context, DirectActionEngine.sendBackgroundMediaKey(context, "previous"), Toast.LENGTH_SHORT).show() }
            InstrumentPill("PLAY/PAUSE", false) { Toast.makeText(context, DirectActionEngine.sendBackgroundMediaKey(context, "play_pause"), Toast.LENGTH_SHORT).show() }
            InstrumentPill("NEXT", false) { Toast.makeText(context, DirectActionEngine.sendBackgroundMediaKey(context, "next"), Toast.LENGTH_SHORT).show() }
            InstrumentPill("WEB INTEL", false) { webIntelOpen = true }
            InstrumentPill("BRIEFING", true) {
                scope.launch {
                    showResult("BRIEFING", "Scanning telemetry and local intel…")
                    directResultBody = DirectActionEngine.buildBriefing(context, AppGraph.http)
                }
            }
        }

        // 8. Forged Custom Modules (Built live by Boss or HOPE)
        if (customFeatures.isNotEmpty()) {
            Column(
                Modifier.widthIn(max = 820.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("CUSTOM MODULES (${customFeatures.size})", fontFamily = PuMono, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp, color = pu.textSub)
                for (pair in customFeatures.chunked(2)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        for (feat in pair) {
                            InstrumentModuleCard(
                                icon = PuIcons.Bolt,
                                kicker = feat.actionType,
                                title = feat.name,
                                subtitle = feat.subtitle,
                                corner = corner,
                                tilt = tilt,
                                modifier = Modifier.weight(1f),
                                onClick = { executeCustomFeature(feat) },
                            )
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }

        if (setup.any) {
            Row(
                Modifier
                    .widthIn(max = 820.dp)
                    .fillMaxWidth()
                    .liquidGlass(shape = panelShape, cornerRadius = corner, elevated = false)
                    .padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (setup.account) PuButton("Connect Account", onOpenSettings, Modifier.weight(1f), height = 44.dp, fontSize = 13)
                if (setup.accessibility) PuButton("Enable Accessibility", onSetupAccessibility, Modifier.weight(1f), height = 44.dp, fontSize = 13)
            }
        }

        Spacer(Modifier.height(12.dp))
    }

    if (liveOpen) LiveDialog { liveOpen = false }
    if (vaultOpen) MemoryVaultDialog { vaultOpen = false }
    if (timelineOpen) TaskLogTimelineDialog { timelineOpen = false }
    if (proactiveOpen) ProactiveSettingsDialog { proactiveOpen = false }
    if (voiceLockOpen) VoiceLockDialog { voiceLockOpen = false }
    if (workflowsOpen) BrainWorkflowsDialog { workflowsOpen = false }
    if (forgeOpen) FeatureForgeDialog { forgeOpen = false }
    if (webIntelOpen) WebIntelCalcDialog { webIntelOpen = false }
    if (meshOpen) WifiMeshDialog { meshOpen = false }
    directResultTitle?.let { title ->
        Dialog(onDismissRequest = { directResultTitle = null }) {
            Column(
                Modifier
                    .widthIn(max = 500.dp)
                    .fillMaxWidth()
                    .liquidGlass(shape = RoundedCornerShape(18.dp), cornerRadius = 18.dp, elevated = true)
                    .hudCorners(amber = true)
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(title, fontFamily = PuMono, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp, color = pu.text)
                Text(
                    directResultBody,
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(pu.sunken)
                        .heightIn(min = 90.dp, max = 300.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(12.dp),
                    fontFamily = PuMono,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = pu.text2,
                )
                PuButton("Close", { directResultTitle = null }, Modifier.fillMaxWidth(), height = 44.dp, fontSize = 14)
            }
        }
    }
}

@Composable
private fun InstrumentLineGraph(values: List<Float>, maxValue: Float, signal: Color, modifier: Modifier = Modifier) {
    val gridInk = pu.line
    Canvas(modifier) {
        for (i in 0..2) {
            val y = size.height * (i / 2f)
            drawLine(gridInk, Offset(0f, y), Offset(size.width, y), 1f)
        }
        if (values.size < 2) {
            drawLine(signal.copy(alpha = 0.5f), Offset(0f, size.height * 0.5f), Offset(size.width, size.height * 0.5f), 2f)
            return@Canvas
        }
        val path = Path()
        val fillPath = Path()
        val dx = size.width / (values.size - 1).coerceAtLeast(1)
        values.forEachIndexed { idx, v ->
            val x = idx * dx
            val norm = (v / maxValue).coerceIn(0f, 1f)
            val y = size.height - norm * (size.height - 4f) - 2f
            if (idx == 0) {
                path.moveTo(x, y)
                fillPath.moveTo(x, size.height)
                fillPath.lineTo(x, y)
            } else {
                path.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
        }
        fillPath.lineTo(size.width, size.height)
        fillPath.close()
        drawPath(fillPath, brush = Brush.verticalGradient(listOf(signal.copy(alpha = 0.24f), Color.Transparent)))
        drawPath(path, color = signal, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
    }
}

@Composable
private fun InstrumentBarGraph(values: List<Float>, signal: Color, modifier: Modifier = Modifier) {
    val gridInk = pu.line
    Canvas(modifier) {
        drawLine(gridInk, Offset(0f, size.height - 1f), Offset(size.width, size.height - 1f), 1f)
        if (values.isEmpty()) {
            drawLine(gridInk, Offset(0f, size.height * 0.65f), Offset(size.width, size.height * 0.65f), 1.5f)
            return@Canvas
        }
        val peak = (values.maxOrNull() ?: 1000f).coerceAtLeast(100f)
        val slot = size.width / values.size.coerceAtLeast(1)
        val barW = (slot * 0.58f).coerceAtLeast(3f)
        values.forEachIndexed { i, v ->
            val h = ((v / peak).coerceIn(0.08f, 1f)) * (size.height - 4f)
            val x = i * slot + (slot - barW) / 2f
            drawRect(
                color = if (i == values.lastIndex) signal else signal.copy(alpha = 0.45f),
                topLeft = Offset(x, size.height - h),
                size = Size(barW, h),
            )
        }
    }
}

@Composable
private fun InstrumentModuleCard(
    icon: ImageVector,
    kicker: String,
    title: String,
    subtitle: String,
    corner: Dp,
    tilt: DeviceTilt,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val src = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(corner)
    Column(
        modifier
            .liquidPress(src, intensity = 1.0f, cornerRadius = corner)
            .liquidGlass(shape = shape, cornerRadius = corner, elevated = false, tilt = tilt)
            .clickable(src, LocalIndication.current, role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, null, tint = pu.accent, modifier = Modifier.size(15.dp))
            Text(kicker, fontFamily = PuMono, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.9.sp, color = pu.textSub, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = pu.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(subtitle, fontFamily = PuMono, fontSize = 10.sp, color = pu.textSub, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun InstrumentPill(label: String, highlighted: Boolean, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val bg = if (highlighted) pu.accent else pu.sunken
    val fg = if (highlighted) pu.onAccent else pu.text
    Box(
        Modifier
            .liquidPress(src, intensity = 0.9f, cornerRadius = 10.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .border(1.dp, if (highlighted) pu.accent else pu.line, RoundedCornerShape(10.dp))
            .clickable(src, LocalIndication.current, role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontFamily = PuMono, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.7.sp, color = fg, maxLines = 1)
    }
}

@Composable
fun FeatureForgeDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val uiCfg by FeatureForge.uiConfig.collectAsState()
    val features by FeatureForge.features.collectAsState()
    var name by remember { mutableStateOf("") }
    var actionType by remember { mutableStateOf("WEB_SEARCH") }
    var payload by remember { mutableStateOf("") }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .liquidGlass(shape = RoundedCornerShape(18.dp), cornerRadius = 18.dp, elevated = true)
                .hudCorners(amber = true)
                .verticalScroll(rememberScrollState())
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("FEATURE FORGE", fontFamily = PuMono, fontSize = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp, color = pu.text)
                    Text("Live UI controls & custom working modules", fontFamily = PuMono, fontSize = 10.sp, color = pu.textSub)
                }
                IconBtn(PuIcons.Close, "Close", onDismiss)
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                InstrumentPill("SHARP", uiCfg.cornerRadiusDp <= 12) { FeatureForge.updateUiSetting("corners", "sharp") }
                InstrumentPill("SLEEK", uiCfg.cornerRadiusDp in 13..20) { FeatureForge.updateUiSetting("corners", "sleek") }
                InstrumentPill(if (uiCfg.showGraphs) "GRAPHS ON" else "GRAPHS OFF", uiCfg.showGraphs) {
                    FeatureForge.updateUiSetting("graphs", (!uiCfg.showGraphs).toString())
                }
                InstrumentPill(if (uiCfg.showGrid) "GRID ON" else "GRID OFF", uiCfg.showGrid) {
                    FeatureForge.updateUiSetting("grid", (!uiCfg.showGrid).toString())
                }
            }

            OutlinedTextField(name, { name = it.take(28) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Module Name") })
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (t in listOf("WEB_SEARCH", "PLAY_MUSIC", "FOCUS", "OPEN_APP")) {
                    InstrumentPill(t, actionType == t) { actionType = t }
                }
            }
            OutlinedTextField(payload, { payload = it.take(200) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Query / Song / App / Volume %") })
            PuButton(
                "Create Module",
                onClick = {
                    val created = FeatureForge.createFeature(name, "$actionType · $payload", actionType, payload)
                    if (created != null) {
                        name = ""
                        payload = ""
                        Toast.makeText(context, "Mounted '${created.name}'", Toast.LENGTH_SHORT).show()
                    }
                },
                Modifier.fillMaxWidth(),
                enabled = name.isNotBlank() && payload.isNotBlank(),
                height = 44.dp,
                fontSize = 13,
            )

            for (f in features) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(pu.sunken)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(f.name, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = pu.text)
                        Text("${f.actionType}: ${f.payload}", fontFamily = PuMono, fontSize = 10.sp, color = pu.textSub, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    IconBtn(PuIcons.Trash, "Remove", { FeatureForge.deleteFeature(f.id) }, tint = pu.textSub, iconSize = 18.dp)
                }
            }
            PuButton("Done", onDismiss, Modifier.fillMaxWidth(), kind = ButtonKind.OUTLINE, height = 44.dp, fontSize = 14)
        }
    }
}

@Composable
fun WebIntelCalcDialog(onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var output by remember { mutableStateOf("Enter a search query or math formula (e.g. 'sqrt(144)*25'). Runs silently without opening Chrome.") }
    var busy by remember { mutableStateOf(false) }

    fun runQuery() {
        val q = query.trim()
        if (q.isEmpty()) return
        scope.launch {
            busy = true
            output = if (q.matches(Regex("^[0-9+\\-*/^%.()\\sA-Za-z]+$")) && q.any { it in "+-*/^%" || q.startsWith("sqrt") }) {
                DirectActionEngine.evaluateMath(q)
            } else {
                DirectActionEngine.webSearchInstant(AppGraph.http, q)
            }
            busy = false
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .widthIn(max = 500.dp)
                .fillMaxWidth()
                .liquidGlass(shape = RoundedCornerShape(18.dp), cornerRadius = 18.dp, elevated = true)
                .hudCorners(amber = true)
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("DIRECT WEB & CALC", Modifier.weight(1f), fontFamily = PuMono, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp, color = pu.text)
                IconBtn(PuIcons.Close, "Close", onDismiss)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    query,
                    { query = it.take(200) },
                    Modifier.weight(1f),
                    singleLine = true,
                    placeholder = { Text("Search web or calculate…") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { runQuery() }),
                )
                IconBtn(PuIcons.Send, "Run", { runQuery() }, enabled = query.isNotBlank() && !busy, tint = pu.accent)
            }
            Text(
                if (busy) "Querying silently…" else output,
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(pu.sunken)
                    .heightIn(min = 120.dp, max = 280.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(12.dp),
                fontFamily = PuMono,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = pu.text2,
            )
            PuButton("Close", onDismiss, Modifier.fillMaxWidth(), kind = ButtonKind.OUTLINE, height = 44.dp, fontSize = 14)
        }
    }
}
