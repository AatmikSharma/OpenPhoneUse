package com.phoneuse.ui.chat

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.phoneuse.agent.AdaptiveBrain
import com.phoneuse.agent.HopeMemoryStore
import com.phoneuse.agent.ProactiveEngine
import com.phoneuse.agent.SensitiveDataFilter
import com.phoneuse.agent.StepProfiler
import com.phoneuse.agent.TaskLoopGuard
import com.phoneuse.i18n.tr
import com.phoneuse.live.VoiceAuthEngine
import com.phoneuse.ui.glass.CoreOrbState
import com.phoneuse.ui.glass.HoloCoreOrb
import com.phoneuse.ui.glass.hudCorners
import com.phoneuse.ui.glass.liquidGlass
import com.phoneuse.ui.glass.liquidPress
import com.phoneuse.ui.theme.ButtonKind
import com.phoneuse.ui.theme.ButtonPair
import com.phoneuse.ui.theme.IconBtn
import com.phoneuse.ui.theme.PuButton
import com.phoneuse.ui.theme.PuIcons
import com.phoneuse.ui.theme.PuMono
import com.phoneuse.ui.theme.PuSwitch
import com.phoneuse.ui.theme.pu
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * F4 Encrypted Long-Term Memory Vault:
 * - Toggle between Interactive 3D Constellation View (drag to orbit, tap star nodes) and Plain Searchable List.
 * - Full view, search, edit, pin, delete, person folder sorting, source & date stamps.
 * - Automatically rejects passwords, OTPs, and card numbers via SensitiveDataFilter.
 */
