package io.github.niclar203.kofre.core

import androidx.annotation.StringRes
import io.github.niclar203.kofre.R
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/** Encodings found in old subtitles. Empty [charset]: it is worked out. */
enum class SubtitleEncoding(@param:StringRes val label: Int, val charset: String) {
    AUTO(R.string.enc_auto, ""), WESTERN(R.string.enc_western, "windows-1252"), CENTRAL(R.string.enc_central, "windows-1250"),
    CYRILLIC(R.string.enc_cyrillic, "windows-1251"), GREEK(R.string.enc_greek, "windows-1253"), TURKISH(R.string.enc_turkish, "windows-1254"),
    HEBREW(R.string.enc_hebrew, "windows-1255"), ARABIC(R.string.enc_arabic, "windows-1256"), JAPANESE(R.string.enc_japanese, "Shift_JIS"),
    CHINESE(R.string.enc_chinese, "GB18030"), TAIWANESE(R.string.enc_taiwanese, "Big5"), KOREAN(R.string.enc_korean, "EUC-KR"),
}

/** Converts the subtitles to UTF-8, the only thing that does not depend on guessing. */
object Subtitles {
    private val extensions = setOf("srt", "ass", "ssa", "vtt", "sub", "smi", "txt")
    private const val MAX_SIZE = 20L * 1024 * 1024

    /** Subtitles next to the video and with its same name: "Film.srt", "Film.es.srt". Closest match first. */
    fun beside(video: File): File? {
        val base = video.name.substringBeforeLast('.')
        return video.parentFile?.listFiles().orEmpty()
            .filter { it.isFile && MediaTypes.extension(it.name) in extensions && (it.name.startsWith("$base.", ignoreCase = true)) }
            .minByOrNull { it.name.length }
    }

    /** Null if it is not text, like DVD .sub files, which are images. */
    fun toUtf8(file: File, encoding: SubtitleEncoding): String? = if (file.length() > MAX_SIZE) null else decode(file.readBytes(), encoding)

    internal fun decode(bytes: ByteArray, encoding: SubtitleEncoding): String? {
        fun starts(vararg mark: Int) = bytes.size >= mark.size && mark.indices.all { bytes[it] == mark[it].toByte() }
        when {
            starts(0xEF, 0xBB, 0xBF) -> return undoDouble(String(bytes, 3, bytes.size - 3, Charsets.UTF_8))
            starts(0xFF, 0xFE) -> return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
            starts(0xFE, 0xFF) -> return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
            bytes.take(4096).any { it.toInt() == 0 } -> return null
        }
        if (encoding != SubtitleEncoding.AUTO) return String(bytes, charsetOf(encoding))
        return strict(bytes)?.let(::undoDouble) ?: String(bytes, charsetOf(SubtitleEncoding.WESTERN))
    }

    private fun charsetOf(encoding: SubtitleEncoding): Charset = runCatching { Charset.forName(encoding.charset) }.getOrDefault(Charsets.ISO_8859_1)

    private fun strict(bytes: ByteArray): String? = try {
        Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString()
    } catch (_: CharacterCodingException) {
        null
    }

    /**
     * "canciÃ³n" is UTF-8 that someone read as Windows and saved again. It is undone line by line, and only if the whole line
     * becomes valid UTF-8 again: in text that is fine, that never happens by chance.
     */
    private fun undoDouble(text: String): String {
        if (text.none { it in "ÃÂâÐÑØ" }) return text
        return text.split('\n').joinToString("\n") { line -> if (line.all { it.code < 0x80 }) line else windowsBytes(line)?.let(::strict) ?: line }
    }

    private fun windowsBytes(line: String): ByteArray? {
        val encoder = charsetOf(SubtitleEncoding.WESTERN).newEncoder()
        val out = java.io.ByteArrayOutputStream(line.length)
        for (c in line) when {
            c.code < 0x80 || c.code in 0x80..0x9F -> out.write(c.code)
            encoder.canEncode(c) -> out.write(encoder.encode(java.nio.CharBuffer.wrap(charArrayOf(c))).get().toInt())
            else -> return null
        }
        return out.toByteArray()
    }
}
