package io.github.niclar203.kofre.core

import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest

data class FolderUsage(val folder: File, val bytes: Long)

data class StorageReport(
    val byKind: Map<MediaKind, Long>,
    val largest: List<FileEntry>,
    val folders: List<FolderUsage>,
    val files: Int,
)

/** Exact copies of the same content; [files] go from oldest to newest. */
data class DuplicateGroup(val size: Long, val files: List<FileEntry>) {
    val wasted: Long get() = size * (files.size - 1)
}

/** Long scans of the disk. Blocking and cancellable. */
object StorageScan {
    private const val SAMPLE = 64 * 1024

    private fun files(roots: List<File>, isCancelled: () -> Boolean): Sequence<File> = roots.asSequence().flatMap { root ->
        root.tree { dir ->
            if (isCancelled()) throw CancelledError()
            // Android/data belongs to each app; hidden things are usually caches or our trash.
            dir == root || (!dir.name.startsWith(".") && dir.path != "${root.path}/Android/data" && dir.path != "${root.path}/Android/obb")
        }.filter { it.isFile && !it.name.startsWith(".") }
    }

    fun analyze(roots: List<File>, isCancelled: () -> Boolean = { false }, limit: Int = 100): StorageReport {
        val kinds = HashMap<MediaKind, Long>()
        val folders = HashMap<String, Long>()
        val largest = java.util.PriorityQueue<Pair<Long, File>>(compareBy { it.first })
        var count = 0
        files(roots, isCancelled).forEach { file ->
            val size = file.length()
            count++
            kinds.merge(MediaTypes.kindOf(file), size, Long::plus)
            file.parent?.let { folders.merge(it, size, Long::plus) }
            if (size > 0 && (largest.size < limit || size > largest.peek()!!.first)) {
                largest += size to file
                if (largest.size > limit) largest.poll()
            }
        }
        return StorageReport(
            kinds, largest.sortedByDescending { it.first }.map { FileOps.entryOf(it.second) },
            folders.entries.sortedByDescending { it.value }.take(30).map { FolderUsage(File(it.key), it.value) }, count,
        )
    }

    /**
     * Finds byte-for-byte identical files: first by size, then by a sample, and only at the end
     * by reading everything. That way a whole video almost never needs to be read.
     */
    fun duplicates(
        roots: List<File>, isCancelled: () -> Boolean = { false }, minSize: Long = 10 * 1024, onProgress: (Float) -> Unit = {},
    ): List<DuplicateGroup> {
        val candidates = files(roots, isCancelled).map { it to it.length() }.filter { it.second >= minSize }
            .groupBy({ it.second }, { it.first }).filterValues { it.size > 1 }
        val total = candidates.entries.sumOf { it.key * it.value.size }.coerceAtLeast(1)
        var done = 0L
        val result = ArrayList<DuplicateGroup>()
        candidates.forEach { (size, sameSize) ->
            if (isCancelled()) throw CancelledError()
            val sampled = sameSize.groupBy { sample(it, size) }.filterKeys { it != null }.values.filter { it.size > 1 }
            sampled.forEach { group ->
                val equal = if (size <= SAMPLE * 2) listOf(group)
                else group.groupBy { digest(it, isCancelled) }.filterKeys { it != null }.values.filter { it.size > 1 }
                equal.forEach { files -> result += DuplicateGroup(size, files.map(FileOps::entryOf).sortedWith(compareBy({ it.modified }, { it.path.length }, { it.path }))) }
            }
            done += size * sameSize.size
            onProgress(done.toFloat() / total)
        }
        return result.sortedByDescending { it.wasted }
    }

    private fun sample(file: File, size: Long): String? = runCatching {
        RandomAccessFile(file, "r").use { raf ->
            val md = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(minOf(SAMPLE.toLong(), size).toInt())
            raf.readFully(buffer)
            md.update(buffer)
            if (size > SAMPLE) {
                raf.seek(maxOf(size - SAMPLE, SAMPLE.toLong()))
                val tail = ByteArray((size - raf.filePointer).toInt())
                raf.readFully(tail)
                md.update(tail)
            }
            hex(md)
        }
    }.getOrNull()

    private fun digest(file: File, isCancelled: () -> Boolean): String? = try {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(256 * 1024)
            while (true) {
                if (isCancelled()) throw CancelledError()
                val n = input.read(buffer)
                if (n < 0) break
                md.update(buffer, 0, n)
            }
        }
        hex(md)
    } catch (e: CancelledError) {
        throw e
    } catch (_: java.io.IOException) {
        null
    }

    private fun hex(md: MessageDigest) = md.digest().joinToString("") { "%02x".format(it) }
}
