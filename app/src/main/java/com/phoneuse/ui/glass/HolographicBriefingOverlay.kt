package com.phoneuse.ui.glass

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phoneuse.agent.VisualBriefingEngine
import com.phoneuse.ui.theme.PuMono
import com.phoneuse.ui.theme.PuSans
import com.phoneuse.ui.theme.pu
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun HolographicBriefingOverlay(
    briefing: VisualBriefingEngine.HolographicBriefing?,
    onDismiss: () -> Unit,
    onSaveToMemory: (VisualBriefingEngine.HolographicBriefing) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = pu
    val graphics by GraphicsSettings.state.collectAsState()
    val frozen = graphics.reducedMotion || graphics.lowPowerMode

    AnimatedVisibility(
        visible = briefing != null,
        enter = fadeIn(tween(if (frozen) 0 else 220)) + scaleIn(initialScale = if (frozen) 1f else 0.94f),
        exit = fadeOut(tween(if (frozen) 0 else 180)) + scaleOut(targetScale = if (frozen) 1f else 0.96f),
        modifier = modifier.fillMaxSize(),
    ) {
        val data = briefing ?: return@AnimatedVisibility
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.56f))
                .clickable(onClick = onDismiss)
                .padding(20.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = false) {}
                    .liquidGlass(cornerRadius = 24.dp, elevated = true)
                    .borderBeam(cornerRadius = 24.dp, enabled = !frozen)
                    .hudCorners(length = 14.dp, strokeWidth = 1.5.dp, active = true)
                    .padding(20.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    HoloReticleBadge(frozen = frozen)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "HOPE // ${data.category} BRIEFING",
                            fontFamily = PuMono,
                            fontSize = 10.sp,
                            color = colors.textSub,
                            letterSpacing = 1.4.sp,
                        )
                        Text(
                            text = data.title,
                            fontFamily = PuSans,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.text,
                        )
                        if (data.subtitle.isNotBlank()) {
                            Text(text = data.subtitle, fontFamily = PuSans, fontSize = 12.sp, color = colors.text2)
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                Text(text = data.summary, fontFamily = PuSans, fontSize = 14.sp, lineHeight = 20.sp, color = colors.text)

                if (data.facts.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    data.facts.forEach { fact ->
                        Text(
                            text = "• $fact",
                            fontFamily = PuSans,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            color = colors.text2,
                            modifier = Modifier.padding(vertical = 2.dp),
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .liquidGlass(cornerRadius = 14.dp)
                            .clickable { onSaveToMemory(data) }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(text = "SAVE TO VAULT", fontFamily = PuMono, fontSize = 11.sp, color = colors.text)
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .liquidGlass(cornerRadius = 14.dp, elevated = true)
                            .clickable(onClick = onDismiss)
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(text = "DISMISS", fontFamily = PuMono, fontSize = 11.sp, color = colors.text)
                    }
                }
            }
        }
    }
}

@Composable
private fun HoloReticleBadge(frozen: Boolean) {
    val colors = pu
    val angle = if (frozen) 0.7f else {
        val t = rememberInfiniteTransition(label = "holo_reticle")
        val a by t.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(tween(4800, easing = LinearEasing), RepeatMode.Restart),
            label = "reticle_angle",
        )
        a
    }
    val ringColor: Color = if (colors.dark) Color.White.copy(alpha = 0.65f) else Color.Black.copy(alpha = 0.55f)
    val sweepLineColor: Color = if (colors.dark) Color.White.copy(alpha = 0.90f) else Color.Black.copy(alpha = 0.80f)

    Canvas(modifier = Modifier.size(38.dp)) {
        val r = size.minDimension / 2f
        val c = Offset(r, r)
        drawCircle(color = ringColor, radius = r * 0.88f, center = c, style = Stroke(width = 2f))
        drawCircle(color = ringColor.copy(alpha = 0.35f), radius = r * 0.52f, center = c, style = Stroke(width = 1.5f))
        drawLine(
            color = sweepLineColor,
            start = c,
            end = Offset(c.x + r * 0.84f * cos(angle), c.y + r * 0.84f * sin(angle)),
            strokeWidth = 2f,
        )
    }
}
