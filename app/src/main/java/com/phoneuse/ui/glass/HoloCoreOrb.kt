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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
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
import com.phoneuse.ui.theme.pu
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * HOPE's 3D Monochrome Holographic Core Orb:
 * Multi-axis rotating 3D spherical lattice, segmented orbital gyroscope rings,
 * filigree telemetry arcs, and a live voice-reactive luminous inner core—
 * strictly rendered in pure Black & White monochrome (zero neon colors, zero blur).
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
) {
    val dark = pu.dark
    var timeMs by remember { mutableLongStateOf(0L) }
    var smoothLoud by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(Unit) {
        val start = withFrameMillis { it }
        while (true) {
            withFrameMillis { now ->
                timeMs = now - start
                val target = voiceLevel.coerceIn(0f, 1f)
                smoothLoud = if (target > smoothLoud) target else smoothLoud + (target - smoothLoud) * 0.16f
            }
        }
    }

    val sx by animateFloatAsState(deformation.scaleX, LiquidSpring.bouncy(), label = "holoSx")
    val sy by animateFloatAsState(deformation.scaleY, LiquidSpring.bouncy(), label = "holoSy")

    val lattice = remember(dense) {
        buildHoloLattice(
            rings = if (dense) 11 else 7,
            perRingMax = if (dense) 22 else 14,
        )
    }

    val ink = if (dark) Color.White else Color.Black
    val bgBrush = remember(dark) {
        if (dark) {
            Brush.radialGradient(listOf(Color(0xFF141418), Color(0xFF060608), Color(0xFF000000)))
        } else {
            Brush.radialGradient(listOf(Color(0xFFFFFFFF), Color(0xFFF2F2F5), Color(0xFFE6E6EC)))
        }
    }
    val rimBrush = remember(dark) {
        if (dark) {
            Brush.linearGradient(listOf(Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0.10f), Color.White.copy(alpha = 0.34f)))
        } else {
            Brush.linearGradient(listOf(Color.Black.copy(alpha = 0.36f), Color.Black.copy(alpha = 0.08f), Color.Black.copy(alpha = 0.24f)))
        }
    }

    Box(
        modifier
            .graphicsLayer {
                scaleX = sx
                scaleY = sy
                rotationZ = deformation.tiltDeg * 0.4f
            }
            .size(size)
            .clip(CircleShape)
            .background(bgBrush)
            .border(1.1.dp, rimBrush, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = this.size.width
            val h = this.size.height
            val cx = w * 0.5f
            val cy = h * 0.5f
            val baseR = this.size.minDimension * 0.44f
            val t = timeMs / 1000f
            val speed = when {
                working -> 1.85f
                speaking -> 1.45f + smoothLoud * 1.1f
                asking -> 1.25f
                else -> 0.55f
            }
            val energy = (0.25f + smoothLoud * 0.75f + (if (working || speaking) 0.22f else 0f)).coerceIn(0.2f, 1f)

            // 1. Radiant inner holographic nucleus halo
            val coreR = baseR * (0.34f + 0.10f * sin(t * 3.4f * speed) + smoothLoud * 0.14f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        ink.copy(alpha = (0.72f * energy).coerceAtMost(0.92f)),
                        ink.copy(alpha = 0.26f * energy),
                        ink.copy(alpha = 0.05f),
                        Color.Transparent,
                    ),
                    center = Offset(cx, cy),
                    radius = coreR * 2.1f,
                ),
                radius = coreR * 2.1f,
                center = Offset(cx, cy),
            )

            // 2. Outer segmented orbital gyroscope ring (slow counter-rotation)
            val outerStroke = (baseR * 0.024f).coerceIn(0.9f, 2.4f)
            val outerRect = Size(baseR * 1.94f, baseR * 1.94f)
            val outerTL = Offset(cx - outerRect.width / 2f, cy - outerRect.height / 2f)
            val rotOuter = (t * 22f * speed) % 360f
            for (seg in 0 until 6) {
                val startAng = rotOuter + seg * 60f
                drawArc(
                    color = ink.copy(alpha = if (seg % 2 == 0) 0.48f else 0.22f),
                    startAngle = startAng,
                    sweepAngle = if (seg % 2 == 0) 36f else 18f,
                    useCenter = false,
                    topLeft = outerTL,
                    size = outerRect,
                    style = Stroke(width = outerStroke, cap = StrokeCap.Round),
                )
            }

            // 3. Two tilted 3D elliptical orbital energy bands (Cyber-Frame gyroscope effect)
            val band1Angle = (t * 34f * speed) % 360f
            val band2Angle = (-t * 26f * speed + 58f) % 360f
            withTransform({ rotate(degrees = band1Angle, pivot = Offset(cx, cy)) }) {
                val rx = baseR * 0.88f
                val ry = baseR * (0.34f + 0.08f * sin(t * 2.1f))
                drawArc(
                    color = ink.copy(alpha = 0.52f * energy),
                    startAngle = 0f,
                    sweepAngle = 210f,
                    useCenter = false,
                    topLeft = Offset(cx - rx, cy - ry),
                    size = Size(rx * 2f, ry * 2f),
                    style = Stroke(width = (baseR * 0.032f).coerceIn(1.1f, 3.0f), cap = StrokeCap.Round),
                )
                drawArc(
                    color = ink.copy(alpha = 0.22f),
                    startAngle = 225f,
                    sweepAngle = 110f,
                    useCenter = false,
                    topLeft = Offset(cx - rx, cy - ry),
                    size = Size(rx * 2f, ry * 2f),
                    style = Stroke(width = (baseR * 0.016f).coerceIn(0.7f, 1.6f), cap = StrokeCap.Round),
                )
            }
            withTransform({ rotate(degrees = band2Angle, pivot = Offset(cx, cy)) }) {
                val rx = baseR * 0.72f
                val ry = baseR * (0.28f + 0.07f * cos(t * 2.5f))
                drawArc(
                    color = ink.copy(alpha = 0.44f * energy),
                    startAngle = 40f,
                    sweepAngle = 175f,
                    useCenter = false,
                    topLeft = Offset(cx - rx, cy - ry),
                    size = Size(rx * 2f, ry * 2f),
                    style = Stroke(width = (baseR * 0.026f).coerceIn(1.0f, 2.5f), cap = StrokeCap.Round),
                )
            }

            // 4. 3D rotating spherical particle & filament lattice (Cyber Frame shell)
            val yaw = t * 0.72f * speed
            val pitch = 0.38f + 0.18f * sin(t * 0.6f)
            val cosY = cos(yaw); val sinY = sin(yaw)
            val cosP = cos(pitch); val sinP = sin(pitch)

            var prevFront: Offset? = null
            for (pt in lattice) {
                // Rotate in 3D (Y then X)
                val x1 = pt.x * cosY - pt.z * sinY
                val z1 = pt.x * sinY + pt.z * cosY
                val y2 = pt.y * cosP - z1 * sinP
                val z2 = pt.y * sinP + z1 * cosP

                val wave = 0.5f + 0.5f * sin(t * 5.4f * speed - pt.lat * 3.2f - pt.lon * 2.0f)
                val radialPulse = 1f + (wave - 0.5f) * (0.06f + smoothLoud * 0.16f)
                val perspective = 1f / (1.85f - z2 * 0.55f)
                val px = cx + x1 * baseR * 0.96f * radialPulse * perspective * 1.38f
                val py = cy + y2 * baseR * 0.96f * radialPulse * perspective * 1.38f

                val depth = ((z2 + 1f) * 0.5f).coerceIn(0f, 1f)
                val dotR = (baseR * 0.020f).coerceIn(0.8f, 2.4f) * (0.45f + 0.85f * depth) * (0.82f + 0.42f * wave)
                val alpha = ((0.14f + 0.80f * depth * (0.55f + 0.45f * wave)) * (0.75f + 0.25f * energy)).coerceIn(0.08f, 0.96f)
                val pos = Offset(px, py)

                // Subtle filament connections between adjacent front-hemisphere nodes
                if (dense && depth > 0.62f && prevFront != null) {
                    val dx = pos.x - prevFront.x
                    val dy = pos.y - prevFront.y
                    if (dx * dx + dy * dy < (baseR * 0.26f) * (baseR * 0.26f)) {
                        drawLine(ink.copy(alpha = alpha * 0.28f), prevFront, pos, strokeWidth = (baseR * 0.011f).coerceIn(0.5f, 1.2f))
                    }
                }
                if (depth > 0.62f) prevFront = pos else prevFront = null

                drawCircle(color = ink.copy(alpha = alpha), radius = dotR, center = pos)
            }

            // 5. Crisp geometric core ring + luminous nucleus center
            val coreRingR = baseR * (0.24f + smoothLoud * 0.06f)
            drawCircle(
                color = ink.copy(alpha = 0.78f),
                radius = coreRingR,
                center = Offset(cx, cy),
                style = Stroke(width = (baseR * 0.022f).coerceIn(0.9f, 2.2f)),
            )
            drawCircle(
                color = ink.copy(alpha = 0.92f),
                radius = coreRingR * (0.44f + 0.14f * sin(t * 6f)),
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
