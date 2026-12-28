package com.phoneuse.ui.chat

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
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
import com.phoneuse.agent.AdaptiveBrain
import com.phoneuse.agent.HopeMemoryStore
import com.phoneuse.agent.StepProfiler
import com.phoneuse.i18n.tr
import com.phoneuse.live.VoiceAuthEngine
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

@Composable
fun MemoryVaultDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val version by HopeMemoryStore.version.collectAsState()
    val folders = remember(version) { HopeMemoryStore.listFolders() }
    var selectedFolder by remember { mutableStateOf("All") }
    var newPerson by remember { mutableStateOf("") }
    var newFact by remember { mutableStateOf("") }
    val facts = remember(version, selectedFolder) { HopeMemoryStore.factsForFolder(selectedFolder) }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .liquidGlass(shape = RoundedCornerShape(26.dp), cornerRadius = 26.dp, elevated = true)
                .hudCorners()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "HOPE // MEMORY VAULT",
                        fontFamily = PuMono,
                        fontSize = 15.sp,
                        letterSpacing = 1.4.sp,
                        fontWeight = FontWeight.Bold,
                        color = pu.text,
                    )
                    Text(
                        "${folders.size} PERSON FOLDERS · ${HopeMemoryStore.compactCount()} RECORDS",
                        fontFamily = PuMono,
                        fontSize = 10.5.sp,
                        letterSpacing = 0.8.sp,
                        color = pu.textSub,
                    )
                }
                IconBtn(PuIcons.Close, tr("Close", "닫기"), onDismiss)
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FolderChip(
                    label = "ALL (${HopeMemoryStore.factsForFolder("All").size})",
                    selected = selectedFolder == "All",
                    onClick = { selectedFolder = "All" },
                )
                for ((folder, count) in folders) {
                    FolderChip(
                        label = "${folder.uppercase()} ($count)",
                        selected = selectedFolder.equals(folder, ignoreCase = true),
                        onClick = {
                            selectedFolder = folder
                            if (newPerson.isBlank()) newPerson = folder
                        },
                    )
                }
            }

            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 120.dp, max = 260.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(pu.sunken)
                    .border(1.dp, pu.line, RoundedCornerShape(18.dp))
                    .verticalScroll(rememberScrollState())
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (facts.isEmpty()) {
                    Text(
                        "No memories in '$selectedFolder' yet. Speak or type e.g. 'My brother likes cricket' and HOPE auto-sorts it.",
                        fontSize = 13.sp,
                        color = pu.textSub,
                        modifier = Modifier.padding(6.dp),
                    )
                } else {
                    for (item in facts) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(pu.surface)
                                .border(0.8.dp, pu.lineSoft, RoundedCornerShape(14.dp))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "[${item.personFolder.uppercase()}]",
                                    fontFamily = PuMono,
                                    fontSize = 10.sp,
                                    letterSpacing = 0.8.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = pu.textSub,
                                )
                                Text(
                                    item.text,
                                    fontSize = 13.5.sp,
                                    lineHeight = 18.sp,
                                    color = pu.text,
                                )
                            }
                            IconBtn(
                                PuIcons.Trash,
                                tr("Delete memory", "기억 삭제"),
                                onClick = { HopeMemoryStore.deleteFact(item.id) },
                                tint = pu.textSub,
                                iconSize = 18.dp,
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                value = newPerson,
                onValueChange = { newPerson = it.take(28) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Person folder (e.g. Brother, Sister, Mom, Friend)") },
            )
            OutlinedTextField(
                value = newFact,
                onValueChange = { newFact = it.take(200) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Memory note (auto-sorts if folder left blank)") },
            )

            ButtonPair {
                PuButton(
                    tr("Save to folder", "폴더에 저장"),
                    onClick = {
                        if (newFact.isNotBlank()) {
                            val ok = HopeMemoryStore.rememberFact(
                                rawText = newFact.trim(),
                                category = "person",
                                personFolder = newPerson.trim().ifBlank { null },
                            )
                            if (ok) {
                                val target = HopeMemoryStore.detectPersonFolder(newFact, newPerson.ifBlank { null })
                                selectedFolder = target
                                newFact = ""
                                Toast.makeText(context, "Saved in $target folder", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    Modifier.weight(1f),
                    enabled = newFact.isNotBlank(),
                    height = 46.dp,
                    fontSize = 14,
                )
                PuButton(
                    tr("Done", "닫기"),
                    onDismiss,
                    Modifier.weight(0.7f),
                    kind = ButtonKind.OUTLINE,
                    height = 46.dp,
                    fontSize = 14,
                )
            }
        }
    }
}

@Composable
private fun FolderChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val bg = if (selected) pu.primary else pu.sunken
    val fg = if (selected) pu.onPrimary else pu.text
    Box(
        Modifier
            .liquidPress(src, intensity = 1.0f, cornerRadius = 18.dp)
            .clip(CircleShape)
            .background(bg)
            .border(1.dp, if (selected) pu.primary else pu.line, CircleShape)
            .clickable(src, LocalIndication.current, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontFamily = PuMono, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp, color = fg, maxLines = 1)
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
                if (ok) "Boss voiceprint locked & active!" else "Couldn't capture clear speech—speak louder for 3 seconds.",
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
                .liquidGlass(shape = RoundedCornerShape(26.dp), cornerRadius = 26.dp, elevated = true)
                .hudCorners()
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                "HOPE // VOICEPRINT LOCK",
                fontFamily = PuMono,
                fontSize = 15.sp,
                letterSpacing = 1.4.sp,
                fontWeight = FontWeight.Bold,
                color = pu.text,
            )
            HoloCoreOrb(
                size = 86.dp,
                voiceLevel = if (enrolling) 0.55f + progress * 0.45f else 0.15f,
                speaking = enrolling,
                working = lockEnabled,
                dense = true,
            )
            Text(
                if (enrolling) "Speak naturally now: \"Hey HOPE, Boss here—lock onto my voice and only listen to me.\""
                else if (enrolled) "Boss voiceprint enrolled. Last live match: ${(sim * 100).toInt()}%. When enabled, HOPE gates out other voices in Live Mode."
                else "Enroll Boss's voice (~3 seconds) so HOPE recognizes your acoustic voiceprint and ignores other speakers in Live Mode.",
                fontSize = 13.5.sp,
                lineHeight = 19.sp,
                color = pu.text2,
            )
            if (enrolling) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                    color = pu.text,
                    trackColor = pu.line,
                )
            }
            if (enrolled) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(pu.sunken)
                        .border(1.dp, pu.line, RoundedCornerShape(18.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Respond ONLY to Boss", fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = pu.text)
                        Text("Acoustic voiceprint gate in Live Mode", fontSize = 12.sp, color = pu.textSub)
                    }
                    PuSwitch(
                        checked = lockEnabled,
                        onCheckedChange = { VoiceAuthEngine.setLockEnabled(it) },
                        label = "Boss Voice Lock",
                    )
                }
            }
            PuButton(
                text = when {
                    enrolling -> "Listening… ${(progress * 100).toInt()}%"
                    enrolled -> "Re-enroll Boss Voice"
                    else -> "Enroll Boss Voice (3s)"
                },
                onClick = {
                    if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                        beginEnrollment()
                    } else {
                        micPermission.launch(Manifest.permission.RECORD_AUDIO)
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = !enrolling,
            )
            ButtonPair {
                if (enrolled) {
                    PuButton(
                        "Clear Print",
                        onClick = {
                            VoiceAuthEngine.clearEnrollment()
                            Toast.makeText(context, "Voiceprint cleared", Toast.LENGTH_SHORT).show()
                        },
                        Modifier.weight(1f),
                        kind = ButtonKind.DANGER,
                        height = 44.dp,
                        fontSize = 13,
                    )
                }
                PuButton(
                    "Close",
                    onDismiss,
                    Modifier.weight(1f),
                    kind = ButtonKind.OUTLINE,
                    height = 44.dp,
                    fontSize = 13,
                )
            }
        }
    }
}

