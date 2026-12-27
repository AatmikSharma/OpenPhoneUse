package com.phoneuse.live

import com.phoneuse.agent.ActionFact
import com.phoneuse.agent.DeviceController
import com.phoneuse.agent.GlobalAction
import com.phoneuse.agent.ToolExecutor
import com.phoneuse.agent.UserGate
import com.phoneuse.i18n.tr
import com.phoneuse.model.InputItem
import com.phoneuse.risk.RiskCategory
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
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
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
    val instructions = Channel<String>(1)
    val status = MutableStateFlow(tr("Connecting…", "연결 중…"))
    val proposal = MutableStateFlow<Proposal?>(null)
    val pointer = MutableStateFlow<Pixel?>(null)
    val level = MutableStateFlow(0f)
    val speaking = MutableStateFlow(false)
}

internal data class LiveStep(
    val request: InputItem.FunctionCall?,
    val preview: Proposal,
    val risk: String = "none",
)

/** Rebuild every argument locally. No user_authorized, submit, URIs, batches or arbitrary tool names. */
internal fun LiveCall.validate(control: Boolean, width: Int, height: Int): LiveStep? {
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
    val risk = (args["risk"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()?.lowercase() ?: "none"
    if (risk !in LIVE_RISKS) return null
    val risky = risk != "none"
    fun call(tool: String, body: JsonObjectBuilder.() -> Unit) =
        InputItem.FunctionCall(id, tool, buildJsonObject { body(); put("risk", risk) }.toString())
    return when (name) {
        "point", "tap", "type_text" -> {
            val p = point("") ?: return null
            if (name == "point") return LiveStep(null, Proposal("", p), "none")
            val text = if (name == "type_text") {
                (args["text"] as? JsonPrimitive)?.takeIf { it.isString }?.content
                    ?.takeIf { it.isNotBlank() && it.length <= 120 && it.none(Char::isISOControl) } ?: return null
            } else null
            val label = if (text == null) tr("Tap the marked spot?", "표시한 곳을 누를까요?")
            else tr("Replace field with “$text”?", "입력란을 ‘$text’로 바꿀까요?")
            LiveStep(call(name) { put("x", p.x); put("y", p.y); text?.let { put("text", it) } }, Proposal(label, p, risky = risky), risk)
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
            val dir = (args["direction"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()?.lowercase()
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
            val appName = (args["name"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()
                ?.takeIf { it.isNotBlank() && it.length <= 60 && it.none(Char::isISOControl) } ?: return null
            LiveStep(
                InputItem.FunctionCall(id, "open_app", buildJsonObject { put("name", appName) }.toString()),
                Proposal(tr("Open $appName?", "$appName 열까요?"), null),
                "none",
            )
        }
        "back" -> LiveStep(call("press_key") { put("key", "back") }, Proposal(tr("Go back?", "뒤로 갈까요?"), null), "none")
        "home" -> LiveStep(call("press_key") { put("key", "home") }, Proposal(tr("Go to Home?", "홈으로 갈까요?"), null), "none")
        "batch" -> {
            val actions = args["actions"] ?: return null
            LiveStep(InputItem.FunctionCall(id, "batch", buildJsonObject { put("actions", actions); put("risk", risk) }.toString()), Proposal(tr("Run quick steps?", "빠른 작업 실행할까요?"), null, risky = risky), risk)
        }
        else -> null
    }
}

internal class LiveScreen(
    private val device: DeviceController,
    private val panel: LivePanel,
    private val unlocked: () -> Boolean,
    private val covered: suspend (Pixel) -> Boolean,
) {
    // In confirm-steps mode (handsFree = false), normal approval never overrides a declared risk.
    // In hands-free mode (handsFree = true), payments/messages/deletions/security ALWAYS open a dedicated confirm card.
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
            val expected = approved ?: return false
            val fresh = device.confirmationSnapshot()
            currentCoroutineContext().ensureActive()
            return shareable(fresh) && expected == fresh
        }

        override suspend fun tap(x: Int, y: Int) =
            !covered(Pixel(x, y)) && stillApproved() && device.tap(x, y)

        override suspend fun setText(node: UiNode, text: String) =
            stillApproved() && device.setText(node, text)

        override suspend fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Long) =
            !covered(Pixel(x1, y1)) && stillApproved() && device.swipe(x1, y1, x2, y2, durationMs)

        override suspend fun globalAction(action: GlobalAction) =
            (action == GlobalAction.BACK || (panel.handsFree && action == GlobalAction.HOME)) &&
                device.canCaptureScreen() && stillApproved() && device.globalAction(action)
    }
    private val executor = ToolExecutor(guarded, gate, trustUserAuthorized = false, visionOnly = true)
    private var last: ScreenSnapshot? = null
    private val lock = Mutex()

    private fun privateNode(node: UiNode): Boolean =
        node.password || (node.editable && executor.protectedField(node)) || node.children.any(::privateNode)

    private fun shareable(s: ScreenSnapshot) = unlocked() && !panel.editing.value && !s.ownAppInFront && !s.ownAppVisible && !s.activeIsSystem &&
        !s.packageName.isNullOrBlank() && s.appRoots.isNotEmpty() && !s.truncated && s.roots.none(::privateNode)

    suspend fun frame(send: (ByteArray) -> Unit) = lock.withLock {
        val before = device.confirmationSnapshot()
        val jpeg = if (shareable(before)) device.screenshot()?.jpeg else null
        val after = if (jpeg != null) device.confirmationSnapshot() else null
        currentCoroutineContext().ensureActive()
        if (jpeg == null || after == null || !shareable(after) || before.packageName != after.packageName ||
            before.displayWidth != after.displayWidth || before.displayHeight != after.displayHeight) {
            last = null
            panel.pointer.value = null
            panel.status.value = if (before.ownAppInFront) tr("Open another app", "다른 앱을 열어 주세요")
            else tr("Screen paused", "화면 공유 대기")
        } else {
            send(jpeg)
            if (last != after) panel.pointer.value = null
            last = after.takeIf { before == after }
            panel.status.value = when {
                panel.control && panel.handsFree -> tr("HOPE Live · hands-free", "HOPE Live · 핸즈프리")
                panel.control -> tr("HOPE Live · ask to act", "HOPE Live · 승인 후 조작")
                else -> tr("HOPE Live · guide", "HOPE Live · 안내")
            }
        }
    }

    suspend fun perform(call: LiveCall): String = lock.withLock {
        val stale = "Screen unavailable or changed. Wait for a fresh frame."
        val screen = last ?: return stale
        val step = call.validate(panel.control, screen.displayWidth, screen.displayHeight) ?: return "Invalid request."
        val prompt = step.preview
        val points = listOfNotNull(prompt.start, prompt.end)
        if (points.any { covered(it) }) return "Live dock covers the target. Ask user to move it."
        if (device.confirmationSnapshot() != screen || !shareable(screen)) return stale
        if (step.request == null) {
            panel.pointer.value = prompt.start
            return "Highlighted only."
        }
        last = null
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
            // Brief visual marker for hands-free safe actions while ToolExecutor still enforces risk confirmations
            prompt.start?.let { panel.pointer.value = it }
        }

        currentCoroutineContext().ensureActive()
        approved = screen
        val result = try {
            executor.execute(step.request, TreeCompressor.compress(screen))
        } finally {
            approved = null
        }
        when (result.fact) {
            is ActionFact.Dispatched, is ActionFact.Checked -> "Dispatched. Verify on the next frame."
            else -> "Blocked or unverified. Do not retry. Leave this step to the user."
        }
    }
}