@Composable
fun MemoryVaultDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val version by HopeMemoryStore.version.collectAsState()
    val folders = remember(version) { HopeMemoryStore.listFolders() }
    var selectedFolder by remember { mutableStateOf("All") }
    var searchQuery by remember { mutableStateOf("") }
    var constellationView by remember { mutableStateOf(true) }
    var editingId by remember { mutableStateOf<Long?>(null) }
    var editDraft by remember { mutableStateOf("") }
    var newPerson by remember { mutableStateOf("") }
    var newFact by remember { mutableStateOf("") }

    val facts = remember(version, selectedFolder, searchQuery) {
        HopeMemoryStore.queryFacts(folder = selectedFolder, search = searchQuery)
    }
    var inspectedFact by remember(facts) { mutableStateOf(facts.firstOrNull()) }
    val dateFmt = remember { SimpleDateFormat("dd MMM yyyy", Locale.US) }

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
                        "MEMORY VAULT",
                        fontFamily = PuMono,
                        fontSize = 14.sp,
                        letterSpacing = 1.4.sp,
                        fontWeight = FontWeight.Bold,
                        color = pu.text,
                    )
                    Text(
                        "${if (HopeMemoryStore.encryptedAtRest) "AES-256-GCM" else "LOCAL"} · ${folders.size} FOLDERS · ${facts.size} SHOWN",
                        fontFamily = PuMono,
                        fontSize = 10.sp,
                        letterSpacing = 0.7.sp,
                        color = pu.accentText,
                    )
                }
                IconBtn(PuIcons.Close, tr("Close", "닫기"), onDismiss)
            }

            // View Switch: 3D Constellation vs Plain Searchable List
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VaultChip("3D CONSTELLATION", constellationView) { constellationView = true }
                VaultChip("SEARCHABLE LIST", !constellationView) { constellationView = false }
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it.take(80) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Search people, preferences, habits, tasks") },
            )

            // Person Folder Strip
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                VaultChip("ALL (${HopeMemoryStore.queryFacts().size})", selectedFolder == "All") { selectedFolder = "All" }
                for ((folder, count) in folders) {
                    VaultChip("${folder.uppercase()} ($count)", selectedFolder.equals(folder, ignoreCase = true)) {
                        selectedFolder = folder
                        if (newPerson.isBlank()) newPerson = folder
                    }
                }
            }

            if (constellationView) {
                // Interactive 3D Memory Constellation Canvas (drag to orbit, tap any node!)
                MemoryConstellationCanvas(
                    facts = facts.take(28),
                    selectedId = inspectedFact?.id,
                    onSelect = { inspectedFact = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(pu.sunken)
                        .border(1.dp, pu.line, RoundedCornerShape(14.dp)),
                )
                inspectedFact?.let { f ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(pu.surface)
                            .border(1.dp, if (f.pinned) pu.accentBorder else pu.line, RoundedCornerShape(12.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "${if (f.pinned) "PINNED · " else ""}${f.personFolder.uppercase()} · ${f.category.uppercase()}",
                                Modifier.weight(1f),
                                fontFamily = PuMono,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (f.pinned) pu.accentText else pu.textSub,
                            )
                            Text(
                                "${f.source} · ${dateFmt.format(Date(f.timestampMs))}",
                                fontFamily = PuMono,
                                fontSize = 9.5.sp,
                                color = pu.textSub,
                            )
                        }
                        Text(f.text, fontSize = 13.5.sp, lineHeight = 19.sp, color = pu.text)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            VaultChip(if (f.pinned) "UNPIN" else "PIN", f.pinned) { HopeMemoryStore.togglePin(f.id) }
                            VaultChip("EDIT", editingId == f.id) {
                                editingId = f.id
                                editDraft = f.text
                            }
                            VaultChip("DELETE", false) { HopeMemoryStore.deleteFact(f.id) }
                        }
                    }
                }
            } else {
                // Plain Searchable List View with Pin, Edit, Delete, Source & Date
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp, max = 250.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(pu.sunken)
                        .border(1.dp, pu.line, RoundedCornerShape(14.dp))
                        .verticalScroll(rememberScrollState())
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (facts.isEmpty()) {
                        Text("No matching memories.", fontSize = 13.sp, color = pu.textSub, modifier = Modifier.padding(8.dp))
                    } else {
                        for (item in facts) {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(pu.surface)
                                    .border(0.8.dp, if (item.pinned) pu.accentBorder else pu.lineSoft, RoundedCornerShape(12.dp))
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        "${if (item.pinned) "PIN · " else ""}[${item.personFolder.uppercase()}] · ${item.source} · ${dateFmt.format(Date(item.timestampMs))}",
                                        Modifier.weight(1f),
                                        fontFamily = PuMono,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (item.pinned) pu.accentText else pu.textSub,
                                    )
                                }
                                Text(item.text, fontSize = 13.5.sp, lineHeight = 18.sp, color = pu.text)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    VaultChip(if (item.pinned) "UNPIN" else "PIN", item.pinned) { HopeMemoryStore.togglePin(item.id) }
                                    VaultChip("EDIT", editingId == item.id) {
                                        editingId = item.id
                                        editDraft = item.text
                                    }
                                    VaultChip("DELETE", false) { HopeMemoryStore.deleteFact(item.id) }
                                }
                            }
                        }
                    }
                }
            }

            if (editingId != null) {
                OutlinedTextField(
                    value = editDraft,
                    onValueChange = { editDraft = it.take(220) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Edit selected memory") },
                )
                ButtonPair {
                    PuButton(
                        "Save Edit",
                        onClick = {
                            val err = SensitiveDataFilter.rejectionReason(editDraft)
                            if (err != null) {
                                Toast.makeText(context, err, Toast.LENGTH_LONG).show()
                            } else if (HopeMemoryStore.editFact(editingId!!, editDraft)) {
                                editingId = null
                                Toast.makeText(context, "Memory updated", Toast.LENGTH_SHORT).show()
                            }
                        },
                        Modifier.weight(1f),
                        height = 42.dp,
                        fontSize = 13,
                    )
                    PuButton("Cancel Edit", { editingId = null }, Modifier.weight(0.7f), kind = ButtonKind.OUTLINE, height = 42.dp, fontSize = 13)
                }
            }

            // Add new memory (enforces SensitiveDataFilter)
            OutlinedTextField(
                value = newPerson,
                onValueChange = { newPerson = it.take(28) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Person / Folder (optional — auto-detects)") },
            )
            OutlinedTextField(
                value = newFact,
                onValueChange = { newFact = it.take(200) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("New memory (never stores passwords/OTPs/cards)") },
            )

            ButtonPair {
                PuButton(
                    "Save Memory",
                    onClick = {
                        val reject = SensitiveDataFilter.rejectionReason(newFact)
                        if (reject != null) {
                            Toast.makeText(context, reject, Toast.LENGTH_LONG).show()
                        } else if (newFact.isNotBlank()) {
                            val ok = HopeMemoryStore.rememberFact(
                                rawText = newFact.trim(),
                                category = "person",
                                personFolder = newPerson.trim().ifBlank { null },
                                source = "Manual",
                            )
                            if (ok) {
                                val target = HopeMemoryStore.detectPersonFolder(newFact, newPerson.ifBlank { null })
                                selectedFolder = target
                                newFact = ""
                                Toast.makeText(context, "Saved encrypted in $target", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    Modifier.weight(1f),
                    enabled = newFact.isNotBlank(),
                    height = 44.dp,
                    fontSize = 13,
                )
                PuButton("Close", onDismiss, Modifier.weight(0.65f), kind = ButtonKind.OUTLINE, height = 44.dp, fontSize = 13)
            }
        }
    }
}

@Composable
private fun MemoryConstellationCanvas(
    facts: List<HopeMemoryStore.MemoryFact>,
    selectedId: Long?,
    onSelect: (HopeMemoryStore.MemoryFact) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = pu
    var yaw by remember { mutableFloatStateOf(0.4f) }
    var pitch by remember { mutableFloatStateOf(0.25f) }

    // Precompute spherical 3D positions grouped gently by personFolder hash
    val stars = remember(facts) {
        facts.mapIndexed { i, f ->
            val golden = (i + 0.5) / maxOf(1, facts.size)
            val phi = kotlin.math.acos(1.0 - 2.0 * golden).toFloat()
            val theta = (PI * (1.0 + kotlin.math.sqrt(5.0)) * i).toFloat()
            Triple(f, Offset(sin(phi) * cos(theta), cos(phi)), sin(phi) * sin(theta))
        }
    }

    Box(
        modifier.pointerInput(stars) {
            detectDragGestures { change, drag ->
                change.consume()
                yaw += drag.x * 0.008f
                pitch = (pitch + drag.y * 0.008f).coerceIn(-1.2f, 1.2f)
            }
        },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            val radius = size.minDimension * 0.39f
            val cyaw = cos(yaw); val syaw = sin(yaw)
            val cpitch = cos(pitch); val spitch = sin(pitch)

            val projected = stars.map { (fact, xy, z) ->
                val x1 = xy.x * cyaw - z * syaw
                val z1 = xy.x * syaw + z * cyaw
                val y2 = xy.y * cpitch - z1 * spitch
                val z2 = xy.y * spitch + z1 * cpitch
                val persp = 1f / (2.0f - z2 * 0.55f)
                val sx = cx + x1 * radius * persp * 1.45f
                val sy = cy + y2 * radius * persp * 1.45f
                Triple(fact, Offset(sx, sy), ((z2 + 1f) * 0.5f).coerceIn(0f, 1f))
            }

            // Connect memories belonging to the same person folder with crisp constellation lines
            for (i in projected.indices) {
                for (j in i + 1 until projected.size) {
                    if (projected[i].first.personFolder.equals(projected[j].first.personFolder, ignoreCase = true)) {
                        val depthAlpha = minOf(projected[i].third, projected[j].third) * 0.32f
                        drawLine(c.textSub.copy(alpha = depthAlpha), projected[i].second, projected[j].second, strokeWidth = 1.dp.toPx())
                    }
                }
            }

            for ((fact, pos, depth) in projected.sortedBy { it.third }) {
                val isSel = fact.id == selectedId
                val color = when {
                    isSel -> c.accent
                    fact.pinned -> c.accent
                    else -> c.text
                }
                val r = (if (isSel) 6.5f else if (fact.pinned) 4.8f else 3.4f) * (0.65f + 0.55f * depth)
                if (isSel) {
                    drawCircle(c.accent.copy(alpha = 0.25f), r * 2.1f, pos)
                }
                drawCircle(color.copy(alpha = (0.35f + 0.65f * depth).coerceIn(0.25f, 1f)), r, pos)
            }
        }

        // Quick next/prev node cycle pills for effortless tap navigation on tablets
        if (facts.isNotEmpty()) {
            Row(
                Modifier.align(Alignment.BottomEnd).padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                VaultChip("PREV", false) {
                    val idx = facts.indexOfFirst { it.id == selectedId }.let { if (it <= 0) facts.lastIndex else it - 1 }
                    onSelect(facts[idx])
                }
                VaultChip("NEXT", false) {
                    val idx = facts.indexOfFirst { it.id == selectedId }.let { if (it < 0 || it >= facts.lastIndex) 0 else it + 1 }
                    onSelect(facts[idx])
                }
            }
            Text(
                "DRAG TO ORBIT · ${facts.size} NODES",
                Modifier.align(Alignment.TopStart).padding(8.dp),
                fontFamily = PuMono,
                fontSize = 9.sp,
                color = pu.textSub,
            )
        }
    }
}

/**
 * 3D Perspective Task Log Timeline of REAL executed steps (F1 + Art Direction).
 */
@Composable
fun TaskLogTimelineDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val entries by TaskLoopGuard.log.collectAsState()
    val profVer by StepProfiler.version.collectAsState()
    var showProfiler by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .liquidGlass(shape = RoundedCornerShape(18.dp), cornerRadius = 18.dp, elevated = true)
                .hudCorners(amber = true)
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("3D TASK LOG TIMELINE", fontFamily = PuMono, fontSize = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.3.sp, color = pu.text)
                    Text("${entries.size} REAL STEPS RECORDED", fontFamily = PuMono, fontSize = 10.sp, color = pu.accentText)
                }
                IconBtn(PuIcons.Close, "Close", onDismiss)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VaultChip("3D TIMELINE", !showProfiler) { showProfiler = false }
                VaultChip("LATENCY PROFILER", showProfiler) { showProfiler = true }
            }

            if (showProfiler) {
                val report = remember(profVer) { StepProfiler.reportText() }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    VaultChip("SAVE BASELINE", false) {
                        val saved = StepProfiler.saveBaseline()
                        Toast.makeText(context, "Saved $saved baseline samples", Toast.LENGTH_SHORT).show()
                    }
                    VaultChip("CLEAR RUN", false) {
                        StepProfiler.clearCurrent()
                        Toast.makeText(context, "Cleared current timing samples", Toast.LENGTH_SHORT).show()
                    }
                }
                Text(
                    report,
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 140.dp, max = 300.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(pu.sunken)
                        .border(1.dp, pu.line, RoundedCornerShape(12.dp))
                        .verticalScroll(rememberScrollState())
                        .padding(12.dp),
                    fontFamily = PuMono,
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    color = pu.text2,
                )
            } else {
                val fmt = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 140.dp, max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (entries.isEmpty()) {
                        Text(
                            "No executed steps yet. Run any task in Live Mode or Chat to inspect verified steps in 3D depth.",
                            fontSize = 13.sp,
                            color = pu.textSub,
                            modifier = Modifier.padding(8.dp),
                        )
                    } else {
                        entries.take(30).forEachIndexed { idx, step ->
                            val depthScale = (1f - idx * 0.015f).coerceAtLeast(0.88f)
                            val statusColor = when (step.status) {
                                "VERIFIED" -> pu.accent
                                "BLOCKED", "LOOP_STOP", "TIMEOUT" -> pu.danger
                                else -> pu.textSub
                            }
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .graphicsLayer {
                                        scaleX = depthScale
                                        rotationX = -4f
                                        cameraDistance = 16f * density
                                    }
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(pu.sunken)
                                    .border(1.dp, if (idx == 0) pu.accentBorder else pu.line, RoundedCornerShape(12.dp))
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(Modifier.size(8.dp).clip(CircleShape).background(statusColor))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        String.format(Locale.US, "#%02d · %s · %s", step.step, step.tool.uppercase(Locale.US), step.status),
                                        fontFamily = PuMono,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = statusColor,
                                    )
                                    Text(
                                        "${step.target} (${step.app})",
                                        fontSize = 13.sp,
                                        color = pu.text,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Text(
                                    fmt.format(Date(step.timestampMs)),
                                    fontFamily = PuMono,
                                    fontSize = 10.sp,
                                    color = pu.textSub,
                                )
                            }
                        }
                    }
                }
            }

            ButtonPair {
                PuButton(
                    "Copy Log",
                    onClick = {
                        val cm = context.getSystemService(ClipboardManager::class.java)
                        cm?.setPrimaryClip(ClipData.newPlainText("HOPE Task Log", TaskLoopGuard.readableLogText()))
                        Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
                    },
                    Modifier.weight(1f),
                    height = 42.dp,
                    fontSize = 13,
                )
                PuButton("Clear", { TaskLoopGuard.clearLog() }, Modifier.weight(0.6f), kind = ButtonKind.DANGER, height = 42.dp, fontSize = 13)
                PuButton("Close", onDismiss, Modifier.weight(0.6f), kind = ButtonKind.OUTLINE, height = 42.dp, fontSize = 13)
            }
        }
    }
}

