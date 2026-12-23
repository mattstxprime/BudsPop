package com.matias.budspop.data

import android.bluetooth.BluetoothClass
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.matias.budspop.battery.BatteryState
import com.matias.budspop.battery.BluetoothClassFilter
import java.io.File

enum class VisualMode(val label: String) {
    MODEL_3D("Modelo 3D (.glb)"),
    VIDEO("Video Loop (.mp4 / .webm)"),
    IMAGE("Imagen (.png / .webp / .gif)")
}

enum class ThemeMode(val label: String) {
    SYSTEM("Sistema"),
    LIGHT("Claro"),
    DARK("Oscuro")
}

data class BudsConfig(
    val targetDeviceName: String = DEFAULT_DEVICE_NAME,
    val matchAnyAudioDevice: Boolean = true,
    val visualMode: VisualMode = VisualMode.MODEL_3D,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val customModelPath: String? = null,
    val customVideoPath: String? = null,
    val customImagePath: String? = null,
    val blurRadiusDp: Float = 32f,
    val cardOpacity: Float = 0.44f,
    val useDynamicColor: Boolean = true,
    val accentColorArgb: Long = 0xFF5EEAD4L,
    val displayDurationMs: Long = 4000L,
    val allowedDevices: Set<String> = emptySet(),
    val blockedDevices: Set<String> = emptySet()
) {
    companion object {
        const val DEFAULT_DEVICE_NAME = "Redmi Buds 6 Play"
    }
}

