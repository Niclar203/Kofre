package io.github.niclar203.kofre.core

import java.text.DateFormat
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Format {
    /** 65_000 -> "1:05", 3_725_000 -> "1:02:05" */
    fun duration(ms: Long): String {
        val total = (ms.coerceAtLeast(0)) / 1000
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.ROOT, "%d:%02d", m, s)
    }

    /** Like [duration] but with tenths, for precise trimming: "1:05.3". */
    fun precise(ms: Long): String = duration(ms) + "." + (ms.coerceAtLeast(0) % 1000) / 100

    /** Accepts "90", "1:30", "1:02:05" and tenths "1:30.5" or "1:30,5". Returns null if it cannot be understood. */
    fun parseDuration(text: String): Long? {
        val parts = text.trim().replace(',', '.').split(":")
        if (parts.isEmpty() || parts.size > 3) return null
        val last = parts.last().trim().split('.')
        if (last.size > 2) return null
        val fraction = if (last.size == 1) 0L else {
            if (last[1].isEmpty() || last[1].length > 3 || !last[1].all { it in '0'..'9' }) return null
            last[1].padEnd(3, '0').toLong()
        }
        val numbers = (parts.dropLast(1) + last[0]).map { p ->
            p.trim().takeIf { it.isNotEmpty() && it.length <= 6 && it.all { c -> c in '0'..'9' } }?.toLong() ?: return null
        }
        if (numbers.drop(1).any { it >= 60 }) return null
        return numbers.fold(0L) { acc, n -> acc * 60 + n } * 1000 + fraction
    }

    fun size(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        var value = bytes / 1024.0
        val units = listOf("KB", "MB", "GB", "TB")
        var i = 0
        while (value >= 1024 && i < units.lastIndex) {
            value /= 1024
            i++
        }
        return String.format(Locale.getDefault(), if (value < 10) "%.1f %s" else "%.0f %s", value, units[i])
    }

    fun date(ms: Long): String =
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Locale.getDefault()).format(Date(ms))

    fun day(ms: Long): String = DateFormat.getDateInstance(DateFormat.LONG, Locale.getDefault()).format(Date(ms))

    fun month(ms: Long): String {
        val locale = Locale.getDefault()
        val pattern = if (locale.language == "en") "MMMM yyyy" else "LLLL 'de' yyyy"
        return SimpleDateFormat(pattern, locale).format(Date(ms)).replaceFirstChar { it.uppercase(locale) }
    }
}

/** Search ignoring accents and case: "cancion" finds "Canción", and the words may come in any order. */
object TextSearch {
    private val marks = Regex("\\p{Mn}+")

    fun normalize(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD).replace(marks, "").lowercase(Locale.ROOT)

    private val separators = Regex("[ _\\-]+")

    /** Ignoring accents, case and separators: "audiollamada" and "Audio_llamada" are the same. */
    fun fold(text: String): String = normalize(text).replace(separators, "")

    fun words(query: String): List<String> = normalize(query).split(' ', '_', '-').filter { it.isNotBlank() }

    fun matches(words: List<String>, vararg fields: String): Boolean {
        if (words.isEmpty()) return false
        val all = normalize(fields.joinToString(" "))
        return words.all { it in all }
    }
}
