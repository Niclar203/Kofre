package io.github.niclar203.kofre.core

import io.github.niclar203.kofre.R
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * The app's own trash. Each storage has its own, because moving within the same storage is
 * instant and takes no extra space, even if the video weighs several gigabytes.
 *
 * Layout: `<storage>/.papelera-kofre/<id>/<original name>` and `<id>.json` with the details.
 */
object Trash {
    const val DIR = ".papelera-kofre"
    private const val DAY = 86_400_000L

    data class Entry(
        val id: String,
        val file: File,
        val original: File,
        val deletedAt: Long,
        val size: Long,
        val isDirectory: Boolean,
    ) {
        val name: String get() = original.name
        internal val info: File get() = File(file.parentFile!!.parentFile, "$id.json")
    }

    private fun dirOf(root: File) = File(root, DIR)

    fun contains(file: File): Boolean = generateSequence(file) { it.parentFile }.any { it.name == DIR }

    /** Moves to the trash. If something fails, the file stays where it was. */
    fun put(file: File, roots: List<File>, now: Long = System.currentTimeMillis()): Entry {
        if (!file.exists()) throw UserError(R.string.err_gone, file.name)
        val root = roots.filter { file.startsWith(it) }.maxByOrNull { it.path.length }
        if (root == null || file == root || contains(file)) throw UserError(R.string.err_delete, file.name)
        val trash = dirOf(root)
        if (!trash.isDirectory && !trash.mkdirs()) throw UserError(R.string.err_trash, file.name)
        // Without this, Android would show the deleted photos again in other galleries.
        File(trash, ".nomedia").let { if (!it.exists()) runCatching { it.createNewFile() } }

        val id = "${now.toString(36)}-${UUID.randomUUID().toString().take(8)}"
        val holder = File(trash, id)
        val target = File(holder, file.name)
        val directory = file.isDirectory
        val entry = Entry(id, target, file, now, FileOps.totalSize(listOf(file)), directory)
        val info = File(trash, "$id.json")
        try {
            // First the details and then the file: if it is cut off halfway, nothing is left without an owner.
            info.writeText(
                JSONObject().put("original", file.path).put("borrado", now).put("bytes", entry.size).put("carpeta", directory).toString()
            )
            if (!holder.mkdir() || !file.renameTo(target)) throw UserError(R.string.err_trash, file.name)
        } catch (e: Exception) {
            if (!target.exists()) {
                info.delete()
                holder.delete()
            }
            throw if (e is UserError) e else UserError(R.string.err_trash, file.name, cause = e)
        }
        return entry
    }

    /** Newest first. */
    fun list(roots: List<File>): List<Entry> = roots.flatMap { root ->
        dirOf(root).children().orEmpty().filter { it.isDirectory }.mapNotNull { read(root, it) }
    }.sortedByDescending { it.deletedAt }

    private fun read(root: File, holder: File): Entry? {
        val content = holder.listFiles()?.firstOrNull()
        val info = File(dirOf(root), "${holder.name}.json")
        if (content == null) {
            // Empty folder: left over from a restore cut off halfway.
            if (holder.delete()) info.delete()
            return null
        }
        val json = runCatching { JSONObject(info.readText()) }.getOrNull()
        // If the details were lost, the file can still be recovered: it goes back to Downloads.
        val original = json?.optString("original")?.takeIf { it.isNotEmpty() }?.let(::File) ?: File(File(root, "Download"), content.name)
        return Entry(
            holder.name, content, original,
            deletedAt = json?.optLong("borrado")?.takeIf { it > 0 } ?: holder.lastModified(),
            size = json?.optLong("bytes") ?: FileOps.totalSize(listOf(content)),
            isDirectory = content.isDirectory,
        )
    }

    /** Puts it back in its folder, creating it if it no longer exists and without overwriting anything there now. */
    fun restore(entry: Entry): File {
        if (!entry.file.exists()) throw UserError(R.string.err_gone, entry.name)
        val parent = entry.original.parentFile ?: throw UserError(R.string.err_restore, entry.name)
        if (!parent.isDirectory && !parent.mkdirs()) throw UserError(R.string.err_restore, entry.name)
        val target = FileOps.uniqueTarget(parent, entry.name)
        if (!entry.file.renameTo(target)) throw UserError(R.string.err_restore, entry.name)
        entry.file.parentFile?.delete()
        entry.info.delete()
        return target
    }

    fun purge(entry: Entry) {
        FileOps.delete(entry.file)
        entry.file.parentFile?.delete()
        entry.info.delete()
    }

    /** Deletes what has expired. A clock set back never deletes too much. */
    fun purgeExpired(roots: List<File>, days: Int, now: Long = System.currentTimeMillis()): Int {
        if (days <= 0) return 0
        val expired = list(roots).filter { now - it.deletedAt > days * DAY }
        return expired.count { runCatching { purge(it) }.isSuccess }
    }

    fun daysLeft(entry: Entry, days: Int, now: Long = System.currentTimeMillis()): Int =
        (days - ((now - entry.deletedAt).coerceAtLeast(0) / DAY).toInt()).coerceAtLeast(0)
}
