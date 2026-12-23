package com.matias.budspop.battery

import android.annotation.SuppressLint
import android.app.Notification
import android.bluetooth.BluetoothDevice
import android.service.notification.StatusBarNotification
import java.util.concurrent.ConcurrentHashMap

data class BatteryState(
    val deviceName: String,
    val left: Int? = null,
    val right: Int? = null,
    val case: Int? = null,
    val single: Int? = null,
    val isFromFastPair: Boolean = false,
    val timestamp: Long = System.currentTimeMillis()
) {
    val hasDetailedLevels: Boolean
        get() = left != null || right != null || case != null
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
    @SuppressLint("MissingPermission")
    fun readLevel(device: BluetoothDevice?): Int? {
        if (device == null) return null
        val reflected = runCatching {
            val method = BluetoothDevice::class.java.getMethod("getBatteryLevel")
            (method.invoke(device) as? Int)?.takeIf { it in 0..100 }
        }.getOrNull()
        return reflected ?: BluetoothBatteryCache.get(device.address)
    }
}

object FastPairNotificationParser {
    private val FAST_PAIR_PACKAGES = setOf(
        "com.google.android.gms",
        "com.android.bluetooth",
        "com.xiaomi.bluetooth"
    )

    private val LEFT_REGEX = Regex("""(?:L|Left|Izq(?:uierdo)?)\s*[:\-•]?\s*(\d{1,3})\s*%""", RegexOption.IGNORE_CASE)
    private val RIGHT_REGEX = Regex("""(?:R|Right|Der(?:echo)?)\s*[:\-•]?\s*(\d{1,3})\s*%""", RegexOption.IGNORE_CASE)
    private val CASE_REGEX = Regex("""(?:Case|Estuche|Caja|Charging\s*case)\s*[:\-•]?\s*(\d{1,3})\s*%""", RegexOption.IGNORE_CASE)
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
            isFromFastPair = true
        )
    }
}
