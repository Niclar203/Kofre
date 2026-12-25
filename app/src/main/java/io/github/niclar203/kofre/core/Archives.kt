package io.github.niclar203.kofre.core

import io.github.niclar203.kofre.R
import me.zhanghai.android.libarchive.Archive
import me.zhanghai.android.libarchive.ArchiveEntry
import me.zhanghai.android.libarchive.ArchiveException
import org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.zip.CRC32

/**
 * Opening archives. Plain ZIP files still go through [Zip], with no libraries; the rest (RAR, 7z, TAR…) and password-protected
 * ZIP files go through libarchive, which is only loaded the first time it is needed. As it cannot decrypt RAR or 7z, the
 * password-protected ones go through [RarCrypt] first or through [SevenZip]. Blocking: use from Dispatchers.IO.
 */
object Archives {
    private val packs = setOf(
        "zip", "cbz", "rar", "cbr", "7z", "cb7", "tar", "cbt", "tgz", "tbz", "tbz2", "txz", "tzst", "iso", "cab", "lha", "lzh", "cpio",
    )
    /** They compress a single file: "notes.txt.gz". A "copy.tar.gz" holds a TAR inside. */
    private val single = setOf("gz", "bz2", "xz", "lzma", "lz4", "zst", "z")
    private const val MIN_FREE = 32L * 1024 * 1024

    private val rarPart = Regex("""(.*\.part)(\d+)(\.rar)""", RegexOption.IGNORE_CASE)
    private val oldRarPart = Regex("""(.*)\.r(\d{2})""", RegexOption.IGNORE_CASE)
    private val numbered = Regex("""(.*)\.(\d{3})""")

    fun isArchive(name: String): Boolean {
        val ext = MediaTypes.extension(name)
        if (ext in packs || ext in single || oldRarPart.matches(name)) return true
        // "copy.7z.001": the format is given by the extension before it.
        return numbered.matchEntire(name)?.let { MediaTypes.extension(it.groupValues[1]) in packs + single } == true
    }

    /** "copy.tar.gz", "copy.part1.rar" and "copy.7z.001" give "copy". */
    internal fun baseName(name: String): String {
        var base = rarPart.matchEntire(name)?.groupValues?.get(1)?.dropLast(".part".length)
            ?: numbered.matchEntire(name)?.groupValues?.get(1)?.substringBeforeLast('.')
            ?: name.substringBeforeLast('.')
        if (MediaTypes.extension(base) == "tar") base = base.substringBeforeLast('.')
        return base.trim().ifEmpty { "archivo" }
    }

    /** All the parts in order, whichever one was tapped. Fails if one in the middle is missing. */
    internal fun parts(file: File): List<File> {
        val siblings = file.parentFile?.list().orEmpty().associateBy { it.lowercase() }
        fun sibling(name: String) = siblings[name.lowercase()]?.let { File(file.parentFile, it) }
        fun series(first: Int, name: (Int) -> String): List<File> {
            val found = generateSequence(first) { it + 1 }.map { sibling(name(it)) }.takeWhile { it != null }.filterNotNull().toList()
            if (file !in found) throw UserError(R.string.err_archive_part, name(first + found.size))
            return found
        }
        rarPart.matchEntire(file.name)?.let { m ->
            val (head, number, tail) = m.destructured
            return series(1) { head + it.toString().padStart(number.length, '0') + tail }
        }
        numbered.matchEntire(file.name)?.let { m -> return series(1) { "${m.groupValues[1]}.%03d".format(it) } }
        val base = oldRarPart.matchEntire(file.name)?.groupValues?.get(1) ?: file.name.takeIf { MediaTypes.extension(it) == "rar" }?.dropLast(4)
        if (base != null && (sibling("$base.r00") != null || oldRarPart.matches(file.name))) return series(-1) { if (it < 0) "$base.rar" else "$base.r%02d".format(it) }
        return listOf(file)
    }

    fun totalSize(file: File): Long = runCatching { parts(file).sumOf { it.length() } }.getOrDefault(file.length())

    /** Whether the password must be asked for before opening it. */
    fun needsPassword(file: File): Boolean {
        if (Zip.isZip(file.name)) return zipFeatures(file).encrypted
        return runCatching {
            val parts = parts(file)
            if (SevenZip.isSevenZip(parts.first())) SevenZip.isLocked(parts) else RarCrypt.isLocked(parts)
        }.getOrDefault(false)
    }

