package com.matias.budspop.service

import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHeadset
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.core.content.ContextCompat
import com.matias.budspop.battery.BatteryStateRepository
import com.matias.budspop.battery.FastPairNotificationParser
import com.matias.budspop.data.BudsPrefs
import com.matias.budspop.overlay.OverlayController
import com.matias.budspop.receiver.BluetoothConnectionReceiver

class BudsNotificationListenerService : NotificationListenerService() {

    private var dynamicReceiver: BluetoothConnectionReceiver? = null

    override fun onCreate() {
        super.onCreate()
        BudsMonitorService.start(this)
        OverlayController.prewarm(this)
        registerDynamicBtReceiver()
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        Log.d(TRIGGER_TAG, "NotificationListener connected - ensuring BudsMonitorService")
        BudsMonitorService.start(this)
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

        Log.d(TRIGGER_TAG, "Fast Pair notification matched in NLS: $parsed")
        runCatching { cancelNotification(sbn.key) }
            .onFailure { Log.w(TAG, "Could not cancel notification ${sbn.key}", it) }

        BatteryStateRepository.updateFromFastPair(parsed)
        BudsMonitorService.start(this)
        val fgService = BudsMonitorService.instance
        if (fgService != null) {
            fgService.showOverlayOnMain(parsed, force = true)
        } else {
            OverlayController.show(this, parsed, force = true)
        }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        unregisterDynamicBtReceiver()
        Log.w(TRIGGER_TAG, "NotificationListener disconnected -> requesting rebind")
        runCatching {
            requestRebind(ComponentName(this, BudsNotificationListenerService::class.java))
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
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
            addAction(BluetoothAdapter.ACTION_CONNECTION_STATE_CHANGED)
            addAction(BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED)
            addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
            addAction("android.bluetooth.device.action.BATTERY_LEVEL_CHANGED")
        }
        runCatching {
            ContextCompat.registerReceiver(this, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
            dynamicReceiver = receiver
            Log.d(TRIGGER_TAG, "Dynamic BT receiver registered inside NLS (RECEIVER_EXPORTED)")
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
        private const val TRIGGER_TAG = "BudsPopTrigger"
    }
}
