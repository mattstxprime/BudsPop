package com.matias.budspop.ui

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothManager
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.matias.budspop.battery.BatteryState
import com.matias.budspop.battery.BluetoothClassFilter
import com.matias.budspop.data.BudsConfig
import com.matias.budspop.data.BudsPrefs
import com.matias.budspop.data.ThemeMode
import com.matias.budspop.data.VisualMode
import com.matias.budspop.overlay.OverlayController
import com.matias.budspop.service.BudsNotificationListenerService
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
                    onConfigChange = { updated ->
                        config = updated
                        prefs.save(updated)
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsScreen(
    config: BudsConfig,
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

    val anyFilePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val imported = prefs.importAnyAsset(uri)
            if (imported != null) {
                val (mode, path) = imported
                val updated = when (mode) {
                    VisualMode.MODEL_3D -> config.copy(visualMode = mode, customModelPath = path)
                    VisualMode.VIDEO -> config.copy(visualMode = mode, customVideoPath = path)
                    VisualMode.IMAGE -> config.copy(visualMode = mode, customImagePath = path)
                }
                onConfigChange(updated)
            }
        }
    }

    LaunchedEffect(Unit) {
        hasOverlayPerm = Settings.canDrawOverlays(context)
        hasBtPerm = checkBtPermission(context)
        hasNotifPerm = isNotificationListenerEnabled(context)
    }

    val pairedDevices = remember(hasBtPerm) { loadPairedDevices(context) }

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
                    text = "Pop-up nativo para tus auriculares Bluetooth",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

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
                        OverlayController.show(
                            context = context,
                            batteryState = BatteryState(
                                deviceName = config.targetDeviceName,
                                left = 94,
                                right = 91,
                                case = 78,
                                forceDetailedLayout = true,
                                isFromFastPair = true
                            ),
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
                Text("Probar Tarjeta (Preview)", fontWeight = FontWeight.SemiBold)
            }

            // Appearance & Glassmorphism
            CleanSection(title = "Apariencia y Glassmorphism") {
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
                    Text("Opacidad de tarjeta", style = MaterialTheme.typography.bodyMedium)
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
                    valueRange = 0.20f..0.80f
                )

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Difuminado de fondo (Blur)", style = MaterialTheme.typography.bodyMedium)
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
                    valueRange = 0f..50f
                )

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Duración del pop-up", style = MaterialTheme.typography.bodyMedium)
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

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Colores dinámicos (Material You)", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = config.useDynamicColor,
                        onCheckedChange = { onConfigChange(config.copy(useDynamicColor = it)) }
                    )
                }

                if (!config.useDynamicColor) {
                    Spacer(modifier = Modifier.height(10.dp))
                    val swatches = listOf(0xFF5EEAD4L, 0xFF60A5FAL, 0xFFA78BFAL, 0xFFF472B6L, 0xFFFBBF24L)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        swatches.forEach { argb ->
                            val selected = config.accentColorArgb == argb
                            Box(
                                modifier = Modifier
                                    .size(if (selected) 36.dp else 32.dp)
                                    .clip(CircleShape)
                                    .background(Color(argb))
                                    .clickable { onConfigChange(config.copy(accentColorArgb = argb)) }
                            )
                        }
                    }
                }
            }

            // Visual Asset Importer
            CleanSection(title = "Contenido Visual") {
                val activePath = when (config.visualMode) {
                    VisualMode.MODEL_3D -> config.customModelPath
                    VisualMode.VIDEO -> config.customVideoPath
                    VisualMode.IMAGE -> config.customImagePath
                }

                FilledTonalButton(
                    onClick = { anyFilePicker.launch(arrayOf("*/*")) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(Icons.Rounded.UploadFile, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Importar Imagen / Video / Modelo 3D (.glb)")
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (activePath != null) File(activePath).name else "Modelo 3D Buds (Por defecto)",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = config.visualMode.label,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (activePath != null) {
                        IconButton(onClick = {
                            onConfigChange(
                                config.copy(
                                    visualMode = VisualMode.MODEL_3D,
                                    customImagePath = null,
                                    customVideoPath = null,
                                    customModelPath = null
                                )
                            )
                        }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Restablecer")
                        }
                    }
                }
            }

            // Paired Bluetooth Devices with individual toggles
            CleanSection(title = "Dispositivos Bluetooth") {
                Text(
                    text = "Solo los auriculares activados disparan el pop-up. Los altavoces y autos se ignoran automáticamente.",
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
