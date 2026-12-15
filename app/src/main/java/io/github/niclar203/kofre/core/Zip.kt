package io.github.niclar203.kofre.core

import io.github.niclar203.kofre.R
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.charset.Charset
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** Creating and extracting ZIP files. Other formats, and password-protected ZIP files, go through [Archives]. Blocking: use from Dispatchers.IO. */
object Zip {
    private val extensions = setOf("zip", "cbz")
    private const val MIN_FREE = 32L * 1024 * 1024

    fun isZip(name: String) = MediaTypes.extension(name) in extensions

    fun create(
        sources: List<File>, destDir: File, name: String, isCancelled: () -> Boolean = { false }, onBytes: (Long) -> Unit = {},
    ): File {
        FileOps.validateName(name)?.let { throw UserError(it) }
        val target = FileOps.uniqueTarget(destDir, if (isZip(name)) name else "$name.zip")
        // Written under another name so a half-written .zip never looks finished.
        val temp = File(destDir, ".${target.name}.parcial")
        try {
            ZipOutputStream(temp.outputStream().buffered(256 * 1024)).use { zip ->
                val used = HashSet<String>()
                sources.forEach { source ->
                    if (!source.exists()) throw UserError(R.string.err_gone, source.name)
                    add(zip, source, unique(source.name, used), isCancelled, onBytes)
                }
            }
            if (!temp.renameTo(target)) throw UserError(R.string.err_create, target.name)
            return target
        } finally {
            temp.delete()
        }
    }

    /** Two files with the same name (from a search across several folders) must not overwrite each other. */
    private fun unique(name: String, used: HashSet<String>): String {
        var candidate = name
        var n = 1
        while (!used.add(candidate.lowercase())) {
            val ext = MediaTypes.extension(name)
            candidate = if (ext.isEmpty()) "$name ($n)" else "${name.dropLast(ext.length + 1)} ($n).${name.takeLast(ext.length)}"
            n++
        }
        return candidate
    }

    private fun add(zip: ZipOutputStream, file: File, path: String, isCancelled: () -> Boolean, onBytes: (Long) -> Unit) {
        if (isCancelled()) throw CancelledError()
        if (file.isDirectory) {
            zip.putNextEntry(ZipEntry("$path/").apply { time = file.lastModified() })
            zip.closeEntry()
            file.children()?.sortedBy { it.name }?.forEach { add(zip, it, "$path/${it.name}", isCancelled, onBytes) }
            return
        }
        // Photos, videos and music are already compressed: insisting only wastes battery.
        zip.setLevel(if (MediaTypes.kindOf(file) == MediaKind.OTHER) Deflater.DEFAULT_COMPRESSION else Deflater.NO_COMPRESSION)
        zip.putNextEntry(ZipEntry(path).apply { time = file.lastModified() })
        file.inputStream().use { pump(it, zip, isCancelled, onBytes) }
        zip.closeEntry()
    }

    /** Extracts into a new folder named after the ZIP. If it fails or is cancelled, it leaves nothing behind. */
    fun extract(zip: File, destDir: File, only: Set<String>? = null, isCancelled: () -> Boolean = { false }, onBytes: (Long) -> Unit = {}): File {
        if (isEncrypted(zip)) throw UserError(R.string.err_zip_password)
        open(zip).use { archive ->
            val entries = archive.entries().toList().filter { Archives.wanted(it.name, only) }
            if (entries.isEmpty()) throw UserError(R.string.err_zip_empty)
            val expected = entries.sumOf { it.size.coerceAtLeast(0) }
            if (destDir.usableSpace in 1 until expected + MIN_FREE) throw UserError(R.string.err_no_space)

            val target = FileOps.uniqueTarget(destDir, zip.name.substringBeforeLast('.').trim().ifEmpty { "zip" })
            val temp = File(destDir, ".${target.name}.parcial")
            temp.deleteRecursively()
            if (!temp.mkdirs()) throw UserError(R.string.err_mkdir)
            try {
                entries.forEach { entry ->
                    if (isCancelled()) throw CancelledError()
                    val out = safeTarget(temp, entry.name)
                    if (entry.isDirectory) {
                        out.mkdirs()
                    } else {
                        out.parentFile?.mkdirs()
                        var sinceCheck = 0L
                        archive.getInputStream(entry).use { input ->
                            out.outputStream().use { output ->
                                pump(input, output, isCancelled) { n ->
                                    onBytes(n)
                                    sinceCheck += n
                                    // The declared size may lie: free space is watched while writing.
                                    if (sinceCheck > MIN_FREE) {
                                        sinceCheck = 0
                                        if (destDir.usableSpace in 1 until MIN_FREE) throw UserError(R.string.err_no_space)
                                    }
                                }
                            }
                        }
                        if (entry.time > 0) out.setLastModified(entry.time)
                    }
                }
                if (!temp.renameTo(target)) throw UserError(R.string.err_create, target.name)
                return target
            } catch (e: ZipException) {
                throw UserError(R.string.err_zip_damaged, cause = e)
            } finally {
                temp.deleteRecursively()
            }
        }
    }

