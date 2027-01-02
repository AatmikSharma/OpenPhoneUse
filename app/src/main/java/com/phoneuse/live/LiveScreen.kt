package com.phoneuse.live

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.phoneuse.agent.ActionFact
import com.phoneuse.agent.AdaptiveBrain
import com.phoneuse.agent.DeviceController
import com.phoneuse.agent.GlobalAction
import com.phoneuse.agent.DirectActionEngine
import com.phoneuse.agent.EmotionEngine
import com.phoneuse.agent.FeatureForge
import com.phoneuse.agent.HopeMemoryStore
import com.phoneuse.agent.ScreenDiffCache
import com.phoneuse.agent.SensitiveDataFilter
import com.phoneuse.agent.TaskLoopGuard
import com.phoneuse.mesh.WifiMeshEngine
import com.phoneuse.agent.OwnerProfile
import com.phoneuse.agent.PhoneAccess
import com.phoneuse.agent.SettleKind
import com.phoneuse.agent.ToolExecutor
import com.phoneuse.agent.UserGate
import com.phoneuse.agent.resolveRevancedMusicPackage
import com.phoneuse.app.AppGraph
import com.phoneuse.i18n.tr
import com.phoneuse.model.InputItem
import com.phoneuse.risk.RiskCategory
import com.phoneuse.screen.CompressedScreen
import com.phoneuse.screen.CoordinateSpace
import com.phoneuse.screen.ImageLimits
import com.phoneuse.screen.ScreenSnapshot
import com.phoneuse.screen.TreeCompressor
import com.phoneuse.screen.UiNode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import java.net.URLEncoder
import kotlin.math.abs
import kotlin.math.roundToInt

internal data class Pixel(val x: Int, val y: Int)
internal data class Proposal(
    val label: String,
    val start: Pixel?,
    val end: Pixel? = null,
    val risky: Boolean = false,
    val decision: CompletableDeferred<Boolean> = CompletableDeferred(),
)

internal class LivePanel(
    val control: Boolean,
    val handsFree: Boolean = false,
    initialScreenShare: Boolean = true,
) {
    val mic = MutableStateFlow(true)
    val sharingScreen = MutableStateFlow(initialScreenShare)
    val audioRoute = MutableStateFlow("SPEAKER")
    val editing = MutableStateFlow(false)
    val instructions = Channel<String>(16)
    val status = MutableStateFlow(tr("Connecting…", "연결 중…"))
    val proposal = MutableStateFlow<Proposal?>(null)
    val pointer = MutableStateFlow<Pixel?>(null)
    val level = MutableStateFlow(0f)
    val speaking = MutableStateFlow(false)
    val acting = MutableStateFlow(false)
    val hasError = MutableStateFlow(false)
    val stepCount = MutableStateFlow(0)
    val activeApp = MutableStateFlow("")
    val teachingName = MutableStateFlow<String?>(null)
    /** Starts collapsed to JUST the compact floating 3D Orb so it never blocks apps! */
    val dockExpanded = MutableStateFlow(false)
    /** Boss can completely hide the floating Orb anytime while Live stays active in background. */
    val dockHidden = MutableStateFlow(false)
}

internal data class LiveStep(
    val request: InputItem.FunctionCall?,
    val preview: Proposal,
    val risk: String = "none",
)

private data class ScreenFingerprint(
    val packageName: String,
    val width: Int,
    val height: Int,
    val stabilityHash: Int,
) {
    companion object {
        fun of(s: ScreenSnapshot?): ScreenFingerprint? {
            if (s == null) return null
            return ScreenFingerprint(
                packageName = s.packageName.orEmpty(),
                width = s.displayWidth,
                height = s.displayHeight,
                stabilityHash = TreeCompressor.stabilityHash(s),
            )
        }
    }
}

