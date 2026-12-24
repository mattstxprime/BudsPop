package com.matias.budspop.battery

import android.annotation.SuppressLint
import android.app.Notification
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.content.Context
import android.service.notification.StatusBarNotification
import android.util.Log
import com.matias.budspop.data.BudsPrefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

data class BatteryState(
    val deviceName: String,
    val left: Int? = null,
    val right: Int? = null,
    val case: Int? = null,
    val single: Int? = null,
    val forceDetailedLayout: Boolean = false,
    val isFromFastPair: Boolean = false,
    val timestamp: Long = System.currentTimeMillis()
) {
    val hasDetailedLevels: Boolean
        get() = left != null || right != null || case != null

    val hasAnyLevel: Boolean
        get() = hasDetailedLevels || single != null
}

/**
 * Single source of truth for real-time battery state shared across
 * BluetoothConnectionReceiver, BudsNotificationListenerService, and the Overlay UI.
 */
object BatteryStateRepository {
    private const val TAG = "BudsPopBattery"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pollingJob: Job? = null
    @Volatile
    private var sessionStartMs: Long = 0L
    @Volatile
    private var activeCacheKey: String? = null
    @Volatile
    private var prefsRef: BudsPrefs? = null

    private val _batteryFlow = MutableStateFlow<BatteryState?>(null)
    val batteryFlow: StateFlow<BatteryState?> = _batteryFlow.asStateFlow()

    private val _isConnectedFlow = MutableStateFlow(false)
    val isConnectedFlow: StateFlow<Boolean> = _isConnectedFlow.asStateFlow()

    fun init(context: Context) {
        if (prefsRef == null) {
            prefsRef = BudsPrefs(context.applicationContext)
        }
    }

    @Synchronized
    fun setConnected(connected: Boolean) {
        _isConnectedFlow.value = connected
        if (!connected) {
            pollingJob?.cancel()
            pollingJob = null
            sessionStartMs = 0L
            activeCacheKey = null
            _batteryFlow.value = null
            Log.d(TAG, "Device disconnected -> cleared battery StateFlow")
        }
    }

    @Synchronized
    fun startSession(
        deviceName: String,
        forceDetailedLayout: Boolean = true,
        resetIfSame: Boolean = false,
        deviceKey: String = deviceName
    ) {
        _isConnectedFlow.value = true
        activeCacheKey = deviceKey
        val current = _batteryFlow.value
        val now = System.currentTimeMillis()
        if (!resetIfSame && current != null && current.deviceName.equals(deviceName, ignoreCase = true) && (now - sessionStartMs) < 10_000L) {
            Log.d(TAG, "Session already active for '$deviceName', preserving locked values L=${current.left} R=${current.right} Case=${current.case}")
            return
        }
        pollingJob?.cancel()
        sessionStartMs = now
        val initial = BatteryState(
            deviceName = deviceName,
            left = null,
            right = null,
            case = null,
            single = null,
            forceDetailedLayout = forceDetailedLayout,
            isFromFastPair = false
        )
        _batteryFlow.value = initial
        Log.d(TAG, "Session started for '$deviceName' key='$deviceKey' (waiting 4s for real data)")
    }

    fun startMetadataPolling(context: Context, device: BluetoothDevice, deviceName: String) {
        init(context)
        val deviceKey = device.address ?: deviceName
        activeCacheKey = deviceKey
        if (pollingJob?.isActive == true) return
        pollingJob = scope.launch {
            // Active polling every 300ms during the 4s reveal window (14 attempts = 4.2s)
            repeat(14) { attempt ->
                val detailed = BluetoothBatteryReader.readDetailedMetadata(device, deviceName)
                if (detailed != null && detailed.hasDetailedLevels) {
                    mergeAndEmit(detailed, source = "getMetadata(attempt=$attempt)", cacheKey = deviceKey)
                } else {
                    val single = BluetoothBatteryReader.readLevel(device)
                    if (single != null) {
                        val current = _batteryFlow.value
                        if (current == null || !current.hasDetailedLevels) {
                            mergeAndEmit(
                                BatteryState(
                                    deviceName = deviceName,
                                    single = single,
                                    forceDetailedLayout = current?.forceDetailedLayout ?: false
                                ),
                                source = "getBatteryLevel(attempt=$attempt)",
                                cacheKey = deviceKey
                            )
                        }
                    }
                }
                delay(300L)
            }
            // At t ~ 4s: if any field is still null, fill from MAC backup cache (never show -- if known)
            applyMacBackupFallbackIfNeeded(deviceKey, deviceName)
        }
    }

