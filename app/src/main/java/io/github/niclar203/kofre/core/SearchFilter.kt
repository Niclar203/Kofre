package io.github.niclar203.kofre.core

import androidx.annotation.StringRes
import io.github.niclar203.kofre.R
import java.io.File
import java.util.Calendar

enum class SizeFilter(@param:StringRes val label: Int, val from: Long, val to: Long = Long.MAX_VALUE) {
    UNDER_1(R.string.size_under_1, 1, MB), OVER_10(R.string.size_over_10, 10 * MB), OVER_100(R.string.size_over_100, 100 * MB),
    OVER_500(R.string.size_over_500, 500 * MB), OVER_1000(R.string.size_over_1000, 1024 * MB),
}

enum class DateFilter(@param:StringRes val label: Int) {
    TODAY(R.string.today), WEEK(R.string.date_week), MONTH(R.string.date_month), YEAR(R.string.date_year), OLDER(R.string.date_older);

    /** From and to when, for the moment [now]. "This year" starts in January; the rest count days backwards. */
    fun range(now: Long): LongRange {
        val midnight = Calendar.getInstance().apply {
            timeInMillis = now
            listOf(Calendar.HOUR_OF_DAY, Calendar.MINUTE, Calendar.SECOND, Calendar.MILLISECOND).forEach { set(it, 0) }
        }
        fun back(field: Int, amount: Int) = (midnight.clone() as Calendar).apply { add(field, -amount) }.timeInMillis
        return when (this) {
            TODAY -> midnight.timeInMillis..Long.MAX_VALUE
            WEEK -> back(Calendar.DAY_OF_YEAR, 7)..Long.MAX_VALUE
            MONTH -> back(Calendar.MONTH, 1)..Long.MAX_VALUE
            YEAR -> (midnight.clone() as Calendar).apply { set(Calendar.DAY_OF_YEAR, 1) }.timeInMillis..Long.MAX_VALUE
            OLDER -> 1..back(Calendar.YEAR, 1)
        }
    }
}

private const val MB = 1024L * 1024

/** Filters for the global search. They work without typing anything too: "videos over 500 MB from this year". */
data class SearchFilter(val type: FileGroup? = null, val size: SizeFilter? = null, val date: DateFilter? = null) {
    val isEmpty: Boolean get() = type == null && size == null && date == null

    /** The type is judged by the name, without opening the file. */
    private fun fits(group: FileGroup, bytes: Long, time: Long, range: LongRange?): Boolean =
        (type == null || type == group) && (size == null || (group != FileGroup.FOLDER && bytes >= size.from && bytes < size.to)) && (range == null || time in range)

    /** Ready to run over thousands of files: dates are computed only once. */
    inner class Ready(now: Long) {
        private val range = date?.range(now)
        fun matches(f: MediaFile): Boolean = fits(
            when (f.kind) { MediaKind.VIDEO -> FileGroup.VIDEO; MediaKind.AUDIO -> FileGroup.AUDIO; MediaKind.IMAGE -> FileGroup.IMAGE; MediaKind.OTHER -> FileGroup.OTHER },
            f.size, f.arrived, range,
        )

        fun matches(f: File): Boolean {
            val directory = f.isDirectory
            val group = FileGroup.of(FileEntry(f, directory, 0, 0, null))
            if (type != null && type != group) return false
            return fits(group, if (size == null || directory) 0 else f.length(), if (range == null) 0 else f.lastModified(), range)
        }
    }

    /** Without text there is no "best match": largest first when searching by size, otherwise newest first. */
    fun <T> sort(items: List<T>, size: (T) -> Long, time: (T) -> Long): List<T> =
        if (this.size != null && this.size != SizeFilter.UNDER_1) items.sortedByDescending(size) else items.sortedByDescending(time)

    companion object {
        /** Types offered, in this order. */
        val types = listOf(FileGroup.VIDEO, FileGroup.IMAGE, FileGroup.AUDIO, FileGroup.DOCUMENT, FileGroup.ARCHIVE, FileGroup.APP, FileGroup.FOLDER)
    }
}
