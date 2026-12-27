package com.phoneuse.live

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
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
import com.phoneuse.ui.glass.LiquidGlassShaders
import com.phoneuse.ui.glass.LiquidSpring
import com.phoneuse.ui.glass.liquidGlass
import com.phoneuse.ui.theme.ButtonKind
import com.phoneuse.ui.theme.ButtonPair
import com.phoneuse.ui.theme.IconBtn
import com.phoneuse.ui.theme.PuButton
import com.phoneuse.ui.theme.PuIcons
import com.phoneuse.ui.theme.Segmented
import com.phoneuse.ui.theme.pu
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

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
                        .putExtra(LiveService.HANDS_FREE, handsFree),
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
                .liquidGlass(shape = RoundedCornerShape(28.dp), cornerRadius = 28.dp, elevated = true, refract = true)
                .verticalScroll(rememberScrollState())
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("HOPE Live", fontWeight = FontWeight.Bold, fontSize = 22.sp, color = pu.text)
            Text(
                tr(
                    "Full JARVIS voice & typing (Hindi, Hinglish, English) with instant barge-in, ReVanced Music control, background persistence, and self-learning memory for Boss.",
                    "실시간 양방향 음성(한국어·영어·힌디어)과 화면 공유로 바로 대화하고 조작해요.",
                ),
                color = pu.text2,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            )
            Segmented(
                listOf(
                    LiveModeChoice.HANDS_FREE to tr("Hands-free", "핸즈프리"),
                    LiveModeChoice.CONFIRM_STEPS to tr("Confirm", "단계 확인"),
                    LiveModeChoice.GUIDE to tr("Guide", "안내"),
                ),
                mode,
                { if (!starting) mode = it },
            )
            Text(
                when (mode) {
                    LiveModeChoice.HANDS_FREE -> tr(
                        "HOPE acts while you talk. Payments, messages, deletions and passwords ALWAYS pause for your confirmation.",
                        "대화하면서 바로 조작해요. 결제·전송·삭제·비밀번호는 항상 먼저 확인해요.",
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

@Composable
internal fun LiveDock(panel: LivePanel, atTop: Boolean, stop: () -> Unit, focus: (Boolean) -> Unit, move: () -> Unit) {
    val status by panel.status.collectAsState()
    val mic by panel.mic.collectAsState()
    val editing by panel.editing.collectAsState()
    val level by panel.level.collectAsState()
    val speaking by panel.speaking.collectAsState()
    var draft by remember { mutableStateOf("") }
    fun edit(value: Boolean) {
        panel.editing.value = value
        focus(value)
    }
    val proposal by panel.proposal.collectAsState()
    val shape = RoundedCornerShape(26.dp)
    Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
        Column(
            Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .animateContentSize(LiquidSpring.merge())
                .liquidGlass(shape = shape, cornerRadius = 26.dp, elevated = true, refract = true)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LiveLiquidOrbMini(
                    level = if (mic) level else 0f,
                    speaking = speaking,
                    asking = proposal != null,
                )
                Column(Modifier.weight(1f)) {
                    val stateTag = when {
                        !mic -> tr("HOPE Live · muted", "HOPE Live · 음소거")
                        speaking -> tr("HOPE speaking · interrupt anytime", "HOPE 응답 중 · 말하면 바로 중단")
                        else -> "HOPE Live · Listening"
                    }
                    Text(stateTag, color = pu.text, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(status, color = pu.textSub, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp, lineHeight = 15.sp)
                }
                IconBtn(
                    if (mic) PuIcons.Mic else PuIcons.MicOff,
                    if (mic) tr("Mute", "마이크 끄기") else tr("Unmute", "마이크 켜기"),
                    { panel.mic.value = !mic },
                    tint = if (mic) pu.accentText else pu.textSub,
                )
                if (proposal == null) IconBtn(
                    if (editing) PuIcons.Close else PuIcons.Lines,
                    if (editing) tr("Close input", "입력 닫기") else tr("Type instruction", "글로 지시"),
                    { edit(!editing) },
                )
                IconBtn(if (atTop) PuIcons.ChevronDown else PuIcons.ChevronUp, tr("Move bar", "위치 이동"), move)
                PuButton(tr("Stop", "종료"), stop, kind = ButtonKind.DANGER, height = 40.dp, fontSize = 13)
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
                    }
                }
                LaunchedEffect(Unit) {
                    // Wait briefly for WindowManager to drop FLAG_NOT_FOCUSABLE before requesting IME on HyperOS 2.
                    delay(110)
                    runCatching { requester.requestFocus() }
                    keyboard?.show()
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        draft,
                        { draft = it.take(1000) },
                        Modifier.weight(1f).focusRequester(requester),
                        placeholder = { Text(tr("Type to HOPE (Hindi / Hinglish / EN)", "HOPE에 입력")) },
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

@Composable
private fun LiveLiquidOrbMini(level: Float, speaking: Boolean, asking: Boolean) {
    val c = pu
    var time by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        while (true) withFrameMillis { time = it }
    }
    val mode = when {
        asking -> 3f
        speaking -> 2f
        else -> 1f
    }
    Box(
        Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(
                Brush.radialGradient(
                    if (speaking) listOf(Color(0xFF6BA5FF), Color(0xFF2855C8))
                    else listOf(Color(0xFF4BE8D8), Color(0xFF1D7A8A)),
                ),
            )
            .border(1.dp, Color.White.copy(alpha = if (c.dark) 0.4f else 0.85f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Api33MiniOrbCanvas(time, level, mode, c.dark)
        }
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun Api33MiniOrbCanvas(time: Long, level: Float, mode: Float, dark: Boolean) {
    val shader = remember { runCatching { RuntimeShader(LiquidGlassShaders.LIQUID_ORB_AGSL) }.getOrNull() } ?: return
    Canvas(Modifier.fillMaxSize()) {
        shader.setFloatUniform("resolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
        shader.setFloatUniform("time", (time % 600_000L) / 1000f)
        shader.setFloatUniform("voiceLevel", level)
        shader.setFloatUniform("activeMode", mode)
        shader.setFloatUniform("isDark", if (dark) 1f else 0f)
        drawCircle(brush = ShaderBrush(shader))
    }
}

@Composable
internal fun LiveMarker(panel: LivePanel) {
    val pointer by panel.pointer.collectAsState()
    val proposal by panel.proposal.collectAsState()
    LaunchedEffect(pointer) {
        val shown = pointer ?: return@LaunchedEffect
        delay(2800)
        panel.pointer.compareAndSet(shown, null)
    }
    val from = proposal?.start ?: pointer ?: return
    val to = proposal?.end
    val color = if (proposal?.risky == true) pu.danger else Color(0xFF3CE3D6)
    Canvas(Modifier.fillMaxSize()) {
        val a = Offset(from.x.toFloat(), from.y.toFloat())
        drawCircle(Color.White.copy(alpha = 0.9f), 20.dp.toPx(), a, style = Stroke(6.dp.toPx()))
        drawCircle(color, 20.dp.toPx(), a, style = Stroke(4.dp.toPx()))
        if (to != null) {
            val b = Offset(to.x.toFloat(), to.y.toFloat())
            val unit = (b - a) / (b - a).getDistance().coerceAtLeast(1f)
            val wing = Offset(-unit.y, unit.x) * 9.dp.toPx()
            val base = b - unit * 16.dp.toPx()
            drawLine(color, a, b, 4.dp.toPx())
            drawLine(color, base + wing, b, 4.dp.toPx())
            drawLine(color, base - wing, b, 4.dp.toPx())
        }
    }
}
