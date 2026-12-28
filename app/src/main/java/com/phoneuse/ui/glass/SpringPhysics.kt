package com.phoneuse.ui.glass

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.phoneuse.ui.theme.pu

/**
 * 120Hz-tuned spring physics presets for HOPE's monochrome sci-fi Liquid Glass UI.
 */
object LiquidSpring {
    fun <T> press() = spring<T>(dampingRatio = 0.58f, stiffness = 680f)
    fun <T> merge() = spring<T>(dampingRatio = 0.70f, stiffness = 460f)
    fun <T> bouncy() = spring<T>(dampingRatio = 0.54f, stiffness = 400f)
    fun <T> smooth() = spring<T>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 500f)
}

@Immutable
data class OrbDeformation(
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val tiltDeg: Float = 0f,
    val pressed: Boolean = false,
) {
    companion object {
        val REST = OrbDeformation()

        fun fromVelocity(vxPxPerFrame: Float, vyPxPerFrame: Float, pressed: Boolean): OrbDeformation {
            val ax = kotlin.math.abs(vxPxPerFrame).coerceAtMost(48f) / 48f
            val ay = kotlin.math.abs(vyPxPerFrame).coerceAtMost(48f) / 48f
            val stretchX = 1f + ax * 0.16f - ay * 0.09f + (if (pressed) 0.05f else 0f)
            val stretchY = 1f + ay * 0.16f - ax * 0.09f - (if (pressed) 0.06f else 0f)
            val tilt = (vxPxPerFrame * 0.25f).coerceIn(-10f, 10f)
            return OrbDeformation(
                scaleX = stretchX.coerceIn(0.86f, 1.18f),
                scaleY = stretchY.coerceIn(0.86f, 1.18f),
                tiltDeg = tilt,
                pressed = pressed,
            )
        }
    }
}

/**
 * Full 120fps sci-fi monochrome button motion:
 * - Tactile liquid squash/rebound on press.
 * - Crisp specular rim flash on press (pure white in dark mode / pure black in light mode).
 */
@Composable
fun Modifier.liquidPress(
    interactionSource: InteractionSource,
    enabled: Boolean = true,
    intensity: Float = 1f,
    cornerRadius: Dp = 24.dp,
): Modifier {
    val dark = pu.dark
    val pressed by interactionSource.collectIsPressedAsState()
    val active = pressed && enabled
    val sx by animateFloatAsState(
        targetValue = if (active) 1f - 0.022f * intensity else 1f,
        animationSpec = LiquidSpring.press(),
        label = "liquidPressX",
    )
    val sy by animateFloatAsState(
        targetValue = if (active) 1f - 0.048f * intensity else 1f,
        animationSpec = LiquidSpring.press(),
        label = "liquidPressY",
    )
    val flash by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = LiquidSpring.press(),
        label = "liquidPressFlash",
    )
    val flashColor = if (dark) Color.White else Color.Black
    return this
        .graphicsLayer {
            scaleX = sx
            scaleY = sy
        }
        .drawWithContent {
            drawContent()
            if (flash > 0.02f) {
                val r = cornerRadius.toPx().coerceAtMost(size.minDimension / 2f)
                drawRoundRect(
                    color = flashColor.copy(alpha = 0.09f * flash),
                    cornerRadius = CornerRadius(r, r),
                )
                drawRoundRect(
                    color = flashColor.copy(alpha = 0.42f * flash),
                    cornerRadius = CornerRadius(r, r),
                    style = Stroke(width = 1.4.dp.toPx()),
                )
            }
        }
}
