package com.phoneuse.ui.glass

import android.os.Build
import android.view.WindowManager
import androidx.annotation.RequiresApi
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
 * Applies HOPE's Liquid Glass material:
 * - Translucent satin frosted glass fill (~30% sheen, crisp contrast in Light & Dark modes).
 * - Directional top-left Fresnel specular highlight rim + soft bottom bounce rim.
 * - Intentionally does NOT apply an AGSL RenderEffect over child text/icons, so every label,
 *   button, composer field, and tab stays razor-sharp on Xiaomi Pad 6 / HyperOS 2.
 */
@Composable
fun Modifier.liquidGlass(
    shape: Shape = RoundedCornerShape(26.dp),
    @Suppress("UNUSED_PARAMETER") cornerRadius: Dp = 26.dp,
    elevated: Boolean = false,
    @Suppress("UNUSED_PARAMETER") refract: Boolean = false,
    tint: Color? = null,
): Modifier {
    val c = pu
    val dark = c.dark

    val baseFill = tint ?: if (dark) {
        if (elevated) Color(0xE01E202B) else Color(0xCC1A1C26)
    } else {
        if (elevated) Color(0xEBFFFFFF) else Color(0xDCFFFFFF)
    }

    val sheenBrush = remember(dark, elevated) {
        if (dark) {
            Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = if (elevated) 0.12f else 0.08f),
                    Color.White.copy(alpha = 0.02f),
                    Color(0xFF9EB8FF).copy(alpha = 0.05f),
                ),
            )
        } else {
            Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = if (elevated) 0.55f else 0.42f),
                    Color.White.copy(alpha = 0.12f),
                    Color(0xFFDCE6FF).copy(alpha = 0.18f),
                ),
            )
        }
    }

    val rimBrush = remember(dark, elevated) {
        if (dark) {
            Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = if (elevated) 0.34f else 0.22f),
                    Color.White.copy(alpha = 0.07f),
                    Color(0xFF9BB8FF).copy(alpha = if (elevated) 0.24f else 0.14f),
                ),
            )
        } else {
            Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.92f),
                    Color(0xFFBAC6DC).copy(alpha = 0.40f),
                    Color.White.copy(alpha = 0.70f),
                ),
            )
        }
    }

    val shadowMod = if (dark) {
        Modifier.dropShadow(
            shape,
            Shadow(
                radius = if (elevated) 22.dp else 12.dp,
                color = Color.Black.copy(alpha = if (elevated) 0.40f else 0.24f),
                offset = DpOffset(0.dp, if (elevated) 8.dp else 3.dp),
            ),
        )
    } else {
        Modifier
            .dropShadow(
                shape,
                Shadow(
                    radius = if (elevated) 24.dp else 14.dp,
                    color = Color(0xFF1A243B).copy(alpha = if (elevated) 0.13f else 0.08f),
                    offset = DpOffset(0.dp, if (elevated) 8.dp else 4.dp),
                ),
            )
            .dropShadow(
                shape,
                Shadow(
                    radius = 3.dp,
                    color = Color(0xFF1A243B).copy(alpha = 0.05f),
                    offset = DpOffset(0.dp, 1.dp),
                ),
            )
    }

    return this
        .then(shadowMod)
        .clip(shape)
        .background(baseFill)
        .background(sheenBrush)
        .border(width = if (elevated) 1.15.dp else 1.dp, brush = rimBrush, shape = shape)
}

/**
 * Full-screen atmospheric backdrop inside MainActivity.
 * Uses GPU-safe layered radial and linear gradients instead of a full-screen AGSL RuntimeShader
 * so HyperOS 2 / Adreno always renders crisp content above it with zero blank-white frames.
 */
@Composable
fun LiquidGlassBackdrop(modifier: Modifier = Modifier) {
    val c = pu
    val dark = c.dark
    Box(
        modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = if (dark) {
                        listOf(Color(0xFF0E1017), Color(0xFF121622), Color(0xFF0D0F15))
                    } else {
                        listOf(Color(0xFFF3F6FC), Color(0xFFEFF3FA), Color(0xFFE8EEF8))
                    },
                ),
            )
            .drawBehind {
                val glowA = if (dark) Color(0xFF1E3258).copy(alpha = 0.45f) else Color(0xFFBFD4FF).copy(alpha = 0.48f)
                val glowB = if (dark) Color(0xFF332152).copy(alpha = 0.36f) else Color(0xFFD9CCFF).copy(alpha = 0.42f)
                val glowC = if (dark) Color(0xFF134147).copy(alpha = 0.28f) else Color(0xFFBFECE8).copy(alpha = 0.35f)
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(glowA, Color.Transparent),
                        center = Offset(size.width * 0.18f, size.height * 0.16f),
                        radius = size.maxDimension * 0.62f,
                    ),
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(glowB, Color.Transparent),
                        center = Offset(size.width * 0.86f, size.height * 0.80f),
                        radius = size.maxDimension * 0.62f,
                    ),
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(glowC, Color.Transparent),
                        center = Offset(size.width * 0.52f, size.height * 0.44f),
                        radius = size.maxDimension * 0.52f,
                    ),
                )
            },
    )
}

/**
 * Hardware cross-window frosted blur helper for TYPE_ACCESSIBILITY_OVERLAY windows.
 * Strictly gated by WindowManager.isCrossWindowBlurEnabled on API 31+ so HyperOS/MIUI
 * degrades cleanly without visual glitches.
 */
object WindowGlassHelper {
    fun applyCrossWindowBlur(
        wm: WindowManager,
        params: WindowManager.LayoutParams,
        blurRadiusPx: Int = 34,
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            applyApi31Blur(wm, params, blurRadiusPx)
        }
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun applyApi31Blur(wm: WindowManager, params: WindowManager.LayoutParams, blurRadiusPx: Int) {
        val enabled = runCatching { wm.isCrossWindowBlurEnabled }.getOrDefault(false)
        if (enabled) {
            params.flags = params.flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
            params.blurBehindRadius = blurRadiusPx
        } else {
            params.flags = params.flags and WindowManager.LayoutParams.FLAG_BLUR_BEHIND.inv()
            params.blurBehindRadius = 0
        }
    }
}
