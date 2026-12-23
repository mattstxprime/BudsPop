package com.matias.budspop.ui

import android.Manifest
import android.annotation.SuppressLint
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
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
import com.matias.budspop.data.BudsConfig
import com.matias.budspop.data.BudsPrefs
import com.matias.budspop.data.VisualMode
import com.matias.budspop.overlay.OverlayController
import com.matias.budspop.service.BudsNotificationListenerService
import java.io.File
import kotlin.math.roundToInt

class SettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val dark = isSystemInDarkTheme()
            val scheme = if (dark) dynamicDarkColorScheme(this) else dynamicLightColorScheme(this)
            MaterialTheme(colorScheme = scheme) {
                SettingsScreen()
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsScreen() {
    val context = LocalContext.current
    val prefs = remember { BudsPrefs(context) }
    var config by remember { mutableStateOf(prefs.load()) }

    fun updateConfig(newConfig: BudsConfig) {
        config = newConfig
        prefs.save(newConfig)
    }

    var hasOverlayPerm by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var hasBtPerm by remember { mutableStateOf(checkBtPermission(context)) }
    var hasNotifPerm by remember { mutableStateOf(isNotificationListenerEnabled(context)) }

    val btPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        hasBtPerm = checkBtPermission(context)
    }

    val filePickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val imported = prefs.importCustomAsset(uri, config.visualMode)
            if (imported != null) {
                val updated = when (config.visualMode) {
                    VisualMode.MODEL_3D -> config.copy(customModelPath = imported)
                    VisualMode.VIDEO -> config.copy(customVideoPath = imported)
                    VisualMode.IMAGE -> config.copy(customImagePath = imported)
                }
                updateConfig(updated)
            }
        }
    }

    LaunchedEffect(Unit) {
        hasOverlayPerm = Settings.canDrawOverlays(context)
        hasBtPerm = checkBtPermission(context)
        hasNotifPerm = isNotificationListenerEnabled(context)
    }

    val pairedNames = remember(hasBtPerm) { loadPairedDeviceNames(context) }

    Scaffold { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "BudsPop",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Invisible ColorOS / Fast Pair popup for your earbuds",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Preview Button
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
                                isFromFastPair = true
                            ),
                            force = true
                        )
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(18.dp)
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Preview Popup", fontWeight = FontWeight.SemiBold)
            }

            // Permissions Card
            SectionCard(title = "System Integration") {
                PermissionRow(
                    label = "Overlay Window",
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
                    label = "Bluetooth Connect",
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
                    label = "Fast Pair Listener (L/R/Case)",
                    granted = hasNotifPerm,
                    onClick = {
                        context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                    }
                )
            }

            // Target Bluetooth Device
            SectionCard(title = "Target Bluetooth Device") {
                OutlinedTextField(
                    value = config.targetDeviceName,
                    onValueChange = { updateConfig(config.copy(targetDeviceName = it)) },
                    label = { Text("Device name filter") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (pairedNames.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        pairedNames.forEach { name ->
                            FilterChip(
                                selected = config.targetDeviceName.equals(name, ignoreCase = true),
                                onClick = { updateConfig(config.copy(targetDeviceName = name)) },
                                label = { Text(name) },
                                leadingIcon = {
                                    Icon(
                                        Icons.Rounded.Bluetooth,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Match any audio earbuds", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = config.matchAnyAudioDevice,
                        onCheckedChange = { updateConfig(config.copy(matchAnyAudioDevice = it)) }
                    )
                }
            }

            // Visual Source
            SectionCard(title = "Visual Content") {
                VisualMode.entries.forEach { mode ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { updateConfig(config.copy(visualMode = mode)) }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = mode.label,
                            fontWeight = if (config.visualMode == mode) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (config.visualMode == mode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                        if (config.visualMode == mode) {
                            Icon(
                                Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                val activeCustom = when (config.visualMode) {
                    VisualMode.MODEL_3D -> config.customModelPath
                    VisualMode.VIDEO -> config.customVideoPath
                    VisualMode.IMAGE -> config.customImagePath
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = {
                            val mimeTypes = when (config.visualMode) {
                                VisualMode.MODEL_3D -> arrayOf("*/*")
                                VisualMode.VIDEO -> arrayOf("video/*")
                                VisualMode.IMAGE -> arrayOf("image/*")
                            }
                            filePickerLauncher.launch(mimeTypes)
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = activeCustom?.let { File(it).name } ?: "Import Custom File",
                            maxLines = 1
                        )
                    }

                    if (activeCustom != null) {
                        IconButton(onClick = {
                            val reset = when (config.visualMode) {
                                VisualMode.MODEL_3D -> config.copy(customModelPath = null)
                                VisualMode.VIDEO -> config.copy(customVideoPath = null)
                                VisualMode.IMAGE -> config.copy(customImagePath = null)
                            }
                            updateConfig(reset)
                        }) {
                            Icon(Icons.Rounded.RestartAlt, contentDescription = "Reset to default")
                        }
                    }
                }
            }

            // Liquid Glass Appearance
            SectionCard(title = "Liquid Glass & Timing") {
                Text("Blur Radius: ${config.blurRadiusDp.roundToInt()} dp")
                Slider(
                    value = config.blurRadiusDp,
                    onValueChange = { updateConfig(config.copy(blurRadiusDp = it)) },
                    valueRange = 0f..50f
                )

                Text("Display Duration: ${(config.displayDurationMs / 1000f).let { String.format("%.1fs", it) }}")
                Slider(
                    value = config.displayDurationMs.toFloat(),
                    onValueChange = { updateConfig(config.copy(displayDurationMs = it.toLong())) },
                    valueRange = 2000f..10000f
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Material You Dynamic Color")
                    Switch(
                        checked = config.useDynamicColor,
                        onCheckedChange = { updateConfig(config.copy(useDynamicColor = it)) }
                    )
                }

                if (!config.useDynamicColor) {
                    Spacer(modifier = Modifier.height(8.dp))
                    val swatches = listOf(0xFF5EEAD4L, 0xFF60A5FAL, 0xFFA78BFAL, 0xFFF472B6L, 0xFFFBBF24L)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        swatches.forEach { argb ->
                            val selected = config.accentColorArgb == argb
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(Color(argb))
                                    .then(
                                        if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                        else Modifier
                                    )
                                    .clickable { updateConfig(config.copy(accentColorArgb = argb)) }
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(10.dp))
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
            .clip(RoundedCornerShape(10.dp))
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
                text = if (granted) "Active" else "Grant",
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
private fun loadPairedDeviceNames(context: android.content.Context): List<String> {
    if (!checkBtPermission(context)) return emptyList()
    val bm = context.getSystemService(BluetoothManager::class.java) ?: return emptyList()
    return runCatching {
        bm.adapter?.bondedDevices?.mapNotNull { it.name?.takeIf { n -> n.isNotBlank() } }?.distinct() ?: emptyList()
    }.getOrDefault(emptyList())
}
