package io.github.niclar203.kofre.convert

import androidx.annotation.StringRes
import io.github.niclar203.kofre.R

enum class RepairMode(@param:StringRes val label: Int, @param:StringRes val detail: Int) {
    /** Copies the tracks as they are into a new file, with the index and timestamps rebuilt. */
    QUICK(R.string.repair_quick, R.string.repair_quick_text),

    /** Re-encodes skipping the damaged parts: slower, and loses some quality. */
    DEEP(R.string.repair_deep, R.string.repair_deep_text),
}

/** FFmpeg arguments to rescue a video that does not play on, cannot be seeked or was cut off. */
object VideoRepair {
    /** Damaged parts are skipped instead of stopping, and missing timestamps are computed. */
    private val tolerant = listOf("-y", "-hide_banner", "-err_detect", "ignore_err", "-fflags", "+genpts+discardcorrupt")

    /** MP4 only accepts some formats; MKV, almost all. The one it already had is tried first, if it was one of the two. */
    fun containers(extension: String): List<String> = when (extension) {
        "mp4", "m4v", "mov", "3gp", "3g2", "qt" -> listOf("mp4", "mkv")
        else -> listOf("mkv")
    }

    fun quick(input: String, output: String, container: String): List<String> = buildList {
        addAll(tolerant)
        addAll(listOf("-i", input, "-map", "0:v?", "-map", "0:a?"))
        if (container == "mkv") addAll(listOf("-map", "0:s?"))
        addAll(listOf("-c", "copy", "-avoid_negative_ts", "make_zero", "-max_muxing_queue_size", "4096", "-map_metadata", "0"))
        addAll(if (container == "mp4") listOf("-movflags", "+faststart", "-f", "mp4") else listOf("-f", "matroska"))
        add(output)
    }

    fun deep(input: String, output: String, source: SourceInfo, encoder: String): List<String> = buildList {
        addAll(tolerant)
        addAll(listOf("-i", input, "-map", "0:v:0", "-map", "0:a:0?", "-sn", "-dn"))
        // The same quality it had, no more; in a broken file the duration may be wrong and give absurd figures.
        val kbps = (if (source.totalKbps in 300..12_000) source.totalKbps else 4000) * if (encoder == "mpeg4") 3 / 2.0 else 1.0
        addAll(listOf("-vf", "scale=trunc(iw/2)*2:trunc(ih/2)*2,format=yuv420p", "-c:v", encoder, "-b:v", "${kbps.toInt()}k", "-g", "90"))
        // Fills gaps with silence, so the sound does not run ahead of the picture.
        if (source.tracks.isNotEmpty()) addAll(listOf("-af", "aresample=async=1000", "-c:a", "aac", "-b:a", "160k", "-ac", "2"))
        addAll(listOf("-max_muxing_queue_size", "4096", "-map_metadata", "0", "-movflags", "+faststart", "-f", "mp4", output))
    }
}