/**
 * F3 Proactive Help Control Deck (Opt-In Sources, Quiet Hours, Daily Limit, Suggest-Only).
 */
@Composable
fun ProactiveSettingsDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val cfg by ProactiveEngine.config.collectAsState()
    val suggestions by ProactiveEngine.suggestions.collectAsState()

    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .widthIn(max = 500.dp)
                .fillMaxWidth()
                .liquidGlass(shape = RoundedCornerShape(18.dp), cornerRadius = 18.dp, elevated = true)
                .hudCorners(amber = true)
                .verticalScroll(rememberScrollState())
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("PROACTIVE HELP (F3)", fontFamily = PuMono, fontSize = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp, color = pu.text)
                    Text("Suggest-only · never acts automatically", fontFamily = PuMono, fontSize = 10.sp, color = pu.accentText)
                }
                IconBtn(PuIcons.Close, "Close", onDismiss)
            }

            ProactiveToggleRow("Battery & Thermals", "Low charge & thermal suggestions", cfg.batteryOn) { on ->
                ProactiveEngine.updateConfig { it.copy(batteryOn = on) }
                ProactiveEngine.refreshFromDevice(context)
            }
            ProactiveToggleRow("Calendar", "Morning schedule check-in", cfg.calendarOn) { on ->
                ProactiveEngine.updateConfig { it.copy(calendarOn = on) }
                ProactiveEngine.refreshFromDevice(context)
            }
            ProactiveToggleRow("Notifications", "Unread alert digest suggestions", cfg.notificationsOn) { on ->
                ProactiveEngine.updateConfig { it.copy(notificationsOn = on) }
                ProactiveEngine.refreshFromDevice(context)
            }
            ProactiveToggleRow("Location", "Kota local briefing suggestions", cfg.locationOn) { on ->
                ProactiveEngine.updateConfig { it.copy(locationOn = on) }
                ProactiveEngine.refreshFromDevice(context)
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VaultChip("QUIET ${cfg.quietStartHour}:00-${cfg.quietEndHour}:00", false) {
                    ProactiveEngine.updateConfig { it.copy(quietStartHour = if (it.quietStartHour == 23) 22 else 23) }
                }
                VaultChip("LIMIT ${cfg.dailyLimit}/DAY", false) {
                    ProactiveEngine.updateConfig { it.copy(dailyLimit = if (it.dailyLimit >= 8) 3 else it.dailyLimit + 1) }
                }
            }

            if (suggestions.isNotEmpty()) {
                Text("ACTIVE SUGGESTIONS (${suggestions.size})", fontFamily = PuMono, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = pu.textSub)
                for (s in suggestions) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(pu.sunken)
                            .border(1.dp, pu.accentBorder, RoundedCornerShape(12.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(s.title, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = pu.text)
                        Text(s.whyAmISeeingThis, fontFamily = PuMono, fontSize = 10.sp, color = pu.accentText)
                    }
                }
            }

            PuButton("Done", onDismiss, Modifier.fillMaxWidth(), height = 44.dp, fontSize = 14)
        }
    }
}

