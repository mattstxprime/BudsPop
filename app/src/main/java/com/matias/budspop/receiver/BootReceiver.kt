package com.matias.budspop.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.matias.budspop.service.BudsMonitorService

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            Log.d("BudsPopTrigger", "Boot/Update event ($action) -> starting BudsMonitorService")
            BudsMonitorService.start(context)
        }
    }
}
