package com.phoneuse.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phoneuse.BuildConfig
import com.phoneuse.agent.AnswerLength
import com.phoneuse.agent.AdaptiveBrain
import com.phoneuse.agent.HopeMemoryStore
import com.phoneuse.agent.OwnerProfile
import com.phoneuse.agent.Personalization
import com.phoneuse.agent.StepProfiler
import com.phoneuse.app.ControlSpeed
import com.phoneuse.app.FontSize
import com.phoneuse.app.QuietHours
import com.phoneuse.app.SettingsStore
import com.phoneuse.app.ThemeMode
import com.phoneuse.i18n.tr
import com.phoneuse.live.VoiceAuthEngine
import com.phoneuse.ui.chat.DeleteDialog
import com.phoneuse.ui.chat.MemoryVaultDialog
import com.phoneuse.agent.FeatureForge
import com.phoneuse.ui.chat.FeatureForgeDialog
import com.phoneuse.ui.chat.ProactiveSettingsDialog
import com.phoneuse.ui.chat.TaskLogTimelineDialog
import com.phoneuse.mesh.WifiMeshEngine
import com.phoneuse.ui.chat.VoiceLockDialog
import com.phoneuse.ui.chat.WifiMeshDialog
import com.phoneuse.ui.glass.GraphicsSettings
import com.phoneuse.ui.theme.BodyText
import com.phoneuse.ui.theme.ButtonKind
import com.phoneuse.ui.theme.PuButton
import com.phoneuse.ui.theme.PuMono
import com.phoneuse.ui.theme.MonoStyle
import com.phoneuse.ui.theme.PuDialog
import com.phoneuse.ui.theme.PuIcons
import com.phoneuse.ui.theme.Segmented
import com.phoneuse.ui.theme.pu
import kotlinx.coroutines.launch

/** "맞춤 설정": how it talks to you and what it knows about you. Memory has its own tab. */
@Composable
internal fun PersonalPage(settings: SettingsStore, memory: MemorySettings, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    var styleDialog by remember { mutableStateOf(false) }
    var aboutDialog by remember { mutableStateOf(false) }
    SettingsPage(tr("Personalization", "맞춤 설정"), onBack, modifier) {
        Section(tr("How it talks", "말하는 방식"))
        Group {
            NavRow(PuIcons.Chat, tr("Tone and name", "말투와 호칭"), null, sub = styleSummary(memory.personalization), onClick = { styleDialog = true }, first = true, anchor = "personal.style")
            NavRow(
                PuIcons.Person, tr("Tell me about you", "나에 대해 알려주기"), null,
                sub = memory.personalization.about.trim().ifEmpty { tr("Job, where you live, interests", "직업, 사는 곳, 관심사") },
                onClick = { aboutDialog = true }, anchor = "personal.about",
            )
        }
    }
    if (styleDialog) StyleDialog(memory.personalization, onSave = { p -> scope.launch { settings.setPersonalization(p) } }, onDismiss = { styleDialog = false })
    if (aboutDialog) AboutDialog(memory.personalization.about, onSave = { text ->
        scope.launch { settings.setPersonalization(memory.personalization.copy(about = text)) }
    }, onDismiss = { aboutDialog = false })
}

