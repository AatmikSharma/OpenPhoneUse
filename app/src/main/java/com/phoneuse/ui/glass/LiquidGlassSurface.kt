package com.phoneuse.ui.glass

import android.os.Build
import android.view.WindowManager
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.phoneuse.ui.theme.pu

/**
 * SDK-guarded cross-window blur helper for floating overlays (OverlayManager & SkydiveBubble).
 */
object WindowGlassHelper {
    /**
     * HOPE v23 No-Blur Guarantee:
     * On Android 12+ / Xiaomi HyperOS, FLAG_BLUR_BEHIND blurs the entire background behind
     * floating overlay windows (making apps blurry whenever HOPE is Live).
     * We preserve this exact signature for OverlayManager & SkydiveBubble compatibility,
     * while explicitly clearing FLAG_BLUR_BEHIND, FLAG_DIM_BEHIND, blurBehindRadius, and dimAmount.
     */
    fun applyCrossWindowBlur(
        windowManager: WindowManager,
        layoutParams: WindowManager.LayoutParams,
        blurRadiusPx: Int = 0,
    ) {
        runCatching {
            @Suppress("DEPRECATION")
            layoutParams.flags = layoutParams.flags and
                WindowManager.LayoutParams.FLAG_BLUR_BEHIND.inv() and
                WindowManager.LayoutParams.FLAG_DIM_BEHIND.inv()
            layoutParams.dimAmount = 0f
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                layoutParams.blurBehindRadius = 0
            }
        }.getOrNull()
    }
}

@Composable
fun LiquidGlassBackdrop(modifier: Modifier = Modifier) {
    HopeLivingBackground(modifier = modifier)
}

/**
 * VisionOS-inspired smoked monochrome frosted glass surface.
 * Preserves 100% of v19/v21 named parameters (shape, cornerRadius, elevated, refract,
 * tint, tilt, elevation, interactive, strong, amber).
 */
fun Modifier.liquidGlass(
    shape: Shape? = null,
    cornerRadius: Dp = 22.dp,
    elevated: Boolean = false,
    refract: Boolean = false,
    tint: Color? = null,
    tilt: DeviceTilt = DeviceTilt.ZERO,
    elevation: Dp = 0.dp,
    interactive: Boolean = false,
    strong: Boolean = false,
    amber: Boolean = false,
): Modifier = composed {
    val colors = pu
    val graphics by GraphicsSettings.state.collectAsState()
    val frozen = graphics.lowPowerMode || graphics.reducedMotion
    val resolvedShape: Shape = shape ?: RoundedCornerShape(cornerRadius)
    val isStrong = strong || elevated

    val topFill: Color = tint ?: when {
        amber -> if (colors.dark) Color(0xFF1C1711).copy(alpha = 0.82f) else Color(0xFFFFF8ED).copy(alpha = 0.90f)
        colors.dark -> Color(0xFF151921).copy(alpha = if (isStrong) 0.86f else 0.68f)
        else -> Color(0xFFFFFFFF).copy(alpha = if (isStrong) 0.90f else 0.74f)
    }
    val bottomFill: Color = tint?.copy(alpha = (tint.alpha * 0.85f).coerceIn(0.1f, 1f)) ?: when {
        amber -> if (colors.dark) Color(0xFF14100C).copy(alpha = 0.86f) else Color(0xFFFAF2E4).copy(alpha = 0.86f)
        colors.dark -> Color(0xFF0C0F14).copy(alpha = if (isStrong) 0.90f else 0.74f)
        else -> Color(0xFFF3F6FA).copy(alpha = if (isStrong) 0.84f else 0.66f)
    }

    val topSpecular: Color = when {
        amber -> Color(0xFFFBBF24).copy(alpha = 0.34f)
        refract && colors.dark -> Color(0xFF7DD3FC).copy(alpha = 0.24f)
        colors.dark -> Color.White.copy(alpha = if (isStrong) 0.16f else 0.11f)
        else -> Color.White.copy(alpha = 0.92f)
    }
    val bottomSpecular: Color = if (colors.dark) {
        Color.White.copy(alpha = 0.03f)
    } else {
        Color.Black.copy(alpha = 0.07f)
    }

    val tiltX = if (frozen) 0f else tilt.roll.coerceIn(-1f, 1f) * 1.4f
    val tiltY = if (frozen) 0f else tilt.pitch.coerceIn(-1f, 1f) * 1.4f

    this
        .clip(resolvedShape)
        .background(
            brush = Brush.verticalGradient(colors = listOf(topFill, bottomFill)),
            shape = resolvedShape,
        )
        .border(
            width = if (isStrong || refract) 0.85.dp else 0.65.dp,
            brush = Brush.verticalGradient(colors = listOf(topSpecular, bottomSpecular)),
            shape = resolvedShape,
        )
        .graphicsLayer {
            if ((interactive || refract) && !frozen) {
                rotationY = tiltX
                rotationX = -tiltY
            }
        }
}

