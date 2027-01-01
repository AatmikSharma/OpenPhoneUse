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
import androidx.compose.ui.draw.shadow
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
    fun applyCrossWindowBlur(
        windowManager: WindowManager,
        layoutParams: WindowManager.LayoutParams,
        blurRadiusPx: Int = 28,
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                if (windowManager.isCrossWindowBlurEnabled && !GraphicsSettings.state.value.lowPowerMode) {
                    layoutParams.flags = layoutParams.flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
                    layoutParams.blurBehindRadius = blurRadiusPx.coerceIn(0, 64)
                }
            }
        }
    }
}

@Composable
fun LiquidGlassBackdrop(modifier: Modifier = Modifier) {
    HopeLivingBackground(modifier = modifier)
}

fun Modifier.liquidGlass(
    shape: Shape? = null,
    cornerRadius: Dp = 22.dp,
    elevated: Boolean = false,
    refract: Boolean = false,
    tint: Color? = null,
    tilt: DeviceTilt = DeviceTilt.ZERO,
    elevation: Dp = 8.dp,
    interactive: Boolean = false,
    strong: Boolean = false,
    amber: Boolean = false,
): Modifier = composed {
    val colors = pu
    val graphics by GraphicsSettings.state.collectAsState()
    val frozen = graphics.lowPowerMode || graphics.reducedMotion
    val resolvedShape: Shape = shape ?: RoundedCornerShape(cornerRadius)
    val isStrong = strong || elevated

    val baseFill: Color = tint ?: when {
        amber -> if (colors.dark) Color(0xFF241B10).copy(alpha = 0.72f) else Color(0xFFFFF4E0).copy(alpha = 0.84f)
        colors.dark -> Color(0xFF141820).copy(alpha = if (isStrong) 0.78f else 0.56f)
        else -> Color.White.copy(alpha = if (isStrong) 0.84f else 0.66f)
    }

    val topRim: Color = when {
        amber -> Color(0xFFFFB74D).copy(alpha = 0.45f)
        refract && colors.dark -> Color(0xFF93C5FD).copy(alpha = 0.36f)
        colors.dark -> Color.White.copy(alpha = if (isStrong) 0.28f else 0.18f)
        else -> Color.White.copy(alpha = 0.85f)
    }
    val bottomRim: Color = if (colors.dark) Color.White.copy(alpha = 0.05f) else Color.Black.copy(alpha = 0.08f)

    val tiltX = if (frozen) 0f else tilt.roll.coerceIn(-1f, 1f) * 2.5f
    val tiltY = if (frozen) 0f else tilt.pitch.coerceIn(-1f, 1f) * 2.5f
    val effectiveElevation = if (graphics.lowPowerMode) 0.dp else if (elevated) (elevation + 4.dp) else elevation

    this
        .shadow(elevation = effectiveElevation, shape = resolvedShape, clip = false)
        .clip(resolvedShape)
        .background(baseFill, resolvedShape)
        .border(
            width = if (refract) 1.25.dp else 1.dp,
            brush = Brush.linearGradient(
                colors = listOf(topRim, bottomRim),
                start = Offset(0f, 0f),
                end = Offset(400f, 400f),
            ),
            shape = resolvedShape,
        )
        .graphicsLayer {
            if ((interactive || refract) && !frozen) {
                rotationY = tiltX
                rotationX = -tiltY
            }
        }
}

fun Modifier.hudCorners(
    length: Dp = 12.dp,
    strokeWidth: Dp = 1.25.dp,
    amber: Boolean = false,
    cornerLen: Dp = length,
    active: Boolean = true,
): Modifier = composed {
    val colors = pu
    val bracketColor: Color = when {
        amber -> Color(0xFFFFB74D).copy(alpha = if (active) 0.78f else 0.35f)
        active -> if (colors.dark) Color.White.copy(alpha = 0.52f) else Color.Black.copy(alpha = 0.42f)
        else -> if (colors.dark) Color.White.copy(alpha = 0.18f) else Color.Black.copy(alpha = 0.16f)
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

fun Modifier.sciFiSweep(
    amber: Boolean = false,
    durationMs: Int = 3400,
    enabled: Boolean = true,
): Modifier = composed {
    val graphics by GraphicsSettings.state.collectAsState()
    if (!enabled || graphics.reducedMotion || graphics.lowPowerMode) return@composed this

    val transition = rememberInfiniteTransition(label = "scifi_sweep")
    val progress by transition.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = durationMs, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "sweep_x",
    )

    val sweepColor: Color = when {
        amber -> Color(0xFFFFB74D).copy(alpha = 0.14f)
        pu.dark -> Color.White.copy(alpha = 0.08f)
        else -> Color.Black.copy(alpha = 0.05f)
    }
    this.drawWithContent {
        drawContent()
        val x = size.width * progress
        drawLine(
            color = sweepColor,
            start = Offset(x, 0f),
            end = Offset(x - size.height * 0.25f, size.height),
            strokeWidth = 2.5f,
        )
    }
}
