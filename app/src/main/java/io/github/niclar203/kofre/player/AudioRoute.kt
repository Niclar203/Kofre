package io.github.niclar203.kofre.player

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper

/**
 * Whether the sound goes to a Bluetooth device and how late it is heard there, which VLC does not take into account.
 * With the speaker, a cable or anything else, there is nothing to correct.
 * The latency of each device is measured again and again while playing, and remembered for the next time.
 * [onChange] runs when either may have changed.
 */
class AudioRoute(context: Context, private val onChange: () -> Unit) {
    private val manager = context.getSystemService(AudioManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val store = context.getSharedPreferences("bluetooth", Context.MODE_PRIVATE)
    private val recheck = Runnable { restart() }
    private val next = Runnable { check() }
    private val poll = Runnable { followOutput() }
    private var probe: LatencyProbe? = null

    private var watching = false
    /** The device being watched, null without Bluetooth, and its measurements. */
    private var watched: String? = null
    private var tracker: LatencyTracker? = null

    private val callback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) = changed()
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) = changed()
    }

    /** Registering may report the connected devices at once, before the owner is ready for [onChange]. */
    private var ready = false

    init {
        manager.registerAudioDeviceCallback(callback, handler)
        ready = true
    }

    /** Android switches the output a moment after the device connects, so it is checked again. */
    private fun changed() {
        if (!ready) return
        restart()
        handler.removeCallbacks(recheck)
        handler.postDelayed(recheck, 1_000)
    }

    /** The last measurement found this app's sound going somewhere else, whatever [device] says. */
    private var elsewhere = false

    /** The name of the Bluetooth device where Android says media is playing, or null. */
    private val device: String?
        get() {
            val active = if (Build.VERSION.SDK_INT >= 33) runCatching { manager.getAudioDevicesForAttributes(MEDIA) }.getOrNull() else null
            val outputs = active ?: runCatching { manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList() }.getOrDefault(emptyList())
            // Before Android 13 only the connected ones are known: with a cable plugged in, it may be the one in use.
            if (!usesBluetooth(outputs.map { it.type }, known = active != null)) return null
            return outputs.first { it.type in BLUETOOTH }.productName?.toString().orEmpty()
        }

    val bluetooth: Boolean get() = !elsewhere && device != null
    val latencyMs: Int get() = device?.takeIf { !elsewhere }?.let { remembered(it) ?: TYPICAL_MS } ?: 0

    private fun remembered(name: String): Int? = store.getInt(name, 0).takeIf { it > 0 }

    /** To be called while playing, not before: Bluetooth takes a while to start. [stopMeasuring] ends it. */
    fun watch() {
        if (watching) return
        watching = true
        watched = device
        tracker = watched?.let { LatencyTracker(remembered(it)) }
        handler.postDelayed(poll, POLL_MS)
        check()
    }

    /** The output can also be switched by hand, with nothing connecting or disconnecting: Android does not report it. */
    private fun followOutput() {
        if (device != watched) restart() else handler.postDelayed(poll, POLL_MS)
    }

    private fun check() {
        val name = device
        if (name != watched) {
            restart()
            return
        }
        val current = tracker
        if (name == null || current == null) return
        probe = LatencyProbe { result, away ->
            handler.post { if (tracker === current) measured(name, current, result, away) }
        }.also { it.start() }
    }

    private fun measured(name: String, current: LatencyTracker, result: Int?, away: Boolean) {
        probe = null
        // It is of no use if the output was switched meanwhile.
        if (device != name) {
            restart()
            return
        }
        if (away != elsewhere) {
            elsewhere = away
            onChange()
        }
        if (away) {
            handler.postDelayed(next, LatencyTracker.INTERVAL_MS)
            return
        }
        val before = current.latencyMs
        handler.postDelayed(next, current.add(result))
        val now = current.latencyMs
        if (now != null && now != before) {
            store.edit().putInt(name, now).apply()
            onChange()
        }
    }

    /** [onChange] starts watching again if it is still playing. */
    private fun restart() {
        stopMeasuring()
        elsewhere = false
        onChange()
    }

    fun stopMeasuring() {
        watching = false
        tracker = null
        handler.removeCallbacks(next)
        handler.removeCallbacks(poll)
        probe?.cancel()
        probe = null
    }

    fun release() {
        stopMeasuring()
        handler.removeCallbacks(recheck)
        manager.unregisterAudioDeviceCallback(callback)
    }

    internal companion object {
        /** Used until it is measured, or if the phone does not say. */
        private const val TYPICAL_MS = 200
        private const val POLL_MS = 2_000L

        private val MEDIA: AudioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()

        @SuppressLint("InlinedApi")
        val BLUETOOTH = setOf(
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_HEARING_AID, AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_BLE_SPEAKER, AudioDeviceInfo.TYPE_BLE_BROADCAST,
        )

        private val CABLE = setOf(
            AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_LINE_ANALOG, AudioDeviceInfo.TYPE_HDMI,
        )

        /** [types]: the outputs in use if [known], or else all the connected ones. */
        fun usesBluetooth(types: List<Int>, known: Boolean): Boolean =
            types.any { it in BLUETOOTH } && (known || types.none { it in CABLE })
    }
}