/** "폰 조작": what always asks, what asks unless turned off, the side button and the speed. */
@Composable
internal fun PhoneControlPage(settings: SettingsStore, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    val confirmSend by settings.confirmSend.collectAsState(true)
    val assistAction by settings.assistAction.collectAsState(SettingsStore.DEFAULT_ASSIST_ACTION)
    val speed by settings.controlSpeed.collectAsState(ControlSpeed.NORMAL)
    var choice by remember { mutableStateOf<Choice?>(null) }
    SettingsPage(tr("Phone control", "폰 조작"), onBack, modifier) {
        Section(tr("Always protected", "항상 보호"))
        Group {
            // Money, security and deletion are the user's always-confirm scope.
            LockRow(PuIcons.Card, tr("Confirm before payments and transfers", "결제 · 송금 전 확인"), first = true, anchor = "control.locks")
            LockRow(PuIcons.Lock, tr("You enter passwords yourself", "비밀번호 입력은 직접"))
            LockRow(PuIcons.Trash, tr("Confirm before deleting", "삭제 전 확인"))
        }
        Section(tr("Asks first", "먼저 물어보기"))
        Group {
            SwitchRow(
                PuIcons.Plane, tr("Confirm before sending messages", "메시지 보내기 전 확인"),
                tr("Asks before sending messages or mail, calling, posting, or changing alarms and wallpaper. A call, alarm or timer you asked for yourself, or a text you dictated word for word, goes ahead without asking. Off: still confirms in tasks that read SMS or outside content", "메시지·메일·전화·게시, 알람·배경화면을 바꾸기 전에 물어봐요. 직접 요청한 전화·알람·타이머와 내용까지 그대로 불러 준 문자는 묻지 않고 진행해요. 꺼도 문자(SMS)나 외부 내용을 읽은 작업에서는 확인해요"),
                confirmSend, first = true, anchor = "control.confirmSend",
            ) { v -> scope.launch { settings.setConfirmSend(v) } }
        }
        Section(tr("Control", "조작"))
        Group {
            NavRow(PuIcons.Bolt, tr("Control speed", "조작 속도"), label(SPEED_LABELS, speed), onClick = { choice = Choice.SPEED }, first = true, anchor = "control.speed")
            NavRow(PuIcons.Phone, tr("Press and hold side button", "측면 버튼 길게 누르기"), label(ASSIST_LABELS, assistAction), onClick = { choice = Choice.ASSIST }, anchor = "control.assist")
        }
    }
    when (choice) {
        Choice.ASSIST -> ChoiceDialog(
            tr("Press and hold side button", "측면 버튼 길게 누르기"), ASSIST_LABELS, assistAction, { choice = null },
            note = tr("‘Ideas for this screen’ sends the screen to a light model, which suggests things to do. Nothing happens before you press.", "‘이 화면으로 할 일’은 지금 화면을 가벼운 모델에 보내 할 만한 일을 골라 줘요. 누르기 전에는 아무것도 하지 않아요."),
        ) { v -> scope.launch { settings.setAssistAction(v) } }
        Choice.SPEED -> ChoiceDialog(
            tr("Control speed", "조작 속도"), SPEED_LABELS, speed, { choice = null },
            note = tr("How long it waits for the screen to change. If it keeps mis-tapping on a slow phone or app, try ‘Slow’.", "화면이 바뀌기를 기다리는 시간이에요. 느린 폰이나 앱에서 자꾸 헛누르면 ‘천천히’로 바꿔 보세요."),
        ) { v -> scope.launch { settings.setControlSpeed(v) } }
        else -> Unit
    }
}

