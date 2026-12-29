package com.phoneuse.ui.glass

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.findViewTreeLifecycleOwner
import com.phoneuse.ui.theme.pu
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class CoreOrbState(val label: String) {
    IDLE("IDLE"),
    LISTENING("LISTENING"),
    THINKING("THINKING"),
    SPEAKING("SPEAKING"),
    ACTING("ACTING"),
    CONFIRMING("CONFIRMING"),
    ERROR("ERROR"),
}

/**
 * HOPE Spacecraft Instrument 3D Core Orb:
 * - Distinct kinematics for all 7 operational states (IDLE, LISTENING, THINKING, SPEAKING, ACTING, CONFIRMING, ERROR).
 * - Graphite shell + specular bevel + Amber signal illumination + Red warning ring on ERROR/CONFIRMING.
 * - Reacts smoothly to real mic/voice level and gentle device tilt.
 * - Pauses rendering automatically when backgrounded; honors Low-Power and Reduced-Motion modes.
 */
@Composable
fun HoloCoreOrb(
    size: Dp,
    voiceLevel: Float = 0f,
    speaking: Boolean = false,
    working: Boolean = false,
    asking: Boolean = false,
    modifier: Modifier = Modifier,
    deformation: OrbDeformation = OrbDeformation.REST,
    dense: Boolean = true,
    orbState: CoreOrbState? = null,
    tilt: DeviceTilt = DeviceTilt.ZERO,
) {
    val c = pu
    val dark = c.dark
    val gfx by GraphicsSettings.state.collectAsState()
    val view = LocalView.current
    val lifecycleOwner = remember(view) { view.findViewTreeLifecycleOwner() }
    var resumed by remember { mutableStateOf(true) }

    DisposableEffect(lifecycleOwner) {
        if (lifecycleOwner == null) return@DisposableEffect onDispose {}
        val obs = LifecycleEventObserver { _, ev ->
            when (ev) {
                Lifecycle.Event.ON_RESUME -> resumed = true
                Lifecycle.Event.ON_PAUSE -> resumed = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    val resolvedState = orbState ?: when {
        asking -> CoreOrbState.CONFIRMING
        working -> CoreOrbState.ACTING
        speaking -> CoreOrbState.SPEAKING
        voiceLevel > 0.08f -> CoreOrbState.LISTENING
        else -> CoreOrbState.IDLE
    }

    var timeMs by remember { mutableLongStateOf(0L) }
    var smoothLoud by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(resumed, gfx.lowPowerMode, gfx.reducedMotion) {
        if (!resumed || gfx.reducedMotion) return@LaunchedEffect
        val start = withFrameMillis { it } - timeMs
        while (true) {
            withFrameMillis { now ->
                timeMs = now - start
                val target = voiceLevel.coerceIn(0f, 1f)
                smoothLoud = if (target > smoothLoud) target else smoothLoud + (target - smoothLoud) * 0.18f
            }
            if (gfx.lowPowerMode) delay(48) // ~20fps in low-power mode
        }
    }

    val sx by animateFloatAsState(deformation.scaleX, LiquidSpring.bouncy(), label = "holoSx")
    val sy by animateFloatAsState(deformation.scaleY, LiquidSpring.bouncy(), label = "holoSy")

    val effectiveDense = dense && !gfx.lowPowerMode
    val lattice = remember(effectiveDense) {
        buildHoloLattice(
            rings = if (effectiveDense) 10 else 6,
            perRingMax = if (effectiveDense) 20 else 12,
        )
    }

    val neutralInk = if (dark) Color(0xFFE8EBF0) else Color(0xFF181B22)
    val signalColor = when (resolvedState) {
        CoreOrbState.ERROR -> c.danger
        CoreOrbState.CONFIRMING -> c.danger
        CoreOrbState.LISTENING, CoreOrbState.SPEAKING, CoreOrbState.ACTING, CoreOrbState.THINKING -> c.accent
        CoreOrbState.IDLE -> neutralInk
    }

    val bgBrush = remember(dark) {
        if (dark) {
            Brush.radialGradient(listOf(Color(0xFF1B1F27), Color(0xFF0E1014), Color(0xFF060709)))
        } else {
            Brush.radialGradient(listOf(Color(0xFFFFFFFF), Color(0xFFECEEF2), Color(0xFFDDE1E8)))
        }
    }
    val rimBrush = remember(dark, resolvedState) {
        val highlight = when (resolvedState) {
            CoreOrbState.ERROR, CoreOrbState.CONFIRMING -> c.danger.copy(alpha = 0.72f)
            CoreOrbState.IDLE -> (if (dark) Color.White else Color.Black).copy(alpha = 0.34f)
            else -> c.accent.copy(alpha = 0.68f)
        }
        Brush.linearGradient(
            listOf(highlight, Color.Transparent, (if (dark) Color.Black else Color.DarkGray).copy(alpha = 0.55f)),
        )
    }

    Box(
        modifier
            .graphicsLayer {
                scaleX = sx
                scaleY = sy
                rotationZ = deformation.tiltDeg * 0.35f
                if (!gfx.reducedMotion && !gfx.lowPowerMode) {
                    rotationX = (tilt.pitch * -6f).coerceIn(-7f, 7f)
                    rotationY = (tilt.roll * 6f).coerceIn(-7f, 7f)
                    cameraDistance = 14f * density
                }
            }
            .size(size)
            .clip(CircleShape)
            .background(bgBrush)
            .border(1.3.dp, rimBrush, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = this.size.width
            val h = this.size.height
            val cx = w * 0.5f + tilt.roll * w * 0.03f
            val cy = h * 0.5f + tilt.pitch * h * 0.03f
            val baseR = this.size.minDimension * 0.43f
            val t = if (gfx.reducedMotion) 0f else timeMs / 1000f

            val (speed, ringTilt, pulseAmp) = when (resolvedState) {
                CoreOrbState.IDLE -> Triple(0.38f, 0.30f, 0.03f)
                CoreOrbState.LISTENING -> Triple(0.95f + smoothLoud * 1.2f, 0.38f, 0.10f + smoothLoud * 0.16f)
                CoreOrbState.THINKING -> Triple(1.55f, 0.48f, 0.07f)
                CoreOrbState.SPEAKING -> Triple(1.25f + smoothLoud * 1.4f, 0.34f, 0.11f + smoothLoud * 0.18f)
                CoreOrbState.ACTING -> Triple(2.05f, 0.52f, 0.09f)
                CoreOrbState.CONFIRMING -> Triple(0.85f, 0.26f, 0.12f)
                CoreOrbState.ERROR -> Triple(2.40f, 0.18f, 0.14f)
            }

            // 1. Calibrated core luminance (strictly Amber for active states, Red for confirm/error, neutral for idle)
            val coreR = baseR * (0.30f + pulseAmp * sin(t * 3.8f * speed))
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        signalColor.copy(alpha = if (resolvedState == CoreOrbState.IDLE) 0.42f else 0.78f),
                        signalColor.copy(alpha = 0.18f),
                        Color.Transparent,
                    ),
                    center = Offset(cx, cy),
                    radius = coreR * 2.15f,
                ),
                radius = coreR * 2.15f,
                center = Offset(cx, cy),
            )

            // 2. Machined outer gyroscope bezel segments
            val outerStroke = (baseR * 0.025f).coerceIn(1.0f, 2.5f)
            val outerRect = Size(baseR * 1.94f, baseR * 1.94f)
            val outerTL = Offset(cx - outerRect.width / 2f, cy - outerRect.height / 2f)
            val rotOuter = (t * 20f * speed) % 360f
            for (seg in 0 until 6) {
                val startAng = rotOuter + seg * 60f
                val segColor = if (seg == 0 && resolvedState != CoreOrbState.IDLE) signalColor else neutralInk
                drawArc(
                    color = segColor.copy(alpha = if (seg % 2 == 0) 0.52f else 0.20f),
                    startAngle = startAng,
                    sweepAngle = if (seg % 2 == 0) 34f else 16f,
                    useCenter = false,
                    topLeft = outerTL,
                    size = outerRect,
                    style = Stroke(width = outerStroke, cap = StrokeCap.Round),
                )
            }

            // 3. Dual orbital precision rings (state-specific kinematics)
            val band1Angle = (t * 32f * speed) % 360f
            val band2Angle = (-t * 24f * speed + 62f) % 360f
            withTransform({ rotate(degrees = band1Angle, pivot = Offset(cx, cy)) }) {
                val rx = baseR * 0.86f
                val ry = baseR * (ringTilt + 0.06f * sin(t * 2.0f))
                drawArc(
                    color = signalColor.copy(alpha = 0.62f),
                    startAngle = 0f,
                    sweepAngle = if (resolvedState == CoreOrbState.THINKING) 140f else 205f,
                    useCenter = false,
                    topLeft = Offset(cx - rx, cy - ry),
                    size = Size(rx * 2f, ry * 2f),
                    style = Stroke(width = (baseR * 0.030f).coerceIn(1.1f, 2.8f), cap = StrokeCap.Round),
                )
            }
            withTransform({ rotate(degrees = band2Angle, pivot = Offset(cx, cy)) }) {
                val rx = baseR * 0.70f
                val ry = baseR * (ringTilt * 0.85f + 0.05f * cos(t * 2.3f))
                drawArc(
                    color = neutralInk.copy(alpha = 0.44f),
                    startAngle = 35f,
                    sweepAngle = 175f,
                    useCenter = false,
                    topLeft = Offset(cx - rx, cy - ry),
                    size = Size(rx * 2f, ry * 2f),
                    style = Stroke(width = (baseR * 0.022f).coerceIn(0.9f, 2.2f), cap = StrokeCap.Round),
                )
            }

            // 4. 3D rotating spherical lattice + perspective projection
            val yaw = t * 0.68f * speed + tilt.roll * 0.45f
            val pitch = 0.36f + tilt.pitch * 0.35f + 0.12f * sin(t * 0.55f)
            val cosY = cos(yaw); val sinY = sin(yaw)
            val cosP = cos(pitch); val sinP = sin(pitch)

            var prevFront: Offset? = null
            for (pt in lattice) {
                val x1 = pt.x * cosY - pt.z * sinY
                val z1 = pt.x * sinY + pt.z * cosY
                val y2 = pt.y * cosP - z1 * sinP
                val z2 = pt.y * sinP + z1 * cosP

                val wave = 0.5f + 0.5f * sin(t * 5.0f * speed - pt.lat * 3.0f - pt.lon * 2.0f)
                val radialPulse = 1f + (wave - 0.5f) * (0.04f + pulseAmp)
                val perspective = 1f / (1.88f - z2 * 0.52f)
                val px = cx + x1 * baseR * 0.94f * radialPulse * perspective * 1.38f
                val py = cy + y2 * baseR * 0.94f * radialPulse * perspective * 1.38f

                val depth = ((z2 + 1f) * 0.5f).coerceIn(0f, 1f)
                val dotR = (baseR * 0.019f).coerceIn(0.8f, 2.3f) * (0.45f + 0.85f * depth)
                val alpha = (0.14f + 0.78f * depth * (0.58f + 0.42f * wave)).coerceIn(0.08f, 0.94f)
                val pos = Offset(px, py)

                if (effectiveDense && depth > 0.64f && prevFront != null) {
                    val dx = pos.x - prevFront.x
                    val dy = pos.y - prevFront.y
                    if (dx * dx + dy * dy < (baseR * 0.25f) * (baseR * 0.25f)) {
                        drawLine(neutralInk.copy(alpha = alpha * 0.24f), prevFront, pos, strokeWidth = (baseR * 0.010f).coerceIn(0.5f, 1.1f))
                    }
                }
                if (depth > 0.64f) prevFront = pos else prevFront = null

                val ptColor = if (depth > 0.78f && resolvedState != CoreOrbState.IDLE) signalColor else neutralInk
                drawCircle(color = ptColor.copy(alpha = alpha), radius = dotR, center = pos)
            }

            // 5. Core precision aperture ring & solid center indicator
            val coreRingR = baseR * (0.22f + smoothLoud * 0.06f)
            drawCircle(
                color = signalColor.copy(alpha = 0.85f),
                radius = coreRingR,
                center = Offset(cx, cy),
                style = Stroke(width = (baseR * 0.022f).coerceIn(0.9f, 2.2f)),
            )
            drawCircle(
                color = signalColor.copy(alpha = 0.95f),
                radius = coreRingR * (0.38f + 0.12f * sin(t * 5.2f)),
                center = Offset(cx, cy),
            )
        }
    }
}

private data class HoloNode(val x: Float, val y: Float, val z: Float, val lat: Float, val lon: Float)

private fun buildHoloLattice(rings: Int, perRingMax: Int): List<HoloNode> {
    val result = ArrayList<HoloNode>(rings * perRingMax)
    for (r in 1 until rings) {
        val phi = (r.toFloat() / rings.toFloat() * PI).toFloat()
        val sp = sin(phi)
        val cp = cos(phi)
        val count = (perRingMax * sp).toInt().coerceAtLeast(5)
        for (i in 0 until count) {
            val theta = (2.0 * PI * i.toDouble() / count.toDouble()).toFloat()
            result.add(HoloNode(sp * cos(theta), cp, sp * sin(theta), phi, theta))
        }
    }
    return result
}