    @Synchronized
    fun applyMacBackupFallbackIfNeeded(deviceKey: String? = activeCacheKey, displayName: String) {
        val resolvedKey = deviceKey ?: return
        val current = _batteryFlow.value ?: return
        if (current.left != null && current.right != null && current.case != null) return
        val cached = prefsRef?.getCachedDetailedBattery(resolvedKey, displayName)
            ?: prefsRef?.getCachedDetailedBattery(displayName, displayName)
            ?: return

        val filled = current.copy(
            left = current.left ?: cached.left,
            right = current.right ?: cached.right,
            case = current.case ?: cached.case,
            forceDetailedLayout = current.forceDetailedLayout || cached.hasDetailedLevels,
            timestamp = System.currentTimeMillis()
        )
        if (filled != current) {
            _batteryFlow.value = filled
            Log.d(
                TAG,
                "Applied MAC backup cache [$deviceKey]: L=${filled.left} R=${filled.right} Case=${filled.case}"
            )
        }
    }

    fun updateFromFastPair(state: BatteryState, isTest: Boolean = false) {
        val elapsed = System.currentTimeMillis() - sessionStartMs
        if (!isTest && elapsed < 1500L && state.left == 100 && state.right == 100 && state.case == 100) {
            Log.d(TAG, "Ignored early (<1500ms) FastPair 100/100/100 packet for '${state.deviceName}'")
            return
        }
        mergeAndEmit(state, source = "FastPairNotification", cacheKey = activeCacheKey ?: state.deviceName)
    }

    fun updateSingleLevel(deviceName: String, level: Int) {
        if (level !in 0..100) return
        val current = _batteryFlow.value ?: return
        if (current.hasDetailedLevels) return
        mergeAndEmit(
            current.copy(deviceName = deviceName, single = level, timestamp = System.currentTimeMillis()),
            source = "BATTERY_LEVEL_CHANGED",
            cacheKey = activeCacheKey ?: deviceName
        )
    }

    @Synchronized
    fun clearSession() {
        pollingJob?.cancel()
        pollingJob = null
        sessionStartMs = 0L
        activeCacheKey = null
        _batteryFlow.value = null
    }

    @Synchronized
    private fun mergeAndEmit(incoming: BatteryState, source: String, cacheKey: String) {
        val prev = _batteryFlow.value
        val validL = incoming.left?.takeIf { it in 0..100 }
        val validR = incoming.right?.takeIf { it in 0..100 }
        val validC = incoming.case?.takeIf { it in 0..100 }
        val validS = incoming.single?.takeIf { it in 0..100 }

        val merged = if (prev != null && prev.deviceName.equals(incoming.deviceName, ignoreCase = true)) {
            BatteryState(
                deviceName = incoming.deviceName,
                left = validL ?: prev.left,
                right = validR ?: prev.right,
                case = validC ?: prev.case,
                single = validS ?: prev.single,
                forceDetailedLayout = prev.forceDetailedLayout || incoming.forceDetailedLayout || incoming.hasDetailedLevels,
                isFromFastPair = prev.isFromFastPair || incoming.isFromFastPair,
                timestamp = System.currentTimeMillis()
            )
        } else {
            incoming.copy(left = validL, right = validR, case = validC, single = validS)
        }
        _batteryFlow.value = merged
        if (merged.hasDetailedLevels) {
            prefsRef?.saveDetailedBattery(cacheKey, merged.left, merged.right, merged.case)
            if (!cacheKey.equals(merged.deviceName, ignoreCase = true)) {
                prefsRef?.saveDetailedBattery(merged.deviceName, merged.left, merged.right, merged.case)
            }
        }
        Log.d(
            TAG,
            "StateFlow emit [$source]: name='${merged.deviceName}' L=${merged.left} R=${merged.right} Case=${merged.case} Single=${merged.single}"
        )
    }
}

