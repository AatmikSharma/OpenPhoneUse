package com.phoneuse.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phoneuse.BuildConfig
import com.phoneuse.agent.AnswerLength
import com.phoneuse.agent.Personalization
import com.phoneuse.agent.StepProfiler
import com.phoneuse.app.ControlSpeed
import com.phoneuse.app.FontSize
import com.phoneuse.app.QuietHours
import com.phoneuse.app.SettingsStore
import com.phoneuse.app.ThemeMode
import com.phoneuse.i18n.tr
import com.phoneuse.ui.chat.DeleteDialog
import com.phoneuse.ui.theme.BodyText
import com.phoneuse.ui.theme.ButtonKind
import com.phoneuse.ui.theme.MonoStyle
import com.phoneuse.ui.theme.PuButton
import com.phoneuse.ui.theme.PuDialog
import com.phoneuse.ui.theme.PuIcons
import com.phoneuse.ui.theme.PuMono
import com.phoneuse.ui.theme.Segmented
import com.phoneuse.ui.theme.pu
import kotlinx.coroutines.delay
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
        note = tr("During this time, OpenPhoneUse notifications arrive without sound or vibration.", "이 시간에는 OpenPhoneUse 알림이 소리와 진동 없이 와요."),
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
    SettingsPage(tr("Advanced", "고급"), onBack, modifier) {
        Group(Modifier.padding(top = 6.dp)) {
            SwitchRow(PuIcons.Gear, tr("Show diagnostic controls", "진단 도구 표시"),
                tr("Record masked tool details for new steps and preview one run before saving.", "새 단계의 도구 정보를 가려서 기록하고 한 작업씩 미리 보고 저장해요."), diagnosticControls, first = true, anchor = "advanced.diagnostics") {
                com.phoneuse.chat.setDiagnostics(context, it)
                diagnosticControls = it
            }
            NavRow(
                PuIcons.Chart,
                tr("Step latency profiler", "단계 지연 프로파일러"),
                profilerBadge,
                onClick = { profilerOpen = true },
                sub = tr("Measure ms/step, settle, read & screen size (Before/After)", "단계별 시간, 대기, 화면 읽기 크기를 측정해요"),
                mono = true,
            )
            NavRow(PuIcons.Gear, tr("App info in Android settings", "Android 앱 정보"), null, onClick = { Permissions.openAppDetails(context) },
                sub = tr("Storage, battery use, force stop", "저장공간, 배터리 사용량, 강제 종료"))
        }
        Section(tr("Experimental features", "실험 기능"))
        Group {
            SwitchRow(PuIcons.Mic, tr("Gemini Live (experimental)", "Gemini Live (실험)"),
                tr("Experimental: may change or stop working. Adds it to the chat's ⋯ menu.", "실험 기능이라 바뀌거나 잘 안 될 수 있어요. 대화 화면 ⋯ 메뉴에 나와요."),
                geminiLive, first = true, anchor = "advanced.geminiLive") { v -> scope.launch { settings.setGeminiLive(v) } }
        }
    }
    if (profilerOpen) StepProfilerDialog(profilerVersion) { profilerOpen = false }
}

