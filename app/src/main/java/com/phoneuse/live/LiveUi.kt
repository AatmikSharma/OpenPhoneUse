package com.phoneuse.live

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.phoneuse.app.AppGraph
import com.phoneuse.app.AuthMode
import com.phoneuse.i18n.tr
import com.phoneuse.service.PhoneUseAccessibilityService
import com.phoneuse.ui.glass.LiquidSpring
import com.phoneuse.ui.glass.CoreOrbState
import com.phoneuse.ui.glass.HoloCoreOrb
import com.phoneuse.ui.theme.PuSwitch
import com.phoneuse.ui.glass.hudCorners
import com.phoneuse.ui.glass.liquidGlass
import com.phoneuse.ui.theme.ButtonKind
import com.phoneuse.ui.theme.ButtonPair
import com.phoneuse.ui.theme.IconBtn
import com.phoneuse.ui.theme.PuButton
import com.phoneuse.ui.theme.PuIcons
import com.phoneuse.ui.theme.PuMono
import com.phoneuse.ui.theme.Segmented
import com.phoneuse.ui.theme.pu
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private enum class LiveModeChoice { HANDS_FREE, CONFIRM_STEPS, GUIDE }

@Composable
internal fun LiveButton() {
    var show by remember { mutableStateOf(false) }
    Text(
        "HOPE Live",
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        color = pu.accentText,
        modifier = Modifier.clip(CircleShape).clickable(role = Role.Button) { show = true }.padding(10.dp),
    )
    if (show) LiveDialog { show = false }
}

