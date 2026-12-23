package com.matias.budspop.receiver

import android.annotation.SuppressLint
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHeadset
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.matias.budspop.battery.BatteryState
import com.matias.budspop.battery.BluetoothBatteryCache
import com.matias.budspop.battery.BluetoothBatteryReader
import com.matias.budspop.data.BudsPrefs
import com.matias.budspop.data.ThemeMode
import com.matias.budspop.overlay.OverlayController

class BluetoothConnectionReceiver : BroadcastReceiver() {

    @SuppressLint("MissingPermission")
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        Log.d(TAG, "Received action=$action")

        if (action == ACTION_TEST_POPUP) {
            val baseConfig = BudsPrefs(context).load()
            val themeArg = intent.getStringExtra("theme_mode")
            val overrideConfig = if (themeArg != null) {
                val parsedTheme = runCatching { ThemeMode.valueOf(themeArg.uppercase()) }.getOrNull()
                if (parsedTheme != null) baseConfig.copy(themeMode = parsedTheme) else baseConfig
            } else baseConfig
            val deviceName = intent.getStringExtra("device_name") ?: baseConfig.targetDeviceName
            val left = intent.getIntExtra("left", 92).takeIf { it in 0..100 }
            val right = intent.getIntExtra("right", 88).takeIf { it in 0..100 }
            val caseLevel = intent.getIntExtra("case", 74).takeIf { it in 0..100 }
            val single = intent.getIntExtra("single", -1).takeIf { it in 0..100 }
            OverlayController.show(
                context = context,
                batteryState = BatteryState(
                    deviceName = deviceName,
                    left = left,
                    right = right,
                    case = caseLevel,
                    single = single,
                    isFromFastPair = true
                ),
                force = true,
                overrideConfig = overrideConfig
            )
            return
        }

        val device = extractDevice(intent)

        if (action == "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED") {
            val level = intent.getIntExtra("android.bluetooth.device.extra.BATTERY_LEVEL", -1)
            if (device != null && level in 0..100) {
                BluetoothBatteryCache.put(device.address, level)
            }
            return
        }

        if (action == BluetoothDevice.ACTION_ACL_DISCONNECTED) {
            if (device != null && matchesTarget(context, device)) {
                OverlayController.dismiss()
            }
            return
        }

        val isConnectedEvent = when (action) {
            BluetoothDevice.ACTION_ACL_CONNECTED -> true
            BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED,
            BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED -> {
                intent.getIntExtra(BluetoothProfile.EXTRA_STATE, -1) == BluetoothProfile.STATE_CONNECTED
            }
            else -> false
        }

        if (!isConnectedEvent || device == null) return
        if (!matchesTarget(context, device)) return

        val deviceName = runCatching { device.name }.getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: BudsPrefs(context).load().targetDeviceName

        val level = BluetoothBatteryReader.readLevel(device)
        OverlayController.show(
            context = context,
            batteryState = BatteryState(
                deviceName = deviceName,
                single = level,
                isFromFastPair = false
            )
        )
    }

    @SuppressLint("MissingPermission")
    private fun matchesTarget(context: Context, device: BluetoothDevice): Boolean {
        val config = BudsPrefs(context).load()
        if (config.matchAnyAudioDevice) return true
        val name = runCatching { device.name }.getOrNull().orEmpty()
        return config.targetDeviceName.isNotBlank() &&
            name.contains(config.targetDeviceName, ignoreCase = true)
    }

    private fun extractDevice(intent: Intent): BluetoothDevice? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        }
    }

    companion object {
        private const val TAG = "BudsPopBtReceiver"
        const val ACTION_TEST_POPUP = "com.matias.budspop.ACTION_TEST_POPUP"
    }
}
