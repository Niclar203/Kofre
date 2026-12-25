package io.github.niclar203.kofre.player

import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTimestamp
import android.media.AudioTrack
import android.os.SystemClock
import kotlin.math.abs

/**
 * Measures how long the sound takes to be heard once Android accepts it, by playing silence for a moment. It also finds out
 * whether it really goes to a Bluetooth device: if not, there is nothing to measure.
 */
internal class LatencyProbe(private val onResult: (latencyMs: Int?, elsewhere: Boolean) -> Unit) : Thread("latency-probe") {
    @Volatile
    private var cancelled = false

    private var elsewhere = false

    fun cancel() { cancelled = true }

    override fun run() {
        val result = runCatching { measure() }.getOrNull()
        if (!cancelled) onResult(result, elsewhere)
    }

    private fun measure(): Int? {
        val rate = AudioTrack.getNativeOutputSampleRate(AudioManager.STREAM_MUSIC)
        val size = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT)
        if (size <= 0) return null
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
            )
            .setAudioFormat(
                AudioFormat.Builder().setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build()
            )
            .setBufferSizeInBytes(size)
            .build()
        try {
            val silence = ByteArray(size)
            val heard = AudioTimestamp()
            val samples = mutableListOf<Int>()
            var firstHeard = 0L
            var away = 0
            track.play()
            val end = SystemClock.elapsedRealtime() + TIMEOUT_MS
            while (!cancelled && samples.size < SAMPLES && SystemClock.elapsedRealtime() < end) {
                if (track.write(silence, 0, size, AudioTrack.WRITE_NON_BLOCKING) < 0) return null
                val output: AudioDeviceInfo? = track.routedDevice
                away = if (output != null && output.type !in AudioRoute.BLUETOOTH) away + 1 else 0
                // Not at the first sign: Bluetooth takes a moment to start.
                if (away >= AWAY) {
                    elsewhere = true
                    return null
                }
                if (track.getTimestamp(heard) && heard.framePosition > 0) {
                    val now = SystemClock.elapsedRealtime()
                    if (firstHeard == 0L) firstHeard = now
                    // The first timestamps are not reliable.
                    if (now - firstHeard >= SETTLE_MS) {
                        samples += latency(track.playbackHeadPosition.toLong(), heard.framePosition, System.nanoTime() - heard.nanoTime, rate)
                    }
                }
                sleep(INTERVAL_MS)
            }
            return if (samples.size < SAMPLES) null else plausible(samples)
        } finally {
            track.release()
        }
    }

    companion object {
        private const val SETTLE_MS = 1_000L
        private const val INTERVAL_MS = 15L
        private const val TIMEOUT_MS = 6_000L
        private const val SAMPLES = 40
        private const val AWAY = 20

        /** Milliseconds between the [accepted] frame and the one being heard, which was [heard] some [elapsedNs] ago. */
        fun latency(accepted: Long, heard: Long, elapsedNs: Long, rate: Int): Int =
            ((accepted - heard) * 1_000 / rate - elapsedNs / 1_000_000).toInt()

        /** The median, or null if it cannot be Bluetooth's: some phones leave it out of their timestamps. */
        fun plausible(samples: List<Int>): Int? = samples.sorted().getOrNull(samples.size / 2)?.takeIf { it in 60..1_000 }
    }
}

/**
 * Follows the latency of one Bluetooth device through repeated measurements. Correcting it makes VLC pause for an instant, so a
 * change only counts when two measurements in a row agree on it.
 */
internal class LatencyTracker(latencyMs: Int?) {
    /** The latency to correct, or null if it was never measured. */
    var latencyMs: Int? = latencyMs
        private set
    private var candidate: Int? = null
    private var failures = 0

    /** Takes a new measurement, null if it failed. Returns how many milliseconds to wait before the next one. */
    fun add(measured: Int?): Long {
        if (measured == null) {
            candidate = null
            return if (++failures < MAX_FAILURES) INTERVAL_MS else UNABLE_MS
        }
        failures = 0
        val known = latencyMs
        val previous = candidate
        candidate = null
        when {
            known == null -> latencyMs = measured
            close(measured, known) -> Unit
            previous == null -> {
                candidate = measured
                return CONFIRM_MS
            }
            close(measured, previous) -> latencyMs = measured
            else -> candidate = measured
        }
        return INTERVAL_MS
    }

    private fun close(a: Int, b: Int) = abs(a - b) < NOTICEABLE_MS

    companion object {
        /** Nobody notices less than this. */
        const val NOTICEABLE_MS = 30
        const val INTERVAL_MS = 15_000L
        const val CONFIRM_MS = 1_000L

        /** Some phones never tell: from [MAX_FAILURES] on, it hardly tries. */
        const val UNABLE_MS = 120_000L
        const val MAX_FAILURES = 3
    }
}
