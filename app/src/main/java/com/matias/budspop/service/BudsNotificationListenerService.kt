package com.matias.budspop.service

import android.content.ComponentName
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.matias.budspop.battery.FastPairNotificationParser
import com.matias.budspop.data.BudsPrefs
import com.matias.budspop.overlay.OverlayController

class BudsNotificationListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        Log.d(TAG, "NotificationListener connected")
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        if (!FastPairNotificationParser.isCandidatePackage(sbn.packageName)) return

        val config = BudsPrefs(this).load()
        val parsed = FastPairNotificationParser.parse(
            sbn = sbn,
            targetDeviceName = config.targetDeviceName,
            matchAnyAudio = config.matchAnyAudioDevice
        ) ?: return

        Log.d(TAG, "Intercepted Fast Pair battery notification: $parsed")
        runCatching { cancelNotification(sbn.key) }
            .onFailure { Log.w(TAG, "Could not cancel notification ${sbn.key}", it) }

        OverlayController.show(this, parsed, force = true)
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        Log.w(TAG, "NotificationListener disconnected, requesting rebind")
        runCatching {
            requestRebind(ComponentName(this, BudsNotificationListenerService::class.java))
        }
    }

    companion object {
        private const val TAG = "BudsPopNotifListener"
    }
}
