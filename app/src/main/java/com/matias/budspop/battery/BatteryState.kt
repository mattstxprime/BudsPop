package com.matias.budspop.battery

import android.annotation.SuppressLint
import android.app.Notification
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.service.notification.StatusBarNotification
import android.util.Log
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
        }.getOrNull() ?: return null

        fun readKey(key: Int): Int? = runCatching {
            val bytes = getMetadataMethod.invoke(device, key) as? ByteArray ?: return@runCatching null
            val raw = String(bytes, Charsets.UTF_8).trim()
            val parsed = raw.toIntOrNull()?.takeIf { it in 0..100 }
            Log.d("BudsPopBattery", "getMetadata($key) raw='$raw' parsed=$parsed device=$displayName")
            parsed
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

        val combined = listOf(title, text, subText, bigText, lines)
            .filter { it.isNotBlank() }
            .joinToString(" | ")

        if (combined.isBlank()) return null

        Log.d("BudsPopBattery", "FastPair notif pkg=${sbn.packageName} title='$title' text='$text' bigText='$bigText' lines='$lines'")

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
