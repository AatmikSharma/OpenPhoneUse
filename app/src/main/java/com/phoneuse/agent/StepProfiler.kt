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

    /** Real recent per-step total latencies (ms) for HOPE's live HUD performance graph. */
    fun recentLatencies(limit: Int = 18): List<Long> = synchronized(lock) {
        current.takeLast(limit).map { it.totalMs.coerceAtLeast(1L) }
    }

    fun avgLatencyMs(): Long = synchronized(lock) {
        if (current.isEmpty()) 0L else current.map { it.totalMs }.average().roundToLong()
    }

    fun badgeText(): String = synchronized(lock) {
        val base = if (baseline.isNotEmpty()) " · base ${baseline.size}" else ""
        if (current.isEmpty()) "0 steps$base" else "${current.size} steps$base"
    }

    fun reportText(): String = synchronized(lock) {
        val sb = StringBuilder()
        sb.appendLine("=== HOPE Step Latency Profiler ===")
        val curStats = computeStats(current)
        val baseStats = computeStats(baseline)

        if (curStats == null && baseStats == null) {
            sb.appendLine("No steps recorded yet.")
            sb.appendLine("Run 3-5 device-control tasks, then come back here.")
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
