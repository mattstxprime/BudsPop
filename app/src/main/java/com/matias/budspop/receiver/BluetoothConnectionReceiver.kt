package com.matias.budspop.receiver

import android.annotation.SuppressLint
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHeadset
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.matias.budspop.battery.BatteryState
import com.matias.budspop.battery.BatteryStateRepository
import com.matias.budspop.battery.BluetoothBatteryCache
import com.matias.budspop.battery.BluetoothClassFilter
import com.matias.budspop.data.BudsPrefs
import com.matias.budspop.data.DismissMode
import com.matias.budspop.data.GlowStyle
import com.matias.budspop.data.ThemeMode
import com.matias.budspop.overlay.OverlayController
import com.matias.budspop.service.BudsMonitorService

class BluetoothConnectionReceiver : BroadcastReceiver() {

    @SuppressLint("MissingPermission")
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        Log.d(TRIGGER_TAG, "Event received: action=$action")

        if (action == ACTION_TEST_POPUP) {
            val prefs = BudsPrefs(context)
            val baseConfig = prefs.load()
            val btClassInt = intent.getIntExtra("bt_class", -1)
            val deviceName = intent.getStringExtra("device_name") ?: baseConfig.targetDeviceName

            if (btClassInt != -1 && !prefs.isDeviceAllowed(null, deviceName, null, rawClassInt = btClassInt)) {
                Log.i(TAG, "Blocked test popup for non-headphone bt_class=$btClassInt ($deviceName)")
                return
            }

            val themeArg = intent.getStringExtra("theme_mode")
            val dismissArg = intent.getStringExtra("dismiss_mode")
            var overrideConfig = if (themeArg != null) {
                val parsedTheme = runCatching { ThemeMode.valueOf(themeArg.uppercase()) }.getOrNull()
                if (parsedTheme != null) baseConfig.copy(themeMode = parsedTheme) else baseConfig
            } else baseConfig
            if (dismissArg != null) {
                val parsedDismiss = runCatching { DismissMode.valueOf(dismissArg.uppercase()) }.getOrNull()
                if (parsedDismiss != null) overrideConfig = overrideConfig.copy(dismissMode = parsedDismiss)
            }
            if (intent.hasExtra("enable_aura")) {
                overrideConfig = overrideConfig.copy(enableAuraEffect = intent.getBooleanExtra("enable_aura", true))
            }
            if (intent.hasExtra("enable_blur")) {
                overrideConfig = overrideConfig.copy(enableBlurEffect = intent.getBooleanExtra("enable_blur", true))
            }
            val glowArg = intent.getStringExtra("glow_style")
            if (glowArg != null) {
                val parsedGlow = runCatching { GlowStyle.valueOf(glowArg.uppercase()) }.getOrNull()
                if (parsedGlow != null) overrideConfig = overrideConfig.copy(glowStyle = parsedGlow)
            }

            val left = intent.getIntExtra("left", -1).takeIf { it in 0..100 }
            val right = intent.getIntExtra("right", -1).takeIf { it in 0..100 }
            val caseLevel = intent.getIntExtra("case", -1).takeIf { it in 0..100 }
            val single = intent.getIntExtra("single", -1).takeIf { it in 0..100 }

            val testState = BatteryState(
                deviceName = deviceName,
                left = left,
                right = right,
                case = caseLevel,
                single = single,
                forceDetailedLayout = left != null || right != null || caseLevel != null,
                isFromFastPair = true
            )
            BatteryStateRepository.startSession(deviceName, forceDetailedLayout = testState.forceDetailedLayout, resetIfSame = !testState.hasAnyLevel)
            if (testState.hasAnyLevel) {
                BatteryStateRepository.updateFromFastPair(testState, isTest = true)
            }
            OverlayController.show(
                context = context,
                batteryState = testState,
                force = true,
                overrideConfig = overrideConfig
            )
            return
        }

        val device = extractDevice(intent) ?: return
        val prefs = BudsPrefs(context)
        val deviceName = runCatching { device.name }.getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: prefs.load().targetDeviceName
        val btClass = runCatching { device.bluetoothClass }.getOrNull()

        if (action == "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED") {
            val level = intent.getIntExtra("android.bluetooth.device.extra.BATTERY_LEVEL", -1)
            if (level in 0..100) {
                BluetoothBatteryCache.put(device.address, level)
                BatteryStateRepository.updateSingleLevel(deviceName, level)
            }
            return
        }

        if (action == BluetoothDevice.ACTION_ACL_DISCONNECTED) {
            if (prefs.isDeviceAllowed(device.address, deviceName, btClass)) {
                BatteryStateRepository.setConnected(false)
                OverlayController.dismiss()
            }
            return
        }

        val isConnectedEvent = when (action) {
            BluetoothDevice.ACTION_ACL_CONNECTED -> true
            BluetoothAdapter.ACTION_CONNECTION_STATE_CHANGED -> {
                intent.getIntExtra(BluetoothAdapter.EXTRA_CONNECTION_STATE, -1) == BluetoothAdapter.STATE_CONNECTED
            }
            BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED,
            BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED -> {
                intent.getIntExtra(BluetoothProfile.EXTRA_STATE, -1) == BluetoothProfile.STATE_CONNECTED
            }
            else -> false
        }

        if (!isConnectedEvent) return

        val allowed = prefs.isDeviceAllowed(device.address, deviceName, btClass)
        Log.d(TRIGGER_TAG, "Bluetooth filter: device='$deviceName' class='${BluetoothClassFilter.describe(btClass)}' allowed=$allowed")
        if (!allowed) return

        // Start a clean session with null battery levels (no fake 100% or stale values),
        // ensure BudsMonitorService is alive, open the overlay on its Main thread, and poll metadata.
        BudsMonitorService.start(context)
        val deviceKey = device.address ?: deviceName
        BatteryStateRepository.init(context)
        BatteryStateRepository.startSession(deviceName, forceDetailedLayout = true, deviceKey = deviceKey)
        BatteryStateRepository.startMetadataPolling(context, device, deviceName)

        val initialState = BatteryState(
            deviceName = deviceName,
            forceDetailedLayout = true
        )
        val fgService = BudsMonitorService.instance
        if (fgService != null) {
            fgService.showOverlayOnMain(initialState)
        } else {
            OverlayController.show(context = context, batteryState = initialState)
        }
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
        private const val TRIGGER_TAG = "BudsPopTrigger"
        const val ACTION_TEST_POPUP = "com.matias.budspop.ACTION_TEST_POPUP"
    }
}
