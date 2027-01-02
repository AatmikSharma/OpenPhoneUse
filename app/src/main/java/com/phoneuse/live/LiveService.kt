package com.phoneuse.live

import android.Manifest
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.PowerManager
import android.widget.Toast
import com.phoneuse.R
import com.phoneuse.agent.AdaptiveBrain
import com.phoneuse.agent.EmotionEngine
import com.phoneuse.agent.HopeMemoryStore
import android.os.SystemClock
import java.util.concurrent.atomic.AtomicLong
import com.phoneuse.agent.OwnerProfile
import com.phoneuse.agent.ScreenDiffCache
import com.phoneuse.agent.StepProfiler
import com.phoneuse.app.AppGraph
import com.phoneuse.app.AuthMode
import com.phoneuse.chat.MessageRole
import com.phoneuse.i18n.tr
import com.phoneuse.phone.AndroidPhone
import com.phoneuse.service.ForegroundStart
import com.phoneuse.service.PhoneUseAccessibilityService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Full-duplex HOPE Live service with unified cross-session memory & seamless session resumption. */
class LiveService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    @Volatile private var activePanel: LivePanel? = null

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        /*HOPE_V24_LIVE_RUNTIME*/ com.phoneuse.agent.HopePersonalityEngine.activateRuntimeMode()

        /*HOPE_V23_LIVE_TURBO*/ com.phoneuse.agent.HopeTurboEngine.applyRuntimeBoost()

        /*HOPE_V22_GUARD*/
        val _hopeAction = intent?.action
        if (_hopeAction != STOP && _hopeAction != HIDE_ORB && _hopeAction != SHOW_ORB) {
            if (intent?.hasExtra(HopeLiveBridge.EXTRA_IN_APP_ONLY) == true) {
                HopeLiveBridge.setInAppOnly(intent.getBooleanExtra(HopeLiveBridge.EXTRA_IN_APP_ONLY, true))
            }
            if (!HopeLiveBridge.hasRecordAudioPermission(this)) {
                HopeLiveBridge.reportError("Grant microphone permission to start HOPE Live.")
                stopSelf()
                return START_NOT_STICKY
            }
        }

        when (intent?.action) {
            STOP -> {
                job?.cancel()
                stopSelf()
                return START_NOT_STICKY
            }
            SHOW_ORB -> {
                activePanel?.let { p ->
                    p.dockHidden.value = false
                    p.dockExpanded.value = false
                }
                return START_STICKY
            }
            HIDE_ORB -> {
                activePanel?.let { p ->
                    p.dockExpanded.value = false
                    p.dockHidden.value = true
                }
                return START_STICKY
            }
        }
        val mic = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val foreground = ForegroundStart.start(this, NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE, allowed = mic)
        if (job != null) return START_STICKY
        if (!foreground) {
            toast(if (mic) tr("HOPE Live couldn't start", "HOPE Live를 시작하지 못했어요") else tr("Allow microphone access for Live", "Live에 마이크 권한이 필요해요"))
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        val control = intent?.getBooleanExtra(CONTROL, true) ?: true
        val handsFree = control && (intent?.getBooleanExtra(HANDS_FREE, true) ?: true)
        val shareScreen = intent?.getBooleanExtra(SHARE_SCREEN, false) == true
        val panel = LivePanel(control = control, handsFree = handsFree, initialScreenShare = shareScreen)
        activePanel = panel
        /*HOPE_V22_BRIDGE_SYNC*/
        HopeLiveBridge.markStarting(HopeLiveBridge.inAppOnly.value)
        if (HopeLiveBridge.inAppOnly.value) {
            runCatching { panel.dockHidden.value = true }.getOrNull()
        }
        HopeLiveBridge.bindMicToggle { enabled -> runCatching { panel.mic.value = enabled }.getOrNull() }
        scope.launch { panel.level.collect { v -> HopeLiveBridge.updateTelemetry(level = (v as? Number)?.toFloat() ?: 0f) } }
        scope.launch { panel.status.collect { v -> HopeLiveBridge.updateTelemetry(statusText = v?.toString().orEmpty()) } }
        scope.launch { panel.speaking.collect { v -> if (v is Boolean) HopeLiveBridge.updateTelemetry(isSpeaking = v) } }
        scope.launch { panel.mic.collect { v -> if (v is Boolean) HopeLiveBridge.updateTelemetry(isMicOn = v) } }

        val live = scope.launch(start = CoroutineStart.LAZY) {
            try {
                session(panel)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                toast(
                    tr(
                        "HOPE Live ended. Check your Gemini key, model access, network and mic.",
                        "HOPE Live가 종료됐어요. Gemini 키, 모델 사용 권한, 네트워크와 마이크를 확인해 주세요.",
                    ),
                )
            } finally {
                activePanel = null
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        if (!AppGraph.runner.claimLive(live)) {
            live.cancel()
            toast(tr("Already running", "이미 실행 중이에요"))
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        } else {
            job = live
            live.start()
        }
        return START_STICKY
    }

    private suspend fun loadCrossSessionContext(): Pair<String, List<String>> = withContext(Dispatchers.IO) {
        val dbMemories = runCatching {
            AppGraph.memories.references().first().map { it.text }.filter { it.isNotBlank() }
        }.getOrDefault(emptyList())

        val recentChatTurns = runCatching {
            val convs = AppGraph.chats.conversations().first().take(3)
            val lines = ArrayList<String>()
            for (conv in convs) {
                val msgs = AppGraph.chats.messages(conv.id).first().takeLast(4)
                for (m in msgs) {
                    val who = if (m.role == MessageRole.USER) "BOSS" else "HOPE"
                    val body = m.text.replace(Regex("\\s+"), " ").trim().take(180)
                    if (body.isNotBlank()) lines.add("[CHAT/$who] $body")
                }
            }
            lines.takeLast(10)
        }.getOrDefault(emptyList())

        HopeMemoryStore.buildUnifiedContext(dbMemories, recentChatTurns) to dbMemories
    }

    private suspend fun session(panel: LivePanel) = coroutineScope {
        val access = checkNotNull(PhoneUseAccessibilityService.instance)
        val overlay = checkNotNull(access.overlay)
        val power = getSystemService(PowerManager::class.java)
        val keyguard = getSystemService(KeyguardManager::class.java)
        fun available() = power.isInteractive && !keyguard.isKeyguardLocked &&
            access === PhoneUseAccessibilityService.instance && overlay === access.overlay && !overlay.isClosed
        check(available() && access.isConnectionLive())
        overlay.showLive(panel) { job?.cancel() }
        try {
            val settings = AppGraph.settings
            val key = settings.providerKey(AuthMode.GEMINI).first()
            check(key.isNotBlank())

            // Pre-warm installed apps cache in parallel for 0ms first open_app latency
            launch(Dispatchers.IO) { runCatching { access.controller.installedApps() } }

            launch {
                while (available()) delay(250)
                job?.cancel()
            }
            launch {
                settings.providerKey(AuthMode.GEMINI).first { it != key }
                job?.cancel()
            }

            val (initialMemoryContext, cachedDbMemories) = loadCrossSessionContext()
            val phoneAccess = runCatching { AndroidPhone.access(applicationContext, AppGraph.http) }.getOrNull()
            val forceFrame = Channel<Unit>(Channel.CONFLATED)
            val screen = LiveScreen(
                device = access.controller,
                panel = panel,
                unlocked = ::available,
                covered = { withContext(Dispatchers.Main.immediate) { overlay.isInDock(it.x, it.y) } },
                appContext = applicationContext,
                phone = phoneAccess,
                onFrameDirty = { forceFrame.trySend(Unit) },
                extraMemoriesProvider = { cachedDbMemories },
            )
            val audio = LiveAudio(applicationContext)
            launch {
                while (isActive) {
                    panel.level.value = audio.inputLevel
                    panel.speaking.value = audio.isSpeaking
                    panel.audioRoute.value = audio.activeRouteLabel
                    delay(33)
                }
            }
            withContext(Dispatchers.Default) {
                audio.withVoiceMode {
                    ScreenDiffCache.resetSession()
                    var resumeHandle: String? = null
                    var attempt = 0
                    val turnRequestedAtMs = AtomicLong(0L)
                    while (isActive && available()) {
                        val isResuming = resumeHandle != null
                        val freshMemory = if (attempt == 0) initialMemoryContext else loadCrossSessionContext().first
                        try {
                            connectLive(
                                http = AppGraph.http,
                                key = key,
                                control = panel.control,
                                handsFree = panel.handsFree,
                                memoryContext = freshMemory,
                                resumptionHandle = resumeHandle,
                                onResumptionHandle = { h -> resumeHandle = h },
                                onTranscript = { role, text ->
                                    HopeMemoryStore.recordTurn("LIVE", role, text)
                                    if (role == "BOSS") {
                                        val lowerCmd = text.lowercase()
                                        if (lowerCmd.contains("hide orb") || lowerCmd.contains("hide dock") || lowerCmd.contains("orb hatao") || lowerCmd.contains("dock hatao")) {
                                            panel.dockExpanded.value = false
                                            panel.dockHidden.value = true
                                        } else if (lowerCmd.contains("show orb") || lowerCmd.contains("show dock") || lowerCmd.contains("orb dikhao") || lowerCmd.contains("dock dikhao")) {
                                            panel.dockHidden.value = false
                                        }
                                        AdaptiveBrain.recordCommand(text)
                                        EmotionEngine.processBossMessage(text)?.let { cue ->
                                            panel.instructions.trySend(cue)
                                        }
                                    }
                                },
                                onTurnComplete = { sendFn ->
                                    screen.consumeContinuationNudge()?.let { nudge ->
                                        runCatching { sendFn(LiveProtocol.text(nudge)) }
                                    }
                                },
                                peer = object : LivePeer {
                                    override suspend fun stream(send: (String) -> Unit) = coroutineScope {
                                        if (!isResuming) {
                                            turnRequestedAtMs.set(SystemClock.elapsedRealtime())
                                            send(LiveProtocol.text(OwnerProfile.liveGreetingPrompt()))
                                        }
                                        launch {
                                            panel.mic.collectLatest { enabled ->
                                                if (enabled) {
                                                    audio.record(
                                                        onBargeIn = {
                                                            panel.pointer.value = null
                                                            screen.resetGoalState()
                                                        },
                                                        send = { send(LiveProtocol.media(it, false)) },
                                                    )
                                                } else {
                                                    send(LiveProtocol.AUDIO_END)
                                                }
                                            }
                                        }
                                        launch {
                                            for (text in panel.instructions) {
                                                if (!text.startsWith("[Emotion Shift:")) {
                                                    AdaptiveBrain.recordCommand(text)
                                                    HopeMemoryStore.recordTurn("LIVE", "BOSS", text)
                                                    val shift = EmotionEngine.processBossMessage(text)
                                                    screen.resetGoalState()
                                                    if (shift != null) send(LiveProtocol.text(shift))
                                                }
                                                turnRequestedAtMs.set(SystemClock.elapsedRealtime())
                                                send(LiveProtocol.text(text))
                                            }
                                        }
                                        launch { audio.playback() }
                                        while (isActive) {
                                            val forced = forceFrame.tryReceive().isSuccess
                                            screen.frame(onlyIfChanged = !forced, keepaliveMs = 6000L) { send(LiveProtocol.media(it, true)) }
                                            val rev = access.controller.screenRevision()
                                            val wakeJob = launch { access.controller.awaitScreenChange(rev, 280L) }
                                            withTimeoutOrNull(280L) {
                                                if (forceFrame.tryReceive().isFailure) {
                                                    wakeJob.join()
                                                }
                                            }
                                            wakeJob.cancel()
                                        }
                                    }
                                    override fun play(pcm: ByteArray) {
                                        val reqAt = turnRequestedAtMs.getAndSet(0L)
                                        if (reqAt > 0L) {
                                            val latencyMs = (SystemClock.elapsedRealtime() - reqAt).coerceAtLeast(1L)
                                            StepProfiler.recordFirstSpokenResponse("LIVE", latencyMs)
                                        }
                                        audio.enqueue(pcm)
                                    }
                                    override fun interrupt() {
                                        audio.interrupt()
                                        panel.pointer.value = null
                                        screen.resetGoalState()
                                    }
                                    override suspend fun perform(call: LiveCall) = screen.perform(call)
                                },
                            )
                            break
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            // Seamless session resumption recovery on ~10min timeout or brief drop
                            if (resumeHandle != null && attempt < 3 && available()) {
                                attempt++
                                panel.status.value = tr("HOPE LIVE · RECONNECTING", "HOPE LIVE · 재연결 중")
                                delay(400)
                                continue
                            }
                            throw e
                        }
                    }
                }
            }
        } finally {
            overlay.hide()
        }
    }

    private fun notification(): Notification {
        val channel = "gemini_live"
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(channel, "HOPE Live", NotificationManager.IMPORTANCE_LOW),
        )
        val stop = PendingIntent.getService(
            this,
            0,
            Intent(this, LiveService::class.java).setAction(STOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val showOrb = PendingIntent.getService(
            this,
            1,
            Intent(this, LiveService::class.java).setAction(SHOW_ORB),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, channel)
            .setSmallIcon(R.drawable.ic_stat_phoneuse)
            .setContentTitle("HOPE Live")
            .setContentText(tr("Active — tap Show Orb or Stop anytime", "실행 중 — 오브 표시 또는 종료"))
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, tr("Show Orb", "오브 표시"), showOrb).build())
            .addAction(Notification.Action.Builder(null, tr("Stop", "종료"), stop).build())
            .build()
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

    override fun onTaskRemoved(rootIntent: Intent?) = Unit

    override fun onDestroy() {
        /*HOPE_V22_DESTROY*/ HopeLiveBridge.markStopped()

        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val CONTROL = "control"
        const val HANDS_FREE = "hands_free"
        const val SHARE_SCREEN = "share_screen"
        private const val STOP = "com.phoneuse.live.STOP"
        private const val SHOW_ORB = "com.phoneuse.live.SHOW_ORB"
        private const val HIDE_ORB = "com.phoneuse.live.HIDE_ORB"
        private const val NOTIFICATION_ID = 0x5012
    }
}
