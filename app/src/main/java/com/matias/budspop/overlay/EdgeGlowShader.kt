package com.matias.budspop.overlay

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.matias.budspop.data.BudsConfig
import com.matias.budspop.data.GlowStyle

private const val ORGANIC_EDGE_GLOW_AGSL = """
uniform float2 iResolution;
uniform float iTime;
uniform float uProgress;
uniform float iIsDark;
uniform float3 iCol1;
uniform float3 iCol2;
uniform float3 iCol3;
uniform float3 iCol4;

float sdRoundedBox(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + float2(r);
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}

float2 orbitPoint(float angle, float2 halfSize) {
    float2 dir = float2(cos(angle), sin(angle));
    float scale = 1.0 / max(abs(dir.x) / max(halfSize.x, 1.0), abs(dir.y) / max(halfSize.y, 1.0));
    return dir * scale;
}

half4 main(float2 fragCoord) {
    if (uProgress <= 0.001) return half4(0.0);

    float2 res = max(iResolution, float2(1.0));
    float2 uv = fragCoord / res;
    float2 halfRes = res * 0.5;
    float minDim = min(res.x, res.y);
    float aspect = res.x / res.y;

    // 1. Isotropic Water-drop Screen Ripple originating at bottom-center (0.5, 1.0)
    // Corrects X by aspect so the circle stays perfectly round on 16:9, 22:9, foldables, or tablets
    float2 rippleOrigin = float2(0.5, 1.0);
    float2 rDelta = uv - rippleOrigin;
    rDelta.x *= aspect;
    float maxDiag = length(float2(aspect * 0.5, 1.0));
    float rippleDist = length(rDelta);
    float radius = uProgress * maxDiag * 1.12;
    float distToWave = abs(rippleDist - radius);
    float bandWidth = 0.22;

    float envelope = smoothstep(bandWidth, 0.0, distToWave) * smoothstep(0.0, 0.08, uProgress);
    float wave = sin((rippleDist - radius) * 30.0) * envelope;
    float2 invAspectDir = normalize(float2(rDelta.x / max(aspect, 0.01), rDelta.y) + float2(0.0001));
    float2 displacedUV = uv + invAspectDir * wave * 0.045;
    float2 warpedCoord = displacedUV * res;

    // 2. Progressive directional reveal from bottom-center (0.5, 1.0) upward to top edge
    float2 revealDelta = displacedUV - float2(0.5, 1.0);
    revealDelta.x *= aspect * 0.65;
    float normDist = length(revealDelta) / max(maxDiag * 0.95, 0.8);
    float revealFront = uProgress * 1.35;
    float revealMask = 1.0 - smoothstep(revealFront - 0.30, revealFront, normDist);

    // 3. Perimeter distance & exponential falloff using displaced coordinates
    float2 p = warpedCoord - halfRes;
    float cornerR = minDim * 0.095;
    float edgeDist = max(-sdRoundedBox(p, halfRes, cornerR), 0.0);

    float tightRim = exp(-edgeDist / (minDim * 0.018));
    float softBloom = exp(-edgeDist / (minDim * 0.072)) * 0.56;
    float outerFade = 1.0 - smoothstep(0.0, minDim * 0.26, edgeDist);
    float edgeMask = (tightRim + softBloom) * outerFade;

    // 4. 4 orbiting light foci
    float2 l1 = orbitPoint(iTime * 0.85, halfRes);
    float2 l2 = orbitPoint(-iTime * 0.65 + 1.57, halfRes);
    float2 l3 = orbitPoint(iTime * 0.52 + 3.14, halfRes);
    float2 l4 = orbitPoint(-iTime * 0.78 + 4.71, halfRes);

    float focusRadius = minDim * 0.62;
    float w1 = exp(-length(p - l1) / focusRadius);
    float w2 = exp(-length(p - l2) / focusRadius);
    float w3 = exp(-length(p - l3) / focusRadius);
    float w4 = exp(-length(p - l4) / focusRadius);
    float wSum = max(w1 + w2 + w3 + w4, 0.001);

    half3 lightCol = half3(
        (iCol1 * w1 + iCol2 * w2 + iCol3 * w3 + iCol4 * w4) / wSum
    );

    float rimSpec = pow(tightRim, 2.2) * (0.38 + 0.22 * sin(iTime * 2.4 + atan(p.y, p.x) * 2.0));
    float crestBand = smoothstep(0.14, 0.0, distToWave) * smoothstep(0.0, 0.10, uProgress) * (1.0 - smoothstep(0.82, 1.0, uProgress) * 0.65);
    float crestHighlight = pow(crestBand, 1.5) * (0.65 + 0.35 * max(wave, 0.0));
    lightCol = mix(lightCol, half3(1.0, 1.0, 1.0), half(clamp(rimSpec + crestHighlight * 0.55, 0.0, 0.78)));

    float modeGain = mix(0.74, 0.94, iIsDark);
    float edgeAlpha = edgeMask * revealMask * modeGain;
    float rippleAlpha = crestHighlight * 0.34;
    float alpha = clamp((edgeAlpha + rippleAlpha) * smoothstep(0.0, 0.06, uProgress), 0.0, 1.0);

    return half4(lightCol * alpha, alpha);
}
"""

