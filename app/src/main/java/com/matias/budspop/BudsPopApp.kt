package com.matias.budspop

import android.app.Application
import com.google.android.filament.utils.Utils
import com.matias.budspop.overlay.OverlayController

class BudsPopApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Utils.init()
        OverlayController.prewarm(this)
    }
}