@Composable
fun BrainWorkflowsDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val bVer by AdaptiveBrain.version.collectAsState()
    val pVer by StepProfiler.version.collectAsState()
    var showProfiler by remember { mutableStateOf(false) }
    val report = remember(bVer, pVer, showProfiler) {
        if (showProfiler) StepProfiler.reportText() else AdaptiveBrain.summaryReport()
    }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .liquidGlass(shape = RoundedCornerShape(26.dp), cornerRadius = 26.dp, elevated = true)
                .hudCorners()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (showProfiler) "HOPE // SPEED TELEMETRY" else "HOPE // ADAPTIVE BRAIN",
                    Modifier.weight(1f),
                    fontFamily = PuMono,
                    fontSize = 14.5.sp,
                    letterSpacing = 1.3.sp,
                    fontWeight = FontWeight.Bold,
                    color = pu.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                IconBtn(PuIcons.Close, "Close", onDismiss)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FolderChip("WORKFLOWS & BRAIN", !showProfiler) { showProfiler = false }
                FolderChip("SPEED PROFILER", showProfiler) { showProfiler = true }
            }
            Text(
                report,
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(pu.sunken)
                    .border(1.dp, pu.line, RoundedCornerShape(16.dp))
                    .heightIn(min = 140.dp, max = 300.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(12.dp),
                fontFamily = PuMono,
                fontSize = 11.5.sp,
                lineHeight = 16.5.sp,
                color = pu.text2,
            )
            ButtonPair {
                PuButton(
                    "Copy Log",
                    onClick = {
                        val cm = context.getSystemService(ClipboardManager::class.java)
                        cm?.setPrimaryClip(ClipData.newPlainText("HOPE Telemetry", report))
                        Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
                    },
                    Modifier.weight(1f),
                    height = 44.dp,
                    fontSize = 13,
                )
                PuButton(
                    "Close",
                    onDismiss,
                    Modifier.weight(0.8f),
                    kind = ButtonKind.OUTLINE,
                    height = 44.dp,
                    fontSize = 13,
                )
            }
        }
    }
}
