package com.matias.budspop.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHeadset
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.matias.budspop.R
import com.matias.budspop.battery.BatteryState
import com.matias.budspop.overlay.OverlayController
import com.matias.budspop.receiver.BluetoothConnectionReceiver
import com.matias.budspop.ui.SettingsActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class BudsMonitorService : Service() {

    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var btReceiver: BluetoothConnectionReceiver? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        ensureForeground()
        OverlayController.prewarm(this)
        registerDynamicBtReceiver()
        Log.d(TRIGGER_TAG, "BudsMonitorService created & foregrounded (connectedDevice)")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureForeground()
        registerDynamicBtReceiver()
        return START_STICKY
    }

    override fun onDestroy() {
        instance = null
        unregisterDynamicBtReceiver()
        mainScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    fun showOverlayOnMain(batteryState: BatteryState, force: Boolean = false) {
        mainScope.launch {
            OverlayController.show(this@BudsMonitorService, batteryState, force = force)
        }
    }

    private fun ensureForeground() {
        createMinimalChannel()
        val notification = buildMinimalNotification()
        runCatching {
            val fgType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            } else 0
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgType)
        }.onFailure { err ->
            Log.e(TRIGGER_TAG, "startForeground failed", err)
        }
    }

    private fun createMinimalChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.service_channel_name),
            NotificationManager.IMPORTANCE_MIN
        ).apply {
            description = getString(R.string.service_channel_desc)
            setShowBadge(false)
            enableLights(false)
            enableVibration(false)
            setSound(null, null)
            lockscreenVisibility = Notification.VISIBILITY_SECRET
        }
        nm.createNotificationChannel(channel)
    }

    private fun buildMinimalNotification(): Notification {
        val openIntent = Intent(this, SettingsActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_fg)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.service_notif_text))
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setOngoing(true)
            .setSilent(true)
            .setShowWhen(false)
            .setContentIntent(pi)
            .build()
    }

    private fun registerDynamicBtReceiver() {
        if (btReceiver != null) return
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
            btReceiver = receiver
            Log.d(TRIGGER_TAG, "Dynamic BT receiver registered inside BudsMonitorService (RECEIVER_EXPORTED)")
        }.onFailure {
            Log.w(TRIGGER_TAG, "Failed to register dynamic BT receiver in BudsMonitorService", it)
        }
    }

    private fun unregisterDynamicBtReceiver() {
        btReceiver?.let {
            runCatching { unregisterReceiver(it) }
            btReceiver = null
        }
    }

    companion object {
        private const val TRIGGER_TAG = "BudsPopTrigger"
        private const val CHANNEL_ID = "budspop_monitor_min"
        private const val NOTIFICATION_ID = 1001

        @Volatile
        var instance: BudsMonitorService? = null
            private set

        fun start(context: Context) {
            val appContext = context.applicationContext
            val intent = Intent(appContext, BudsMonitorService::class.java)
            runCatching {
                ContextCompat.startForegroundService(appContext, intent)
            }.onFailure { err ->
                Log.w(TRIGGER_TAG, "Could not start BudsMonitorService: ${err.message}")
            }
        }
    }
}
