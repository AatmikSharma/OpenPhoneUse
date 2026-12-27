package com.phoneuse.ui.glass

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.RenderEffect as ComposeRenderEffect

/**
 * AGSL (Android Graphics Shading Language) RuntimeShaders for HOPE's Liquid Glass engine.
 * Runs hardware-accelerated refraction, chromatic edge dispersion, Fresnel specular highlights,
 * and organic voice-reactive liquid caustics on Android 13+ (API 33+, Xiaomi Pad 6 HyperOS 2),
 * with safe fallbacks below API 33.
 */
object LiquidGlassShaders {

    /**
     * Optical refraction + multi-band chromatic dispersion + directional Fresnel rim shader
     * applied to in-app Compose subtrees via RenderEffect.createRuntimeShaderEffect.
     */
    const val GLASS_REFRACTION_AGSL = """
        uniform shader composable;
        uniform float2 resolution;
        uniform float cornerRadius;
        uniform float refractionStrength;
        uniform float chromaticOffset;
        uniform float isDark;

        float sdRoundedBox(float2 p, float2 b, float r) {
            float2 q = abs(p) - b + float2(r);
            return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
        }

        half4 main(float2 fragCoord) {
            float2 res = max(resolution, float2(1.0));
            float2 center = res * 0.5;
            float2 p = fragCoord - center;
            float r = min(cornerRadius, min(center.x, center.y));
            float d = sdRoundedBox(p, center, r);

            float edgeWidth = max(14.0, r * 0.65);
            float rimFactor = smoothstep(-edgeWidth, 0.0, d);
            float2 normalDir = normalize(p + float2(0.0001));

            float bend = rimFactor * rimFactor * refractionStrength;
            float2 baseUv = clamp(fragCoord - normalDir * bend, float2(0.5), res - float2(0.5));

            float disp = rimFactor * chromaticOffset;
            float2 uvR = clamp(baseUv - normalDir * disp, float2(0.5), res - float2(0.5));
            float2 uvB = clamp(baseUv + normalDir * disp, float2(0.5), res - float2(0.5));

            half4 cR = composable.eval(uvR);
            half4 cG = composable.eval(baseUv);
            half4 cB = composable.eval(uvB);
            half4 color = half4(cR.r, cG.g, cB.b, cG.a);

            float2 lightDir = normalize(float2(-0.65, -0.76));
            float specAlign = max(dot(normalDir, lightDir), 0.0);
            float edgeLine = smoothstep(-3.0, -0.2, d) * (1.0 - smoothstep(-0.2, 1.0, d));
            float spec = pow(specAlign, 2.2) * edgeLine * (isDark > 0.5 ? 0.34 : 0.48);
            float innerSheen = pow(max(1.0 - (fragCoord.y / res.y), 0.0), 3.0) * (isDark > 0.5 ? 0.06 : 0.12);

            color.rgb = clamp(color.rgb + half3(spec + innerSheen), half3(0.0), half3(1.0));
            return color;
        }
    """

    /**
     * Procedural optical glass sphere for floating overlays (where Android SurfaceFlinger
     * forbids reading raw pixels behind another app's window). Renders live liquid caustics,
     * voice-driven ripples, chromatic Fresnel rim, and studio specular highlights.
     */
    const val LIQUID_ORB_AGSL = """
        uniform float2 resolution;
        uniform float time;
        uniform float voiceLevel;
        uniform float activeMode; // 0 = idle, 1 = listening/voice, 2 = acting/working, 3 = asking
        uniform float isDark;

        half4 main(float2 fragCoord) {
            float2 res = max(resolution, float2(1.0));
            float2 uv = (fragCoord / res) * 2.0 - 1.0;
            float r = length(uv);
            if (r > 1.0) {
                return half4(0.0);
            }

            float z = sqrt(max(1.0 - r * r, 0.0001));
            float3 n = normalize(float3(uv.x, uv.y, z));
            float fresnel = pow(1.0 - z, 2.4);

            float amp = 0.08 + voiceLevel * 0.25 + (activeMode > 0.5 ? 0.06 : 0.0);
            float wave1 = sin(uv.x * 4.5 + time * 2.4) * cos(uv.y * 4.2 - time * 1.9);
            float wave2 = sin((uv.x - uv.y) * 5.8 - time * 3.1 + voiceLevel * 6.0);
            float caustic = (wave1 * 0.55 + wave2 * 0.45) * amp;

            float3 baseCore = isDark > 0.5 ? float3(0.11, 0.12, 0.16) : float3(0.95, 0.96, 0.99);
            float3 tintA = activeMode > 2.5
                ? float3(0.96, 0.62, 0.28)
                : (activeMode > 1.5
                    ? float3(0.36, 0.62, 1.00)
                    : (activeMode > 0.5
                        ? float3(0.24, 0.88, 0.80)
                        : float3(0.68, 0.76, 0.92)));
            float3 tintB = isDark > 0.5 ? float3(0.55, 0.68, 0.98) : float3(0.42, 0.56, 0.95);

            float energy = clamp(0.18 + voiceLevel * 0.72 + (activeMode > 0.5 ? 0.22 : 0.0), 0.0, 1.0);
            float3 fluid = mix(baseCore, mix(tintA, tintB, 0.5 + 0.5 * wave1), energy * (0.35 + 0.45 * fresnel) + max(caustic, 0.0));

            float rimMask = smoothstep(0.62, 0.98, r);
            float angle = atan(uv.y, uv.x) + time * 0.9;
            float3 prism = float3(
                0.5 + 0.5 * sin(angle),
                0.5 + 0.5 * sin(angle + 2.094),
                0.5 + 0.5 * sin(angle + 4.188)
            );
            fluid += prism * rimMask * (0.14 + voiceLevel * 0.28);

            float3 lightTop = normalize(float3(-0.48, -0.62, 0.62));
            float specMain = pow(max(dot(n, lightTop), 0.0), 26.0) * 0.78;
            float specSoft = pow(max(dot(n, lightTop), 0.0), 5.0) * (isDark > 0.5 ? 0.22 : 0.34);
            float3 lightBounce = normalize(float3(0.40, 0.70, 0.45));
            float bounce = pow(max(dot(n, lightBounce), 0.0), 8.0) * 0.22;

            float3 col = fluid + float3(specMain + specSoft + bounce) + float3(fresnel * (isDark > 0.5 ? 0.32 : 0.24));
            float alpha = smoothstep(1.0, 0.93, r) * (isDark > 0.5 ? 0.86 : 0.84);
            return half4(clamp(col, float3(0.0), float3(1.0)), alpha);
        }
    """