/** "알림": quiet hours, and the system's switches for this app's notifications. */
@Composable
internal fun NotificationsPage(settings: SettingsStore, resumeTick: Int, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val quiet by settings.quietHours.collectAsState(QuietHours())
    var quietDialog by remember { mutableStateOf(false) }
    val allowed = remember(resumeTick) { Permissions.status(context, PermissionKey.NOTIFICATIONS).granted }
    val reading = remember(resumeTick) { Permissions.status(context, PermissionKey.NOTIFICATION_ACCESS).granted }
    SettingsPage(tr("Notifications", "알림"), onBack, modifier) {
        Group(Modifier.padding(top = 6.dp)) {
            NavRow(PuIcons.Bell, tr("Notification settings", "알림 설정"), if (allowed) tr("On", "켜짐") else tr("Off", "꺼짐"), dot = if (allowed) pu.success else pu.accentText,
                sub = tr("Sound, vibration and which kinds arrive", "소리, 진동, 받을 알림 종류"), onClick = { Permissions.open(context, PermissionKey.NOTIFICATIONS) }, first = true, anchor = "notify.system")
            NavRow(PuIcons.Clock, tr("Quiet hours", "방해하지 않는 시간"), quietLabel(quiet), onClick = { quietDialog = true }, mono = quiet.on, anchor = "notify.quiet")
            NavRow(PuIcons.Lines, tr("Notification access", "알림 읽기"), if (reading) tr("Allowed", "허용됨") else tr("Off", "꺼짐"),
                sub = tr("Summaries of the notifications you get", "받은 알림 요약"), onClick = { Permissions.open(context, PermissionKey.NOTIFICATION_ACCESS) })
        }
    }
    if (quietDialog) ChoiceDialog(
        tr("Quiet hours", "방해하지 않는 시간"), QUIET_OPTIONS.map { it to quietLabel(it) }, if (quiet.on) quiet else QUIET_OPTIONS.first(), { quietDialog = false },
        note = tr("During this time, HOPE notifications arrive without sound or vibration.", "이 시간에는 HOPE 알림이 소리와 진동 없이 와요."),
    ) { v -> scope.launch { settings.setQuietHours(v) } }
}

/** "음성": the dictation language and wait, reading answers aloud and alarm approval by voice. */
@Composable
internal fun VoicePage(settings: SettingsStore, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    val voice by settings.voiceLanguage.collectAsState(SettingsStore.DEFAULT_VOICE_LANGUAGE)
    val dictationWait by settings.dictationWaitSeconds.collectAsState(SettingsStore.DEFAULT_DICTATION_WAIT_SECONDS)
    val readAloud by settings.readAloud.collectAsState(false)
    var choice by remember { mutableStateOf<Choice?>(null) }
    SettingsPage(tr("Voice", "음성"), onBack, modifier) {
        Section(tr("Speaking to it", "말로 부탁하기"))
        Group {
            NavRow(PuIcons.Mic, tr("Speak by voice", "음성으로 말하기"), label(VOICE_LABELS, voice), onClick = { choice = Choice.VOICE }, first = true, anchor = "voice.language")
            NavRow(PuIcons.Clock, tr("Dictation wait time", "받아쓰기 대기 시간"), label(DICTATION_WAIT_LABELS, dictationWait), onClick = { choice = Choice.DICTATION_WAIT }, anchor = "voice.wait")
        }
        Section(tr("It speaks", "읽어 주기"))
        Group {
            SwitchRow(PuIcons.Chat, tr("Read answers aloud", "답 소리 내어 읽기"), tr("Reads the answer when a task finishes", "작업이 끝나면 답을 읽어 줘요"), readAloud, first = true, anchor = "voice.readAloud") { v -> scope.launch { settings.setReadAloud(v) } }
        }
    }
    when (choice) {
        Choice.VOICE -> ChoiceDialog(tr("Speak by voice", "음성으로 말하기"), VOICE_LABELS, voice, { choice = null }) { v -> scope.launch { settings.setVoiceLanguage(v) } }
        Choice.DICTATION_WAIT -> ChoiceDialog(
            tr("Dictation wait time", "받아쓰기 대기 시간"), DICTATION_WAIT_LABELS, dictationWait, { choice = null },
            note = tr("How long the mic waits for your first word. In the chat box and the floating panel it also waits this long through a pause.", "마이크가 첫마디를 기다리는 시간이에요. 채팅 입력창과 플로팅 패널에서는 말하다 멈췄을 때도 이만큼 기다려요."),
        ) { seconds -> scope.launch { settings.setDictationWaitSeconds(seconds) } }
        else -> Unit
    }
}

