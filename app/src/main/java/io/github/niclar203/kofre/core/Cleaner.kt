package io.github.niclar203.kofre.core

import io.github.niclar203.kofre.convert.AudioTrackInfo
import io.github.niclar203.kofre.convert.CompressPreset
import io.github.niclar203.kofre.convert.SourceInfo
import io.github.niclar203.kofre.convert.VideoCompression
import java.io.File

/** Video that takes much more space than it needs. [saving]: roughly what would be saved by converting it to 1080p. */
data class HeavyVideo(val entry: FileEntry, val saving: Long)

/** What was found to clean up. Duplicates are separate because they take much longer to find. */
data class CleanReport(
    val apps: List<FileEntry> = emptyList(),
    val screenshots: List<FileEntry> = emptyList(),
    val unfinished: List<FileEntry> = emptyList(),
    val emptyFolders: List<FileEntry> = emptyList(),
    val videos: List<HeavyVideo> = emptyList(),
) {
    /** Not counting videos: those are not deleted, they are reduced. */
    val bytes: Long get() = (apps + screenshots + unfinished).sumOf { it.size }

    fun without(paths: Set<String>): CleanReport {
        fun List<FileEntry>.left() = filter { it.path !in paths }
        return CleanReport(apps.left(), screenshots.left(), unfinished.left(), emptyFolders.left(), videos.filter { it.entry.path !in paths })
    }
}

/** Looks for things that are almost always unneeded. It only looks: the user decides and deletes. Blocking and cancellable. */
object Cleaner {
    private const val DAY = 86_400_000L
    const val SCREENSHOT_DAYS = 90
    private const val UNFINISHED_DAYS = 7

    private val apps = setOf("apk", "apks", "xapk", "apkm")
    private val partial = setOf("crdownload", "part", "partial", "download", "opdownload")
    private val screenshotFolders = setOf("screenshots", "screenshot", "capturas de pantalla", "capturas", "capturas de tela")
    private val screenshotNames = listOf("screenshot", "captura de pantalla", "captura de tela")

    /** Folders that Android and other apps expect to find, even if empty. */
    private val standard = setOf(
        "dcim", "pictures", "movies", "music", "download", "downloads", "documents", "android", "alarms", "notifications", "ringtones", "podcasts", "audiobooks", "recordings",
    )

    fun scan(roots: List<File>, videos: List<MediaFile> = emptyList(), now: Long = System.currentTimeMillis(), isCancelled: () -> Boolean = { false }): CleanReport {
        val foundApps = ArrayList<FileEntry>()
        val screenshots = ArrayList<FileEntry>()
        val unfinished = ArrayList<FileEntry>()
        val empty = ArrayList<FileEntry>()

        fun look(file: File) {
            val name = file.name.lowercase()
            val ext = MediaTypes.extension(name)
            val age = now - file.lastModified()
            when {
                // Ours start with a dot; if they have been there for a day, the operation is no longer running.
                name.startsWith(".") -> if (name.endsWith(".parcial") && age > DAY) unfinished += FileOps.entryOf(file)
                ext in partial -> if (age > UNFINISHED_DAYS * DAY) unfinished += FileOps.entryOf(file)
                ext in apps -> foundApps += FileOps.entryOf(file)
                MediaTypes.kindOf(name) == MediaKind.IMAGE && age > SCREENSHOT_DAYS * DAY &&
                    (file.parentFile?.name?.lowercase() in screenshotFolders || screenshotNames.any { name.startsWith(it) }) -> screenshots += FileOps.entryOf(file)
            }
        }

        /** Returns whether [dir] has no file at all, not even deeper inside. Only the topmost empty folder is noted. */
        fun visit(dir: File, depth: Int): Boolean {
            if (isCancelled()) throw CancelledError()
            // If Android does not let it be read, there is no way to know whether it is empty: it is left alone.
            val children = dir.children() ?: return false
            var clean = true
            val hollow = ArrayList<File>()
            children.forEach { child ->
                if (child.isDirectory) {
                    // Hidden things (caches, our trash) and the Android folder belong to each app.
                    val skip = child.name.startsWith(".") || (depth == 0 && child.name.equals("Android", ignoreCase = true))
                    if (!skip && visit(child, depth + 1)) hollow += child else clean = false
                } else {
                    clean = false
                    look(child)
                }
            }
            val keep = depth == 0 || (depth == 1 && dir.name.lowercase() in standard)
            if (clean && !keep) return true
            hollow.mapTo(empty, FileOps::entryOf)
            return false
        }
        roots.forEach { visit(it, 0) }
        return CleanReport(
            foundApps.sortedByDescending { it.size }, screenshots.sortedBy { it.modified }, unfinished.sortedByDescending { it.size },
            empty.sortedBy { it.path }, heavy(videos),
        )
    }

    /** Those the phone recorded at very high quality: over 100 MB and that would shrink by at least 40 %. */
    internal fun heavy(videos: List<MediaFile>): List<HeavyVideo> = videos.mapNotNull { v ->
        if (v.size < 100L * 1024 * 1024 || v.durationMs < 5_000) return@mapNotNull null
        val source = SourceInfo(v.durationMs, listOf(AudioTrackInfo(0, "", 2, 0)), v.width, v.height, v.size)
        val saving = v.size - VideoCompression.estimatedBytes(CompressPreset.HIGH, source)
        if (saving < v.size * 4 / 10) null else HeavyVideo(FileEntry(File(v.path), false, v.size, v.modified, null), saving)
    }.sortedByDescending { it.saving }

    /**
     * Deletes a folder only if it still has no files. Goes from the inside out with delete(), which cannot delete anything with
     * content: if another app saved something there in the meantime, it stays.
     */
    fun removeEmpty(dir: File): Boolean {
        dir.listFiles()?.forEach { if (it.isDirectory) removeEmpty(it) }
        return dir.delete()
    }
}

/** Whether there will be room for what is about to be created. */
object SpaceCheck {
    private const val MARGIN = 50L * 1024 * 1024

    class Shortage(val needed: Long, val free: Long)

    /** [free] 0 or less means it could not be found out: the user is not bothered about it. */
    fun check(expected: Long, free: Long): Shortage? {
        val needed = expected * 11 / 10 + MARGIN
        return if (free in 1 until needed) Shortage(needed, free) else null
    }
}
