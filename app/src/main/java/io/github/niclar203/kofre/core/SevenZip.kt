package io.github.niclar203.kofre.core

import io.github.niclar203.kofre.R
import org.apache.commons.compress.MemoryLimitException
import org.apache.commons.compress.PasswordRequiredException
import org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.utils.MultiReadOnlySeekableByteChannel
import java.io.File

/**
 * Password-protected 7z, through Commons Compress: libarchive cannot decrypt them. Those without a password still go through
 * libarchive, which is faster and uses less memory.
 */
internal object SevenZip {
    private val SIGNATURE = byteArrayOf(0x37, 0x7A, 0xBC.toByte(), 0xAF.toByte(), 0x27, 0x1C)

    fun isSevenZip(file: File): Boolean = runCatching {
        val start = ByteArray(6)
        file.inputStream().use { it.read(start) } == 6 && start.contentEquals(SIGNATURE)
    }.getOrDefault(false)

    private fun open(parts: List<File>, password: String?): SevenZFile {
        val builder = SevenZFile.builder().setMaxMemoryLimitKiB((Runtime.getRuntime().maxMemory() / 1024 * 3 / 5).toInt())
        if (parts.size == 1) builder.setFile(parts.single()) else builder.setSeekableByteChannel(MultiReadOnlySeekableByteChannel.forFiles(*parts.toTypedArray()))
        if (!password.isNullOrEmpty()) builder.setPassword(password.toCharArray())
        return builder.get()
    }

    /** Everything may be encrypted, names included, or only the content: then the first byte must be read to find out. */
    fun isLocked(parts: List<File>): Boolean = try {
        open(parts, null).use { archive ->
            archive.entries.firstOrNull { it.hasStream() }?.let { archive.getInputStream(it).read() }
            false
        }
    } catch (_: PasswordRequiredException) {
        true
    } catch (_: Throwable) {
        false
    }

    /** Translates the library's errors. With the wrong password the data comes out as nonsense, which fails in a thousand ways. */
    fun <T> reading(action: () -> T): T = try {
        action()
    } catch (e: UserError) {
        throw e
    } catch (e: CancelledError) {
        throw e
    } catch (e: PasswordRequiredException) {
        throw UserError(R.string.err_archive_encrypted, cause = e)
    } catch (e: MemoryLimitException) {
        throw UserError(R.string.err_archive_memory, cause = e)
    } catch (e: OutOfMemoryError) {
        throw UserError(R.string.err_archive_memory, cause = e)
    } catch (e: Exception) {
        throw UserError(if ("supported" in e.message.orEmpty()) R.string.err_archive_unsupported else R.string.err_archive_wrong_password, cause = e)
    }

    fun <T> read(parts: List<File>, password: String, action: (SevenZFile) -> T): T {
        val archive = reading { open(parts, password) }
        return archive.use(action)
    }

    /** Linux shortcuts: they record in the attributes that they are not a file. */
    fun isLink(entry: SevenZArchiveEntry) = entry.hasWindowsAttributes && (entry.windowsAttributes ushr 16) and 0xF000 == 0xA000
}
