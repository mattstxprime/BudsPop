package com.matias.budspop.overlay

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.matias.budspop.battery.BatteryState
import com.matias.budspop.data.BudsConfig
import com.matias.budspop.data.ThemeMode
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private const val APPLE_GLOW_AGSL = """
uniform float2 iResolution;
uniform float iTime;
uniform float iProgress;

float sdRoundedBox(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + float2(r);
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}

half4 main(float2 fragCoord) {
    if (iProgress <= 0.001) return half4(0.0);

    float2 center = iResolution * 0.5;
    float2 p = fragCoord - center;
    float cornerR = min(iResolution.x, iResolution.y) * 0.095;
    float dist = -sdRoundedBox(p, center, cornerR);

    float bandWidth = max(48.0, min(iResolution.x, iResolution.y) * 0.14);
    float edgeMask = exp(-max(dist, 0.0) / (bandWidth * 0.28));
    float innerMist = exp(-max(dist, 0.0) / (bandWidth * 0.85)) * 0.26;
    float intensity = clamp(edgeMask + innerMist, 0.0, 1.0);

    float angle = atan(p.y, p.x);
    float wave = sin(angle * 3.0 + iTime * 2.1) * 0.5 + 0.5;
    float wave2 = cos(angle * 2.0 - iTime * 1.55) * 0.5 + 0.5;

    half3 cPink   = half3(1.00, 0.22, 0.58);
    half3 cViolet = half3(0.62, 0.30, 0.96);
    half3 cBlue   = half3(0.22, 0.54, 1.00);
    half3 cCyan   = half3(0.05, 0.90, 0.85);
    half3 cWarm   = half3(1.00, 0.52, 0.32);

    half3 colA = mix(cBlue, cViolet, half(wave));
    half3 colB = mix(cPink, cWarm, half(wave2));
    half3 glowCol = mix(colA, colB, half(0.5 + 0.5 * sin(angle - iTime * 1.2)));
    glowCol = mix(glowCol, cCyan, half(0.22 * wave * (1.0 - wave2)));

    float pulse = 0.88 + 0.12 * sin(iTime * 3.2);
    float alpha = intensity * iProgress * 0.85 * pulse;

    return half4(glowCol * alpha, alpha);
}
"""

@Composable
fun BudsPopupOverlay(
    batteryState: BatteryState,
    config: BudsConfig,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val systemDark = isSystemInDarkTheme()
    val isDark = when (config.themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val colorScheme = if (config.useDynamicColor) {
        if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        MaterialTheme.colorScheme
    }

    val accent = if (config.useDynamicColor) {
        colorScheme.primary
    } else {
        Color(config.accentColorArgb)
    }

    // Single synchronized Animatable(0f) driving both edge glow & card expansion on the exact same frame
    val enterProgress = remember { Animatable(0f) }
    var shaderTime by remember { mutableFloatStateOf(0f) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var isDismissing by remember { mutableStateOf(false) }

    fun triggerDismiss() {
        if (isDismissing) return
        isDismissing = true
        scope.launch {
            enterProgress.animateTo(0f, tween(210))
            onDismiss()
        }
    }

    // Sync start on first attached frame (Choreographer / withFrameNanos) + GPU shader clock
    LaunchedEffect(Unit) {
        withFrameNanos { }
        launch {
            enterProgress.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = 0.62f,
                    stiffness = 320f
                )
            )
        }
        val startNanos = withFrameNanos { it }
        while (isActive) {
            withFrameNanos { frameNanos ->
                shaderTime = (frameNanos - startNanos) / 1_000_000_000f
            }
        }
    }

    LaunchedEffect(batteryState.timestamp, config.displayDurationMs) {
        delay(config.displayDurationMs)
        if (!isDismissing) {
            isDismissing = true
            enterProgress.animateTo(0f, tween(210))
            onDismiss()
        }
    }

    val pushPx = with(density) { 40.dp.toPx() }

    val opacityScale = config.cardOpacity.coerceIn(0.40f, 1.35f)
    val cardBgBrush = if (isDark) {
        Brush.verticalGradient(
            colors = listOf(
                Color(0xFF262630).copy(alpha = (0.60f * opacityScale).coerceIn(0.25f, 0.85f)),
                Color(0xFF121216).copy(alpha = (0.35f * opacityScale).coerceIn(0.15f, 0.65f))
            )
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(
                Color(0xFFFFFFFF).copy(alpha = (0.80f * opacityScale).coerceIn(0.35f, 0.92f)),
                Color(0xFFE8ECF2).copy(alpha = (0.53f * opacityScale).coerceIn(0.22f, 0.72f))
            )
        )
    }

    val primaryText = if (isDark) Color(0xFFF8FAFC) else Color(0xFF111318)
    val secondaryText = if (isDark) Color(0xFFD4D4D8) else Color(0xFF3F3F46)
    val cardShape = RoundedCornerShape(30.dp)

    MaterialTheme(colorScheme = colorScheme) {
        // Full-screen synchronized container: Apple Intelligence edge glow + tap-outside dismiss
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { triggerDismiss() }
                .appleIntelligenceEdgeGlow(
                    progressProvider = { enterProgress.value.coerceIn(0f, 1f) },
                    timeProvider = { shaderTime }
                ),
            contentAlignment = Alignment.BottomCenter
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .graphicsLayer {
                        val p = enterProgress.value
                        val clamped = p.coerceAtLeast(0f)
                        transformOrigin = TransformOrigin(0.5f, 1f)
                        val scale = 0.12f + 0.88f * clamped
                        scaleX = scale
                        scaleY = scale
                        translationY = (1f - p) * pushPx + dragOffsetY
                        alpha = (clamped / 0.25f).coerceIn(0f, 1f)
                    }
                    .clip(cardShape)
                    .background(cardBgBrush)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { /* Consume clicks inside the card */ }
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragEnd = {
                                if (dragOffsetY > 85f) {
                                    triggerDismiss()
                                } else {
                                    dragOffsetY = 0f
                                }
                            },
                            onVerticalDrag = { _, dragAmount ->
                                dragOffsetY = (dragOffsetY + dragAmount).coerceAtLeast(0f)
                            }
                        )
                    }
            ) {
                // Subtle top specular highlight
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                0.0f to Color.White.copy(alpha = if (isDark) 0.08f else 0.25f),
                                0.35f to Color.Transparent
                            )
                        )
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = batteryState.deviceName,
                                color = primaryText,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.BluetoothAudio,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = "Conectado",
                                    color = secondaryText,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }

                        IconButton(
                            onClick = { triggerDismiss() },
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Cerrar",
                                tint = secondaryText.copy(alpha = 0.75f),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(172.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(165.dp)
                                .background(
                                    brush = Brush.radialGradient(
                                        colors = listOf(
                                            accent.copy(alpha = 0.25f),
                                            Color.Transparent
                                        )
                                    ),
                                    shape = CircleShape
                                )
                        )
                        VisualShowcaseContent(
                            config = config,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(168.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    BatteryRowSection(
                        batteryState = batteryState,
                        accent = accent,
                        isDark = isDark,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    )
                }
            }
        }
    }
}