/** "화면 표시": theme and text size, each chosen right on the page. */
@Composable
internal fun DisplayPage(settings: SettingsStore, theme: ThemeMode, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    val fontSize by settings.fontSize.collectAsState(FontSize.DEFAULT)
    SettingsPage(tr("Display", "화면 표시"), onBack, modifier) {
        Section(tr("Theme", "테마"))
        AnchoredSegment("display.theme") { Segmented(THEME_OPTIONS, theme, { scope.launch { settings.setThemeMode(it) } }) }
        Section(tr("Text size", "글자 크기"))
        AnchoredSegment("display.font") { Segmented(FONT_LABELS, fontSize, { scope.launch { settings.setFontSize(it) } }) }
    }
}

/** A control that is not a row, still found by search: it scrolls into view the same way. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AnchoredSegment(anchor: String, content: @Composable () -> Unit) {
    val requester = remember { BringIntoViewRequester() }
    val target = LocalSettingsTarget.current
    if (target == anchor) LaunchedEffect(anchor) {
        delay(120)
        requester.bringIntoView()
    }
    Box(Modifier.bringIntoViewRequester(requester)) { content() }
}

/** "고급": tools for looking into how a run went, and experimental features (off by default). */
@Composable
internal fun AdvancedPage(settings: SettingsStore, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var diagnosticControls by remember { mutableStateOf(com.phoneuse.chat.diagnosticsEnabled(context)) }
    val geminiLive by settings.geminiLive.collectAsState(false)
    val profilerVersion by StepProfiler.version.collectAsState()
    var profilerOpen by remember { mutableStateOf(false) }
    val profilerBadge = remember(profilerVersion) { StepProfiler.badgeText() }
    val brainVersion by AdaptiveBrain.version.collectAsState()
    val memVersion by HopeMemoryStore.version.collectAsState()
    val voiceLocked by VoiceAuthEngine.lockEnabled.collectAsState()
    val voiceEnrolled by VoiceAuthEngine.enrolled.collectAsState()
    val forgedFeatures by FeatureForge.features.collectAsState()
    var brainOpen by remember { mutableStateOf(false) }
    var vaultOpen by remember { mutableStateOf(false) }
    var voiceLockOpen by remember { mutableStateOf(false) }
    var forgeOpen by remember { mutableStateOf(false) }
    var timelineOpen by remember { mutableStateOf(false) }
    var proactiveOpen by remember { mutableStateOf(false) }
    var meshOpen by remember { mutableStateOf(false) }
    val meshList by WifiMeshEngine.devices.collectAsState()
    val gfxState by GraphicsSettings.state.collectAsState()
    val brainBadge = remember(brainVersion, memVersion) { AdaptiveBrain.badgeText() }
    val voiceBadge = remember(voiceLocked, voiceEnrolled) { VoiceAuthEngine.statusBadge() }
    SettingsPage(tr("Advanced", "고급"), onBack, modifier) {
        Group(Modifier.padding(top = 6.dp)) {
            SwitchRow(PuIcons.Gear, tr("Show diagnostic controls", "진단 도구 표시"),
                tr("Record masked tool details for new steps and preview one run before saving.", "새 단계의 도구 정보를 가려서 기록하고 한 작업씩 미리 보고 저장해요."), diagnosticControls, first = true, anchor = "advanced.diagnostics") {
                com.phoneuse.chat.setDiagnostics(context, it)
                diagnosticControls = it
            }
            NavRow(
                PuIcons.Chart,
                tr("3D Task Log & Latency", "3D 작업 로그 및 속도"),
                profilerBadge,
                onClick = { timelineOpen = true },
                sub = tr("3D timeline of real executed steps and ms/step metrics", "실행된 단계 타임라인 및 지연 측정"),
                mono = true,
            )
            NavRow(
                PuIcons.Bell,
                tr("Proactive Help (F3)", "능동 제안 설정"),
                "opt-in",
                onClick = { proactiveOpen = true },
                sub = tr("Per-source toggles, quiet hours & daily suggestion cap", "소스별 토글, 방해 금지 시간, 일일 제한"),
                mono = true,
            )
            NavRow(
                PuIcons.Clock,
                tr("HOPE Adaptive Brain", "HOPE 적응형 학습"),
                brainBadge,
                onClick = { brainOpen = true },
                sub = tr("Taught workflows, task recipes, correction ledger & unified memory", "학습된 워크플로우, 작업 레시피 및 통합 기억"),
                mono = true,
            )
            NavRow(
                PuIcons.Person,
                tr("Person Memory Vault", "인물별 기억 폴더"),
                "${HopeMemoryStore.listFolders().size} folders",
                onClick = { vaultOpen = true },
                sub = tr("Auto-sorted folders for Boss, Mom, Dad, Brother, Sister & friends", "가족·친구별로 자동 정리되는 기억 폴더"),
                mono = true,
            )
            NavRow(
                PuIcons.Bolt,
                tr("HOPE Feature Forge", "HOPE 기능 빌더"),
                "${forgedFeatures.size} modules",
                onClick = { forgeOpen = true },
                sub = tr("Self-modify live UI & build custom working HOPE features", "UI 실시간 변경 및 커스텀 기능 직접 생성"),
                mono = true,
            )
            NavRow(
                PuIcons.Phone,
                tr("Wi-Fi Ecosystem Mesh", "Wi-Fi 기기 생태계"),
                "${meshList.count { it.online }}/${meshList.size} online",
                onClick = { meshOpen = true },
                sub = tr("Control Moto Pad 60 Neo, OnePlus 12R, POCO C61 over same Wi-Fi", "같은 Wi-Fi의 모든 기기를 Live·채팅으로 제어해요"),
                mono = true,
            )
            NavRow(
                PuIcons.Lock,
                tr("Boss Voiceprint Lock", "보스 음성 잠금"),
                voiceBadge,
                onClick = { voiceLockOpen = true },
                sub = tr("Enroll Boss's voice so HOPE responds only to you in Live Mode", "보스의 목소리만 인식하도록 등록해요"),
                mono = true,
            )
            NavRow(PuIcons.Gear, tr("App info in Android settings", "Android 앱 정보"), null, onClick = { Permissions.openAppDetails(context) },
                sub = tr("Storage, battery use, force stop", "저장공간, 배터리 사용량, 강제 종료"))
        }
        Section(tr("Display & Power", "그래픽 및 절전"))
        Group {
            SwitchRow(
                PuIcons.Bolt,
                tr("Low-power 3D mode", "저전력 3D 모드"),
                tr("Lower 3D orb refresh rate and disable tilt sensor polling to save battery.", "3D 주사율을 낮추고 기울기 센서를 꺼서 배터리를 아껴요."),
                gfxState.lowPowerMode,
                first = true,
            ) { GraphicsSettings.setLowPowerMode(it) }
            SwitchRow(
                PuIcons.Shield,
                tr("Reduced motion", "모션 줄이기"),
                tr("Freeze orbital rotation and tilt perspective while keeping state indicators clear.", "회전 및 기울기 모션을 멈추고 상태 표시만 유지해요."),
                gfxState.reducedMotion,
            ) { GraphicsSettings.setReducedMotion(it) }
        }
        Section(tr("Live & Voice", "라이브 및 음성"))
        Group {
            SwitchRow(PuIcons.Mic, tr("HOPE Live label in top bar", "상단 바에 HOPE Live 표시"),
                tr("HOPE Live is always available from the top bar. Toggle for extended label.", "상단 바에서 언제든 HOPE Live를 시작할 수 있어요."),
                geminiLive, first = true, anchor = "advanced.geminiLive") { v -> scope.launch { settings.setGeminiLive(v) } }
        }
    }
    if (profilerOpen) StepProfilerDialog(profilerVersion) { profilerOpen = false }
    if (brainOpen) AdaptiveBrainDialog(brainVersion) { brainOpen = false }
    if (vaultOpen) MemoryVaultDialog { vaultOpen = false }
    if (voiceLockOpen) VoiceLockDialog { voiceLockOpen = false }
    if (forgeOpen) FeatureForgeDialog { forgeOpen = false }
    if (timelineOpen) TaskLogTimelineDialog { timelineOpen = false }
    if (proactiveOpen) ProactiveSettingsDialog { proactiveOpen = false }
    if (meshOpen) WifiMeshDialog { meshOpen = false }
}

