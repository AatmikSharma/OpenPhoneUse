package com.phoneuse.ui.glass

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import android.view.WindowManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.phoneuse.ui.theme.pu

/**
 * Applies HOPE's Liquid Glass material:
 * - Translucent satin frosted glass fill (~30% sheen, crisp contrast in Light & Dark modes).
 * - Directional top-left Fresnel specular highlight rim + soft bottom bounce rim.
 * - AGSL RuntimeShader edge refraction & chromatic dispersion on Android 13+ (API 33+)
 *   when [refract] is enabled, with a safe fallback below API 33.
 */
@Composable
fun Modifier.liquidGlass(
    shape: Shape = RoundedCornerShape(26.dp),
    cornerRadius: Dp = 26.dp,
    elevated: Boolean = false,
    refract: Boolean = false,
    tint: Color? = null,
): Modifier {
    val c = pu
    val dark = c.dark
    val density = LocalDensity.current
    var measured by remember { mutableStateOf(IntSize.Zero) }

    val baseFill = tint ?: if (dark) {
        if (elevated) Color(0xCC1E202B) else Color(0xB81A1C26)
    } else {
        if (elevated) Color(0xE0FFFFFF) else Color(0xCCFFFFFF)
    }

    val sheenBrush = remember(dark, elevated) {
        if (dark) {
            Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = if (elevated) 0.13f else 0.08f),
                    Color.White.copy(alpha = 0.02f),
                    Color(0xFF9EB8FF).copy(alpha = 0.05f),
                ),
            )
        } else {
            Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = if (elevated) 0.65f else 0.48f),
                    Color.White.copy(alpha = 0.14f),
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
                    Color(0xFFBAC6DC).copy(alpha = 0.36f),
                    Color.White.copy(alpha = 0.65f),
                ),
            )
        }
    }

    val shaderEffect = if (refract && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && measured.width > 4 && measured.height > 4) {
        val rPx = with(density) { cornerRadius.toPx() }
        remember(measured, rPx, dark) {
            LiquidGlassShaders.createGlassRefractionEffect(
                widthPx = measured.width.toFloat(),
                heightPx = measured.height.toFloat(),
                cornerRadiusPx = rPx,
                dark = dark,
                refractionStrength = if (elevated) 4.4f else 2.8f,
                chromaticOffset = if (elevated) 0.80f else 0.50f,
            )
        }
    } else {
        null
    }

    val shadowMod = if (dark) {
        Modifier.dropShadow(
            shape,
            Shadow(
                radius = if (elevated) 24.dp else 12.dp,
                color = Color.Black.copy(alpha = if (elevated) 0.42f else 0.24f),
                offset = DpOffset(0.dp, if (elevated) 8.dp else 3.dp),
            ),
        )
    } else {
        Modifier
            .dropShadow(
                shape,
                Shadow(
                    radius = if (elevated) 28.dp else 16.dp,
                    color = Color(0xFF1A243B).copy(alpha = if (elevated) 0.14f else 0.08f),
                    offset = DpOffset(0.dp, if (elevated) 10.dp else 4.dp),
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
        .onSizeChanged { if (refract) measured = it }
        .graphicsLayer {
            if (shaderEffect != null) {
                renderEffect = shaderEffect
            }
        }
        .clip(shape)
        .background(baseFill)
        .background(sheenBrush)
        .border(width = if (elevated) 1.15.dp else 1.dp, brush = rimBrush, shape = shape)
}

/**
 * Full-screen atmospheric backdrop inside MainActivity.
 * Uses AGSL AMBIENT_MESH_AGSL on Android 13+ (API 33+) with a radial-gradient fallback below API 33.
 */
@Composable
fun LiquidGlassBackdrop(modifier: Modifier = Modifier) {
    val c = pu
    val dark = c.dark
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && Api33AmbientBackdrop(dark, modifier)) {
        return
    }
    Box(
        modifier
            .fillMaxSize()
            .background(c.bg)
            .drawBehind {
                val glowA = if (dark) Color(0xFF1C2944).copy(alpha = 0.42f) else Color(0xFFDCE6FA).copy(alpha = 0.55f)
                val glowB = if (dark) Color(0xFF281D3D).copy(alpha = 0.34f) else Color(0xFFEBE4FA).copy(alpha = 0.45f)
                drawCircle(
                    brush = Brush.radialGradient(listOf(glowA, Color.Transparent), Offset(size.width * 0.2f, size.height * 0.18f), size.maxDimension * 0.65f),
                )
                drawCircle(
                    brush = Brush.radialGradient(listOf(glowB, Color.Transparent), Offset(size.width * 0.85f, size.height * 0.82f), size.maxDimension * 0.65f),
                )
            },
    )
}

/**
 * Hardware cross-window frosted blur helper for TYPE_ACCESSIBILITY_OVERLAY windows
 * (where Android blocks raw pixel sampling behind other apps).
 * Strictly gated by WindowManager.isCrossWindowBlurEnabled on API 31+ so HyperOS/MIUI
 * degrades cleanly without visual glitches.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun Api33AmbientBackdrop(dark: Boolean, modifier: Modifier): Boolean {
    var timeSec by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val startMs = withFrameMillis { it }
        while (true) {
            withFrameMillis { now ->
                val next = ((now - startMs) / 1000f)
                if (next - timeSec >= 0.05f) timeSec = next
            }
        }
    }
    val shader = remember {
        runCatching { RuntimeShader(LiquidGlassShaders.AMBIENT_MESH_AGSL) }.getOrNull()
    } ?: return false
    Canvas(modifier.fillMaxSize()) {
        shader.setFloatUniform("resolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
        shader.setFloatUniform("time", timeSec)
        shader.setFloatUniform("isDark", if (dark) 1f else 0f)
        drawRect(brush = ShaderBrush(shader))
    }
    return true
}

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
