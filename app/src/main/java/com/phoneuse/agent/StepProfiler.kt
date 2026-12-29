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
 * Persists real on-device performance timings locally so all 4 Speed Foundation targets
 * and Before/After baseline deltas can be verified directly on Boss's Xiaomi Pad 6:
 * 1. Local commands (< 500 ms)
 * 2. Voice barge-in stop (< 300 ms)
 * 3. First spoken response (< 1,500 ms)
 * 4. Agent step latency (< 2,000 ms)
 */
object StepProfiler {
    private const val MAX_ENTRIES = 200
    private const val MAX_SPEED_SAMPLES = 100
    private const val CURRENT_FILE = "steps.tsv"
    private const val BASELINE_FILE = "baseline.tsv"
    private const val SPEED_FILE = "speed_targets.tsv"
    private const val BASELINE_SPEED_FILE = "baseline_speed_targets.tsv"

    const val TARGET_LOCAL_MS = 500L
    const val TARGET_BARGE_IN_MS = 300L
    const val TARGET_FIRST_SPEECH_MS = 1500L
    const val TARGET_STEP_MS = 2000L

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

    data class MetricSample(
        val timestampMs: Long,
        val kind: String, // "LOCAL", "BARGE_IN", "FIRST_SPEECH", "COLD_START"
        val label: String,
        val elapsedMs: Long,
    )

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
    private val speedSamples = ArrayList<MetricSample>()
    private val baselineSpeedSamples = ArrayList<MetricSample>()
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
            speedSamples.clear()
            baselineSpeedSamples.clear()
            current.addAll(load(File(dir, CURRENT_FILE)).takeLast(MAX_ENTRIES))
            baseline.addAll(load(File(dir, BASELINE_FILE)).takeLast(MAX_ENTRIES))
            speedSamples.addAll(loadSpeed(File(dir, SPEED_FILE)).takeLast(MAX_SPEED_SAMPLES))
            baselineSpeedSamples.addAll(loadSpeed(File(dir, BASELINE_SPEED_FILE)).takeLast(MAX_SPEED_SAMPLES))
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

    fun recordLocalCommand(command: String, elapsedMs: Long) = recordMetric("LOCAL", command, elapsedMs)
    fun recordBargeInStop(elapsedMs: Long) = recordMetric("BARGE_IN", "vad_flush", elapsedMs)
    fun recordFirstSpokenResponse(channel: String, elapsedMs: Long) = recordMetric("FIRST_SPEECH", channel, elapsedMs)
    fun recordColdStart(initMs: Long) = recordMetric("COLD_START", "app_boot", initMs)

    private fun recordMetric(kind: String, label: String, elapsedMs: Long) {
        if (!attached) return
        val sample = MetricSample(
            timestampMs = System.currentTimeMillis(),
            kind = kind,
            label = clean(label).take(32),
            elapsedMs = elapsedMs.coerceAtLeast(0L),
        )
        synchronized(lock) {
            speedSamples.add(sample)
            if (speedSamples.size > MAX_SPEED_SAMPLES) {
                speedSamples.subList(0, speedSamples.size - MAX_SPEED_SAMPLES).clear()
            }
            storageDir?.let { saveSpeed(File(it, SPEED_FILE), speedSamples) }
            _version.value += 1
        }
    }

    fun saveBaseline(): Int = synchronized(lock) {
        baseline.clear()
        baseline.addAll(current)
        baselineSpeedSamples.clear()
        baselineSpeedSamples.addAll(speedSamples)
        storageDir?.let {
            save(File(it, BASELINE_FILE), baseline)
            saveSpeed(File(it, BASELINE_SPEED_FILE), baselineSpeedSamples)
        }
        _version.value += 1
        baseline.size + baselineSpeedSamples.size
    }

    fun clearCurrent() = synchronized(lock) {
        current.clear()
        speedSamples.clear()
        storageDir?.let {
            runCatching { File(it, CURRENT_FILE).delete() }
            runCatching { File(it, SPEED_FILE).delete() }
        }
        _version.value += 1
    }

