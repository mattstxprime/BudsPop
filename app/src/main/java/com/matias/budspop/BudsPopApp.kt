package com.matias.budspop

import android.app.Application
import com.google.android.filament.utils.Utils

class BudsPopApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Utils.init()
    }
}