object BluetoothClassFilter {
    private val ALLOWED_DEVICE_CLASSES = setOf(
        BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET,
        BluetoothClass.Device.AUDIO_VIDEO_HEADPHONES,
        BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE
    )

    private val BLOCKED_DEVICE_CLASSES = setOf(
        BluetoothClass.Device.AUDIO_VIDEO_LOUDSPEAKER,
        BluetoothClass.Device.AUDIO_VIDEO_PORTABLE_AUDIO,
        BluetoothClass.Device.AUDIO_VIDEO_HIFI_AUDIO,
        BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO
    )

    fun isBlockedSpeakerOrCar(btClass: BluetoothClass?): Boolean {
        if (btClass == null) return false
        return btClass.deviceClass in BLOCKED_DEVICE_CLASSES
    }

    fun isHeadphoneOrEarbuds(btClass: BluetoothClass?): Boolean {
        if (btClass == null) return false
        if (btClass.majorDeviceClass != BluetoothClass.Device.Major.AUDIO_VIDEO) return false
        val devClass = btClass.deviceClass
        if (devClass in BLOCKED_DEVICE_CLASSES) return false
        return devClass in ALLOWED_DEVICE_CLASSES
    }

    fun isHeadphoneOrEarbudsInt(deviceClassInt: Int): Boolean {
        if (deviceClassInt in BLOCKED_DEVICE_CLASSES) return false
        return deviceClassInt in ALLOWED_DEVICE_CLASSES
    }

    fun describe(btClass: BluetoothClass?): String {
        if (btClass == null) return "Bluetooth"
        return when (btClass.deviceClass) {
            BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET,
            BluetoothClass.Device.AUDIO_VIDEO_HEADPHONES,
            BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE -> "Auriculares"
            BluetoothClass.Device.AUDIO_VIDEO_LOUDSPEAKER,
            BluetoothClass.Device.AUDIO_VIDEO_PORTABLE_AUDIO,
            BluetoothClass.Device.AUDIO_VIDEO_HIFI_AUDIO -> "Altavoz / Parlante"
            BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO -> "Audio de Auto"
            else -> "Otro dispositivo"
        }
    }
}

object BluetoothBatteryCache {
    private val levels = ConcurrentHashMap<String, Int>()

    fun put(address: String?, level: Int) {
        if (address != null && level in 0..100) {
            levels[address] = level
        }
    }

    fun get(address: String?): Int? = address?.let { levels[it] }
}

object BluetoothBatteryReader {
    private const val METADATA_UNTETHERED_LEFT_BATTERY = 10
    private const val METADATA_UNTETHERED_RIGHT_BATTERY = 11
    private const val METADATA_UNTETHERED_CASE_BATTERY = 12

    @SuppressLint("MissingPermission")
    fun readLevel(device: BluetoothDevice?): Int? {
        if (device == null) return null
        val reflected = runCatching {
            val method = BluetoothDevice::class.java.getMethod("getBatteryLevel")
            (method.invoke(device) as? Int)?.takeIf { it in 0..100 }
        }.getOrNull()
        return reflected ?: BluetoothBatteryCache.get(device.address)
    }