    fun clearBaseline() = synchronized(lock) {
        baseline.clear()
        baselineSpeedSamples.clear()
        storageDir?.let {
            runCatching { File(it, BASELINE_FILE).delete() }
            runCatching { File(it, BASELINE_SPEED_FILE).delete() }
        }
        _version.value += 1
    }

    fun recentLatencies(limit: Int = 18): List<Long> = synchronized(lock) {
        current.takeLast(limit).map { it.totalMs.coerceAtLeast(1L) }
    }

    fun avgLatencyMs(): Long = synchronized(lock) {
        if (current.isEmpty()) 0L else current.map { it.totalMs }.average().roundToLong()
    }

    fun avgMetricMs(kind: String): Long? = synchronized(lock) {
        val vals = speedSamples.filter { it.kind == kind }.map { it.elapsedMs }
        if (vals.isEmpty()) null else vals.average().roundToLong()
    }

    fun badgeText(): String = synchronized(lock) {
        val localCount = speedSamples.count { it.kind == "LOCAL" }
        val base = if (baseline.isNotEmpty() || baselineSpeedSamples.isNotEmpty()) " · base" else ""
        "${current.size} steps · ${localCount} local$base"
    }

    fun reportText(): String = synchronized(lock) {
        val sb = StringBuilder()
        sb.appendLine("=== HOPE Performance & Speed Targets ===")

        val localAvg = avgMetricLocked(speedSamples, "LOCAL")
        val bargeAvg = avgMetricLocked(speedSamples, "BARGE_IN")
        val speechAvg = avgMetricLocked(speedSamples, "FIRST_SPEECH")
        val bootAvg = avgMetricLocked(speedSamples, "COLD_START")
        val curStats = computeStats(current)
        val baseStats = computeStats(baseline)

        sb.appendLine()
        sb.appendLine("[Real On-Device Targets]")
        appendTargetLine(sb, "Local commands", localAvg, TARGET_LOCAL_MS, speedSamples.count { it.kind == "LOCAL" })
        appendTargetLine(sb, "Voice barge-in stop", bargeAvg, TARGET_BARGE_IN_MS, speedSamples.count { it.kind == "BARGE_IN" })
        appendTargetLine(sb, "First spoken reply", speechAvg, TARGET_FIRST_SPEECH_MS, speedSamples.count { it.kind == "FIRST_SPEECH" })
        appendTargetLine(sb, "Agent step (p50)", curStats?.p50TotalMs, TARGET_STEP_MS, curStats?.count ?: 0)
        if (bootAvg != null) {
            sb.appendLine("  Parallel boot init: ${bootAvg}ms (off main thread)")
        }

        if (curStats == null && baseStats == null && speedSamples.isEmpty()) {
            sb.appendLine()
            sb.appendLine("No real samples yet. Run local commands, Live barge-in, and agent tasks on your tablet to populate.")
            return sb.toString().trimEnd()
        }

        if (curStats != null) {
            sb.appendLine()
            sb.appendLine("[Current Agent Step Breakdown]")
            appendStats(sb, curStats)
        }

        if (baseStats != null) {
            sb.appendLine()
            sb.appendLine("[Saved Baseline (Before)]")
            appendStats(sb, baseStats)
        }

        val baseLocal = avgMetricLocked(baselineSpeedSamples, "LOCAL")
        val baseBarge = avgMetricLocked(baselineSpeedSamples, "BARGE_IN")
        val baseSpeech = avgMetricLocked(baselineSpeedSamples, "FIRST_SPEECH")
        if ((baseStats != null && curStats != null) || (baseLocal != null && localAvg != null) || (baseSpeech != null && speechAvg != null)) {
            sb.appendLine()
            sb.appendLine("[Before vs After Comparison]")
            if (baseLocal != null && localAvg != null) appendDelta(sb, "Local command", baseLocal, localAvg, "ms")
            if (baseBarge != null && bargeAvg != null) appendDelta(sb, "Barge-in stop", baseBarge, bargeAvg, "ms")
            if (baseSpeech != null && speechAvg != null) appendDelta(sb, "First speech", baseSpeech, speechAvg, "ms")
            if (baseStats != null && curStats != null) {
                appendDelta(sb, "Avg total/step", baseStats.avgTotalMs, curStats.avgTotalMs, "ms")
                appendDelta(sb, "Median (p50)", baseStats.p50TotalMs, curStats.p50TotalMs, "ms")
                appendDelta(sb, "Avg model", baseStats.avgModelMs, curStats.avgModelMs, "ms")
                appendDelta(sb, "Avg tool", baseStats.avgToolMs, curStats.avgToolMs, "ms")
                appendDelta(sb, "Avg settle", baseStats.avgSettleMs, curStats.avgSettleMs, "ms")
                appendDelta(sb, "Avg read", baseStats.avgReadMs, curStats.avgReadMs, "ms")
                appendDelta(sb, "Avg shot", baseStats.avgShotMs, curStats.avgShotMs, "ms")
                appendDelta(sb, "Avg screen", baseStats.avgScreenChars.toLong(), curStats.avgScreenChars.toLong(), "ch")
            }
        }

        if (current.isNotEmpty()) {
            val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)
            sb.appendLine()
            sb.appendLine("[Recent Steps (last ${minOf(12, current.size)})]")
            current.takeLast(12).forEach { e ->
                val ts = fmt.format(Date(e.timestampMs))
                val toolLabel = e.tools.ifEmpty { "answer" }
                val settleLabel = e.settle?.let { "($it)" } ?: ""
                sb.append("$ts #${e.step} tot=${e.totalMs}ms mod=${e.modelMs}ms ")
                e.firstByteMs?.let { sb.append("ttfb=${it}ms ") }
                if (e.isDeviceStep) {
                    sb.append("| $toolLabel ${e.toolMs}ms settle=${e.settleMs}ms$settleLabel read=${e.readMs}ms ")
                    if (e.shotMs > 0) sb.append("shot=${e.shotMs}ms ")
                    sb.append("scr=${e.screenChars}ch")
                }
                sb.appendLine()
            }
        }
        sb.toString().trimEnd()
    }

    private fun avgMetricLocked(pool: List<MetricSample>, kind: String): Long? {
        val vals = pool.filter { it.kind == kind }.map { it.elapsedMs }
        return if (vals.isEmpty()) null else vals.average().roundToLong()
    }

    private fun appendTargetLine(sb: StringBuilder, name: String, actualMs: Long?, targetMs: Long, n: Int) {
        if (actualMs == null || n == 0) {
            sb.appendLine("  $name: (no samples yet) | target < ${targetMs}ms")
        } else {
            val pass = if (actualMs <= targetMs) "PASS" else "OVER"
            sb.appendLine("  $name: ${actualMs}ms [$pass, target < ${targetMs}ms, n=$n]")
        }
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

    private fun saveSpeed(file: File, items: List<MetricSample>) {
        runCatching {
            file.bufferedWriter().use { out ->
                for (m in items) {
                    out.append(m.timestampMs.toString()).append('\t')
                    out.append(m.kind).append('\t')
                    out.append(clean(m.label)).append('\t')
                    out.append(m.elapsedMs.toString()).append('\n')
                }
            }
        }
    }

    private fun loadSpeed(file: File): List<MetricSample> {
        if (!file.isFile) return emptyList()
        val out = ArrayList<MetricSample>()
        runCatching {
            file.forEachLine { line ->
                val p = line.split('\t')
                if (p.size >= 4) {
                    val ts = p[0].toLongOrNull() ?: return@forEachLine
                    val ms = p[3].toLongOrNull() ?: return@forEachLine
                    out.add(MetricSample(ts, p[1], p[2], ms))
                }
            }
        }
        return out
    }
}
