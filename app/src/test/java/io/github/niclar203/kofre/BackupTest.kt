package io.github.niclar203.kofre

import android.app.Application
import android.app.NotificationManager
import android.content.Intent
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import io.github.niclar203.kofre.core.Backup
import io.github.niclar203.kofre.core.Bookmark
import io.github.niclar203.kofre.core.Collections
import io.github.niclar203.kofre.core.FileOps
import io.github.niclar203.kofre.core.MediaLibrary
import io.github.niclar203.kofre.core.OnConflict
import io.github.niclar203.kofre.core.Palette
import io.github.niclar203.kofre.core.Settings
import io.github.niclar203.kofre.core.Trash
import io.github.niclar203.kofre.core.UserError
import io.github.niclar203.kofre.core.Vault
import io.github.niclar203.kofre.core.VaultBackup
import io.github.niclar203.kofre.core.WatchHistory
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.random.Random

/** Backups, files that already exist and background operations: here a bug means losing something. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "es")
class BackupTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private lateinit var root: File

    @Before
    fun preparar() {
        Settings.reset(); Collections.reset(); WatchHistory.reset(); Vault.reset()
        root = MediaLibrary.storageRoots(app).first().apply { deleteRecursively(); mkdirs() }
    }

    private fun file(path: String, text: String) = File(root, path).apply { parentFile!!.mkdirs(); writeText(text) }
    private fun tree(dir: File) = dir.walkTopDown().filter { it.isFile }.associate { it.relativeTo(dir).path to it.readText() }

    // region Backup

    @Test
    fun `the backup restores settings, playlists and positions on another phone`() {
        val old = listOf(File("/storage/emulated/0"), File("/storage/AAAA-1111"))
        Settings.get(app).update { it.copy(palette = Palette.POSTER, skipSeconds = 30, hiddenFolders = setOf("/storage/emulated/0/WhatsApp"), outputDir = "/no/existe", equalizer = it.equalizer.copy(enabled = true, preamp = -2.5f)) }
        Collections.get(app).apply { setFavorite(listOf("/storage/AAAA-1111/a.mp3", "/storage/emulated/0/b.jpg"), true); createPlaylist("Viaje", listOf("/storage/AAAA-1111/a.mp3")) }
        WatchHistory.get(app).save("/storage/emulated/0/peli.mkv", 600_000, 5_400_000, now = 1_000)
        val text = Backup.write(app, old)

        // Another phone, which already has things of its own.
        listOf("ajustes", "posiciones").forEach { app.getSharedPreferences(it, 0).edit().clear().commit() }
        File(app.filesDir, "colecciones.json").delete()
        Settings.reset(); Collections.reset(); WatchHistory.reset()
        Collections.get(app).apply { createPlaylist("Viaje", listOf("/storage/emulated/0/otra.mp3")); createPlaylist("Mía"); setFavorite(listOf("/mio.jpg"), true) }
        WatchHistory.get(app).save("/storage/emulated/0/peli.mkv", 900_000, 5_400_000, now = 2_000)

        Backup.apply(app, Backup.read(text.toByteArray(), listOf(File("/storage/emulated/0"), File("/storage/BBBB-2222"))))
        val s = Settings.get(app).value
        assertEquals(Triple(Palette.POSTER, 30, setOf("/storage/emulated/0/WhatsApp")), Triple(s.palette, s.skipSeconds, s.hiddenFolders))
        assertEquals(true to -2.5f, s.equalizer.enabled to s.equalizer.preamp)
        assertEquals("A folder that does not exist here is no use", "", s.outputDir)
        val c = Collections.get(app).state.value
        assertEquals(setOf("/mio.jpg", "/storage/BBBB-2222/a.mp3", "/storage/emulated/0/b.jpg"), c.favorites)
        assertEquals(mapOf("Viaje" to listOf("/storage/emulated/0/otra.mp3", "/storage/BBBB-2222/a.mp3"), "Mía" to emptyList()), c.playlists.associate { it.name to it.paths })
        assertEquals(c.playlists.size, c.playlists.map { it.id }.toSet().size)
        assertEquals("The most recently watched wins", 900_000, WatchHistory.get(app).position("/storage/emulated/0/peli.mkv"))

        // And what was restored stays saved, not only in memory.
        Settings.reset(); Collections.reset(); WatchHistory.reset()
        assertEquals(Palette.POSTER, Settings.get(app).value.palette)
        assertEquals(c, Collections.get(app).state.value)
        assertEquals(900_000, WatchHistory.get(app).position("/storage/emulated/0/peli.mkv"))
    }

    @Test
    fun `an arbitrary file does not pass for a backup`() {
        listOf("", "hola", "{}", """{"app":"otra"}""", """{"app":"kofre"}""").forEach {
            assertEquals(it, R.string.err_backup_invalid, assertThrows(UserError::class.java) { Backup.read(it.toByteArray(), listOf(root)) }.res)
        }
    }

    // endregion
    // region Long audios and bookmarks

    @Test
    fun `long audios are remembered and bookmarks follow the file`() {
        val minute = 60_000L
        assertFalse("A song always starts from the beginning", WatchHistory.shouldResumeAudio(2 * minute, 4 * minute))
        assertTrue("20 minutes from the end of a ten-hour book there is still some left", WatchHistory.shouldResumeAudio(580 * minute, 600 * minute))
        assertFalse(WatchHistory.shouldResumeAudio(600 * minute - 10_000, 600 * minute))
        val book = file("Libros/uno.mp3", "x")
        WatchHistory.audio(app).save(book.path, 30 * minute, 60 * minute, now = 5)
        assertEquals("It is not mixed with the videos", 0, WatchHistory.get(app).position(book.path))
        val c = Collections.get(app)
        c.addBookmark(book.path, 90_000); c.addBookmark(book.path, 30_000); c.addBookmark(book.path, 90_000)
        c.noteBookmark(book.path, 90_000, " La parte buena ")
        assertEquals(listOf(Bookmark(30_000), Bookmark(90_000, "La parte buena")), c.state.value.bookmarks[book.path])
        io.github.niclar203.kofre.core.PathRefs.moved(app, File(root, "Libros"), File(root, "Audiolibros"))
        val moved = File(root, "Audiolibros/uno.mp3").path
        assertEquals(30 * minute, WatchHistory.audio(app).position(moved))
        assertEquals(setOf(moved), c.state.value.bookmarks.keys)

        val text = Backup.write(app, listOf(root))
        c.removeBookmark(moved, 30_000); c.removeBookmark(moved, 90_000); WatchHistory.audio(app).clear()
        assertTrue(c.state.value.bookmarks.isEmpty())
        Backup.apply(app, Backup.read(text.toByteArray(), listOf(root)))
        Collections.reset(); WatchHistory.reset()
        assertEquals(2, Collections.get(app).state.value.bookmarks[moved]?.size)
        assertEquals(30 * minute, WatchHistory.audio(app).position(moved))
    }

    // endregion
    // region Receiving from other apps

    @Test
    fun `saves what was shared with a valid name and without overwriting anything`() {
        val resolver = app.contentResolver
        val uri = android.net.Uri.parse("content://otra.app/cosas/Video 1.mp4")
        shadowOf(resolver).registerInputStream(uri, "datos".byteInputStream())
        val items = io.github.niclar203.kofre.core.Incoming.read(resolver, listOf(uri, uri, android.net.Uri.fromFile(File(app.filesDir, "privado/x.jpg"))), "Archivo")
        assertEquals("Only content://, and without repeats", listOf("Video 1.mp4"), items.map { it.name })
        val dir = File(root, "Download/Recibidos")
        file("Download/Recibidos/Video 1.mp4", "ya estaba")
        val saved = io.github.niclar203.kofre.core.Incoming.save(resolver, items.single(), dir)
        assertEquals("Video 1 (1).mp4" to "datos", saved.name to saved.readText())
        assertEquals("ya estaba", File(dir, "Video 1.mp4").readText())
        fun clean(raw: String?, mime: String? = null) = io.github.niclar203.kofre.core.Incoming.cleanName(raw, mime, "Archivo 1")
        assertEquals("passwd", clean("../../etc/passwd"))
        assertEquals("a_b_.jpg", clean("a:b?.jpg"))
        assertEquals("oculto.txt", clean(".oculto.txt"))
        assertEquals("Archivo 1", clean(".."))
        assertEquals("Archivo 1", clean(null))
    }

    // endregion
    // region Encrypted backup

    private fun fillVault(sizes: List<Int>): Map<String, ByteArray> = sizes.withIndex().associate { (i, size) ->
        val bytes = Random(i).nextBytes(size)
        Vault.get(app).add(File(root, "secreto $i ñ.jpg").apply { writeBytes(bytes); setLastModified(1_700_000_000_000 + i * 1000) })
        "secreto $i ñ.jpg" to bytes
    }

    private fun emptyVault() = File(app.filesDir, "privado").deleteRecursively()
    private fun vaultContent() = Vault.get(app).list().associate { it.name to it.file.readBytes() }
    private fun export(password: String) = ByteArrayOutputStream().also { VaultBackup.write(Vault.get(app).list(), it, password) }.toByteArray()

    @Test
    fun `the encrypted backup restores everything unchanged and without duplicates`() {
        // Sizes around the 1 MB block, where mistakes are easiest.
        val mb = 1024 * 1024
        val original = fillVault(listOf(0, 1, mb - 1, mb, mb + 1, 2 * mb + 12_345))
        val before = Vault.get(app).list().associate { it.name to Triple(it.original, it.addedAt, it.file.lastModified()) }
        val copy = export("clave larga ñ")
        assertFalse("Not even the name can be seen", String(copy, Charsets.ISO_8859_1).contains("secreto"))
        assertEquals("They are all there already", 0, VaultBackup.read(copy.inputStream(), "clave larga ñ", Vault.get(app)))

        emptyVault()
        var read = 0L
        assertEquals(6, VaultBackup.read(copy.inputStream(), "clave larga ñ", Vault.get(app)) { read += it })
        assertEquals(copy.size.toLong(), read)
        val now = vaultContent()
        assertEquals(original.keys, now.keys)
        original.forEach { (name, bytes) -> assertArrayEquals(name, bytes, now[name]) }
        assertEquals(before, Vault.get(app).list().associate { it.name to Triple(it.original, it.addedAt, it.file.lastModified()) })
    }

    private fun VaultBackup.read(input: java.io.InputStream, password: String, vault: Vault, onBytes: (Long) -> Unit) = read(input, password, vault, { false }, onBytes)

    @Test
    fun `a wrong key or a tampered backup is detected`() {
        fillVault(listOf(10, 1_500_000, 900_000))
        val copy = export("correcta1")
        emptyVault()
        fun problem(bytes: ByteArray, password: String = "correcta1") = assertThrows(UserError::class.java) { VaultBackup.read(bytes.inputStream(), password, Vault.get(app)) }.res
        assertEquals(R.string.err_vault_backup_password, problem(copy, "Correcta1"))
        assertTrue("With the wrong key nothing gets in", Vault.get(app).list().isEmpty())
        assertEquals(R.string.err_vault_backup_invalid, problem("esto no es una copia de la carpeta privada, es texto".toByteArray()))
        assertEquals(R.string.err_vault_backup_invalid, problem(ByteArray(0)))
        assertEquals(R.string.err_vault_backup_damaged, problem(copy.copyOf(copy.size - 1)))
        // Cut right between two blocks: each one is fine on its own, but the end is missing.
        val block = 1024 * 1024 + 16
        val cut = copy.copyOf(38 + block)
        assertEquals("With a single block it cannot be told apart from a wrong key", R.string.err_vault_backup_password, problem(cut))
        assertEquals(R.string.err_vault_backup_damaged, problem(copy.copyOf(38 + 2 * block)))
        assertEquals(R.string.err_vault_backup_damaged, problem(copy.clone().also { it[copy.size - 5] = (it[copy.size - 5] + 1).toByte() }))
        assertTrue("No half-written files are left", File(app.filesDir, "privado").walkTopDown().none { it.name.endsWith(".parcial") })
    }

    // endregion
    // region Files that already exist

    private fun place(source: File, dest: File, move: Boolean, vararg choices: Pair<String, OnConflict>): List<File> {
        val map = choices.toMap()
        return FileOps.place(source, dest, move, listOf(root), { map[it.relativeTo(root).path] ?: OnConflict.KEEP_BOTH })
    }

    @Test
    fun `replacing sends the old one to the trash`() {
        file("a/x.txt", "nuevo"); file("b/x.txt", "viejo")
        place(File(root, "a/x.txt"), File(root, "b"), move = false, "a/x.txt" to OnConflict.REPLACE)
        assertEquals(mapOf("x.txt" to "nuevo"), tree(File(root, "b")))
        assertEquals("viejo", Trash.list(listOf(root)).single().file.readText())
        assertTrue(File(root, "a/x.txt").exists())
    }

    @Test
    fun `skipping touches nothing and keeping both numbers them`() {
        file("a/x.txt", "nuevo"); file("b/x.txt", "viejo")
        place(File(root, "a/x.txt"), File(root, "b"), move = true, "a/x.txt" to OnConflict.SKIP)
        assertEquals("nuevo" to "viejo", File(root, "a/x.txt").readText() to File(root, "b/x.txt").readText())
        place(File(root, "a/x.txt"), File(root, "b"), move = true, "a/x.txt" to OnConflict.KEEP_BOTH)
        assertEquals(mapOf("x.txt" to "viejo", "x (1).txt" to "nuevo"), tree(File(root, "b")))
        assertFalse(File(root, "a/x.txt").exists())
        assertTrue(Trash.list(listOf(root)).isEmpty())
    }

    @Test
    fun `merging folders respects the choice for each file`() {
        file("a/V/igual.txt", "n1"); file("a/V/salta.txt", "n2"); file("a/V/sub/otro.txt", "n3"); file("a/V/nuevo.txt", "n4")
        file("b/V/igual.txt", "v1"); file("b/V/salta.txt", "v2"); file("b/V/sub/otro.txt", "v3"); file("b/V/propio.txt", "v4")
        place(
            File(root, "a/V"), File(root, "b"), move = true, "a/V" to OnConflict.REPLACE, "a/V/sub" to OnConflict.REPLACE,
            "a/V/igual.txt" to OnConflict.REPLACE, "a/V/salta.txt" to OnConflict.SKIP,
        )
        assertEquals(mapOf("igual.txt" to "n1", "salta.txt" to "v2", "sub/otro.txt" to "v3", "sub/otro (1).txt" to "n3", "nuevo.txt" to "n4", "propio.txt" to "v4"), tree(File(root, "b/V")))
        assertEquals("What was skipped stays in place", mapOf("salta.txt" to "n2"), tree(File(root, "a/V")))
        assertEquals(listOf("v1"), Trash.list(listOf(root)).map { it.file.readText() })
    }

    @Test
    fun `duplicating in the same folder is not a clash and moving something into itself deletes nothing`() {
        val f = file("a/x.txt", "1")
        assertFalse(FileOps.isConflict(f, f.parentFile!!))
        place(f, f.parentFile!!, move = false)
        assertEquals(mapOf("x.txt" to "1", "x (1).txt" to "1"), tree(File(root, "a")))
        // /c/c next to /c: replacing would send to the trash exactly what is being moved.
        file("c/c/dentro.txt", "2")
        assertFalse(FileOps.isConflict(File(root, "c/c"), root))
        place(File(root, "c/c"), root, move = true)
        assertEquals("2", File(root, "c (1)/dentro.txt").readText())
        assertThrows(UserError::class.java) { place(File(root, "a"), File(root, "a"), move = true) }
        assertEquals(2, tree(File(root, "a")).size)
    }

    private fun waitFor(what: String, condition: () -> Boolean) {
        val limit = System.currentTimeMillis() + 10_000
        while (!condition()) {
            // The service's pauses run on the simulated clock: it has to be moved forward.
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))
            if (System.currentTimeMillis() > limit) throw AssertionError("No llegó: $what")
            Thread.sleep(10)
        }
    }

    @Test
    fun `pasting asks once per clash, also inside folders`() {
        file("a/V/1.txt", "n"); file("a/V/2.txt", "n"); file("a/suelto.txt", "n")
        file("b/V/1.txt", "v"); file("b/V/2.txt", "v"); file("b/suelto.txt", "v")
        val vm = FilesViewModel(app)
        fun copyAll() {
            vm.open(File(root, "a")); waitFor("carpeta") { vm.state.value.entries.size == 2 }
            vm.selectAll(); vm.toClipboard(move = false); vm.open(File(root, "b")); vm.paste()
        }
        copyAll()
        waitFor("pregunta por la carpeta") { vm.state.value.conflict?.folders == true }
        vm.answerConflict(null)
        waitFor("cancelado") { vm.state.value.conflict == null }
        assertNotNull("Cancelling leaves the clipboard as it was", vm.state.value.clipboard)
        assertEquals("v", File(root, "b/suelto.txt").readText())

        vm.paste()
        waitFor("carpeta otra vez") { vm.state.value.conflict?.folders == true }
        vm.answerConflict(OnConflict.REPLACE)
        waitFor("primero de dentro") { vm.state.value.conflict?.incoming?.name?.endsWith(".txt") == true }
        vm.answerConflict(OnConflict.REPLACE, forAll = true)
        waitFor("copiado") { vm.state.value.clipboard == null && FileTasks.current.value == null && File(root, "b/suelto.txt").readText() == "n" }
        assertNull(vm.state.value.conflict)
        assertEquals(mapOf("V/1.txt" to "n", "V/2.txt" to "n", "suelto.txt" to "n"), tree(File(root, "b")))
        assertEquals(3, Trash.list(listOf(root)).size)
    }

    @Test
    fun `selecting by name, renaming with numbers and undoing`() {
        listOf("audiollamada b.mp3", "audiollamada a.mp3", "otra.mp3").forEach { file("g/$it", it) }
        Collections.get(app).setFavorite(listOf(File(root, "g/audiollamada b.mp3").path), true)
        val vm = FilesViewModel(app)
        vm.open(File(root, "g")); waitFor("carpeta") { vm.state.value.entries.size == 3 }
        vm.select(io.github.niclar203.kofre.core.FilePattern("audiollamada"), add = false)
        assertEquals(2, vm.state.value.selection.size)
        vm.renameNumbered(vm.state.value.selected, io.github.niclar203.kofre.core.Numbering("audiolibro"))
        waitFor("aviso") { vm.state.value.notice?.renamed?.size == 2 }
        assertEquals(mapOf("audiolibro 1.mp3" to "audiollamada a.mp3", "audiolibro 2.mp3" to "audiollamada b.mp3", "otra.mp3" to "otra.mp3"), tree(File(root, "g")))
        assertEquals("The favorite follows the file", setOf(File(root, "g/audiolibro 2.mp3").path), Collections.get(app).state.value.favorites)
        val pairs = vm.state.value.notice!!.renamed
        vm.consumeNotice(); vm.undoRename(pairs)
        waitFor("deshecho") { FileTasks.current.value == null && File(root, "g/audiollamada a.mp3").exists() && File(root, "g/audiollamada b.mp3").exists() }
        assertEquals(setOf(File(root, "g/audiollamada b.mp3").path), Collections.get(app).state.value.favorites)
    }

    // endregion
    // region Background

    @Test
    fun `an operation carries on without a screen and reports when it finishes`() {
        val gate = CompletableDeferred<Unit>()
        AppVisibility.visible = false
        val task = FileTasks.start(app, R.string.op_copying, long = true, { io.github.niclar203.kofre.core.UiText.Res(R.string.zip_done) }) { report -> report(0.5f); gate.await(); emptyList() }
        assertNotNull(task)
        assertNull("Only one at a time", FileTasks.start(app, R.string.op_copying, long = true) { emptyList() })
        assertEquals(FileTaskService::class.java.name, shadowOf(app).nextStartedService.component?.className)

        val service = Robolectric.buildService(FileTaskService::class.java, Intent(app, FileTaskService::class.java)).create().startCommand(0, 1)
        val shown = shadowOf(app.getSystemService(NotificationManager::class.java))
        waitFor("avance") { shown.getNotification(51)?.extras?.getString("android.text") == "50 %" }
        // Another screen opened later sees the operation that was already running.
        val vm = FilesViewModel(app)
        waitFor("se ve en la app") { vm.state.value.operation?.progress == 0.5f }

        gate.complete(Unit)
        waitFor("aviso final") { shown.getNotification(52) != null }
        assertEquals("ZIP creado", shown.getNotification(52).extras.getString("android.text"))
        assertTrue(shadowOf(service.get()).isStoppedBySelf)
        waitFor("se quita de la app") { vm.state.value.operation == null }
        service.destroy()
    }

    // endregion
}
