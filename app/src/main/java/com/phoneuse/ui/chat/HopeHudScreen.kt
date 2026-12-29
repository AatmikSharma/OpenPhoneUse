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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.phoneuse.agent.AdaptiveBrain
import com.phoneuse.agent.DirectActionEngine
import com.phoneuse.agent.EmotionEngine
import com.phoneuse.agent.FeatureForge
import com.phoneuse.agent.HopeMemoryStore
import com.phoneuse.agent.StepProfiler
import com.phoneuse.agent.resolveRevancedMusicPackage
import com.phoneuse.app.AppGraph
import com.phoneuse.live.LiveDialog
import com.phoneuse.live.VoiceAuthEngine
import com.phoneuse.service.PhoneUseAccessibilityService
import com.phoneuse.ui.glass.HoloCoreOrb
import com.phoneuse.ui.glass.hudCorners
import com.phoneuse.ui.glass.liquidGlass
import com.phoneuse.ui.glass.liquidPress
import com.phoneuse.ui.glass.sciFiSweep
import com.phoneuse.ui.theme.ButtonKind
import com.phoneuse.ui.theme.ButtonPair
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
 * HOPE CORE HUD — Full Sci-Fi Monochrome Black & White Liquid Glass Cockpit.
 * Every single graph, telemetry bar, mood readout, forged tile, and button is 100% live and productive.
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
    val uiCfg by FeatureForge.uiConfig.collectAsState()
    val customFeatures by FeatureForge.features.collectAsState()
    val moodState by EmotionEngine.state.collectAsState()
    val brainVer by AdaptiveBrain.version.collectAsState()
    val memVer by HopeMemoryStore.version.collectAsState()
    val profVer by StepProfiler.version.collectAsState()
    val voiceLocked by VoiceAuthEngine.lockEnabled.collectAsState()
    val voiceEnrolled by VoiceAuthEngine.enrolled.collectAsState()
    val accessOn by PhoneUseAccessibilityService.connected.collectAsState()

    // Real live RAM telemetry history (polls Android ActivityManager every 2s)
    var telemetry by remember { mutableStateOf(DirectActionEngine.readTelemetry(context)) }
    val ramHistory = remember { mutableStateListOf<Float>() }
    LaunchedEffect(Unit) {
        while (true) {
            val snap = withContext(Dispatchers.IO) { DirectActionEngine.readTelemetry(context) }
            telemetry = snap
            ramHistory.add(snap.ramUsedPct.toFloat())
            if (ramHistory.size > 24) ramHistory.removeAt(0)
            delay(2000)
        }
    }

    val latencyHistory = remember(profVer) { StepProfiler.recentLatencies(16) }
    val avgLatency = remember(profVer) { StepProfiler.avgLatencyMs() }
    val corner = uiCfg.cornerRadiusDp.dp
    val cardShape = RoundedCornerShape(corner)

    var liveOpen by remember { mutableStateOf(false) }
    var vaultOpen by remember { mutableStateOf(false) }
    var voiceLockOpen by remember { mutableStateOf(false) }
    var brainOpen by remember { mutableStateOf(false) }
    var forgeOpen by remember { mutableStateOf(false) }
    var webIntelOpen by remember { mutableStateOf(false) }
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
                    showResult("HOPE // BRIEFING", "Scanning telemetry & live intel…")
                    directResultBody = DirectActionEngine.buildBriefing(context, AppGraph.http)
                }
                "FOCUS" -> {
                    val msg = DirectActionEngine.activateFocusShield(context, feat.payload.toIntOrNull() ?: 25)
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
                "WEB_SEARCH" -> {
                    showResult("WEB INTEL // ${feat.name.uppercase()}", "Fetching silently…")
                    directResultBody = DirectActionEngine.webSearchInstant(AppGraph.http, feat.payload)
                }
                "MATH" -> {
                    showResult("CALC // ${feat.name.uppercase()}", DirectActionEngine.evaluateMath(feat.payload))
                }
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
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 1. Top Sci-Fi Monochrome System Status Strip
        Row(
            Modifier
                .widthIn(max = 780.dp)
                .fillMaxWidth()
                .liquidGlass(shape = CircleShape, cornerRadius = 22.dp, elevated = true)
                .sciFiSweep(durationMs = 4200)
                .padding(horizontal = 16.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                uiCfg.callsign,
                fontFamily = PuMono,
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.6.sp,
                color = pu.text,
                maxLines = 1,
            )
            Text(
                "BAT:${telemetry.batteryPct}% · RAM:${telemetry.ramUsedPct}% · ${telemetry.networkLabel} · ${if (accessOn) "ACC:ON" else "ACC:OFF"}",
                fontFamily = PuMono,
                fontSize = 10.sp,
                letterSpacing = 0.7.sp,
                color = pu.textSub,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        // 2. Center 3D Monochrome Holographic Core Orb (Tap to launch HOPE Live!)
        val orbSrc = remember { MutableInteractionSource() }
        val orbSize = (138f * uiCfg.orbScale).coerceIn(104f, 176f).dp
        Column(
            Modifier.fillMaxWidth().padding(vertical = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            HoloCoreOrb(
                size = orbSize,
                voiceLevel = if (moodState.hopeMood == EmotionEngine.HopeMood.ANNOYED || moodState.hopeMood == EmotionEngine.HopeMood.NARAAZ) 0.45f else 0.18f,
                speaking = moodState.hopeMood == EmotionEngine.HopeMood.HAPPY || moodState.hopeMood == EmotionEngine.HopeMood.PLAYFUL,
                working = moodState.hopeMood == EmotionEngine.HopeMood.FOCUSED,
                asking = moodState.hopeMood == EmotionEngine.HopeMood.NARAAZ,
                modifier = Modifier
                    .liquidPress(orbSrc, intensity = 1.15f, cornerRadius = 90.dp)
                    .clickable(orbSrc, LocalIndication.current, role = Role.Button) { liveOpen = true },
                dense = true,
            )
            Text(
                if (moodState.hopeMood == EmotionEngine.HopeMood.NARAAZ) "Boss... naraaz hoon. Pehle manao."
                else "Ready, Boss. Tap Core for Live.",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.3).sp,
                color = pu.text,
            )
            Text(
                "MOOD:${moodState.hopeMood.hudLabel} · BOND:${moodState.bondScore}% · ${AdaptiveBrain.compactHudStatus()}",
                fontFamily = PuMono,
                fontSize = 10.5.sp,
                letterSpacing = 1.0.sp,
                color = pu.textSub,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        // 3. Quick Direct Command Bar (Executes silently or routes straight to Chat!)
        Row(
            Modifier
                .widthIn(max = 780.dp)
                .fillMaxWidth()
                .liquidGlass(shape = RoundedCornerShape(24.dp), cornerRadius = 24.dp, elevated = true)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            OutlinedTextField(
                value = quickCmd,
                onValueChange = { quickCmd = it.take(500) },
                modifier = Modifier.weight(1f),
                singleLine = true,
                placeholder = { Text("Command HOPE directly, Boss… (Hindi / Hinglish / EN)", fontSize = 13.5.sp) },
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
            )
        }

        // 4. REAL Live Emotion & Bond Card (reacts live to rude/apology/tired/happy!)
        if (uiCfg.showMoodCard) {
            Column(
                Modifier
                    .widthIn(max = 780.dp)
                    .fillMaxWidth()
                    .liquidGlass(shape = cardShape, cornerRadius = corner, elevated = false)
                    .hudCorners(length = 8.dp)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("EMOTION CORE // ${moodState.hopeMood.hudLabel}", fontFamily = PuMono, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp, color = pu.text)
                    Text("BOSS: ${moodState.bossMood.label}", fontFamily = PuMono, fontSize = 10.sp, color = pu.textSub)
                }
                // Real Bond Gauge Bar (monochrome)
                val dark = pu.dark
                Canvas(Modifier.fillMaxWidth().height(7.dp).clip(CircleShape)) {
                    val track = if (dark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.12f)
                    val fill = if (dark) Color.White else Color.Black
                    drawRect(track)
                    drawRect(fill, size = Size(size.width * (moodState.bondScore / 100f), size.height))
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        moodState.lastCue,
                        Modifier.weight(1f),
                        fontSize = 12.sp,
                        color = pu.textSub,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (moodState.annoyance > 0) {
                        val sootheSrc = remember { MutableInteractionSource() }
                        Text(
                            "MANAO",
                            Modifier
                                .liquidPress(sootheSrc, cornerRadius = 14.dp)
                                .clip(CircleShape)
                                .background(pu.primary)
                                .clickable(sootheSrc, LocalIndication.current, role = Role.Button) {
                                    EmotionEngine.processBossMessage("sorry hope maaf kar do maan jao")
                                    Toast.makeText(context, "HOPE: Hmm... check mood now, Boss.", Toast.LENGTH_SHORT).show()
                                }
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                            fontFamily = PuMono,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = pu.onPrimary,
                        )
                    }
                }
            }
        }

        // 5. TWO REAL WORKING SCI-FI LIVE GRAPHS (Hardware Telemetry + Step Latency)
        if (uiCfg.showGraphs) {
            Row(
                Modifier.widthIn(max = 780.dp).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Graph A: Real Live RAM & Hardware Graph
                Column(
                    Modifier
                        .weight(1f)
                        .liquidGlass(shape = cardShape, cornerRadius = corner, elevated = false)
                        .hudCorners(length = 7.dp)
                        .clickable { showResult("HOPE // HARDWARE DIAGNOSTICS", DirectActionEngine.formatDiagnostics(context)) }
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text("RAM TELEMETRY", fontFamily = PuMono, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.0.sp, color = pu.textSub)
                    Text("${telemetry.ramUsedPct}% · ${String.format(Locale.US, "%.1f", telemetry.batteryTempC)}°C", fontFamily = PuMono, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = pu.text)
                    MonochromeLineGraph(
                        values = ramHistory.toList(),
                        maxValue = 100f,
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                    )
                    Text("FREE ${String.format(Locale.US, "%.1f", telemetry.storageFreeGb)}GB", fontFamily = PuMono, fontSize = 9.5.sp, color = pu.textSub)
                }

                // Graph B: Real Recorded Step Latency Bar Graph
                Column(
                    Modifier
                        .weight(1f)
                        .liquidGlass(shape = cardShape, cornerRadius = corner, elevated = false)
                        .hudCorners(length = 7.dp)
                        .clickable { brainOpen = true }
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text("SPEED GRAPH", fontFamily = PuMono, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.0.sp, color = pu.textSub)
                    Text(if (avgLatency > 0) "${avgLatency}ms avg" else "READY · 0ms", fontFamily = PuMono, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = pu.text)
                    MonochromeBarGraph(
                        values = latencyHistory.map { it.toFloat() },
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                    )
                    Text("${latencyHistory.size} REAL STEPS", fontFamily = PuMono, fontSize = 9.5.sp, color = pu.textSub)
                }
            }
        }

        // 6. Productive Silent Direct-Action Matrix (Zero Unnecessary App Opening!)
        Column(
            Modifier.widthIn(max = 780.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                HudActionTile(PuIcons.Mic, "VOICE CORE", "HOPE Live", "Full autonomous", corner, true, Modifier.weight(1f)) { liveOpen = true }
                HudActionTile(PuIcons.Spark, "SELF-BUILD", "Feature Forge", "${customFeatures.size} live modules", corner, false, Modifier.weight(1f)) { forgeOpen = true }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                HudActionTile(PuIcons.Person, "VAULT", "Memory Folders", "${HopeMemoryStore.listFolders().size} people · ${HopeMemoryStore.compactCount()}", corner, false, Modifier.weight(1f)) { vaultOpen = true }
                HudActionTile(PuIcons.Lock, "VOICE AUTH", "Voice Lock", if (voiceLocked && voiceEnrolled) "BOSS LOCKED" else "Tap to enroll", corner, false, Modifier.weight(1f)) { voiceLockOpen = true }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                HudActionTile(PuIcons.Lines, "DIRECT WEB", "Web Intel", "No browser needed", corner, false, Modifier.weight(1f)) { webIntelOpen = true }
                HudActionTile(PuIcons.Chart, "BRAIN & LOG", "Flows & Speed", AdaptiveBrain.badgeText(), corner, false, Modifier.weight(1f)) { brainOpen = true }
            }
        }

        // 7. Silent Background Media & Briefing Strip (NO app opened!)
        Row(
            Modifier
                .widthIn(max = 780.dp)
                .fillMaxWidth()
                .liquidGlass(shape = cardShape, cornerRadius = corner, elevated = false)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            SilentMiniPill("PREV") { Toast.makeText(context, DirectActionEngine.sendBackgroundMediaKey(context, "previous"), Toast.LENGTH_SHORT).show() }
            SilentMiniPill("PLAY/PAUSE") { Toast.makeText(context, DirectActionEngine.sendBackgroundMediaKey(context, "play_pause"), Toast.LENGTH_SHORT).show() }
            SilentMiniPill("NEXT") { Toast.makeText(context, DirectActionEngine.sendBackgroundMediaKey(context, "next"), Toast.LENGTH_SHORT).show() }
            SilentMiniPill("BRIEFING") {
                scope.launch {
                    showResult("HOPE // BRIEFING", "Loading live briefing…")
                    directResultBody = DirectActionEngine.buildBriefing(context, AppGraph.http)
                }
            }
        }

        // 8. Dynamic Custom Features Built by HOPE (Feature Forge Modules!)
        if (customFeatures.isNotEmpty()) {
            Column(
                Modifier.widthIn(max = 780.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "FORGED CUSTOM MODULES (${customFeatures.size}) — TAP TO RUN",
                    fontFamily = PuMono,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp,
                    color = pu.textSub,
                )
                for (pair in customFeatures.chunked(2)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        for (feat in pair) {
                            HudActionTile(
                                icon = PuIcons.Bolt,
                                kicker = feat.actionType,
                                title = feat.name,
                                subtitle = feat.subtitle,
                                corner = corner,
                                highlight = false,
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
                    .widthIn(max = 780.dp)
                    .fillMaxWidth()
                    .liquidGlass(shape = cardShape, cornerRadius = corner, elevated = false)
                    .padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (setup.account) PuButton("Connect AI Key", onOpenSettings, Modifier.weight(1f), height = 44.dp, fontSize = 13)
                if (setup.accessibility) PuButton("Enable Accessibility", onSetupAccessibility, Modifier.weight(1f), height = 44.dp, fontSize = 13)
            }
        }

        Spacer(Modifier.height(10.dp))
    }

    if (liveOpen) LiveDialog { liveOpen = false }
    if (vaultOpen) MemoryVaultDialog { vaultOpen = false }
    if (voiceLockOpen) VoiceLockDialog { voiceLockOpen = false }
    if (brainOpen) BrainWorkflowsDialog { brainOpen = false }
    if (forgeOpen) FeatureForgeDialog { forgeOpen = false }
    if (webIntelOpen) WebIntelCalcDialog { webIntelOpen = false }
    directResultTitle?.let { title ->
        Dialog(onDismissRequest = { directResultTitle = null }) {
            Column(
                Modifier
                    .widthIn(max = 500.dp)
                    .fillMaxWidth()
                    .liquidGlass(shape = RoundedCornerShape(24.dp), cornerRadius = 24.dp, elevated = true)
                    .hudCorners()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(title, fontFamily = PuMono, fontSize = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp, color = pu.text)
                Text(
                    directResultBody,
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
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
private fun MonochromeLineGraph(values: List<Float>, maxValue: Float, modifier: Modifier = Modifier) {
    val dark = pu.dark
    Canvas(modifier) {
        val gridInk = (if (dark) Color.White else Color.Black).copy(alpha = 0.10f)
        val lineInk = if (dark) Color.White else Color.Black
        // Subtle horizontal HUD gridlines
        for (i in 0..2) {
            val y = size.height * (i / 2f)
            drawLine(gridInk, Offset(0f, y), Offset(size.width, y), 1f)
        }
        if (values.size < 2) {
            val y = size.height * 0.5f
            drawLine(lineInk.copy(alpha = 0.45f), Offset(0f, y), Offset(size.width, y), 2f)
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
        drawPath(
            fillPath,
            brush = Brush.verticalGradient(listOf(lineInk.copy(alpha = 0.22f), Color.Transparent)),
        )
        drawPath(path, color = lineInk, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
    }
}

@Composable
private fun MonochromeBarGraph(values: List<Float>, modifier: Modifier = Modifier) {
    val dark = pu.dark
    Canvas(modifier) {
        val gridInk = (if (dark) Color.White else Color.Black).copy(alpha = 0.10f)
        val barInk = if (dark) Color.White else Color.Black
        drawLine(gridInk, Offset(0f, size.height - 1f), Offset(size.width, size.height - 1f), 1f)
        if (values.isEmpty()) {
            drawLine(barInk.copy(alpha = 0.25f), Offset(0f, size.height * 0.7f), Offset(size.width, size.height * 0.7f), 1.5f)
            return@Canvas
        }
        val peak = (values.maxOrNull() ?: 1000f).coerceAtLeast(100f)
        val slot = size.width / values.size.coerceAtLeast(1)
        val barW = (slot * 0.62f).coerceAtLeast(3f)
        values.forEachIndexed { i, v ->
            val h = ((v / peak).coerceIn(0.08f, 1f)) * (size.height - 4f)
            val x = i * slot + (slot - barW) / 2f
            drawRect(
                color = barInk.copy(alpha = if (i == values.lastIndex) 0.95f else 0.52f),
                topLeft = Offset(x, size.height - h),
                size = Size(barW, h),
            )
        }
    }
}

@Composable
private fun HudActionTile(
    icon: ImageVector,
    kicker: String,
    title: String,
    subtitle: String,
    corner: androidx.compose.ui.unit.Dp,
    highlight: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val src = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(corner)
    Column(
        modifier
            .liquidPress(src, intensity = 1.15f, cornerRadius = corner)
            .liquidGlass(shape = shape, cornerRadius = corner, elevated = highlight)
            .hudCorners(length = 7.dp, strokeWidth = 1.dp)
            .then(if (highlight) Modifier.sciFiSweep(durationMs = 3600) else Modifier)
            .clickable(src, LocalIndication.current, role = Role.Button, onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, null, tint = pu.text, modifier = Modifier.size(15.dp))
            Text(kicker, fontFamily = PuMono, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.0.sp, color = pu.textSub, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = pu.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(subtitle, fontFamily = PuMono, fontSize = 10.sp, color = pu.textSub, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SilentMiniPill(label: String, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    Box(
        Modifier
            .liquidPress(src, intensity = 1.1f, cornerRadius = 16.dp)
            .clip(CircleShape)
            .background(pu.sunken)
            .border(1.dp, pu.line, CircleShape)
            .clickable(src, LocalIndication.current, role = Role.Button, onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontFamily = PuMono, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, color = pu.text)
    }
}

/**
 * Interactive Self-Modification & Feature Forge Dialog:
 * Boss can live-tune HOPE's UI (corners, orb size, grid, graphs, callsign) OR build/delete custom features!
 */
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
                .liquidGlass(shape = RoundedCornerShape(26.dp), cornerRadius = 26.dp, elevated = true)
                .hudCorners()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("HOPE // FEATURE FORGE", fontFamily = PuMono, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.3.sp, color = pu.text)
                    Text("Live UI Self-Mod & Custom Feature Builder", fontFamily = PuMono, fontSize = 10.sp, color = pu.textSub)
                }
                IconBtn(PuIcons.Close, "Close", onDismiss)
            }

            // Live UI Controls (0ms instant update)
            Text("LIVE UI SELF-MODIFICATION", fontFamily = PuMono, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = pu.textSub)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SilentMiniPill("SHARP") { FeatureForge.updateUiSetting("corners", "sharp") }
                SilentMiniPill("SLEEK") { FeatureForge.updateUiSetting("corners", "sleek") }
                SilentMiniPill("ROUND") { FeatureForge.updateUiSetting("corners", "round") }
                SilentMiniPill(if (uiCfg.showGraphs) "GRAPHS:ON" else "GRAPHS:OFF") {
                    FeatureForge.updateUiSetting("graphs", (!uiCfg.showGraphs).toString())
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SilentMiniPill(if (uiCfg.showGrid) "GRID:ON" else "GRID:OFF") {
                    FeatureForge.updateUiSetting("grid", (!uiCfg.showGrid).toString())
                }
                SilentMiniPill("ORB-") { FeatureForge.updateUiSetting("orb_scale", (uiCfg.orbScale - 0.1f).toString()) }
                SilentMiniPill("ORB+") { FeatureForge.updateUiSetting("orb_scale", (uiCfg.orbScale + 0.1f).toString()) }
                SilentMiniPill("RESET") { FeatureForge.updateUiSetting("reset", "1") }
            }

            // Create New Custom Feature
            Text("FORGE NEW WORKING FEATURE", fontFamily = PuMono, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = pu.textSub)
            OutlinedTextField(name, { name = it.take(28) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Feature Name (e.g. CLAT News, Gym Beats)") })
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (t in listOf("WEB_SEARCH", "PLAY_MUSIC", "FOCUS", "OPEN_APP")) {
                    SilentMiniPill(if (actionType == t) "● $t" else t) { actionType = t }
                }
            }
            OutlinedTextField(payload, { payload = it.take(200) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Query / Song / App / Volume %") })
            PuButton(
                "Build & Mount on HUD",
                onClick = {
                    val created = FeatureForge.createFeature(name, "$actionType · $payload", actionType, payload)
                    if (created != null) {
                        name = ""
                        payload = ""
                        Toast.makeText(context, "Mounted '${created.name}' on HOPE HUD!", Toast.LENGTH_SHORT).show()
                    }
                },
                Modifier.fillMaxWidth(),
                enabled = name.isNotBlank() && payload.isNotBlank(),
                height = 44.dp,
                fontSize = 13,
            )

            if (features.isNotEmpty()) {
                Text("ACTIVE FORGED MODULES (TAP TRASH TO REMOVE)", fontFamily = PuMono, fontSize = 10.sp, color = pu.textSub)
                for (f in features) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(pu.sunken)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(f.name, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = pu.text)
                            Text("${f.actionType}: ${f.payload}", fontFamily = PuMono, fontSize = 10.5.sp, color = pu.textSub, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconBtn(PuIcons.Trash, "Remove", { FeatureForge.deleteFeature(f.id) }, tint = pu.textSub, iconSize = 18.dp)
                    }
                }
            }
            PuButton("Done", onDismiss, Modifier.fillMaxWidth(), kind = ButtonKind.OUTLINE, height = 44.dp, fontSize = 14)
        }
    }
}

/** Silent Web Search & Instant Calculator Dialog (Zero Chrome or Calculator Opening!) */
@Composable
fun WebIntelCalcDialog(onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var output by remember { mutableStateOf("Type any question, topic, or math formula (e.g. 'sqrt(144)*25' or 'Supreme Court of India'). Runs silently without opening Chrome.") }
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
                .liquidGlass(shape = RoundedCornerShape(26.dp), cornerRadius = 26.dp, elevated = true)
                .hudCorners()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("HOPE // DIRECT WEB & CALC", Modifier.weight(1f), fontFamily = PuMono, fontSize = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp, color = pu.text)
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
                IconBtn(PuIcons.Send, "Run", { runQuery() }, enabled = query.isNotBlank() && !busy)
            }
            Text(
                if (busy) "Fetching silently…" else output,
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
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
