package com.phoneuse.ui.glass

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.phoneuse.ui.theme.pu
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * HOPE v22 Calm Obsidian / Studio Light Background.
 * Pure negative space with a single whisper-soft ambient light bloom (0.045f alpha).
 * Freezes cleanly under ECO or STILL modes.
 */
@Composable
fun HopeLivingBackground(
    modifier: Modifier = Modifier,
    tilt: DeviceTilt = DeviceTilt.ZERO,
    accentGlow: Boolean = false,
) {
    val colors = pu
    val graphics by GraphicsSettings.state.collectAsState()
    val frozen = graphics.lowPowerMode || graphics.reducedMotion

    val drift = if (frozen) 0f else {
        val tr = rememberInfiniteTransition(label = "obsidian_breath")
        val p by tr.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 18_000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "drift_rad",
        )
        p
    }

    val topBg = if (colors.dark) Color(0xFF05070A) else Color(0xFFF6F8FB)
    val midBg = if (colors.dark) Color(0xFF090C12) else Color(0xFFEEF2F7)
    val botBg = if (colors.dark) Color(0xFF040608) else Color(0xFFE7ECF3)

    val ambientColor = when {
        accentGlow && colors.dark -> Color(0xFF38BDF8).copy(alpha = 0.08f)
        accentGlow -> Color(0xFF0EA5E9).copy(alpha = 0.06f)
        colors.dark -> Color(0xFFCBD5E1).copy(alpha = 0.042f)
        else -> Color(0xFF94A3B8).copy(alpha = 0.06f)
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height

        drawRect(
            brush = Brush.verticalGradient(colors = listOf(topBg, midBg, botBg)),
            size = size,
        )

        if (!graphics.lowPowerMode) {
            val tiltDx = if (frozen) 0f else tilt.roll.coerceIn(-1f, 1f) * w * 0.04f
            val tiltDy = if (frozen) 0f else tilt.pitch.coerceIn(-1f, 1f) * h * 0.03f
            val cx = w * 0.5f + cos(drift) * w * 0.05f + tiltDx
            val cy = h * 0.38f + sin(drift * 0.8f) * h * 0.04f + tiltDy

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(ambientColor, Color.Transparent),
                    center = Offset(cx, cy),
                    radius = maxOf(w, h) * 0.52f,
                ),
                radius = maxOf(w, h) * 0.52f,
                center = Offset(cx, cy),
            )
        }
    }
}
