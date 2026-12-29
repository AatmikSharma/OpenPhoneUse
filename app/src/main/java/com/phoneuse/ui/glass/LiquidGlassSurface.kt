package com.phoneuse.ui.glass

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
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.collectAsState
import com.phoneuse.agent.FeatureForge
import com.phoneuse.ui.theme.pu

/**
 * HOPE Monochrome Sci-Fi Liquid Glass surface:
 * Pure obsidian / pure white frosted glass with crisp directional specular edge rims
 * and ZERO background blur anywhere.
 */
@Composable
fun Modifier.liquidGlass(
    shape: Shape = RoundedCornerShape(24.dp),
    @Suppress("UNUSED_PARAMETER") cornerRadius: Dp = 24.dp,
    elevated: Boolean = false,
    @Suppress("UNUSED_PARAMETER") refract: Boolean = false,
    tint: Color? = null,
): Modifier {
    val c = pu
    val dark = c.dark

    val baseFill = tint ?: if (dark) {
        if (elevated) Color(0xEC0C0C0F) else Color(0xD8070709)
    } else {
        if (elevated) Color(0xF4FFFFFF) else Color(0xE8F6F6F8)
    }

    val sheenBrush = remember(dark, elevated) {
        if (dark) {
            Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = if (elevated) 0.14f else 0.08f),
                    Color.White.copy(alpha = 0.02f),
                    Color.White.copy(alpha = if (elevated) 0.07f else 0.03f),
                ),
            )
        } else {
            Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = 0.78f),
                    Color.Black.copy(alpha = 0.02f),
                    Color.White.copy(alpha = 0.46f),
                ),
            )
        }
    }

    val rimBrush = remember(dark, elevated) {
        if (dark) {
            Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = if (elevated) 0.42f else 0.24f),
                    Color.White.copy(alpha = 0.07f),
                    Color.White.copy(alpha = if (elevated) 0.24f else 0.13f),
                ),
            )
        } else {
            Brush.linearGradient(
                listOf(
                    Color.Black.copy(alpha = if (elevated) 0.26f else 0.16f),
                    Color.Black.copy(alpha = 0.05f),
                    Color.Black.copy(alpha = if (elevated) 0.18f else 0.10f),
                ),
            )
        }
    }

    val shadowMod = Modifier.dropShadow(
        shape,
        Shadow(
            radius = if (elevated) 18.dp else 10.dp,
            color = Color.Black.copy(alpha = if (dark) (if (elevated) 0.50f else 0.30f) else (if (elevated) 0.12f else 0.07f)),
            offset = DpOffset(0.dp, if (elevated) 6.dp else 2.dp),
        ),
    )

    return this
        .then(shadowMod)
        .clip(shape)
        .background(baseFill)
        .background(sheenBrush)
        .border(if (elevated) 1.1.dp else 0.9.dp, rimBrush, shape)
}

/**
 * Animated monochrome specular light sweep across sci-fi glass pills and HUD panels.
 */
@Composable
fun Modifier.sciFiSweep(enabled: Boolean = true, durationMs: Int = 3400): Modifier {
    if (!enabled) return this
    val dark = pu.dark
    val transition = rememberInfiniteTransition(label = "sciFiSweep")
    val progress by transition.animateFloat(
        initialValue = -0.6f,
        targetValue = 1.6f,
        animationSpec = infiniteRepeatable(tween(durationMs, easing = LinearEasing), RepeatMode.Restart),
        label = "sweepX",
    )
    val gleam = if (dark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.045f)
    return drawWithContent {
        drawContent()
        val x = size.width * progress
        val band = size.width * 0.28f
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(Color.Transparent, gleam, Color.Transparent),
                start = Offset(x - band, 0f),
                end = Offset(x + band, size.height),
            ),
        )
    }
}

/**
 * Minimalist sci-fi HUD corner brackets drawn cleanly inside a glass container.
 * Strictly monochrome (white on obsidian / black on white).
 */
@Composable
fun Modifier.hudCorners(length: Dp = 10.dp, strokeWidth: Dp = 1.25.dp): Modifier {
    val ink = if (pu.dark) Color.White.copy(alpha = 0.36f) else Color.Black.copy(alpha = 0.26f)
    return drawWithContent {
        drawContent()
        val l = length.toPx()
        val s = strokeWidth.toPx()
        val inset = 8.dp.toPx()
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

/**
 * Pure monochrome sci-fi spatial HUD backdrop:
 * Obsidian / matte white canvas with an ultra-subtle precision micro-grid and soft luminance halo.
 * ZERO neon colors, ZERO blur.
 */
@Composable
fun LiquidGlassBackdrop(modifier: Modifier = Modifier) {
    val dark = pu.dark
    val uiCfg by FeatureForge.uiConfig.collectAsState()
    Box(
        modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    if (dark) listOf(Color(0xFF000000), Color(0xFF060608), Color(0xFF000000))
                    else listOf(Color(0xFFFFFFFF), Color(0xFFF6F6F8), Color(0xFFEFEFF2)),
                ),
            )
            .drawBehind {
                val glow = if (dark) Color.White.copy(alpha = 0.05f) else Color.Black.copy(alpha = 0.03f)
                drawCircle(
                    Brush.radialGradient(
                        listOf(glow, Color.Transparent),
                        center = Offset(size.width * 0.5f, size.height * 0.18f),
                        radius = size.maxDimension * 0.56f,
                    ),
                )
                // Ultra-subtle monochrome sci-fi micro-dot matrix grid (toggled live via FeatureForge)
                if (!uiCfg.showGrid) return@drawBehind
                val step = 34.dp.toPx()
                val dotColor = if (dark) Color.White.copy(alpha = 0.045f) else Color.Black.copy(alpha = 0.04f)
                val r = 0.9.dp.toPx()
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

/** Cross-window background blur is strictly disabled across all windows. */
object WindowGlassHelper {
    fun applyCrossWindowBlur(
        @Suppress("UNUSED_PARAMETER") wm: WindowManager,
        params: WindowManager.LayoutParams,
        @Suppress("UNUSED_PARAMETER") blurRadiusPx: Int = 0,
    ) {
        params.flags = params.flags and WindowManager.LayoutParams.FLAG_BLUR_BEHIND.inv()
        params.blurBehindRadius = 0
    }
}