@Composable
internal fun LiveDialog(close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings = AppGraph.settings
    val hasKey by remember { settings.providerKey(AuthMode.GEMINI).map { it.isNotBlank() } }.collectAsState(null)
    val connected by PhoneUseAccessibilityService.connected.collectAsState()
    val busy by AppGraph.runner.running.collectAsState()
    var mode by remember { mutableStateOf(LiveModeChoice.HANDS_FREE) }
    var shareScreen by remember { mutableStateOf(false) }
    var key by remember { mutableStateOf("") }
    var starting by remember { mutableStateOf(false) }
    fun start() {
        scope.launch {
            try {
                if (hasKey == false) settings.setProviderKey(AuthMode.GEMINI, key.trim())
                val control = mode != LiveModeChoice.GUIDE
                val handsFree = mode == LiveModeChoice.HANDS_FREE
                context.startForegroundService(
                    Intent(context, LiveService::class.java)
                        .putExtra(LiveService.CONTROL, control)
                        .putExtra(LiveService.HANDS_FREE, handsFree)
                        .putExtra(LiveService.SHARE_SCREEN, shareScreen),
                )
                close()
            } catch (_: Exception) {
                starting = false
                Toast.makeText(context, tr("HOPE Live couldn't start", "HOPE Live를 시작하지 못했어요"), Toast.LENGTH_SHORT).show()
            }
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) start() else {
            starting = false
            Toast.makeText(context, tr("Allow microphone access for Live", "Live에 마이크 권한이 필요해요"), Toast.LENGTH_LONG).show()
        }
    }
    Dialog(onDismissRequest = close, properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn)) {
        Column(
            Modifier
                .widthIn(max = 460.dp)
                .liquidGlass(shape = RoundedCornerShape(26.dp), cornerRadius = 26.dp, elevated = true)
                .hudCorners()
                .verticalScroll(rememberScrollState())
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                "HOPE // LIVE",
                fontFamily = PuMono,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                letterSpacing = 1.6.sp,
                color = pu.text,
            )
            Text(
                tr(
                    "100% autonomous device control, Teach-by-Guiding step-by-step workflows, full cross-session memory, instant barge-in, ReVanced Music control, and direct answers for Boss.",
                    "실시간 양방향 음성·입력과 다단계 자동 실행, 학습 메모리로 작동해요.",
                ),
                color = pu.text2,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            )
            Segmented(
                listOf(
                    LiveModeChoice.HANDS_FREE to tr("Autonomous", "핸즈프리"),
                    LiveModeChoice.CONFIRM_STEPS to tr("Confirm", "단계 확인"),
                    LiveModeChoice.GUIDE to tr("Guide", "안내"),
                ),
                mode,
                { if (!starting) mode = it },
            )
            Text(
                when (mode) {
                    LiveModeChoice.HANDS_FREE -> tr(
                        "Autonomous control with Hard Rule 4 safety: payments, sending messages, deleting anything, and security changes ALWAYS pause for your confirmation.",
                        "대화하면서 작업을 끝까지 수행해요. 결제·전송·삭제·비밀번호는 항상 확인해요.",
                    )
                    LiveModeChoice.CONFIRM_STEPS -> tr(
                        "Review every tap, swipe, text edit or Back before it runs.",
                        "모든 탭·밀기·입력·뒤로 가기를 한 번씩 확인해요.",
                    )
                    LiveModeChoice.GUIDE -> tr(
                        "HOPE points on screen and talks you through each step.",
                        "화면에 위치를 표시하고 음성으로 안내해요.",
                    )
                },
                color = pu.textSub,
                fontSize = 13.5.sp,
                lineHeight = 19.sp,
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(pu.sunken)
                    .border(1.dp, if (shareScreen) pu.accentBorder else pu.line, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(tr("Share screen with HOPE", "화면 공유 시작"), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = pu.text)
                    Text(tr("Off by default · one-tap stop always visible", "기본 꺼짐 · 언제든 원탭 중지"), fontSize = 11.5.sp, color = pu.textSub)
                }
                PuSwitch(checked = shareScreen, onCheckedChange = { if (!starting) shareScreen = it }, label = "Share screen")
            }
            if (hasKey == false) {
                OutlinedTextField(
                    key,
                    { key = it },
                    Modifier.fillMaxWidth(),
                    singleLine = true,
                    enabled = !starting,
                    label = { Text("Gemini API key") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                )
                Text(
                    tr("Saved encrypted locally on your Xiaomi Pad 6 — never uploaded to Git.", "이 기기에 암호화 저장돼요."),
                    color = pu.textSub,
                    fontSize = 12.5.sp,
                )
            }
            when {
                !connected -> PuButton(
                    tr("Accessibility settings", "접근성 설정 열기"),
                    { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                    Modifier.fillMaxWidth(),
                )
                busy -> Text(tr("Finish the current task first.", "진행 중인 작업을 먼저 마쳐 주세요."), color = pu.textSub)
                else -> PuButton(
                    tr("Start HOPE Live", "HOPE Live 시작"),
                    {
                        starting = true
                        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) start()
                        else permission.launch(Manifest.permission.RECORD_AUDIO)
                    },
                    Modifier.fillMaxWidth(),
                    enabled = !starting && (hasKey == true || (hasKey == false && key.isNotBlank())),
                )
            }
            PuButton(tr("Cancel", "취소"), close, Modifier.fillMaxWidth(), kind = ButtonKind.OUTLINE)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LiveDock(
    panel: LivePanel,
    atTop: Boolean,
    stop: () -> Unit,
    focus: (Boolean) -> Unit,
    move: () -> Unit,
) {
    val context = LocalContext.current
    val status by panel.status.collectAsState()
    val mic by panel.mic.collectAsState()
    val editing by panel.editing.collectAsState()
    val level by panel.level.collectAsState()
    val speaking by panel.speaking.collectAsState()
    val stepCount by panel.stepCount.collectAsState()
    val activeApp by panel.activeApp.collectAsState()
    val teachingName by panel.teachingName.collectAsState()
    val voiceLocked by VoiceAuthEngine.lockEnabled.collectAsState()
    val voiceAuthOk by VoiceAuthEngine.speakerAuthorized.collectAsState()
    val sharingScreen by panel.sharingScreen.collectAsState()
    val audioRoute by panel.audioRoute.collectAsState()
    val hasError by panel.hasError.collectAsState()
    val expanded by panel.dockExpanded.collectAsState()
    val hidden by panel.dockHidden.collectAsState()
    val proposal by panel.proposal.collectAsState()
    var draft by remember { mutableStateOf("") }

    fun edit(value: Boolean) {
        panel.editing.value = value
        if (value) {
            panel.dockHidden.value = false
            panel.dockExpanded.value = true
        }
        focus(value)
    }

    fun hideOrbCompletely() {
        edit(false)
        panel.dockExpanded.value = false
        panel.dockHidden.value = true
        Toast.makeText(
            context,
            tr("HOPE Orb hidden — tap 'Show Orb' in notification anytime", "HOPE 오브를 숨겼어요 · 알림에서 다시 열 수 있어요"),
            Toast.LENGTH_SHORT,
        ).show()
    }

    // If Boss explicitly hid the Orb and there is no mandatory confirmation card, draw nothing!
    if (hidden && proposal == null && !editing) return

    val dockOrbState = when {
        hasError -> CoreOrbState.ERROR
        proposal != null -> CoreOrbState.CONFIRMING
        stepCount > 0 -> CoreOrbState.ACTING
        speaking -> CoreOrbState.SPEAKING
        mic && level > 0.08f -> CoreOrbState.LISTENING
        else -> CoreOrbState.IDLE
    }

    val showFullBar = expanded || editing || proposal != null

    // COMPACT ORB-ONLY MODE (Default): ONLY the floating 3D Orb in the corner — zero wide bar blocking apps!
    // Tap Orb = expand controls | Long-press Orb = hide completely off-screen.
    if (!showFullBar) {
        Box(
            Modifier.padding(10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .clip(CircleShape)
                    .combinedClickable(
                        role = Role.Button,
                        onClickLabel = tr("Expand HOPE controls", "HOPE 컨트롤 펼치기"),
                        onClick = { panel.dockExpanded.value = true },
                        onLongClickLabel = tr("Hide HOPE Orb", "HOPE 오브 숨기기"),
                        onLongClick = { hideOrbCompletely() },
                    )
                    .padding(2.dp),
                contentAlignment = Alignment.Center,
            ) {
                HoloCoreOrb(
                    size = 50.dp,
                    voiceLevel = if (mic) level else 0f,
                    orbState = dockOrbState,
                    dense = false,
                )
                // Tiny amber dot on top-right edge only when screen sharing is active
                if (sharingScreen) {
                    Box(
                        Modifier
                            .align(Alignment.TopEnd)
                            .padding(3.dp)
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(pu.accent)
                            .border(1.dp, Color.Black, CircleShape),
                    )
                }
            }
        }
        return
    }

    // EXPANDED LIVE DOCK (Opened on tap of Orb, during typing, or for mandatory Hard Rule 4 confirmation)
    val shape = RoundedCornerShape(22.dp)
    Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
        Column(
            Modifier
                .widthIn(max = 540.dp)
                .fillMaxWidth()
                .animateContentSize(LiquidSpring.merge())
                .liquidGlass(shape = shape, cornerRadius = 22.dp, elevated = true)
                .hudCorners(length = 8.dp, strokeWidth = 1.dp)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    Modifier
                        .clip(CircleShape)
                        .clickable(role = Role.Button) {
                            if (proposal == null && !editing) panel.dockExpanded.value = false
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    HoloCoreOrb(
                        size = 42.dp,
                        voiceLevel = if (mic) level else 0f,
                        orbState = dockOrbState,
                        dense = false,
                    )
                }
                Column(Modifier.weight(1f)) {
                    val stateTag = when {
                        teachingName != null -> "HOPE // REC: ${teachingName!!.uppercase(Locale.US)}"
                        voiceLocked && !voiceAuthOk -> "HOPE // VOICE LOCKED"
                        !mic -> "HOPE // MUTED"
                        speaking -> "HOPE // SPEAKING"
                        stepCount > 0 -> String.format(Locale.US, "HOPE // STEP %02d", stepCount)
                        else -> if (voiceLocked) "HOPE // BOSS LOCKED" else "HOPE // LISTENING"
                    }
                    Text(
                        stateTag,
                        fontFamily = PuMono,
                        color = pu.text,
                        fontSize = 12.sp,
                        letterSpacing = 0.8.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val telemetry = if (activeApp.isNotBlank()) "$status · $activeApp" else status
                    Text(
                        telemetry,
                        fontFamily = PuMono,
                        color = pu.textSub,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontSize = 10.5.sp,
                        lineHeight = 14.sp,
                    )
                }
                IconBtn(
                    if (mic) PuIcons.Mic else PuIcons.MicOff,
                    if (mic) tr("Mute", "마이크 끄기") else tr("Unmute", "마이크 켜기"),
                    { panel.mic.value = !mic },
                    tint = if (mic) pu.text else pu.textSub,
                )
                if (proposal == null) IconBtn(
                    if (editing) PuIcons.Close else PuIcons.Lines,
                    if (editing) tr("Close input", "입력 닫기") else tr("Type instruction", "글로 지시"),
                    { edit(!editing) },
                )
                IconBtn(
                    PuIcons.Screen,
                    if (sharingScreen) tr("Stop screen share", "화면 공유 중지") else tr("Start screen share", "화면 공유 시작"),
                    { panel.sharingScreen.value = !sharingScreen },
                    tint = if (sharingScreen) pu.accent else pu.textSub,
                )
                IconBtn(if (atTop) PuIcons.ChevronDown else PuIcons.ChevronUp, tr("Move bar", "위치 이동"), move)
                PuButton(tr("Stop", "종료"), stop, kind = ButtonKind.DANGER, height = 38.dp, fontSize = 12)
            }
            // Compact Minimize-to-Orb & Hide-Completely strip (always 1 tap away!)
            if (proposal == null) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "ORB ONLY",
                        Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(pu.sunken)
                            .border(1.dp, pu.line, RoundedCornerShape(8.dp))
                            .clickable(role = Role.Button) {
                                edit(false)
                                panel.dockExpanded.value = false
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        fontFamily = PuMono,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = pu.text,
                    )
                    Text(
                        "HIDE ORB",
                        Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(pu.sunken)
                            .border(1.dp, pu.line, RoundedCornerShape(8.dp))
                            .clickable(role = Role.Button) { hideOrbCompletely() }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        fontFamily = PuMono,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = pu.accentText,
                    )
                    Text(
                        "AUDIO:$audioRoute",
                        Modifier.weight(1f),
                        fontFamily = PuMono,
                        fontSize = 9.5.sp,
                        color = pu.textSub,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (sharingScreen) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(pu.accentSoft)
                        .border(1.dp, pu.accentBorder, RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        "SCREEN SHARED · AUDIO:$audioRoute",
                        fontFamily = PuMono,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = pu.accentText,
                    )
                    Text(
                        "STOP SHARE",
                        Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(pu.danger)
                            .clickable(role = Role.Button) { panel.sharingScreen.value = false }
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                        fontFamily = PuMono,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                }
            }
            if (editing) {
                val requester = remember { FocusRequester() }
                val keyboard = LocalSoftwareKeyboardController.current
                fun sendTyped() {
                    val text = draft.trim()
                    if (text.isEmpty()) return
                    if (panel.instructions.trySend(text).isSuccess) {
                        draft = ""
                        keyboard?.hide()
                        edit(false)
                        panel.dockExpanded.value = false
                    }
                }
                LaunchedEffect(Unit) {
                    delay(110)
                    runCatching { requester.requestFocus() }
                    keyboard?.show()
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        draft,
                        { draft = it.take(1000) },
                        Modifier.weight(1f).focusRequester(requester),
                        placeholder = { Text(tr("Command HOPE (Hindi / Hinglish / EN)", "HOPE에 입력")) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { sendTyped() }),
                    )
                    IconBtn(
                        PuIcons.Send,
                        tr("Send", "보내기"),
                        { sendTyped() },
                        enabled = draft.isNotBlank(),
                    )
                }
            }
            proposal?.let { p ->
                Text(
                    p.label,
                    Modifier.heightIn(max = 112.dp).verticalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 4.dp),
                    color = if (p.risky) pu.danger else pu.text,
                    fontWeight = if (p.risky) FontWeight.SemiBold else FontWeight.Medium,
                )
                ButtonPair {
                    PuButton(tr("Decline", "거절"), { p.decision.complete(false) }, Modifier.weight(1f), kind = ButtonKind.OUTLINE, height = 44.dp)
                    PuButton(
                        if (p.risky) tr("Confirm", "확인 후 실행") else tr("Allow once", "한 번 허용"),
                        { p.decision.complete(true) },
                        Modifier.weight(1f),
                        kind = if (p.risky) ButtonKind.DANGER else ButtonKind.PRIMARY,
                        height = 44.dp,
                    )
                }
            }
        }
    }
}

