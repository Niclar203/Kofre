package io.github.niclar203.kofre.convert

import androidx.annotation.StringRes
import io.github.niclar203.kofre.R

/** Converter output formats. Empty [bitrates] means the format does not use a bitrate. */
enum class AudioFormat(val label: String, @param:StringRes val detail: Int, val extension: String, val bitrates: List<Int>) {
    MP3("MP3", R.string.fmt_mp3, "mp3", listOf(128, 192, 256, 320)),
    M4A("M4A", R.string.fmt_m4a, "m4a", listOf(128, 192, 256, 320)),
    OPUS("Opus", R.string.fmt_opus, "opus", listOf(64, 96, 128, 192)),
    OGG("OGG", R.string.fmt_ogg, "ogg", listOf(96, 128, 192, 256)),
    FLAC("FLAC", R.string.fmt_flac, "flac", emptyList()),
    WAV("WAV", R.string.fmt_wav, "wav", emptyList()),
    ORIGINAL("Original", R.string.fmt_original, "", emptyList()),
}

data class AudioTrackInfo(
    val index: Int,
    val codec: String,
    val channels: Int,
    val sampleRate: Int,
    val language: String = "",
    val title: String = "",
) {
    /** "es · AAC · 5.1": what helps tell one track from another. */
    val detail: String
        get() = listOf(title, language, codec.uppercase(), when (channels) { 0 -> ""; 1 -> "mono"; 2 -> ""; 6 -> "5.1"; 8 -> "7.1"; else -> "$channels ch" })
            .filter { it.isNotBlank() }.joinToString(" · ")
}

data class SourceInfo(
    val durationMs: Long,
    val tracks: List<AudioTrackInfo>,
    val width: Int = 0,
    val height: Int = 0,
    val sizeBytes: Long = 0,
    val hasVideo: Boolean = width > 0,
    /** Everything that must match to join two videos without re-encoding them. */
    val signature: String = "",
) {
    /** Average bitrate of the whole file, in kbps. */
    val totalKbps: Int get() = if (durationMs > 0) (sizeBytes * 8 / durationMs).toInt() else 0
}

data class ConvertOptions(
    val format: AudioFormat = AudioFormat.MP3,
    val bitrate: Int = 192,
    val trackIndex: Int = 0,
    val startMs: Long? = null,
    val endMs: Long? = null,
    val title: String = "",
    val artist: String = "",
)

/** Builds the FFmpeg arguments. No Android dependencies, so it can be tested on a computer. */
object AudioExtraction {

    /** Container that accepts each codec without re-encoding. */
    fun originalExtension(codec: String): String = when (codec) {
        "aac", "alac" -> "m4a"
        "mp3" -> "mp3"
        "opus" -> "opus"
        "vorbis" -> "ogg"
        "flac" -> "flac"
        "ac3" -> "ac3"
        "eac3" -> "eac3"
        "wmav1", "wmav2", "wmapro" -> "wma"
        "pcm_s16le", "pcm_s24le", "pcm_s32le" -> "wav"
        "amr_nb" -> "amr"
        else -> "mka"
    }

    fun outputExtension(options: ConvertOptions, track: AudioTrackInfo): String =
        if (options.format == AudioFormat.ORIGINAL) originalExtension(track.codec) else options.format.extension

    fun outputDurationMs(options: ConvertOptions, sourceMs: Long): Long {
        val start = options.startMs ?: 0
        val end = options.endMs ?: sourceMs
        return (end - start).coerceAtLeast(0)
    }

    @StringRes
    fun validate(options: ConvertOptions, sourceMs: Long): Int? {
        val start = options.startMs ?: 0
        val end = options.endMs
        return when {
            sourceMs > 0 && start >= sourceMs -> R.string.err_trim_start
            end != null && end <= start -> R.string.err_trim_end
            else -> null
        }
    }

    fun arguments(input: String, output: String, options: ConvertOptions, track: AudioTrackInfo): List<String> = buildList {
        addAll(listOf("-y", "-hide_banner"))
        options.startMs?.takeIf { it > 0 }?.let { addAll(listOf("-ss", seconds(it))) }
        addAll(listOf("-i", input))
        options.endMs?.let { addAll(listOf("-t", seconds(it - (options.startMs ?: 0)))) }
        addAll(listOf("-map", "0:a:${options.trackIndex}", "-vn", "-sn", "-dn", "-map_metadata", "0", "-map_chapters", "-1"))

        // 5.1 sound is mixed down to stereo in compressed formats, which is what a phone uses.
        val channels = if (track.channels in 1..2) track.channels else 2
        val downmix = if (track.channels > 2) listOf("-ac", "2") else emptyList()
        when (options.format) {
            AudioFormat.MP3 -> addAll(listOf("-c:a", "libmp3lame", "-b:a", "${options.bitrate}k") + downmix + listOf("-id3v2_version", "3"))
            AudioFormat.M4A -> addAll(listOf("-c:a", "aac", "-b:a", "${options.bitrate}k") + downmix + listOf("-movflags", "+faststart"))
            // libopus rejects more than 256 kbps per channel.
            AudioFormat.OPUS -> addAll(listOf("-c:a", "libopus", "-b:a", "${minOf(options.bitrate, 256 * channels)}k") + downmix)
            AudioFormat.OGG -> addAll(listOf("-c:a", "libvorbis", "-q:a", vorbisQuality(options.bitrate)) + downmix)
            AudioFormat.FLAC -> addAll(listOf("-c:a", "flac"))
            AudioFormat.WAV -> addAll(listOf("-c:a", "pcm_s16le", "-rf64", "auto"))
            AudioFormat.ORIGINAL -> addAll(listOf("-c:a", "copy"))
        }
        if (options.title.isNotBlank()) addAll(listOf("-metadata", "title=${options.title.trim()}"))
        if (options.artist.isNotBlank()) addAll(listOf("-metadata", "artist=${options.artist.trim()}"))
        add(output)
    }

    private fun vorbisQuality(bitrate: Int) = when {
        bitrate <= 96 -> "2"
        bitrate <= 128 -> "4"
        bitrate <= 192 -> "6"
        else -> "8"
    }

    private fun seconds(ms: Long): String = "${ms / 1000}.${(ms % 1000).toString().padStart(3, '0')}"
}