    @SuppressLint("MissingPermission")
    fun readDetailedMetadata(device: BluetoothDevice?, displayName: String): BatteryState? {
        if (device == null) return null
        val getMetadataMethod = runCatching {
            BluetoothDevice::class.java.getMethod("getMetadata", Int::class.javaPrimitiveType)
        }.onFailure {
            Log.w("BudsPopBattery", "getMetadata method lookup failed: ${it.message}")
        }.getOrNull() ?: return null

        fun readKey(key: Int): Int? = runCatching {
            val bytes = getMetadataMethod.invoke(device, key) as? ByteArray
            val raw = bytes?.let { String(it, Charsets.UTF_8).trim() } ?: "<null>"
            val parsed = raw.toIntOrNull()?.takeIf { it in 0..100 }
            Log.d("BudsPopBattery", "getMetadata($key) raw='$raw' parsed=$parsed device=$displayName")
            parsed
        }.onFailure {
            val cause = (it as? java.lang.reflect.InvocationTargetException)?.targetException ?: it
            Log.w("BudsPopBattery", "getMetadata($key) threw ${cause.javaClass.simpleName}: ${cause.message}")
        }.getOrNull()

        val left = readKey(METADATA_UNTETHERED_LEFT_BATTERY)
        val right = readKey(METADATA_UNTETHERED_RIGHT_BATTERY)
        val caseLevel = readKey(METADATA_UNTETHERED_CASE_BATTERY)
        if (left == null && right == null && caseLevel == null) return null

        return BatteryState(
            deviceName = displayName,
            left = left,
            right = right,
            case = caseLevel,
            forceDetailedLayout = true,
            isFromFastPair = false
        )
    }
}

object FastPairNotificationParser {
    private val FAST_PAIR_PACKAGES = setOf(
        "com.google.android.gms",
        "com.android.bluetooth",
        "com.xiaomi.bluetooth"
    )

    private val LEFT_REGEX = Regex("""(?:izq(?:uierdo)?|left|\bL\b)\D{0,8}(\d{1,3})\s*%""", RegexOption.IGNORE_CASE)
    private val RIGHT_REGEX = Regex("""(?:der(?:echo)?|right|\bR\b)\D{0,8}(\d{1,3})\s*%""", RegexOption.IGNORE_CASE)
    private val CASE_REGEX = Regex("""(?:estuche|caja|funda|case|est\.?)\D{0,10}(\d{1,3})\s*%""", RegexOption.IGNORE_CASE)
    private val SINGLE_PCT_REGEX = Regex("""(\d{1,3})\s*%""")

    fun isCandidatePackage(packageName: String): Boolean = packageName in FAST_PAIR_PACKAGES

    fun parse(
        sbn: StatusBarNotification,
        targetDeviceName: String,
        matchAnyAudio: Boolean
    ): BatteryState? {
        if (!isCandidatePackage(sbn.packageName)) return null
        val extras = sbn.notification.extras ?: return null

        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()
        val lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
            ?.joinToString(" ") { it?.toString().orEmpty() }
            .orEmpty()

        Log.d(
            "BudsPopBattery",
            "GMS/BT notif pkg=${sbn.packageName} title='$title' text='$text' bigText='$bigText' subText='$subText' lines='$lines'"
        )

        val combined = listOf(title, text, subText, bigText, lines)
            .filter { it.isNotBlank() }
            .joinToString(" | ")

        if (combined.isBlank()) return null

        val matchesTarget = targetDeviceName.isNotBlank() &&
            combined.contains(targetDeviceName, ignoreCase = true)
        val hasAudioKeywords = combined.contains("Buds", ignoreCase = true) ||
            combined.contains("Headphone", ignoreCase = true) ||
            combined.contains("Auricular", ignoreCase = true) ||
            combined.contains("Fast Pair", ignoreCase = true) ||
            (LEFT_REGEX.containsMatchIn(combined) && RIGHT_REGEX.containsMatchIn(combined))

        if (!matchesTarget && !(matchAnyAudio && hasAudioKeywords)) {
            return null
        }

        val left = LEFT_REGEX.find(combined)?.groupValues?.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 100)
        val right = RIGHT_REGEX.find(combined)?.groupValues?.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 100)
        val caseLevel = CASE_REGEX.find(combined)?.groupValues?.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 100)
        val single = if (left == null && right == null && caseLevel == null) {
            SINGLE_PCT_REGEX.find(combined)?.groupValues?.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 100)
        } else null

        if (left == null && right == null && caseLevel == null && single == null) {
            return null
        }

        val resolvedName = if (title.isNotBlank() && !title.contains("%")) title else targetDeviceName
        return BatteryState(
            deviceName = resolvedName,
            left = left,
            right = right,
            case = caseLevel,
            single = single,
            forceDetailedLayout = left != null || right != null || caseLevel != null,
            isFromFastPair = true
        )
    }
}