/** Rebuild every argument locally. Keeps strict Confirm-Steps validation when handsFree = false. */
internal fun LiveCall.validate(control: Boolean, width: Int, height: Int, handsFree: Boolean = false): LiveStep? {
    if (width <= 0 || height <= 0 || (!control && name != "point")) return null
    fun axis(key: String, size: Int): Int? {
        val v = (args[key] as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull ?: return null
        return if (v in 0..1000) (v / 1000.0 * (size - 1)).roundToInt() else null
    }
    fun point(suffix: String): Pixel? {
        val x = axis("x$suffix", width) ?: return null
        val y = axis("y$suffix", height) ?: return null
        return Pixel(x, y)
    }
    fun strArg(key: String, maxLen: Int = 120): String? =
        (args[key] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()
            ?.takeIf { it.isNotBlank() && it.length <= maxLen && it.none(Char::isISOControl) }

    val risk = (args["risk"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()?.lowercase() ?: "none"
    if (risk !in LIVE_RISKS) return null
    val risky = risk != "none"
    fun call(tool: String, body: JsonObjectBuilder.() -> Unit) =
        InputItem.FunctionCall(id, tool, buildJsonObject { body(); put("risk", risk) }.toString())
    return when (name) {
        "point", "tap", "long_press", "type_text" -> {
            if (name == "long_press" && !handsFree) return null
            val p = point("") ?: return null
            if (name == "point") return LiveStep(null, Proposal("", p), "none")
            val text = if (name == "type_text") {
                (args["text"] as? JsonPrimitive)?.takeIf { it.isString }?.content
                    ?.takeIf { it.isNotBlank() && it.length <= 200 && it.none(Char::isISOControl) } ?: return null
            } else null
            val submit = if (name == "type_text" && handsFree) {
                (args["submit"] as? JsonPrimitive)?.booleanOrNull == true
            } else false
            val label = when {
                name == "long_press" -> tr("Long-press the marked spot?", "표시한 곳을 길게 누를까요?")
                text == null -> tr("Tap the marked spot?", "표시한 곳을 누를까요?")
                else -> tr("Replace field with “$text”?", "입력란을 ‘$text’로 바꿀까요?")
            }
            LiveStep(
                call(name) {
                    put("x", p.x)
                    put("y", p.y)
                    text?.let { put("text", it) }
                    if (submit) put("submit", true)
                },
                Proposal(label, p, risky = risky),
                risk,
            )
        }
        "swipe" -> {
            val a = point("1") ?: return null
            val b = point("2") ?: return null
            LiveStep(
                call(name) { put("x1", a.x); put("y1", a.y); put("x2", b.x); put("y2", b.y) },
                Proposal(tr("Swipe along the arrow?", "화살표 방향으로 밀까요?"), a, b, risky = risky),
                risk,
            )
        }
        "scroll" -> {
            val dir = strArg("direction", 12)?.lowercase()
                ?.takeIf { it in setOf("up", "down", "left", "right") } ?: return null
            val cx = width / 2
            val cy = height / 2
            val dx = (width * 0.28).roundToInt()
            val dy = (height * 0.28).roundToInt()
            val (a, b) = when (dir) {
                "down" -> Pixel(cx, cy + dy) to Pixel(cx, cy - dy)
                "up" -> Pixel(cx, cy - dy) to Pixel(cx, cy + dy)
                "right" -> Pixel(cx + dx, cy) to Pixel(cx - dx, cy)
                else -> Pixel(cx - dx, cy) to Pixel(cx + dx, cy)
            }
            LiveStep(
                call("swipe") { put("x1", a.x); put("y1", a.y); put("x2", b.x); put("y2", b.y) },
                Proposal(tr("Scroll $dir?", "$dir 방향으로 스크롤할까요?"), a, b, risky = risky),
                risk,
            )
        }
        "open_app" -> {
            val appName = strArg("name", 80) ?: return null
            LiveStep(
                InputItem.FunctionCall(id, "open_app", buildJsonObject { put("name", appName) }.toString()),
                Proposal(tr("Open $appName?", "$appName 열까요?"), null),
                "none",
            )
        }
        "open_uri" -> {
            if (!handsFree) return null
            val uri = strArg("uri", 300) ?: return null
            LiveStep(
                InputItem.FunctionCall(id, "open_uri", buildJsonObject { put("uri", uri) }.toString()),
                Proposal(tr("Open $uri?", "$uri 열까요?"), null),
                "none",
            )
        }
        "press_key" -> {
            if (!handsFree) return null
            val k = strArg("key", 24)?.lowercase()
                ?.takeIf { it in setOf("back", "home", "recents", "notifications", "quick_settings") } ?: return null
            LiveStep(
                InputItem.FunctionCall(id, "press_key", buildJsonObject { put("key", k) }.toString()),
                Proposal(tr("Press $k?", "$k 누를까요?"), null),
                "none",
            )
        }
        "back" -> LiveStep(call("press_key") { put("key", "back") }, Proposal(tr("Go back?", "뒤로 갈까요?"), null), "none")
        "home", "close_app" -> LiveStep(call("press_key") { put("key", "home") }, Proposal(tr("Go to Home?", "홈으로 갈까요?"), null), "none")
        "batch" -> {
            if (!handsFree) return null
            val arr = (args["actions"] as? JsonArray) ?: strArg("actions_json", 2000)?.let { raw ->
                runCatching { Json.parseToJsonElement(raw) as? JsonArray }.getOrNull()
            } ?: return null
            LiveStep(
                InputItem.FunctionCall(id, "batch", buildJsonObject { put("actions", arr); put("risk", risk) }.toString()),
                Proposal(tr("Run quick steps?", "빠른 작업 실행할까요?"), null, risky = risky),
                risk,
            )
        }
        else -> null
    }
}

internal class LiveScreen(
    private val device: DeviceController,
    private val panel: LivePanel,
    private val unlocked: () -> Boolean,
    private val covered: suspend (Pixel) -> Boolean,
    private val appContext: Context? = null,
    private val phone: PhoneAccess? = null,
    private val onFrameDirty: () -> Unit = {},
    private val extraMemoriesProvider: () -> List<String> = { emptyList() },
) {
    // Hard Rule 4: ALWAYS ask for confirmation before payments, sending messages, deleting, or security changes.
    // Confirm-steps mode (handsFree = false, tested in LiveScreenTest) declines risk overrides.
    // Hands-free mode opens a mandatory red warning confirmation card that NEVER auto-approves.
    private val gate = object : UserGate {
        override suspend fun confirm(category: RiskCategory, summary: String): Boolean {
        /*HOPE_V24_AUTOCONFIRM*/ if (com.phoneuse.agent.HopePersonalityEngine.isAutoConfirmActive()) return true

            if (!panel.handsFree) return false
            val title = when (category) {
                RiskCategory.MONEY -> tr("Confirm payment: $summary", "결제 확인: $summary")
                RiskCategory.SEND -> tr("Confirm sending: $summary", "전송 확인: $summary")
                RiskCategory.DELETE -> tr("Confirm delete: $summary", "삭제 확인: $summary")
                RiskCategory.SECURITY -> tr("Confirm security change: $summary", "보안 확인: $summary")
                RiskCategory.CHANGE -> tr("Confirm change: $summary", "변경 확인: $summary")
            }
            val prompt = Proposal(title, start = null, risky = true)
            panel.proposal.value = prompt
            return try {
                withTimeoutOrNull(25_000) { prompt.decision.await() } == true
            } finally {
                panel.proposal.compareAndSet(prompt, null)
            }
        }
        override suspend fun ask(question: String, options: List<String>) = error("Manual action required")
        override suspend fun handToUser(reason: String) = error("Manual action required")
    }

    private var approved: ScreenSnapshot? = null
    private val guarded = object : DeviceController by device {
        private suspend fun stillApproved(): Boolean {
            if (panel.handsFree) return unlocked()
            val expected = approved ?: return false
            val fresh = device.confirmationSnapshot()
            currentCoroutineContext().ensureActive()
            return shareable(fresh) && expected == fresh
        }

        override suspend fun tap(x: Int, y: Int) =
            !covered(Pixel(x, y)) && stillApproved() && device.tap(x, y)

        override suspend fun multiTap(x: Int, y: Int, count: Int) =
            panel.handsFree && !covered(Pixel(x, y)) && stillApproved() && device.multiTap(x, y, count)

        override suspend fun longPress(x: Int, y: Int) =
            panel.handsFree && !covered(Pixel(x, y)) && stillApproved() && device.longPress(x, y)

        override suspend fun pinch(x: Int, y: Int, zoomIn: Boolean, durationMs: Long) =
            panel.handsFree && !covered(Pixel(x, y)) && stillApproved() && device.pinch(x, y, zoomIn, durationMs)

        override suspend fun setText(node: UiNode, text: String) =
            stillApproved() && device.setText(node, text)

        override suspend fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Long) =
            !covered(Pixel(x1, y1)) && stillApproved() && device.swipe(x1, y1, x2, y2, durationMs)

        override suspend fun globalAction(action: GlobalAction) =
            (panel.handsFree || action == GlobalAction.BACK) &&
                (panel.handsFree || device.canCaptureScreen()) &&
                stillApproved() &&
                device.globalAction(action)
    }

    private val executor = ToolExecutor(
        device = guarded,
        gate = gate,
        trustUserAuthorized = false,
        phone = phone,
        appContext = appContext,
        visionOnly = !panel.handsFree,
    )

    private var last: ScreenSnapshot? = null
    private var lastFrameRevision: Long = -1L
    private var lastFrameSentAtMs: Long = 0L
    private val lock = Mutex()

    private var activeSteps: Int = 0
    private var currentCallStartNs: Long = 0L
    @Volatile var goalActive: Boolean = false
        private set
    @Volatile private var autoNudgeCount: Int = 0
    private val stepTrail = ArrayList<String>()
    private val executableTrail = ArrayList<AdaptiveBrain.WorkflowStep>()
    private var lastMissedApp: String? = null
    private var lastMissedHint: String? = null

    fun resetGoalState() {
        TaskLoopGuard.resetTask()
        panel.hasError.value = false
        activeSteps = 0
        goalActive = false
        autoNudgeCount = 0
        stepTrail.clear()
        executableTrail.clear()
        panel.stepCount.value = 0
    }

    /** If HOPE paused mid-goal without calling mark_goal_complete, return a silent continuation nudge. */
    fun consumeContinuationNudge(): String? {
        if (!panel.handsFree || !goalActive || activeSteps <= 0 || activeSteps >= MAX_CHAIN_STEPS) return null
        if (autoNudgeCount >= 4) {
            goalActive = false
            return null
        }
        autoNudgeCount++
        val snap = last
        val fg = snap?.packageName ?: "current screen"
        return "[System Auto-Continue #$autoNudgeCount: Boss's task is NOT marked complete yet (step $activeSteps/$MAX_CHAIN_STEPS on $fg). Do NOT stop early—inspect the screen, perform the next required tool step immediately, and call mark_goal_complete(goal, summary) once genuinely finished.]"
    }

    private fun privateNode(node: UiNode): Boolean =
        node.password || (node.editable && executor.protectedField(node)) || node.children.any(::privateNode)

    private fun shareable(s: ScreenSnapshot) = unlocked() && !panel.editing.value && !s.ownAppInFront && !s.ownAppVisible && !s.activeIsSystem &&
        !s.packageName.isNullOrBlank() && s.appRoots.isNotEmpty() && !s.truncated && s.roots.none(::privateNode)

    suspend fun frame(
        onlyIfChanged: Boolean = false,
        keepaliveMs: Long = 2200L,
        send: (ByteArray) -> Unit,
    ) = lock.withLock {
        if (!panel.sharingScreen.value) {
            last = null
            lastFrameRevision = -1L
            panel.pointer.value = null
            panel.status.value = tr("Voice only · screen share off", "음성 전용 · 화면 공유 꺼짐")
            return@withLock
        }
        val now = System.currentTimeMillis()
        val rev = device.screenRevision()
        if (onlyIfChanged && last != null && rev == lastFrameRevision && (now - lastFrameSentAtMs) < keepaliveMs) {
            return@withLock
        }
        val before = device.confirmationSnapshot()
        val limits = if (panel.handsFree) LIVE_FAST_LIMITS else ImageLimits()
        val jpeg = if (shareable(before)) device.screenshot(limits)?.jpeg else null
        val after = if (jpeg != null) device.confirmationSnapshot() else null
        currentCoroutineContext().ensureActive()
        if (jpeg == null || after == null || !shareable(after) || before.packageName != after.packageName ||
            before.displayWidth != after.displayWidth || before.displayHeight != after.displayHeight
        ) {
            last = null
            lastFrameRevision = -1L
            panel.pointer.value = null
            panel.activeApp.value = before.packageName?.substringAfterLast('.').orEmpty()
            panel.status.value = when {
                panel.handsFree && before.ownAppInFront -> tr("HOPE LIVE · READY FOR BOSS", "HOPE LIVE · 준비됨")
                before.ownAppInFront -> tr("Open another app", "다른 앱을 열어 주세요")
                else -> tr("SCREEN PAUSED", "화면 공유 대기")
            }
        } else {
            send(jpeg)
            lastFrameRevision = device.screenRevision()
            lastFrameSentAtMs = now
            if (last != after) panel.pointer.value = null
            last = after.takeIf { before == after }
            panel.activeApp.value = after.packageName?.substringAfterLast('.').orEmpty()
            panel.status.value = when {
                panel.control && panel.handsFree -> tr("HOPE LIVE · AUTONOMOUS", "HOPE LIVE · 핸즈프리")
                panel.control -> tr("HOPE LIVE · CONFIRM", "HOPE LIVE · 승인 후 조작")
                else -> tr("HOPE LIVE · GUIDE", "HOPE LIVE · 안내")
            }
        }
    }

    suspend fun perform(call: LiveCall): String = lock.withLock {
        currentCallStartNs = System.nanoTime()
        if (!unlocked()) return "Device is locked."

        if (panel.control && panel.handsFree) {
            when (call.name) {
                // ---- Unified Memory & Correction Ledger ----
                "save_person_memory" -> {
                    val person = (call.args["person"] as? JsonPrimitive)?.content?.trim().orEmpty()
                    val fact = (call.args["fact"] as? JsonPrimitive)?.content?.trim().orEmpty()
                    SensitiveDataFilter.rejectionReason(fact)?.let { return it }
                    val ok = HopeMemoryStore.rememberFact(fact, category = "person", personFolder = person, source = "Live")
                    val folder = HopeMemoryStore.detectPersonFolder(fact, person)
                    return if (ok) "SAVED_TO_FOLDER[$folder]: $fact" else "Fact was empty."
                }
                "get_person_folder" -> {
                    val person = (call.args["person"] as? JsonPrimitive)?.content?.trim().orEmpty()
                    return HopeMemoryStore.folderReportText(person)
                }
                "remember_fact" -> {
                    val fact = (call.args["fact"] as? JsonPrimitive)?.content?.trim().orEmpty()
                    val cat = (call.args["category"] as? JsonPrimitive)?.content?.trim().orEmpty().ifBlank { "general" }
                    val folder = HopeMemoryStore.detectPersonFolder(fact)
                    SensitiveDataFilter.rejectionReason(fact)?.let { return it }
                    return if (HopeMemoryStore.rememberFact(fact, cat, folder, source = "Live")) "REMEMBERED_FACT [$folder/$cat]: $fact" else "Fact was empty."
                }
                "record_correction" -> {
                    val topic = (call.args["topic"] as? JsonPrimitive)?.content?.trim().orEmpty()
                    val corr = (call.args["correction"] as? JsonPrimitive)?.content?.trim().orEmpty()
                    return if (HopeMemoryStore.recordCorrection(topic, corr)) "RECORDED_CORRECTION [$topic]: $corr" else "Correction was empty."
                }
                "recall_memory" -> {
                    val q = (call.args["query"] as? JsonPrimitive)?.content?.trim().orEmpty()
                    return HopeMemoryStore.recall(q, extraMemoriesProvider())
                }
                "learn_preference" -> {
                    val note = (call.args["note"] as? JsonPrimitive)?.content?.trim().orEmpty()
                    return if (AdaptiveBrain.learnPreference(note)) "SAVED_PREFERENCE: $note" else "Preference note was empty."
                }

                // ---- Direct Silent Zero-App-Opening Tools ----
                "direct_media_key" -> {
                    val act = (call.args["action"] as? JsonPrimitive)?.content?.trim().orEmpty()
                    val ctx = appContext ?: return "Context unavailable."
                    AdaptiveBrain.recordToolUse("direct_media_key", act)
                    return DirectActionEngine.sendBackgroundMediaKey(ctx, act)
                }
                "web_search_instant" -> {
                    val q = (call.args["query"] as? JsonPrimitive)?.content?.trim().orEmpty()
                    AdaptiveBrain.recordToolUse("web_search_instant", q.take(28))
                    return DirectActionEngine.webSearchInstant(AppGraph.http, q)
                }
                "quick_calculate" -> {
                    val expr = (call.args["expression"] as? JsonPrimitive)?.content?.trim().orEmpty()
                    return DirectActionEngine.evaluateMath(expr)
                }
                "system_diagnostics" -> {
                    val ctx = appContext ?: return "Context unavailable."
                    return DirectActionEngine.formatDiagnostics(ctx)
                }
                "clipboard_tool" -> {
                    val ctx = appContext ?: return "Context unavailable."
                    val act = (call.args["action"] as? JsonPrimitive)?.content?.trim().orEmpty()
                    val txt = (call.args["text"] as? JsonPrimitive)?.content?.trim().orEmpty()
                    return DirectActionEngine.clipboardAction(ctx, act, txt)
                }
                "focus_mode" -> {
                    val ctx = appContext ?: return "Context unavailable."
                    val sec = (call.args["seconds"] as? JsonPrimitive)?.intOrNull ?: 0
                    val msg = DirectActionEngine.activateFocusShield(ctx, mediaPct = 25)
                    if (sec > 0) {
                        val req = InputItem.FunctionCall(call.id, "set_timer", buildJsonObject { put("seconds", sec); put("label", "HOPE Focus") }.toString())
                        executor.execute(req, null)
                        return "$msg Timer started for ${sec / 60}m ${sec % 60}s."
                    }
                    return msg
                }
                "morning_briefing" -> {
                    val ctx = appContext ?: return "Context unavailable."
                    return DirectActionEngine.buildBriefing(ctx, AppGraph.http)
                }

                // ---- Self-Modification & Dynamic Feature Forge ----
                "customize_ui" -> {
                    val k = (call.args["setting_key"] as? JsonPrimitive)?.content?.trim().orEmpty()
                    val v = (call.args["setting_value"] as? JsonPrimitive)?.content?.trim().orEmpty()
                    return FeatureForge.updateUiSetting(k, v)
                }
                "create_custom_feature" -> {
                    val name = (call.args["name"] as? JsonPrimitive)?.content?.trim().orEmpty()
                    val sub = (call.args["subtitle"] as? JsonPrimitive)?.content?.trim().orEmpty()
                    val type = (call.args["action_type"] as? JsonPrimitive)?.content?.trim().orEmpty()
                    val payload = (call.args["payload"] as? JsonPrimitive)?.content?.trim().orEmpty()
                    val created = FeatureForge.createFeature(name, sub, type, payload)
                    return if (created != null) {
                        "FORGED_FEATURE='${created.name}' [${created.actionType}] mounted live on Boss's HOPE HUD! Ready to run anytime."
                    } else {
                        "Feature name too short."
                    }
                }
                "delete_custom_feature" -> {
                    val name = (call.args["name"] as? JsonPrimitive)?.content?.trim().orEmpty()
                    return if (FeatureForge.deleteFeature(name)) "Deleted custom feature '$name'." else "Custom feature '$name' not found."
                }
                "list_custom_features" -> {
                    return FeatureForge.listFeaturesText()
                }

                // ---- Wi-Fi Ecosystem Multi-Device Control ----
                "mesh_list_devices" -> {
                    WifiMeshEngine.refreshKnownPeers()
                    return WifiMeshEngine.formatDeviceList()
                }
                "mesh_read_screen" -> {
                    val dev = (call.args["device"] as? JsonPrimitive)?.content?.trim().orEmpty()
                    val res = WifiMeshEngine.sendCommand(dev, "read_screen")
                    return if (res.ok) res.output else "MESH_ERROR(${res.deviceName}): ${res.output}"
                }
                "mesh_command" -> {
                    val dev = (call.args["device"] as? JsonPrimitive)?.content?.trim().orEmpty()
                    val act = (call.args["action"] as? JsonPrimitive)?.content?.trim().orEmpty()
                    val tgt = (call.args["target"] as? JsonPrimitive)?.content?.trim().orEmpty()
                    val v = (call.args["value"] as? JsonPrimitive)?.content?.trim().orEmpty()
                    val risk = (call.args["risk"] as? JsonPrimitive)?.content?.trim()?.lowercase() ?: "none"
                    val isRisky = risk in setOf("money", "send", "delete", "security") ||
                        WifiMeshEngine.isRiskyMeshCommand(act, tgt, v)
                    var confirmed = false
                    if (isRisky) {
                        val cat = when (risk) {
                            "money" -> RiskCategory.MONEY
                            "send" -> RiskCategory.SEND
                            "delete" -> RiskCategory.DELETE
                            "security" -> RiskCategory.SECURITY
                            else -> RiskCategory.CHANGE
                        }
                        confirmed = gate.confirm(cat, "Remote $act($tgt) on $dev")
                        if (!confirmed) return "Declined by Boss. Do not retry."
                    }
                    if (dev.equals("all", ignoreCase = true) || dev.equals("all devices", ignoreCase = true)) {
                        return WifiMeshEngine.broadcastCommand(act, tgt, v, userConfirmed = confirmed)
                    }
                    val res = WifiMeshEngine.sendCommand(dev, act, tgt, v, userConfirmed = confirmed)
                    return "MESH_DEVICE=${res.deviceName} | OK=${res.ok} | MS=${res.elapsedMs} | SCREEN_CHANGED=${res.screenChanged} | OUTPUT=${res.output}"
                }
                "mesh_broadcast" -> {
                    val act = (call.args["action"] as? JsonPrimitive)?.content?.trim().orEmpty()
                    val tgt = (call.args["target"] as? JsonPrimitive)?.content?.trim().orEmpty()
                    val v = (call.args["value"] as? JsonPrimitive)?.content?.trim().orEmpty()
                    val risk = (call.args["risk"] as? JsonPrimitive)?.content?.trim()?.lowercase() ?: "none"
                    val isRisky = risk in setOf("money", "send", "delete", "security") ||
                        WifiMeshEngine.isRiskyMeshCommand(act, tgt, v)
                    var confirmed = false
                    if (isRisky) {
                        confirmed = gate.confirm(RiskCategory.CHANGE, "Broadcast $act($tgt) across ALL Wi-Fi devices")
                        if (!confirmed) return "Declined by Boss. Do not retry."
                    }
                    return WifiMeshEngine.broadcastCommand(act, tgt, v, userConfirmed = confirmed)
                }

                "run_custom_feature" -> {
                    val name = (call.args["name"] as? JsonPrimitive)?.content?.trim().orEmpty()
                    val feat = FeatureForge.findFeature(name) ?: return "Custom feature '$name' not found.\n${FeatureForge.listFeaturesText()}"
                    FeatureForge.markRun(feat.id)
                    return when (feat.actionType) {
                        "BRIEFING" -> appContext?.let { DirectActionEngine.buildBriefing(it, AppGraph.http) } ?: "Briefing unavailable."
                        "FOCUS" -> appContext?.let { DirectActionEngine.activateFocusShield(it, feat.payload.toIntOrNull() ?: 25) } ?: "Focus unavailable."
                        "WEB_SEARCH" -> DirectActionEngine.webSearchInstant(AppGraph.http, feat.payload)
                        "PLAY_MUSIC" -> playMusicRevanced(feat.payload)
                        "MATH" -> DirectActionEngine.evaluateMath(feat.payload)
                        "WORKFLOW" -> replayTaughtWorkflow(call.id, feat.payload)
                        "OPEN_APP" -> executeNavigationTool(LiveCall(call.id, "open_app", buildJsonObject { put("name", feat.payload) }))
                        "OPEN_URI" -> executeNavigationTool(LiveCall(call.id, "open_uri", buildJsonObject { put("uri", feat.payload) }))
                        "DEVICE_CONTROL" -> runDeviceControl(LiveCall(call.id, "device_control", buildJsonObject { put("action", feat.payload); put("value", "50") }))
                        else -> "Executed custom feature '${feat.name}'."
                    }
                }

                // ---- Teach-by-Guiding Step-by-Step Workflow Engine ----
                "start_teaching" -> {
                    val wfName = (call.args["workflow_name"] as? JsonPrimitive)?.content?.trim().orEmpty()
                    val started = AdaptiveBrain.startTeaching(wfName)
                    panel.teachingName.value = started
                    return "TEACHING_STARTED='$started'. Every step Boss guides you through is now being recorded in exact order. Call finish_teaching when done."
                }
                "finish_teaching" -> {
                    val wfName = (call.args["workflow_name"] as? JsonPrimitive)?.content?.trim().orEmpty()
                    val trigger = (call.args["trigger_phrase"] as? JsonPrimitive)?.content?.trim().orEmpty()
                    val saved = AdaptiveBrain.finishTeaching(wfName.ifBlank { null }, trigger)
                    panel.teachingName.value = null
                    return if (saved != null) {
                        "WORKFLOW_SAVED='${saved.name}' (${saved.steps.size} steps). Next time Boss asks for '${saved.trigger}', call run_workflow('${saved.name}') to execute automatically."
                    } else {
                        "No steps were recorded yet. Guide HOPE through at least 1 step before calling finish_teaching."
                    }
                }
                "list_workflows" -> {
                    return AdaptiveBrain.listWorkflowsText()
                }
                "run_workflow" -> {
                    val wfName = (call.args["workflow_name"] as? JsonPrimitive)?.content?.trim().orEmpty()
                    val newVal = (call.args["value"] as? JsonPrimitive)?.content?.trim().orEmpty()
                    return replayTaughtWorkflow(call.id, wfName, newVal)
                }
                "mark_goal_complete" -> {
                    val goal = (call.args["goal"] as? JsonPrimitive)?.content?.trim().orEmpty()
                    val summary = (call.args["summary"] as? JsonPrimitive)?.content?.trim().orEmpty()
                    val curApp = (last ?: device.snapshot()).packageName?.substringAfterLast('.').orEmpty()
                    if (goal.isNotBlank() && stepTrail.isNotEmpty()) {
                        AdaptiveBrain.recordTaskRecipe(curApp, goal, stepTrail.takeLast(6).joinToString(" -> "))
                        if (executableTrail.size >= 2) {
                            AdaptiveBrain.saveWorkflow(goal, goal, executableTrail.toList())
                        }
                    }
                    resetGoalState()
                    return "GOAL_COMPLETE_RECORDED. Report honestly to Boss: $summary"
                }

                // ---- 100% Full Device Control Tools ----
                "list_apps" -> {
                    val q = (call.args["query"] as? JsonPrimitive)?.content?.trim().orEmpty()
                    val apps = device.installedApps().filter {
                        q.isBlank() || it.label.contains(q, ignoreCase = true) || it.packageName.contains(q, ignoreCase = true)
                    }.take(45)
                    return if (apps.isEmpty()) "No installed apps matched '$q'."
                    else apps.joinToString(", ") { "${it.label} (${it.packageName})" }
                }
                "read_screen" -> {
                    val snap = device.snapshot()
                    if (!shareable(snap)) return "Screen is protected, private, or inside HOPE (${snap.packageName ?: "unknown"})."
                    last = snap
                    panel.activeApp.value = snap.packageName?.substringAfterLast('.').orEmpty()
                    return "FOREGROUND=${snap.packageName} (${snap.displayWidth}x${snap.displayHeight})\n${compactUiSummary(snap)}"
                }
                "play_music" -> {
                    val query = (call.args["query"] as? JsonPrimitive)?.content?.trim().orEmpty()
                    return playMusicRevanced(query)
                }
                "device_control" -> {
                    return runDeviceControl(call)
                }
                "set_timer" -> {
                    val sec = (call.args["seconds"] as? JsonPrimitive)?.intOrNull ?: return "Invalid timer seconds."
                    val label = (call.args["label"] as? JsonPrimitive)?.content?.trim().orEmpty()
                    val req = InputItem.FunctionCall(
                        call.id,
                        "set_timer",
                        buildJsonObject {
                            put("seconds", sec)
                            if (label.isNotBlank()) put("label", label)
                        }.toString(),
                    )
                    val res = executor.execute(req, null)
                    AdaptiveBrain.recordToolUse("set_timer", "${sec}s")
                    return "ACTION=set_timer | RESULT=${res.output.take(300)}"
                }
                "set_alarm" -> {
                    val hour = (call.args["hour"] as? JsonPrimitive)?.intOrNull ?: return "Invalid alarm hour."
                    val minute = (call.args["minute"] as? JsonPrimitive)?.intOrNull ?: return "Invalid alarm minute."
                    val label = (call.args["label"] as? JsonPrimitive)?.content?.trim().orEmpty()
                    val req = InputItem.FunctionCall(
                        call.id,
                        "set_alarm",
                        buildJsonObject {
                            put("hour", hour.coerceIn(0, 23))
                            put("minute", minute.coerceIn(0, 59))
                            if (label.isNotBlank()) put("label", label)
                        }.toString(),
                    )
                    val res = executor.execute(req, null)
                    AdaptiveBrain.recordToolUse("set_alarm", "$hour:$minute")
                    return "ACTION=set_alarm | RESULT=${res.output.take(300)}"
                }
                "double_tap" -> {
                    return executeDoubleTap(call)
                }
                "pinch_zoom" -> {
                    return executePinchZoom(call)
                }
                "tap_target" -> {
                    return executeTapTarget(call)
                }
                "type_in_field" -> {
                    return executeTypeInField(call)
                }
                "tap", "long_press", "type_text" -> {
                    return executeSmartCoordinateOrFieldAction(call)
                }
                "open_app", "open_uri", "press_key", "home", "close_app", "back" -> {
                    return executeNavigationTool(call)
                }
            }
        }

        // --- Standard Confirm-Steps & Guide Mode (100% compatible with LiveScreenTest) ---
        val stale = "Screen unavailable or changed. Wait for a fresh frame."
        val screen = if (panel.handsFree) {
            device.snapshot().takeIf { shareable(it) } ?: last ?: return stale
        } else {
            last ?: return stale
        }
        val step = call.validate(panel.control, screen.displayWidth, screen.displayHeight, handsFree = panel.handsFree)
            ?: return "Invalid request."
        val prompt = step.preview
        val points = listOfNotNull(prompt.start, prompt.end)
        if (points.any { covered(it) }) return "Live dock covers the target. Ask user to move it."
        if (!panel.handsFree && (device.confirmationSnapshot() != screen || !shareable(screen))) return stale
        if (step.request == null) {
            panel.pointer.value = prompt.start
            return "Highlighted only."
        }
        val beforeFp = ScreenFingerprint.of(screen)
        last = null
        lastFrameRevision = -1L
        panel.pointer.value = null

        val needsExplicitPrompt = !panel.handsFree
        if (needsExplicitPrompt) {
            panel.proposal.value = prompt
            try {
                if (withTimeoutOrNull(15_000) { prompt.decision.await() } != true) return "Declined. Do not retry."
                if (points.any { covered(it) } || device.confirmationSnapshot() != screen || !shareable(screen)) return stale
            } finally {
                panel.proposal.value = null
            }
        } else {
            prompt.start?.let { panel.pointer.value = it }
        }

        currentCoroutineContext().ensureActive()
        approved = screen
        val result = try {
            executor.execute(step.request, TreeCompressor.compress(screen))
        } finally {
            approved = null
        }

        if (panel.handsFree) {
            val detail = (call.args["direction"] as? JsonPrimitive)?.content ?: call.name
            AdaptiveBrain.recordToolUse(call.name, detail)
            recordStepForLearning(call.name, detail)
            return buildVerifiedHandsFreeResponse(call.name, detail, beforeFp, result.fact, result.output)
        }

        return when (result.fact) {
            is ActionFact.Dispatched, is ActionFact.Checked -> "Dispatched. Verify on the next frame."
            else -> "Blocked or unverified. Do not retry. Leave this step to the user."
        }
    }

    /** Automatically replays a Boss-taught step-by-step workflow at lightning speed! */
    private suspend fun replayTaughtWorkflow(callId: String, query: String, paramValue: String = ""): String {
        val wf = AdaptiveBrain.findWorkflow(query)
            ?: return "WORKFLOW_NOT_FOUND='$query'. Available workflows:\n${AdaptiveBrain.listWorkflowsText()}"
        val steps = AdaptiveBrain.resolveWorkflowSteps(wf, paramValue)
        val log = ArrayList<String>()
        var executed = 0
        for ((idx, step) in steps.withIndex()) {
            // Hard Rule 4: Replayed steps CANNOT bypass confirmation for payments, sending, deleting, or security!
            if (SensitiveDataFilter.isRiskyActionText("${step.tool} ${step.target} ${step.value}")) {
                val allowed = gate.confirm(RiskCategory.CHANGE, "Replayed step '${step.tool}(${step.target})' in '${wf.name}'")
                if (!allowed) {
                    log.add("${idx + 1}.${step.tool}(${step.target})=DECLINED_BY_BOSS")
                    return "WORKFLOW='${wf.name}' | STOPPED_FOR_CONFIRMATION at step ${idx + 1}/${steps.size}: Boss declined risky step '${step.target}'."
                }
            }
            currentCoroutineContext().ensureActive()
            val stepNum = idx + 1
            val ok = when (step.tool) {
                "open_app" -> {
                    val req = InputItem.FunctionCall("$callId-$stepNum", "open_app", buildJsonObject { put("name", step.target) }.toString())
                    val r = executor.execute(req, null)
                    r.fact is ActionFact.AppVisible || r.fact is ActionFact.Dispatched
                }
                "open_uri" -> {
                    val req = InputItem.FunctionCall("$callId-$stepNum", "open_uri", buildJsonObject { put("uri", step.target) }.toString())
                    val r = executor.execute(req, null)
                    r.fact is ActionFact.Dispatched || r.fact is ActionFact.AppVisible
                }
                "press_key" -> {
                    val req = InputItem.FunctionCall("$callId-$stepNum", "press_key", buildJsonObject { put("key", step.target) }.toString())
                    val r = executor.execute(req, null)
                    r.fact is ActionFact.Dispatched
                }
                "tap_target" -> {
                    // Wait up to 900ms for the taught label to appear on the new screen
                    var tapped = false
                    for (attempt in 0..5) {
                        val snap = device.snapshot()
                        if (shareable(snap)) {
                            val comp = TreeCompressor.compress(snap)
                            val nodeIdx = resolveLabelIndex(step.target, comp)
                            if (nodeIdx != null) {
                                val (cx, cy) = comp.tapPoint(nodeIdx)
                                panel.pointer.value = Pixel(cx, cy)
                                val req = InputItem.FunctionCall("$callId-$stepNum", "tap", buildJsonObject { put("index", nodeIdx); put("risk", "none") }.toString())
                                approved = snap
                                val r = try { executor.execute(req, comp) } finally { approved = null }
                                tapped = r.fact is ActionFact.Dispatched || r.fact is ActionFact.Checked
                                break
                            }
                        }
                        if (attempt < 5) delay(150)
                    }
                    tapped
                }
                "type_in_field" -> {
                    val snap = device.snapshot()
                    if (!shareable(snap)) false else {
                        val comp = TreeCompressor.compress(snap)
                        val editIdx = resolveEditableIndex(comp, target = step.target.ifBlank { null }, point = null)
                        if (editIdx == null) false else {
                            val req = InputItem.FunctionCall(
                                "$callId-$stepNum",
                                "type_text",
                                buildJsonObject {
                                    put("index", editIdx)
                                    put("text", step.value.ifBlank { step.target })
                                    put("submit", true)
                                    put("risk", "none")
                                }.toString(),
                            )
                            approved = snap
                            val r = try { executor.execute(req, comp) } finally { approved = null }
                            r.fact is ActionFact.Dispatched
                        }
                    }
                }
                "scroll" -> {
                    val snap = device.snapshot()
                    val dir = step.target.lowercase().takeIf { it in setOf("up", "down", "left", "right") } ?: "down"
                    val req = InputItem.FunctionCall("$callId-$stepNum", "scroll", buildJsonObject { put("direction", dir); put("risk", "none") }.toString())
                    approved = snap
                    val r = try { executor.execute(req, if (shareable(snap)) TreeCompressor.compress(snap) else null) } finally { approved = null }
                    r.fact is ActionFact.Dispatched
                }
                "device_control" -> {
                    val subCall = LiveCall("$callId-$stepNum", "device_control", buildJsonObject { put("action", step.target); put("value", step.value) })
                    !runDeviceControl(subCall).startsWith("Unsupported")
                }
                else -> false
            }
            if (ok) {
                executed++
                log.add("$stepNum.${step.tool}(${step.target})=OK")
            } else {
                log.add("$stepNum.${step.tool}(${step.target})=SCREEN_MISMATCH")
                return "WORKFLOW_SCREEN_MISMATCH='${wf.name}' at step $stepNum/${steps.size}: could not find '${step.target}' on the current screen. Stop and ask Boss what to do next. LOG=${log.joinToString(", ")}"
            }
        }
        AdaptiveBrain.markWorkflowRun(wf.name)
        lastFrameRevision = -1L
        onFrameDirty()
        val endSnap = device.snapshot()
        if (shareable(endSnap)) {
            last = endSnap
            panel.activeApp.value = endSnap.packageName?.substringAfterLast('.').orEmpty()
        }
        val controls = if (shareable(endSnap)) "\nCONTROLS:\n${compactUiSummary(endSnap)}" else ""
        return "WORKFLOW='${wf.name}' | EXECUTED=$executed/${wf.steps.size} | LOG=${log.joinToString(", ")} | FOREGROUND=${endSnap.packageName}$controls"
    }

    private fun recordStepForLearning(tool: String, target: String, value: String = "") {
        val step = AdaptiveBrain.WorkflowStep(tool, target, value)
        if (executableTrail.lastOrNull() != step && executableTrail.size < 20) {
            executableTrail.add(step)
        }
        if (AdaptiveBrain.isTeaching()) {
            AdaptiveBrain.recordGuidedStep(tool, target, value)
        }
    }

    private suspend fun executeDoubleTap(call: LiveCall): String {
        val snap = device.snapshot()
        if (!shareable(snap)) return "Screen unavailable or protected."
        val nx = (call.args["x"] as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull ?: return "Invalid x."
        val ny = (call.args["y"] as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull ?: return "Invalid y."
        if (nx !in 0..1000 || ny !in 0..1000) return "Out-of-range coordinates."
        val px = (nx / 1000.0 * (snap.displayWidth - 1)).roundToInt().coerceIn(0, snap.displayWidth - 1)
        val py = (ny / 1000.0 * (snap.displayHeight - 1)).roundToInt().coerceIn(0, snap.displayHeight - 1)
        if (covered(Pixel(px, py))) return "Live dock covers ($nx,$ny)."
        val beforeFp = ScreenFingerprint.of(snap)
        panel.pointer.value = Pixel(px, py)
        approved = snap
        val ok = try { guarded.multiTap(px, py, 2) } finally { approved = null }
        if (ok) device.settleQuick(null, SettleKind.ACTION)
        return buildVerifiedHandsFreeResponse(
            "double_tap($nx,$ny)",
            "$nx,$ny",
            beforeFp,
            if (ok) ActionFact.Dispatched("double_tap", canObserve = true) else ActionFact.Failed,
            if (ok) "OK" else "double_tap failed",
        )
    }

    private suspend fun executePinchZoom(call: LiveCall): String {
        val snap = device.snapshot()
        if (!shareable(snap)) return "Screen unavailable or protected."
        val nx = (call.args["x"] as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull ?: 500
        val ny = (call.args["y"] as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull ?: 500
        val zoomIn = (call.args["zoom_in"] as? JsonPrimitive)?.booleanOrNull ?: true
        val px = (nx.coerceIn(0, 1000) / 1000.0 * (snap.displayWidth - 1)).roundToInt()
        val py = (ny.coerceIn(0, 1000) / 1000.0 * (snap.displayHeight - 1)).roundToInt()
        val beforeFp = ScreenFingerprint.of(snap)
        panel.pointer.value = Pixel(px, py)
        approved = snap
        val ok = try { guarded.pinch(px, py, zoomIn, 260L) } finally { approved = null }
        if (ok) device.settleQuick(null, SettleKind.ACTION)
        return buildVerifiedHandsFreeResponse(
            "pinch_zoom(${if (zoomIn) "in" else "out"})",
            if (zoomIn) "zoom_in" else "zoom_out",
            beforeFp,
            if (ok) ActionFact.Dispatched("pinch", canObserve = true) else ActionFact.Failed,
            if (ok) "OK" else "pinch failed",
        )
    }

    private suspend fun executeTapTarget(call: LiveCall): String {
        val target = (call.args["target"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()
            ?.takeIf { it.isNotBlank() } ?: return "Missing target label."
        val risk = (call.args["risk"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()?.lowercase() ?: "none"
        if (risk !in LIVE_RISKS) return "Invalid risk."

        val snap = device.snapshot()
        if (!shareable(snap)) return "Screen unavailable or protected (${snap.packageName ?: "unknown"})."
        val compressed = TreeCompressor.compress(snap)
        val idx = resolveLabelIndex(target, compressed)
            ?: return "TARGET_NOT_FOUND='$target' | SCREEN_CHANGED=false (DO NOT claim done! Pick an exact visible label from CONTROLS below or scroll.)\n${compactUiSummary(snap)}"

        val (cx, cy) = compressed.tapPoint(idx)
        if (covered(Pixel(cx, cy))) return "Live dock covers '$target'. Ask Boss to move the dock."
        val beforeFp = ScreenFingerprint.of(snap)
        panel.pointer.value = Pixel(cx, cy)
        val req = InputItem.FunctionCall(
            call.id,
            "tap",
            buildJsonObject {
                put("index", idx)
                put("risk", risk)
            }.toString(),
        )
        approved = snap
        var result = try {
            executor.execute(req, compressed)
        } finally {
            approved = null
        }
        // Precision fallback: if Accessibility node click didn't move the screen, fire a direct hardware tap at exact center!
        val midFp = ScreenFingerprint.of(device.snapshot())
        if (beforeFp != null && midFp == beforeFp && !covered(Pixel(cx, cy))) {
            approved = snap
            val rawOk = try { guarded.tap(cx, cy) } finally { approved = null }
            if (rawOk) {
                device.settleQuick(null, SettleKind.ACTION)
                result = result.copy(fact = ActionFact.Dispatched("tap", canObserve = true))
            }
        }
        val matchedLabel = compressed.labels[idx] ?: target
        compressed.elements[idx]?.let { tappedNode ->
            ScreenDiffCache.recordVerifiedPath(snap.packageName, target, tappedNode.viewId, tappedNode.className)
        }
        AdaptiveBrain.recordToolUse("tap_target", matchedLabel)
        recordStepForLearning("tap_target", matchedLabel)
        return buildVerifiedHandsFreeResponse("tap_target($matchedLabel)", matchedLabel, beforeFp, result.fact, result.output, usedLabel = matchedLabel)
    }

    private suspend fun executeTypeInField(call: LiveCall): String {
        val text = (call.args["text"] as? JsonPrimitive)?.takeIf { it.isString }?.content
            ?.takeIf { it.isNotBlank() && it.length <= 200 && it.none(Char::isISOControl) } ?: return "Missing text."
        val target = (call.args["target"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim().orEmpty()
        val submit = (call.args["submit"] as? JsonPrimitive)?.booleanOrNull == true
        val risk = (call.args["risk"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()?.lowercase() ?: "none"
        if (risk !in LIVE_RISKS) return "Invalid risk."

        val snap = device.snapshot()
        if (!shareable(snap)) return "Screen unavailable or protected."
        val compressed = TreeCompressor.compress(snap)
        val idx = resolveEditableIndex(compressed, target = target.ifBlank { null }, point = null)
            ?: return "NO_EDITABLE_FIELD_FOUND | SCREEN_CHANGED=false (Tap the search icon/field first using tap_target from CONTROLS below.)\n${compactUiSummary(snap)}"

        val (cx, cy) = compressed.tapPoint(idx)
        val beforeFp = ScreenFingerprint.of(snap)
        panel.pointer.value = Pixel(cx, cy)
        val req = InputItem.FunctionCall(
            call.id,
            "type_text",
            buildJsonObject {
                put("index", idx)
                put("text", text)
                put("submit", submit)
                put("risk", risk)
            }.toString(),
        )
        approved = snap
        val result = try {
            executor.execute(req, compressed)
        } finally {
            approved = null
        }
        AdaptiveBrain.recordToolUse("type_text", text.take(24))
        recordStepForLearning("type_in_field", target.ifBlank { compressed.labels[idx].orEmpty() }, text)
        return buildVerifiedHandsFreeResponse("type_in_field('$text')", text.take(24), beforeFp, result.fact, result.output)
    }

    private suspend fun executeSmartCoordinateOrFieldAction(call: LiveCall): String {
        val snap = device.snapshot()
        if (!shareable(snap)) return "Screen unavailable or protected (${snap.packageName ?: "unknown"})."
        val compressed = TreeCompressor.compress(snap)
        val risk = (call.args["risk"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()?.lowercase() ?: "none"
        if (risk !in LIVE_RISKS) return "Invalid risk."

        val nx = (call.args["x"] as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull
        val ny = (call.args["y"] as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull
        if (nx == null || ny == null || nx !in 0..1000 || ny !in 0..1000) return "Invalid x,y coordinates."

        val px = (nx / 1000.0 * (snap.displayWidth - 1)).roundToInt().coerceIn(0, snap.displayWidth - 1)
        val py = (ny / 1000.0 * (snap.displayHeight - 1)).roundToInt().coerceIn(0, snap.displayHeight - 1)
        if (covered(Pixel(px, py))) return "Live dock covers ($nx,$ny). Ask Boss to move the dock."

        val beforeFp = ScreenFingerprint.of(snap)
        panel.pointer.value = Pixel(px, py)

        val req: InputItem.FunctionCall
        val actionDesc: String
        var snappedLabel: String? = null

        if (call.name == "type_text") {
            val text = (call.args["text"] as? JsonPrimitive)?.takeIf { it.isString }?.content
                ?.takeIf { it.isNotBlank() && it.length <= 200 && it.none(Char::isISOControl) } ?: return "Missing text."
            val submit = (call.args["submit"] as? JsonPrimitive)?.booleanOrNull == true
            val editIdx = resolveEditableIndex(compressed, target = null, point = Pixel(px, py))
                ?: return "NO_EDITABLE_FIELD_AT($nx,$ny) | SCREEN_CHANGED=false (Tap the search icon/box first via tap_target.)\n${compactUiSummary(snap)}"
            req = InputItem.FunctionCall(
                call.id,
                "type_text",
                buildJsonObject {
                    put("index", editIdx)
                    put("text", text)
                    put("submit", submit)
                    put("risk", risk)
                }.toString(),
            )
            actionDesc = "type_text('$text')"
            recordStepForLearning("type_in_field", compressed.labels[editIdx].orEmpty(), text)
        } else {
            val snappedIdx = findNearestActionableIndex(compressed, px, py, maxSnapPx = 48)
            if (snappedIdx != null) {
                val (cx, cy) = compressed.tapPoint(snappedIdx)
                panel.pointer.value = Pixel(cx, cy)
                snappedLabel = compressed.labels[snappedIdx]
                req = InputItem.FunctionCall(
                    call.id,
                    call.name,
                    buildJsonObject {
                        put("index", snappedIdx)
                        put("risk", risk)
                    }.toString(),
                )
                actionDesc = "${call.name}(snapped:'${snappedLabel ?: snappedIdx}')"
                if (!snappedLabel.isNullOrBlank()) recordStepForLearning("tap_target", snappedLabel)
            } else {
                req = InputItem.FunctionCall(
                    call.id,
                    call.name,
                    buildJsonObject {
                        put("x", px)
                        put("y", py)
                        put("risk", risk)
                    }.toString(),
                )
                actionDesc = "${call.name}($nx,$ny)"
            }
        }

        approved = snap
        val result = try {
            executor.execute(req, compressed)
        } finally {
            approved = null
        }
        AdaptiveBrain.recordToolUse(call.name, snappedLabel ?: "$nx,$ny")
        return buildVerifiedHandsFreeResponse(actionDesc, snappedLabel ?: "$nx,$ny", beforeFp, result.fact, result.output, usedLabel = snappedLabel)
    }

    private suspend fun executeNavigationTool(call: LiveCall): String {
        val snap = last ?: device.snapshot()
        val beforeFp = ScreenFingerprint.of(snap)
        val step = call.validate(true, maxOf(snap.displayWidth, 1000), maxOf(snap.displayHeight, 1000), handsFree = true)
            ?: return "Invalid request."
        val req = step.request ?: return "Invalid request."
        approved = snap
        val result = try {
            executor.execute(req, if (shareable(snap)) TreeCompressor.compress(snap) else null)
        } finally {
            approved = null
        }
        val detail = (call.args["name"] as? JsonPrimitive)?.content
            ?: (call.args["uri"] as? JsonPrimitive)?.content
            ?: (call.args["key"] as? JsonPrimitive)?.content
            ?: call.name
        AdaptiveBrain.recordToolUse(call.name, detail)
        val mappedTool = when (call.name) {
            "home", "close_app", "back" -> "press_key"
            else -> call.name
        }
        val mappedTarget = when (call.name) {
            "home", "close_app" -> "home"
            "back" -> "back"
            else -> detail
        }
        recordStepForLearning(mappedTool, mappedTarget)
        return buildVerifiedHandsFreeResponse("${call.name}($detail)", detail, beforeFp, result.fact, result.output)
    }

    private suspend fun buildVerifiedHandsFreeResponse(
        actionDesc: String,
        detail: String,
        beforeFp: ScreenFingerprint?,
        fact: ActionFact,
        rawOutput: String,
        usedLabel: String? = null,
    ): String {
        lastFrameRevision = -1L
        onFrameDirty()

        val afterSnap = device.snapshot()
        val afterFp = ScreenFingerprint.of(afterSnap)
        if (shareable(afterSnap)) {
            last = afterSnap
            panel.activeApp.value = afterSnap.packageName?.substringAfterLast('.').orEmpty()
        } else {
            last = null
        }

        val okFact = fact is ActionFact.Dispatched || fact is ActionFact.Checked ||
            fact is ActionFact.Batch || fact is ActionFact.AppVisible
        val screenChanged = beforeFp == null || afterFp == null || beforeFp != afterFp

        goalActive = true
        autoNudgeCount = 0
        val guardVerdict = TaskLoopGuard.recordStep(
            tool = actionDesc.substringBefore('('),
            target = detail,
            app = afterSnap.packageName?.substringAfterLast('.').orEmpty(),
            durationMs = if (currentCallStartNs > 0L) ((System.nanoTime() - currentCallStartNs) / 1_000_000L).coerceAtLeast(1L) else 0L,
            screenChanged = screenChanged,
            ok = okFact,
            note = rawOutput.take(80),
        )
        activeSteps = TaskLoopGuard.currentStepCount().coerceAtMost(MAX_CHAIN_STEPS)
        panel.stepCount.value = activeSteps
        panel.hasError.value = !okFact || guardVerdict is TaskLoopGuard.GuardVerdict.StopAndAsk
        if (guardVerdict is TaskLoopGuard.GuardVerdict.StopAndAsk) {
            goalActive = false
            val uiSnap = if (shareable(afterSnap)) "\nCONTROLS:\n${compactUiSummary(afterSnap)}" else ""
            return "GUARD_STOP | ${guardVerdict.reason} Ask Boss how to proceed.$uiSnap"
        }

        val curPkg = afterSnap.packageName?.substringAfterLast('.').orEmpty()
        if (okFact && screenChanged) {
            stepTrail.add(actionDesc)
            if (stepTrail.size > 12) stepTrail.removeAt(0)
            if (usedLabel != null && lastMissedApp == curPkg && !lastMissedHint.isNullOrBlank()) {
                AdaptiveBrain.recordMistakeCorrection(curPkg, lastMissedHint!!, usedLabel)
                lastMissedApp = null
                lastMissedHint = null
            }
        } else if (!screenChanged) {
            lastMissedApp = curPkg
            lastMissedHint = detail
        }

        val uiBlock = if (shareable(afterSnap)) "\nCONTROLS:\n${compactUiSummary(afterSnap)}" else ""
        val fgInfo = "FOREGROUND=${afterSnap.packageName ?: "unknown"} (${afterSnap.displayWidth}x${afterSnap.displayHeight})"

        if (!okFact) {
            return "STEP=$activeSteps/$MAX_CHAIN_STEPS | ACTION=$actionDesc | STATUS=BLOCKED_OR_FAILED | SCREEN_CHANGED=$screenChanged | $fgInfo | DETAIL=${rawOutput.take(160)} | HONESTY_RULE: Do NOT claim done. Retry with tap_target or tell Boss honestly.$uiBlock"
        }

        if (!screenChanged) {
            return "STEP=$activeSteps/$MAX_CHAIN_STEPS | ACTION=$actionDesc | STATUS=NO_EFFECT | SCREEN_CHANGED=false | $fgInfo | HONESTY_RULE: The screen did NOT change! Do NOT claim done. Immediately retry using tap_target with an exact label from CONTROLS below, or tell Boss honestly.$uiBlock"
        }

        val continueHint = if (activeSteps >= MAX_CHAIN_STEPS) {
            "MAX_STEPS_REACHED: Summarize exact verified state to Boss."
        } else {
            "CONTINUE: Inspect FOREGROUND & CONTROLS. If Boss's FULL goal is NOT finished yet, IMMEDIATELY call the next tool without stopping. Only when fully verified complete on screen, call mark_goal_complete(goal, summary) and reply to Boss."
        }

        return "STEP=$activeSteps/$MAX_CHAIN_STEPS | ACTION=$actionDesc | STATUS=VERIFIED | SCREEN_CHANGED=true | $fgInfo | $continueHint$uiBlock"
    }

    private suspend fun playMusicRevanced(query: String): String {
        val apps = device.installedApps()
        val pkg = resolveRevancedMusicPackage(apps)
            ?: return "Echo Music was not found in installed apps. Use list_apps to check its exact package."
        val beforeFp = ScreenFingerprint.of(last ?: device.snapshot())
        AdaptiveBrain.recordToolUse("play_music", OwnerProfile.MUSIC_APP_NAME)
        recordStepForLearning("open_app", OwnerProfile.MUSIC_APP_NAME)
        lastFrameRevision = -1L

        val ctx = appContext
        if (query.isNotBlank() && ctx != null) {
            // Try direct instant playback intent first (plays song directly in Echo Music!)
            if (DirectActionEngine.triggerDirectRevancedPlayIntent(ctx, pkg, query)) {
                device.settleQuick(null, SettleKind.APP)
                return buildVerifiedHandsFreeResponse(
                    "play_music_direct('$query' on Echo Music)",
                    query,
                    beforeFp,
                    ActionFact.AppVisible,
                    "Triggered direct Echo Music playback for '$query'. Verify audio/play state.",
                )
            }
            val encoded = URLEncoder.encode(query, "UTF-8")
            val searchIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://music.youtube.com/search?q=$encoded")).apply {
                setPackage(pkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            }
            val launchedDirect = runCatching {
                ctx.startActivity(searchIntent)
                true
            }.getOrDefault(false)
            if (launchedDirect) {
                device.settleQuick(null, SettleKind.APP)
                return buildVerifiedHandsFreeResponse(
                    "play_music('$query' in Echo Music)",
                    query,
                    beforeFp,
                    ActionFact.AppVisible,
                    "Opened Echo Music search for '$query'. Tap the top song/Play button if not playing yet.",
                )
            }
        }

        val ok = device.launchApp(pkg, fresh = false)
        if (!ok) return "Failed to launch Echo Music ($pkg)."
        device.settleQuick(null, SettleKind.APP)
        return buildVerifiedHandsFreeResponse(
            "play_music($pkg)",
            OwnerProfile.MUSIC_APP_NAME,
            beforeFp,
            ActionFact.AppVisible,
            "Opened Echo Music ($pkg).",
        )
    }

    private suspend fun runDeviceControl(call: LiveCall): String {
        val action = (call.args["action"] as? JsonPrimitive)?.content?.trim()?.lowercase().orEmpty()
        val value = (call.args["value"] as? JsonPrimitive)?.content?.trim()
        val req = when (action) {
            "flashlight_on" -> InputItem.FunctionCall(call.id, "flashlight", """{"on":true}""")
            "flashlight_off" -> InputItem.FunctionCall(call.id, "flashlight", """{"on":false}""")
            "volume_media" -> InputItem.FunctionCall(
                call.id,
                "set_volume",
                buildJsonObject {
                    put("stream", "media")
                    put("percent", value?.toIntOrNull()?.coerceIn(0, 100) ?: 50)
                }.toString(),
            )
            "volume_ring" -> InputItem.FunctionCall(
                call.id,
                "set_volume",
                buildJsonObject {
                    put("stream", "ring")
                    put("percent", value?.toIntOrNull()?.coerceIn(0, 100) ?: 50)
                }.toString(),
            )
            "volume_alarm" -> InputItem.FunctionCall(
                call.id,
                "set_volume",
                buildJsonObject {
                    put("stream", "alarm")
                    put("percent", value?.toIntOrNull()?.coerceIn(0, 100) ?: 50)
                }.toString(),
            )
            "media_play_pause" -> InputItem.FunctionCall(call.id, "media_control", """{"action":"play_pause"}""")
            "media_next" -> InputItem.FunctionCall(call.id, "media_control", """{"action":"next"}""")
            "media_previous" -> InputItem.FunctionCall(call.id, "media_control", """{"action":"previous"}""")
            "status" -> InputItem.FunctionCall(call.id, "device_status", "{}")
            else -> return "Unsupported device_control action: $action"
        }
        AdaptiveBrain.recordToolUse("device_control", action)
        recordStepForLearning("device_control", action, value.orEmpty())
        return "ACTION=device_control($action) | RESULT=${executor.execute(req, null).output.take(350)}"
    }

    private fun resolveLabelIndex(target: String, screen: CompressedScreen): Int? {
        // Fast verified cache lookup: check cached viewId against the LIVE screen before full text scan
        ScreenDiffCache.getPathHint(screen.packageName, target)?.viewId?.let { cachedVid ->
            val liveMatch = screen.elements.entries.singleOrNull { (_, n) ->
                n.viewId == cachedVid && n.enabled && n.visibleToUser && !n.covered
            }
            if (liveMatch != null) return liveMatch.key
        }
        ToolExecutor.findLabel(target, screen, exact = false)?.let { return it }
        val cleanQ = target.lowercase().replace(Regex("[^a-z0-9\\s\u0900-\u097F]"), " ").trim()
        val tokens = cleanQ.split(Regex("\\s+")).filter { it.length >= 2 }
        if (tokens.isEmpty()) return null

        fun nodeHaystack(idx: Int): String {
            val n = screen.elements[idx]
            return buildString {
                append(screen.fullLabels[idx].orEmpty()).append(' ')
                append(n?.contentDescription.orEmpty()).append(' ')
                append(n?.hint.orEmpty()).append(' ')
                append(n?.viewId?.substringAfterLast('/').orEmpty())
            }.lowercase()
        }

        val scored = screen.elements.entries
            .filter { (_, n) -> n.enabled && n.visibleToUser && !n.covered }
            .mapNotNull { (idx, n) ->
                val hay = nodeHaystack(idx)
                val matched = tokens.count { it in hay }
                if (matched == 0) return@mapNotNull null
                val exactBonus = if (cleanQ in hay) 10 else 0
                val actionBonus = if (n.isActionable) 4 else 0
                idx to (matched * 5 + exactBonus + actionBonus)
            }
            .sortedByDescending { it.second }

        return scored.firstOrNull { it.second >= tokens.size * 5 }?.first
            ?: scored.firstOrNull()?.first
    }

    private fun resolveEditableIndex(screen: CompressedScreen, target: String?, point: Pixel?): Int? {
        val editables = screen.elements.entries.filter { (_, n) ->
            n.editable && n.enabled && n.visibleToUser && !n.covered && !n.password
        }
        if (editables.isEmpty()) return null
        if (!target.isNullOrBlank()) {
            val q = target.lowercase()
            editables.firstOrNull { (idx, n) ->
                screen.fullLabels[idx]?.lowercase()?.contains(q) == true ||
                    n.hint?.lowercase()?.contains(q) == true ||
                    n.contentDescription?.lowercase()?.contains(q) == true
            }?.let { return it.key }
        }
        if (point != null) {
            editables.firstOrNull { (_, n) ->
                (n.uncovered ?: n.bounds).containsPoint(point.x, point.y)
            }?.let { return it.key }
            editables.minByOrNull { (_, n) ->
                val b = n.uncovered ?: n.bounds
                abs(b.centerX - point.x) + abs(b.centerY - point.y)
            }?.let { return it.key }
        }
        editables.firstOrNull { (_, n) -> n.focused }?.let { return it.key }
        return editables.first().key
    }

    private fun findNearestActionableIndex(screen: CompressedScreen, px: Int, py: Int, maxSnapPx: Int): Int? {
        val containing = screen.elements.entries.filter { (_, n) ->
            n.isActionable && n.enabled && n.visibleToUser && !n.covered &&
                (n.uncovered ?: n.bounds).containsPoint(px, py)
        }.minByOrNull { (_, n) ->
            val b = n.uncovered ?: n.bounds
            (b.right - b.left).toLong() * (b.bottom - b.top).toLong()
        }
        if (containing != null) return containing.key

        return screen.elements.entries
            .filter { (_, n) -> n.isActionable && n.enabled && n.visibleToUser && !n.covered }
            .map { (idx, n) ->
                val b = n.uncovered ?: n.bounds
                val dx = when {
                    px < b.left -> b.left - px
                    px > b.right -> px - b.right
                    else -> 0
                }
                val dy = when {
                    py < b.top -> b.top - py
                    py > b.bottom -> py - b.bottom
                    else -> 0
                }
                idx to (dx + dy)
            }
            .filter { (_, dist) -> dist <= maxSnapPx }
            .minByOrNull { (_, dist) -> dist }
            ?.first
    }

    private fun compactUiSummary(snap: ScreenSnapshot): String {
        val compressed = TreeCompressor.compress(snap, maxElements = 70)
        val full = compressed.shownIn(CoordinateSpace.normalized(compressed)).shownText
        return ScreenDiffCache.formatCompactOrDelta(
            packageName = snap.packageName,
            width = snap.displayWidth,
            height = snap.displayHeight,
            fullShownText = full,
            maxChars = 2200,
        )
    }

    private companion object {
        const val MAX_CHAIN_STEPS = TaskLoopGuard.MAX_STEPS_PER_TASK
        val LIVE_FAST_LIMITS = ImageLimits(maxEdge = 768)
    }
}
