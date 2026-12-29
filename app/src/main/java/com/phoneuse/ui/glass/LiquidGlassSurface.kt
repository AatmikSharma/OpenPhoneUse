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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.phoneuse.agent.FeatureForge
import com.phoneuse.ui.theme.pu

/**
 * HOPE Spacecraft Instrument Liquid Glass:
 * - Layered machined graphite glass with physical bevel thickness (bright top-left specular edge,
 *   grounded bottom-right lip from a single consistent top-left light source).
 * - Crisp flat text legibility (zero background blur smudging text).
 * - Optional gentle 3D tilt perspective when [tilt] is provided.
 */
@Composable
fun Modifier.liquidGlass(
    shape: Shape = RoundedCornerShape(16.dp),
    @Suppress("UNUSED_PARAMETER") cornerRadius: Dp = 16.dp,
    elevated: Boolean = false,
    @Suppress("UNUSED_PARAMETER") refract: Boolean = false,
    tint: Color? = null,
    tilt: DeviceTilt = DeviceTilt.ZERO,
): Modifier {
    val c = pu
    val dark = c.dark
    val gfx by GraphicsSettings.state.collectAsState()

    val baseFill = tint ?: if (dark) {
        if (elevated) Color(0xF0171A21) else Color(0xE0111318)
    } else {
        if (elevated) Color(0xF5FCFDFF) else Color(0xEAF2F4F7)
    }

    // Single consistent top-left directional light source across every panel
    val sheenBrush = remember(dark, elevated) {
        if (dark) {
            Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = if (elevated) 0.11f else 0.065f),
                    Color.Transparent,
                    Color.Black.copy(alpha = 0.18f),
                ),
            )
        } else {
            Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = 0.85f),
                    Color.Transparent,
                    Color.Black.copy(alpha = 0.04f),
                ),
            )
        }
    }

    // Beveled glass thickness rim: crisp bright top-left refraction, shadowed bottom-right edge
    val rimBrush = remember(dark, elevated) {
        if (dark) {
            Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = if (elevated) 0.34f else 0.20f),
                    Color.White.copy(alpha = 0.06f),
                    Color.Black.copy(alpha = 0.55f),
                ),
            )
        } else {
            Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = 0.95f),
                    Color.Black.copy(alpha = 0.12f),
                    Color.Black.copy(alpha = 0.24f),
                ),
            )
        }
    }

    val shadowMod = if (gfx.lowPowerMode) {
        Modifier
    } else {
        Modifier.dropShadow(
            shape,
            Shadow(
                radius = if (elevated) 18.dp else 10.dp,
                color = Color.Black.copy(alpha = if (dark) (if (elevated) 0.52f else 0.34f) else (if (elevated) 0.14f else 0.08f)),
                offset = DpOffset(2.dp, if (elevated) 8.dp else 4.dp),
            ),
        )
    }

    val tiltMod = if (!gfx.lowPowerMode && !gfx.reducedMotion && (tilt.pitch != 0f || tilt.roll != 0f)) {
        Modifier.graphicsLayer {
            rotationX = (tilt.pitch * -3.5f).coerceIn(-4f, 4f)
            rotationY = (tilt.roll * 3.5f).coerceIn(-4f, 4f)
            cameraDistance = 16f * density
        }
    } else {
        Modifier
    }

    return this
        .then(tiltMod)
        .then(shadowMod)
        .clip(shape)
        .background(baseFill)
        .background(sheenBrush)
        .border(if (elevated) 1.15.dp else 0.95.dp, rimBrush, shape)
}

