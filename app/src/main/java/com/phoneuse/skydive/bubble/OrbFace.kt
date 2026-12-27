package com.phoneuse.skydive.bubble

import android.graphics.RuntimeShader
import android.os.Build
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
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.phoneuse.ui.glass.LiquidGlassShaders
import com.phoneuse.ui.glass.LiquidSpring
import com.phoneuse.ui.glass.OrbDeformation
import com.phoneuse.ui.theme.BuddyMood
import com.phoneuse.ui.theme.BuddyTone
import com.phoneuse.ui.theme.buddyFrame
import com.phoneuse.ui.theme.drawBuddy
import com.phoneuse.ui.theme.floating
import com.phoneuse.ui.theme.pu
import kotlinx.coroutines.delay
import kotlin.math.sin

/**
 * HOPE's Liquid Glass floating orb:
 * - On Android 13+ (API 33+): renders live AGSL optical caustics, chromatic Fresnel rim,
 *   and voice-driven surface waves (closest safe effect over other apps where SurfaceFlinger
 *   forbids reading raw pixels behind an overlay window).
 * - Below Android 13: layered translucent frosted glass + directional specular rim fallback.
 * - Integrates 120Hz Hooke's-law spring squash/stretch deformation from drag velocity and press.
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
    val c = pu
    val working = state.running && state.busy
    val mood = when {
        asking -> BuddyMood.ASKING
        state.voice -> BuddyMood.LISTENING
        working -> BuddyMood.WORKING
        else -> BuddyMood.IDLE
    }
    val activeMode = when {
        asking -> 3f
        working -> 2f
        state.voice -> 1f
        else -> 0f
    }

    var time by remember { mutableLongStateOf(0L) }
    var loud by remember { mutableFloatStateOf(0f) }
    var lids by remember { mutableFloatStateOf(1f) }
    if (state.voice || working || asking) {
        LaunchedEffect(state.voice, working, asking) {
            while (true) withFrameMillis {
                time = it
                val now = if (state.voice) level() else 0f
                loud = if (now > loud) now else loud + (now - loud) * 0.14f
            }
        }
    } else {
        LaunchedEffect(Unit) {
            loud = 0f
            while (true) {
                delay(BLINK_EVERY_MS)
                val start = withFrameMillis { it }
                do {
                    val t = (withFrameMillis { it } - start) / BLINK_MS
                    lids = if (t >= 1f) 1f else kotlin.math.abs(2f * t - 1f).coerceAtLeast(0.06f)
                } while (t < 1f)
            }
        }
    }

    val voiceSwell = 1f + loud * 0.08f
    val animScaleX by animateFloatAsState(deformation.scaleX * voiceSwell, LiquidSpring.bouncy(), label = "orbSx")
    val animScaleY by animateFloatAsState(deformation.scaleY * voiceSwell, LiquidSpring.bouncy(), label = "orbSy")
    val animTilt by animateFloatAsState(deformation.tiltDeg, LiquidSpring.press(), label = "orbTilt")

    val orbShader = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        remember { runCatching { RuntimeShader(LiquidGlassShaders.LIQUID_ORB_AGSL) }.getOrNull() }
    } else {
        null
    }

    val rimBrush = remember(c.dark) {
        Brush.linearGradient(
            if (c.dark) {
                listOf(Color.White.copy(alpha = 0.55f), Color(0xFF7CA7FF).copy(alpha = 0.25f), Color.White.copy(alpha = 0.35f))
            } else {
                listOf(Color.White.copy(alpha = 0.95f), Color(0xFF9EB5E5).copy(alpha = 0.45f), Color.White.copy(alpha = 0.75f))
            },
        )
    }

    Box(
        modifier
            .graphicsLayer {
                scaleX = animScaleX
                scaleY = animScaleY
                rotationZ = animTilt
            }
            .size(size)
            .floating(CircleShape, strong = true)
            .clip(CircleShape)
            .then(
                if (orbShader == null) {
                    Modifier.background(
                        Brush.radialGradient(
                            if (c.dark) listOf(Color(0xD82A3042), Color(0xC8141822))
                            else listOf(Color(0xEEFFFFFF), Color(0xD2E6EEFC)),
                        ),
                    )
                } else {
                    Modifier
                },
            )
            .border(1.25.dp, rimBrush, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (orbShader != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Canvas(Modifier.fillMaxSize()) {
                orbShader.setFloatUniform("resolution", this.size.width.coerceAtLeast(1f), this.size.height.coerceAtLeast(1f))
                orbShader.setFloatUniform("time", (time % 600_000L) / 1000f)
                orbShader.setFloatUniform("voiceLevel", loud)
                orbShader.setFloatUniform("activeMode", activeMode)
                orbShader.setFloatUniform("isDark", if (c.dark) 1f else 0f)
                drawCircle(brush = ShaderBrush(orbShader))
            }
        }
        Canvas(Modifier.fillMaxSize()) {
            if (state.voice) {
                val breath = 0.5f + 0.5f * sin(time / 420.0).toFloat()
                val w = (2.2f + 4.0f * loud).dp.toPx()
                drawCircle(
                    Color(0xFF3CE3D6).copy(alpha = (0.45f + 0.48f * maxOf(loud, breath * 0.4f)).coerceAtMost(1f)),
                    this.size.minDimension / 2 - w / 2,
                    style = Stroke(w),
                )
            } else if (working) {
                val w = 3.dp.toPx()
                val box = Size(this.size.width - w, this.size.height - w)
                drawArc(c.accentSoft.copy(alpha = 0.4f), 0f, 360f, false, Offset(w / 2, w / 2), box, style = Stroke(w))
                drawArc(Color(0xFF5D9CFF), time / 2.6f % 360f, 105f, false, Offset(w / 2, w / 2), box, style = Stroke(w, cap = StrokeCap.Round))
            }
        }
        Canvas(Modifier.size(size * 0.62f)) {
            val sway = if (working) sin(time / 280.0).toFloat() else 0f
            drawBuddy(buddyFrame(mood, lids, sway, loud), BuddyTone.SKY)
        }
    }
}

private const val BLINK_EVERY_MS = 6_500L
private const val BLINK_MS = 190f
