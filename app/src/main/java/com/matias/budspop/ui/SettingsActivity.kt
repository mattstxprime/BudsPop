package com.matias.budspop.ui

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.os.LocaleListCompat
import com.matias.budspop.R
import com.matias.budspop.battery.BatteryState
import com.matias.budspop.battery.BatteryStateRepository
import com.matias.budspop.battery.BluetoothClassFilter
import com.matias.budspop.data.AppLanguage
import com.matias.budspop.data.BudsConfig
import com.matias.budspop.data.BudsPrefs
import com.matias.budspop.data.CardMediaMode
import com.matias.budspop.data.DismissMode
import com.matias.budspop.data.GlowStyle
import com.matias.budspop.data.ThemeMode
import com.matias.budspop.overlay.OverlayController
import com.matias.budspop.overlay.cinematicCardMesh
import com.matias.budspop.service.BudsMonitorService
import com.matias.budspop.service.BudsNotificationListenerService
import kotlinx.coroutines.isActive
import java.io.File
import kotlin.math.roundToInt

private data class PairedDeviceInfo(
    val name: String,
    val address: String,
    val btClass: BluetoothClass?,
    val isHeadphoneDefault: Boolean
)

class SettingsActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        BudsMonitorService.start(this)
        setContent {
            val prefs = remember { BudsPrefs(this) }
            var config by remember { mutableStateOf(prefs.load()) }

            val systemDark = isSystemInDarkTheme()
            val isDark = when (config.themeMode) {
                ThemeMode.SYSTEM -> systemDark
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            val scheme = if (isDark) dynamicDarkColorScheme(this) else dynamicLightColorScheme(this)

            MaterialTheme(colorScheme = scheme) {
                SettingsScreen(
                    config = config,
                    isDark = isDark,
                    onConfigChange = { updated ->
                        config = updated
                        prefs.save(updated)
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun SettingsScreen(
    config: BudsConfig,
    isDark: Boolean,
    onConfigChange: (BudsConfig) -> Unit
) {
    val context = LocalContext.current
    val prefs = remember { BudsPrefs(context) }

    var hasOverlayPerm by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var hasBtPerm by remember { mutableStateOf(checkBtPermission(context)) }
    var hasNotifPerm by remember { mutableStateOf(isNotificationListenerEnabled(context)) }

    val btPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        hasBtPerm = checkBtPermission(context)
    }

    val mediaPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val imported = prefs.importMediaAsset(uri)
            if (imported != null) {
                val (mode, path) = imported
                val updated = when (mode) {
                    CardMediaMode.VIDEO -> config.copy(mediaMode = mode, customVideoPath = path)
                    CardMediaMode.IMAGE -> config.copy(mediaMode = mode, customImagePath = path)
                    CardMediaMode.CINEMATIC_SHADER -> config.copy(mediaMode = mode)
                }
                onConfigChange(updated)
            }
        }
    }

    val audioPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val path = prefs.importAudioAsset(uri)
            if (path != null) {
                onConfigChange(config.copy(customPhoneSoundPath = path, playPhoneConnectSound = true))
            }
        }
    }

    LaunchedEffect(Unit) {
        hasOverlayPerm = Settings.canDrawOverlays(context)
        hasBtPerm = checkBtPermission(context)
        hasNotifPerm = isNotificationListenerEnabled(context)
        syncRealConnectionState(context)
    }

    val liveBattery by BatteryStateRepository.batteryFlow.collectAsState()
    val isConnected by BatteryStateRepository.isConnectedFlow.collectAsState()
    val pairedDevices = remember(hasBtPerm) { loadPairedDevices(context) }

    val scheme = MaterialTheme.colorScheme
    val dynamicGlowTriple = Triple(scheme.primary, scheme.secondary, scheme.tertiary)

    var previewTime by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        while (isActive) {
            withFrameNanos { now -> previewTime = (now - start) / 1_000_000_000f }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = stringResource(R.string.settings_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Live Connection Status Card
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(132.dp)
                        .clip(RoundedCornerShape(28.dp))
                        .cinematicCardMesh(
                            config = config,
                            isDark = isDark,
                            dynamicColors = dynamicGlowTriple,
                            timeProvider = { previewTime }
                        )
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0.0f to Color.Transparent,
                                    1.0f to if (isDark) Color(0xC80B0D12) else Color(0xCCF4F6FA)
                                )
                            )
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = if (isConnected) {
                                    liveBattery?.deviceName ?: config.targetDeviceName
                                } else {
                                    stringResource(R.string.status_disconnected)
                                },
                                color = if (isDark) Color.White else Color(0xFF0F172A),
                                fontSize = 20.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = if (isConnected) {
                                    stringResource(R.string.status_connected_subtitle, glowLabel(config.glowStyle))
                                } else {
                                    stringResource(R.string.status_last_device, config.targetDeviceName)
                                },
                                color = if (isDark) Color(0xFFD4D4D8) else Color(0xFF475569),
                                fontSize = 12.sp
                            )
                        }

                        if (isConnected) {
                            val b = liveBattery
                            val statusLine = when {
                                b != null && b.hasDetailedLevels -> {
                                    val l = b.left?.let { "$it%" } ?: "--"
                                    val r = b.right?.let { "$it%" } ?: "--"
                                    val c = b.case?.let { "$it%" } ?: "--"
                                    stringResource(R.string.status_battery_summary, l, r, c)
                                }
                                b?.single != null -> "${stringResource(R.string.battery_label)}: ${b.single}%"
                                else -> stringResource(R.string.status_reading_battery)
                            }
                            Text(
                                text = statusLine,
                                color = if (isDark) Color(0xFFE2E8F0) else Color(0xFF1E293B),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                // Single Preview Button
                Button(
                    onClick = {
                        if (!Settings.canDrawOverlays(context)) {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:${context.packageName}")
                                )
                            )
                        } else {
                            val previewState = liveBattery ?: BatteryState(
                                deviceName = config.targetDeviceName,
                                left = null,
                                right = null,
                                case = null,
                                forceDetailedLayout = true
                            )
                            OverlayController.show(
                                context = context,
                                batteryState = previewState,
                                force = true,
                                overrideConfig = config
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.btn_preview_overlay), fontWeight = FontWeight.SemiBold)
                }

                // Video / Image Background Slot
                CleanSection(title = stringResource(R.string.section_card_bg)) {
                    val activePath = when (config.mediaMode) {
                        CardMediaMode.VIDEO -> config.customVideoPath
                        CardMediaMode.IMAGE -> config.customImagePath
                        CardMediaMode.CINEMATIC_SHADER -> null
                    }

                    FilledTonalButton(
                        onClick = { mediaPicker.launch(arrayOf("video/*", "image/*")) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Icon(Icons.Rounded.VideoLibrary, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.btn_pick_media))
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = activePath?.let { File(it).name } ?: stringResource(R.string.media_default_shader),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = mediaModeLabel(config.mediaMode),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (activePath != null) {
                            IconButton(onClick = {
                                onConfigChange(
                                    config.copy(
                                        mediaMode = CardMediaMode.CINEMATIC_SHADER,
                                        customVideoPath = null,
                                        customImagePath = null
                                    )
                                )
                            }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.cd_reset))
                            }
                        }
                    }
                }

                // Lighting Colors Section (Presets + Material You + Custom Swatches)
                CleanSection(title = stringResource(R.string.section_glow_colors)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                stringResource(R.string.glow_dynamic_title),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                stringResource(R.string.glow_dynamic_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = config.useDynamicGlowColors,
                            onCheckedChange = { onConfigChange(config.copy(useDynamicGlowColors = it)) }
                        )
                    }

                    if (!config.useDynamicGlowColors) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = stringResource(R.string.glow_presets_label),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            GlowStyle.entries.forEach { style ->
                                FilterChip(
                                    selected = config.glowStyle == style,
                                    onClick = { onConfigChange(config.copy(glowStyle = style)) },
                                    label = { Text(glowLabel(style)) }
                                )
                            }
                        }

                        if (config.glowStyle == GlowStyle.CUSTOM) {
                            Spacer(modifier = Modifier.height(12.dp))
                            val swatches = listOf(
                                0xFF38BDF8L, 0xFFA855F7L, 0xFFF43F5EL,
                                0xFF10B981L, 0xFFF59E0BL, 0xFFFFFFFFL
                            )
                            CustomColorRow(
                                label = stringResource(R.string.glow_custom_primary),
                                selectedArgb = config.customGlowColor1,
                                swatches = swatches,
                                onSelect = { onConfigChange(config.copy(customGlowColor1 = it)) }
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            CustomColorRow(
                                label = stringResource(R.string.glow_custom_secondary),
                                selectedArgb = config.customGlowColor2,
                                swatches = swatches,
                                onSelect = { onConfigChange(config.copy(customGlowColor2 = it)) }
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            CustomColorRow(
                                label = stringResource(R.string.glow_custom_accent),
                                selectedArgb = config.customGlowColor3,
                                swatches = swatches,
                                onSelect = { onConfigChange(config.copy(customGlowColor3 = it)) }
                            )
                        }
                    }
                }

                // Overlay Background Effects (Aura & Progressive Blur)
                CleanSection(title = stringResource(R.string.section_bg_effects)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                stringResource(R.string.aura_toggle_title),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                stringResource(R.string.aura_toggle_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = config.enableAuraEffect,
                            onCheckedChange = { onConfigChange(config.copy(enableAuraEffect = it)) }
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                stringResource(R.string.blur_toggle_title),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                stringResource(R.string.blur_toggle_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = config.enableBlurEffect,
                            onCheckedChange = { onConfigChange(config.copy(enableBlurEffect = it)) }
                        )
                    }

                    if (config.enableBlurEffect) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(stringResource(R.string.blur_intensity), style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "${config.blurRadiusDp.roundToInt()} dp",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Slider(
                            value = config.blurRadiusDp,
                            onValueChange = { onConfigChange(config.copy(blurRadiusDp = it)) },
                            valueRange = 8f..50f
                        )
                    }
                }

                // Timing, Theme & Language
                CleanSection(title = stringResource(R.string.section_timing_appearance)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(stringResource(R.string.reveal_speed_label), style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "${config.revealDurationMs} ms",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Slider(
                        value = config.revealDurationMs.toFloat(),
                        onValueChange = {
                            val snapped = (it / 50f).roundToInt() * 50L
                            onConfigChange(config.copy(revealDurationMs = snapped.coerceIn(300L, 1500L)))
                        },
                        valueRange = 300f..1500f
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(stringResource(R.string.data_delay_label), style = MaterialTheme.typography.bodyMedium)
                        Text(
                            String.format("%.1fs", config.dataDelayMs / 1000f),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Slider(
                        value = config.dataDelayMs.toFloat(),
                        onValueChange = {
                            val snapped = (it / 500f).roundToInt() * 500L
                            onConfigChange(config.copy(dataDelayMs = snapped.coerceIn(0L, 5000L)))
                        },
                        steps = 9,
                        valueRange = 0f..5000f
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = stringResource(R.string.theme_label),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        ThemeMode.entries.forEachIndexed { index, mode ->
                            SegmentedButton(
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = index,
                                    count = ThemeMode.entries.size
                                ),
                                onClick = { onConfigChange(config.copy(themeMode = mode)) },
                                selected = config.themeMode == mode
                            ) {
                                Text(themeLabel(mode))
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        text = stringResource(R.string.language_label),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AppLanguage.entries.forEach { lang ->
                            FilterChip(
                                selected = config.appLanguage == lang,
                                onClick = {
                                    onConfigChange(config.copy(appLanguage = lang))
                                    val localeList = if (lang == AppLanguage.SYSTEM) {
                                        LocaleListCompat.getEmptyLocaleList()
                                    } else {
                                        LocaleListCompat.forLanguageTags(lang.tag)
                                    }
                                    AppCompatDelegate.setApplicationLocales(localeList)
                                },
                                label = { Text(languageLabel(lang)) }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(stringResource(R.string.card_opacity_label), style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "${(config.cardOpacity * 100).roundToInt()}%",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Slider(
                        value = config.cardOpacity,
                        onValueChange = { onConfigChange(config.copy(cardOpacity = it)) },
                        valueRange = 0.45f..1.0f
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = stringResource(R.string.dismiss_behavior_label),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        DismissMode.entries.forEachIndexed { index, mode ->
                            SegmentedButton(
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = index,
                                    count = DismissMode.entries.size
                                ),
                                onClick = { onConfigChange(config.copy(dismissMode = mode)) },
                                selected = config.dismissMode == mode
                            ) {
                                Text(
                                    text = if (mode == DismissMode.AUTO_TIMER) {
                                        stringResource(R.string.dismiss_timer)
                                    } else {
                                        stringResource(R.string.dismiss_interact)
                                    },
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    if (config.dismissMode == DismissMode.AUTO_TIMER) {
                        Spacer(modifier = Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(stringResource(R.string.dismiss_duration_after_data), style = MaterialTheme.typography.bodyMedium)
                            Text(
                                String.format("%.1fs", config.displayDurationMs / 1000f),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Slider(
                            value = config.displayDurationMs.toFloat(),
                            onValueChange = { onConfigChange(config.copy(displayDurationMs = it.toLong())) },
                            valueRange = 2000f..10000f
                        )
                    } else {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.dismiss_interact_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Audio & Sounds
                CleanSection(title = stringResource(R.string.section_audio)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                stringResource(R.string.phone_chime_title),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                stringResource(R.string.phone_chime_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = config.playPhoneConnectSound,
                            onCheckedChange = { onConfigChange(config.copy(playPhoneConnectSound = it)) }
                        )
                    }

                    if (config.playPhoneConnectSound) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(stringResource(R.string.phone_chime_volume), style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "${(config.phoneSoundVolume * 100).roundToInt()}%",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Slider(
                            value = config.phoneSoundVolume,
                            onValueChange = { onConfigChange(config.copy(phoneSoundVolume = it)) },
                            valueRange = 0.1f..1.0f
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onClick = { audioPicker.launch(arrayOf("audio/*")) },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Rounded.MusicNote, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = config.customPhoneSoundPath?.let { File(it).name }
                                        ?: stringResource(R.string.phone_chime_default_btn),
                                    maxLines = 1
                                )
                            }
                            if (config.customPhoneSoundPath != null) {
                                IconButton(onClick = { onConfigChange(config.copy(customPhoneSoundPath = null)) }) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.cd_reset))
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                stringResource(R.string.video_audio_title),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                stringResource(R.string.video_audio_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = config.enableVideoAudioOnBudsOnly,
                            onCheckedChange = { onConfigChange(config.copy(enableVideoAudioOnBudsOnly = it)) }
                        )
                    }
                }

                // Paired Bluetooth Devices
                CleanSection(title = stringResource(R.string.section_bt_devices)) {
                    Text(
                        text = stringResource(R.string.bt_devices_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    if (pairedDevices.isEmpty()) {
                        Text(
                            text = if (hasBtPerm) stringResource(R.string.bt_no_devices) else stringResource(R.string.bt_grant_for_devices),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        pairedDevices.forEach { dev ->
                            val isEnabled = when {
                                dev.address in config.blockedDevices -> false
                                dev.address in config.allowedDevices -> true
                                else -> dev.isHeadphoneDefault
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = when {
                                            dev.isHeadphoneDefault -> Icons.Rounded.Headphones
                                            dev.btClass?.deviceClass == BluetoothClass.Device.AUDIO_VIDEO_LOUDSPEAKER -> Icons.Rounded.Speaker
                                            else -> Icons.Rounded.Bluetooth
                                        },
                                        contentDescription = null,
                                        tint = if (isEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column {
                                        Text(
                                            text = dev.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Text(
                                            text = btCategoryLabel(dev.btClass),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Switch(
                                    checked = isEnabled,
                                    onCheckedChange = { checked ->
                                        val newAllowed = config.allowedDevices.toMutableSet()
                                        val newBlocked = config.blockedDevices.toMutableSet()
                                        if (checked) {
                                            newAllowed.add(dev.address)
                                            newBlocked.remove(dev.address)
                                        } else {
                                            newBlocked.add(dev.address)
                                            newAllowed.remove(dev.address)
                                        }
                                        onConfigChange(
                                            config.copy(
                                                allowedDevices = newAllowed,
                                                blockedDevices = newBlocked,
                                                targetDeviceName = if (checked) dev.name else config.targetDeviceName
                                            )
                                        )
                                    }
                                )
                            }
                        }
                    }
                }

                // Permissions
                CleanSection(title = stringResource(R.string.section_permissions)) {
                    PermissionRow(
                        label = stringResource(R.string.perm_overlay),
                        granted = hasOverlayPerm,
                        onClick = {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:${context.packageName}")
                                )
                            )
                        }
                    )
                    PermissionRow(
                        label = stringResource(R.string.perm_bluetooth),
                        granted = hasBtPerm,
                        onClick = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                btPermLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.BLUETOOTH_CONNECT,
                                        Manifest.permission.BLUETOOTH_SCAN
                                    )
                                )
                            }
                        }
                    )
                    PermissionRow(
                        label = stringResource(R.string.perm_nls),
                        granted = hasNotifPerm,
                        onClick = {
                            context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                        }
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }
}

@Composable
private fun CustomColorRow(
    label: String,
    selectedArgb: Long,
    swatches: List<Long>,
    onSelect: (Long) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            swatches.forEach { argb ->
                val selected = selectedArgb == argb
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(Color(argb))
                        .then(
                            if (selected) Modifier.border(2.5.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                            else Modifier
                        )
                        .clickable { onSelect(argb) }
                )
            }
        }
    }
}

@Composable
private fun glowLabel(style: GlowStyle): String = when (style) {
    GlowStyle.APPLE_INTELLIGENCE -> stringResource(R.string.glow_preset_apple)
    GlowStyle.AURORA -> stringResource(R.string.glow_preset_aurora)
    GlowStyle.SUNSET -> stringResource(R.string.glow_preset_sunset)
    GlowStyle.EMERALD -> stringResource(R.string.glow_preset_emerald)
    GlowStyle.MONOCHROME -> stringResource(R.string.glow_preset_monochrome)
    GlowStyle.CUSTOM -> stringResource(R.string.glow_preset_custom)
}

@Composable
private fun mediaModeLabel(mode: CardMediaMode): String = when (mode) {
    CardMediaMode.CINEMATIC_SHADER -> stringResource(R.string.media_mode_shader)
    CardMediaMode.VIDEO -> stringResource(R.string.media_mode_video)
    CardMediaMode.IMAGE -> stringResource(R.string.media_mode_image)
}

@Composable
private fun themeLabel(mode: ThemeMode): String = when (mode) {
    ThemeMode.SYSTEM -> stringResource(R.string.theme_system)
    ThemeMode.LIGHT -> stringResource(R.string.theme_light)
    ThemeMode.DARK -> stringResource(R.string.theme_dark)
}

@Composable
private fun languageLabel(lang: AppLanguage): String = when (lang) {
    AppLanguage.SYSTEM -> stringResource(R.string.lang_system)
    AppLanguage.ES -> "Español"
    AppLanguage.EN -> "English"
    AppLanguage.PT -> "Português"
}

@Composable
private fun btCategoryLabel(btClass: BluetoothClass?): String {
    if (btClass == null) return "Bluetooth"
    return when (btClass.deviceClass) {
        BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET,
        BluetoothClass.Device.AUDIO_VIDEO_HEADPHONES,
        BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE -> stringResource(R.string.bt_cat_earbuds)
        BluetoothClass.Device.AUDIO_VIDEO_LOUDSPEAKER,
        BluetoothClass.Device.AUDIO_VIDEO_PORTABLE_AUDIO,
        BluetoothClass.Device.AUDIO_VIDEO_HIFI_AUDIO -> stringResource(R.string.bt_cat_speaker)
        BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO -> stringResource(R.string.bt_cat_car)
        else -> stringResource(R.string.bt_cat_other)
    }
}

@Composable
private fun CleanSection(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun PermissionRow(
    label: String,
    granted: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = if (granted) Color(0xFF10B981) else Color(0xFFF59E0B),
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = if (granted) stringResource(R.string.perm_active) else stringResource(R.string.perm_grant),
                style = MaterialTheme.typography.labelMedium,
                color = if (granted) Color(0xFF10B981) else MaterialTheme.colorScheme.primary
            )
        }
    }
}

private fun checkBtPermission(context: android.content.Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
    } else {
        true
    }
}

private fun isNotificationListenerEnabled(context: android.content.Context): Boolean {
    val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: return false
    val cn = ComponentName(context, BudsNotificationListenerService::class.java).flattenToString()
    return flat.split(':').any { it.equals(cn, ignoreCase = true) }
}

@SuppressLint("MissingPermission")
private fun syncRealConnectionState(context: android.content.Context) {
    if (!checkBtPermission(context)) {
        BatteryStateRepository.setConnected(false)
        return
    }
    val bm = context.getSystemService(BluetoothManager::class.java) ?: run {
        BatteryStateRepository.setConnected(false)
        return
    }
    val adapter = bm.adapter ?: run {
        BatteryStateRepository.setConnected(false)
        return
    }
    val a2dpConnected = adapter.getProfileConnectionState(BluetoothProfile.A2DP) == BluetoothProfile.STATE_CONNECTED
    val hfpConnected = adapter.getProfileConnectionState(BluetoothProfile.HEADSET) == BluetoothProfile.STATE_CONNECTED

    val isConnectedMethod = runCatching { BluetoothDevice::class.java.getMethod("isConnected") }.getOrNull()
    val connectedHeadphone = adapter.bondedDevices?.firstOrNull { dev ->
        val isDevConnected = runCatching { isConnectedMethod?.invoke(dev) as? Boolean == true }.getOrDefault(false)
        isDevConnected && BluetoothClassFilter.isHeadphoneOrEarbuds(dev.bluetoothClass)
    }

    if ((a2dpConnected || hfpConnected) && connectedHeadphone != null) {
        val name = connectedHeadphone.name?.takeIf { it.isNotBlank() } ?: BudsConfig.DEFAULT_DEVICE_NAME
        val key = connectedHeadphone.address ?: name
        BatteryStateRepository.init(context)
        BatteryStateRepository.startSession(name, forceDetailedLayout = true, deviceKey = key)
        BatteryStateRepository.startMetadataPolling(context, connectedHeadphone, name)
    } else {
        BatteryStateRepository.setConnected(false)
    }
}

@SuppressLint("MissingPermission")
private fun loadPairedDevices(context: android.content.Context): List<PairedDeviceInfo> {
    if (!checkBtPermission(context)) return emptyList()
    val bm = context.getSystemService(BluetoothManager::class.java) ?: return emptyList()
    return runCatching {
        bm.adapter?.bondedDevices?.mapNotNull { dev ->
            val name = dev.name?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val btClass = dev.bluetoothClass
            PairedDeviceInfo(
                name = name,
                address = dev.address ?: name,
                btClass = btClass,
                isHeadphoneDefault = BluetoothClassFilter.isHeadphoneOrEarbuds(btClass)
            )
        }?.sortedByDescending { it.isHeadphoneDefault } ?: emptyList()
    }.getOrDefault(emptyList())
}
