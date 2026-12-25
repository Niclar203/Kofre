package io.github.niclar203.kofre.core

import androidx.annotation.StringRes
import io.github.niclar203.kofre.R
import java.io.File
import java.text.Collator
import java.util.Locale

enum class SortBy(@param:StringRes val label: Int) {
    NAME(R.string.sort_name), DATE(R.string.sort_date), SIZE(R.string.sort_size), TYPE(R.string.sort_type)
}

data class FileEntry(
    val file: File,
    val isDirectory: Boolean,
    val size: Long,
    val modified: Long,
    val childCount: Int?,
) {
    val name: String get() = file.name
    val path: String get() = file.path
    val kind: MediaKind get() = if (isDirectory) MediaKind.OTHER else MediaTypes.kindOf(file)
}

/** What to do when copying or moving something into a folder that already has something with that name. */
enum class OnConflict { REPLACE, KEEP_BOTH, SKIP }

/**
 * What is in a folder, or null if Android does not let it be read. Always use this instead of listFiles(): some phones return
 * the same folder twice (for example "Android"), which would crash the Files list and make copying, compressing or counting
 * handle the same thing twice.
 */
fun File.children(): List<File>? = listFiles()?.distinctBy { it.name }

/** The folder and everything inside it, each item only once. If [enter] says no, that folder is skipped entirely. */
fun File.tree(enter: (File) -> Boolean = { true }): Sequence<File> = sequence {
    val pending = ArrayDeque(listOf(this@tree))
    while (pending.isNotEmpty()) {
        val file = pending.removeLast()
        val dir = file.isDirectory
        if (dir && !enter(file)) continue
        yield(file)
        if (dir) file.children()?.let { pending.addAll(it.asReversed()) }
    }
}

/** Disk operations. They are blocking: always call them from Dispatchers.IO. */
object FileOps {

    fun entryOf(file: File): FileEntry {
        val dir = file.isDirectory
        return FileEntry(file, dir, if (dir) 0 else file.length(), file.lastModified(), if (dir) file.list()?.distinct()?.size else null)
    }

    /** Returns null if Android does not let the folder be read. */
    fun list(dir: File, showHidden: Boolean, sort: SortBy, descending: Boolean): List<FileEntry>? {
        val children = dir.children() ?: return null
        return sort(
            children.filter { (showHidden || !it.name.startsWith(".")) && it.name != Trash.DIR }.map(::entryOf), sort, descending,
        )
    }

    fun sort(entries: List<FileEntry>, sort: SortBy, descending: Boolean): List<FileEntry> {
        val collator = Collator.getInstance(Locale.getDefault()).apply { strength = Collator.PRIMARY }
        val byName = Comparator<FileEntry> { a, b -> naturalCompare(a.name, b.name, collator) }
        val base: Comparator<FileEntry> = when (sort) {
            SortBy.NAME -> byName
            SortBy.DATE -> compareBy<FileEntry> { it.modified }.then(byName)
            SortBy.SIZE -> compareBy<FileEntry> { it.size }.then(byName)
            SortBy.TYPE -> compareBy<FileEntry> { MediaTypes.extension(it.name) }.then(byName)
        }
        // Folders always come first, whatever the sort direction.
        return entries.sortedWith(compareByDescending<FileEntry> { it.isDirectory }.then(if (descending) base.reversed() else base))
    }

    /** "ch 2" comes before "ch 10". */
    fun naturalCompare(a: String, b: String, collator: Collator): Int {
        var i = 0
        var j = 0
        while (i < a.length && j < b.length) {
            val digitA = a[i] in '0'..'9'
            val digitB = b[j] in '0'..'9'
            val endA = run { var e = i; while (e < a.length && (a[e] in '0'..'9') == digitA) e++; e }
            val endB = run { var e = j; while (e < b.length && (b[e] in '0'..'9') == digitB) e++; e }
            val partA = a.substring(i, endA)
            val partB = b.substring(j, endB)
            val cmp = if (digitA && digitB) {
                val na = partA.trimStart('0')
                val nb = partB.trimStart('0')
                if (na.length != nb.length) na.length - nb.length else na.compareTo(nb)
            } else collator.compare(partA, partB)
            if (cmp != 0) return cmp
            i = endA
            j = endB
        }
        val rest = (a.length - i) - (b.length - j)
        return if (rest != 0) rest else a.compareTo(b)
    }

    /** "photo.jpg" -> "photo (1).jpg" if it already exists. */
    fun uniqueTarget(dir: File, name: String): File {
        val direct = File(dir, name)
        if (!direct.exists()) return direct
        val ext = MediaTypes.extension(name)
        val base = if (ext.isEmpty()) name else name.dropLast(ext.length + 1)
        val suffix = if (ext.isEmpty()) "" else "." + name.takeLast(ext.length)
        var n = 1
        while (true) {
            val candidate = File(dir, "$base ($n)$suffix")
            if (!candidate.exists()) return candidate
            n++
        }
    }

    @StringRes
    fun validateName(name: String): Int? = when {
        name.isBlank() -> R.string.name_empty
        name == "." || name == ".." || name == Trash.DIR -> R.string.name_reserved
        name.any { it in "/\\:*?\"<>|" || it.code < 32 } -> R.string.name_chars
        name.toByteArray().size > 250 -> R.string.name_long
        else -> null
    }