@Composable
private fun StepProfilerDialog(version: Int, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val report = remember(version) { StepProfiler.reportText() }
    PuDialog(
        title = tr("HOPE Step Latency Profiler", "HOPE 단계 지연 프로파일러"),
        onDismiss = onDismiss,
        confirm = tr("Copy report", "리포트 복사"),
        onConfirm = {
            val cm = context.getSystemService(ClipboardManager::class.java)
            cm?.setPrimaryClip(ClipData.newPlainText("HOPE Latency Report", report))
            Toast.makeText(context, tr("Report copied", "리포트를 복사했어요"), Toast.LENGTH_SHORT).show()
        },
        dismiss = tr("Close", "닫기"),
    ) {
        Text(
            report,
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(pu.sunken)
                .heightIn(max = 320.dp)
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
            fontFamily = PuMono,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            color = pu.text2,
        )
        Row(
            Modifier.fillMaxWidth().padding(top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PuButton(
                tr("Save Baseline", "기준 저장"),
                onClick = {
                    val saved = StepProfiler.saveBaseline()
                    Toast.makeText(context, tr("Saved baseline ($saved steps)", "기준 저장됨 (${saved}단계)"), Toast.LENGTH_SHORT).show()
                },
                Modifier.weight(1f),
                kind = ButtonKind.OUTLINE,
                height = 42.dp,
                fontSize = 13,
            )
            PuButton(
                tr("Clear Current", "현재 기록 지우기"),
                onClick = {
                    StepProfiler.clearCurrent()
                    Toast.makeText(context, tr("Cleared current samples", "현재 기록을 지웠어요"), Toast.LENGTH_SHORT).show()
                },
                Modifier.weight(1f),
                kind = ButtonKind.OUTLINE,
                height = 42.dp,
                fontSize = 13,
            )
        }
    }
}

/** "앱 정보": the version and the bundled libraries. */
@Composable
internal fun AboutPage(onOpenLicenses: () -> Unit, onBack: () -> Unit, modifier: Modifier = Modifier) {
    SettingsPage(tr("About", "앱 정보"), onBack, modifier) {
        Text(OwnerProfile.ASSISTANT_NAME, Modifier.fillMaxWidth().padding(top = 16.dp), fontSize = 22.sp, color = pu.text, textAlign = TextAlign.Center)
        Text(tr("Personal AI assistant exclusively for ${OwnerProfile.OWNER_NAME}", "${OwnerProfile.OWNER_NAME} 전용 개인 AI 비서"), Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 10.dp), fontSize = 13.sp, color = pu.textSub, textAlign = TextAlign.Center)
        Group {
            SettingRow(PuIcons.Info, tr("Version", "버전"), anchor = "about.version") { ValueText(BuildConfig.VERSION_NAME, mono = true, chevron = false) }
            NavRow(PuIcons.File, tr("Open-source licenses", "오픈소스 라이선스"), null, sub = tr("Libraries bundled in this app", "이 앱에 들어 있는 라이브러리"), onClick = onOpenLicenses, anchor = "about.licenses")
        }
    }
}

