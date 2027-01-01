package com.phoneuse.ui.glass

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import com.phoneuse.agent.FeatureForge
import com.phoneuse.ui.theme.pu
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private const val HOPE_CAUSTICS_AGSL = """
uniform float2 iResolution;
uniform float iTime;
uniform float2 iTilt;
uniform float iDark;

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / max(iResolution, float2(1.0));
    float2 p = (uv - 0.5) * 2.0 + iTilt * 0.14;
    float t = iTime * 0.35;

    float c1 = sin(p.x * 3.1 + t) * cos(p.y * 2.7 - t * 0.8);
    float c2 = sin((p.x + p.y) * 4.2 - t * 1.15);
    float caustic = pow(clamp(0.5 + 0.5 * (c1 * 0.6 + c2 * 0.4), 0.0, 1.0), 4.0);

    float radial = clamp(1.0 - length(p - float2(0.0, -0.15)) * 0.72, 0.0, 1.0);
    float lum = caustic * radial * (iDark > 0.5 ? 0.18 : 0.10);

    half3 baseCol = iDark > 0.5 ? half3(0.032, 0.036, 0.044) : half3(0.945, 0.953, 0.965);
    half3 glowCol = iDark > 0.5 ? half3(0.84, 0.92, 0.99) : half3(0.18, 0.22, 0.28);
    half3 outCol = mix(baseCol, glowCol, half(lum));
    return half4(outCol, 1.0);
}
"""

@Composable
fun HopeLivingBackground(
    modifier: Modifier = Modifier,
    tilt: DeviceTilt = rememberDeviceTilt().value,
) {
    val colors = pu
    val graphics by GraphicsSettings.state.collectAsState()
    val uiConfig by FeatureForge.uiConfig.collectAsState()
    val frozen = graphics.lowPowerMode || graphics.reducedMotion

    val phase = if (frozen) {
        0.35f
    } else {
        val transition = rememberInfiniteTransition(label = "hope_living_bg")
        val anim by transition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 14_000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "caustic_phase",
        )
        anim
    }

    val effectivePitch = if (frozen) 0f else tilt.pitch.coerceIn(-1f, 1f)
    val effectiveRoll = if (frozen) 0f else tilt.roll.coerceIn(-1f, 1f)

    val shader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { RuntimeShader(HOPE_CAUSTICS_AGSL) }.getOrNull()
        } else null
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shader != null && !graphics.lowPowerMode) {
            shader.setFloatUniform("iResolution", w, h)
            shader.setFloatUniform("iTime", phase)
            shader.setFloatUniform("iTilt", effectiveRoll, effectivePitch)
            shader.setFloatUniform("iDark", if (colors.dark) 1f else 0f)
            drawRect(brush = ShaderBrush(shader))
        } else {
            val topColor: Color = if (colors.dark) Color(0xFF07090C) else Color(0xFFF3F5F8)
            val midColor: Color = if (colors.dark) Color(0xFF0D1117) else Color(0xFFE9EDF2)
            drawRect(brush = Brush.verticalGradient(listOf(topColor, midColor, topColor)))

            val cx1 = w * (0.32f + 0.08f * cos(phase) + effectiveRoll * 0.06f)
            val cy1 = h * (0.28f + 0.06f * sin(phase * 0.8f) + effectivePitch * 0.06f)
            val causticHighlight: Color = if (colors.dark) Color.White.copy(alpha = 0.085f) else Color.Black.copy(alpha = 0.045f)
            drawCircle(
                brush = Brush.radialGradient(listOf(causticHighlight, Color.Transparent), Offset(cx1, cy1), w * 0.65f),
                radius = w * 0.65f,
                center = Offset(cx1, cy1),
            )
        }

        if (uiConfig.showGrid) {
            val gridColor: Color = if (colors.dark) Color.White.copy(alpha = 0.032f) else Color.Black.copy(alpha = 0.032f)
            val step = (w / 10f).coerceAtLeast(64f)
            var x = (effectiveRoll * 18f) % step
            while (x < w) {
                drawLine(color = gridColor, start = Offset(x, 0f), end = Offset(x, h), strokeWidth = 1f)
                x += step
            }
            var y = (effectivePitch * 18f) % step
            while (y < h) {
                drawLine(color = gridColor, start = Offset(0f, y), end = Offset(w, y), strokeWidth = 1f)
                y += step
            }
        }
    }
}