    /** The parts, if it is a 7z and a password was typed: that path does not go through libarchive. */
    private fun lockedSevenZip(file: File, password: String?): List<File>? =
        if (password.isNullOrEmpty() || Zip.isZip(file.name)) null else parts(file).takeIf { SevenZip.isSevenZip(it.first()) && SevenZip.isLocked(it) }

    internal class ZipFeatures(val encrypted: Boolean, val unusual: Boolean)

    /** Looks at the ZIP index: whether something is encrypted, or compressed with a method Java does not know. */
    internal fun zipFeatures(zip: File): ZipFeatures = runCatching {
        RandomAccessFile(zip, "r").use { raf ->
            val tail = ByteArray(minOf(raf.length(), 65_557L).toInt())
            raf.seek(raf.length() - tail.size)
            raf.readFully(tail)
            fun ByteArray.u16(at: Int) = (this[at].toInt() and 0xFF) or ((this[at + 1].toInt() and 0xFF) shl 8)
            fun ByteArray.u32(at: Int) = u16(at).toLong() or (u16(at + 2).toLong() shl 16)
            val end = (tail.size - 22 downTo 0).first { tail.u32(it) == 0x06054B50L }
            val size = tail.u32(end + 12)
            val start = raf.length() - tail.size + end - size
            require(size < 64L * 1024 * 1024 && start >= 0)
            val index = ByteArray(size.toInt())
            raf.seek(start)
            raf.readFully(index)
            var at = 0
            var encrypted = false
            var unusual = false
            while (at + 46 <= index.size && index.u32(at) == 0x02014B50L) {
                if (index.u16(at + 8) and 1 == 1) encrypted = true
                if (index.u16(at + 10) != 0 && index.u16(at + 10) != 8) unusual = true
                at += 46 + index.u16(at + 28) + index.u16(at + 30) + index.u16(at + 32)
            }
            ZipFeatures(encrypted, unusual)
        }
    }.getOrDefault(ZipFeatures(encrypted = false, unusual = false))

    /** Something inside. [path] uses "/" with no trailing slash. [size] is -1 if the format does not say. */
    data class Item(val path: String, val isDirectory: Boolean, val size: Long)

    /** A row when looking at an archive folder: [count] is how many files it holds, if it is a folder. */
    data class Row(val name: String, val path: String, val isDirectory: Boolean, val size: Long, val count: Int)

    internal fun clean(path: String) = path.replace('\\', '/').split('/').filter { it.isNotEmpty() && it != "." }.joinToString("/")

    /** [only]: files or whole folders; null is everything. */
    internal fun wanted(path: String, only: Set<String>?): Boolean {
        if (only == null) return true
        val own = clean(path)
        return own in only || generateSequence(own.substringBeforeLast('/', "")) { it.substringBeforeLast('/', "") }.takeWhile { it.isNotEmpty() }.any { it in only }
    }

    /** What is seen when opening [dir] ("" is the top). Many archives do not list folders: they are worked out from the paths. */
    fun level(items: List<Item>, dir: String): List<Row> {
        val prefix = if (dir.isEmpty()) "" else "$dir/"
        val collator = java.text.Collator.getInstance().apply { strength = java.text.Collator.PRIMARY }
        return items.filter { it.path.startsWith(prefix) && it.path.length > prefix.length }.groupBy { it.path.substring(prefix.length).substringBefore('/') }.map { (name, inside) ->
            val path = prefix + name
            val own = inside.firstOrNull { it.path == path }
            val files = inside.filter { !it.isDirectory }
            if (own != null && !own.isDirectory) Row(name, path, false, own.size, 0)
            else Row(name, path, true, files.sumOf { it.size.coerceAtLeast(0) }, files.size)
        }.sortedWith(compareByDescending<Row> { it.isDirectory }.then { a, b -> FileOps.naturalCompare(a.name, b.name, collator) })
    }

    private fun plainZip(file: File, password: String?): Boolean {
        if (!Zip.isZip(file.name)) return false
        val features = zipFeatures(file)
        if (features.encrypted && password.isNullOrEmpty()) throw UserError(R.string.err_zip_password)
        return !features.encrypted && !features.unusual
    }

