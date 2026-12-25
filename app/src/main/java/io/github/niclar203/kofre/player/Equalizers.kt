package io.github.niclar203.kofre.player

import androidx.annotation.StringRes
import io.github.niclar203.kofre.R
import io.github.niclar203.kofre.core.EqualizerSettings
import org.videolan.libvlc.MediaPlayer

/** The same ten bands VLC uses, in hertz. */
val equalizerBands = listOf(60, 170, 310, 600, 1000, 3000, 6000, 12000, 14000, 16000)

enum class EqualizerPreset(@param:StringRes val label: Int, vararg values: Float) {
    FLAT(R.string.eq_flat, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
    BASS(R.string.eq_bass, 8f, 7f, 5f, 2f, 0f, 0f, 0f, 0f, 0f, 0f),
    TREBLE(R.string.eq_treble, 0f, 0f, 0f, 0f, 0f, 2f, 5f, 7f, 8f, 8f),
    VOICE(R.string.eq_voice, -5f, -3f, 0f, 3f, 5f, 5f, 3f, 1f, 0f, -2f),
    ROCK(R.string.eq_rock, 6f, 4f, -2f, -4f, -1f, 2f, 5f, 6f, 6f, 6f),
    POP(R.string.eq_pop, -1f, 3f, 5f, 5f, 3f, 0f, -1f, -1f, 0f, 0f),
    CLASSICAL(R.string.eq_classical, 0f, 0f, 0f, 0f, 0f, 0f, -3f, -4f, -4f, -5f),
    ELECTRONIC(R.string.eq_electronic, 6f, 5f, 1f, 0f, -2f, 2f, 1f, 4f, 6f, 6f),
    NIGHT(R.string.eq_night, -6f, -4f, 0f, 3f, 4f, 3f, 1f, 0f, -2f, -4f);

    val bands: List<Float> = values.toList()

    /** The overall level is lowered when a band is boosted, so the sound does not clip. */
    val preamp: Float = -(bands.max().coerceAtLeast(0f) / 2)

    companion object {
        fun of(settings: EqualizerSettings): EqualizerPreset? = entries.firstOrNull { it.bands == settings.bands }
    }
}

fun MediaPlayer.applyEqualizer(settings: EqualizerSettings) {
    runCatching {
        if (!settings.enabled) {
            setEqualizer(null)
            return
        }
        val eq = MediaPlayer.Equalizer.create()
        eq.preAmp = settings.preamp
        settings.bands.forEachIndexed { i, v -> eq.setAmp(i, v) }
        setEqualizer(eq)
    }
}