/** "개인정보와 데이터": how long chats are kept, exporting them, and deleting everything. */
@Composable
internal fun PrivacyPage(
    settings: SettingsStore,
    onOpenExport: () -> Unit,
    onOpenPermissions: () -> Unit,
    onDeleteAll: suspend () -> String,
    countExpired: suspend (Int) -> Int,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val retention by settings.retentionDays.collectAsState(0)
    var retentionDialog by remember { mutableStateOf(false) }
    var deleteAllDialog by remember { mutableStateOf(false) }
    // A shorter retention that would delete conversations at once: (days, how many) until confirmed.
    var shorten by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    SettingsPage(tr("Privacy and data", "개인정보와 데이터"), onBack, modifier) {
        Section(tr("What the AI sees", "AI가 보는 것"))
        Group {
            SettingRow(PuIcons.Screen, tr("The whole screen while it works", "작업 중에는 화면 전체"), sub = tr("Screenshots and the screen's text go to your AI provider only during a task you started", "직접 시작한 작업 중에만 스크린샷과 화면 글자를 AI 제공자에게 보내요"))
            NavRow(PuIcons.Shield, tr("Permissions and keys", "권한과 키"), null, onClick = onOpenPermissions, sub = tr("See and revoke what the app can do", "앱이 할 수 있는 것을 보고 해제해요"))
        }
        Note(tr("The model always sees the whole screen, screenshots included, so it can act reliably.", "정확하게 조작하도록 모델은 항상 화면 전체(스크린샷 포함)를 봐요."))
        Section(tr("Chats", "대화"))
        Group {
            NavRow(PuIcons.Clock, tr("Keep chat history", "대화 기록 보관"), label(RETENTION_LABELS, retention), onClick = { retentionDialog = true }, first = true, anchor = "privacy.retention")
            NavRow(PuIcons.File, tr("Export chats", "대화 내보내기"), tr("JSON · Markdown · Text", "JSON · Markdown · 텍스트"), onClick = onOpenExport)
        }
        Section(tr("Delete", "삭제"))
        Group {
            SettingRow(PuIcons.Trash, tr("Delete all chats and memory", "모든 대화와 기억 삭제"), color = pu.danger, anchor = "privacy.deleteAll", onClick = { deleteAllDialog = true })
        }
    }
    if (retentionDialog) ChoiceDialog(
        tr("Keep chat history", "대화 기록 보관"), RETENTION_LABELS, retention, { retentionDialog = false },
        note = tr("Chats older than this, counted from the last message, are cleared every day. Deleted chats can't be restored.", "마지막 대화 뒤로 이 기간이 지난 대화는 매일 정리돼요. 지운 대화는 되돌릴 수 없어요."),
    ) { v ->
        scope.launch {
            val shorter = v > 0 && (retention <= 0 || v < retention)
            val count = if (shorter) countExpired(v) else 0
            if (count > 0) shorten = v to count else settings.setRetentionDays(v)
        }
    }
    shorten?.let { (days, count) ->
        PuDialog(
            tr("Delete $count chats?", "대화 ${count}개를 지울까요?"),
            { shorten = null },
            tr("Delete and change", "지우고 바꾸기"),
            {
                shorten = null
                scope.launch { settings.setRetentionDays(days) }
            },
            danger = true,
        ) {
            BodyText(tr("Shortening the retention to ‘${label(RETENTION_LABELS, days)}’ deletes $count older chats right away. This can't be undone.", "보관 기간을 ‘${label(RETENTION_LABELS, days)}’로 줄이면 그보다 오래된 대화 ${count}개가 바로 지워져요. 되돌릴 수 없어요."))
        }
    }
    if (deleteAllDialog) {
        DeleteDialog(
            title = tr("Delete all chats and memory?", "모든 대화와 기억을 지울까요?"),
            body = tr("Saved chats and messages, memories, app tips, 'About me', notification history, routines and usage will all be deleted. ", "저장된 대화와 메시지, 기억, 앱 조작 요령, '나에 대해', 알림 기록, 루틴과 사용량이 전부 지워져요. ") +
                tr("This can't be undone. Sign-ins and keys stay (you can remove them under Permissions).", "되돌릴 수 없어요. 로그인과 키는 남아요(권한 화면에서 해제할 수 있어요)."),
            confirm = tr("Delete all", "모두 삭제"),
            onConfirm = {
                deleteAllDialog = false
                scope.launch {
                    val line = onDeleteAll()
                    Toast.makeText(context, line, Toast.LENGTH_SHORT).show()
                }
            },
            onDismiss = { deleteAllDialog = false },
        )
    }
}