private fun Modifier.appleIntelligenceEdgeGlow(
    progressProvider: () -> Float,
    timeProvider: () -> Float
): Modifier = this.drawWithCache {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val shader = RuntimeShader(APPLE_GLOW_AGSL)
        val brush = ShaderBrush(shader)
        onDrawBehind {
            val p = progressProvider()
            if (p > 0.001f) {
                shader.setFloatUniform("iResolution", size.width, size.height)
                shader.setFloatUniform("iTime", timeProvider())
                shader.setFloatUniform("iProgress", p)
                drawRect(brush = brush)
            }
        }
    } else {
        val sweepColors = listOf(
            Color(0xFF3A86FF),
            Color(0xFF9D4EDD),
            Color(0xFFFF2E93),
            Color(0xFFFF7B54),
            Color(0xFF00F5D4),
            Color(0xFF3A86FF)
        )
        onDrawBehind {
            val p = progressProvider()
            if (p > 0.001f) {
                drawRect(
                    brush = Brush.sweepGradient(sweepColors),
                    alpha = 0.55f * p,
                    style = Stroke(width = 18.dp.toPx())
                )
            }
        }
    }
}

@Composable
private fun BatteryRowSection(
    batteryState: BatteryState,
    accent: Color,
    isDark: Boolean,
    primaryText: Color,
    secondaryText: Color
) {
    val pillBg = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.055f)

    if (batteryState.hasDetailedLevels || batteryState.forceDetailedLayout) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            BatteryPill(
                label = "Izq. (L)",
                icon = Icons.Rounded.Headphones,
                percent = batteryState.left,
                accent = accent,
                pillBg = pillBg,
                primaryText = primaryText,
                secondaryText = secondaryText,
                modifier = Modifier.weight(1f)
            )
            BatteryPill(
                label = "Der. (R)",
                icon = Icons.Rounded.Headphones,
                percent = batteryState.right,
                accent = accent,
                pillBg = pillBg,
                primaryText = primaryText,
                secondaryText = secondaryText,
                modifier = Modifier.weight(1f)
            )
            BatteryPill(
                label = "Estuche",
                icon = Icons.Rounded.Inventory2,
                percent = batteryState.case,
                accent = accent,
                pillBg = pillBg,
                primaryText = primaryText,
                secondaryText = secondaryText,
                modifier = Modifier.weight(1f)
            )
        }
    } else {
        val level = batteryState.single
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = pillBg
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (level != null) Icons.Rounded.BatteryChargingFull else Icons.Rounded.Headphones,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Batería",
                        color = secondaryText,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                if (level != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LinearProgressIndicator(
                            progress = { level / 100f },
                            modifier = Modifier
                                .width(92.dp)
                                .height(4.dp)
                                .clip(CircleShape),
                            color = batteryColor(level, accent),
                            trackColor = secondaryText.copy(alpha = 0.18f),
                            strokeCap = StrokeCap.Round
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "$level%",
                            color = primaryText,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                } else {
                    Text(
                        text = "Conectado",
                        color = primaryText,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun BatteryPill(
    label: String,
    icon: ImageVector,
    percent: Int?,
    accent: Color,
    pillBg: Color,
    primaryText: Color,
    secondaryText: Color,
    modifier: Modifier = Modifier
) {
    val barColor = if (percent != null) batteryColor(percent, accent) else secondaryText.copy(alpha = 0.25f)

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = pillBg
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = secondaryText,
                    modifier = Modifier.size(12.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = label,
                    color = secondaryText,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (percent != null) "$percent%" else "--",
                color = primaryText,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { if (percent != null) percent / 100f else 0f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(CircleShape),
                color = barColor,
                trackColor = secondaryText.copy(alpha = 0.16f),
                strokeCap = StrokeCap.Round
            )
        }
    }
}

private fun batteryColor(percent: Int, accent: Color): Color = when {
    percent <= 15 -> Color(0xFFEF4444)
    percent <= 30 -> Color(0xFFF59E0B)
    else -> accent
}
