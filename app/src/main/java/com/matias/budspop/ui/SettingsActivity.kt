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
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.matias.budspop.battery.BatteryState
import com.matias.budspop.battery.BatteryStateRepository
import com.matias.budspop.battery.BluetoothClassFilter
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
    val isHeadphoneDefault: Boolean,
    val categoryLabel: String
)

class SettingsActivity : ComponentActivity() {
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

    // Live clock for mini preview card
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "BudsPop",
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Pop-up ColorOS e iluminación perimetral",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Live Connection Status Card (no duplicate preview button)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(132.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .cinematicCardMesh(
                        style = config.glowStyle,
                        isDark = isDark,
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
                            text = if (isConnected) (liveBattery?.deviceName ?: config.targetDeviceName) else "Desconectado",
                            color = if (isDark) Color.White else Color(0xFF0F172A),
                            fontSize = 20.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = if (isConnected) {
                                "Auriculares conectados • ${config.glowStyle.label}"
                            } else {
                                "Último dispositivo conectado: ${config.targetDeviceName}"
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
                                "Izq. $l  •  Der. $r  •  Estuche $c"
                            }
                            b?.single != null -> "Batería: ${b.single}%"
                            else -> "Leyendo batería real..."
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
                Text("Probar Overlay en Pantalla Completa", fontWeight = FontWeight.SemiBold)
            }

            // Video / Image Background Slot
            CleanSection(title = "Fondo de la Tarjeta (Estilo ColorOS)") {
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
                    Text("Elegir Video de Fondo (.mp4 / .webm) o Imagen")
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = activePath?.let { File(it).name } ?: "Shader Cinematográfico Integrado",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = config.mediaMode.label,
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
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Restablecer")
                        }
                    }
                }
            }

            // Overlay Background Effects (Aura & Progressive Blur)
            CleanSection(title = "Efecto de fondo del overlay") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Efecto Aura en los bordes", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text(
                            "Resplandor iridiscente perimetral y onda de agua",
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
                        Text("Efecto Difuminado de fondo", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text(
                            "Despliegue progresivo desde abajo sobre la pantalla",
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
                        Text("Intensidad del difuminado", style = MaterialTheme.typography.bodyMedium)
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

            // Audio & Sounds
            CleanSection(title = "Audio y Sonidos") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Sonido de confirmación en el teléfono",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            "Suena por el altavoz del Motorola aunque los auriculares estén conectados",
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
                        Text("Volumen del tono", style = MaterialTheme.typography.bodyMedium)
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
                                text = config.customPhoneSoundPath?.let { File(it).name } ?: "Tono integrado (Elegir audio)",
                                maxLines = 1
                            )
                        }
                        if (config.customPhoneSoundPath != null) {
                            IconButton(onClick = { onConfigChange(config.copy(customPhoneSoundPath = null)) }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Usar tono integrado")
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
                            "Audio del video de fondo (solo auriculares)",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            "Silenciado en el altavoz del teléfono; solo suena al conectarse por Bluetooth",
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

            // Edge Glow Style & Theme
            CleanSection(title = "Iluminación y Apariencia") {
                Text(
                    text = "Estilo de iluminación perimetral",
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
                            label = { Text(style.label) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = "Tema",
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
                            Text(mode.label)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Opacidad del overlay", style = MaterialTheme.typography.bodyMedium)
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
                    text = "Comportamiento de cierre",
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
                                text = if (mode == DismissMode.AUTO_TIMER) "Temporizador" else "Al interactuar",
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
                        Text("Duración tras mostrar datos", style = MaterialTheme.typography.bodyMedium)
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
                        text = "La tarjeta permanecerá abierta hasta que toques la pantalla o deslices hacia abajo.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Paired Bluetooth Devices
            CleanSection(title = "Dispositivos Bluetooth") {
                Text(
                    text = "Solo los auriculares permitidos disparan el pop-up. Los altavoces y autos se ignoran automáticamente.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))

                if (pairedDevices.isEmpty()) {
                    Text(
                        text = if (hasBtPerm) "No hay dispositivos vinculados." else "Concede permiso de Bluetooth para ver tus dispositivos.",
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
                                        dev.categoryLabel.contains("Altavoz") -> Icons.Rounded.Speaker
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
                                        text = dev.categoryLabel,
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
            CleanSection(title = "Permisos del Sistema") {
                PermissionRow(
                    label = "Ventana flotante (Overlay)",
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
                    label = "Conexión Bluetooth",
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
                    label = "Lector Fast Pair (L / R / Estuche)",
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
                text = if (granted) "Activo" else "Conceder",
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
                isHeadphoneDefault = BluetoothClassFilter.isHeadphoneOrEarbuds(btClass),
                categoryLabel = BluetoothClassFilter.describe(btClass)
            )
        }?.sortedByDescending { it.isHeadphoneDefault } ?: emptyList()
    }.getOrDefault(emptyList())
}
