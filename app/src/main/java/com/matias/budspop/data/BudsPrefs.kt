package com.matias.budspop.data

import android.bluetooth.BluetoothClass
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.matias.budspop.battery.BatteryState
import com.matias.budspop.battery.BluetoothClassFilter
import java.io.File

enum class CardMediaMode(val label: String) {
    CINEMATIC_SHADER("Fondo Cinematográfico (Por defecto)"),
    VIDEO("Video Loop (.mp4 / .webm)"),
    IMAGE("Imagen (.png / .webp / .gif)")
}

enum class GlowStyle(val label: String) {
    IRIDESCENT("Iridiscente"),
    AURORA("Aurora Cian"),
    NEON_ROSE("Neón Rosa"),
    SUNSET("Atardecer")
}

enum class ThemeMode(val label: String) {
    SYSTEM("Sistema"),
    LIGHT("Claro"),
    DARK("Oscuro")
}

enum class DismissMode(val label: String) {
    AUTO_TIMER("Automático (Temporizador)"),
    ON_INTERACT("Hasta interactuar")
}

data class BudsConfig(
    val targetDeviceName: String = DEFAULT_DEVICE_NAME,
    val matchAnyAudioDevice: Boolean = true,
    val mediaMode: CardMediaMode = CardMediaMode.CINEMATIC_SHADER,
    val glowStyle: GlowStyle = GlowStyle.IRIDESCENT,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dismissMode: DismissMode = DismissMode.AUTO_TIMER,
    val enableAuraEffect: Boolean = true,
    val enableBlurEffect: Boolean = true,
    val blurRadiusDp: Float = 28f,
    val playPhoneConnectSound: Boolean = true,
    val customPhoneSoundPath: String? = null,
    val phoneSoundVolume: Float = 0.85f,
    val enableVideoAudioOnBudsOnly: Boolean = false,
    val customVideoPath: String? = null,
    val customImagePath: String? = null,
    val cardOpacity: Float = 0.88f,
    val useDynamicColor: Boolean = true,
    val displayDurationMs: Long = 4500L,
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
        val mediaName = prefs.getString(KEY_MEDIA_MODE, CardMediaMode.CINEMATIC_SHADER.name)
        val media = runCatching { CardMediaMode.valueOf(mediaName ?: "") }.getOrDefault(CardMediaMode.CINEMATIC_SHADER)
        val glowName = prefs.getString(KEY_GLOW_STYLE, GlowStyle.IRIDESCENT.name)
        val glow = runCatching { GlowStyle.valueOf(glowName ?: "") }.getOrDefault(GlowStyle.IRIDESCENT)
        val themeName = prefs.getString(KEY_THEME_MODE, ThemeMode.SYSTEM.name)
        val theme = runCatching { ThemeMode.valueOf(themeName ?: "") }.getOrDefault(ThemeMode.SYSTEM)
        val dismissName = prefs.getString(KEY_DISMISS_MODE, DismissMode.AUTO_TIMER.name)
        val dismiss = runCatching { DismissMode.valueOf(dismissName ?: "") }.getOrDefault(DismissMode.AUTO_TIMER)

        return BudsConfig(
            targetDeviceName = prefs.getString(KEY_TARGET_DEVICE, BudsConfig.DEFAULT_DEVICE_NAME)
                ?: BudsConfig.DEFAULT_DEVICE_NAME,
            matchAnyAudioDevice = prefs.getBoolean(KEY_MATCH_ANY, true),
            mediaMode = media,
            glowStyle = glow,
            themeMode = theme,
            dismissMode = dismiss,
            enableAuraEffect = prefs.getBoolean(KEY_ENABLE_AURA, true),
            enableBlurEffect = prefs.getBoolean(KEY_ENABLE_BLUR, true),
            blurRadiusDp = prefs.getFloat(KEY_BLUR_RADIUS, 28f).coerceIn(8f, 50f),
            playPhoneConnectSound = prefs.getBoolean(KEY_PHONE_SOUND, true),
            customPhoneSoundPath = prefs.getString(KEY_CUSTOM_PHONE_SOUND, null)?.takeIf { File(it).exists() },
            phoneSoundVolume = prefs.getFloat(KEY_PHONE_SOUND_VOL, 0.85f).coerceIn(0.1f, 1.0f),
            enableVideoAudioOnBudsOnly = prefs.getBoolean(KEY_VIDEO_AUDIO_BUDS, false),
            customVideoPath = prefs.getString(KEY_CUSTOM_VIDEO, null)?.takeIf { File(it).exists() },
            customImagePath = prefs.getString(KEY_CUSTOM_IMAGE, null)?.takeIf { File(it).exists() },
            cardOpacity = prefs.getFloat(KEY_CARD_OPACITY, 0.88f).coerceIn(0.45f, 1.0f),
            useDynamicColor = prefs.getBoolean(KEY_DYNAMIC_COLOR, true),
            displayDurationMs = prefs.getLong(KEY_DURATION_MS, 4500L).coerceIn(2000L, 10000L),
            allowedDevices = prefs.getStringSet(KEY_ALLOWED_DEVICES, emptySet()) ?: emptySet(),
            blockedDevices = prefs.getStringSet(KEY_BLOCKED_DEVICES, emptySet()) ?: emptySet()
        )
    }

    fun save(config: BudsConfig) {
        prefs.edit()
            .putString(KEY_TARGET_DEVICE, config.targetDeviceName.trim().ifEmpty { BudsConfig.DEFAULT_DEVICE_NAME })
            .putBoolean(KEY_MATCH_ANY, config.matchAnyAudioDevice)
            .putString(KEY_MEDIA_MODE, config.mediaMode.name)
            .putString(KEY_GLOW_STYLE, config.glowStyle.name)
            .putString(KEY_THEME_MODE, config.themeMode.name)
            .putString(KEY_DISMISS_MODE, config.dismissMode.name)
            .putBoolean(KEY_ENABLE_AURA, config.enableAuraEffect)
            .putBoolean(KEY_ENABLE_BLUR, config.enableBlurEffect)
            .putFloat(KEY_BLUR_RADIUS, config.blurRadiusDp)
            .putBoolean(KEY_PHONE_SOUND, config.playPhoneConnectSound)
            .putString(KEY_CUSTOM_PHONE_SOUND, config.customPhoneSoundPath)
            .putFloat(KEY_PHONE_SOUND_VOL, config.phoneSoundVolume)
            .putBoolean(KEY_VIDEO_AUDIO_BUDS, config.enableVideoAudioOnBudsOnly)
            .putString(KEY_CUSTOM_VIDEO, config.customVideoPath)
            .putString(KEY_CUSTOM_IMAGE, config.customImagePath)
            .putFloat(KEY_CARD_OPACITY, config.cardOpacity)
            .putBoolean(KEY_DYNAMIC_COLOR, config.useDynamicColor)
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

        if (rawClassInt != null) {
            return BluetoothClassFilter.isHeadphoneOrEarbudsInt(rawClassInt)
        }
        if (BluetoothClassFilter.isBlockedSpeakerOrCar(btClass)) return false
        if (BluetoothClassFilter.isHeadphoneOrEarbuds(btClass)) return true

        // Dual-mode / BLE ACL_CONNECTED can report UNCATEGORIZED (0x1F00) before SDP completes:
        // allow known earbud/headphone names as long as they are not a blocked speaker/car class.
        val n = name.orEmpty()
        return n.contains("Buds", ignoreCase = true) ||
            n.contains("Pod", ignoreCase = true) ||
            n.contains("Headphone", ignoreCase = true) ||
            n.contains("Earbud", ignoreCase = true) ||
            n.contains("Auricular", ignoreCase = true) ||
            n.contains("TWS", ignoreCase = true) ||
            (config.targetDeviceName.isNotBlank() && n.contains(config.targetDeviceName, ignoreCase = true))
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

    fun importMediaAsset(uri: Uri): Pair<CardMediaMode, String>? {
        val ext = queryExtension(uri) ?: "mp4"
        val mode = when (ext) {
            "mp4", "webm", "mkv", "mov" -> CardMediaMode.VIDEO
            else -> CardMediaMode.IMAGE
        }
        val dir = File(appContext.filesDir, "custom_assets").apply { mkdirs() }
        val dest = File(dir, "card_bg_${mode.name.lowercase()}.$ext")
        val saved = runCatching {
            appContext.contentResolver.openInputStream(uri)?.use { input ->
                dest.outputStream().use { output -> input.copyTo(output) }
            }
            dest.absolutePath
        }.getOrNull() ?: return null
        return mode to saved
    }

    fun importAudioAsset(uri: Uri): String? {
        val ext = queryExtension(uri) ?: "mp3"
        val dir = File(appContext.filesDir, "custom_assets").apply { mkdirs() }
        val dest = File(dir, "connect_chime.$ext")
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
        private const val KEY_MEDIA_MODE = "media_mode"
        private const val KEY_GLOW_STYLE = "glow_style"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_DISMISS_MODE = "dismiss_mode"
        private const val KEY_ENABLE_AURA = "enable_aura_effect"
        private const val KEY_ENABLE_BLUR = "enable_blur_effect"
        private const val KEY_BLUR_RADIUS = "blur_radius_dp"
        private const val KEY_PHONE_SOUND = "play_phone_connect_sound"
        private const val KEY_CUSTOM_PHONE_SOUND = "custom_phone_sound_path"
        private const val KEY_PHONE_SOUND_VOL = "phone_sound_volume"
        private const val KEY_VIDEO_AUDIO_BUDS = "enable_video_audio_on_buds_only"
        private const val KEY_CUSTOM_VIDEO = "custom_video_path"
        private const val KEY_CUSTOM_IMAGE = "custom_image_path"
        private const val KEY_CARD_OPACITY = "card_opacity"
        private const val KEY_DYNAMIC_COLOR = "use_dynamic_color"
        private const val KEY_DURATION_MS = "display_duration_ms"
        private const val KEY_ALLOWED_DEVICES = "allowed_devices"
        private const val KEY_BLOCKED_DEVICES = "blocked_devices"
    }
}