private const val CARD_MESH_BG_AGSL = """
uniform float2 iResolution;
uniform float iTime;
uniform float iIsDark;
uniform float3 iCol1;
uniform float3 iCol2;
uniform float3 iCol3;

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / max(iResolution, float2(1.0));
    float2 p = uv * 2.0 - 1.0;

    float w1 = sin(p.x * 2.2 + iTime * 0.9) * cos(p.y * 1.8 - iTime * 0.7);
    float w2 = sin((p.x + p.y) * 1.9 - iTime * 0.65);
    float w3 = cos(length(p - float2(0.3 * sin(iTime * 0.5), 0.25 * cos(iTime * 0.6))) * 2.6);

    float m1 = smoothstep(-0.8, 0.9, w1);
    float m2 = smoothstep(-0.7, 0.9, w2);
    float m3 = smoothstep(-0.6, 0.9, w3);

    half3 baseDark = half3(0.06, 0.07, 0.10);
    half3 baseLight = half3(0.92, 0.94, 0.98);
    half3 base = mix(baseLight, baseDark, half(iIsDark));

    half3 c1 = half3(iCol1);
    half3 c2 = half3(iCol2);
    half3 c3 = half3(iCol3);

    half3 col = mix(base, c1, half(m1 * 0.55));
    col = mix(col, c2, half(m2 * 0.45));
    col = mix(col, c3, half(m3 * 0.35));

    return half4(col, 1.0);
}
"""

private const val PROGRESSIVE_BLUR_VEIL_AGSL = """
uniform float2 iResolution;
uniform float uProgress;
uniform float iIsDark;

half4 main(float2 fragCoord) {
    if (uProgress <= 0.001) return half4(0.0);

    float2 res = max(iResolution, float2(1.0));
    float2 uv = fragCoord / res;
    float aspect = res.x / res.y;

    float2 delta = uv - float2(0.5, 1.0);
    delta.x *= aspect * 0.68;
    float maxDiag = length(float2(aspect * 0.45, 1.0));
    float normDist = length(delta) / max(maxDiag, 0.8);

    float front = uProgress * 1.38;
    float mask = 1.0 - smoothstep(front - 0.36, front, normDist);

    half3 tint = mix(half3(0.95, 0.96, 0.99), half3(0.04, 0.05, 0.08), half(iIsDark));
    float alpha = mask * smoothstep(0.0, 0.08, uProgress) * mix(0.22, 0.32, iIsDark);

    return half4(tint * alpha, alpha);
}
"""

private fun Color.toFloatArray(): FloatArray = floatArrayOf(red, green, blue)

