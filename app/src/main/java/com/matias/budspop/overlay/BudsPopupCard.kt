package com.matias.budspop.overlay

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Headphones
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.matias.budspop.battery.BatteryState
import com.matias.budspop.data.BudsConfig
import com.matias.budspop.data.ThemeMode
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
fun BudsPopupOverlay(
    batteryState: BatteryState,
    config: BudsConfig,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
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

    var visible by remember { mutableStateOf(false) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(Unit) {
        visible = true
    }

    LaunchedEffect(batteryState.timestamp, config.displayDurationMs) {
        delay(config.displayDurationMs)
        visible = false
        delay(240)
        onDismiss()
    }

    MaterialTheme(colorScheme = colorScheme) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            AnimatedVisibility(
                visible = visible,
                enter = slideInVertically(
                    initialOffsetY = { it / 2 },
                    animationSpec = spring(
                        dampingRatio = 0.80f,
                        stiffness = Spring.StiffnessMedium
                    )
                ) + fadeIn(tween(180)) + scaleIn(
                    initialScale = 0.96f,
                    animationSpec = spring(
                        dampingRatio = 0.82f,
                        stiffness = Spring.StiffnessMedium
                    )
                ),
                exit = slideOutVertically(
                    targetOffsetY = { it / 2 },
                    animationSpec = tween(200)
                ) + fadeOut(tween(160))
            ) {
                val baseAlpha = config.cardOpacity.coerceIn(0.20f, 0.80f)
                val bottomAlpha = (baseAlpha + 0.08f).coerceAtMost(0.86f)

                val cardBgBrush = if (isDark) {
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF18181C).copy(alpha = baseAlpha),
                            Color(0xFF101014).copy(alpha = bottomAlpha)
                        )
                    )
                } else {
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFFFFFFFF).copy(alpha = baseAlpha),
                            Color(0xFFF2F3F7).copy(alpha = bottomAlpha)
                        )
                    )
                }

                val primaryText = if (isDark) Color(0xFFF8FAFC) else Color(0xFF111318)
                val secondaryText = if (isDark) Color(0xFFD4D4D8) else Color(0xFF3F3F46)
                val cardShape = RoundedCornerShape(30.dp)

                // High-transparency borderless glass card (window blur behind is handled by WindowManager)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .offset { IntOffset(0, dragOffsetY.roundToInt().coerceAtLeast(0)) }
                        .clip(cardShape)
                        .background(cardBgBrush)
                        .pointerInput(Unit) {
                            detectVerticalDragGestures(
                                onDragEnd = {
                                    if (dragOffsetY > 80f) {
                                        visible = false
                                        onDismiss()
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
                    // Subtle radial accent tint without any hard edges
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(
                                        accent.copy(alpha = if (isDark) 0.12f else 0.08f),
                                        Color.Transparent
                                    )
                                )
                            )
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(modifier = Modifier.fillMaxWidth()) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .width(34.dp)
                                    .height(4.dp)
                                    .clip(CircleShape)
                                    .background(secondaryText.copy(alpha = 0.28f))
                            )
                            IconButton(
                                onClick = {
                                    visible = false
                                    onDismiss()
                                },
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .size(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Cerrar",
                                    tint = secondaryText.copy(alpha = 0.7f),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        VisualShowcaseContent(
                            config = config,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(164.dp)
                        )

                        Spacer(modifier = Modifier.height(6.dp))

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
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(accent)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Conectado",
                                color = secondaryText,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))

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
}

@Composable
private fun BatteryRowSection(
    batteryState: BatteryState,
    accent: Color,
    isDark: Boolean,
    primaryText: Color,
    secondaryText: Color
) {
    val pillBg = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.06f)

    if (batteryState.hasDetailedLevels || batteryState.forceDetailedLayout) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            BatteryPill(
                label = "L",
                percent = batteryState.left,
                accent = accent,
                pillBg = pillBg,
                primaryText = primaryText,
                secondaryText = secondaryText,
                modifier = Modifier.weight(1f)
            )
            BatteryPill(
                label = "R",
                percent = batteryState.right,
                accent = accent,
                pillBg = pillBg,
                primaryText = primaryText,
                secondaryText = secondaryText,
                modifier = Modifier.weight(1f)
            )
            BatteryPill(
                label = "Estuche",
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
    percent: Int?,
    accent: Color,
    pillBg: Color,
    primaryText: Color,
    secondaryText: Color,
    modifier: Modifier = Modifier
) {
    val barColor = if (percent != null) batteryColor(percent, accent) else secondaryText.copy(alpha = 0.25f)
    val animatedProgress = remember(percent) { Animatable(percent?.div(100f) ?: 0f) }
    LaunchedEffect(percent) {
        if (percent != null) {
            animatedProgress.animateTo(
                targetValue = percent / 100f,
                animationSpec = tween(380)
            )
        }
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = pillBg
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = label,
                color = secondaryText,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = if (percent != null) "$percent%" else "--",
                color = primaryText,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { if (percent != null) animatedProgress.value else 0f },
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