@Composable
private fun StepProfilerDialog(version: Int, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val report = remember(version) { StepProfiler.reportText() }
    PuDialog(
        title = tr("Step Latency Profiler", "단계 지연 프로파일러"),
        onDismiss = onDismiss,
        confirm = tr("Copy report", "리포트 복사"),
        onConfirm = {
            val cm = context.getSystemService(ClipboardManager::class.java)
            cm?.setPrimaryClip(ClipData.newPlainText("OpenPhoneUse Latency Report", report))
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
        Text("OpenPhoneUse", Modifier.fillMaxWidth().padding(top = 16.dp), fontSize = 20.sp, color = pu.text, textAlign = TextAlign.Center)
        Text(tr("An open-source AI that uses your phone for you", "폰을 대신 써 주는 오픈소스 AI"), Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 10.dp), fontSize = 13.sp, color = pu.textSub, textAlign = TextAlign.Center)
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
Conversation with Gemini
ROLE

You are a senior Android engineer and UI motion designer. I have attached the source of OpenPhoneUse, an MIT-licensed Android app, which I am customising for my own use on a Xiaomi Pad 6. I have no PC, so I work only from this tablet.



FIRST

Read the project. List the files for the UI, agent loop, device control, accessibility, overlay, com.phoneuse.live and com.phoneuse.skydive. If you cannot open something, say so and do not guess. If I referred to Liquid Glass earlier and you have that context, use it; otherwise use what you know and tell me your assumptions.



GOALS

1. Full Liquid Glass UI across the app and the floating orb: translucency, background blur, refraction, specular highlights, depth, and spring-based physics (stretch, squash, merge, press response). Use AGSL RuntimeShader on Android 13+, with a simpler fallback below. Where Android does not allow sampling what is behind a window, say so and use the closest safe effect. Adapt layouts to the tablet in both orientations.

2. A proper Live Mode like Gemini Live or Claude voice: continuous listening, streaming audio both ways, barge-in within about 200 ms, echo cancellation, noise suppression, Hindi/Hinglish/English, and phone actions while talking. Reuse and complete what already exists.

3. Keep all existing accessibility features and behaviour unchanged.

4. Make device control much faster without losing reliability: measure time per step first, then reduce screen data sent, batch safe actions, replace fixed delays with UI-change events, and verify results. Report before and after numbers.

5. Keep confirmations for payments, messages and deletions.



BUILD WITHOUT A PC

Set up a GitHub Actions workflow that builds the APK so I can download it on the tablet. Explain each step for a tablet browser. Keep my API keys out of the repository, and explain how the APK is signed so updates install over the previous one.



WORK STYLE

Give a plan first and wait for my OK. Then work in small stages, complete files with exact paths, no "rest unchanged". Build after every stage; if I paste an error, give the corrected full file.

All 1,094 entries in the attached aatmiksharma/openphoneuse archive opened cleanly and were inspected directly.   
aatmiksharma/openphoneuse

1. Project Inventory (Verified Files)
Build baseline from app/build.gradle.kts and gradle/libs.versions.toml: compileSdk = 37, minSdk = 30, targetSdk = 36, AGP 9.5.3, Kotlin 2.5.0, Jetpack Compose BOM 2026.09.00, Material 3, OkHttp 5.5.1, and io.github.webrtc-sdk:android:150.7871.10.   
aatmiksharma/openphoneuse

UI (app/src/main/java/com/phoneuse/ui/ — 64 files)
Entry & Adaptive Layout: MainActivity.kt, LaunchTargets.kt, fold/FoldLayout.kt

Theme & Controls: theme/Theme.kt, theme/Controls.kt, theme/Buddy.kt, theme/Icons.kt

Chat: chat/ChatScreen.kt, chat/ChatViewModel.kt, chat/MessageList.kt, chat/Composer.kt, chat/DrawerContent.kt, chat/HomeContent.kt, chat/AttachSheet.kt, chat/CardViews.kt, chat/ChatFolds.kt, chat/ChatFormat.kt, chat/ChatPaneState.kt, chat/ConfirmCopy.kt, chat/ConversationDrafts.kt, chat/Markdown.kt, chat/MarkdownText.kt, chat/ModelSheet.kt, chat/RunExportButton.kt, chat/SourcesSheet.kt, chat/TableColumns.kt

Cards: cards/CardUiState.kt, cards/EventCardView.kt, cards/PermissionCardView.kt, cards/PhotosCardView.kt, cards/PlacesCardView.kt, cards/ResultCard.kt, cards/RoutineCardView.kt, cards/TextCardViews.kt

Settings & Providers: settings/SettingsScreen.kt, settings/SettingsIndex.kt, settings/SettingsRows.kt, settings/SettingsChoices.kt, settings/GeneralPages.kt, settings/ModelsPage.kt, settings/ModelChoice.kt, settings/PermissionsPage.kt, settings/Permissions.kt, settings/ProviderAccounts.kt, settings/ProviderForms.kt, settings/ConnectFlow.kt, settings/ExportPage.kt, settings/ExportFormats.kt, settings/LicensesScreen.kt, settings/Licenses.kt

Routines, Memory, Connectors, Usage, Voice, Skydive Sheet: routines/RoutinesScreen.kt, routines/RoutineBuilderScreen.kt, routines/RoutineComposer.kt, routines/RoutineParts.kt, routines/RoutineTemplateDialog.kt, memory/MemoryScreen.kt, memory/MemoryIcons.kt, connectors/ConnectorsScreen.kt, usage/UsageScreen.kt, usage/PlanUsageBars.kt, voice/VoiceInput.kt, voice/VoiceSheet.kt, voice/VoiceViews.kt, skydive/SkydiveSheet.kt   
aatmiksharma/openphoneuse

Agent Loop & App Orchestration (com.phoneuse.agent/ — 48 files; com.phoneuse.app/ — 25 files; com.phoneuse.risk/ — 1 file)
Core Loop & Timing: agent/AgentLoop.kt, agent/AgentPrompt.kt, agent/ToolExecutor.kt, agent/StepTimings.kt, agent/StepObservations.kt, agent/StepProgress.kt, agent/ModelPlans.kt, agent/ModelRetry.kt, agent/ScreenJournal.kt, agent/ScreenWatch.kt, agent/ActionFact.kt, agent/ActionReceipt.kt, agent/NavigationTrail.kt, agent/RouteRecorder.kt, agent/RouteReplay.kt

Safety & Risk Gates: agent/ConfirmPolicyGate.kt, agent/RiskDeclaration.kt, agent/UserGate.kt, risk/RiskCategory.kt, phone/ConfirmGate.kt

Device Interface & Action Planning: agent/DeviceController.kt, agent/ScreenToolSpecs.kt, agent/PhoneToolSpecs.kt, agent/ToolRegistry.kt, agent/ToolModule.kt, agent/ToolSchema.kt, agent/ToolArgs.kt, agent/FormPlan.kt, agent/SwipePlan.kt, agent/TwoFingerGesture.kt, agent/ListSearch.kt, agent/LookupPlanner.kt, agent/VisionInput.kt, agent/FixedSend.kt, agent/Helper.kt, agent/TransferHarness.kt, agent/PermissionNote.kt

Tool Modules: agent/ConnectorTools.kt, agent/ControlsModule.kt, agent/DeviceInfoModule.kt, agent/FileModule.kt, agent/MemoryModule.kt, agent/MessagingModule.kt, agent/PeopleModule.kt, agent/PhoneModule.kt, agent/PlanModule.kt, agent/ReplyModule.kt, agent/RoutineModule.kt, agent/StepNoteModule.kt, agent/UserModule.kt

App Orchestration: app/AgentRunner.kt, app/AgentEventReducer.kt, app/AppGraph.kt, app/ChatUserGate.kt, app/RoutingUserGate.kt, app/TimedUserGate.kt, app/OverlaySession.kt, app/SettingsStore.kt, app/ModelProviders.kt, app/ModelBackend.kt, app/ModelMenu.kt, app/ModelUpgrade.kt, app/CompatibleEndpoints.kt, app/ConversationStart.kt, app/PlanPause.kt, app/ReadAloud.kt, app/ReturnPolicy.kt, app/RunMemoryPolicy.kt, app/RunSlot.kt, app/RunSteering.kt, app/RunSteps.kt, app/RunWebSearch.kt, app/ScreenAwake.kt, app/FullWipe.kt, app/RetiredData.kt   
aatmiksharma/openphoneuse

Device Control, Accessibility & Screen Representation (com.phoneuse.service/ — 11 files; com.phoneuse.screen/ — 5 files; XML)
Accessibility Service & Controller: service/PhoneUseAccessibilityService.kt, service/AccessibilityDeviceController.kt, service/AccessibilityTreeReader.kt, service/IdleWaiter.kt, service/ReadBudget.kt, service/NodeMatch.kt, service/EdgeGuard.kt, service/OverlayHooks.kt, service/OpenUriPolicy.kt, service/ForegroundStart.kt, service/DebugProbes.kt

Screen Pipeline: screen/TreeCompressor.kt, screen/UiNode.kt, screen/CoordinateSpace.kt, screen/Occlusion.kt, screen/ScreenBusy.kt

Config: app/src/main/res/xml/accessibility_config.xml, app/src/main/AndroidManifest.xml   
aatmiksharma/openphoneuse

Overlay (com.phoneuse.overlay/ — 9 files)
overlay/OverlayManager.kt, overlay/OverlayUi.kt, overlay/OverlayUserGate.kt, overlay/OverlayLifecycleOwner.kt, overlay/AgentUiState.kt, overlay/HandoffBar.kt, overlay/HandoffPlacement.kt, overlay/HandoffWindows.kt, overlay/TouchMarks.kt


aatmiksharma/openphoneuse
Live Mode (com.phoneuse.live/ — 5 files)
live/GeminiLive.kt, live/LiveAudio.kt, live/LiveScreen.kt, live/LiveService.kt, live/LiveUi.kt


aatmiksharma/openphoneuse
Skydive (com.phoneuse.skydive/ — 37 files)
Core & WebRTC: skydive/SkydiveAgent.kt, skydive/SkydiveRuntime.kt, skydive/SkydiveService.kt, skydive/SkydiveSession.kt, skydive/AccessibilitySkydiveSession.kt, skydive/SkydivePeer.kt, skydive/SkydiveSignaling.kt, skydive/ScreenWebRtcFactory.kt, skydive/ScreenFrame.kt, skydive/ScreenDetail.kt, skydive/MicrophoneLevel.kt, skydive/OfflineCheck.kt, skydive/SkydiveAccount.kt, skydive/SkydiveChat.kt, skydive/SkydiveCommands.kt, skydive/SkydiveInk.kt, skydive/SkydiveLaunch.kt, skydive/SkydiveMemory.kt, skydive/SkydivePrompts.kt, skydive/SkydiveStart.kt, skydive/LICENSE-freefall

Auth & Control: skydive/auth/ChatGptLogin.kt, skydive/auth/ChatGptSignIn.kt, skydive/auth/JsonExt.kt, skydive/control/PortalCommand.kt

Floating Orb (bubble/): skydive/bubble/SkydiveBubble.kt, skydive/bubble/BubbleUi.kt, skydive/bubble/BubbleState.kt, skydive/bubble/OrbFace.kt, skydive/bubble/OrbDock.kt

Ink Overlay (overlay/): skydive/overlay/SkydiveInkOverlay.kt, skydive/overlay/InkLayer.kt, skydive/overlay/InkScene.kt, skydive/overlay/InkGeometry.kt, skydive/overlay/InkColors.kt, skydive/overlay/CalloutPlacement.kt, skydive/overlay/OverlayComposeView.kt   
aatmiksharma/openphoneuse

2. Codebase Audit & Architectural Assumptions
A. Liquid Glass Design Spec & Android Window-Sampling Reality
For Liquid Glass, I will target a spatial, visionOS-inspired optical language tuned for 120Hz+ high-refresh displays:

Optical properties: ~30% satin frosted glass density that preserves text contrast, refractive edge bending with subtle multi-band chromatic dispersion (RGB edge split), directional Fresnel specular rim highlights, and layered ambient depth.

Motion physics: High-refresh spring-driven deformation (Spring.StiffnessMediumLow / critically-damped Hooke's-law dynamics) for tactile press squash, drag stretch along the velocity vector, and fluid metaball-style merge/split transitions between the floating orb, speech pill, and expanded panel.

Assumptions: OpenPhoneUse currently uses a flat monochrome palette (LightPu/DarkPu in Theme.kt) with solid opaque surfaces. I will introduce a subtle atmospheric ambient mesh backdrop inside the app so translucency and refraction have real luminance to bend, while preserving legibility and light/dark theme switching.   
aatmiksharma/openphoneuse

Where Android blocks sampling behind a window:

Inside MainActivity (API 33+ / Android 13+): Compose can capture the app's own rendered backdrop via rememberGraphicsLayer() / RenderEffect.createRuntimeShaderEffect() and feed it directly into an AGSL RuntimeShader for real background blur, edge refraction, chromatic dispersion, and specular highlights.

Floating overlays (TYPE_ACCESSIBILITY_OVERLAY in OverlayManager, LiveDock, SkydiveBubble): Android's SurfaceFlinger security boundary forbids an overlay window's AGSL shader from reading raw pixels of other apps behind it. We will use the closest safe native effect:

Hardware cross-window frosted blur via WindowManager.LayoutParams.FLAG_BLUR_BEHIND + blurBehindRadius (API 31+, gated by WindowManager.isCrossWindowBlurEnabled so HyperOS/MIUI power-saving modes degrade cleanly instead of rendering broken black boxes).

An AGSL RuntimeShader applied directly to the orb/dock/card surfaces for procedural refractive caustics, specular glass rim lighting, chromatic edge fringe, voice-reactive fluid waves, and spring squash/stretch/merge SDF shapes.

API 30–32 fallback: RenderEffect.createBlurEffect on API 31–32 for in-app blur; on API 30, layered translucent radial/linear gradients, 1dp luminous top-edge rim borders, and soft multi-pass shadows.

Tablet layouts (Xiaomi Pad 6, portrait & landscape): FoldLayoutPolicy currently sets WIDE_DP = 600 and simply centers a single column. We will upgrade MainActivity, ChatScreen, SettingsScreen, RoutinesScreen, and MemoryScreen to real adaptive layouts: a persistent translucent glass navigation rail + conversation list + main pane in landscape, an adaptive balanced split/drawer layout in portrait, and orientation-aware docking bounds in OverlayManager and SkydiveBubble.   
aatmiksharma/openphoneuse

B. Live Mode Gaps Found in com.phoneuse.live
The existing com.phoneuse.live implementation gives us a solid WebSocket skeleton, but has five concrete gaps we need to fix:

Model ID & language support: GeminiLive.kt hardcodes "models/gemini-live-1" and Lang.name only maps English, Korean, and Arabic. We will make the Live model configurable (defaulting to the current Gemini Live native-audio model, editable in Settings) and update the system prompt for natural Hindi, Hinglish, and English code-switching.   
aatmiksharma/openphoneuse

Echo cancellation & noise suppression bugs in LiveAudio.kt: AudioRecord uses VOICE_COMMUNICATION and attaches AcousticEchoCanceler, but AudioTrack uses USAGE_MEDIA without AudioManager.MODE_IN_COMMUNICATION or session binding, which breaks hardware AEC on many tablets, and NoiseSuppressor / AutomaticGainControl are not attached.   
aatmiksharma/openphoneuse

Barge-in latency (>200 ms today) & overflow crash risk: Currently LiveAudio.kt waits for the server's interrupted WebSocket message before flushing playback, polls with delay(20)/delay(10) on 40ms chunks, and calls check(output.trySend(pcm).isSuccess) (which crashes if packets burst). We will add a local low-latency VAD/energy + spectral-gate detector on 20ms frames (640 bytes @ 16kHz) so speaking immediately flushes AudioTrack within ~80–150 ms, drops stale audio safely via a ring buffer, and forwards the live stream to Gemini so the server cancels its turn cleanly.   
aatmiksharma/openphoneuse

Device actions while talking: GeminiLive.kt declares tools as "behavior": "BLOCKING", rejects concurrent tool calls, and LiveScreen.kt only supports point, tap, type_text, swipe, and back while forcing manual tap approval on every step. We will switch safe actions to non-blocking/async execution with live voice narration, expand tools (open_app, scroll, home, recents, batch), and route risky actions (money, send, delete, security) through the mandatory Liquid Glass confirmation card while executing safe none-risk actions seamlessly.   
aatmiksharma/openphoneuse

Floating Live Orb: Unify the Live Mode dock with a draggable Liquid Glass floating orb (reusing the SkydiveBubble orb ergonomics + voice waveform reactivity) so you can talk and watch the tablet act without a clunky bar blocking content.

C. Device Control Speed Bottlenecks Found in the Code
StepTimings.kt already logs per-step breakdown (modelMs, ttfb, out, toolMs, settleMs, readMs, shotMs, screenChars) to logcat, which is a huge head start. Specific slow paths found in source:   
aatmiksharma/openphoneuse

Hardcoded polling/sleep delays: AccessibilityDeviceController.kt has fixed delay(200) in focus/text verification (lines 540, 879, 891), a repeat(12) { delay(100) } loop in setText, APP_WINDOW_POLL_MS = 100L, and ToolExecutor.kt has delay(90)/delay(96).   
aatmiksharma/openphoneuse

Conservative settle timers: SettlePolicy defaults to firstEventMs = 600, capMs = 1500, and APP_SETTLE waits 1500ms–3000ms. Replacing blind sleeps with event-driven IdleWaiter listeners (TYPE_VIEW_FOCUSED, TYPE_VIEW_TEXT_CHANGED, TYPE_WINDOW_STATE_CHANGED) and early-exit verification cuts idle wait dramatically.   
aatmiksharma/openphoneuse

Screen payload overhead: TreeCompressor.kt serializes all visible nodes with full labels; adding compact pruning of redundant layout wrappers, delta-hinting when the foreground package/screen barely changed, and adaptive screenshot scaling reduces token count and network latency.

Safe batching: ToolExecutor.kt already supports batch; we will refine AgentPrompt.kt and ToolExecutor.kt to batch safe deterministic chains (tap + type_text, multi-field forms, open_app + tap) with per-step UI-change verification and immediate bailout on mismatch, while never relaxing ConfirmPolicyGate / RiskDeclaration for MONEY, SEND, DELETE, or SECURITY.   
aatmiksharma/openphoneuse

3. Build Without a PC (GitHub Actions & Signing)
The repo's existing .github/workflows/ci.yml does not upload an APK artifact, and .github/workflows/release.yml checks against the upstream author's certificate SHA-256 (975d08dd...) and CHANGELOG.md tags.   
aatmiksharma/openphoneuse

For a 100% tablet-only workflow, Stage 1 will add .github/workflows/tablet-build.yml:

Triggers: Every push to main plus a manual Run workflow button (workflow_dispatch) in GitHub's mobile/tablet web UI.

Signing so updates install cleanly over the previous APK: Android requires every update to share the same applicationId and signing certificate. You will generate one personal .jks keystore (either once in Termux on your tablet via keytool, or via a one-time disposable workflow step if you prefer pure browser) and save 4 GitHub Repository Secrets:

RELEASE_KEYSTORE_BASE64 (base64 of your .jks)

RELEASE_STORE_PASSWORD

RELEASE_KEY_ALIAS

RELEASE_KEY_PASSWORD

API keys stay completely out of Git: OpenPhoneUse already stores Gemini/OpenAI/Claude keys locally on-device in encrypted storage (SecretBox.kt / SettingsStore.kt). Neither the repo nor GitHub Secrets will ever hold your AI API keys—you enter them once in the app's Settings screen, and because every update is signed with the same keystore, Android preserves your stored keys, chats, and accessibility permission across upgrades.   
aatmiksharma/openphoneuse

Downloading on Xiaomi Pad 6: After each build (~4–6 minutes), open the repo's Actions tab in your tablet browser → tap the latest green run → scroll to Artifacts → tap OpenPhoneUse-Tablet-APK → unzip and tap the .apk to update in place.

4. Staged Execution Plan
Each stage ends with a green GitHub Actions APK build that you test on your Xiaomi Pad 6 before moving on. Every code delivery will be complete files with exact paths.

Stage	Goal	Key Files Touched / Added	Verification
Stage 1	Tablet CI/CD & Signing Pipeline	.github/workflows/tablet-build.yml, minor signing fallback check in app/build.gradle.kts (if needed)	Trigger workflow from tablet browser, download signed APK, install & confirm clean over-install on a second run.
Stage 2	Baseline Speed Profiler (Before Numbers)	agent/StepTimings.kt, chat/RunDiagnostics.kt, ui/settings/ExportPage.kt (add in-app Latency Profiler overlay/log & before/after summary export)	Run 3–5 standard tasks on Xiaomi Pad 6 and record exact baseline modelMs, settleMs, readMs, shotMs, screenChars, and total step time.
Stage 3	Liquid Glass Core Engine & AGSL Shaders	New ui/glass/LiquidGlassShaders.kt, ui/glass/LiquidGlassSurface.kt, ui/glass/SpringPhysics.kt, ui/theme/Theme.kt, ui/theme/Controls.kt	Verified AGSL refraction/dispersion/specular on API 33+, safe blur/gradient fallback below API 33, smooth 120Hz spring press/drag.
Stage 4	Tablet Adaptive Layouts + App-Wide Liquid Glass	ui/MainActivity.kt, ui/fold/FoldLayout.kt, ui/chat/ChatScreen.kt, ui/chat/Composer.kt, ui/chat/MessageList.kt, ui/chat/DrawerContent.kt, ui/settings/SettingsScreen.kt	Test Xiaomi Pad 6 in both portrait and landscape (and split-screen) with frosted glass surfaces, adaptive panes, and high contrast.
Stage 5	Floating Orb & Overlay Liquid Glass + Spring Merge	overlay/OverlayManager.kt, overlay/OverlayUi.kt, overlay/HandoffBar.kt, skydive/bubble/SkydiveBubble.kt, skydive/bubble/BubbleUi.kt, skydive/bubble/OrbFace.kt	Draggable orb with velocity squash/stretch, edge-snap spring, cross-window hardware blur (FLAG_BLUR_BEHIND gated), and fluid merge into dock/confirm cards.
Stage 6	Live Mode Overhaul (Full-Duplex, <200ms Barge-in, Hindi/Hinglish/EN)	live/LiveAudio.kt, live/GeminiLive.kt, live/LiveScreen.kt, live/LiveService.kt, live/LiveUi.kt, i18n/Lang.kt, app/SettingsStore.kt	Continuous duplex voice with AEC + NoiseSuppressor + AGC, local VAD barge-in <200ms, Hindi/Hinglish/English switching, non-blocking safe phone actions, mandatory confirm cards for money/send/delete/security.
Stage 7	Fast Device Control + After Benchmark	service/AccessibilityDeviceController.kt, service/IdleWaiter.kt, screen/TreeCompressor.kt, agent/ToolExecutor.kt, agent/AgentPrompt.kt, agent/AgentLoop.kt	Re-run the exact Stage 2 tasks on Xiaomi Pad 6 and compare Before vs. After ms/step, screen payload chars, and reliability while verifying accessibility & confirmation gates remain unchanged.
Before I start Stage 1, confirm two quick things:

Does this 7-stage plan look good to proceed?

For generating your personal signing keystore (.jks) once: do you want the Termux one-liner on your tablet (fastest, 20 seconds, stays 100% private on-device) or a pure browser step?

Plan approved. Use Termux. Guide me one step at a time, including installing Termux and adding the keystore to GitHub Actions secrets. Never commit the keystore or passwords to the repo. Then start Stage 1.

We will do the setup in four short checkpoints before moving to Stage 2:

Now: Install Termux and openjdk-17 (keytool)

Next: Generate your personal .jks keystore privately on the tablet (outside any repo)

Then: Add the 4 signing secrets to your GitHub repo from the tablet browser

Stage 1 build: Add .github/workflows/tablet-build.yml and build/install your first signed APK

Checkpoint 1: Install Termux and keytool
Install the right Termux build (skip if you already have the F-Droid or GitHub version installed — do not use the Google Play Store build, as its package repositories are outdated and fail on pkg install):

In your tablet browser, open F-Droid (f-droid.org/packages/com.termux) or GitHub Releases ([github.com/termux/termux-app/releases](https://github.com/termux/termux-app/releases)).

Download the latest arm64-v8a (or universal) APK.

Tap the downloaded APK, allow "Install unknown apps" for your browser if HyperOS/MIUI prompts you, and install.

Open Termux and install openjdk-17 (this gives you keytool for creating your Android signing keystore). Paste and run this single command:

Bash
pkg update -y && pkg upgrade -y -o Dpkg::Options::="--force-confold" && pkg install -y openjdk-17 && keytool -help | head -n 5
Confirm it worked: The last lines of output should print Key and Certificate Management Tool followed by Commands:.

(For peace of mind: OpenPhoneUse's .gitignore already blocks *.jks, *.keystore, and keystore.properties, and in the next step we will store your keystore in a private folder completely outside any Git repository.)   
aatmiksharma/openphoneuse

Reply "Done" once keytool -help prints cleanly (or paste any error you see), and I will walk you through Checkpoint 2.

E: Failed to fetch https://mirrors.sau.edu.cn/termux/apt/termux-main/dists/stable/main/binary-aarch64/Packages.bz2 File has unexpected size (601582 != 596981). Mirror sync in progress? [IP: 2408:8631:e01:ffff::24:251 443]

Hashes of expected file:

- Filesize:596981 [weak]

- SHA512:35d8ec63b52598eaffb27d82034e047985bb956ae3b365065360ea708a02923926d8034906cbaae72142644c966a3a185f5ce7279ac26039c80b06e7e597be8e

- SHA256:b8fd8f2e4971b55fb5d3341e07ed44266fee3c8df173191a8872613d7fb60c54

- SHA1:05faf371db323d45792274c6842d6f6c885d877a [weak]

- MD5Sum:64e6955ad8b1bb58aaea12efc1809eef [weak]

Release file created at: Thu, 10 Dec 2026 06:41:00 +0000

E: Some index files failed to download. They have been ignored, or old ones used inst After pasting the command that you have given, this came. Solve it and I don't know coding. Just give me every codes and we'll do everything step by step. ead.

~ $

No problem at all—that error is not your fault. Termux automatically picked a download server (mirrors.sau.edu.cn) that is currently out of sync.

This single command switches Termux to the official primary server and installs openjdk-17 (keytool) without any menus or prompts.

Copy this entire block, paste it into Termux, and press Enter:

Bash
echo "deb https://packages.termux.dev/apt/termux-main stable main" > "$PREFIX/etc/apt/sources.list" && rm -f "$PREFIX/etc/termux/chosen_mirrors" && apt clean && apt update && DEBIAN_FRONTEND=noninteractive apt install -y -o Dpkg::Options::="--force-confold" openjdk-17 && keytool -help | head -n 5
It will download ~200 MB (may take 1–2 minutes). When it finishes, you should see Key and Certificate Management Tool at the bottom.

Reply "Done" when it finishes—or paste whatever appears if anything stops—and we will do Step 2 (generating your private signing key).

$ echo "deb https://packages.termux.dev/apt/termux-main stable main" > "$PREFIX/etc/apt/sources.list" && rm -f "$PREFIX/etc/termux/chosen_mirrors" && apt clean && apt update && DEBIAN_FRONTEND=noninteractive apt install -y -o Dpkg::Options::="--force-confold" openjdk-17 && keytool -help | head -n 5

Get:1 https://packages.termux.dev/apt/termux-main stable InRelease [14.0 kB]

Get:2 https://packages.termux.dev/apt/termux-main stable/main aarch64 Packages [599 kB]

Fetched 613 kB in 2s (246 kB/s)

Reading package lists... Done

Building dependency tree... Done

Reading state information... Done

50 packages can be upgraded. Run 'apt list --upgradable' to see them.

Reading package lists... Done

Building dependency tree... Done

Reading state information... Done

openjdk-17 is already the newest version (17.0.21.1).

0 upgraded, 0 newly installed, 0 to remove and 50 not upgraded.

Key and Certificate Management Tool



Commands:



-certreq Generates a certificate request

-changealias Changes an entry's alias

-delete Deletes an entry

-exportcert Exports certificate

-genkeypair Generates a key pair

-genseckey Generates a secret key

-gencert Generates certificate from a certificate request

-importcert Imports a certificate or a certificate chain

-importpass Imports a password

-importkeystore Imports one or all entries from another keystore

-keypasswd Changes the key password of an entry

-list Lists entries in a keystore

-printcert Prints the content of a certificate

-printcertreq Prints the content of a certificate request

-printcrl Prints the content of a CRL file

-storepasswd Changes the store password of a keystore

-showinfo Displays security-related information

-version Prints the program version



Use "keytool -?, -h, or --help" for this help message

Use "keytool -command_name --help" for usage of command_name.

Use the -conf <url> option to specify a pre-configured options file.

~ $

keytool is ready.

Checkpoint 2: Generate Your Personal Signing Key (Privately on Your Tablet)
This single command creates your personal signing keystore inside a private Termux folder (~/.openphoneuse-keys), completely outside any Git repository. It automatically generates a strong password (so there is no typing or prompt confusion) and converts the keystore to the one-line text format GitHub Secrets needs.

Copy this entire block, paste it into Termux, and press Enter:

Bash
KEY_DIR="$HOME/.openphoneuse-keys"
mkdir -p "$KEY_DIR" && chmod 700 "$KEY_DIR"
if [ -f "$KEY_DIR/release.jks" ]; then
  echo "Keystore already exists at $KEY_DIR/release.jks (not overwriting)."
else
  PASS=$(LC_ALL=C tr -dc 'A-Za-z0-9' < /dev/urandom | head -c 24)
  ALIAS="openphoneuse"
  keytool -genkeypair -noprompt \
    -keystore "$KEY_DIR/release.jks" \
    -storetype PKCS12 \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -alias "$ALIAS" \
    -storepass "$PASS" -keypass "$PASS" \
    -dname "CN=OpenPhoneUse Personal, OU=Tablet, O=Personal, L=Kota, ST=RJ, C=IN"
  base64 "$KEY_DIR/release.jks" | tr -d '\n' > "$KEY_DIR/keystore_base64.txt"
  cat > "$KEY_DIR/secrets_info.txt" << EOF
RELEASE_KEY_ALIAS=$ALIAS
RELEASE_STORE_PASSWORD=$PASS
RELEASE_KEY_PASSWORD=$PASS
EOF
  chmod 600 "$KEY_DIR/release.jks" "$KEY_DIR/keystore_base64.txt" "$KEY_DIR/secrets_info.txt"
fi
echo "=== KEYSTORE READY ==="
cat "$KEY_DIR/secrets_info.txt"
echo "Base64 length: $(wc -c < "$KEY_DIR/keystore_base64.txt") characters"
Important security rule:

Keep those 3 printed lines private—do not paste your password or base64 key into this chat.

Save a backup note of RELEASE_STORE_PASSWORD somewhere safe (like a password manager or locked note) so you never lose it.

Reply "Done" once you see === KEYSTORE READY === and a Base64 length: number (around 3,000–4,000 characters), and I will guide you through Checkpoint 3 (getting your repo ready on GitHub and adding the 4 secrets from your tablet browser).

Okay, so all the keystore is ready and it's given me release key alias, release store password, release key password, base 64 length 369 ছয় characters.

Great — 3696 characters is the exact right size for a PKCS12 keystore.

Checkpoint 3: Create Your GitHub Copy & Add the 4 Signing Secrets (Tablet Browser)
Because you should never upload your keystore or passwords as repository files, we will store them in GitHub Actions Secrets (encrypted and invisible to anyone else, even on a public fork).

Part A — Fork the repo in your tablet browser
Open your tablet browser and go to:

[https://github.com/aatmiksharma/openphoneuse](https://github.com/aatmiksharma/openphoneuse)

(Sign in to your GitHub account if you aren't already.)

Tap Fork (top right) → tap Create fork.

Wait a few seconds until your own copy opens ([github.com/YOUR-USERNAME/openphoneuse](https://github.com/YOUR-USERNAME/openphoneuse)).

Tap the Actions tab at the top of your forked repo.

If GitHub shows a green button "I understand my workflows, go ahead and enable them", tap it.

Part B — Make the 3,696-character key easy to copy (Termux)
Selecting 3,696 wrapped characters directly inside Termux is tricky. Run these two short commands in Termux to temporarily place readable copies in your tablet's Downloads folder (we will delete them right after pasting):

First command (if Android asks for storage permission, tap Allow):

Bash
termux-setup-storage
Second command (after tapping Allow):

Bash
cp "$HOME/.openphoneuse-keys/secrets_info.txt" "$HOME/storage/downloads/TEMP_secrets_info.txt" && cp "$HOME/.openphoneuse-keys/keystore_base64.txt" "$HOME/storage/downloads/TEMP_keystore_base64.txt" && echo "Copied to Downloads!"
Part C — Add the 4 Secrets in your tablet browser
Go back to your forked repo in the tablet browser ([github.com/YOUR-USERNAME/openphoneuse](https://github.com/YOUR-USERNAME/openphoneuse)).

Tap Settings in the top bar (if you don't see it, tap ... at the right end of the bar).

In the left menu, tap Secrets and variables → Actions.

Tap the green New repository secret button and add these 4 secrets one by one (names must be exact ALL CAPS):

Secret Name	What to Paste
RELEASE_KEY_ALIAS	openphoneuse
RELEASE_STORE_PASSWORD	The 24-character password after RELEASE_STORE_PASSWORD= in Downloads/TEMP_secrets_info.txt
RELEASE_KEY_PASSWORD	The exact same 24-character password
RELEASE_KEYSTORE_BASE64	Open Downloads/TEMP_keystore_base64.txt in your file manager's text viewer → Select All → Copy → paste into the Secret box
Confirm all 4 secret names appear under Repository secrets.

Part D — Delete the temporary copies from Downloads (Termux)
Go back to Termux and paste this cleanup command (your real private backup stays safely inside ~/.openphoneuse-keys/):

Bash
rm -f "$HOME/storage/downloads/TEMP_secrets_info.txt" "$HOME/storage/downloads/TEMP_keystore_base64.txt" && echo "Temporary copies deleted!"
Reply "Done" once all 4 secrets are saved on GitHub and the temporary copies are deleted (and tell me if you also want to push edits via Termux git later or edit files in the GitHub browser—either works, and I will start Stage 1 immediately).

In part C, where I have to use a release keys tor base 64, the step that you have given me, I don't understand it. I'm using Shopify 6 with Hyper OS 2. So I don't know where to open this file manager text viewer and all. So help me out. I'm stuck over there. After that, we'll do step by step one thing at a time.

Skip the File Manager completely—there is a much easier way. Since openjdk-17 is already installed in Termux, we can open a tiny private page inside your tablet browser with one-tap Copy buttons (it stays strictly on your tablet at 127.0.0.1, nobody else can see it).

Step 1: Start the Copy Helper in Termux
Paste this whole block into Termux and press Enter (it also removes any temporary files from Downloads if you created them earlier):

Bash
rm -f "$HOME/storage/downloads/TEMP_secrets_info.txt" "$HOME/storage/downloads/TEMP_keystore_base64.txt"
cat << 'EOF' > "$HOME/.openphoneuse-keys/CopyHelper.java"
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public class CopyHelper {
    public static void main(String[] args) throws Exception {
        Path dir = Path.of(System.getProperty("user.home"), ".openphoneuse-keys");
        String b64 = Files.readString(dir.resolve("keystore_base64.txt")).trim();
        String info = Files.readString(dir.resolve("secrets_info.txt"));
        String pass = "";
        for (String line : info.split("\\R")) {
            if (line.startsWith("RELEASE_STORE_PASSWORD=")) {
                pass = line.substring("RELEASE_STORE_PASSWORD=".length()).trim();
            }
        }
        String html = "<!doctype html><html><head><meta name='viewport' content='width=device-width,initial-scale=1'>"
            + "<style>body{font-family:sans-serif;padding:24px;background:#111;color:#fff;max-width:520px;margin:auto}"
            + "button{width:100%;padding:18px;margin:10px 0;font-size:18px;border:none;border-radius:12px;background:#2ea043;color:#fff;font-weight:bold}"
            + "button.stop{background:#d73a49;margin-top:24px}"
            + "#msg{color:#7ee787;font-size:16px;min-height:24px}"
            + "textarea{position:fixed;left:-9999px;top:0}</style></head><body>"
            + "<h2>Copy Helper (Private)</h2><p id='msg'>Tap a button, then paste into GitHub:</p>"
            + "<button onclick=\"cp('alias','RELEASE_KEY_ALIAS')\">1. Copy RELEASE_KEY_ALIAS</button>"
            + "<button onclick=\"cp('pass','Password')\">2. Copy Password (for STORE &amp; KEY)</button>"
            + "<button onclick=\"cp('b64','RELEASE_KEYSTORE_BASE64')\">3. Copy RELEASE_KEYSTORE_BASE64</button>"
            + "<textarea id='alias'>openphoneuse</textarea>"
            + "<textarea id='pass'>" + pass + "</textarea>"
            + "<textarea id='b64'>" + b64 + "</textarea>"
            + "<button class='stop' onclick=\"fetch('/stop').then(()=>document.getElementById('msg').innerText='Stopped! Close this tab.')\">Done - Stop Helper</button>"
            + "<script>function cp(id,label){var el=document.getElementById(id);var v=el.value;"
            + "var ok=()=>document.getElementById('msg').innerText='Copied '+label+'! Now switch to GitHub and Paste.';"
            + "if(navigator.clipboard&&navigator.clipboard.writeText){navigator.clipboard.writeText(v).then(ok).catch(()=>fb(el,ok));}"
            + "else{fb(el,ok);}}"
            + "function fb(el,ok){el.focus();el.select();el.setSelectionRange(0,999999);document.execCommand('copy');ok();}</script>"
            + "</body></html>";
        byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 8765), 0);
        server.createContext("/", ex -> {
            ex.getResponseHeaders().add("Content-Type", "text/html; charset=utf-8");
            ex.sendResponseHeaders(200, bytes.length);
            try (var os = ex.getResponseBody()) { os.write(bytes); }
        });
        server.createContext("/stop", ex -> {
            byte[] ok = "OK".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, ok.length);
            try (var os = ex.getResponseBody()) { os.write(ok); }
            new Thread(() -> {
                try { Thread.sleep(200); } catch (Exception ignored) {}
                server.stop(0);
                System.exit(0);
            }).start();
        });
        server.start();
        System.out.println("READY! Open http://127.0.0.1:8765 in your browser.");
    }
}
EOF
java "$HOME/.openphoneuse-keys/CopyHelper.java"
Step 2: Copy & Paste into GitHub
Leave Termux open in the background and open a new tab in your tablet browser.

Type [http://127.0.0.1:8765](http://127.0.0.1:8765) in the address bar and open it. You will see 3 green buttons.

Switch between that tab and your GitHub Settings → Secrets and variables → Actions tab to add all 4 secrets:

Name: RELEASE_KEY_ALIAS → tap Button 1 → Paste → Add secret

Name: RELEASE_STORE_PASSWORD → tap Button 2 → Paste → Add secret

Name: RELEASE_KEY_PASSWORD → paste the same thing again → Add secret

Name: RELEASE_KEYSTORE_BASE64 → tap Button 3 → Paste → Add secret

Once all 4 secrets are listed on GitHub, tap the red Done - Stop Helper button and close that tab.

Reply "Done" when all 4 secrets are saved on GitHub (or tell me if anything didn't open), and we will move to the next single step: adding the Stage 1 GitHub Actions build file.

Done.

Stage 1: Tablet APK Build Workflow
Because app/build.gradle.kts already reads your 4 RELEASE_* signing variables automatically, we only need to add one file for Stage 1.   
aatmiksharma/openphoneuse

Complete File
Exact path: .github/workflows/tablet-build.yml

YAML

Tree

Code
name: Tablet APK Build

on:
  push:
    branches: [main]
  workflow_dispatch:
    inputs:
      run_tests:
        description: Run unit tests before building the APK
        type: boolean
        default: true

concurrency:
  group: tablet-apk-${{ github.ref }}
  cancel-in-progress: true

permissions:
  contents: read

jobs:
  build-apk:
    runs-on: ubuntu-latest
    timeout-minutes: 45
    steps:
      - name: Checkout repository
        uses: actions/checkout@3d3c42e5aac5ba805825da76410c181273ba90b1 # v7.0.1

      - name: Set up JDK 17
        uses: actions/setup-java@d1374f8ac74474200d16ef8ecee22c7ae7a51880 # v6.3.0
        with:
          distribution: temurin
          java-version: 17

      - name: Set up Gradle
        uses: gradle/actions/setup-gradle@e8fca55a592a1b6a1217db26eec54c8faaf5aceb # v6.5.0

      - name: Unpack signing keystore from Secrets
        env:
          KEYSTORE_BASE64: ${{ secrets.RELEASE_KEYSTORE_BASE64 }}
          STORE_PASS: ${{ secrets.RELEASE_STORE_PASSWORD }}
          KEY_ALIAS: ${{ secrets.RELEASE_KEY_ALIAS }}
          KEY_PASS: ${{ secrets.RELEASE_KEY_PASSWORD }}
        run: |
          for var in KEYSTORE_BASE64 STORE_PASS KEY_ALIAS KEY_PASS; do
            if [ -z "${!var}" ]; then
              echo "::error::Missing required GitHub secret for $var. Check Settings -> Secrets and variables -> Actions."
              exit 1
            fi
          done
          printf '%s' "$KEYSTORE_BASE64" | tr -d ' \r\n' | base64 --decode > "$RUNNER_TEMP/release.jks"
          echo "RELEASE_STORE_FILE=$RUNNER_TEMP/release.jks" >> "$GITHUB_ENV"

      - name: Build signed release APK
        env:
          RELEASE_STORE_PASSWORD: ${{ secrets.RELEASE_STORE_PASSWORD }}
          RELEASE_KEY_ALIAS: ${{ secrets.RELEASE_KEY_ALIAS }}
          RELEASE_KEY_PASSWORD: ${{ secrets.RELEASE_KEY_PASSWORD }}
          RUN_TESTS: ${{ inputs.run_tests }}
        run: |
          if [ "$RUN_TESTS" = "false" ]; then
            ./gradlew assembleRelease --console=plain
          else
            ./gradlew testDebugUnitTest assembleRelease --console=plain
          fi

      - name: Delete temporary keystore file
        if: always()
        run: rm -f "$RUNNER_TEMP/release.jks"

      - name: Verify APK signature
        run: |
          apk="app/build/outputs/apk/release/app-release.apk"
          test -f "$apk"
          tools="$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -n 1)"
          "$tools/apksigner" verify --print-certs "$apk" > "$RUNNER_TEMP/certs.txt" 2>&1
          cert="$(grep -m1 -oE 'certificate SHA-256 digest: [0-9a-f]{64}' "$RUNNER_TEMP/certs.txt" | grep -oE '[0-9a-f]{64}' || true)"
          test -n "$cert"
          mkdir -p "$RUNNER_TEMP/apk-out"
          cp "$apk" "$RUNNER_TEMP/apk-out/OpenPhoneUse-Tablet.apk"
          {
            echo "### Tablet APK Ready"
            echo "- **File:** \`OpenPhoneUse-Tablet.apk\`"
            echo "- **Signing cert SHA-256:** \`$cert\`"
            echo "- **Commit:** \`${GITHUB_SHA::7}\`"
          } >> "$GITHUB_STEP_SUMMARY"

      - name: Upload signed APK
        uses: actions/upload-artifact@cf430e030ddbb5b0abf93d22962f4752f3646cd9 # v7.0.2
        with:
          name: OpenPhoneUse-Tablet-APK
          path: ${{ runner.temp }}/apk-out/OpenPhoneUse-Tablet.apk
          retention-days: 14

      - name: Upload unit test report on failure
        if: failure()
        uses: actions/upload-artifact@cf430e030ddbb5b0abf93d22962f4752f3646cd9 # v7.0.2
        with:
          name: unit-test-report
          path: app/build/reports/tests/testDebugUnitTest/
          if-no-files-found: ignore
Step-by-Step in Your Tablet Browser
Add the file to GitHub:

Open your forked repo ([github.com/YOUR-USERNAME/openphoneuse](https://github.com/YOUR-USERNAME/openphoneuse)) in your tablet browser.

Tap Add file (or the + icon above the file list) → Create new file.

In the Name your file... field, type exactly:
.github/workflows/tablet-build.yml

Copy the entire YAML block above and paste it into the editor area.

Tap the green Commit changes... button → tap Commit changes (keep "Commit directly to the main branch" selected).

Watch the build & download your APK:

Tap the Actions tab at the top of your repo.

Tap the running workflow called Tablet APK Build (yellow spinning circle).

Wait about 4–7 minutes for the circle to turn green (you can refresh the page to check).

Tap on the finished run, scroll down to Artifacts, and tap OpenPhoneUse-Tablet-APK to download a .zip file.

Install on your Xiaomi Pad 6:

Open your downloaded .zip (in HyperOS Files or ZArchiver) and extract OpenPhoneUse-Tablet.apk.

Tap OpenPhoneUse-Tablet.apk to install it. (If you previously installed an official OpenPhoneUse APK from the original author, uninstall that one first because it uses the author's signature, not yours.)

How Signing & API Keys Stay Safe
Clean over-the-top updates: Every future build signs the APK with your exact same RELEASE_KEYSTORE_BASE64 certificate (you can even check the matching Signing cert SHA-256 printed in the workflow summary). Android treats every new APK as a valid upgrade, so your chats, settings, and accessibility setup stay intact when you install Stage 2, 3, 4, etc.

No API keys in Git: Your Gemini / OpenAI / Claude keys are never stored in GitHub or in any file we commit—you enter them only inside the app's Settings screen, where OpenPhoneUse encrypts them locally on your tablet.   
aatmiksharma/openphoneuse

Reply "Stage 1 installed" once the build turns green and installs on your tablet—or paste the red error text from the failed step if anything goes wrong—and we will begin Stage 2 (Baseline Speed Profiler).

Bro, so I have got the green tick, but I couldn't know I don't know where to tap and where to do. You are saying that tap on the artifact and whatever, but nothing is there.

There are two spots where GitHub hides it on a tablet browser—check both of these in order:

1. Make sure you opened Tablet APK Build (not CI)
When you commit to main, GitHub runs two workflows at the same time:

CI → gets a green tick, but has no APK (nothing under Artifacts).

Tablet APK Build → gets a green tick and has your APK.

Do this:

Tap the Actions tab at the top of your repo.

Look at the workflow list (if you see a sidebar on the left, tap Tablet APK Build; otherwise look at the small grey text right under the commit title and tap the row that says Tablet APK Build).

2. Stay on the Summary page (don't tap inside build-apk)
After tapping the Tablet APK Build run, do not tap the build-apk box.

If you already tapped inside the log screen, tap Summary in the top-left menu (next to the green check).

Scroll all the way down past the ### Tablet APK Ready box.

At the very bottom you will see a heading called Artifacts with OpenPhoneUse-Tablet-APK (around 15–30 MB).

Tap OpenPhoneUse-Tablet-APK — your browser will immediately download a .zip file.

3. Unzip & Install
Open ZArchiver (or your tablet's Files app) → Download folder.

Tap OpenPhoneUse-Tablet-APK.zip → Extract here.

Tap OpenPhoneUse-Tablet.apk → Install.

(Note: You must be signed in to your GitHub account in that browser—GitHub disables artifact downloads if you're logged out.)

Tell me once OpenPhoneUse-Tablet.apk is installed (or tell me what text you see on that Actions page if it's still not showing), and we'll jump straight into Stage 2.

Bro, but I can still not see that any button which can say tablet APK or something like that. Just that green tab, I'm in the section of all workflows in the action tab, but can't see that. There is one two workflows which is label put request and second is create tablet build.yml which have commit d026889 pushed by Aatmic Sharma and behind that main just I'm there.

You are in the right place — Create tablet-build.yml is the commit you just made, and you are still on the list page.

Do these 2 quick taps right now:

Tap directly on the words Create tablet-build.yml (the row with the green tick and d026889).

Once that page opens, look at the workflow name near the top (or scroll to the bottom):

Case A — It says Tablet APK Build (and shows a Tablet APK Ready box):
Scroll all the way to the very bottom of that page. You will see Artifacts → tap OpenPhoneUse-Tablet-APK to download the zip file.

Case B — It says CI (and there is NO Artifacts section at the bottom):
That means GitHub saved your file in the main folder instead of inside .github/workflows/, so only the default CI workflow ran.
To verify/fix that in 20 seconds:

Tap the Code tab at the top.

Tap the .github folder → tap workflows.

Check if tablet-build.yml is inside that folder. If it is not there, tap Add file → Create new file while you are already inside .github/workflows/, name it just tablet-build.yml, paste the YAML again, and tap Commit changes.

Tap Create tablet-build.yml first and tell me whether you see Case A (Tablet APK Build) or Case B (CI).

So yes, in the artifact section, it's now there and I've downloaded it. So my current app, the stock app open for news, should I have to delete it obviously?

Yes — uninstall the stock OpenPhoneUse app first, this one time only.

Both apps use the same package name (com.phoneuse), but the stock build is signed with the original author's key while your new OpenPhoneUse-Tablet.apk is signed with your personal key, so Android will block installing one over the other.   
aatmiksharma/openphoneuse

Before uninstalling (optional): If you have chats or routines you want to keep in the stock app, back them up under Settings → Export first.

This is a one-time reset: Every future APK we build in Stages 2–7 will be signed with your exact same key, so all future updates will install right on top without losing your chats, API keys, or settings.

Next steps on your tablet
Uninstall the stock OpenPhoneUse app.

Open ZArchiver (or Files) → Download → unzip OpenPhoneUse-Tablet-APK.zip → tap OpenPhoneUse-Tablet.apk → Install.

Open your newly installed OpenPhoneUse, add your API key in Settings, and re-enable Accessibility for it.

Reply "Stage 1 installed" once it opens cleanly, and I will give you the complete files for Stage 2 (Baseline Speed Profiler) so we can measure your exact before-numbers.

Okay, it's downloaded and I'm not saved the past conversation because it was not important.

Stage 1 is live. From now on, every new APK installs directly on top of your existing app without uninstalling or losing your settings.

Stage 2: In-App Baseline Speed Profiler (Before Numbers)
Right now, OpenPhoneUse only prints per-step timings (modelMs, settleMs, readMs, shotMs, screenChars) to Android logcat, which requires a PC to read. In this stage, we add an in-app Step Latency Profiler inside Settings → Advanced that automatically records every device-control step, computes averages/medians/p95, lets you lock in a Baseline (Before) snapshot, and gives you a 1-tap Copy report button.   
aatmiksharma/openphoneuse

There are 4 small complete files (1 new file, 3 replacements).

File 1 of 4 (NEW FILE)
Exact path: app/src/main/java/com/phoneuse/agent/StepProfiler.kt

Kotlin
package com.phoneuse.agent

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Persists per-step agent timings locally so Before/After speed numbers can be inspected
 * directly on the tablet without adb/logcat.
 */
object StepProfiler {
    private const val MAX_ENTRIES = 200
    private const val CURRENT_FILE = "steps.tsv"
    private const val BASELINE_FILE = "baseline.tsv"

    data class Entry(
        val timestampMs: Long,
        val step: Int,
        val modelMs: Long,
        val firstByteMs: Long?,
        val firstOutputMs: Long?,
        val inputTokens: Int?,
        val inputChars: Int,
        val toolMs: Long,
        val settleMs: Long,
        val readMs: Long,
        val shotMs: Long,
        val screenChars: Int,
        val restarts: Int,
        val settle: String?,
        val tools: String,
    ) {
        val totalMs: Long get() = modelMs + toolMs
        val isDeviceStep: Boolean get() = tools.isNotEmpty()
    }

    data class Stats(
        val count: Int,
        val deviceSteps: Int,
        val avgTotalMs: Long,
        val p50TotalMs: Long,
        val p95TotalMs: Long,
        val avgModelMs: Long,
        val avgTtfbMs: Long?,
        val avgToolMs: Long,
        val avgSettleMs: Long,
        val avgReadMs: Long,
        val avgShotMs: Long,
        val avgScreenChars: Int,
        val totalRestarts: Int,
        val settleBreakdown: Map<String, Int>,
    )

    private val lock = Any()
    private val current = ArrayList<Entry>()
    private val baseline = ArrayList<Entry>()
    private var storageDir: File? = null

    @Volatile
    private var attached: Boolean = false

    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version.asStateFlow()

    fun isAttached(): Boolean = attached

    fun init(dir: File) {
        synchronized(lock) {
            storageDir = dir
            runCatching { dir.mkdirs() }
            current.clear()
            baseline.clear()
            current.addAll(load(File(dir, CURRENT_FILE)).takeLast(MAX_ENTRIES))
            baseline.addAll(load(File(dir, BASELINE_FILE)).takeLast(MAX_ENTRIES))
            attached = true
            _version.value += 1
        }
    }

    fun recordIfAttached(timings: StepTimings) {
        if (!attached) return
        val entry = Entry(
            timestampMs = System.currentTimeMillis(),
            step = timings.step,
            modelMs = timings.modelMs,
            firstByteMs = timings.firstByteMs,
            firstOutputMs = timings.firstOutputMs,
            inputTokens = timings.inputTokens,
            inputChars = timings.inputChars,
            toolMs = timings.toolMs,
            settleMs = timings.settleMs,
            readMs = timings.readMs,
            shotMs = timings.shotMs,
            screenChars = timings.screenChars,
            restarts = timings.restarts,
            settle = timings.settle?.let(::clean),
            tools = timings.tools.joinToString("+").let(::clean),
        )
        synchronized(lock) {
            current.add(entry)
            if (current.size > MAX_ENTRIES) {
                current.subList(0, current.size - MAX_ENTRIES).clear()
            }
            storageDir?.let { save(File(it, CURRENT_FILE), current) }
            _version.value += 1
        }
    }

    fun saveBaseline(): Int = synchronized(lock) {
        baseline.clear()
        baseline.addAll(current)
        storageDir?.let { save(File(it, BASELINE_FILE), baseline) }
        _version.value += 1
        baseline.size
    }

    fun clearCurrent() = synchronized(lock) {
        current.clear()
        storageDir?.let { runCatching { File(it, CURRENT_FILE).delete() } }
        _version.value += 1
    }

    fun clearBaseline() = synchronized(lock) {
        baseline.clear()
        storageDir?.let { runCatching { File(it, BASELINE_FILE).delete() } }
        _version.value += 1
    }

    fun badgeText(): String = synchronized(lock) {
        val base = if (baseline.isNotEmpty()) " · base ${baseline.size}" else ""
        if (current.isEmpty()) "0 steps$base" else "${current.size} steps$base"
    }

    fun reportText(): String = synchronized(lock) {
        val sb = StringBuilder()
        sb.appendLine("=== OpenPhoneUse Step Latency Profiler ===")
        val curStats = computeStats(current)
        val baseStats = computeStats(baseline)

        if (curStats == null && baseStats == null) {
            sb.appendLine("No steps recorded yet.")
            sb.appendLine("Run 3-5 phone-control tasks, then come back here.")
            return sb.toString().trimEnd()
        }

        if (curStats != null) {
            sb.appendLine()
            sb.appendLine("[Current Run Samples]")
            appendStats(sb, curStats)
        } else {
            sb.appendLine()
            sb.appendLine("[Current Run Samples] (empty)")
        }

        if (baseStats != null) {
            sb.appendLine()
            sb.appendLine("[Saved Baseline (Before)]")
            appendStats(sb, baseStats)
        }

        if (baseStats != null && curStats != null) {
            sb.appendLine()
            sb.appendLine("[Before vs After Comparison]")
            appendDelta(sb, "Avg total/step", baseStats.avgTotalMs, curStats.avgTotalMs, "ms")
            appendDelta(sb, "Median (p50)", baseStats.p50TotalMs, curStats.p50TotalMs, "ms")
            appendDelta(sb, "Avg model", baseStats.avgModelMs, curStats.avgModelMs, "ms")
            appendDelta(sb, "Avg tool", baseStats.avgToolMs, curStats.avgToolMs, "ms")
            appendDelta(sb, "Avg settle", baseStats.avgSettleMs, curStats.avgSettleMs, "ms")
            appendDelta(sb, "Avg read", baseStats.avgReadMs, curStats.avgReadMs, "ms")
            appendDelta(sb, "Avg shot", baseStats.avgShotMs, curStats.avgShotMs, "ms")
            appendDelta(sb, "Avg screen", baseStats.avgScreenChars.toLong(), curStats.avgScreenChars.toLong(), "ch")
        }

        if (current.isNotEmpty()) {
            val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)
            sb.appendLine()
            sb.appendLine("[Recent Steps (last ${minOf(15, current.size)})]")
            current.takeLast(15).forEach { e ->
                val ts = fmt.format(Date(e.timestampMs))
                val toolLabel = e.tools.ifEmpty { "answer" }
                val settleLabel = e.settle?.let { "($it)" } ?: ""
                sb.append("$ts #${e.step} tot=${e.totalMs}ms ")
                sb.append("mod=${e.modelMs}ms ")
                e.firstByteMs?.let { sb.append("ttfb=${it}ms ") }
                if (e.isDeviceStep) {
                    sb.append("| $toolLabel ${e.toolMs}ms ")
                    sb.append("settle=${e.settleMs}ms$settleLabel ")
                    sb.append("read=${e.readMs}ms ")
                    if (e.shotMs > 0) sb.append("shot=${e.shotMs}ms ")
                    sb.append("scr=${e.screenChars}ch")
                }
                sb.appendLine()
            }
        }
        sb.toString().trimEnd()
    }

    private fun computeStats(list: List<Entry>): Stats? {
        if (list.isEmpty()) return null
        val device = list.filter { it.isDeviceStep }
        val pool = if (device.isNotEmpty()) device else list
        val totals = pool.map { it.totalMs }.sorted()
        val ttfbs = pool.mapNotNull { it.firstByteMs }
        val settleCounts = LinkedHashMap<String, Int>()
        for (e in pool) {
            val key = e.settle ?: "none"
            settleCounts[key] = (settleCounts[key] ?: 0) + 1
        }
        return Stats(
            count = list.size,
            deviceSteps = device.size,
            avgTotalMs = pool.map { it.totalMs }.average().roundToLong(),
            p50TotalMs = percentile(totals, 0.50),
            p95TotalMs = percentile(totals, 0.95),
            avgModelMs = pool.map { it.modelMs }.average().roundToLong(),
            avgTtfbMs = ttfbs.takeIf { it.isNotEmpty() }?.average()?.roundToLong(),
            avgToolMs = pool.map { it.toolMs }.average().roundToLong(),
            avgSettleMs = pool.map { it.settleMs }.average().roundToLong(),
            avgReadMs = pool.map { it.readMs }.average().roundToLong(),
            avgShotMs = pool.map { it.shotMs }.average().roundToLong(),
            avgScreenChars = pool.map { it.screenChars }.average().roundToInt(),
            totalRestarts = pool.sumOf { it.restarts },
            settleBreakdown = settleCounts,
        )
    }

    private fun appendStats(sb: StringBuilder, s: Stats) {
        sb.appendLine("Steps: ${s.count} total (${s.deviceSteps} device steps)")
        sb.appendLine("Total/step: avg=${s.avgTotalMs}ms | p50=${s.p50TotalMs}ms | p95=${s.p95TotalMs}ms")
        val ttfbPart = s.avgTtfbMs?.let { " | ttfb=${it}ms" } ?: ""
        sb.appendLine("Model: avg=${s.avgModelMs}ms$ttfbPart")
        sb.appendLine("Device: tool=${s.avgToolMs}ms | settle=${s.avgSettleMs}ms | read=${s.avgReadMs}ms | shot=${s.avgShotMs}ms")
        sb.appendLine("Screen payload: avg=${s.avgScreenChars} chars | restarts=${s.totalRestarts}")
        val breakdown = s.settleBreakdown.entries.joinToString(", ") { "${it.key}=${it.value}" }
        sb.appendLine("Settle endings: $breakdown")
    }

    private fun appendDelta(sb: StringBuilder, label: String, before: Long, after: Long, unit: String) {
        val diff = after - before
        val sign = if (diff > 0) "+" else ""
        val pct = if (before > 0) (((after - before).toDouble() / before.toDouble()) * 100.0).roundToInt() else 0
        val pctSign = if (pct > 0) "+" else ""
        sb.appendLine("$label: $before$unit -> $after$unit ($sign$diff$unit, $pctSign$pct%)")
    }

    private fun percentile(sorted: List<Long>, p: Double): Long {
        if (sorted.isEmpty()) return 0L
        val idx = ((sorted.size - 1) * p).roundToInt().coerceIn(0, sorted.lastIndex)
        return sorted[idx]
    }

    private fun clean(raw: String): String =
        raw.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim()

    private fun save(file: File, items: List<Entry>) {
        runCatching {
            file.bufferedWriter().use { out ->
                for (e in items) {
                    out.append(e.timestampMs.toString()).append('\t')
                    out.append(e.step.toString()).append('\t')
                    out.append(e.modelMs.toString()).append('\t')
                    out.append(e.firstByteMs?.toString() ?: "").append('\t')
                    out.append(e.firstOutputMs?.toString() ?: "").append('\t')
                    out.append(e.inputTokens?.toString() ?: "").append('\t')
                    out.append(e.inputChars.toString()).append('\t')
                    out.append(e.toolMs.toString()).append('\t')
                    out.append(e.settleMs.toString()).append('\t')
                    out.append(e.readMs.toString()).append('\t')
                    out.append(e.shotMs.toString()).append('\t')
                    out.append(e.screenChars.toString()).append('\t')
                    out.append(e.restarts.toString()).append('\t')
                    out.append(e.settle ?: "").append('\t')
                    out.append(e.tools).append('\n')
                }
            }
        }
    }

    private fun load(file: File): List<Entry> {
        if (!file.isFile) return emptyList()
        val out = ArrayList<Entry>()
        runCatching {
            file.forEachLine { line ->
                val parts = line.split('\t')
                if (parts.size >= 15) {
                    val ts = parts[0].toLongOrNull() ?: return@forEachLine
                    val step = parts[1].toIntOrNull() ?: return@forEachLine
                    val modelMs = parts[2].toLongOrNull() ?: return@forEachLine
                    out.add(
                        Entry(
                            timestampMs = ts,
                            step = step,
                            modelMs = modelMs,
                            firstByteMs = parts[3].toLongOrNull(),
                            firstOutputMs = parts[4].toLongOrNull(),
                            inputTokens = parts[5].toIntOrNull(),
                            inputChars = parts[6].toIntOrNull() ?: 0,
                            toolMs = parts[7].toLongOrNull() ?: 0L,
                            settleMs = parts[8].toLongOrNull() ?: 0L,
                            readMs = parts[9].toLongOrNull() ?: 0L,
                            shotMs = parts[10].toLongOrNull() ?: 0L,
                            screenChars = parts[11].toIntOrNull() ?: 0,
                            restarts = parts[12].toIntOrNull() ?: 0,
                            settle = parts[13].ifEmpty { null },
                            tools = parts[14],
                        ),
                    )
                }
            }
        }
        return out
    }
}
File 2 of 4 (REPLACE EXISTING FILE)
Exact path: app/src/main/java/com/phoneuse/agent/StepTimings.kt

Kotlin
package com.phoneuse.agent

/**
 * Where one agent step's time went, logged to logcat ("PhoneUse") to find what makes screen control slow.
 * Model: [firstByteMs] (response headers), [firstOutputMs] (first output item or text) and [modelMs] (whole
 * call, retries included). Tools: [toolMs] for the step's tool calls, of which [settleMs] was spent waiting for
 * the UI to settle ([settle] says how the last wait ended) and [readMs] reading and compressing the screen.
 * [screenChars] is the size of the last screen text sent; [inputChars] the text size of the model input.
 */
data class StepTimings(
    val step: Int,
    val modelMs: Long,
    val firstByteMs: Long? = null,
    val firstOutputMs: Long? = null,
    val inputTokens: Int? = null,
    val inputChars: Int = 0,
    val tools: List<String> = emptyList(),
    val toolMs: Long = 0,
    val settleMs: Long = 0,
    val settle: String? = null,
    val readMs: Long = 0,
    /** Capturing and marking the step's screenshots (see [ToolExecutor]'s vision-first reads). */
    val shotMs: Long = 0,
    val screenChars: Int = 0,
    /** Model calls cancelled and sent again because the screen changed meanwhile (see [Speculation]). */
    val restarts: Int = 0,
    val transport: String? = null,
    val launchOverlapMs: Long? = null,
    val launchFrame: Boolean = false,
) {
    /** One line, e.g. `step=3 model=2140ms ttfb=310ms out=1650ms in=8123tok/23000ch | tap 820ms settle=410ms(quiet) read=95ms screen=3412ch`. */
    fun format(): String {
        StepProfiler.recordIfAttached(this)
        return buildString {
            append("step=").append(step).append(" model=").append(modelMs).append("ms")
            firstByteMs?.let { append(" ttfb=").append(it).append("ms") }
            firstOutputMs?.let { append(" out=").append(it).append("ms") }
            transport?.let { append(" transport=").append(it) }
            launchOverlapMs?.let { append(" launch_overlap=").append(it).append("ms") }
            if (launchFrame) append(" launch_frame=verified")
            if (restarts > 0) append(" restarts=").append(restarts)
            append(" in=")
            inputTokens?.let { append(it).append("tok/") }
            append(inputChars).append("ch")
            if (tools.isNotEmpty()) {
                append(" | ").append(tools.joinToString("+")).append(' ').append(toolMs).append("ms")
                append(" settle=").append(settleMs).append("ms")
                settle?.let { append('(').append(it).append(')') }
                append(" read=").append(readMs).append("ms")
                if (shotMs > 0) append(" shot=").append(shotMs).append("ms")
                append(" screen=").append(screenChars).append("ch")
            }
        }
    }
}

/** Accumulates the settle and screen-read time of tool calls; [ToolExecutor] adds to it, the loop resets it. */
class ToolClock {
    var settleMs = 0L
        private set
    var readMs = 0L
        private set
    var settle: String? = null
        private set
    var screenChars = 0
        private set
    var shotMs = 0L
        private set

    internal var launchFrame = false

    fun reset() {
        launchFrame = false
        settleMs = 0
        readMs = 0
        shotMs = 0
        settle = null
        screenChars = 0
    }

    internal fun settled(ms: Long, how: String?) {
        settleMs += ms
        if (how != null) settle = how
    }

    internal fun shot(ms: Long) {
        shotMs += ms
    }

    internal fun read(ms: Long, chars: Int) {
        readMs += ms
        screenChars = chars
    }
}
File 3 of 4 (REPLACE EXISTING FILE)
Exact path: app/src/main/java/com/phoneuse/PhoneUseApp.kt

Kotlin
package com.phoneuse

import android.app.Application
import com.phoneuse.agent.StepProfiler
import com.phoneuse.app.AppGraph
import com.phoneuse.i18n.Lang
import org.osmdroid.config.Configuration
import java.io.File

class PhoneUseApp : Application() {
    override fun onCreate() {
        super.onCreate()
        StepProfiler.init(File(filesDir, "step_profiler"))
        updateLanguage(resources.configuration)
        // OSM tile policy: identify the app; keep tiles in the cache dir (no storage permission needed).
        Configuration.getInstance().apply {
            userAgentValue = "PhoneUse/${BuildConfig.VERSION_NAME}"
            osmdroidBasePath = File(cacheDir, "osmdroid")
            osmdroidTileCache = File(cacheDir, "osmdroid/tiles")
        }
        AppGraph.init(this)
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        updateLanguage(newConfig)
    }

    /** A per-app language (Android 13+) wins: a configuration change can carry the system's languages instead. */
    private fun updateLanguage(config: android.content.res.Configuration) {
        val perApp = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            getSystemService(android.app.LocaleManager::class.java).applicationLocales
        } else {
            android.os.LocaleList.getEmptyLocaleList()
        }
        Lang.update(if (perApp.isEmpty) config.locales else perApp)
        com.phoneuse.i18n.Region.update(android.content.res.Resources.getSystem().configuration.locales)
    }
}
File 4 of 4 (REPLACE EXISTING FILE)
Exact path: app/src/main/java/com/phoneuse/ui/settings/GeneralPages.kt

Kotlin
package com.phoneuse.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phoneuse.BuildConfig
import com.phoneuse.agent.AnswerLength
import com.phoneuse.agent.Personalization
import com.phoneuse.agent.StepProfiler
import com.phoneuse.app.ControlSpeed
import com.phoneuse.app.FontSize
import com.phoneuse.app.QuietHours
import com.phoneuse.app.SettingsStore
import com.phoneuse.app.ThemeMode
import com.phoneuse.i18n.tr
import com.phoneuse.ui.chat.DeleteDialog
import com.phoneuse.ui.theme.BodyText
import com.phoneuse.ui.theme.ButtonKind
import com.phoneuse.ui.theme.MonoStyle
import com.phoneuse.ui.theme.PuButton
import com.phoneuse.ui.theme.PuDialog
import com.phoneuse.ui.theme.PuIcons
import com.phoneuse.ui.theme.PuMono
import com.phoneuse.ui.theme.Segmented
import com.phoneuse.ui.theme.pu
import kotlinx.coroutines.delay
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
        note = tr("During this time, OpenPhoneUse notifications arrive without sound or vibration.", "이 시간에는 OpenPhoneUse 알림이 소리와 진동 없이 와요."),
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
    SettingsPage(tr("Advanced", "고급"), onBack, modifier) {
        Group(Modifier.padding(top = 6.dp)) {
            SwitchRow(PuIcons.Gear, tr("Show diagnostic controls", "진단 도구 표시"),
                tr("Record masked tool details for new steps and preview one run before saving.", "새 단계의 도구 정보를 가려서 기록하고 한 작업씩 미리 보고 저장해요."), diagnosticControls, first = true, anchor = "advanced.diagnostics") {
                com.phoneuse.chat.setDiagnostics(context, it)
                diagnosticControls = it
            }
            NavRow(
                PuIcons.Chart,
                tr("Step latency profiler", "단계 지연 프로파일러"),
                profilerBadge,
                onClick = { profilerOpen = true },
                sub = tr("Measure ms/step, settle, read & screen size (Before/After)", "단계별 시간, 대기, 화면 읽기 크기를 측정해요"),
                mono = true,
            )
            NavRow(PuIcons.Gear, tr("App info in Android settings", "Android 앱 정보"), null, onClick = { Permissions.openAppDetails(context) },
                sub = tr("Storage, battery use, force stop", "저장공간, 배터리 사용량, 강제 종료"))
        }
        Section(tr("Experimental features", "실험 기능"))
        Group {
            SwitchRow(PuIcons.Mic, tr("Gemini Live (experimental)", "Gemini Live (실험)"),
                tr("Experimental: may change or stop working. Adds it to the chat's ⋯ menu.", "실험 기능이라 바뀌거나 잘 안 될 수 있어요. 대화 화면 ⋯ 메뉴에 나와요."),
                geminiLive, first = true, anchor = "advanced.geminiLive") { v -> scope.launch { settings.setGeminiLive(v) } }
        }
    }
    if (profilerOpen) StepProfilerDialog(profilerVersion) { profilerOpen = false }
}

@Composable
private fun StepProfilerDialog(version: Int, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val report = remember(version) { StepProfiler.reportText() }
    PuDialog(
        title = tr("Step Latency Profiler", "단계 지연 프로파일러"),
        onDismiss = onDismiss,
        confirm = tr("Copy report", "리포트 복사"),
        onConfirm = {
            val cm = context.getSystemService(ClipboardManager::class.java)
            cm?.setPrimaryClip(ClipData.newPlainText("OpenPhoneUse Latency Report", report))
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
        Text("OpenPhoneUse", Modifier.fillMaxWidth().padding(top = 16.dp), fontSize = 20.sp, color = pu.text, textAlign = TextAlign.Center)
        Text(tr("An open-source AI that uses your phone for you", "폰을 대신 써 주는 오픈소스 AI"), Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 10.dp), fontSize = 13.sp, color = pu.textSub, textAlign = TextAlign.Center)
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
    
    
    
