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
 * HOPE Liquid Glass surface: crisp translucency, specular rim, and zero background blur.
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
        if (elevated) Color(0xE6181C26) else Color(0xD4141822)
    } else {
        if (elevated) Color(0xF0FFFFFF) else Color(0xE2FFFFFF)
    }
    val sheenBrush = remember(dark, elevated) {
        if (dark) {
            Brush.linearGradient(
                listOf(Color.White.copy(alpha = 0.14f), Color.White.copy(alpha = 0.02f), Color(0xFF7CC8FF).copy(alpha = 0.07f)),
            )
        } else {
            Brush.linearGradient(
                listOf(Color.White.copy(alpha = 0.65f), Color.White.copy(alpha = 0.15f), Color(0xFFD6E6FF).copy(alpha = 0.22f)),
            )
        }
    }
    val rimBrush = remember(dark, elevated) {
        if (dark) {
            Brush.linearGradient(
                listOf(Color.White.copy(alpha = 0.42f), Color(0xFF66B2FF).copy(alpha = 0.16f), Color.White.copy(alpha = 0.24f)),
            )
        } else {
            Brush.linearGradient(
                listOf(Color.White.copy(alpha = 0.96f), Color(0xFFB5C7E6).copy(alpha = 0.45f), Color.White.copy(alpha = 0.78f)),
            )
        }
    }
    val shadowMod = Modifier.dropShadow(
        shape,
        Shadow(
            radius = if (elevated) 20.dp else 10.dp,
            color = (if (dark) Color.Black else Color(0xFF162038)).copy(alpha = if (elevated) 0.28f else 0.11f),
            offset = DpOffset(0.dp, if (elevated) 6.dp else 2.dp),
        ),
    )
    return this
        .then(shadowMod)
        .clip(shape)
        .background(baseFill)
        .background(sheenBrush)
        .border(if (elevated) 1.2.dp else 1.dp, rimBrush, shape)
}

@Composable
fun LiquidGlassBackdrop(modifier: Modifier = Modifier) {
    val c = pu
    val dark = c.dark
    Box(
        modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    if (dark) listOf(Color(0xFF0B0E14), Color(0xFF101521), Color(0xFF0A0D12))
                    else listOf(Color(0xFFF5F8FD), Color(0xFFEEF3FA), Color(0xFFE7EFFA)),
                ),
            )
            .drawBehind {
                val a = if (dark) Color(0xFF1B355E).copy(alpha = 0.40f) else Color(0xFFC3D8FF).copy(alpha = 0.42f)
                val b = if (dark) Color(0xFF143C4A).copy(alpha = 0.30f) else Color(0xFFC8EFEA).copy(alpha = 0.34f)
                drawCircle(Brush.radialGradient(listOf(a, Color.Transparent), Offset(size.width * 0.2f, size.height * 0.18f), size.maxDimension * 0.6f))
                drawCircle(Brush.radialGradient(listOf(b, Color.Transparent), Offset(size.width * 0.85f, size.height * 0.82f), size.maxDimension * 0.6f))
            },
    )
}

/** Blur is intentionally disabled across all windows per owner requirement. */
object WindowGlassHelper {
    fun applyCrossWindowBlur(
        wm: WindowManager,
        params: WindowManager.LayoutParams,
        @Suppress("UNUSED_PARAMETER") blurRadiusPx: Int = 0,
    ) {
        params.flags = params.flags and WindowManager.LayoutParams.FLAG_BLUR_BEHIND.inv()
        params.blurBehindRadius = 0
    }
}
