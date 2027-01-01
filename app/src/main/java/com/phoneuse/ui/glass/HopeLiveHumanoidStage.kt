package com.phoneuse.ui.glass

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phoneuse.ui.theme.PuMono
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * HOPE v21 In-App Live Mode Holographic Humanoid Stage (matching 19s Video 3 + 48s Video 1 Orb).
 * Strictly rendered inside the app when entering Live Mode — never affects external overlays.
 * Hardware-accelerated 120 FPS Compose Canvas with ECO/STILL freeze compliance.
 */
@Composable
fun HopeLiveHumanoidStage(
    audioLevel: Float,
    statusText: String,
    onStartLiveSession: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val graphics by GraphicsSettings.state.collectAsState()
    val frozen = graphics.reducedMotion || graphics.lowPowerMode

    var bootTarget by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) { bootTarget = 1f }
    val assembleProgress by animateFloatAsState(
        targetValue = if (frozen) 1f else bootTarget,
        animationSpec = tween(durationMillis = if (frozen) 0 else 1500),
        label = "humanoid_boot",
    )

    val phase = if (frozen) 0.4f else {
        val tr = rememberInfiniteTransition(label = "humanoid_live")
        val p by tr.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(tween(4000, easing = LinearEasing), RepeatMode.Restart),
            label = "live_phase",
        )
        p
    }

    val amp = audioLevel.coerceIn(0.08f, 1f)
    val cyanCore: Color = Color(0xFF38BDF8)
    val electricBlue: Color = Color(0xFF0EA5E9)
    val warmAmber: Color = Color(0xFFFF8A00)
    val warmGold: Color = Color(0xFFFDE047)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF030712)),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val cx = w * 0.5f
            val headCy = h * 0.36f
            val headRx = size.minDimension * 0.145f
            val headRy = headRx * 1.28f

            // Ambient deep halo behind humanoid
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(electricBlue.copy(alpha = 0.24f), Color.Transparent),
                    center = Offset(cx, headCy + headRy * 0.35f),
                    radius = size.minDimension * 0.52f,
                ),
                radius = size.minDimension * 0.52f,
                center = Offset(cx, headCy + headRy * 0.35f),
            )

            // Dual symmetric electric-cyan/gold 3D audio-reactive waveform mountains (Video 3 00:07-00:18)
            val baseY = h * 0.62f
            for (layer in 0..3) {
                val leftPath = Path()
                val rightPath = Path()
                val samples = 28
                val layerAmp = (18f + amp * 58f) * (1f - layer * 0.18f) * assembleProgress
                val yOffset = layer * 12f
                for (i in 0..samples) {
                    val t = i.toFloat() / samples
                    val env = sin(t * PI).toFloat()
                    val wave = (sin(t * 9f + phase * (1.2f + layer * 0.2f)) * 0.6f +
                        cos(t * 15f - phase * 1.5f) * 0.4f) * layerAmp * env
                    val lx = t * (cx - headRx * 1.15f)
                    val rx = w - lx
                    val py = baseY + yOffset - abs(wave)
                    if (i == 0) {
                        leftPath.moveTo(lx, py)
                        rightPath.moveTo(rx, py)
                    } else {
                        leftPath.lineTo(lx, py)
                        rightPath.lineTo(rx, py)
                    }
                }
                val waveCol: Color = if (layer == 0) warmGold.copy(alpha = 0.85f) else cyanCore.copy(alpha = 0.78f - layer * 0.15f)
                drawPath(leftPath, color = waveCol, style = Stroke(width = 2.4f - layer * 0.35f, cap = StrokeCap.Round))
                drawPath(rightPath, color = waveCol, style = Stroke(width = 2.4f - layer * 0.35f, cap = StrokeCap.Round))
            }

            // Swirling cosmic particle vortex coalescing into glowing cyan humanoid silhouette (Video 3 00:01-00:05)
            val vortex = (1f - assembleProgress)
            val rings = 8
            for (rIdx in 0 until rings) {
                val frac = (rIdx + 1f) / rings
                val rx = headRx * (0.35f + 0.65f * frac)
                val ry = headRy * (0.35f + 0.65f * frac)
                val pts = 24
                for (pIdx in 0 until pts) {
                    val theta = (pIdx.toFloat() / pts) * (2f * PI.toFloat())
                    val swirlAngle = theta + vortex * 4.5f + phase * 0.15f
                    val scatter = vortex * size.minDimension * 0.35f
                    val px = cx + cos(swirlAngle) * (rx + scatter)
                    val py = headCy + sin(swirlAngle) * (ry + scatter * 0.6f)
                    val col: Color = if (frac < 0.62f) warmAmber.copy(alpha = 0.85f) else cyanCore.copy(alpha = 0.72f)
                    drawCircle(color = col, radius = 1.9f + (1f - frac) * 1.4f, center = Offset(px, py))
                }
            }

            // Glowing warm amber/orange concentric voice core inside head
            val coreRadius = headRx * (0.48f + amp * 0.18f) * assembleProgress
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(warmGold, warmAmber.copy(alpha = 0.88f), Color.Transparent),
                    center = Offset(cx, headCy),
                    radius = coreRadius * 1.45f,
                ),
                radius = coreRadius * 1.45f,
                center = Offset(cx, headCy),
            )
            val scanLines = 9
            for (s in -scanLines..scanLines) {
                val dy = (s.toFloat() / scanLines) * coreRadius * 0.85f
                val halfW = kotlin.math.sqrt((coreRadius * coreRadius - dy * dy).coerceAtLeast(0f))
                val lineCol: Color = warmGold.copy(alpha = 0.55f + amp * 0.35f)
                drawLine(
                    color = lineCol,
                    start = Offset(cx - halfW, headCy + dy),
                    end = Offset(cx + halfW, headCy + dy),
                    strokeWidth = 1.6f,
                )
            }

            // Neck & shoulder energy contour lines
            val shoulderY = headCy + headRy * 1.62f
            val leftContour = Path().apply {
                moveTo(cx - headRx * 0.38f, headCy + headRy * 0.92f)
                cubicTo(cx - headRx * 0.55f, headCy + headRy * 1.38f, cx - headRx * 1.65f, shoulderY, cx - headRx * 2.15f, shoulderY + 34f)
            }
            val rightContour = Path().apply {
                moveTo(cx + headRx * 0.38f, headCy + headRy * 0.92f)
                cubicTo(cx + headRx * 0.55f, headCy + headRy * 1.38f, cx + headRx * 1.65f, shoulderY, cx + headRx * 2.15f, shoulderY + 34f)
            }
            drawPath(leftContour, color = cyanCore.copy(alpha = 0.85f * assembleProgress), style = Stroke(width = 2.6f))
            drawPath(rightContour, color = cyanCore.copy(alpha = 0.85f * assembleProgress), style = Stroke(width = 2.6f))
        }

        // Top HUD bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DynamicDotStatusPill(label = statusText, searching = false)
            LiquidMetalActionButton(label = "×", onClick = onDismiss)
        }

        // Bottom Live Orb (Video 1 Fluid Plasma Ring) + Voice Action Trigger
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 26.dp, start = 20.dp, end = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.clickable(onClick = onStartLiveSession),
            ) {
                FluidPlasmaVoiceRing(audioLevel = amp, size = 112.dp)
                Text(
                    text = "LIVE",
                    fontFamily = PuMono,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
            }
            Text(
                text = "HOPE // IN-APP LIVE HOLOGRAM · 120 FPS",
                fontFamily = PuMono,
                fontSize = 10.sp,
                color = Color(0xFF94A3B8),
            )
        }
    }
}