    /**
     * Subtle atmospheric luminance backdrop inside MainActivity so Liquid Glass
     * translucency and refraction have real ambient depth in both Light and Dark themes.
     */
    const val AMBIENT_MESH_AGSL = """
        uniform float2 resolution;
        uniform float time;
        uniform float isDark;

        half4 main(float2 fragCoord) {
            float2 res = max(resolution, float2(1.0));
            float2 uv = fragCoord / res;

            float2 c1 = float2(0.18 + 0.06 * sin(time * 0.22), 0.16 + 0.05 * cos(time * 0.18));
            float2 c2 = float2(0.84 + 0.05 * cos(time * 0.19), 0.78 + 0.06 * sin(time * 0.24));
            float2 c3 = float2(0.52 + 0.07 * sin(time * 0.15 + 1.4), 0.42 + 0.06 * cos(time * 0.17));

            float g1 = exp(-dot(uv - c1, uv - c1) * 4.5);
            float g2 = exp(-dot(uv - c2, uv - c2) * 3.8);
            float g3 = exp(-dot(uv - c3, uv - c3) * 5.2);

            if (isDark > 0.5) {
                float3 bg = float3(0.065, 0.070, 0.088);
                bg += float3(0.06, 0.09, 0.16) * g1;
                bg += float3(0.07, 0.05, 0.14) * g2;
                bg += float3(0.03, 0.08, 0.10) * g3;
                return half4(bg, 1.0);
            } else {
                float3 bg = float3(0.955, 0.962, 0.980);
                bg += float3(0.035, 0.025, 0.015) * g1;
                bg -= float3(0.030, 0.018, 0.004) * g2;
                bg += float3(0.020, 0.025, 0.030) * g3;
                return half4(clamp(bg, float3(0.0), float3(1.0)), 1.0);
            }
        }
    """

    fun createGlassRefractionEffect(
        widthPx: Float,
        heightPx: Float,
        cornerRadiusPx: Float,
        dark: Boolean,
        refractionStrength: Float = 4.0f,
        chromaticOffset: Float = 0.80f,
    ): ComposeRenderEffect? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        if (widthPx < 2f || heightPx < 2f) return null
        return runCatching {
            createApi33Refraction(widthPx, heightPx, cornerRadiusPx, dark, refractionStrength, chromaticOffset)
        }.getOrNull()
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun createApi33Refraction(
        widthPx: Float,
        heightPx: Float,
        cornerRadiusPx: Float,
        dark: Boolean,
        refractionStrength: Float,
        chromaticOffset: Float,
    ): ComposeRenderEffect {
        val shader = RuntimeShader(GLASS_REFRACTION_AGSL).apply {
            setFloatUniform("resolution", widthPx, heightPx)
            setFloatUniform("cornerRadius", cornerRadiusPx)
            setFloatUniform("refractionStrength", refractionStrength)
            setFloatUniform("chromaticOffset", chromaticOffset)
            setFloatUniform("isDark", if (dark) 1f else 0f)
        }
        return RenderEffect.createRuntimeShaderEffect(shader, "composable").asComposeRenderEffect()
    }

    fun createBackdropBlurEffect(radiusPx: Float): ComposeRenderEffect? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || radiusPx <= 0.5f) return null
        return runCatching { createApi31Blur(radiusPx) }.getOrNull()
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun createApi31Blur(radiusPx: Float): ComposeRenderEffect =
        RenderEffect.createBlurEffect(radiusPx, radiusPx, Shader.TileMode.CLAMP).asComposeRenderEffect()
}
