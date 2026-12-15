package io.github.niclar203.kofre.player

/**
 * What was chosen in a video that switches to background audio: the audio track (in an MKV with "Latino" and "English", the
 * one being heard) and the audio delay. Audio mode respects the track, and both are restored when going back to the video.
 * It only lives in memory: it is for going there and back right away, not for remembering it days later.
 */
object VideoHandoff {
    /** [audioTrack]: VLC track id, or null if the video only has one. */
    data class Choice(val audioTrack: Int?, val audioDelayMs: Long)

    private val choices = mutableMapOf<String, Choice>()

    @Synchronized
    fun put(source: String, choice: Choice) {
        choices[source] = choice
    }

    /** Without removing it: audio mode opens the file again when it repeats or seeks. */
    @Synchronized
    fun peek(source: String): Choice? = choices[source]

    /** When going back to the video: used once and forgotten. */
    @Synchronized
    fun take(source: String): Choice? = choices.remove(source)
}
