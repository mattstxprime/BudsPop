package com.matias.budspop.service

import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHeadset
import android.content.ComponentName
import android.content.Context
import android.content.IntentFilter
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.matias.budspop.battery.FastPairNotificationParser
import com.matias.budspop.data.BudsPrefs
import com.matias.budspop.overlay.OverlayController
import com.matias.budspop.receiver.BluetoothConnectionReceiver

class BudsNotificationListenerService : NotificationListenerService() {

    private var dynamicReceiver: BluetoothConnectionReceiver? = null

    override fun onListenerConnected() {
        super.onListenerConnected()
        Log.d(TAG, "NotificationListener connected - prewarming overlay & dynamic BT receiver")
        OverlayController.prewarm(this)
        registerDynamicBtReceiver()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        if (!FastPairNotificationParser.isCandidatePackage(sbn.packageName)) return

        val prefs = BudsPrefs(this)
        val config = prefs.load()
        val parsed = FastPairNotificationParser.parse(
            sbn = sbn,
            targetDeviceName = config.targetDeviceName,
            matchAnyAudio = config.matchAnyAudioDevice
        ) ?: return

        if (parsed.hasDetailedLevels) {
            prefs.saveDetailedBattery(parsed.deviceName, parsed.left, parsed.right, parsed.case)
        }

        Log.d(TAG, "Intercepted Fast Pair battery notification: $parsed")
        runCatching { cancelNotification(sbn.key) }
            .onFailure { Log.w(TAG, "Could not cancel notification ${sbn.key}", it) }

        OverlayController.show(this, parsed, force = true)
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        unregisterDynamicBtReceiver()
        Log.w(TAG, "NotificationListener disconnected, requesting rebind")
        runCatching {
            requestRebind(ComponentName(this, BudsNotificationListenerService::class.java))
        }
    }

    override fun onDestroy() {
        unregisterDynamicBtReceiver()
        super.onDestroy()
    }

    private fun registerDynamicBtReceiver() {
        if (dynamicReceiver != null) return
        val receiver = BluetoothConnectionReceiver()
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED)
            addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
            addAction("android.bluetooth.device.action.BATTERY_LEVEL_CHANGED")
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                registerReceiver(receiver, filter)
            }
            dynamicReceiver = receiver
        }.onFailure {
            Log.w(TAG, "Failed to register dynamic BT receiver", it)
        }
    }

    private fun unregisterDynamicBtReceiver() {
        dynamicReceiver?.let {
            runCatching { unregisterReceiver(it) }
            dynamicReceiver = null
        }
    }

    companion object {
        private const val TAG = "BudsPopNotifListener"
    }
}