    internal fun list(zip: File): List<ZipEntry> = open(zip).use { it.entries().toList() }

    /** Reads everything without saving it and checks each file against its checksum, which Java does not verify by itself. */
    internal fun test(zip: File, isCancelled: () -> Boolean = { false }, onBytes: (Long) -> Unit = {}): Int = open(zip).use { archive ->
        val files = archive.entries().toList().filter { !it.isDirectory }
        val buffer = ByteArray(128 * 1024)
        files.forEach { entry ->
            val sum = CRC32()
            try {
                archive.getInputStream(entry).use { input ->
                    while (true) {
                        if (isCancelled()) throw CancelledError()
                        val n = input.read(buffer)
                        if (n < 0) break
                        sum.update(buffer, 0, n)
                        onBytes(n.toLong())
                    }
                }
            } catch (e: IOException) {
                if (e is UserError) throw e
                throw UserError(R.string.err_archive_bad_file, entry.name, cause = e)
            }
            if (entry.crc >= 0 && entry.crc != sum.value) throw UserError(R.string.err_archive_bad_file, entry.name)
        }
        files.size
    }

    fun uncompressedSize(zip: File): Long = runCatching { open(zip).use { z -> z.entries().asSequence().sumOf { it.size.coerceAtLeast(0) } } }.getOrDefault(0)

    /** Old Windows did not write names in UTF-8. */
    private fun open(zip: File): ZipFile {
        val charsets = listOf("UTF-8", "IBM437", "ISO-8859-1").filter { runCatching { Charset.isSupported(it) }.getOrDefault(false) }
        var problem: Exception? = null
        for (name in charsets) {
            try {
                val file = ZipFile(zip, Charset.forName(name))
                try {
                    file.entries().asSequence().forEach { it.name }
                    return file
                } catch (e: IllegalArgumentException) {
                    problem = e
                    file.close()
                }
            } catch (e: ZipException) {
                problem = e
            }
        }
        throw UserError(R.string.err_zip_damaged, cause = problem)
    }

    /** Where [name] goes inside [folder]. A malicious file with "../" would try to write outside it. */
    internal fun safeTarget(folder: File, name: String): File {
        val base = folder.canonicalPath + File.separator
        val out = File(folder, cleanPath(name))
        if (out.canonicalPath + File.separator != base && !out.canonicalPath.startsWith(base)) throw UserError(R.string.err_zip_unsafe)
        return out
    }

    private fun cleanPath(name: String): String =
        name.replace('\\', '/').split('/').filter { it.isNotEmpty() && it != "." }
            .joinToString("/") { part -> if (part == "..") part else part.map { c -> if (c in ":*?\"<>|" || c.code < 32) '_' else c }.joinToString("") }

    private fun isEncrypted(zip: File): Boolean = runCatching {
        RandomAccessFile(zip, "r").use { raf ->
            val header = ByteArray(8)
            raf.readFully(header)
            header[0] == 'P'.code.toByte() && header[1] == 'K'.code.toByte() && header[2].toInt() == 3 && (header[6].toInt() and 1) == 1
        }
    }.getOrDefault(false)

    private fun pump(input: InputStream, output: OutputStream, isCancelled: () -> Boolean, onBytes: (Long) -> Unit) {
        val buffer = ByteArray(128 * 1024)
        while (true) {
            if (isCancelled()) throw CancelledError()
            val read = input.read(buffer)
            if (read < 0) break
            output.write(buffer, 0, read)
            onBytes(read.toLong())
        }
    }
}