fun glowPalette(
    config: BudsConfig,
    isDark: Boolean,
    dynamicColors: Triple<Color, Color, Color>? = null
): Array<FloatArray> {
    if (config.useDynamicGlowColors && dynamicColors != null) {
        val (p, s, t) = dynamicColors
        return arrayOf(
            p.toFloatArray(),
            s.toFloatArray(),
            t.toFloatArray(),
            Color(
                red = ((p.red + t.red) * 0.5f).coerceIn(0f, 1f),
                green = ((p.green + t.green) * 0.5f).coerceIn(0f, 1f),
                blue = ((p.blue + t.blue) * 0.5f).coerceIn(0f, 1f)
            ).toFloatArray()
        )
    }

    return when (config.glowStyle) {
        GlowStyle.APPLE_INTELLIGENCE -> if (isDark) arrayOf(
            floatArrayOf(0.16f, 0.85f, 0.96f),
            floatArrayOf(0.58f, 0.32f, 0.98f),
            floatArrayOf(0.22f, 0.52f, 1.00f),
            floatArrayOf(0.96f, 0.38f, 0.74f)
        ) else arrayOf(
            floatArrayOf(0.45f, 0.92f, 0.98f),
            floatArrayOf(0.74f, 0.58f, 1.00f),
            floatArrayOf(0.48f, 0.72f, 1.00f),
            floatArrayOf(1.00f, 0.62f, 0.84f)
        )
        GlowStyle.AURORA -> if (isDark) arrayOf(
            floatArrayOf(0.06f, 0.94f, 0.78f),
            floatArrayOf(0.48f, 0.32f, 0.98f),
            floatArrayOf(0.18f, 0.68f, 1.00f),
            floatArrayOf(0.44f, 0.96f, 0.88f)
        ) else arrayOf(
            floatArrayOf(0.42f, 0.96f, 0.86f),
            floatArrayOf(0.68f, 0.56f, 1.00f),
            floatArrayOf(0.48f, 0.80f, 1.00f),
            floatArrayOf(0.64f, 0.98f, 0.92f)
        )
        GlowStyle.SUNSET -> if (isDark) arrayOf(
            floatArrayOf(1.00f, 0.54f, 0.26f),
            floatArrayOf(0.98f, 0.28f, 0.56f),
            floatArrayOf(1.00f, 0.78f, 0.34f),
            floatArrayOf(0.62f, 0.36f, 0.96f)
        ) else arrayOf(
            floatArrayOf(1.00f, 0.70f, 0.48f),
            floatArrayOf(1.00f, 0.54f, 0.72f),
            floatArrayOf(1.00f, 0.86f, 0.56f),
            floatArrayOf(0.76f, 0.60f, 1.00f)
        )
        GlowStyle.EMERALD -> if (isDark) arrayOf(
            floatArrayOf(0.06f, 0.88f, 0.54f),
            floatArrayOf(0.08f, 0.74f, 0.78f),
            floatArrayOf(0.32f, 0.96f, 0.66f),
            floatArrayOf(0.14f, 0.58f, 0.44f)
        ) else arrayOf(
            floatArrayOf(0.38f, 0.94f, 0.70f),
            floatArrayOf(0.42f, 0.86f, 0.88f),
            floatArrayOf(0.56f, 0.98f, 0.76f),
            floatArrayOf(0.46f, 0.80f, 0.64f)
        )
        GlowStyle.MONOCHROME -> if (isDark) arrayOf(
            floatArrayOf(0.82f, 0.88f, 0.96f),
            floatArrayOf(0.58f, 0.64f, 0.74f),
            floatArrayOf(0.96f, 0.98f, 1.00f),
            floatArrayOf(0.44f, 0.50f, 0.60f)
        ) else arrayOf(
            floatArrayOf(0.72f, 0.78f, 0.88f),
            floatArrayOf(0.86f, 0.90f, 0.96f),
            floatArrayOf(0.60f, 0.68f, 0.78f),
            floatArrayOf(0.94f, 0.96f, 1.00f)
        )
        GlowStyle.CUSTOM -> {
            val c1 = Color(config.customGlowColor1)
            val c2 = Color(config.customGlowColor2)
            val c3 = Color(config.customGlowColor3)
            arrayOf(
                c1.toFloatArray(),
                c2.toFloatArray(),
                c3.toFloatArray(),
                Color(
                    red = ((c1.red + c3.red) * 0.5f).coerceIn(0f, 1f),
                    green = ((c1.green + c3.green) * 0.5f).coerceIn(0f, 1f),
                    blue = ((c1.blue + c3.blue) * 0.5f).coerceIn(0f, 1f)
                ).toFloatArray()
            )
        }
    }
}

