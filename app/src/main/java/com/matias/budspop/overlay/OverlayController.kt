package com.matias.budspop.overlay

import android.content.Context
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.Display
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
import com.matias.budspop.audio.AudioRouter
import com.matias.budspop.battery.BatteryState
import com.matias.budspop.data.BudsConfig
import com.matias.budspop.data.BudsPrefs
import com.matias.budspop.data.DismissMode
import com.matias.budspop.data.RefreshRateOption
import kotlin.math.abs
import kotlin.math.roundToInt

object DisplayRefreshHelper {
    fun getSupportedRates(display: Display?): Set<Int> {
        if (display == null) return emptySet()
        return display.supportedModes.map { it.refreshRate.roundToInt() }.toSet()
    }

    fun applyToLayoutParams(
        params: WindowManager.LayoutParams,
        display: Display?,
        option: RefreshRateOption
    ) {
        if (option == RefreshRateOption.AUTO) {
            params.preferredRefreshRate = 0f
            params.preferredDisplayModeId = 0
            return
        }
        val targetHz = option.hz.toFloat()
        params.preferredRefreshRate = targetHz
        if (display != null) {
            val active = display.mode
            val bestMode = display.supportedModes
                .filter { it.physicalWidth == active.physicalWidth && it.physicalHeight == active.physicalHeight }
                .minByOrNull { abs(it.refreshRate - targetHz) }
            if (bestMode != null && abs(bestMode.refreshRate - targetHz) <= 5f) {
                params.preferredDisplayModeId = bestMode.modeId
            } else {
                params.preferredDisplayModeId = 0
            }
        }
    }
}

object OverlayController {
    private const val TAG = "BudsPopOverlay"
    private const val TRIGGER_TAG = "BudsPopTrigger"

    private val mainHandler = Handler(Looper.getMainLooper())
    private var windowManager: WindowManager? = null
    private var overlayView: View? = null
    private var overlayParams: WindowManager.LayoutParams? = null
    private var targetBlurPx: Int = 0
    private var lastAppliedBlurPx: Int = -1
    private var lifecycleOwner: OverlayLifecycleOwner? = null

    private var currentBatteryState by mutableStateOf<BatteryState?>(null)
    private var lastShowElapsedMs: Long = 0L
    private var activeMaxDurationMs: Long = 0L
    private var isShowing: Boolean = false

    private val watchdogRunnable = Runnable {
        if (isShowing || overlayView != null) {
            Log.w(TRIGGER_TAG, "Watchdog fired: overlay stuck > duration+5s, forcing state reset()")
            resetInternal()
        }
    }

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
            Log.w(TRIGGER_TAG, "Blocked: SYSTEM_ALERT_WINDOW not granted")
            return
        }

        mainHandler.post {
            val now = SystemClock.elapsedRealtime()
            val config = overrideConfig ?: BudsPrefs(appContext).load()

            // Watchdog / stale-state check
            val existing = overlayView
            if (existing != null) {
                val detached = !existing.isAttachedToWindow
                val expired = config.dismissMode == DismissMode.AUTO_TIMER &&
                    lastShowElapsedMs > 0L &&
                    (now - lastShowElapsedMs) > (activeMaxDurationMs + 5000L)

                if (detached || expired) {
                    Log.w(TRIGGER_TAG, "Stale overlay detected (detached=$detached, expired=$expired) -> resetting")
                    resetInternal()
                } else {
                    Log.d(TRIGGER_TAG, "Overlay already active & attached -> updating battery state in place")
                    val prev = currentBatteryState
                    currentBatteryState = if (prev != null && !batteryState.hasDetailedLevels && prev.forceDetailedLayout) {
                        prev.copy(single = batteryState.single ?: prev.single, timestamp = batteryState.timestamp)
                    } else {
                        batteryState
                    }
                    return@post
                }
            } else if (isShowing) {
                Log.w(TRIGGER_TAG, "isShowing was true with null overlayView -> resetting")
                resetInternal()
            }

            if (!force && lastShowElapsedMs > 0L && (now - lastShowElapsedMs) < 1500L) {
                Log.d(TRIGGER_TAG, "Debounced duplicate show within 1500ms")
                return@post
            }

            Log.d(TRIGGER_TAG, "State check passed -> creating overlay for '${batteryState.deviceName}'")
            lastShowElapsedMs = now
            isShowing = true
            currentBatteryState = batteryState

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

            val blurFlag = if (config.enableBlurEffect) WindowManager.LayoutParams.FLAG_BLUR_BEHIND else 0
            val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or
                blurFlag

            targetBlurPx = if (config.enableBlurEffect) {
                (config.blurRadiusDp * appContext.resources.displayMetrics.density).roundToInt().coerceIn(0, 140)
            } else 0
            lastAppliedBlurPx = 0

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                flags,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.CENTER
                dimAmount = 0f
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    blurBehindRadius = 0
                }
                layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                } else {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    fitInsetsTypes = 0
                }
                val dm = appContext.getSystemService(DisplayManager::class.java)
                val display = dm?.getDisplay(Display.DEFAULT_DISPLAY)
                DisplayRefreshHelper.applyToLayoutParams(this, display, config.refreshRate)
            }

            var added = false
            try {
                wm.addView(container, params)
                overlayView = container
                overlayParams = params
                added = true

                // Schedule safety watchdog for AUTO_TIMER (dataDelay + duration + 5s margin)
                mainHandler.removeCallbacks(watchdogRunnable)
                activeMaxDurationMs = config.dataDelayMs.coerceIn(0L, 5000L) + config.displayDurationMs
                if (config.dismissMode == DismissMode.AUTO_TIMER) {
                    mainHandler.postDelayed(watchdogRunnable, activeMaxDurationMs + 5000L)
                }

                AudioRouter.playPhoneConfirmationChime(appContext, config)
                Log.d(TRIGGER_TAG, "addView() executed successfully for ${batteryState.deviceName} (aura=${config.enableAuraEffect}, blur=${config.enableBlurEffect})")
            } catch (err: Throwable) {
                Log.e(TRIGGER_TAG, "addView() failed for ${batteryState.deviceName}", err)
            } finally {
                if (!added) {
                    resetInternal()
                }
            }
        }
    }

    fun updateBlurProgress(progress: Float) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        if (targetBlurPx <= 0) return
        val view = overlayView ?: return
        val params = overlayParams ?: return
        val wm = windowManager ?: return
        val newPx = (targetBlurPx * progress.coerceIn(0f, 1f)).roundToInt()
        if (abs(newPx - lastAppliedBlurPx) >= 4 || (newPx == 0 && lastAppliedBlurPx != 0) || (newPx == targetBlurPx && lastAppliedBlurPx != targetBlurPx)) {
            lastAppliedBlurPx = newPx
            params.blurBehindRadius = newPx
            runCatching { wm.updateViewLayout(view, params) }
        }
    }

    fun dismiss() {
        mainHandler.post {
            resetInternal()
        }
    }

    private fun resetInternal() {
        mainHandler.removeCallbacks(watchdogRunnable)
        val view = overlayView
        try {
            if (view != null) {
                runCatching {
                    windowManager?.removeViewImmediate(view)
                }.onFailure {
                    runCatching { windowManager?.removeView(view) }
                }
            }
        } finally {
            overlayView = null
            overlayParams = null
            targetBlurPx = 0
            lastAppliedBlurPx = -1
            isShowing = false
            runCatching { lifecycleOwner?.onDestroy() }
            lifecycleOwner = null
            currentBatteryState = null
            Log.d(TAG, "Overlay dismissed & state reset")
        }
    }
}
