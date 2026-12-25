package io.github.niclar203.kofre.core

import android.system.Os
import java.io.File
import java.util.Locale

/**
 * Finds the videos and songs that are on disk but not in Android's index: some apps save a download without telling Android,
 * and then no app that relies on the index can see it. It only adds to what the index gives, and never replaces it.
 *
 * Blocking, and to be used from one thread at a time.
 */
class MediaFinder(private val roots: () -> List<File>) {
    /** [silent]: it is inside a folder marked with `.nomedia`. */
    private class Folder(val file: File, val silent: Boolean)

    private val found = LinkedHashMap<String, MediaFile>()

    /** Each folder's date when it was last looked at: if it has not changed, nothing has been added to it. */
    private val dates = HashMap<String, Long>()
    private val pending = ArrayDeque<Folder>()
    private var index: List<MediaFile>? = null
    private var known = emptySet<String>()
    private var usual = emptyList<File>()

    /** The full search was interrupted, and the next one carries on from there. */
    val unfinished: Boolean get() = pending.isNotEmpty()

    /** What has been found so far and is still missing from the index. */
    val results: List<MediaFile> get() = found.values.toList()

    /** What Android already knows. It costs nothing if it is the same list as last time. */
    fun setIndex(items: List<MediaFile>) {
        if (items === index) return
        index = items
        val media = items.filter { it.kind == MediaKind.VIDEO || it.kind == MediaKind.AUDIO }
        known = media.mapTo(HashSet()) { key(it.path) }
        found.keys.removeAll(known)
        usual = media.sortedByDescending { it.modified }.map { it.folder }.distinct().filter { "/." !in it }.take(MAX_USUAL).map(::File)
    }

    /** Looks only where there usually are videos or music. Unless [force], it skips the folders that have not changed. */
    fun quick(force: Boolean, isActive: () -> Boolean = { true }) {
        found.values.removeAll { File(it.path).length() <= 0 }
        val roots = roots()
        val places = roots.flatMap { root -> COMMON.map { File(root, it) } } + usual + found.values.map { File(it.folder) }
        for (folder in places.distinctBy { key(it.path) }) {
            if (!isActive()) return
            val date = folder.lastModified()
            if (date == 0L || (!force && dates[folder.path] == date)) continue
            val above = generateSequence(folder.parentFile) { it.parentFile }.takeWhile { it !in roots }
            look(Folder(folder, above.any { File(it, NO_MEDIA).exists() }), date, inside = null)
        }
    }

    /**
     * Goes through the whole storage. Calls [onFound] at most once per [everyMs], so the screen does not have to be redone for
     * each file. Returns false if it was interrupted.
     */
    fun full(everyMs: Long = 1_000, onFound: () -> Unit = {}, isActive: () -> Boolean = { true }): Boolean {
        val roots = roots()
        if (pending.isEmpty()) pending.addAll(roots.map { Folder(it, silent = false) })
        // Other apps' own data is not the user's media, and Android does not let it be read anyway.
        val private = roots.flatMap { listOf(File(it, "Android/data"), File(it, "Android/obb")) }.toSet()
        var told = found.size
        var last = System.nanoTime()
        while (pending.isNotEmpty()) {
            if (!isActive()) return false
            val folder = pending.removeLast()
            if (folder.file in private) continue
            look(folder, folder.file.lastModified(), pending)
            if (found.size != told && System.nanoTime() - last >= everyMs * 1_000_000) {
                onFound()
                told = found.size
                last = System.nanoTime()
            }
        }
        return true
    }

    private fun look(folder: Folder, date: Long, inside: ArrayDeque<Folder>?) {
        val files = folder.file.children() ?: return
        val silent = folder.silent || files.any { it.name == NO_MEDIA }
        var complete = true
        for (file in files) {
            if (file.name.startsWith(".")) continue
            val kind = MediaTypes.kindOf(file.name)
            // Asking the disk about each file is what takes longest, and photos are usually the most numerous.
            if (kind == MediaKind.IMAGE) continue
            val key = key(file.path)
            if (key in known) continue
            if (kind == MediaKind.OTHER) {
                if (inside != null && file.isDirectory) inside.add(Folder(file, silent))
                continue
            }
            if (file.isDirectory) {
                inside?.add(Folder(file, silent))
                continue
            }
            // Hidden folders are full of voice notes and game sounds, which are not music.
            if (kind == MediaKind.AUDIO && (silent || MediaLibrary.isSystemTone(file.path))) continue
            val size = file.length()
            if (size > 0) found[key] = file.lastModified().let { MediaFile(file.path, kind, size, it, arrived = arrivalOf(file, it)) } else complete = false
        }
        // A file that is still empty will grow without changing the folder's date.
        if (complete) dates[folder.file.path] = date else dates.remove(folder.file.path)
    }

    companion object {
        private const val NO_MEDIA = ".nomedia"
        private const val MAX_USUAL = 100
        private val COMMON = listOf("Download", "Movies", "Music", "DCIM", "VidMate/download")

        /** Android has not noted when it arrived, but the disk knows when it was written, even if its date is an old one. */
        private fun arrivalOf(file: File, modified: Long): Long =
            runCatching { Os.stat(file.path).st_ctime * 1000 }.getOrDefault(0).takeIf { it > 0 } ?: modified

        /** Shared storage ignores case, so the index may write a folder differently from the disk. */
        private fun key(path: String) = path.lowercase(Locale.ROOT)

        /** Adds [extra] to what the index gives, which wins because it also knows the duration, the artist… */
        fun merge(indexed: List<MediaFile>, extra: List<MediaFile>): List<MediaFile> {
            if (extra.isEmpty()) return indexed
            val listed = indexed.mapTo(HashSet()) { key(it.path) }
            val missing = extra.filter { key(it.path) !in listed }
            return if (missing.isEmpty()) indexed else (indexed + missing).sortedByDescending { it.arrived }
        }
    }
}