@Composable
private fun ProactiveToggleRow(title: String, sub: String, checked: Boolean, onToggle: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(pu.sunken)
            .border(1.dp, pu.line, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = pu.text)
            Text(sub, fontSize = 11.5.sp, color = pu.textSub)
        }
        PuSwitch(checked = checked, onCheckedChange = onToggle, label = title)
    }
}

/**
 * F2 Teach Mode & Routines Editor Dialog (Name, Rename, Delete, Inspect steps).
 */
@Composable
fun BrainWorkflowsDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val bVer by AdaptiveBrain.version.collectAsState()
    val workflows = remember(bVer) { AdaptiveBrain.allWorkflows() }
    var renameTarget by remember { mutableStateOf<String?>(null) }
    var renameDraft by remember { mutableStateOf("") }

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
                    Text("TEACH MODE & WORKFLOWS (F2)", fontFamily = PuMono, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp, color = pu.text)
                    Text("${workflows.size} SAVED · SECRETS AUTO-BLOCKED", fontFamily = PuMono, fontSize = 10.sp, color = pu.accentText)
                }
                IconBtn(PuIcons.Close, "Close", onDismiss)
            }

            if (workflows.isEmpty()) {
                Text(
                    "No taught workflows yet. In HOPE Live, say 'Teach workflow [name]', guide HOPE step by step, and say 'Finish teaching'. Passwords, OTPs and payment fields are never recorded.",
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = pu.textSub,
                )
            } else {
                for (wf in workflows) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(pu.sunken)
                            .border(1.dp, pu.line, RoundedCornerShape(12.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${wf.name} (${wf.steps.size} steps)", Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = pu.text)
                            Text("${wf.runs}x", fontFamily = PuMono, fontSize = 10.sp, color = pu.accentText)
                        }
                        Text(
                            wf.steps.joinToString(" -> ") { "${it.tool}(${it.target})" },
                            fontFamily = PuMono,
                            fontSize = 10.5.sp,
                            color = pu.textSub,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            VaultChip("RENAME", renameTarget == wf.name) {
                                renameTarget = wf.name
                                renameDraft = wf.name
                            }
                            VaultChip("DELETE", false) { AdaptiveBrain.deleteWorkflow(wf.name) }
                        }
                    }
                }
            }

            if (renameTarget != null) {
                OutlinedTextField(renameDraft, { renameDraft = it.take(50) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("New workflow name") })
                ButtonPair {
                    PuButton("Save Name", {
                        if (AdaptiveBrain.renameWorkflow(renameTarget!!, renameDraft)) {
                            renameTarget = null
                            Toast.makeText(context, "Workflow renamed", Toast.LENGTH_SHORT).show()
                        }
                    }, Modifier.weight(1f), height = 42.dp, fontSize = 13)
                    PuButton("Cancel", { renameTarget = null }, Modifier.weight(0.6f), kind = ButtonKind.OUTLINE, height = 42.dp, fontSize = 13)
                }
            }

            PuButton("Close", onDismiss, Modifier.fillMaxWidth(), kind = ButtonKind.OUTLINE, height = 44.dp, fontSize = 14)
        }
    }
}