/** Monochrome dot-matrix mini orb inside the Live HUD dock. */
@Composable
private fun LiveDotMatrixOrbMini(level: Float, speaking: Boolean, asking: Boolean) {
    val dark = pu.dark
    var timeMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        val start = withFrameMillis { it }
        while (true) withFrameMillis { timeMs = it - start }
    }
    val dots = remember {
        val out = ArrayList<Triple<Float, Float, Float>>()
        val rings = 6
        for (r in 1 until rings) {
            val phi = (r.toFloat() / rings * PI).toFloat()
            val sp = sin(phi); val cp = cos(phi)
            val count = (12 * sp).toInt().coerceAtLeast(4)
            for (i in 0 until count) {
                val theta = (2.0 * PI * i / count).toFloat()
                out.add(Triple(sp * cos(theta), cp, phi + theta))
            }
        }
        out
    }
    Box(
        Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(
                Brush.radialGradient(
                    if (dark) listOf(Color(0xFF1A1A1E), Color(0xFF000000))
                    else listOf(Color(0xFFFFFFFF), Color(0xFFE6E6EA)),
                ),
            )
            .border(1.dp, (if (dark) Color.White else Color.Black).copy(alpha = 0.34f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val rad = size.minDimension * 0.40f
            val c = Offset(size.width * 0.5f, size.height * 0.5f)
            val t = timeMs / 1000f
            val ink = if (dark) Color.White else Color.Black
            for ((dx, dy, ph) in dots) {
                val speed = when {
                    asking -> 5.5f
                    speaking -> 7.0f
                    else -> 3.6f
                }
                val amp = if (speaking) 0.55f + level * 0.45f else 0.35f + level * 0.65f
                val w = (0.5f + 0.5f * sin(t * speed - ph)) * amp
                val rDot = 1.05f + w * 1.35f
                val scale = 1f + (w - 0.5f) * (0.10f + level * 0.16f)
                drawCircle(
                    color = ink.copy(alpha = (0.28f + 0.70f * w).coerceIn(0.20f, 0.98f)),
                    radius = rDot,
                    center = Offset(c.x + dx * rad * scale, c.y + dy * rad * scale),
                )
            }
        }
    }
}

