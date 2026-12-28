package com.phoneuse.ui.glass

import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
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
        if (elevated) Color(0xEB0D0D10) else Color(0xD608080A)
    } else {
        if (elevated) Color(0xF2FFFFFF) else Color(0xE4F7F7F9)
    }

    val sheenBrush = remember(dark, elevated) {
        if (dark) {
            Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = if (elevated) 0.13f else 0.08f),
                    Color.White.copy(alpha = 0.02f),
                    Color.White.copy(alpha = if (elevated) 0.06f else 0.03f),
                ),
            )
        } else {
            Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = 0.72f),
                    Color.Black.copy(alpha = 0.02f),
                    Color.White.copy(alpha = 0.45f),
                ),
            )
        }
    }

    val rimBrush = remember(dark, elevated) {
        if (dark) {
            Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = if (elevated) 0.36f else 0.22f),
                    Color.White.copy(alpha = 0.07f),
                    Color.White.copy(alpha = if (elevated) 0.20f else 0.12f),
                ),
            )
        } else {
            Brush.linearGradient(
                listOf(
                    Color.Black.copy(alpha = if (elevated) 0.24f else 0.15f),
                    Color.Black.copy(alpha = 0.05f),
                    Color.Black.copy(alpha = if (elevated) 0.16f else 0.10f),
                ),
            )
        }
    }

    val shadowMod = Modifier.dropShadow(
        shape,
        Shadow(
            radius = if (elevated) 18.dp else 10.dp,
            color = Color.Black.copy(alpha = if (dark) (if (elevated) 0.46f else 0.28f) else (if (elevated) 0.12f else 0.07f)),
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
 * Minimalist sci-fi HUD corner ticks drawn cleanly inside a glass container.
 * Strictly monochrome (white on obsidian / black on white).
 */
@Composable
fun Modifier.hudCorners(length: Dp = 10.dp, strokeWidth: Dp = 1.25.dp): Modifier {
    val ink = if (pu.dark) Color.White.copy(alpha = 0.32f) else Color.Black.copy(alpha = 0.24f)
    return drawWithContent {
        drawContent()
        val l = length.toPx()
        val s = strokeWidth.toPx()
        val inset = 8.dp.toPx()
        val w = size.width
        val h = size.height
        if (w > inset * 2 + l && h > inset * 2 + l) {
            // Top-left
            drawLine(ink, Offset(inset, inset), Offset(inset + l, inset), s)
            drawLine(ink, Offset(inset, inset), Offset(inset, inset + l), s)
            // Top-right
            drawLine(ink, Offset(w - inset, inset), Offset(w - inset - l, inset), s)
            drawLine(ink, Offset(w - inset, inset), Offset(w - inset, inset + l), s)
            // Bottom-left
            drawLine(ink, Offset(inset, h - inset), Offset(inset + l, h - inset), s)
            drawLine(ink, Offset(inset, h - inset), Offset(inset, h - inset - l), s)
            // Bottom-right
            drawLine(ink, Offset(w - inset, h - inset), Offset(w - inset - l, h - inset), s)
            drawLine(ink, Offset(w - inset, h - inset), Offset(w - inset, h - inset - l), s)
        }
    }
}

/** Pure monochrome spatial backdrop (obsidian glass / matte white, subtle luminance depth, zero neon). */
@Composable
fun LiquidGlassBackdrop(modifier: Modifier = Modifier) {
    val dark = pu.dark
    Box(
        modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    if (dark) listOf(Color(0xFF000000), Color(0xFF070709), Color(0xFF000000))
                    else listOf(Color(0xFFFFFFFF), Color(0xFFF6F6F8), Color(0xFFF0F0F3)),
                ),
            )
            .drawBehind {
                val glow = if (dark) Color.White.copy(alpha = 0.055f) else Color.Black.copy(alpha = 0.035f)
                drawCircle(
                    Brush.radialGradient(
                        listOf(glow, Color.Transparent),
                        center = Offset(size.width * 0.5f, size.height * 0.20f),
                        radius = size.maxDimension * 0.58f,
                    ),
                )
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
