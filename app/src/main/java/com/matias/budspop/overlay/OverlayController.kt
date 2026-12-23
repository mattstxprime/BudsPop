package com.matias.budspop.overlay

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.matias.budspop.battery.BatteryState
import com.matias.budspop.battery.BatteryStateRepository
import com.matias.budspop.data.BudsConfig
import com.matias.budspop.data.BudsPrefs

object OverlayController {
    private const val TAG = "BudsPopOverlay"

    private val mainHandler = Handler(Looper.getMainLooper())
    private var windowManager: WindowManager? = null
    private var overlayView: View? = null
    private var lifecycleOwner: OverlayLifecycleOwner? = null

    private var currentBatteryState by mutableStateOf<BatteryState?>(null)
    private var lastShowTimeMs: Long = 0L

    fun prewarm(context: Context) {
        val appContext = context.applicationContext
        if (windowManager == null) {
            windowManager = appContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        }
    }

    fun show(
        context: Context,
        batteryState: BatteryState,
        force: Boolean = false,
        overrideConfig: BudsConfig? = null
    ) {
        val appContext = context.applicationContext
        if (!Settings.canDrawOverlays(appContext)) {
            Log.w(TAG, "Cannot draw overlays: SYSTEM_ALERT_WINDOW not granted")
            return
        }

        mainHandler.post {
            val now = System.currentTimeMillis()
            if (overlayView != null) {
                val prev = currentBatteryState
                currentBatteryState = if (prev != null && !batteryState.hasDetailedLevels && prev.forceDetailedLayout) {
                    prev.copy(single = batteryState.single ?: prev.single, timestamp = batteryState.timestamp)
                } else {
                    batteryState
                }
                return@post
            }

            if (!force && now - lastShowTimeMs < 1500L) {
                return@post
            }
            lastShowTimeMs = now
            currentBatteryState = batteryState

            val config = overrideConfig ?: BudsPrefs(appContext).load()
            val wm = windowManager ?: (appContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager).also {
                windowManager = it
            }

            val owner = OverlayLifecycleOwner().apply { onCreate() }
            lifecycleOwner = owner

            val composeView = ComposeView(appContext).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
                setViewTreeLifecycleOwner(owner)
                setViewTreeViewModelStoreOwner(owner)
                setViewTreeSavedStateRegistryOwner(owner)
                setContent {
                    val state = currentBatteryState ?: return@setContent
                    ColorOsOverlayRoot(
                        batteryState = state,
                        config = config,
                        onDismiss = { dismiss() }
                    )
                }
            }

            val container = FrameLayout(appContext).apply {
                setViewTreeLifecycleOwner(owner)
                setViewTreeViewModelStoreOwner(owner)
                setViewTreeSavedStateRegistryOwner(owner)
                addView(composeView)
            }

            val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                flags,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.CENTER
                dimAmount = 0f
                layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                } else {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    fitInsetsTypes = 0
                }
            }

            runCatching {
                wm.addView(container, params)
                overlayView = container
                Log.d(TAG, "Edge-to-edge overlay shown for ${batteryState.deviceName}")
            }.onFailure { err ->
                Log.e(TAG, "Failed to add overlay view", err)
                owner.onDestroy()
                lifecycleOwner = null
            }
        }
    }

    fun dismiss() {
        mainHandler.post {
            val view = overlayView ?: return@post
            overlayView = null
            runCatching {
                windowManager?.removeViewImmediate(view)
            }.onFailure {
                runCatching { windowManager?.removeView(view) }
            }
            lifecycleOwner?.onDestroy()
            lifecycleOwner = null
            currentBatteryState = null
            BatteryStateRepository.clearSession()
            Log.d(TAG, "Overlay dismissed")
        }
    }
}
