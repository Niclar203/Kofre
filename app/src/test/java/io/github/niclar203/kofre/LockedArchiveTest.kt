package io.github.niclar203.kofre

import io.github.niclar203.kofre.core.Archives
import io.github.niclar203.kofre.core.PlainRar
import io.github.niclar203.kofre.core.RarCrypt
import io.github.niclar203.kofre.core.UserError
import net.sf.sevenzipjbinding.ExtractOperationResult
import net.sf.sevenzipjbinding.ICryptoGetTextPassword
import net.sf.sevenzipjbinding.IOutCreateCallback
import net.sf.sevenzipjbinding.IOutItem7z
import net.sf.sevenzipjbinding.ISequentialInStream
import net.sf.sevenzipjbinding.impl.OutItemFactory
import net.sf.sevenzipjbinding.impl.RandomAccessFileOutStream
import net.sf.sevenzipjbinding.util.ByteArrayStream
import net.sf.sevenzipjbinding.SevenZip
import net.sf.sevenzipjbinding.impl.RandomAccessFileInStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Password-protected archives, with real WinRAR and 7-Zip files (from the rarfile and SharpCompress projects). libarchive does not
 * run on the computer, so the real 7-Zip is what confirms that the decrypted RAR is correct.
 */
class LockedArchiveTest {
    @get:Rule val folder = TemporaryFolder()

    private fun sample(name: String) = File(javaClass.getResource("/archives/$name")!!.toURI())

    private val rars = mapOf(
        "rar3-comment-psw.rar" to "password", "rar3-comment-hpsw.rar" to "password",
        "rar5-psw.rar" to "password", "rar5-psw-blake.rar" to "password", "rar5-hpsw.rar" to "password",
        "Rar.Encrypted.rar" to "test", "Rar.encrypted_filesOnly.rar" to "test", "Rar.encrypted_filesAndHeader.rar" to "test", "Rar.EncryptedParts.part01.rar" to "test",
        "Rar5.encrypted_filesOnly.rar" to "test", "Rar5.encrypted_filesAndHeader.rar" to "test",
    )

    private fun PlainRar.bytes(): ByteArray = use { rar ->
        val out = ByteArrayOutputStream()
        while (true) { val b = rar.read() ?: break; out.write(ByteArray(b.remaining()).also(b::get)) }
        rar.failure?.let { throw it }
        out.toByteArray()
    }

    private fun decrypt(file: File, password: String) = RarCrypt.open(Archives.parts(file), password)!!.bytes()

    /** What 7-Zip extracts from a file: path → (size, checksum). Fails if anything does not match. */
    private fun sevenZip(file: File, password: String? = null): Map<String, Pair<Long, Long>> = RandomAccessFile(file, "r").use { raf ->
        SevenZip.openInArchive(null, RandomAccessFileInStream(raf), password.orEmpty()).use { archive ->
            archive.simpleInterface.archiveItems.filter { !it.isFolder }.associate { item ->
                val crc = CRC32()
                var size = 0L
                if (password == null) assertFalse("${file.name}: ${item.path} is still encrypted", item.isEncrypted)
                val result = item.extractSlow({ data -> crc.update(data); size += data.size; data.size }, password.orEmpty())
                assertEquals("${file.name}: ${item.path}", ExtractOperationResult.OK, result)
                item.path to (size to crc.value)
            }
        }
    }

    private fun temp(name: String, data: ByteArray) = File(folder.root, name).apply { writeBytes(data) }

    @Test
    fun `RAR files decrypted by the app open in 7-Zip without a password and come out identical`() {
        for ((name, password) in rars) {
            val plain = sevenZip(temp("claro-$name", decrypt(sample(name), password)))
            println("$name: $plain")
            assertTrue(name, plain.isNotEmpty())
            if ("part" !in name) assertEquals(name, sevenZip(sample(name), password), plain)
        }
    }