    /** What is inside. A compressed TAR must be read in full to know, so it may take a while. */
    fun list(file: File, password: String? = null, isCancelled: () -> Boolean = { false }): List<Item> {
        val items = LinkedHashMap<String, Item>()
        fun add(path: String, directory: Boolean, size: Long) = clean(path).let { if (it.isNotEmpty()) items[it] = Item(it, directory, size) }
        val sevenZip = lockedSevenZip(file, password)
        if (plainZip(file, password)) Zip.list(file).forEach { add(it.name, it.isDirectory, it.size) }
        else if (sevenZip != null) SevenZip.read(sevenZip, password!!) { archive -> archive.entries.forEach { add(it.name.orEmpty(), it.isDirectory, it.size) } }
        else read(file, password, listing = true) { session ->
            while (true) {
                if (isCancelled()) throw CancelledError()
                val entry = next(session, file) ?: break
                add(entry.path, entry.isDirectory, if (ArchiveEntry.sizeIsSet(entry.id)) ArchiveEntry.size(entry.id) else -1)
            }
        }
        if (items.isEmpty()) throw UserError(R.string.err_zip_empty)
        return items.values.toList()
    }

    /** Reads everything without saving anything. Returns how many files there are, or fails saying which one is damaged. */
    fun test(file: File, password: String? = null, isCancelled: () -> Boolean = { false }, onBytes: (Long) -> Unit = {}): Int {
        if (plainZip(file, password)) return Zip.test(file, isCancelled, scaled(file, onBytes))
        var count = 0
        val sevenZip = lockedSevenZip(file, password)
        if (sevenZip != null) eachInSevenZip(sevenZip, password!!, null, isCancelled, onBytes) { entry, content -> if (!entry.isDirectory) { content { }; count++ } }
        else read(file, password) { session ->
            val counter = Counter(session.archive, onBytes)
            while (true) {
                val entry = next(session, file) ?: break
                if (entry.isDirectory) continue
                if (password.isNullOrEmpty() && ArchiveEntry.isEncrypted(entry.id)) throw UserError(R.string.err_archive_encrypted)
                try {
                    pump(session, counter, isCancelled) { }
                } catch (e: ArchiveException) {
                    if (!password.isNullOrEmpty()) throw e
                    throw UserError(R.string.err_archive_bad_file, entry.path, cause = e)
                }
                count++
            }
        }
        if (count == 0) throw UserError(R.string.err_zip_empty)
        return count
    }

    /** Plain ZIP files count bytes already decompressed: they are scaled to the file's size, which is [totalSize]. */
    private fun scaled(file: File, onBytes: (Long) -> Unit): (Long) -> Unit {
        val scale = file.length().toDouble() / Zip.uncompressedSize(file).coerceAtLeast(1)
        var exact = 0.0
        return { n ->
            val before = exact.toLong()
            exact += n * scale
            onBytes(exact.toLong() - before)
        }
    }

    /**
     * Extracts next to the original: into a new folder, or as a single file if only one was compressed (".gz").
     * If it fails or is cancelled, it leaves nothing behind. [onBytes] counts what was read from the original, out of [totalSize].
     */
    fun extract(file: File, destDir: File, password: String? = null, only: Set<String>? = null, isCancelled: () -> Boolean = { false }, onBytes: (Long) -> Unit = {}): File {
        if (plainZip(file, password)) return Zip.extract(file, destDir, only, isCancelled, scaled(file, onBytes))
        // Always the same name: if the app was closed halfway, the next attempt cleans up the leftovers.
        val temp = File(destDir, ".${baseName(file.name)}.parcial")
        temp.deleteRecursively()
        if (!temp.mkdirs()) throw UserError(R.string.err_mkdir)
        try {
            val sevenZip = lockedSevenZip(file, password)
            val onlyFile = if (sevenZip != null) { unpackSevenZip(sevenZip, temp, password!!, only, isCancelled, onBytes); null } else unpack(file, temp, password, only, isCancelled, onBytes)
            val source = onlyFile ?: temp
            val target = FileOps.uniqueTarget(destDir, onlyFile?.name ?: baseName(file.name))
            if (!source.renameTo(target)) throw UserError(R.string.err_create, target.name)
            return target
        } finally {
            temp.deleteRecursively()
        }
    }

    private class Entry(val id: Long, val path: String, val isDirectory: Boolean, val raw: Boolean)

    /** An open archive. [rar]: what decrypts it on the fly, if it is a password-protected RAR. [index]: which file it is on. */
    private class Session(val archive: Long, val loose: Boolean, val rar: PlainRar?) { var index = -1 }

