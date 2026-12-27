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
import androidx.compose.ui.graphics.graphicsLayer

/**
 * 120Hz-tuned Hooke's-law spring presets for HOPE's Liquid Glass tactile feel
 * (press squash, drag stretch, orb merge/split, and elastic edge snap).
 */
object LiquidSpring {
    fun <T> press() = spring<T>(dampingRatio = 0.62f, stiffness = 620f)
    fun <T> merge() = spring<T>(dampingRatio = 0.72f, stiffness = 420f)
    fun <T> bouncy() = spring<T>(dampingRatio = 0.56f, stiffness = 380f)
    fun <T> smooth() = spring<T>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 460f)
}

/**
 * Real-time velocity deformation for the floating Liquid Glass orb.
 * Stretches along the motion axis and squashes perpendicularly, conserving volume.
 */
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
 * Tactile Liquid Glass press physics: squashes slightly when pressed and rebounds with a 120Hz spring.
 */
@Composable
fun Modifier.liquidPress(
    interactionSource: InteractionSource,
    enabled: Boolean = true,
    intensity: Float = 1f,
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val active = pressed && enabled
    val sx by animateFloatAsState(
        targetValue = if (active) 1f - 0.018f * intensity else 1f,
        animationSpec = LiquidSpring.press(),
        label = "liquidPressX",
    )
    val sy by animateFloatAsState(
        targetValue = if (active) 1f - 0.042f * intensity else 1f,
        animationSpec = LiquidSpring.press(),
        label = "liquidPressY",
    )
    return graphicsLayer {
        scaleX = sx
        scaleY = sy
    }
}