fun Modifier.organicEdgeGlow(
    config: BudsConfig,
    isDark: Boolean,
    dynamicColors: Triple<Color, Color, Color>? = null,
    progressProvider: () -> Float,
    timeProvider: () -> Float
): Modifier = this.drawWithCache {
    val palette = glowPalette(config, isDark, dynamicColors)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val shader = RuntimeShader(ORGANIC_EDGE_GLOW_AGSL)
        val brush = ShaderBrush(shader)
        onDrawBehind {
            val p = progressProvider()
            if (p > 0.001f) {
                shader.setFloatUniform("iResolution", size.width, size.height)
                shader.setFloatUniform("iTime", timeProvider())
                shader.setFloatUniform("uProgress", p)
                shader.setFloatUniform("iIsDark", if (isDark) 1f else 0f)
                shader.setFloatUniform("iCol1", palette[0][0], palette[0][1], palette[0][2])
                shader.setFloatUniform("iCol2", palette[1][0], palette[1][1], palette[1][2])
                shader.setFloatUniform("iCol3", palette[2][0], palette[2][1], palette[2][2])
                shader.setFloatUniform("iCol4", palette[3][0], palette[3][1], palette[3][2])
                drawRect(brush = brush, blendMode = BlendMode.Screen)
            }
        }
    } else {
        val colors = palette.map { Color(it[0], it[1], it[2]) } + Color(palette[0][0], palette[0][1], palette[0][2])
        onDrawBehind {
            val p = progressProvider()
            if (p > 0.001f) {
                drawRect(
                    brush = Brush.sweepGradient(colors),
                    alpha = 0.5f * p,
                    style = Stroke(width = 20.dp.toPx()),
                    blendMode = BlendMode.Screen
                )
            }
        }
    }
}

fun Modifier.cinematicCardMesh(
    config: BudsConfig,
    isDark: Boolean,
    dynamicColors: Triple<Color, Color, Color>? = null,
    timeProvider: () -> Float
): Modifier = this.drawWithCache {
    val palette = glowPalette(config, isDark, dynamicColors)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val shader = RuntimeShader(CARD_MESH_BG_AGSL)
        val brush = ShaderBrush(shader)
        onDrawBehind {
            shader.setFloatUniform("iResolution", size.width, size.height)
            shader.setFloatUniform("iTime", timeProvider())
            shader.setFloatUniform("iIsDark", if (isDark) 1f else 0f)
            shader.setFloatUniform("iCol1", palette[0][0], palette[0][1], palette[0][2])
            shader.setFloatUniform("iCol2", palette[1][0], palette[1][1], palette[1][2])
            shader.setFloatUniform("iCol3", palette[2][0], palette[2][1], palette[2][2])
            drawRect(brush = brush)
        }
    } else {
        val colors = palette.take(3).map { Color(it[0], it[1], it[2], 0.55f) }
        onDrawBehind {
            drawRect(brush = Brush.verticalGradient(colors))
        }
    }
}

fun Modifier.progressiveBlurVeil(
    isDark: Boolean,
    progressProvider: () -> Float
): Modifier = this.drawWithCache {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val shader = RuntimeShader(PROGRESSIVE_BLUR_VEIL_AGSL)
        val brush = ShaderBrush(shader)
        onDrawBehind {
            val p = progressProvider()
            if (p > 0.001f) {
                shader.setFloatUniform("iResolution", size.width, size.height)
                shader.setFloatUniform("uProgress", p)
                shader.setFloatUniform("iIsDark", if (isDark) 1f else 0f)
                drawRect(brush = brush)
            }
        }
    } else {
        val fallbackColor = if (isDark) Color(0x520A0C12) else Color(0x38F2F4F8)
        onDrawBehind {
            val p = progressProvider()
            if (p > 0.001f) {
                drawRect(color = fallbackColor.copy(alpha = fallbackColor.alpha * p))
            }
        }
    }
}
