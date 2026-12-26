package dev.mono.remote.data

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaRouter2
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

enum class OutputKind { Phone, AirPods, AirPodsPro, AirPodsMax, Headphones, Speaker, Car, Tv, Computer }

/** Where the music comes out. [name] is null for the phone's own speaker. */
data class AudioOutput(val kind: OutputKind, val name: String?) {
    companion object {
        val Phone = AudioOutput(OutputKind.Phone, null)

        /** A device's name says more than its type: AirPods are "headphones" to Android. */
        fun named(name: String, fallback: OutputKind): AudioOutput {
            val n = name.lowercase().replace(" ", "")
            val kind = when {
                "airpods" in n && "max" in n.substringAfter("airpods") -> OutputKind.AirPodsMax
                "airpods" in n && "pro" in n.substringAfter("airpods") -> OutputKind.AirPodsPro
                "airpods" in n -> OutputKind.AirPods
                fallback == OutputKind.Headphones && SpeakerNames.any { it in n } -> OutputKind.Speaker
                else -> fallback
            }
            return AudioOutput(kind, name)
        }

        private val SpeakerNames = listOf("speaker", "sonos", "soundbar", "soundlink", "boombox", "homepod", "echo", "partybox")
    }
}

/** Follows the output Android currently sends music to. */
fun audioOutputs(context: Context): Flow<AudioOutput> = callbackFlow {
    val audio = context.getSystemService(AudioManager::class.java)
    val callback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) { trySend(currentOutput(audio)) }
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) { trySend(currentOutput(audio)) }
    }
    audio.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
    // Android has no callback for switching between devices that are already connected.
    launch {
        while (true) {
            trySend(currentOutput(audio))
            delay(1500)
        }
    }
    awaitClose { audio.unregisterAudioDeviceCallback(callback) }
}.distinctUntilChanged()

private fun currentOutput(audio: AudioManager): AudioOutput {
    val devices = if (Build.VERSION.SDK_INT >= 33) {
        audio.getAudioDevicesForAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
    } else {
        audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList()
    }
    // Anything plugged in or paired takes the music from the built-in speaker.
    return devices.firstNotNullOfOrNull { it.toOutput() } ?: AudioOutput.Phone
}

private fun AudioDeviceInfo.toOutput(): AudioOutput? {
    // Android reports the phone's own model when a device has no name.
    val name = productName?.toString()?.trim()?.takeIf { it.isNotEmpty() && it != Build.MODEL }
    fun of(fallback: OutputKind, generic: String) = AudioOutput.named(name ?: generic, fallback)
    return when (type) {
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_HEARING_AID ->
            of(OutputKind.Headphones, "Bluetooth")
        AudioDeviceInfo.TYPE_BLE_SPEAKER -> of(OutputKind.Speaker, "Speaker")
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET -> AudioOutput(OutputKind.Headphones, "Headphones")
        AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE -> of(OutputKind.Headphones, "USB audio")
        AudioDeviceInfo.TYPE_HDMI, AudioDeviceInfo.TYPE_HDMI_ARC, AudioDeviceInfo.TYPE_HDMI_EARC -> of(OutputKind.Tv, "TV")
        AudioDeviceInfo.TYPE_LINE_ANALOG, AudioDeviceInfo.TYPE_LINE_DIGITAL, AudioDeviceInfo.TYPE_AUX_LINE, AudioDeviceInfo.TYPE_DOCK ->
            AudioOutput(OutputKind.Speaker, "Line out")
        else -> null
    }
}

/** Opens Android's own "play on" panel (speaker, headphones, cast devices). */
fun openOutputSwitcher(context: Context) {
    if (Build.VERSION.SDK_INT >= 34 &&
        runCatching { MediaRouter2.getInstance(context).showSystemOutputSwitcher() }.getOrDefault(false)
    ) return
    if (Build.VERSION.SDK_INT in 31..33) {
        val panel = Intent("com.android.systemui.action.LAUNCH_MEDIA_OUTPUT_DIALOG")
            .setPackage("com.android.systemui")
            .putExtra("package_name", context.packageName)
        if (context.packageManager.queryBroadcastReceivers(panel, 0).isNotEmpty()) {
            context.sendBroadcast(panel)
            return
        }
    }
    val fallbacks = listOf("com.android.settings.panel.action.MEDIA_OUTPUT", Settings.ACTION_BLUETOOTH_SETTINGS)
    for (action in fallbacks) {
        val opened = runCatching { context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
        if (opened) return
    }
}