/** Crisp monochrome sci-fi target reticle (red only for risky confirmation). */
@Composable
internal fun LiveMarker(panel: LivePanel) {
    val pointer by panel.pointer.collectAsState()
    val proposal by panel.proposal.collectAsState()
    val dark = pu.dark
    LaunchedEffect(pointer) {
        val shown = pointer ?: return@LaunchedEffect
        delay(2200)
        panel.pointer.compareAndSet(shown, null)
    }
    val from = proposal?.start ?: pointer ?: return
    val to = proposal?.end
    val primary = if (proposal?.risky == true) pu.danger else (if (dark) Color.White else Color.Black)
    val halo = if (dark) Color.Black.copy(alpha = 0.72f) else Color.White.copy(alpha = 0.85f)
    Canvas(Modifier.fillMaxSize()) {
        val a = Offset(from.x.toFloat(), from.y.toFloat())
        val r = 18.dp.toPx()
        val tick = 7.dp.toPx()
        drawCircle(halo, r, a, style = Stroke(5.dp.toPx()))
        drawCircle(primary, r, a, style = Stroke(2.2.dp.toPx()))
        // Minimal precision crosshair ticks
        drawLine(primary, Offset(a.x - r - tick, a.y), Offset(a.x - r + 2.dp.toPx(), a.y), 2.dp.toPx())
        drawLine(primary, Offset(a.x + r - 2.dp.toPx(), a.y), Offset(a.x + r + tick, a.y), 2.dp.toPx())
        drawLine(primary, Offset(a.x, a.y - r - tick), Offset(a.x, a.y - r + 2.dp.toPx()), 2.dp.toPx())
        drawLine(primary, Offset(a.x, a.y + r - 2.dp.toPx()), Offset(a.x, a.y + r + tick), 2.dp.toPx())
        if (to != null) {
            val b = Offset(to.x.toFloat(), to.y.toFloat())
            val unit = (b - a) / (b - a).getDistance().coerceAtLeast(1f)
            val wing = Offset(-unit.y, unit.x) * 8.dp.toPx()
            val base = b - unit * 15.dp.toPx()
            drawLine(halo, a, b, 5.dp.toPx())
            drawLine(primary, a, b, 2.5.dp.toPx())
            drawLine(primary, base + wing, b, 2.5.dp.toPx())
            drawLine(primary, base - wing, b, 2.5.dp.toPx())
        }
    }
}
