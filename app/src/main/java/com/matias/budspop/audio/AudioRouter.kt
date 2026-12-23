package com.matias.budspop.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.util.Log
import com.matias.budspop.R
import com.matias.budspop.data.BudsConfig
import java.io.File

object AudioRouter {
    private const val TAG = "BudsPopAudio"

    fun findBuiltInSpeaker(audioManager: AudioManager): AudioDeviceInfo? {
        return audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
    }

    fun findConnectedBluetoothOutput(audioManager: AudioManager): AudioDeviceInfo? {
        val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        return devices.firstOrNull { dev ->
            dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    (dev.type == AudioDeviceInfo.TYPE_BLE_HEADSET || dev.type == AudioDeviceInfo.TYPE_BLE_SPEAKER)) ||
                dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
        }
    }

    fun playPhoneConfirmationChime(context: Context, config: BudsConfig) {
        if (!config.playPhoneConnectSound) return
        val appContext = context.applicationContext
        val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val speaker = findBuiltInSpeaker(audioManager)

        runCatching {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()

            val player = MediaPlayer().apply {
                setAudioAttributes(attrs)
                val customPath = config.customPhoneSoundPath?.takeIf { File(it).exists() }
                if (customPath != null) {
                    setDataSource(appContext, Uri.fromFile(File(customPath)))
                } else {
                    val afd = appContext.resources.openRawResourceFd(R.raw.buds_connect_chime)
                    setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                    afd.close()
                }
                if (speaker != null) {
                    setPreferredDevice(speaker)
                }
                val vol = config.phoneSoundVolume.coerceIn(0.05f, 1.0f)
                setVolume(vol, vol)
                setOnCompletionListener { mp ->
                    runCatching { mp.release() }
                }
                setOnErrorListener { mp, _, _ ->
                    runCatching { mp.release() }
                    true
                }
                prepare()
                start()
            }
            Log.d(TAG, "Playing phone speaker chime (preferredDevice=${speaker?.productName ?: "default"}, vol=${config.phoneSoundVolume})")
        }.onFailure { err ->
            Log.w(TAG, "Failed to play phone confirmation chime", err)
        }
    }
}
