package io.github.niclar203.kofre.core

import androidx.annotation.StringRes
import io.github.niclar203.kofre.R
import java.io.File

enum class NameMatch(@param:StringRes val label: Int) { CONTAINS(R.string.match_contains), STARTS(R.string.match_starts), ENDS(R.string.match_ends) }

/** Groups that can be selected by, besides each extension. */
enum class FileGroup(@param:StringRes val label: Int) {
    VIDEO(R.string.filter_videos), IMAGE(R.string.filter_photos), AUDIO(R.string.group_audio), DOCUMENT(R.string.group_documents),
    ARCHIVE(R.string.group_archives), APP(R.string.group_apps), FOLDER(R.string.group_folders), OTHER(R.string.kind_other);

    companion object {
        private val documents = setOf(
            "pdf", "doc", "docx", "odt", "rtf", "txt", "md", "xls", "xlsx", "ods", "csv", "ppt", "pptx", "odp", "epub", "mobi", "azw3", "fb2", "djvu", "html", "htm",
        )

        fun of(entry: FileEntry): FileGroup = when {
            entry.isDirectory -> FOLDER
            entry.kind == MediaKind.VIDEO -> VIDEO
            entry.kind == MediaKind.IMAGE -> IMAGE
            entry.kind == MediaKind.AUDIO -> AUDIO
            Archives.isArchive(entry.name) -> ARCHIVE
            MediaTypes.extension(entry.name) in documents -> DOCUMENT
            MediaTypes.extension(entry.name) in setOf("apk", "apks", "xapk", "apkm") -> APP
            else -> OTHER
        }
    }
}

/** What to select in a folder. With no groups or extensions any type goes; name and type must both match. */
data class FilePattern(
    val name: String = "", val match: NameMatch = NameMatch.CONTAINS, val groups: Set<FileGroup> = emptySet(), val extensions: Set<String> = emptySet(),
) {
    val isEmpty: Boolean get() = name.isBlank() && groups.isEmpty() && extensions.isEmpty()

    fun matches(entry: FileEntry): Boolean {
        if (isEmpty) return false
        if (groups.isNotEmpty() || extensions.isNotEmpty()) {
            val byExtension = !entry.isDirectory && MediaTypes.extension(entry.name) in extensions
            if (!byExtension && FileGroup.of(entry) !in groups) return false
        }
        if (name.isBlank()) return true
        // Without the extension: "ends in 2" must find "Chapter 2.mp3".
        val own = TextSearch.fold(baseOf(entry))
        val full = TextSearch.fold(entry.name)
        val wanted = TextSearch.fold(name.trim())
        // Only separators, like "_": searched as they are.
        if (wanted.isEmpty()) return name.trim() in entry.name
        return when (match) {
            NameMatch.CONTAINS -> wanted in full
            NameMatch.STARTS -> full.startsWith(wanted)
            NameMatch.ENDS -> own.endsWith(wanted) || full.endsWith(wanted)
        }
    }

    companion object {
        internal fun baseOf(entry: FileEntry): String {
            val ext = if (entry.isDirectory) "" else MediaTypes.extension(entry.name)
            return if (ext.isEmpty()) entry.name else entry.name.dropLast(ext.length + 1)
        }
    }
}

enum class NumberOrder(@param:StringRes val label: Int) { SHOWN(R.string.order_shown), NAME(R.string.sort_name), DATE(R.string.sort_date) }

/** "audiobook" → "audiobook 1", "audiobook 2"… [zeros] writes 01, 02… so other programs sort them correctly too. */
data class Numbering(val base: String, val start: Int = 1, val zeros: Boolean = false, val order: NumberOrder = NumberOrder.SHOWN)

object BulkRename {
    /**
     * New name of each item, in order. The extension is kept. If a name is already taken by another file that is not being
     * renamed, that number is skipped instead of overwriting it. [othersIn] gives the names already in each folder.
     */
    fun plan(entries: List<FileEntry>, numbering: Numbering, othersIn: (File) -> List<String>): List<Pair<File, String>> {
        val sorted = when (numbering.order) {
            NumberOrder.SHOWN -> entries
            NumberOrder.NAME -> FileOps.sort(entries, SortBy.NAME, descending = false)
            NumberOrder.DATE -> entries.sortedBy { it.modified }
        }
        val mine = entries.map { it.path }.toSet()
        val taken = HashMap<File?, MutableSet<String>>()
        fun takenIn(dir: File?) = taken.getOrPut(dir) {
            dir?.let(othersIn).orEmpty().filter { File(dir, it).path !in mine }.map { it.lowercase() }.toMutableSet()
        }
        val digits = if (numbering.zeros) maxOf(2, (numbering.start + entries.size - 1).toString().length) else 1
        val base = numbering.base.trim()
        var n = numbering.start
        return sorted.map { entry ->
            val ext = if (entry.isDirectory) "" else MediaTypes.extension(entry.name)
            val suffix = if (ext.isEmpty()) "" else "." + entry.name.takeLast(ext.length)
            var name: String
            do { name = "$base ${(n++).toString().padStart(digits, '0')}$suffix" } while (!takenIn(entry.file.parentFile).add(name.lowercase()))
            entry.file to name
        }
    }

    /**
     * Changes all the names or none. Returns (current name, previous name), so it can be undone.
     * If one needs the name another one still has, it waits until it is free; if they swap names, one is moved aside with a
     * normal, visible name, so an interruption halfway does not leave hidden files.
     */
    fun apply(plan: List<Pair<File, String>>, onMoved: (File, File) -> Unit = { _, _ -> }): List<Pair<File, File>> {
        class Step(val original: File, var current: File, val target: File)
        plan.forEach { (_, name) -> FileOps.validateName(name)?.let { throw UserError(it) } }
        val steps = plan.map { (file, name) -> Step(file, file, File(file.parentFile, name)) }
        fun go(step: Step, to: File) {
            if (!step.current.renameTo(to)) throw UserError(if (step.current.exists()) R.string.err_rename_one else R.string.err_gone, step.current.name)
            onMoved(step.current, to)
            step.current = to
        }
        try {
            var pending = steps.filter { it.current != it.target }
            while (pending.isNotEmpty()) {
                val before = pending.size
                // On the phone's storage "A 1" and "a 1" are the same file: changing only the case is not a clash.
                pending.forEach { if (!it.target.exists() || it.target.path.equals(it.current.path, ignoreCase = true)) go(it, it.target) }
                pending = pending.filter { it.current != it.target }
                if (pending.size == before) {
                    val blocked = pending.first()
                    val holder = pending.firstOrNull { it.current.path.equals(blocked.target.path, ignoreCase = true) }
                        ?: throw UserError(R.string.err_exists, blocked.target.name)
                    go(holder, FileOps.uniqueTarget(holder.current.parentFile!!, holder.current.name))
                }
                // Alternating the direction resolves "1 → 2 → 3…" chains in a single pass.
                pending = pending.asReversed()
            }
        } catch (e: Exception) {
            // Each one goes back to its name as soon as it is free.
            var left = steps.filter { it.current != it.original }
            while (left.isNotEmpty()) {
                left.asReversed().forEach { s -> if (!s.original.exists()) runCatching { go(s, s.original) } }
                left = left.filter { it.current != it.original }.takeIf { it.size < left.size }.orEmpty()
            }
            throw e
        }
        return steps.filter { it.current != it.original }.map { it.current to it.original }
    }
}
