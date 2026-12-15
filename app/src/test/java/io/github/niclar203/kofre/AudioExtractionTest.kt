package io.github.niclar203.kofre

import io.github.niclar203.kofre.convert.AudioExtraction
import io.github.niclar203.kofre.convert.AudioFormat
import io.github.niclar203.kofre.convert.AudioTrackInfo
import io.github.niclar203.kofre.convert.CompressPreset
import io.github.niclar203.kofre.convert.ConvertOptions
import io.github.niclar203.kofre.convert.SourceInfo
import io.github.niclar203.kofre.convert.VideoCompression
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AudioExtractionTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val stereo = AudioTrackInfo(0, "aac", 2, 44100)
    private val surround = AudioTrackInfo(0, "ac3", 6, 48000)
    private val mono = AudioTrackInfo(0, "aac", 1, 44100)

    private fun List<String>.after(flag: String) = this[indexOf(flag) + 1]

    @Test
    fun `trimming uses start and duration`() {
        val args = AudioExtraction.arguments("/in.mkv", "/out.mp3", ConvertOptions(startMs = 61_500, endMs = 90_000), stereo)
        assertEquals("61.500", args.after("-ss"))
        assertEquals("28.500", args.after("-t"))
        assertTrue("-ss must go before the input", args.indexOf("-ss") < args.indexOf("-i"))
        assertEquals("/out.mp3", args.last())
    }

    @Test
    fun `without trimming it adds no times`() {
        val args = AudioExtraction.arguments("/in.mkv", "/out.mp3", ConvertOptions(), stereo)
        assertFalse("-ss" in args)
        assertFalse("-t" in args)
        assertFalse("-ac" in args)
    }

    @Test
    fun `5_1 goes down to stereo and the exact copy does not re-encode`() {
        assertEquals("2", AudioExtraction.arguments("/i", "/o", ConvertOptions(AudioFormat.OPUS), surround).after("-ac"))
        val copy = AudioExtraction.arguments("/i", "/o", ConvertOptions(AudioFormat.ORIGINAL), surround)
        assertEquals("copy", copy.after("-c:a"))
        assertFalse("-ac" in copy)
        assertEquals("ac3", AudioExtraction.outputExtension(ConvertOptions(AudioFormat.ORIGINAL), surround))
    }

    @Test
    fun `rejects impossible trims`() {
        assertNotNull(AudioExtraction.validate(ConvertOptions(startMs = 70_000), 60_000))
        assertNotNull(AudioExtraction.validate(ConvertOptions(startMs = 20_000, endMs = 20_000), 60_000))
        assertNull(AudioExtraction.validate(ConvertOptions(startMs = 10_000, endMs = 20_000), 60_000))
    }

    @Test
    fun `title and artist arrive as they are`() {
        val args = AudioExtraction.arguments("/i", "/o", ConvertOptions(title = " Clase 1: \"Roma\" ", artist = ""), stereo)
        assertTrue("title=Clase 1: \"Roma\"" in args)
        assertFalse(args.any { it.startsWith("artist=") })
    }

    @Test
    fun `compressing never raises the original's quality`() {
        val small = SourceInfo(60_000, listOf(stereo), 1280, 720, sizeBytes = 60L * 800_000 / 8)
        assertEquals(800, small.totalKbps)
        assertEquals(560, VideoCompression.videoKbps(CompressPreset.HIGH, small))
        assertTrue(VideoCompression.estimatedBytes(CompressPreset.HIGH, small) < small.sizeBytes)
        // Without reliable data, the normal value is used instead of zero.
        assertEquals(CompressPreset.MEDIUM.videoKbps, VideoCompression.videoKbps(CompressPreset.MEDIUM, SourceInfo(0, emptyList())))
    }

    /** Landscape, portrait and odd sizes: the result must be even and must not grow. */
    @Test
    fun `really compresses with different shapes`() {
        val ffmpeg = System.getenv("FFMPEG")
        assumeTrue("Sin FFMPEG en el entorno", ffmpeg != null && File(ffmpeg).canExecute())
        fun run(args: List<String>): Pair<Int, String> {
            val p = ProcessBuilder(listOf(ffmpeg) + args).redirectErrorStream(true)
                .apply { environment()["LD_LIBRARY_PATH"] = File(ffmpeg!!).parent }.start()
            val out = p.inputStream.bufferedReader().readText()
            return p.waitFor() to out
        }
        val cases = listOf(Triple(1920, 1080, "1280x720"), Triple(1080, 1920, "720x1280"), Triple(853, 481, "852x480"), Triple(320, 240, "320x240"))
        for ((w, h, expected) in cases) {
            val still = File(temp.root, "cuadro.png").apply { writeBytes(png(w, h)) }
            val source = File(temp.root, "origen-$w.mkv")
            val (made, log) = run(listOf("-y", "-loop", "1", "-r", "5", "-i", still.path, "-t", "1", "-c:v", "libx264", "-pix_fmt", "yuv444p", source.path))
            assertEquals(log, 0, made)
            val out = File(temp.root, "salida-$w.mp4")
            val info = SourceInfo(1000, emptyList(), w, h, source.length())
            val (code, text) = run(VideoCompression.arguments(source.path, out.path, CompressPreset.MEDIUM, info, "libx264"))
            assertEquals(text, 0, code)
            val probe = run(listOf("-i", out.path)).second
            println("$w×$h -> " + Regex("(\\d{3,4}x\\d{3,4})").find(probe.substringAfter("Video:"))?.value)
            assertTrue("$w×$h: $probe", expected in probe)
        }
    }

    /**
     * Real conversion with a desktop FFmpeg. Skipped unless one is given:
     * FFMPEG=/path/to/ffmpeg ./gradlew testDebugUnitTest
     */
    @Test
    fun `really converts to every format`() {
        val ffmpeg = System.getenv("FFMPEG")
        assumeTrue("Sin FFMPEG en el entorno", ffmpeg != null && File(ffmpeg).canExecute())
        fun run(args: List<String>): Pair<Int, String> {
            val p = ProcessBuilder(listOf(ffmpeg) + args).redirectErrorStream(true)
                .apply { environment()["LD_LIBRARY_PATH"] = File(ffmpeg!!).parent }.start()
            val out = p.inputStream.bufferedReader().readText()
            return p.waitFor() to out
        }

        val wav = File(temp.root, "tono.wav").apply { writeBytes(tone(seconds = 4)) }
        val video = File(temp.root, "video con espacios y ñ.mp4")
        val (made, log) = run(listOf("-y", "-i", wav.path, "-c:a", "aac", video.path))
        assertEquals(log, 0, made)

        val encoders = run(listOf("-hide_banner", "-encoders")).second
        val problems = mutableListOf<String>()
        for (format in AudioFormat.entries) for (bitrate in format.bitrates.ifEmpty { listOf(192) }) {
            val codec = AudioExtraction.arguments("i", "o", ConvertOptions(format, bitrate), mono).after("-c:a")
            if (codec != "copy" && !Regex("\\s$codec\\s").containsMatchIn(encoders)) {
                println("$format: OMITIDO, este FFmpeg no trae $codec")
                continue
            }
            val options = ConvertOptions(format, bitrate, startMs = 1_000, endMs = 3_000)
            val out = File(temp.root, "salida-$format-$bitrate.${AudioExtraction.outputExtension(options, mono)}")
            val args = AudioExtraction.arguments(video.path, out.path, options, mono).toMutableList()
            // Some stripped-down FFmpeg builds lack the "ipod" container used for .m4a; mp4 is equivalent.
            if (out.extension == "m4a") args.addAll(args.lastIndex, listOf("-f", "mp4"))
            val (code, text) = run(args)
            if (code != 0 || out.length() < 500) {
                problems += "$format $bitrate: código $code\n${text.takeLast(600)}"
                continue
            }
            val duration = Regex("Duration: 00:00:0(\\d\\.\\d+)").find(run(listOf("-i", out.path)).second)?.groupValues?.get(1)?.toDouble()
            println("$format $bitrate kbps -> ${out.length()} bytes, $duration s")
            if (duration == null || duration !in 1.8..2.3) problems += "$format $bitrate: duración $duration"
        }
        assertTrue(problems.joinToString("\n\n"), problems.isEmpty())
    }

    /** Grey PNG with noise, written by hand: no image library is needed. */
    private fun png(w: Int, h: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        fun chunk(type: String, data: ByteArray) {
            val body = type.toByteArray() + data
            val crc = java.util.zip.CRC32().apply { update(body) }.value.toInt()
            out.write(java.nio.ByteBuffer.allocate(8 + body.size).putInt(data.size).put(body).putInt(crc).array())
        }
        out.write(byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 13, 10, 26, 10))
        chunk("IHDR", java.nio.ByteBuffer.allocate(13).putInt(w).putInt(h).put(byteArrayOf(8, 0, 0, 0, 0)).array())
        val pixels = ByteArray((w + 1) * h) { if (it % (w + 1) == 0) 0 else (it * 31 / 7).toByte() }
        val packed = java.io.ByteArrayOutputStream().also { o -> java.util.zip.DeflaterOutputStream(o).use { it.write(pixels) } }.toByteArray()
        chunk("IDAT", packed)
        chunk("IEND", ByteArray(0))
        return out.toByteArray()
    }

    /** 440 Hz mono PCM WAV. */
    private fun tone(seconds: Int): ByteArray {
        val rate = 44100
        val data = java.nio.ByteBuffer.allocate(44 + rate * seconds * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        data.put("RIFF".toByteArray()).putInt(36 + rate * seconds * 2).put("WAVEfmt ".toByteArray()).putInt(16)
        data.putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
        data.put("data".toByteArray()).putInt(rate * seconds * 2)
        repeat(rate * seconds) { data.putShort((Math.sin(2 * Math.PI * 440 * it / rate) * 12000).toInt().toShort()) }
        return data.array()
    }
}