class BudsPrefs(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("budspop_prefs", Context.MODE_PRIVATE)

    fun load(): BudsConfig {
        val modeName = prefs.getString(KEY_VISUAL_MODE, VisualMode.MODEL_3D.name)
        val mode = runCatching { VisualMode.valueOf(modeName ?: "") }.getOrDefault(VisualMode.MODEL_3D)
        val themeName = prefs.getString(KEY_THEME_MODE, ThemeMode.SYSTEM.name)
        val theme = runCatching { ThemeMode.valueOf(themeName ?: "") }.getOrDefault(ThemeMode.SYSTEM)

        return BudsConfig(
            targetDeviceName = prefs.getString(KEY_TARGET_DEVICE, BudsConfig.DEFAULT_DEVICE_NAME)
                ?: BudsConfig.DEFAULT_DEVICE_NAME,
            matchAnyAudioDevice = prefs.getBoolean(KEY_MATCH_ANY, true),
            visualMode = mode,
            themeMode = theme,
            customModelPath = prefs.getString(KEY_CUSTOM_MODEL, null)?.takeIf { File(it).exists() },
            customVideoPath = prefs.getString(KEY_CUSTOM_VIDEO, null)?.takeIf { File(it).exists() },
            customImagePath = prefs.getString(KEY_CUSTOM_IMAGE, null)?.takeIf { File(it).exists() },
            blurRadiusDp = prefs.getFloat(KEY_BLUR_RADIUS, 32f).coerceIn(0f, 50f),
            cardOpacity = prefs.getFloat(KEY_CARD_OPACITY, 0.44f).coerceIn(0.20f, 0.80f),
            useDynamicColor = prefs.getBoolean(KEY_DYNAMIC_COLOR, true),
            accentColorArgb = prefs.getLong(KEY_ACCENT_COLOR, 0xFF5EEAD4L),
            displayDurationMs = prefs.getLong(KEY_DURATION_MS, 4000L).coerceIn(2000L, 10000L),
            allowedDevices = prefs.getStringSet(KEY_ALLOWED_DEVICES, emptySet()) ?: emptySet(),
            blockedDevices = prefs.getStringSet(KEY_BLOCKED_DEVICES, emptySet()) ?: emptySet()
        )
    }

    fun save(config: BudsConfig) {
        prefs.edit()
            .putString(KEY_TARGET_DEVICE, config.targetDeviceName.trim().ifEmpty { BudsConfig.DEFAULT_DEVICE_NAME })
            .putBoolean(KEY_MATCH_ANY, config.matchAnyAudioDevice)
            .putString(KEY_VISUAL_MODE, config.visualMode.name)
            .putString(KEY_THEME_MODE, config.themeMode.name)
            .putString(KEY_CUSTOM_MODEL, config.customModelPath)
            .putString(KEY_CUSTOM_VIDEO, config.customVideoPath)
            .putString(KEY_CUSTOM_IMAGE, config.customImagePath)
            .putFloat(KEY_BLUR_RADIUS, config.blurRadiusDp)
            .putFloat(KEY_CARD_OPACITY, config.cardOpacity)
            .putBoolean(KEY_DYNAMIC_COLOR, config.useDynamicColor)
            .putLong(KEY_ACCENT_COLOR, config.accentColorArgb)
            .putLong(KEY_DURATION_MS, config.displayDurationMs)
            .putStringSet(KEY_ALLOWED_DEVICES, config.allowedDevices)
            .putStringSet(KEY_BLOCKED_DEVICES, config.blockedDevices)
            .apply()
    }

    fun isDeviceAllowed(
        address: String?,
        name: String?,
        btClass: BluetoothClass?,
        rawClassInt: Int? = null
    ): Boolean {
        val config = load()
        val id = address ?: name
        if (id != null && id in config.blockedDevices) return false
        if (id != null && id in config.allowedDevices) return true

        val classAllowed = if (rawClassInt != null) {
            BluetoothClassFilter.isHeadphoneOrEarbudsInt(rawClassInt)
        } else {
            BluetoothClassFilter.isHeadphoneOrEarbuds(btClass)
        }
        if (!classAllowed) return false

        if (config.matchAnyAudioDevice) return true
        return !name.isNullOrBlank() && name.contains(config.targetDeviceName, ignoreCase = true)
    }

    fun saveDetailedBattery(deviceKey: String, left: Int?, right: Int?, case: Int?) {
        val norm = normalizeKey(deviceKey)
        prefs.edit().apply {
            putBoolean("det_supported_$norm", true)
            if (left != null) putInt("det_l_$norm", left)
            if (right != null) putInt("det_r_$norm", right)
            if (case != null) putInt("det_c_$norm", case)
        }.apply()
    }

    fun supportsDetailedBattery(deviceKey: String): Boolean {
        val norm = normalizeKey(deviceKey)
        return prefs.getBoolean("det_supported_$norm", false)
    }

    fun getCachedDetailedBattery(deviceKey: String, displayName: String): BatteryState? {
        val norm = normalizeKey(deviceKey)
        if (!prefs.getBoolean("det_supported_$norm", false)) return null
        val l = prefs.getInt("det_l_$norm", -1).takeIf { it in 0..100 }
        val r = prefs.getInt("det_r_$norm", -1).takeIf { it in 0..100 }
        val c = prefs.getInt("det_c_$norm", -1).takeIf { it in 0..100 }
        return BatteryState(
            deviceName = displayName,
            left = l,
            right = r,
            case = c,
            forceDetailedLayout = true
        )
    }

    private fun normalizeKey(key: String): String =
        key.trim().lowercase().replace(Regex("[^a-z0-9]"), "_")

    fun importAnyAsset(uri: Uri): Pair<VisualMode, String>? {
        val ext = queryExtension(uri) ?: return null
        val mode = when (ext) {
            "glb", "gltf" -> VisualMode.MODEL_3D
            "mp4", "webm", "mkv", "mov" -> VisualMode.VIDEO
            else -> VisualMode.IMAGE
        }
        val path = importCustomAsset(uri, mode, ext) ?: return null
        return mode to path
    }

    fun importCustomAsset(uri: Uri, mode: VisualMode, forcedExt: String? = null): String? {
        val dir = File(appContext.filesDir, "custom_assets").apply { mkdirs() }
        val ext = forcedExt ?: queryExtension(uri) ?: when (mode) {
            VisualMode.MODEL_3D -> "glb"
            VisualMode.VIDEO -> "mp4"
            VisualMode.IMAGE -> "png"
        }
        val dest = File(dir, "custom_${mode.name.lowercase()}.$ext")
        return runCatching {
            appContext.contentResolver.openInputStream(uri)?.use { input ->
                dest.outputStream().use { output -> input.copyTo(output) }
            }
            dest.absolutePath
        }.getOrNull()
    }

    private fun queryExtension(uri: Uri): String? {
        val name = appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            } ?: uri.lastPathSegment
        return name?.substringAfterLast('.', "")?.lowercase()?.takeIf { it.isNotBlank() && it.length <= 6 }
    }

    companion object {
        private const val KEY_TARGET_DEVICE = "target_device_name"
        private const val KEY_MATCH_ANY = "match_any_audio_device"
        private const val KEY_VISUAL_MODE = "visual_mode"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_CUSTOM_MODEL = "custom_model_path"
        private const val KEY_CUSTOM_VIDEO = "custom_video_path"
        private const val KEY_CUSTOM_IMAGE = "custom_image_path"
        private const val KEY_BLUR_RADIUS = "blur_radius_dp"
        private const val KEY_CARD_OPACITY = "card_opacity"
        private const val KEY_DYNAMIC_COLOR = "use_dynamic_color"
        private const val KEY_ACCENT_COLOR = "accent_color_argb"
        private const val KEY_DURATION_MS = "display_duration_ms"
        private const val KEY_ALLOWED_DEVICES = "allowed_devices"
        private const val KEY_BLOCKED_DEVICES = "blocked_devices"
    }
}