/** Subtle specular sweep — automatically disabled in Low-Power or Reduced-Motion mode. */
@Composable
fun Modifier.sciFiSweep(enabled: Boolean = true, durationMs: Int = 4400): Modifier {
    val gfx by GraphicsSettings.state.collectAsState()
    if (!enabled || gfx.lowPowerMode || gfx.reducedMotion) return this
    val dark = pu.dark
    val transition = rememberInfiniteTransition(label = "instrumentSweep")
    val progress by transition.animateFloat(
        initialValue = -0.6f,
        targetValue = 1.6f,
        animationSpec = infiniteRepeatable(tween(durationMs, easing = LinearEasing), RepeatMode.Restart),
        label = "sweepX",
    )
    val gleam = if (dark) Color.White.copy(alpha = 0.055f) else Color.Black.copy(alpha = 0.035f)
    return drawWithContent {
        drawContent()
        val x = size.width * progress
        val band = size.width * 0.24f
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(Color.Transparent, gleam, Color.Transparent),
                start = Offset(x - band, 0f),
                end = Offset(x + band, size.height),
            ),
        )
    }
}

/** Machined instrument registration ticks on glass panel corners. */
@Composable
fun Modifier.hudCorners(length: Dp = 8.dp, strokeWidth: Dp = 1.dp, amber: Boolean = false): Modifier {
    val ink = when {
        amber -> pu.accent.copy(alpha = 0.65f)
        pu.dark -> Color.White.copy(alpha = 0.24f)
        else -> Color.Black.copy(alpha = 0.20f)
    }
    return drawWithContent {
        drawContent()
        val l = length.toPx()
        val s = strokeWidth.toPx()
        val inset = 7.dp.toPx()
        val w = size.width
        val h = size.height
        if (w > inset * 2 + l && h > inset * 2 + l) {
            drawLine(ink, Offset(inset, inset), Offset(inset + l, inset), s)
            drawLine(ink, Offset(inset, inset), Offset(inset, inset + l), s)
            drawLine(ink, Offset(w - inset, inset), Offset(w - inset - l, inset), s)
            drawLine(ink, Offset(w - inset, inset), Offset(w - inset, inset + l), s)
            drawLine(ink, Offset(inset, h - inset), Offset(inset + l, h - inset), s)
            drawLine(ink, Offset(inset, h - inset), Offset(inset, h - inset - l), s)
            drawLine(ink, Offset(w - inset, h - inset), Offset(w - inset - l, h - inset), s)
            drawLine(ink, Offset(w - inset, h - inset), Offset(w - inset, h - inset - l), s)
        }
    }
}

/** Machined graphite instrument chassis backdrop (single top-left light source, zero purple-blue blobs). */
@Composable
fun LiquidGlassBackdrop(modifier: Modifier = Modifier) {
    val dark = pu.dark
    val uiCfg by FeatureForge.uiConfig.collectAsState()
    val gfx by GraphicsSettings.state.collectAsState()
    Box(
        modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    if (dark) listOf(Color(0xFF0E1014), Color(0xFF0A0B0D), Color(0xFF07080A))
                    else listOf(Color(0xFFF6F7F9), Color(0xFFF1F2F5), Color(0xFFE9ECF0)),
                ),
            )
            .drawBehind {
                // Single calibrated top-left overhead instrument light
                val light = if (dark) Color.White.copy(alpha = 0.035f) else Color.White.copy(alpha = 0.65f)
                drawCircle(
                    Brush.radialGradient(
                        listOf(light, Color.Transparent),
                        center = Offset(size.width * 0.14f, size.height * 0.08f),
                        radius = size.maxDimension * 0.62f,
                    ),
                )
                if (!uiCfg.showGrid || gfx.lowPowerMode) return@drawBehind
                val step = 32.dp.toPx()
                val dotColor = if (dark) Color.White.copy(alpha = 0.038f) else Color.Black.copy(alpha = 0.038f)
                val r = 0.85.dp.toPx()
                var y = step
                while (y < size.height) {
                    var x = step
                    while (x < size.width) {
                        drawCircle(dotColor, r, Offset(x, y))
                        x += step
                    }
                    y += step
                }
            },
    )
}

object WindowGlassHelper {
    fun applyCrossWindowBlur(
        @Suppress("UNUSED_PARAMETER") wm: WindowManager,
        params: WindowManager.LayoutParams,
        @Suppress("UNUSED_PARAMETER") blurRadiusPx: Int = 0,
    ) {
        params.flags = params.flags and WindowManager.LayoutParams.FLAG_BLUR_BEHIND.inv()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            params.blurBehindRadius = 0
        }
    }
}
