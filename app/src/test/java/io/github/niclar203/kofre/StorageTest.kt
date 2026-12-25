package io.github.niclar203.kofre

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import io.github.niclar203.kofre.core.Cleaner
import io.github.niclar203.kofre.core.tree
import io.github.niclar203.kofre.core.CancelledError
import io.github.niclar203.kofre.core.FileOps
import io.github.niclar203.kofre.core.MediaFile
import io.github.niclar203.kofre.core.MediaFinder
import io.github.niclar203.kofre.core.MediaKind
import io.github.niclar203.kofre.core.MediaLibrary
import io.github.niclar203.kofre.core.SortBy
import io.github.niclar203.kofre.core.StorageScan
import io.github.niclar203.kofre.core.Trash
import io.github.niclar203.kofre.core.UserError
import io.github.niclar203.kofre.core.Archives
import io.github.niclar203.kofre.core.Zip
import io.github.niclar203.kofre.ui.extraCopies
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.charset.Charset
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Trash, ZIP and duplicates: here a bug means losing the user's files. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class StorageTest {
    @get:Rule
    val temp = TemporaryFolder()
    private lateinit var root: File
    private val roots get() = listOf(root)
    private val day = 86_400_000L

    @Before
    fun preparar() { root = temp.newFolder("memoria") }

    private fun file(path: String, text: String = "contenido de $path") = File(root, path).apply { parentFile!!.mkdirs(); writeText(text) }

    // region Trash

    /** Like phones that, when asked what is in a folder, return everything twice. */
    private class Twice(path: String) : File(path) {
        override fun listFiles(): Array<File>? = super.listFiles()?.map { Twice(it.path) }?.let { (it + it).toTypedArray() }
        override fun list(): Array<String>? = super.list()?.let { it + it }
    }

    @Test
    fun `videos and songs that Android does not have in its index are found on disk`() {
        val video = file("VidMate/download/Canción ñ (1).mp4")
        file("VidMate/.nomedia", "")
        file("VidMate/download/portada.jpg"); file("VidMate/download/.a medias.mp4"); val empty = file("VidMate/download/vacío.mp4", "")
        file("VidMate/download/efecto.mp3"); file("Ringtones/tono.mp3")
        file("Android/data/otra.app/cache.mp4"); file("${Trash.DIR}/borrado.mp4"); file(".oculta/x.mkv")
        val sent = file("Android/media/chat/enviado.mp4")
        val inside = file("Serie.2026.mkv/capítulo.mkv")
        val song = file("Mis cosas/canción.mp3")
        val indexed = MediaFile(file("DCIM/Camera/v.mp4").path.replace("DCIM", "dcim"), MediaKind.VIDEO, 5, 1, durationMs = 9)

        val finder = MediaFinder { listOf(Twice(root.path)) }
        finder.setIndex(listOf(indexed))
        finder.quick(force = false)
        assertEquals("The quick one already gives the usual folders", listOf(video.path), finder.results.map { it.path })
        assertTrue(finder.full())
        val found = finder.results
        assertEquals("Only the missing ones", setOf(video, sent, inside, song).map { it.path }.toSet(), found.map { it.path }.toSet())
        assertEquals("Each one once", 4, found.size)
        assertEquals(video.length(), found.first { it.path == video.path }.size)
        assertEquals(5, MediaFinder.merge(listOf(indexed), found).size)

        // An empty file that grows does not change its folder's date, but it is not missed.
        empty.writeText("ya descargado")
        finder.quick(force = false)
        assertTrue(finder.results.any { it.path == empty.path })
        // Once Android indexes them they are no longer missing, and the index's data wins.
        val now = finder.results.map { it.copy(durationMs = 1_000) }
        assertEquals(now, MediaFinder.merge(now, found))
        finder.setIndex(now.drop(1) + indexed)
        assertEquals(listOf(now.first().path), finder.results.map { it.path })
        File(now.first().path).delete()
        finder.quick(force = false)
        assertEquals("Deleted files go away", 0, finder.results.size)
    }

    @Test
    fun `the quick search skips what has not changed and the full one carries on where it was left`() {
        val folder = file("Películas/a.mp4").parentFile!!
        val indexed = MediaFile(File(folder, "a.mp4").path, MediaKind.VIDEO, 5, 1)
        val finder = MediaFinder { roots }.apply { setIndex(listOf(indexed)); quick(force = false) }
        val date = folder.lastModified()
        file("Películas/b.mp4"); folder.setLastModified(date)
        finder.quick(force = false)
        assertEquals("Same date: it is not even opened", 0, finder.results.size)
        finder.quick(force = true)
        assertEquals("By hand it always looks", 1, finder.results.size)
        file("Películas/c.mp4"); folder.setLastModified(date + 5_000)
        finder.quick(force = false)
        assertEquals(2, finder.results.size)

        repeat(20) { file("Otros/$it/v$it.mp4") }
        var turns = 0
        assertFalse(finder.full { turns++ < 10 })
        assertTrue(finder.unfinished)
        val half = finder.results.size
        assertTrue("$half", half in 3..21)
        var told = 0
        assertTrue(finder.full(everyMs = 0, onFound = { told++ }))
        assertEquals("The rest, without starting again", 22, finder.results.size)
        assertEquals("They come out as they are found", 22 - half, told)
        assertFalse(finder.unfinished)
    }

    @Test
    fun `if Android repeats a folder everything comes out only once`() {
        file("Android/media/nota.txt")
        file("DCIM/Viaje/foto.jpg", "x".repeat(20_000))
        file("Descargas/app.apk")
        File(root, "Vacía/Otra").mkdirs()
        val twice = Twice(root.path)
        assertEquals("The simulation really repeats", 8, twice.listFiles()!!.size)

        val listed = FileOps.list(twice, showHidden = true, SortBy.NAME, descending = false)!!
        assertEquals(listOf("Android", "DCIM", "Descargas", "Vacía"), listed.map { it.name })
        assertEquals(1, listed.first().childCount)
        val found = twice.tree().map { it.path }.toList()
        assertEquals(root.walkTopDown().map { it.path }.toSet(), found.toSet())
        assertEquals("Nothing repeated when walking or searching", found.size, found.toSet().size)
        assertFalse(twice.tree { it.name != "DCIM" }.any { "DCIM" in it.path })
        assertEquals(1, twice.tree().take(1).count())

        assertEquals(3, StorageScan.analyze(listOf(twice)).files)
        assertEquals("A file is not a copy of itself", 0, StorageScan.duplicates(listOf(twice)).size)
        Cleaner.scan(listOf(twice)).run {
            assertEquals(listOf("app.apk"), apps.map { it.name })
            assertEquals(listOf("Vacía"), emptyFolders.map { it.name })
        }
        val total = FileOps.totalSize(listOf(root))
        assertEquals(total, FileOps.totalSize(listOf(twice)))
        val copy = FileOps.copy(Twice(File(root, "DCIM").path), File(root, "Descargas"))
        assertEquals(listOf("DCIM", "Viaje", "foto.jpg"), copy.walkTopDown().map { it.name }.toList())
        val zip = Zip.create(listOf(Twice(File(root, "Android").path)), root, "todo.zip")
        assertEquals(1, Zip.list(zip).count { !it.isDirectory })
    }

    @Test
    fun `deleting and restoring leaves everything as it was`() {
        val f = file("DCIM/ñandú 100%.jpg", "datos")
        val entry = Trash.put(f, roots)
        assertFalse(f.exists())
        assertEquals("ñandú 100%.jpg", entry.name)
        assertEquals(1, Trash.list(roots).size)
        assertEquals(f, Trash.restore(Trash.list(roots).single()))
        assertEquals("datos", f.readText())
        assertTrue(Trash.list(roots).isEmpty())
        assertEquals("No leftovers must remain", listOf(".nomedia"), File(root, Trash.DIR).list()!!.toList())
    }

    @Test
    fun `restoring does not overwrite a new file nor fail if the folder no longer exists`() {
        val f = file("Viaje/a.txt", "viejo")
        val first = Trash.put(f, roots)
        file("Viaje/a.txt", "nuevo")
        assertEquals("a (1).txt", Trash.restore(first).name)
        assertEquals("nuevo", File(root, "Viaje/a.txt").readText())

        val again = Trash.put(File(root, "Viaje/a.txt"), roots)
        File(root, "Viaje").deleteRecursively()
        assertEquals("nuevo", Trash.restore(again).readText())
    }

    @Test
    fun `two files with the same name coexist`() {
        Trash.put(file("a/x.mp4", "1"), roots)
        Trash.put(file("b/x.mp4", "2"), roots)
        val restored = Trash.list(roots).map { Trash.restore(it) }.associate { it.parentFile!!.name to it.readText() }
        assertEquals(mapOf("a" to "1", "b" to "2"), restored)
    }

    @Test
    fun `a whole folder goes and comes back`() {
        file("Fotos/2020/1.jpg", "uno")
        file("Fotos/2.jpg", "dos")
        val e = Trash.put(File(root, "Fotos"), roots)
        assertTrue(e.isDirectory)
        assertEquals(6L, e.size)
        Trash.restore(Trash.list(roots).single())
        assertEquals("uno", File(root, "Fotos/2020/1.jpg").readText())
    }

    @Test
    fun `only old items expire and a clock set back deletes nothing`() {
        val now = 1_800_000_000_000L
        Trash.put(file("vieja.txt"), roots, now - 31 * day)
        Trash.put(file("reciente.txt"), roots, now - 29 * day)
        assertEquals("With the clock in the past nothing expires", 0, Trash.purgeExpired(roots, 30, now - 400 * day))
        assertEquals("0 days means never", 0, Trash.purgeExpired(roots, 0, now))
        assertEquals(1, Trash.purgeExpired(roots, 30, now))
        assertEquals("reciente.txt", Trash.list(roots).single().name)
        assertEquals(1, Trash.daysLeft(Trash.list(roots).single(), 30, now))
    }

    @Test
    fun `if the details are lost the file can still be recovered`() {
        Trash.put(file("Documentos/tesis.pdf", "años de trabajo"), roots)
        File(root, Trash.DIR).listFiles()!!.filter { it.extension == "json" }.forEach { it.writeText("{roto") }
        val e = Trash.list(roots).single()
        assertEquals("años de trabajo", Trash.restore(e).readText())
    }

    @Test
    fun `it does not allow deleting a whole storage nor what is already in the trash`() {
        assertThrows(UserError::class.java) { Trash.put(root, roots) }
        val e = Trash.put(file("a.txt"), roots)
        assertThrows(UserError::class.java) { Trash.put(e.file, roots) }
        assertThrows(UserError::class.java) { Trash.put(File(temp.root, "fuera.txt").apply { writeText("x") }, roots) }
        assertTrue(File(temp.root, "fuera.txt").exists())
    }

    @Test
    fun `the trash does not appear in the file manager, not even when showing hidden files`() {
        Trash.put(file("a.txt"), roots)
        file(".oculto")
        assertEquals(listOf(".oculto"), FileOps.list(root, true, SortBy.NAME, false)!!.map { it.name })
    }

    @Test
    fun `each card uses its own trash`() {
        val sd = temp.newFolder("sd")
        val f = File(sd, "v.mp4").apply { writeText("x") }
        Trash.put(f, listOf(root, sd))
        assertTrue(File(sd, Trash.DIR).isDirectory)
        assertFalse(File(root, Trash.DIR).exists())
    }

    // endregion
    // region ZIP

    @Test
    fun `compressing and extracting keeps names, folders and content`() {
        file("Notas/año nuevo.txt", "feliz")
        file("Notas/sub/b.mp3", "música")
        File(root, "Notas/vacía").mkdirs()
        val zip = Zip.create(listOf(File(root, "Notas")), root, "copia")
        assertEquals("copia.zip", zip.name)
        val out = Zip.extract(zip, root)
        assertEquals("copia", out.name)
        assertEquals("feliz", File(out, "Notas/año nuevo.txt").readText())
        assertEquals("música", File(out, "Notas/sub/b.mp3").readText())
        assertTrue(File(out, "Notas/vacía").isDirectory)
        assertEquals("It does not overwrite a previous extraction", "copia (1)", Zip.extract(zip, root).name)
    }

    @Test
    fun `extracting keeps the original date of each file`() {
        val old = 1_500_000_000_000
        listOf("película.mkv", "foto.jpg").forEach { file("Bajado/$it", "x").setLastModified(old) }
        val out = File(Zip.extract(Zip.create(listOf(File(root, "Bajado")), root, "copia"), root), "Bajado")
        assertEquals(listOf(old, old), listOf("película.mkv", "foto.jpg").map { File(out, it).lastModified() })
    }

    @Test
    fun `a file goes where it arrived and a camera recording where it was recorded`() {
        fun arrival(path: String, taken: Long, added: Long) = MediaLibrary.arrivalOf("/storage/emulated/0/$path", taken, added, modified = 5)
        assertEquals(900, arrival("Download/Película/a.mp4", taken = 100, added = 900))
        assertEquals(900, arrival("Music/a.mp3", taken = 0, added = 900))
        assertEquals(900, arrival("DCIM/Viaje/a.mp4", taken = 100, added = 900))
        assertEquals(100, arrival("DCIM/Camera/a.mp4", taken = 100, added = 900))
        assertEquals(900, arrival("DCIM/Camera/a.mp4", taken = 0, added = 900))
        assertEquals("Without the index's date", 5, arrival("Download/a.mp4", taken = 100, added = 0))
    }

    /** Answers like Android's index, with a single video in it. */
    class FakeIndex : ContentProvider() {
        override fun onCreate() = true
        override fun query(uri: Uri, columns: Array<String>?, where: String?, args: Array<String>?, order: String?): Cursor =
            MatrixCursor(columns!!).apply {
                if ("video" in uri.path.orEmpty()) addRow(columns.map { row[it] })
            }
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, where: String?, args: Array<String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, where: String?, args: Array<String>?) = 0

        companion object {
            val row = mapOf<String, Any>("_data" to "/s/Download/a.mp4", "_size" to 7L, "date_modified" to 200L, "date_added" to 900L, "datetaken" to 100_000L)
        }
    }

    @Test
    fun `the three dates of the index are read separately`() {
        Robolectric.setupContentProvider(FakeIndex::class.java, "media")
        val video = MediaLibrary(ApplicationProvider.getApplicationContext()).load().single()
        assertEquals(listOf(100_000L, 200_000L, 900_000L), listOf(video.date, video.modified, video.arrived))
    }

    @Test
    fun `files with the same name do not overwrite each other inside the ZIP`() {
        val zip = Zip.create(listOf(file("a/foto.jpg", "1"), file("b/foto.jpg", "2"), file("c/FOTO.jpg", "3")), root, "z.zip")
        val out = Zip.extract(zip, root)
        assertEquals(setOf("1", "2", "3"), out.listFiles()!!.map { it.readText() }.toSet())
    }

    private fun rawZip(name: String, charset: Charset = Charsets.UTF_8, vararg entries: String): File = File(root, name).apply {
        ZipOutputStream(outputStream(), charset).use { z -> entries.forEach { z.putNextEntry(ZipEntry(it)); z.write("x".toByteArray()); z.closeEntry() } }
    }

    @Test
    fun `a malicious ZIP does not write outside its folder`() {
        val zip = rawZip("malo.zip", entries = arrayOf("bien.txt", "../../escapado.txt"))
        assertThrows(Exception::class.java) { Zip.extract(zip, root) }
        assertFalse(File(root.parentFile, "escapado.txt").exists())
        assertFalse(File(root, "escapado.txt").exists())
        assertEquals("It leaves no half-written leftovers", listOf("malo.zip"), root.list()!!.toList())
    }

    @Test
    fun `opens old Windows ZIP files and cleans impossible names`() {
        val old = rawZip("viejo.zip", Charset.forName("IBM437"), "canción.txt")
        assertEquals(1, Zip.extract(old, root).listFiles()!!.size)
        val odd = rawZip("raro.zip", entries = arrayOf("hora 10:30?.txt", "carpeta\\dentro.txt"))
        val out = Zip.extract(odd, root)
        assertTrue(File(out, "hora 10_30_.txt").exists())
        assertTrue(File(out, "carpeta/dentro.txt").exists())
    }

    @Test
    fun `a broken or cancelled ZIP warns and leaves no leftovers`() {
        val broken = file("roto.zip", "esto no es un zip")
        assertThrows(UserError::class.java) { Zip.extract(broken, root) }
        val good = rawZip("bueno.zip", entries = arrayOf("a", "b"))
        assertThrows(CancelledError::class.java) { Zip.extract(good, root, isCancelled = { true }) }
        assertThrows(CancelledError::class.java) { Zip.create(listOf(good), root, "otro", isCancelled = { true }) }
        assertEquals(setOf("roto.zip", "bueno.zip"), root.list()!!.toSet())
    }

    // endregion
    // region RAR, 7z and others. The extraction itself is native code and can only be tested on a phone.

    @Test
    fun `recognises archives and strips their whole extension`() {
        mapOf(
            "copia.zip" to "copia", "Serie T1.RAR" to "Serie T1", "copia.tar.gz" to "copia", "copia.tgz" to "copia", "v1.2.7z" to "v1.2",
            "copia.part01.rar" to "copia", "copia.r00" to "copia", "copia.7z.001" to "copia", "copia.tar.xz.001" to "copia", "notas.txt.gz" to "notas.txt",
        ).forEach { (name, base) ->
            assertTrue(name, Archives.isArchive(name))
            assertEquals(base, Archives.baseName(name))
        }
        listOf("foto.jpg", "video.mp4.001", "libro.epub", "app.apk", "rar", "informe.2024").forEach { assertFalse(it, Archives.isArchive(it)) }
    }

    @Test
    fun `joins the parts in order even if another one is tapped, and warns if one is missing`() {
        fun names(touched: File) = Archives.parts(touched).map { it.name }
        (1..11).forEach { file("a/copia.part$it.rar", "x") }
        assertEquals((1..11).map { "copia.part$it.rar" }, names(File(root, "a/copia.part3.rar")))
        listOf("viejo.rar", "viejo.r00", "viejo.r01").forEach { file("b/$it", "x") }
        assertEquals(listOf("viejo.rar", "viejo.r00", "viejo.r01"), names(File(root, "b/viejo.r01")))
        listOf("c.7z.001", "c.7z.002").forEach { file("c/$it", "x") }
        assertEquals(listOf("c.7z.001", "c.7z.002"), names(File(root, "c/c.7z.002")))
        assertEquals(listOf("solo.rar"), names(file("d/solo.rar", "x")))
        File(root, "a/copia.part2.rar").delete()
        val missing = assertThrows(UserError::class.java) { Archives.parts(File(root, "a/copia.part3.rar")) }
        assertEquals("copia.part2.rar", missing.args.single())
    }

    @Test
    fun `knows whether a ZIP has a password and plain ones work as before`() {
        val plain = rawZip("normal.zip", entries = arrayOf("carpeta/", "carpeta/a.txt", "b.txt"))
        assertFalse(Archives.needsPassword(plain))
        // Only the last file is encrypted: the index has to be checked, not the beginning.
        val bytes = plain.readBytes()
        val last = (0..bytes.size - 4).last { bytes[it].toInt() == 'P'.code && bytes[it + 1].toInt() == 'K'.code && bytes[it + 2].toInt() == 1 && bytes[it + 3].toInt() == 2 }
        val locked = File(root, "clave.zip").apply { writeBytes(bytes.also { it[last + 8] = (it[last + 8].toInt() or 1).toByte() }) }
        assertTrue(Archives.needsPassword(locked))
        assertEquals(R.string.err_zip_password, assertThrows(UserError::class.java) { Archives.extract(locked, root) }.res)
        assertFalse(Archives.needsPassword(file("roto.zip", "no es un zip")))

        var read = 0L
        val out = Archives.extract(plain, root) { read += it }
        assertEquals("normal", out.name)
        assertTrue(File(out, "carpeta/a.txt").isFile)
        assertTrue("Progress does not go past the total", read <= Archives.totalSize(plain))
    }

    @Test
    fun `understands old Windows names`() {
        assertEquals("canción", Archives.decode("canción".toByteArray()))
        assertEquals("canción", Archives.decode("canción".toByteArray(Charset.forName("IBM437"))))
    }

    // endregion
    // region Duplicates and storage

    @Test
    fun `finds exact copies and does not confuse similar ones`() {
        val big = ByteArray(300_000) { (it % 251).toByte() }
        fun bin(path: String, bytes: ByteArray, time: Long) = File(root, path).apply { parentFile!!.mkdirs(); writeBytes(bytes); setLastModified(time) }
        bin("DCIM/original.jpg", big, 1_000_000)
        bin("WhatsApp/copia.jpg", big, 2_000_000)
        bin("Download/copia (1).jpg", big, 3_000_000)
        // Same size, same start and same end: only one byte in the middle differs.
        bin("parecida.jpg", big.copyOf().also { it[150_000] = 99 }, 4_000_000)
        bin(".oculta/copia.jpg", big, 5_000_000)
        file("chico1.txt", "igual"); file("chico2.txt", "igual")

        val group = StorageScan.duplicates(roots).single()
        assertEquals(listOf("original.jpg", "copia.jpg", "copia (1).jpg"), group.files.map { it.name })
        assertEquals(600_000L, group.wasted)
        assertFalse("The oldest one is kept", group.files.first().path in extraCopies(listOf(group)))
        assertEquals(2, extraCopies(listOf(group)).size)
    }

    @Test
    fun `the analysis counts by type and ignores the trash`() {
        File(root, "v.mp4").writeBytes(ByteArray(5000))
        File(root, "m.mp3").writeBytes(ByteArray(3000))
        Trash.put(File(root, "x.mp4").apply { writeBytes(ByteArray(9000)) }, roots)
        val report = StorageScan.analyze(roots)
        assertEquals(5000L, report.byKind[MediaKind.VIDEO])
        assertEquals(3000L, report.byKind[MediaKind.AUDIO])
        assertNull(report.byKind[MediaKind.IMAGE])
        assertEquals(listOf("v.mp4", "m.mp3"), report.largest.map { it.name })
        assertThrows(CancelledError::class.java) { StorageScan.analyze(roots, { true }) }
    }

    // endregion
}
