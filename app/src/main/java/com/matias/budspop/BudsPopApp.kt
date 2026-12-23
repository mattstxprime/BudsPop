package com.matias.budspop

import android.app.Application
import com.matias.budspop.overlay.OverlayController

class BudsPopApp : Application() {
    override fun onCreate() {
        super.onCreate()
        OverlayController.prewarm(this)
    }
}