@Composable
internal fun StyleDialog(initial: Personalization, onSave: (Personalization) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(initial.callName) }
    var polite by rememberSaveable { mutableStateOf(initial.polite) }
    var length by rememberSaveable { mutableStateOf(initial.length) }
    PuDialog(tr("Tone and name", "말투와 호칭"), onDismiss, tr("Save", "저장"), {
        onSave(initial.copy(callName = name.trim(), polite = polite, length = length))
        onDismiss()
    }) {
        FieldLabel(tr("Name to call you", "부를 이름"))
        FieldBox(name, { name = it.take(30) }, tr("e.g. Alex", "예: 지민님"), tr("Name to call you", "부를 이름"), fill = pu.sunken)
        FieldLabel(tr("Tone", "말투"))
        Segmented(listOf(true to tr("Formal", "존댓말"), false to tr("Casual", "반말")), polite, { polite = it })
        FieldLabel(tr("Answer length", "답 길이"))
        Segmented(AnswerLength.entries.map { it to it.label }, length, { length = it })
    }
}

@Composable
internal fun AboutDialog(initial: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    val c = pu
    var text by rememberSaveable { mutableStateOf(initial) }
    PuDialog(tr("Tell me about you", "나에 대해 알려주기"), onDismiss, tr("Save", "저장"), {
        onSave(text.trim())
        onDismiss()
    }) {
        BodyText(tr("Always used when answering. Write only what you want me to know, like your job, where you live or your interests.", "답할 때 늘 참고해요. 직업, 사는 곳, 관심사처럼 알려주고 싶은 것만 써 주세요."), Modifier.padding(bottom = 12.dp), c.textSub)
        FieldBox(
            text,
            { text = it.take(Personalization.ABOUT_MAX) },
            tr("e.g. I work as a developer in Seattle. I hike on weekends.", "예: 판교에서 개발자로 일해요. 주말엔 등산을 다녀요."),
            tr("About you", "나에 대해"),
            singleLine = false, minHeight = 130.dp, fill = c.sunken,
        )
        Text(
            "${text.length} / ${Personalization.ABOUT_MAX}",
            Modifier.fillMaxWidth().padding(top = 8.dp, end = 4.dp),
            style = MonoStyle, fontSize = 12.5.sp, color = c.textSub, textAlign = TextAlign.End,
        )
    }
}


