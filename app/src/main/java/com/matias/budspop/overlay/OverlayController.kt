package com.matias.budspop.overlay

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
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
import com.matias.budspop.data.BudsConfig
import com.matias.budspop.data.BudsPrefs
import kotlin.math.roundToInt

object OverlayController {
    private const val TAG = "BudsPopOverlay"

    private val mainHandler = Handler(Looper.getMainLooper())
    private var windowManager: WindowManager? = null
    private var overlayView: View? = null
    private var lifecycleOwner: OverlayLifecycleOwner? = null

    private var currentBatteryState by mutableStateOf<BatteryState?>(null)
    private var lastShowTimeMs: Long = 0L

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
            // If overlay is already visible, update its battery state smoothly (e.g. Fast Pair L/R/Case arrived)
            if (overlayView != null) {
                currentBatteryState = batteryState
                return@post
            }

            // Debounce duplicate connection broadcasts within 1.5s unless forced (Preview / Fast Pair)
            if (!force && now - lastShowTimeMs < 1500L) {
                return@post
            }
            lastShowTimeMs = now
            currentBatteryState = batteryState

            val config = overrideConfig ?: BudsPrefs(appContext).load()
            val wm = appContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            windowManager = wm

            val owner = OverlayLifecycleOwner().apply { onCreate() }
            lifecycleOwner = owner

            val composeView = ComposeView(appContext).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
                setViewTreeLifecycleOwner(owner)
                setViewTreeViewModelStoreOwner(owner)
                setViewTreeSavedStateRegistryOwner(owner)
                setContent {
                    val state = currentBatteryState ?: return@setContent
                    BudsPopupOverlay(
                        batteryState = state,
                        config = config,
                        onDismiss = { dismiss() }
                    )
                }
            }

            val container = object : FrameLayout(appContext) {
                override fun onTouchEvent(event: MotionEvent): Boolean {
                    if (event.action == MotionEvent.ACTION_OUTSIDE) {
                        dismiss()
                        return true
                    }
                    return super.onTouchEvent(event)
                }
            }.apply {
                setViewTreeLifecycleOwner(owner)
                setViewTreeViewModelStoreOwner(owner)
                setViewTreeSavedStateRegistryOwner(owner)
                addView(composeView)
            }

            val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_BLUR_BEHIND

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                flags,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val blurPx = (config.blurRadiusDp * appContext.resources.displayMetrics.density).roundToInt()
                    blurBehindRadius = blurPx.coerceIn(0, 120)
                }
            }

            runCatching {
                wm.addView(container, params)
                overlayView = container
                Log.d(TAG, "Overlay shown for ${batteryState.deviceName}")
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
            Log.d(TAG, "Overlay dismissed")
        }
    }
}