    @Test
    fun `it is known in advance whether a password is needed`() {
        rars.keys.forEach { assertTrue(it, Archives.needsPassword(sample(it))) }
        assertTrue("Whichever part is tapped", Archives.needsPassword(sample("Rar.EncryptedParts.part04.rar")))
        assertTrue(Archives.needsPassword(sample("7Zip.encryptedFiles.7z")))
        val (name, password) = rars.entries.first { it.key.startsWith("Rar5") }
        val plain = temp("claro.rar", decrypt(sample(name), password))
        assertFalse(Archives.needsPassword(plain))
        assertEquals("Without encryption there is nothing to do", null, RarCrypt.open(listOf(plain), "x"))
        assertFalse(Archives.needsPassword(temp("roto.rar", ByteArray(50))))
        assertFalse(Archives.needsPassword(temp("roto.7z", sample("7Zip.encryptedFiles.7z").readBytes().copyOf(500))))
    }

    @Test
    fun `with a different password it warns and extracts nothing`() {
        for (name in rars.keys) {
            val problem = runCatching { decrypt(sample(name), "equivocada") }.exceptionOrNull()
            // RAR4 files that only encrypt the content cannot tell until decompressing: libarchive reports it there through the checksum.
            if (problem == null) assertTrue(name, name.startsWith("Rar.encrypted_filesOnly") || name.startsWith("rar3-comment-psw") || "Parts" in name)
            else assertEquals(name, R.string.err_archive_wrong_password, (problem as UserError).res)
        }
    }

    @Test
    fun `the checksum mixed with the key tells a good file from a damaged one`() {
        val file = sample("Rar5.encrypted_filesOnly.rar")
        val original = sevenZip(file, "test").values.toList()
        RarCrypt.open(listOf(file), "test")!!.use { rar ->
            original.forEachIndexed { i, (_, crc) -> assertTrue(rar.matches(i, crc)) }
            assertFalse(rar.matches(0, original[0].second xor 1))
        }
    }

    @Test
    fun `skipping content without decrypting it does not spoil what comes after`() {
        for (name in listOf("Rar5.encrypted_filesOnly.rar", "Rar.EncryptedParts.part01.rar")) {
            val whole = decrypt(sample(name), "test")
            RarCrypt.open(Archives.parts(sample(name)), "test")!!.use { rar ->
                var at = 0
                var turn = 0
                while (true) {
                    at += rar.skip(if (turn++ % 3 == 0) 1000 else 5).toInt()
                    val b: ByteBuffer = rar.read() ?: break
                    assertArrayEquals("$name at $at", whole.copyOfRange(at, at + b.remaining()), ByteArray(b.remaining()).also(b::get))
                    at += b.limit()
                }
                assertEquals(null, rar.failure)
                assertEquals(whole.size, at)
            }
        }
    }

    /** Splits a RAR5 into two volumes at an awkward point, in the middle of an encrypted block, as WinRAR does. */
    @Test
    fun `an encrypted RAR5 in parts is joined correctly`() {
        val source = sample("Rar5.encrypted_filesOnly.rar").readBytes()
        val expected = sevenZip(sample("Rar5.encrypted_filesOnly.rar"), "test")
        var at = 8
        fun vint(): Long { var v = 0L; var s = 0; while (true) { val b = source[at++].toInt(); v = v or ((b and 0x7F).toLong() shl s); if (b and 0x80 == 0) return v; s += 7 } }
        fun ByteArrayOutputStream.vint(value: Long) { var r = value; while (r > 127) { write((r and 127 or 128).toInt()); r = r shr 7 }; write(r.toInt()) }
        fun block(type: Long, flags: Long, extra: Long?, data: Long?, rest: ByteArray): ByteArray {
            val inside = ByteArrayOutputStream().apply { vint(type); vint(flags); extra?.let { vint(it) }; data?.let { vint(it) }; write(rest) }.toByteArray()
            val sized = ByteArrayOutputStream().apply { vint(inside.size.toLong()); write(inside) }.toByteArray()
            return ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(CRC32().apply { update(sized) }.value.toInt()).array() + sized
        }
        fun main(volume: Int) = block(1, 0, null, null, if (volume == 0) byteArrayOf(1) else byteArrayOf(3, volume.toByte()))
        val first = ByteArrayOutputStream().apply { write(source, 0, 8); write(main(0)) }
        val second = ByteArrayOutputStream().apply { write(source, 0, 8); write(main(1)) }
        var split = false
        while (at < source.size) {
            val start = at
            at += 4
            val size = vint().toInt()
            val end = at + size
            val type = vint()
            val flags = vint()
            val extra = if (flags and 1 != 0L) vint() else null
            val data = if (flags and 2 != 0L) vint() else null
            val rest = source.copyOfRange(at, end)
            at = end + (data ?: 0).toInt()
            if (type != 2L) continue
            if (split || data!! < 100) { (if (split) second else first).write(source, start, at - start); continue }
            split = true
            val cut = (data / 2).toInt() / 16 * 16 + 7
            first.write(block(2, flags or 0x10, extra, cut.toLong(), rest)); first.write(source, end, cut)
            first.write(block(5, 0, null, null, byteArrayOf(1)))
            second.write(block(2, flags or 0x08, extra, data - cut, rest)); second.write(source, end + cut, data.toInt() - cut)
        }
        second.write(block(5, 0, null, null, byteArrayOf(0)))
        assertTrue(split)
        temp("x.part1.rar", first.toByteArray())
        val two = temp("x.part2.rar", second.toByteArray())
        assertEquals(expected, sevenZip(temp("junto.rar", decrypt(two, "test"))))
        two.delete()
        assertEquals("The second part is missing", R.string.err_archive_damaged, assertThrows(UserError::class.java) { decrypt(File(folder.root, "x.part1.rar"), "test") }.res)
    }

