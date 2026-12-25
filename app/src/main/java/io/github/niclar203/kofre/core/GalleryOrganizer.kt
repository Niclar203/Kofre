package io.github.niclar203.kofre.core

import java.text.Collator
import java.util.Calendar
import java.util.Locale

/** Header of a gallery group. The text is decided on screen, by language. */
sealed interface GroupKey {
    data object All : GroupKey
    data object Today : GroupKey
    data object Yesterday : GroupKey
    data object NoDate : GroupKey
    data class Day(val year: Int, val dayOfYear: Int, val time: Long) : GroupKey {
        override fun equals(other: Any?) = other is Day && other.year == year && other.dayOfYear == dayOfYear
        override fun hashCode() = year * 400 + dayOfYear
    }
    data class Month(val year: Int, val month: Int) : GroupKey
    data class Year(val year: Int) : GroupKey
    data class Folder(val path: String) : GroupKey
    data class Type(val extension: String) : GroupKey
}

data class GallerySection(val key: GroupKey, val items: List<MediaFile>)

/** The date shown and grouped by: the original one only when sorting by it. */
fun MediaFile.dateFor(sort: GallerySort): Long = if (sort == GallerySort.ORIGINAL) date else arrived

/** Sorts and groups. It is plain code, without Android, so the odd cases can be tested. */
object GalleryOrganizer {
    // Cameras with no clock set save 1970 dates: they do not deserve a group of their own for that year.
    private const val EARLIEST = 31_536_000_000L * 2

    fun organize(items: List<MediaFile>, view: GalleryView, now: Long = System.currentTimeMillis()): List<GallerySection> {
        if (items.isEmpty()) return emptyList()
        val sorted = sort(items, view.sort, view.descending)
        if (view.group == GalleryGroup.NONE) return listOf(GallerySection(GroupKey.All, sorted))

        val dateOf: (MediaFile) -> Long = { it.dateFor(view.sort) }
        val calendar = Calendar.getInstance()
        val today = dayNumber(calendar, now)
        calendar.timeInMillis = now
        calendar.add(Calendar.DAY_OF_YEAR, -1)
        val yesterday = calendar[Calendar.YEAR] * 400 + calendar[Calendar.DAY_OF_YEAR]

        val groups = sorted.groupBy { item ->
            when (view.group) {
                GalleryGroup.FOLDER -> GroupKey.Folder(item.folder)
                GalleryGroup.TYPE -> GroupKey.Type(MediaTypes.extension(item.name).uppercase(Locale.ROOT))
                else -> {
                    val time = dateOf(item)
                    if (time < EARLIEST) GroupKey.NoDate else {
                        val number = dayNumber(calendar, time)
                        when (view.group) {
                            GalleryGroup.YEAR -> GroupKey.Year(calendar[Calendar.YEAR])
                            GalleryGroup.MONTH -> GroupKey.Month(calendar[Calendar.YEAR], calendar[Calendar.MONTH])
                            else -> when (number) {
                                today -> GroupKey.Today
                                yesterday -> GroupKey.Yesterday
                                else -> GroupKey.Day(calendar[Calendar.YEAR], calendar[Calendar.DAY_OF_YEAR], time)
                            }
                        }
                    }
                }
            }
        }
        // The chosen order rules inside each group; the groups follow their own logic.
        val byDate = view.sort == GallerySort.ARRIVED || view.sort == GallerySort.ORIGINAL
        val collator = collator()
        val sections = groups.map { (key, list) -> GallerySection(key, list) }
        return when (view.group) {
            GalleryGroup.FOLDER -> sections.sortedWith { a, b ->
                FileOps.naturalCompare(
                    (a.key as GroupKey.Folder).path.substringAfterLast('/'), (b.key as GroupKey.Folder).path.substringAfterLast('/'), collator,
                )
            }
            GalleryGroup.TYPE -> sections.sortedBy { (it.key as GroupKey.Type).extension }
            else -> {
                val newestFirst = !byDate || view.descending
                val ordered = sections.filter { it.key != GroupKey.NoDate }
                    .map { s -> s to s.items.maxOf(dateOf) }
                    .sortedBy { (_, time) -> if (newestFirst) -time else time }.map { it.first }
                ordered + sections.filter { it.key == GroupKey.NoDate }
            }
        }
    }

    private fun dayNumber(calendar: Calendar, time: Long): Int {
        calendar.timeInMillis = time
        return calendar[Calendar.YEAR] * 400 + calendar[Calendar.DAY_OF_YEAR]
    }

    private fun collator() = Collator.getInstance(Locale.getDefault()).apply { strength = Collator.PRIMARY }

    fun sort(items: List<MediaFile>, sort: GallerySort, descending: Boolean): List<MediaFile> {
        val collator = collator()
        val byName = Comparator<MediaFile> { a, b -> FileOps.naturalCompare(a.name, b.name, collator) }
        val base: Comparator<MediaFile> = when (sort) {
            GallerySort.ARRIVED -> compareBy<MediaFile> { it.arrived }.thenBy { it.path }
            GallerySort.ORIGINAL -> compareBy<MediaFile> { it.date }.thenBy { it.path }
            GallerySort.NAME -> byName.thenBy { it.path }
            GallerySort.SIZE -> compareBy<MediaFile> { it.size }.then(byName)
            GallerySort.DURATION -> compareBy<MediaFile> { it.durationMs }.then(byName)
            GallerySort.TYPE -> compareBy<MediaFile> { MediaTypes.extension(it.name) }.then(byName)
        }
        return items.sortedWith(if (descending) base.reversed() else base)
    }

    fun albums(items: List<MediaFile>, sort: AlbumSort): List<Album> {
        val collator = collator()
        val albums = items.groupBy { it.folder }.map { (folder, list) -> Album(folder, list.first().folderName, list.sortedByDescending { it.arrived }) }
            .sortedBy { it.folder } // With the same name or count, always in the same order.
        return when (sort) {
            AlbumSort.RECENT -> albums.sortedByDescending { it.cover.arrived }
            AlbumSort.NAME -> albums.sortedWith { a, b -> FileOps.naturalCompare(a.name, b.name, collator) }
            AlbumSort.COUNT -> albums.sortedByDescending { it.items.size }
            AlbumSort.SIZE -> albums.sortedByDescending { a -> a.items.sumOf { it.size } }
        }
    }

    /** A hidden folder also hides its subfolders. */
    fun isHidden(item: MediaFile, hidden: Set<String>): Boolean =
        hidden.isNotEmpty() && hidden.any { item.folder == it || item.folder.startsWith("$it/") }
}
