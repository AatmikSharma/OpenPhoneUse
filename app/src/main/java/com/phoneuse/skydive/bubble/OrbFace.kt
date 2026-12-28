package com.phoneuse.skydive.bubble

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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.phoneuse.ui.glass.LiquidSpring
import com.phoneuse.ui.glass.OrbDeformation
import com.phoneuse.ui.theme.pu
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * HOPE's monochrome sci-fi dot-matrix sphere orb:
 * Organized 3D-projected rings of pure white/obsidian dots that pulse and ripple
 * cleanly during thinking, speaking, and asking—zero neon colors, zero scatter.
 */
@Composable
internal fun OrbFace(
    state: BubbleState,
    asking: Boolean,
    level: () -> Float,
    size: Dp,
    modifier: Modifier = Modifier,
    deformation: OrbDeformation = OrbDeformation.REST,
) {
    val dark = pu.dark
    val working = state.running && state.busy
    val active = state.voice || working || asking

    var timeMs by remember { mutableLongStateOf(0L) }
    var loud by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(active) {
        val start = withFrameMillis { it }
        while (true) {
            withFrameMillis { now ->
                timeMs = now - start
                val raw = if (state.voice) level().coerceIn(0f, 1f) else 0f
                loud = if (raw > loud) raw else loud + (raw - loud) * 0.16f
            }
        }
    }

    val sx by animateFloatAsState(deformation.scaleX, LiquidSpring.bouncy(), label = "orbDotSx")
    val sy by animateFloatAsState(deformation.scaleY, LiquidSpring.bouncy(), label = "orbDotSy")
    val dots = remember { buildSphereDots(rings = 9, perRingMax = 18) }

    Box(
        modifier
            .graphicsLayer {
                scaleX = sx
                scaleY = sy
                rotationZ = deformation.tiltDeg * 0.45f
            }
            .size(size)
            .clip(CircleShape)
            .background(
                Brush.radialGradient(
                    if (dark) listOf(Color(0xF0141417), Color(0xFA000000))
                    else listOf(Color(0xFAFFFFFF), Color(0xF0EAEAEF)),
                ),
            )
            .border(
                1.1.dp,
                Brush.linearGradient(
                    if (dark) listOf(Color.White.copy(alpha = 0.45f), Color.White.copy(alpha = 0.10f), Color.White.copy(alpha = 0.28f))
                    else listOf(Color.Black.copy(alpha = 0.28f), Color.Black.copy(alpha = 0.06f), Color.Black.copy(alpha = 0.18f)),
                ),
                CircleShape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val radius = this.size.minDimension * 0.42f
            val center = Offset(this.size.width * 0.5f, this.size.height * 0.5f)
            val t = timeMs / 1000f
            val dotInk = if (dark) Color.White else Color.Black

            for (dot in dots) {
                val latPhase = dot.lat * 3.0f
                val wave = when {
                    asking -> 0.5f + 0.5f * sin(t * 5.2f - latPhase)
                    state.voice -> 0.5f + 0.5f * sin(t * 7.2f - dot.lon * 2.0f) * (0.38f + loud * 1.45f)
                    working -> 0.5f + 0.5f * cos(t * 5.6f - latPhase - dot.lon)
                    else -> 0.5f + 0.5f * sin(t * 1.6f + latPhase) * 0.22f
                }.coerceIn(0f, 1f)

                val radialBreath = if (active) 1f + (wave - 0.5f) * (0.06f + loud * 0.14f) else 1f
                val px = center.x + dot.x * radius * radialBreath
                val py = center.y + dot.y * radius * radialBreath

                val depthScale = (0.50f + 0.50f * ((dot.z + 1f) * 0.5f)).coerceIn(0.42f, 1.05f)
                val dotRadius = (1.5f + wave * (if (active) 2.1f else 0.7f)) * depthScale
                val alpha = ((0.22f + 0.74f * wave) * depthScale).coerceIn(0.14f, 0.98f)
                drawCircle(color = dotInk.copy(alpha = alpha), radius = dotRadius, center = Offset(px, py))
            }
        }
    }
}

private data class SphereDot(val x: Float, val y: Float, val z: Float, val lat: Float, val lon: Float)

private fun buildSphereDots(rings: Int, perRingMax: Int): List<SphereDot> {
    val result = ArrayList<SphereDot>(rings * perRingMax)
    for (r in 1 until rings) {
        val v = r.toFloat() / rings.toFloat()
        val phi = (v * PI).toFloat()
        val sinPhi = sin(phi)
        val cosPhi = cos(phi)
        val count = (perRingMax * sinPhi).toInt().coerceAtLeast(4)
        for (i in 0 until count) {
            val theta = (2.0 * PI * i.toDouble() / count.toDouble()).toFloat()
            result.add(SphereDot(sinPhi * cos(theta), cosPhi, sinPhi * sin(theta), phi, theta))
        }
    }
    return result
}