/**
 * Restrained architectural corner ticks (subtle monochrome hairline, never loud).
 */
fun Modifier.hudCorners(
    length: Dp = 10.dp,
    strokeWidth: Dp = 0.9.dp,
    amber: Boolean = false,
    cornerLen: Dp = length,
    active: Boolean = true,
): Modifier = composed {
    val colors = pu
    val bracketColor: Color = when {
        amber -> Color(0xFFFBBF24).copy(alpha = if (active) 0.48f else 0.22f)
        active -> if (colors.dark) Color.White.copy(alpha = 0.22f) else Color.Black.copy(alpha = 0.18f)
        else -> if (colors.dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.08f)
    }

    this.drawWithContent {
        drawContent()
        val len = cornerLen.toPx()
        val sw = strokeWidth.toPx()
        val w = size.width
        val h = size.height

        drawLine(color = bracketColor, start = Offset(0f, 0f), end = Offset(len, 0f), strokeWidth = sw)
        drawLine(color = bracketColor, start = Offset(0f, 0f), end = Offset(0f, len), strokeWidth = sw)
        drawLine(color = bracketColor, start = Offset(w - len, 0f), end = Offset(w, 0f), strokeWidth = sw)
        drawLine(color = bracketColor, start = Offset(w, 0f), end = Offset(w, len), strokeWidth = sw)
        drawLine(color = bracketColor, start = Offset(0f, h - len), end = Offset(0f, h), strokeWidth = sw)
        drawLine(color = bracketColor, start = Offset(0f, h), end = Offset(len, h), strokeWidth = sw)
        drawLine(color = bracketColor, start = Offset(w - len, h), end = Offset(w, h), strokeWidth = sw)
        drawLine(color = bracketColor, start = Offset(w, h - len), end = Offset(w, h), strokeWidth = sw)
    }
}

/**
 * Whisper-subtle light sheen sweep (honors ECO & STILL modes).
 */
fun Modifier.sciFiSweep(
    amber: Boolean = false,
    durationMs: Int = 4800,
    enabled: Boolean = true,
): Modifier = composed {
    val graphics by GraphicsSettings.state.collectAsState()
    if (!enabled || graphics.reducedMotion || graphics.lowPowerMode) return@composed this

    val transition = rememberInfiniteTransition(label = "sheen_sweep")
    val progress by transition.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = durationMs, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "sheen_x",
    )

    val sweepColor: Color = when {
        amber -> Color(0xFFFBBF24).copy(alpha = 0.08f)
        pu.dark -> Color.White.copy(alpha = 0.04f)
        else -> Color.Black.copy(alpha = 0.03f)
    }
    this.drawWithContent {
        drawContent()
        val x = size.width * progress
        drawLine(
            color = sweepColor,
            start = Offset(x, 0f),
            end = Offset(x - size.height * 0.22f, size.height),
            strokeWidth = 1.8f,
        )
    }
}