    fun rename(file: File, newName: String): File {
        validateName(newName)?.let { throw UserError(it) }
        val target = File(file.parentFile, newName)
        if (target == file) return file
        // On case-insensitive storage "A.mp4" and "a.mp4" are the same file.
        val onlyCase = target.name.equals(file.name, ignoreCase = true)
        if (target.exists() && !onlyCase) throw UserError(R.string.err_exists, newName)
        if (!file.renameTo(target)) throw UserError(R.string.err_rename)
        return target
    }

    fun createFolder(parent: File, name: String): File {
        validateName(name)?.let { throw UserError(it) }
        val dir = File(parent, name)
        if (dir.exists()) throw UserError(R.string.err_exists, name)
        if (!dir.mkdir()) throw UserError(R.string.err_mkdir)
        return dir
    }

    fun totalSize(files: List<File>): Long =
        files.sumOf { f -> f.tree().filter { it.isFile }.sumOf { it.length() } }

    /**
     * Copies without ever overwriting. [onBytes] receives the bytes of each copied block and
     * [isCancelled] is checked between blocks. If something fails, the incomplete copy is deleted.
     */
    fun copy(source: File, destDir: File, isCancelled: () -> Boolean = { false }, onBytes: (Long) -> Unit = {}): File {
        ensureNotInside(source, destDir)
        val target = uniqueTarget(destDir, source.name)
        val needed = totalSize(listOf(source))
        if (destDir.usableSpace in 1 until needed) throw UserError(R.string.err_no_space)
        try {
            copyInto(source, target, isCancelled, onBytes)
        } catch (e: Exception) {
            target.deleteRecursively()
            throw e
        }
        return target
    }

    fun move(source: File, destDir: File, isCancelled: () -> Boolean = { false }, onBytes: (Long) -> Unit = {}): File {
        ensureNotInside(source, destDir)
        if (source.parentFile == destDir) return source
        val target = uniqueTarget(destDir, source.name)
        if (source.renameTo(target)) return target
        // Different volume (for example, to the SD card): copy, and only then delete.
        val copied = copy(source, destDir, isCancelled, onBytes)
        if (!source.deleteRecursively()) throw UserError(R.string.err_move_leftover, source.name)
        return copied
    }

    /** Copying into the same folder is not a clash: it means wanting a duplicate. */
    fun isConflict(source: File, destDir: File): Boolean {
        val target = File(destDir, source.name)
        return target.exists() && source.parentFile != destDir && !source.startsWith(target) && source.canonicalFile != target.canonicalFile
    }

    /**
     * Copies or moves [source] to [destDir]. If something with that name is already there, [choice] decides: replacing sends the
     * old one to the trash, and two folders get merged, asking about each clashing item inside. Returns the affected files.
     */
    fun place(
        source: File, destDir: File, move: Boolean, roots: List<File>, choice: (File) -> OnConflict, isCancelled: () -> Boolean = { false },
        onBytes: (Long) -> Unit = {}, onMoved: (File, File) -> Unit = { _, _ -> },
    ): List<File> {
        if (isCancelled()) throw CancelledError()
        ensureNotInside(source, destDir)
        val target = File(destDir, source.name)
        val decision = if (isConflict(source, destDir)) choice(source) else null
        if (decision == OnConflict.SKIP) {
            onBytes(totalSize(listOf(source)))
            return emptyList()
        }
        if (decision == OnConflict.REPLACE && source.isDirectory && target.isDirectory) {
            val children = source.children() ?: throw UserError(R.string.err_read, source.name)
            val placed = children.flatMap { place(it, target, move, roots, choice, isCancelled, onBytes, onMoved) }
            // delete() only removes empty folders: if something was skipped, it stays where it was.
            if (move) source.delete()
            return placed
        }
        val old = if (decision == OnConflict.REPLACE) Trash.put(target, roots) else null
        try {
            if (!move) return listOf(copy(source, destDir, isCancelled, onBytes))
            val result = move(source, destDir, isCancelled, onBytes)
            if (result != source) onMoved(source, result)
            return listOf(source, result)
        } catch (e: Exception) {
            // If the new one could not be put in place, the old one comes back.
            if (old != null && !target.exists()) runCatching { Trash.restore(old) }
            throw e
        }
    }

    fun delete(file: File) {
        if (file.exists() && !file.deleteRecursively()) throw UserError(R.string.err_delete, file.name)
    }

    private fun ensureNotInside(source: File, destDir: File) {
        if (!source.exists()) throw UserError(R.string.err_gone, source.name)
        if (source.isDirectory && destDir.canonicalFile.startsWith(source.canonicalFile)) {
            throw UserError(R.string.err_inside, source.name)
        }
    }

    private fun copyInto(source: File, target: File, isCancelled: () -> Boolean, onBytes: (Long) -> Unit) {
        if (isCancelled()) throw CancelledError()
        if (source.isDirectory) {
            if (!target.mkdirs()) throw UserError(R.string.err_create, target.name)
            val children = source.children() ?: throw UserError(R.string.err_read, source.name)
            children.forEach { copyInto(it, File(target, it.name), isCancelled, onBytes) }
        } else {
            source.inputStream().use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(256 * 1024)
                    while (true) {
                        if (isCancelled()) throw CancelledError()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        onBytes(read.toLong())
                    }
                }
            }
        }
        target.setLastModified(source.lastModified())
    }
}
