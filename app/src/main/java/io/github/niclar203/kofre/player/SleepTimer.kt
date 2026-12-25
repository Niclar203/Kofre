package io.github.niclar203.kofre.player

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Sleep timer for falling asleep while listening. It lives in the process, like the audio service. */
object SleepTimer {
    sealed interface Mode {
        /** [endsAt] in time since boot: changing the phone's clock does not affect it. */
        data class At(val endsAt: Long) : Mode
        data object EndOfTrack : Mode
    }

    private val _mode = MutableStateFlow<Mode?>(null)
    val mode: StateFlow<Mode?> = _mode

    fun start(minutes: Int) { _mode.value = Mode.At(SystemClock.elapsedRealtime() + minutes * 60_000L) }
    fun atEndOfTrack() { _mode.value = Mode.EndOfTrack }
    fun cancel() { _mode.value = null }

    fun remaining(): Long = (_mode.value as? Mode.At)?.let { (it.endsAt - SystemClock.elapsedRealtime()).coerceAtLeast(0) } ?: 0

    /** Returns true only once, when the track it had to stop at ends. */
    fun consumeEndOfTrack(): Boolean {
        if (_mode.value != Mode.EndOfTrack) return false
        _mode.value = null
        return true
    }
}