    /** Opens with libarchive, translates its errors and closes it no matter what. */
    private fun <T> read(file: File, password: String?, listing: Boolean = false, action: (Session) -> T): T {
        val parts = parts(file)
        val rar = if (password.isNullOrEmpty()) null else RarCrypt.open(parts, password, listing)
        val loose = MediaTypes.extension(numbered.matchEntire(file.name)?.groupValues?.get(1) ?: file.name) in single
        val archive = Archive.readNew()
        try {
            Archive.setCharset(archive, "UTF-8".toByteArray())
            Archive.readSupportFilterAll(archive)
            // One by one: among "all" there is a text format (mtree) that can point to files on the phone.
            for (format in listOf(
                Archive.FORMAT_RAR, Archive.FORMAT_RAR_V5, Archive.FORMAT_7ZIP, Archive.FORMAT_ZIP, Archive.FORMAT_TAR,
                Archive.FORMAT_ISO9660, Archive.FORMAT_CAB, Archive.FORMAT_LHA, Archive.FORMAT_CPIO,
            )) Archive.readSupportFormatByCode(archive, format)
            // "Anything": only if the extension says it is a single file; otherwise a broken RAR would pass for a good one.
            if (loose) Archive.readSupportFormatRaw(archive)
            if (!password.isNullOrEmpty()) Archive.readAddPassphrase(archive, password.toByteArray())
            if (rar == null) Archive.readOpenFileNames(archive, parts.map { it.path.toByteArray() }.toTypedArray(), 256L * 1024)
            else Archive.readOpen2(archive, rar, null, { _, plain -> plain.read() }, { _, plain, request -> plain.skip(request) }, null)
            val result = action(Session(archive, loose, rar))
            // If decryption fails right between two files, libarchive thinks the archive ended there.
            rar?.failure?.let { throw it }
            return result
        } catch (e: ArchiveException) {
            rar?.failure?.let { throw it }
            val locked = Archive.readHasEncryptedEntries(archive) > 0 || e.message.orEmpty().contains("ncrypt")
            throw UserError(
                when {
                    !password.isNullOrEmpty() -> R.string.err_archive_wrong_password
                    locked -> R.string.err_archive_encrypted
                    else -> R.string.err_archive_damaged
                },
                cause = e,
            )
        } finally {
            runCatching { Archive.readFree(archive) }
            runCatching { rar?.close() }
        }
    }

    private fun next(session: Session, file: File): Entry? {
        val archive = session.archive
        val id = Archive.readNextHeader(archive)
        if (id == 0L) return null
        session.index++
        val raw = session.loose && Archive.format(archive) and Archive.FORMAT_BASE_MASK == Archive.FORMAT_RAW
        if (raw && Archive.filterCount(archive) < 2) throw UserError(R.string.err_archive_damaged)
        val path = if (raw) baseName(file.name) else entryName(id)
        return Entry(id, path, ArchiveEntry.filetype(id) == ArchiveEntry.AE_IFDIR || path.endsWith('/'), raw)
    }

    /** Progress by what was read from the original file, the only thing known in advance in every format. */
    private class Counter(private val archive: Long, private val onBytes: (Long) -> Unit) {
        val buffer: ByteBuffer = ByteBuffer.allocateDirect(256 * 1024)
        private var counted = 0L
        fun update() {
            val read = Archive.filterBytes(archive, -1)
            if (read > counted) { onBytes(read - counted); counted = read }
        }
    }

    /** Reads the content of the current entry. */
    private fun pump(session: Session, counter: Counter, isCancelled: () -> Boolean, onData: (ByteBuffer) -> Unit) {
        val buffer = counter.buffer
        val sum = session.rar?.let { CRC32() }
        while (true) {
            if (isCancelled()) throw CancelledError()
            buffer.clear()
            Archive.readData(session.archive, buffer)
            if (buffer.position() == 0) {
                if (sum != null && !session.rar.matches(session.index, sum.value)) throw UserError(R.string.err_archive_wrong_password)
                return
            }
            buffer.flip()
            sum?.update(buffer.duplicate())
            onData(buffer)
            counter.update()
        }
    }

    /** Every 32 MB checks there is room left: filling the storage completely makes the phone unusable. */
    private class SpaceGuard(private val dir: File) {
        private var since = 0L
        fun wrote(bytes: Int) {
            since += bytes
            if (since <= MIN_FREE) return
            since = 0
            if (dir.usableSpace in 1 until MIN_FREE) throw UserError(R.string.err_no_space)
        }
    }