@Composable
private fun AdaptiveBrainDialog(version: Int, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val report = remember(version) { AdaptiveBrain.summaryReport() }
    PuDialog(
        title = tr("HOPE Adaptive Brain", "HOPE 적응형 학습"),
        onDismiss = onDismiss,
        confirm = tr("Copy summary", "요약 복사"),
        onConfirm = {
            val cm = context.getSystemService(ClipboardManager::class.java)
            cm?.setPrimaryClip(ClipData.newPlainText("HOPE Adaptive Brain", report))
            Toast.makeText(context, tr("Copied", "복사했어요"), Toast.LENGTH_SHORT).show()
        },
        dismiss = tr("Close", "닫기"),
    ) {
        Text(
            report,
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(pu.sunken)
                .heightIn(max = 320.dp)
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
            fontFamily = PuMono,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            color = pu.text2,
        )
        Row(
            Modifier.fillMaxWidth().padding(top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PuButton(
                tr("Reset learned habits", "학습 초기화"),
                onClick = {
                    AdaptiveBrain.reset()
                    HopeMemoryStore.reset()
                    Toast.makeText(context, tr("HOPE Brain & Memory cleared", "학습 및 기억을 초기화했어요"), Toast.LENGTH_SHORT).show()
                },
                Modifier.weight(1f),
                kind = ButtonKind.DANGER,
                height = 42.dp,
                fontSize = 13,
            )
        }
    }
}