@Composable
private fun VaultChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val bg = if (selected) pu.accent else pu.sunken
    val fg = if (selected) pu.onAccent else pu.text
    Box(
        Modifier
            .liquidPress(src, intensity = 0.9f, cornerRadius = 10.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .border(1.dp, if (selected) pu.accent else pu.line, RoundedCornerShape(10.dp))
            .clickable(src, LocalIndication.current, role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontFamily = PuMono, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp, color = fg, maxLines = 1)
    }
}

@Composable
fun VoiceLockDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val enrolled by VoiceAuthEngine.enrolled.collectAsState()
    val lockEnabled by VoiceAuthEngine.lockEnabled.collectAsState()
    val enrolling by VoiceAuthEngine.enrolling.collectAsState()
    val progress by VoiceAuthEngine.enrollProgress.collectAsState()
    val sim by VoiceAuthEngine.lastSimilarity.collectAsState()

    fun beginEnrollment() {
        scope.launch {
            val ok = VoiceAuthEngine.enrollFromMic()
            Toast.makeText(
                context,
                if (ok) "Boss voiceprint locked & active" else "Speak clearly for 3 seconds and retry.",
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) beginEnrollment() else Toast.makeText(context, "Microphone permission required", Toast.LENGTH_SHORT).show()
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth()
                .liquidGlass(shape = RoundedCornerShape(18.dp), cornerRadius = 18.dp, elevated = true)
                .hudCorners(amber = true)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("VOICEPRINT LOCK", fontFamily = PuMono, fontSize = 14.sp, letterSpacing = 1.4.sp, fontWeight = FontWeight.Bold, color = pu.text)
            HoloCoreOrb(
                size = 84.dp,
                voiceLevel = if (enrolling) 0.55f + progress * 0.45f else 0.12f,
                orbState = when {
                    enrolling -> CoreOrbState.LISTENING
                    lockEnabled -> CoreOrbState.ACTING
                    else -> CoreOrbState.IDLE
                },
                dense = true,
            )
            Text(
                if (enrolling) "Speak naturally: \"Hey HOPE, Aatmik Sharma here — lock onto my voice.\""
                else if (enrolled) "Boss voiceprint enrolled. Last live match: ${(sim * 100).toInt()}%."
                else "Enroll Boss's acoustic voiceprint (~3 seconds) to gate other speakers in Live Mode.",
                fontSize = 13.5.sp,
                lineHeight = 19.sp,
                color = pu.text2,
            )
            if (enrolling) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),
                    color = pu.accent,
                    trackColor = pu.line,
                )
            }
            if (enrolled) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(pu.sunken)
                        .border(1.dp, pu.line, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Respond only to Boss", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = pu.text)
                        Text("Acoustic speaker gate in Live Mode", fontSize = 11.5.sp, color = pu.textSub)
                    }
                    PuSwitch(checked = lockEnabled, onCheckedChange = { VoiceAuthEngine.setLockEnabled(it) }, label = "Boss Voice Lock")
                }
            }
            PuButton(
                text = when {
                    enrolling -> "Listening… ${(progress * 100).toInt()}%"
                    enrolled -> "Re-enroll Voice"
                    else -> "Enroll Boss Voice (3s)"
                },
                onClick = {
                    if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) beginEnrollment()
                    else micPermission.launch(Manifest.permission.RECORD_AUDIO)
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = !enrolling,
            )
            ButtonPair {
                if (enrolled) {
                    PuButton("Clear", { VoiceAuthEngine.clearEnrollment() }, Modifier.weight(1f), kind = ButtonKind.DANGER, height = 42.dp, fontSize = 13)
                }
                PuButton("Close", onDismiss, Modifier.weight(1f), kind = ButtonKind.OUTLINE, height = 42.dp, fontSize = 13)
            }
        }
    }
}
