package com.phoneuse.live

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.phoneuse.agent.ActionFact
import com.phoneuse.agent.AdaptiveBrain
import com.phoneuse.agent.DeviceController
import com.phoneuse.agent.GlobalAction
import com.phoneuse.agent.OwnerProfile
import com.phoneuse.agent.PhoneAccess
import com.phoneuse.agent.SettleKind
import com.phoneuse.agent.ToolExecutor
import com.phoneuse.agent.UserGate
import com.phoneuse.agent.resolveRevancedMusicPackage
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
) {
    val mic = MutableStateFlow(true)
    val editing = MutableStateFlow(false)
    val instructions = Channel<String>(16)
    val status = MutableStateFlow(tr("Connecting…", "연결 중…"))
    val proposal = MutableStateFlow<Proposal?>(null)
    val pointer = MutableStateFlow<Pixel?>(null)
    val level = MutableStateFlow(0f)
    val speaking = MutableStateFlow(false)
    val stepCount = MutableStateFlow(0)
    val activeApp = MutableStateFlow("")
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
) {
    // Confirm-steps mode (handsFree = false): normal approval never overrides declared risk.
    // Autonomous hands-free mode (handsFree = true): money/send/delete/security ALWAYS open a red confirm card.
    private val gate = object : UserGate {
        override suspend fun confirm(category: RiskCategory, summary: String): Boolean {
            if (!panel.handsFree) return false
            val title = when (category) {
                RiskCategory.MONEY -> tr("Confirm payment: $summary", "결제 확인: $summary")
                RiskCategory.SEND -> tr("Confirm sending: $summary", "전송 확인: $summary")
                RiskCategory.DELETE -> tr("Confirm delete: $summary", "삭제 확인: $summary")
                RiskCategory.SECURITY -> tr("Confirm security action: $summary", "보안 확인: $summary")
                RiskCategory.CHANGE -> tr("Confirm change: $summary", "변경 확인: $summary")
            }
            val prompt = Proposal(title, start = null, risky = true)
            panel.proposal.value = prompt
            return try {
                withTimeoutOrNull(20_000) { prompt.decision.await() } == true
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

        override suspend fun longPress(x: Int, y: Int) =
            panel.handsFree && !covered(Pixel(x, y)) && stillApproved() && device.longPress(x, y)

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

    // Multi-step goal & mistake-correction state (hands-free mode)
    private var activeSteps: Int = 0
    private val stepTrail = ArrayList<String>()
    private var lastMissedApp: String? = null
    private var lastMissedHint: String? = null

    fun resetGoalState() {
        activeSteps = 0
        stepTrail.clear()
        panel.stepCount.value = 0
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
        if (!unlocked()) return "Device is locked."

        // --- Autonomous Hands-Free Tools (portrait/landscape accurate + verified + multi-step) ---
        if (panel.control && panel.handsFree) {
            when (call.name) {
                "learn_preference" -> {
                    val note = (call.args["note"] as? JsonPrimitive)?.content?.trim().orEmpty()
                    return if (AdaptiveBrain.learnPreference(note)) "SAVED_PREFERENCE: $note" else "Preference note was empty."
                }
                "mark_goal_complete" -> {
                    val goal = (call.args["goal"] as? JsonPrimitive)?.content?.trim().orEmpty()
                    val summary = (call.args["summary"] as? JsonPrimitive)?.content?.trim().orEmpty()
                    val curApp = (last ?: device.snapshot()).packageName?.substringAfterLast('.').orEmpty()
                    if (goal.isNotBlank() && stepTrail.isNotEmpty()) {
                        AdaptiveBrain.recordTaskRecipe(curApp, goal, stepTrail.takeLast(6).joinToString(" -> "))
                    }
                    resetGoalState()
                    return "GOAL_COMPLETE_RECORDED. Report honestly to Boss: $summary"
                }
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
            return buildVerifiedHandsFreeResponse(call.name, detail, beforeFp, result.fact, result.output)
        }

        return when (result.fact) {
            is ActionFact.Dispatched, is ActionFact.Checked -> "Dispatched. Verify on the next frame."
            else -> "Blocked or unverified. Do not retry. Leave this step to the user."
        }
    }

    /**
     * Accessibility-first tap_target: resolves the exact live UiNode index by visible label
     * (works identically in portrait & landscape with zero pixel-scaling drift!).
     */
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
        val result = try {
            executor.execute(req, compressed)
        } finally {
            approved = null
        }
        val matchedLabel = compressed.labels[idx] ?: target
        AdaptiveBrain.recordToolUse("tap_target", matchedLabel)
        return buildVerifiedHandsFreeResponse("tap_target($matchedLabel)", matchedLabel, beforeFp, result.fact, result.output, usedLabel = matchedLabel)
    }

    /**
     * Label/active-editor-aware typing in hands-free mode: resolves the real editable UiNode index
     * so ToolExecutor.execute("type_text", {"index": ...}) works 100% reliably with submit=true!
     */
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
        return buildVerifiedHandsFreeResponse("type_in_field('$text')", text.take(24), beforeFp, result.fact, result.output)
    }

    /**
     * Orientation-safe tap / long_press / type_text in hands-free mode:
     * Always reads the live snapshot's real displayWidth x displayHeight (portrait OR landscape),
     * and magnetically snaps taps onto matching Accessibility nodes so small controls never miss.
     */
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
        } else {
            // Magnetic Accessibility node snap: hits the exact live node in portrait OR landscape!
            val snappedIdx = findNearestActionableIndex(compressed, px, py, maxSnapPx = 36)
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
        return buildVerifiedHandsFreeResponse("${call.name}($detail)", detail, beforeFp, result.fact, result.output)
    }

    /**
     * Ground-truth verification + multi-step continuation + automatic mistake-correction learning.
     * Prevents HOPE from ever lying about a missed tap or stopping prematurely after 1 step.
     */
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

        activeSteps = (activeSteps + 1).coerceAtMost(MAX_CHAIN_STEPS)
        panel.stepCount.value = activeSteps

        val curPkg = afterSnap.packageName?.substringAfterLast('.').orEmpty()
        if (okFact && screenChanged) {
            stepTrail.add(actionDesc)
            if (stepTrail.size > 12) stepTrail.removeAt(0)
            // If an earlier tap in this app missed and this label-based tap succeeded, learn the fix!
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

    /**
     * Dedicated 1-shot YouTube Music ReVanced launcher + direct song search.
     * Strictly resolves ReVanced YT Music and NEVER opens Spotify or any other music player.
     */
    private suspend fun playMusicRevanced(query: String): String {
        val apps = device.installedApps()
        val pkg = resolveRevancedMusicPackage(apps)
            ?: return "YouTube Music ReVanced was not found in installed apps. Use list_apps to check its exact package."
        val beforeFp = ScreenFingerprint.of(last ?: device.snapshot())
        AdaptiveBrain.recordToolUse("play_music", OwnerProfile.MUSIC_APP_NAME)
        lastFrameRevision = -1L

        val ctx = appContext
        if (query.isNotBlank() && ctx != null) {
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
                    "play_music('$query' in YouTube Music ReVanced)",
                    query,
                    beforeFp,
                    ActionFact.AppVisible,
                    "Opened YouTube Music ReVanced search for '$query'. Tap the top song/Play button if not playing yet.",
                )
            }
        }

        val ok = device.launchApp(pkg, fresh = false)
        if (!ok) return "Failed to launch YouTube Music ReVanced ($pkg)."
        device.settleQuick(null, SettleKind.APP)
        return buildVerifiedHandsFreeResponse(
            "play_music($pkg)",
            OwnerProfile.MUSIC_APP_NAME,
            beforeFp,
            ActionFact.AppVisible,
            "Opened YouTube Music ReVanced ($pkg).",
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
            "media_play_pause" -> InputItem.FunctionCall(call.id, "media_control", """{"action":"play_pause"}""")
            "media_next" -> InputItem.FunctionCall(call.id, "media_control", """{"action":"next"}""")
            "media_previous" -> InputItem.FunctionCall(call.id, "media_control", """{"action":"previous"}""")
            "status" -> InputItem.FunctionCall(call.id, "device_status", "{}")
            else -> return "Unsupported device_control action: $action"
        }
        AdaptiveBrain.recordToolUse("device_control", action)
        return "ACTION=device_control($action) | RESULT=${executor.execute(req, null).output.take(350)}"
    }

    private fun resolveLabelIndex(target: String, screen: CompressedScreen): Int? {
        ToolExecutor.findLabel(target, screen, exact = false)?.let { return it }
        val tokens = target.lowercase().split(Regex("\\s+")).filter { it.length >= 2 }
        if (tokens.isEmpty()) return null
        return screen.fullLabels.entries
            .filter { (_, lbl) ->
                val l = lbl.lowercase()
                tokens.all { it in l }
            }
            .sortedBy { screen.elements[it.key]?.isActionable != true }
            .firstOrNull()?.key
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
        // 1. Smallest actionable node whose bounds directly contain (px, py)
        val containing = screen.elements.entries.filter { (_, n) ->
            n.isActionable && n.enabled && n.visibleToUser && !n.covered &&
                (n.uncovered ?: n.bounds).containsPoint(px, py)
        }.minByOrNull { (_, n) ->
            val b = n.uncovered ?: n.bounds
            (b.right - b.left).toLong() * (b.bottom - b.top).toLong()
        }
        if (containing != null) return containing.key

        // 2. Otherwise nearest actionable node within maxSnapPx of its bounds edge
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
        val compressed = TreeCompressor.compress(snap, maxElements = 75)
        return compressed.shownIn(CoordinateSpace.normalized(compressed)).shownText.take(2600)
    }

    private companion object {
        const val MAX_CHAIN_STEPS = 12
        val LIVE_FAST_LIMITS = ImageLimits(maxEdge = 768)
    }
}