    /** Walks through a password-protected 7z. [onEntry] receives how to read the content; if it does not read it, it is skipped. */
    private fun eachInSevenZip(
        parts: List<File>, password: String, only: Set<String>?, isCancelled: () -> Boolean, onBytes: (Long) -> Unit,
        onEntry: (SevenZArchiveEntry, content: ((ByteBuffer) -> Unit) -> Unit) -> Unit,
    ) = SevenZip.read(parts, password) { archive ->
        // Counts bytes already decompressed: they are scaled to the file's size, which is [totalSize].
        val scale = parts.sumOf { it.length() }.toDouble() / archive.entries.sumOf { it.size }.coerceAtLeast(1)
        var exact = 0.0
        val buffer = ByteArray(256 * 1024)
        while (true) {
            if (isCancelled()) throw CancelledError()
            val entry = SevenZip.reading { archive.nextEntry } ?: break
            if (entry.isAntiItem || SevenZip.isLink(entry) || !wanted(entry.name.orEmpty(), only)) continue
            onEntry(entry) { onData ->
                while (true) {
                    if (isCancelled()) throw CancelledError()
                    val n = SevenZip.reading { archive.read(buffer) }
                    if (n <= 0) break
                    onData(ByteBuffer.wrap(buffer, 0, n))
                    val before = exact.toLong()
                    exact += n * scale
                    onBytes(exact.toLong() - before)
                }
            }
        }
    }

    private fun unpackSevenZip(parts: List<File>, temp: File, password: String, only: Set<String>?, isCancelled: () -> Boolean, onBytes: (Long) -> Unit) {
        val space = SpaceGuard(temp)
        var entries = 0
        eachInSevenZip(parts, password, only, isCancelled, onBytes) { entry, content ->
            entries++
            val out = Zip.safeTarget(temp, entry.name)
            if (entry.isDirectory) out.mkdirs()
            else {
                out.parentFile?.mkdirs()
                out.outputStream().use { stream -> content { data -> space.wrote(data.remaining()); while (data.hasRemaining()) stream.channel.write(data) } }
                if (entry.hasLastModifiedDate) out.setLastModified(entry.lastModifiedDate.time)
            }
        }
        if (entries == 0) throw UserError(R.string.err_zip_empty)
    }

    /** Returns the single file if the original was not a bundle, or null if the [temp] folder was filled. */
    private fun unpack(file: File, temp: File, password: String?, only: Set<String>?, isCancelled: () -> Boolean, onBytes: (Long) -> Unit): File? =
        read(file, password) { session ->
            val counter = Counter(session.archive, onBytes)
            val space = SpaceGuard(temp)
            var entries = 0
            var lone: File? = null
            while (true) {
                if (isCancelled()) throw CancelledError()
                val entry = next(session, file) ?: break
                if (!wanted(entry.path, only)) continue
                entries++
                val out = Zip.safeTarget(temp, entry.path)
                val type = ArchiveEntry.filetype(entry.id)
                when {
                    entry.isDirectory -> { out.mkdirs(); continue }
                    // Second copy of a file that already came earlier in the same TAR.
                    ArchiveEntry.hardlinkIsSet(entry.id) -> {
                        val first = (ArchiveEntry.hardlinkUtf8(entry.id) ?: ArchiveEntry.hardlink(entry.id)?.let(::decode))?.let { Zip.safeTarget(temp, it) }
                        if (first?.isFile == true && first != out) { out.parentFile?.mkdirs(); first.copyTo(out, overwrite = true) }
                        continue
                    }
                    // Linux shortcuts and devices: they do not exist on the phone's storage.
                    type != 0 && type != ArchiveEntry.AE_IFREG -> continue
                }
                if (password.isNullOrEmpty() && ArchiveEntry.isEncrypted(entry.id)) throw UserError(R.string.err_archive_encrypted)
                // Noted before reading the content: afterwards, libarchive no longer guarantees the entry's data.
                val modified = if (!entry.raw && ArchiveEntry.mtimeIsSet(entry.id)) ArchiveEntry.mtime(entry.id) else 0
                out.parentFile?.mkdirs()
                out.outputStream().use { stream ->
                    pump(session, counter, isCancelled) { data ->
                        space.wrote(data.remaining())
                        while (data.hasRemaining()) stream.channel.write(data)
                    }
                }
                if (modified > 0) out.setLastModified(modified * 1000)
                if (entry.raw) lone = out
            }
            if (entries == 0) throw UserError(R.string.err_zip_empty)
            lone
        }

    private fun entryName(entry: Long): String =
        ArchiveEntry.pathnameUtf8(entry) ?: ArchiveEntry.pathname(entry)?.let(::decode) ?: throw UserError(R.string.err_archive_damaged)

    /** Old Windows programs did not write names in UTF-8. */
    internal fun decode(bytes: ByteArray): String = try {
        Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString()
    } catch (_: java.nio.charset.CharacterCodingException) {
        String(bytes, runCatching { Charset.forName("IBM437") }.getOrDefault(Charsets.ISO_8859_1))
    }
}
