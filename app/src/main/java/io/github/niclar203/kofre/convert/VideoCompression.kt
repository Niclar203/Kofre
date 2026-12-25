package io.github.niclar203.kofre.convert

import androidx.annotation.StringRes
import io.github.niclar203.kofre.R

/** [side] is the short side: a vertical 1080×1920 video is also "1080p". */
enum class CompressPreset(@param:StringRes val label: Int, @param:StringRes val detail: Int, val side: Int, val videoKbps: Int, val audioKbps: Int) {
    HIGH(R.string.cmp_high, R.string.cmp_high_detail, 1080, 4500, 160),
    MEDIUM(R.string.cmp_medium, R.string.cmp_medium_detail, 720, 2200, 128),
    SMALL(R.string.cmp_small, R.string.cmp_small_detail, 480, 1000, 96),
}

/** FFmpeg arguments to reduce a video's size. */
object VideoCompression {
    /** Encoders in order: the phone's own (fast) and a software one that is always there. */
    val encoders = listOf("h264_mediacodec", "mpeg4")

    /** Never uses more quality than the original already has: it would bloat the file without improving it. */
    fun videoKbps(preset: CompressPreset, source: SourceInfo): Int {
        val original = source.totalKbps
        if (original <= 0) return preset.videoKbps
        return minOf(preset.videoKbps, (original * 7 / 10).coerceAtLeast(150))
    }

    fun estimatedBytes(preset: CompressPreset, source: SourceInfo): Long =
        (videoKbps(preset, source) + if (source.tracks.isEmpty()) 0 else preset.audioKbps) * source.durationMs / 8

    fun outputSuffix(preset: CompressPreset) = "_${preset.side}p"

    fun arguments(input: String, output: String, preset: CompressPreset, source: SourceInfo, encoder: String): List<String> = buildList {
        val s = preset.side
        // The short side is capped and the other one is computed; both even, as H.264 requires. Never upscales.
        val scale = "scale='if(gte(iw,ih),-2,trunc(min($s,iw)/2)*2)':'if(gte(iw,ih),trunc(min($s,ih)/2)*2,-2)',format=yuv420p"
        // The software encoder needs more data to look just as good.
        val kbps = videoKbps(preset, source) * if (encoder == "mpeg4") 3 / 2.0 else 1.0
        addAll(listOf("-y", "-hide_banner", "-i", input, "-map", "0:v:0", "-map", "0:a:0?", "-sn", "-dn"))
        addAll(listOf("-vf", scale, "-c:v", encoder, "-b:v", "${kbps.toInt()}k", "-g", "90"))
        if (source.tracks.isNotEmpty()) addAll(listOf("-c:a", "aac", "-b:a", "${preset.audioKbps}k", "-ac", "2"))
        addAll(listOf("-map_metadata", "0", "-movflags", "+faststart", "-f", "mp4", output))
    }
}
