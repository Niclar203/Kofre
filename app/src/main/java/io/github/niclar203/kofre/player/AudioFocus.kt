package io.github.niclar203.kofre.player

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import androidx.core.content.ContextCompat

/** Yields the audio to calls and other apps, and pauses when headphones are unplugged. */
class AudioFocus(
    private val context: Context,
    movie: Boolean,
    private val isPlaying: () -> Boolean,
    private val pause: () -> Unit,
    private val resume: () -> Unit,
    private val duck: (Boolean) -> Unit,
) {
    private val manager = context.getSystemService(AudioManager::class.java)
    private var resumeOnGain = false
    private var held = false

    private val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(if (movie) AudioAttributes.CONTENT_TYPE_MOVIE else AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
        )
        .setOnAudioFocusChangeListener { change ->
            when (change) {
                AudioManager.AUDIOFOCUS_GAIN -> {
                    duck(false)
                    if (resumeOnGain) resume()
                    resumeOnGain = false
                }
                AudioManager.AUDIOFOCUS_LOSS -> {
                    abandon()
                    pause()
                }
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                    // If it was already paused, it must not start by itself when the call ends.
                    val wasPlaying = isPlaying()
                    pause()
                    resumeOnGain = wasPlaying
                }
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> duck(true)
            }
        }
        .build()

    private val noisy = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) pause()
        }
    }

    fun request(): Boolean {
        resumeOnGain = false
        if (held) return true
        held = manager.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        if (held) {
            ContextCompat.registerReceiver(
                context, noisy, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED,
            )
        }
        return held
    }

    /** The user paused by hand: do not resume by itself when a call ends. */
    fun cancelAutoResume() {
        resumeOnGain = false
    }

    fun abandon() {
        resumeOnGain = false
        if (!held) return
        held = false
        manager.abandonAudioFocusRequest(request)
        runCatching { context.unregisterReceiver(noisy) }
    }
}
