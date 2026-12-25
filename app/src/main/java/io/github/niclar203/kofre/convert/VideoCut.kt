package io.github.niclar203.kofre.convert

import java.util.Locale

/** FFmpeg arguments to trim and join videos, without re-encoding whenever possible. */
object VideoCut {
    private fun seconds(ms: Long) = String.format(Locale.ROOT, "%.3f", ms / 1000.0)

    private fun container(name: String) = if (name == "mp4") listOf("-movflags", "+faststart", "-f", "mp4") else listOf("-f", "matroska")

    /** Copies the section as is. Starts at the full frame before [startMs]: a second or so may be left over at the start. */
    fun copy(input: String, output: String, container: String, startMs: Long, endMs: Long): List<String> = buildList {
        addAll(listOf("-y", "-hide_banner", "-ss", seconds(startMs), "-i", input, "-t", seconds(endMs - startMs), "-map", "0:v?", "-map", "0:a?"))
        if (container == "mkv") addAll(listOf("-map", "0:s?"))
        addAll(listOf("-c", "copy", "-avoid_negative_ts", "make_zero", "-map_metadata", "0"))
        addAll(container(container))
        add(output)
    }

    /** Cuts exactly where asked, at the cost of re-encoding. */
    fun exact(input: String, output: String, startMs: Long, endMs: Long, source: SourceInfo, encoder: String): List<String> = buildList {
        addAll(listOf("-y", "-hide_banner", "-ss", seconds(startMs), "-i", input, "-t", seconds(endMs - startMs), "-map", "0:v:0", "-map", "0:a:0?", "-sn", "-dn"))
        addAll(listOf("-vf", "scale=trunc(iw/2)*2:trunc(ih/2)*2,format=yuv420p"))
        addAll(encoding(source.totalKbps, encoder, source.tracks.isNotEmpty()))
        addAll(listOf("-map_metadata", "0"))
        addAll(container("mp4"))
        add(output)
    }

    private fun encoding(kbps: Int, encoder: String, audio: Boolean): List<String> {
        val wanted = (if (kbps in 300..16_000) kbps else 5000) * if (encoder == "mpeg4") 3 / 2.0 else 1.0
        return listOf("-c:v", encoder, "-b:v", "${wanted.toInt()}k", "-g", "90") + if (audio) listOf("-c:a", "aac", "-b:a", "192k", "-ac", "2") else emptyList()
    }

    /** They can be joined untouched only if the same encoder made them with the same settings. */
    fun canCopy(sources: List<SourceInfo>): Boolean = sources.first().signature.isNotEmpty() && sources.all { it.signature == sources.first().signature }

    /** List for FFmpeg's "concat" reader, quoted the way it expects. */
    fun list(paths: List<String>): String = paths.joinToString("") { "file '${it.replace("'", "'\\''")}'\n" }

    fun joinCopy(list: String, output: String, container: String): List<String> = buildList {
        addAll(listOf("-y", "-hide_banner", "-f", "concat", "-safe", "0", "-i", list, "-map", "0:v?", "-map", "0:a?", "-c", "copy"))
        addAll(container(container))
        add(output)
    }

    /** Scales them all to the size of the first one, with black bars if the shape differs, and silence for those without sound. */
    fun joinEncode(inputs: List<Pair<String, SourceInfo>>, output: String, encoder: String): List<String> = buildList {
        val first = inputs.first().second
        val w = (first.width / 2 * 2).coerceAtLeast(2)
        val h = (first.height / 2 * 2).coerceAtLeast(2)
        addAll(listOf("-y", "-hide_banner"))
        inputs.forEach { (path, _) -> addAll(listOf("-i", path)) }
        val audio = inputs.any { it.second.tracks.isNotEmpty() }
        val parts = inputs.mapIndexed { i, (_, source) ->
            val video = "[$i:v:0]scale=$w:$h:force_original_aspect_ratio=decrease,pad=$w:$h:(ow-iw)/2:(oh-ih)/2,setsar=1,fps=30,format=yuv420p[v$i]"
            val sound = when {
                !audio -> ""
                source.tracks.isNotEmpty() -> ";[$i:a:0]aresample=48000:async=1000,aformat=sample_fmts=fltp:channel_layouts=stereo[a$i]"
                else -> ";anullsrc=r=48000:cl=stereo,atrim=duration=${seconds(source.durationMs)},aformat=sample_fmts=fltp[a$i]"
            }
            video + sound
        }
        val order = inputs.indices.joinToString("") { if (audio) "[v$it][a$it]" else "[v$it]" }
        add("-filter_complex")
        add(parts.joinToString(";") + ";${order}concat=n=${inputs.size}:v=1:a=${if (audio) 1 else 0}[v]" + if (audio) "[a]" else "")
        addAll(listOf("-map", "[v]"))
        if (audio) addAll(listOf("-map", "[a]"))
        addAll(encoding(inputs.maxOf { it.second.totalKbps }, encoder, audio))
        addAll(container("mp4"))
        add(output)
    }
}