    /** With 28 characters or more, WinRAR computes the key differently. One is created like that and 7-Zip, which does not use our code, must open it. */
    @Test
    fun `long passwords of old RAR files also work`() {
        val text = "Canción de prueba. ".repeat(40).toByteArray()
        for (password in listOf("corta", "ñandú", "a".repeat(27), "b".repeat(28), "Una contraseña larguísima, con espacios y tildes, de más de sesenta letras")) {
            val salt = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8)
            val keys = RarCrypt.rar4Keys(password, salt)
            val locked = Cipher.getInstance("AES/CBC/NoPadding").apply { init(Cipher.ENCRYPT_MODE, SecretKeySpec(keys.key, "AES"), IvParameterSpec(keys.iv)) }
                .doFinal(text.copyOf((text.size + 15) / 16 * 16))
            fun ByteArray.sealed() = apply { val c = CRC32().also { it.update(this, 2, size - 2) }.value.toInt(); this[0] = c.toByte(); this[1] = (c shr 8).toByte() }
            val name = "nota.txt".toByteArray()
            val header = ByteBuffer.allocate(32 + name.size + 8).order(ByteOrder.LITTLE_ENDIAN).putShort(0).put(0x74).putShort(0x8404.toShort()).putShort((32 + name.size + 8).toShort())
                .putInt(locked.size).putInt(text.size).put(2).putInt(CRC32().apply { update(text) }.value.toInt()).putInt(0x5A21_0000).put(29).put(0x30).putShort(name.size.toShort()).putInt(0x20)
                .put(name).put(salt).array().sealed()
            val file = temp(
                "largo.rar",
                sample("Rar.Encrypted.rar").readBytes().copyOf(7) + byteArrayOf(0, 0, 0x73, 0, 0, 13, 0, 0, 0, 0, 0, 0, 0).sealed() + header + locked +
                    byteArrayOf(0, 0, 0x7B, 0, 0x40, 7, 0).sealed(),
            )
            val right = mapOf("nota.txt" to (text.size.toLong() to CRC32().apply { update(text) }.value))
            assertEquals(password, right, sevenZip(file, password))
            assertEquals(password, right, sevenZip(temp("largo-claro.rar", decrypt(file, password))))
        }
    }

    /** A 7z made by the real 7-Zip. [names]: also encrypt the file list. */
    private fun create(name: String, files: Map<String, ByteArray>, password: String, names: Boolean, solid: Boolean, level: Int = 5): File {
        val target = File(folder.root, name)
        val entries = files.entries.toList()
        open class Callback : IOutCreateCallback<IOutItem7z> {
            override fun getItemInformation(index: Int, factory: OutItemFactory<IOutItem7z>): IOutItem7z = factory.createOutItem().apply {
                dataSize = entries[index].value.size.toLong()
                propertyPath = entries[index].key
                propertyLastModificationTime = java.util.Date(1_700_000_000_000)
            }
            override fun getStream(index: Int): ISequentialInStream = ByteArrayStream(entries[index].value, true)
            override fun setOperationResult(ok: Boolean) = assertTrue(ok)
            override fun setTotal(total: Long) = Unit
            override fun setCompleted(complete: Long) = Unit
        }
        class Locked : Callback(), ICryptoGetTextPassword { override fun cryptoGetTextPassword() = password }
        RandomAccessFile(target, "rw").use { raf ->
            SevenZip.openOutArchive7z().use { out ->
                out.setLevel(level)
                out.setSolid(solid)
                out.setHeaderEncryption(names)
                out.createArchive(RandomAccessFileOutStream(raf), entries.size, if (password.isEmpty()) Callback() else Locked())
            }
        }
        return target
    }

    @Test
    fun `a password-protected 7z can be browsed, tested and extracted`() {
        val content = HashMap<String, ByteArray>()
        RandomAccessFile(sample("Rar5.encrypted_filesOnly.rar"), "r").use { raf ->
            SevenZip.openInArchive(null, RandomAccessFileInStream(raf), "test").use { archive ->
                archive.simpleInterface.archiveItems.filter { !it.isFolder }.forEach { item ->
                    val out = ByteArrayOutputStream()
                    item.extractSlow({ data -> out.write(data); data.size }, "test")
                    content[item.path] = out.toByteArray()
                }
            }
        }
        content["Canción ñ/vacío.txt"] = ByteArray(0)
        content["Canción ñ/letra.txt"] = "la la la ".repeat(5000).toByteArray()
        val password = "Contraseña 7z"
        var n = 0
        for (names in listOf(true, false)) for (solid in listOf(true, false)) for (level in listOf(0, 5, 9)) {
            val case = "nombres=$names sólido=$solid nivel=$level"
            val file = create("copia${n++}.7z", content, password, names, solid, level)
            assertTrue(case, Archives.needsPassword(file))
            assertEquals(case, content.keys, Archives.list(file, password).filter { !it.isDirectory }.map { it.path }.toSet())
            var read = 0L
            assertEquals(case, content.size, Archives.test(file, password) { read += it })
            assertTrue("$case: $read of ${file.length()}", read in file.length() * 9 / 10..file.length())
            val out = Archives.extract(file, folder.root, password)
            assertEquals(file.nameWithoutExtension, out.name)
            content.forEach { (path, data) -> assertArrayEquals("$case $path", data, File(out, path).readBytes()) }
            assertEquals(1_700_000_000_000, File(out, "Canción ñ/letra.txt").lastModified())
            val one = Archives.extract(file, folder.root, password, only = setOf("Canción ñ/letra.txt"))
            assertEquals(listOf("letra.txt"), one.walk().filter { it.isFile }.map { it.name }.toList())
            assertEquals(case, R.string.err_archive_wrong_password, assertThrows(UserError::class.java) { Archives.extract(file, folder.root, "equivocada") }.res)
        }
        assertEquals(R.string.err_archive_wrong_password, assertThrows(UserError::class.java) { Archives.test(sample("7Zip.encryptedFiles.7z"), "equivocada") { } }.res)
        assertTrue("No leftovers", folder.root.list()!!.none { it.endsWith(".parcial") })

        // In parts: partes.7z.001, partes.7z.002…
        File(folder.root, "copia1.7z").readBytes().toList().chunked(25_000).forEachIndexed { i, part -> temp("partes.7z.%03d".format(i + 1), part.toByteArray()) }
        assertTrue(Archives.needsPassword(File(folder.root, "partes.7z.002")))
        assertEquals(content.size, Archives.test(File(folder.root, "partes.7z.002"), password) { })

        assertFalse("Without a password, it goes through libarchive", Archives.needsPassword(create("libre.7z", content, "", names = false, solid = true)))
    }

    private fun Archives.test(file: File, password: String, onBytes: (Long) -> Unit) = test(file, password, { false }, onBytes)
}
