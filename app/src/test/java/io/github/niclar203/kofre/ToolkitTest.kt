package io.github.niclar203.kofre

import io.github.niclar203.kofre.convert.AudioFormat
import io.github.niclar203.kofre.convert.AudioTrackInfo
import io.github.niclar203.kofre.convert.CompressPreset
import io.github.niclar203.kofre.convert.ConvertManager
import io.github.niclar203.kofre.convert.ConvertOptions
import io.github.niclar203.kofre.convert.ConvertTask
import io.github.niclar203.kofre.core.Cleaner
import io.github.niclar203.kofre.core.SpaceCheck
import io.github.niclar203.kofre.convert.FrameGrabber
import io.github.niclar203.kofre.convert.RepairMode
import io.github.niclar203.kofre.convert.VideoCut
import io.github.niclar203.kofre.convert.SourceInfo
import io.github.niclar203.kofre.convert.VideoRepair
import io.github.niclar203.kofre.core.Archives
import io.github.niclar203.kofre.core.BulkRename
import io.github.niclar203.kofre.core.FileEntry
import io.github.niclar203.kofre.core.FileGroup
import io.github.niclar203.kofre.core.FileOps
import io.github.niclar203.kofre.core.DateFilter
import io.github.niclar203.kofre.core.MediaFile
import io.github.niclar203.kofre.core.MediaKind
import io.github.niclar203.kofre.core.SearchFilter
import io.github.niclar203.kofre.core.SizeFilter
import io.github.niclar203.kofre.core.FilePattern
import io.github.niclar203.kofre.core.NameMatch
import io.github.niclar203.kofre.core.NumberOrder
import io.github.niclar203.kofre.core.Numbering
import io.github.niclar203.kofre.core.SubtitleEncoding
import io.github.niclar203.kofre.core.Subtitles
import io.github.niclar203.kofre.core.UserError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.charset.Charset
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Selecting and renaming several, looking inside archives, repairing videos and subtitles with garbled characters. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class ToolkitTest {
    @get:Rule
    val temp = TemporaryFolder()
    private lateinit var root: File

    @Before
    fun preparar() { root = temp.newFolder("memoria") }

    private fun file(path: String, text: String = path) = File(root, path).apply { parentFile!!.mkdirs(); writeText(text) }
    private fun entry(name: String, folder: Boolean = false) = FileEntry(File("/s/$name"), folder, 1, 0, if (folder) 1 else null)
    private fun names() = root.list()!!.sorted()
    private fun contents() = root.listFiles()!!.associate { it.name to it.readText() }

    // region Select

    @Test
    fun `selects by name, by type or by both`() {
        val all = listOf(
            entry("Audio_llamada 001.mp3"), entry("AUDIOLLAMADA 2.m4a"), entry("audiollamada notas.txt"), entry("Canción 2.mp3"), entry("foto.jpg"), entry("copia.rar"),
            entry("app.apk"), entry("raro.xyz"), entry("audiollamadas", folder = true), entry("libro.pdf"),
        )
        fun pick(p: FilePattern) = all.filter(p::matches).map { it.name }
        assertEquals(listOf("Audio_llamada 001.mp3", "AUDIOLLAMADA 2.m4a", "audiollamada notas.txt", "audiollamadas"), pick(FilePattern("audiollamada")))
        assertEquals(listOf("Audio_llamada 001.mp3", "AUDIOLLAMADA 2.m4a"), pick(FilePattern("audio llamada", groups = setOf(FileGroup.AUDIO))))
        assertEquals(listOf("Audio_llamada 001.mp3"), pick(FilePattern("audiollamada", extensions = setOf("mp3"))))
        assertEquals("Types add up together", listOf("Audio_llamada 001.mp3", "Canción 2.mp3", "foto.jpg"), pick(FilePattern(groups = setOf(FileGroup.IMAGE), extensions = setOf("mp3"))))
        assertEquals("Ends in, not counting the extension", listOf("AUDIOLLAMADA 2.m4a", "Canción 2.mp3"), pick(FilePattern("2", NameMatch.ENDS)))
        assertEquals(listOf("Canción 2.mp3"), pick(FilePattern("cancion", NameMatch.STARTS)))
        assertEquals(emptyList<String>(), pick(FilePattern("  ")))
        assertEquals(listOf("Audio_llamada 001.mp3"), pick(FilePattern("_")))
        assertEquals(
            listOf("ARCHIVE", "APP", "OTHER", "FOLDER", "DOCUMENT"),
            listOf("copia.rar", "app.apk", "raro.xyz", "audiollamadas", "libro.pdf").map { n -> FileGroup.of(all.first { it.name == n }).name },
        )
    }

    @Test
    fun `search filters combine`() {
        val now = java.util.Calendar.getInstance().apply { set(2026, 5, 15, 12, 0, 0) }.timeInMillis
        val day = 86_400_000L
        val mb = 1024L * 1024
        fun media(name: String, kind: MediaKind, size: Long, ago: Long) = MediaFile("/s/$name", kind, size, now - ago * day)
        val all = listOf(
            media("grande nuevo.mp4", MediaKind.VIDEO, 900 * mb, 3), media("grande viejo.mp4", MediaKind.VIDEO, 2000 * mb, 500), media("enero.mp4", MediaKind.VIDEO, 600 * mb, 150),
            media("chico.mp4", MediaKind.VIDEO, 5 * mb, 0), media("foto.jpg", MediaKind.IMAGE, 700 * mb, 1), media("icono.png", MediaKind.IMAGE, 2000, 20),
        )
        fun pick(f: SearchFilter) = f.Ready(now).let { r -> f.sort(all.filter(r::matches), { it.size }, { it.date }) }.map { it.name.substringBefore('.') }
        assertEquals("Videos over 500 MB from this year", listOf("grande nuevo", "enero"), pick(SearchFilter(FileGroup.VIDEO, SizeFilter.OVER_500, DateFilter.YEAR)))
        assertEquals(listOf("chico", "foto", "grande nuevo"), pick(SearchFilter(date = DateFilter.WEEK)))
        assertEquals(listOf("grande viejo"), pick(SearchFilter(date = DateFilter.OLDER)))
        assertEquals(listOf("icono"), pick(SearchFilter(size = SizeFilter.UNDER_1)))
        assertEquals(listOf("chico"), pick(SearchFilter(date = DateFilter.TODAY)))
        // With files on disk, which do not go through the gallery.
        file("tarea.pdf"); file("copia.zip"); File(root, "Carpeta").mkdir()
        fun disk(f: SearchFilter) = f.Ready(System.currentTimeMillis()).let { r -> root.listFiles()!!.filter { r.matches(it) }.map { it.name }.sorted() }
        assertEquals(listOf("tarea.pdf"), disk(SearchFilter(FileGroup.DOCUMENT)))
        assertEquals(listOf("Carpeta"), disk(SearchFilter(FileGroup.FOLDER)))
        assertEquals("A folder has no size of its own", listOf("copia.zip", "tarea.pdf"), disk(SearchFilter(size = SizeFilter.UNDER_1)))
    }

    // endregion
    // region Rename several

    private fun rename(files: List<File>, numbering: Numbering): List<Pair<File, File>> =
        BulkRename.apply(BulkRename.plan(files.map(FileOps::entryOf), numbering) { it.list()!!.toList() })

    @Test
    fun `numbering keeps the extension and can be undone`() {
        val files = listOf(file("b.mp3"), file("a.M4A"), file("sin extension"))
        val done = rename(files, Numbering("audiolibro"))
        assertEquals(mapOf("audiolibro 1.mp3" to "b.mp3", "audiolibro 2.M4A" to "a.M4A", "audiolibro 3" to "sin extension"), contents())
        BulkRename.apply(done.map { (now, before) -> now to before.name })
        assertEquals(listOf("a.M4A", "b.mp3", "sin extension"), names())

        File(root, "a.M4A").setLastModified(1_000); File(root, "b.mp3").setLastModified(2_000)
        rename(files.take(2), Numbering("x", start = 9, zeros = true, order = NumberOrder.DATE))
        assertEquals(mapOf("x 09.M4A" to "a.M4A", "x 10.mp3" to "b.mp3", "sin extension" to "sin extension"), contents())
    }

    @Test
    fun `does not overwrite files that were not chosen nor get tangled with crossed names`() {
        file("cap 2.mp3", "ajeno")
        rename(listOf(file("a.mp3"), file("b.mp3")), Numbering("cap"))
        assertEquals("2 already belonged to another one: it is skipped", mapOf("cap 1.mp3" to "a.mp3", "cap 2.mp3" to "ajeno", "cap 3.mp3" to "b.mp3"), contents())
        // The same names reversed: 3→1, 2→2, 1→3.
        val moves = ArrayList<Pair<String, String>>()
        val plan = BulkRename.plan(listOf("cap 3.mp3", "cap 2.mp3", "cap 1.mp3").map { FileOps.entryOf(File(root, it)) }, Numbering("cap")) { it.list()!!.toList() }
        BulkRename.apply(plan) { a, b -> moves += a.name to b.name }
        assertEquals(mapOf("cap 1.mp3" to "b.mp3", "cap 2.mp3" to "ajeno", "cap 3.mp3" to "a.mp3"), contents())
        // Whatever remembers paths (favorites, playlists) follows every step to the final name.
        fun follow(name: String) = moves.fold(name) { now, (a, b) -> if (now == a) b else now }
        assertEquals("cap 1.mp3" to "cap 3.mp3", follow("cap 3.mp3") to follow("cap 1.mp3"))
        assertTrue("Nothing is ever hidden halfway", moves.none { it.second.startsWith(".") })
    }

    @Test
    fun `a long chain finishes quickly and if one fails all go back to their names`() {
        val chain = (1..400).map { file("n $it.txt", "$it") }
        rename(chain, Numbering("n", start = 2))
        assertEquals("1", File(root, "n 2.txt").readText())
        assertEquals("400", File(root, "n 401.txt").readText())

        val before = contents()
        val plan = listOf(File(root, "n 2.txt") to "bien.txt", File(root, "n 3.txt") to "n 2.txt", File(root, "ya no está.txt") to "mal.txt")
        assertEquals(R.string.err_gone, assertThrows(UserError::class.java) { BulkRename.apply(plan) }.res)
        assertEquals(before, contents())
    }

    // endregion
    // region Archives

    private fun zip(name: String, vararg entries: Pair<String, String>) = File(root, name).apply {
        ZipOutputStream(outputStream()).use { z -> entries.forEach { (n, text) -> z.putNextEntry(ZipEntry(n)); z.write(text.toByteArray()); z.closeEntry() } }
    }

    @Test
    fun `you can look inside and extract only what was chosen`() {
        val zip = zip("z.zip", "Fotos/Playa/1.jpg" to "uno", "Fotos/Playa/2.jpg" to "dos", "Fotos/10.jpg" to "diez", "Fotos/9.jpg" to "nueve", "leeme.txt" to "hola")
        val items = Archives.list(zip)
        assertEquals(listOf("Fotos" to 4, "leeme.txt" to 0), Archives.level(items, "").map { it.name to it.count })
        assertEquals("Folders first, and 9 before 10", listOf("Playa", "9.jpg", "10.jpg"), Archives.level(items, "Fotos").map { it.name })
        assertEquals(listOf("Fotos/Playa/1.jpg", "Fotos/Playa/2.jpg"), Archives.level(items, "Fotos/Playa").map { it.path })

        val out = Archives.extract(zip, root, only = setOf("Fotos/Playa", "leeme.txt"))
        assertEquals(setOf("Fotos/Playa/1.jpg", "Fotos/Playa/2.jpg", "leeme.txt"), out.walkTopDown().filter { it.isFile }.map { it.relativeTo(out).path }.toSet())
        assertFalse("A folder does not drag along another one that starts the same", Archives.wanted("Fotos/Playa2/x.jpg", setOf("Fotos/Playa")))
        assertTrue(Archives.wanted("Fotos\\\\Playa\\\\1.jpg".replace("\\\\", "\\"), setOf("Fotos/Playa")))
    }

    @Test
    fun `testing finds the damaged file`() {
        val zip = zip("z.zip", "bien.txt" to "a".repeat(5000), "mal.txt" to (1..3000).joinToString(" "))
        var read = 0L
        assertEquals(2, Archives.test(zip) { read += it })
        assertTrue(read in 1..Archives.totalSize(zip))
        // A byte in the middle of the second file is corrupted.
        val bytes = zip.readBytes()
        val at = String(bytes, Charsets.ISO_8859_1).indexOf("mal.txt") + 2000
        zip.writeBytes(bytes.also { it[at] = (it[at] + 1).toByte() })
        val problem = assertThrows(UserError::class.java) { Archives.test(zip) }
        assertEquals(R.string.err_archive_bad_file to "mal.txt", problem.res to problem.args.single())
    }

    private fun Archives.test(file: File, onBytes: (Long) -> Unit) = test(file, null, { false }, onBytes)

    // endregion
    // region Subtitles

    @Test
    fun `subtitles read correctly however they come`() {
        val text = "1\n00:00:01,000 --> 00:00:02,000\n¿Qué canción? ¡Ñandú! «Él» — Íñigo\n"
        val windows = Charset.forName("windows-1252")
        fun auto(bytes: ByteArray) = Subtitles.decode(bytes, SubtitleEncoding.AUTO)
        assertEquals(text, auto(text.toByteArray()))
        assertEquals(text, auto(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + text.toByteArray()))
        assertEquals(text, auto(text.toByteArray(windows)))
        assertEquals(text, auto(byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + text.toByteArray(Charsets.UTF_16LE)))
        // UTF-8 read as Windows and saved again: "canciÃ³n".
        val broken = text.toByteArray().map { b -> val c = b.toInt() and 0xFF; if (c in 0x80..0x9F) (String(byteArrayOf(b), windows).first().takeIf { it != '\uFFFD' } ?: c.toChar()) else c.toChar() }.joinToString("")
        assertTrue(broken, broken.contains("canciÃ³n"))
        assertEquals(text, auto(broken.toByteArray()))
        // Correct texts that contain those same characters are left alone.
        "NÃO É ÂNGULO, Ãlvaro\nСпасибо, друзья\n日本語".let { assertEquals(it, auto(it.toByteArray())) }
        assertEquals("Спасибо", Subtitles.decode("Спасибо".toByteArray(Charset.forName("windows-1251")), SubtitleEncoding.CYRILLIC))
        assertEquals("日本語", Subtitles.decode("日本語".toByteArray(Charset.forName("Shift_JIS")), SubtitleEncoding.JAPANESE))
        assertNull("DVD ones are images", auto(byteArrayOf(0, 0, 1, 0xBA.toByte())))
    }

    @Test
    fun `finds the subtitle that goes with the video`() {
        val video = file("Peli 1.mkv")
        assertNull(Subtitles.beside(video))
        file("Peli 10.srt"); file("Peli 1.txt.jpg"); file("Peli 1.es.srt")
        assertEquals("Peli 1.es.srt", Subtitles.beside(video)?.name)
        file("Peli 1.srt")
        assertEquals("Peli 1.srt", Subtitles.beside(video)?.name)
    }

    // endregion
    // region Cleanup

    private val day = 86_400_000L
    private fun old(path: String, days: Int, text: String = path) = file(path, text).apply { setLastModified(System.currentTimeMillis() - days * day) }

    @Test
    fun `the cleanup finds what is unneeded and leaves the rest alone`() {
        old("Download/app.apk", 1); old("Download/pelicula.mp4.crdownload", 30); old("Download/bajando ahora.mp4.crdownload", 0)
        old("Download/.Viaje.parcial", 3); old("Download/.copiando.parcial", 0)
        old("Pictures/Screenshots/vieja.png", 200); old("Pictures/Screenshots/nueva.png", 5); old("DCIM/Camera/foto.jpg", 900); old("DCIM/Screenshot_2020.jpg", 900)
        // Truly empty, one inside the other; Android's folders are kept even if empty.
        listOf("Vieja app/cache/img", "Movies", "Trabajo/vacía", "Android/data/otra.app/files", ".oculta/nada").forEach { File(root, it).mkdirs() }
        old("Trabajo/informe.txt", 400); file("Con nomedia/.nomedia", "")
        val r = Cleaner.scan(listOf(root))
        fun names(l: List<FileEntry>) = l.map { it.file.relativeTo(root).path }.toSet()
        assertEquals(setOf("Download/app.apk"), names(r.apps))
        assertEquals("Not what is being downloaded or copied right now", setOf("Download/pelicula.mp4.crdownload", "Download/.Viaje.parcial"), names(r.unfinished))
        assertEquals("Camera photos never", setOf("Pictures/Screenshots/vieja.png", "DCIM/Screenshot_2020.jpg"), names(r.screenshots))
        assertEquals("Only the topmost one", setOf("Vieja app", "Trabajo/vacía"), names(r.emptyFolders))
        assertEquals(setOf("Trabajo/vacía"), names(r.without(setOf(File(root, "Vieja app").path)).emptyFolders))

        assertTrue(Cleaner.removeEmpty(File(root, "Vieja app")))
        // Another app saved something between the search and the deletion: that folder stays, with its file.
        val late = file("Trabajo/vacía/dentro/nuevo.txt")
        assertFalse(Cleaner.removeEmpty(File(root, "Trabajo/vacía")))
        assertTrue(late.exists())
    }

    @Test
    fun `only suggests reducing videos that really get smaller`() {
        val mb = 1024L * 1024
        fun video(name: String, size: Long, seconds: Long) = MediaFile("/v/$name", MediaKind.VIDEO, size, 1, seconds * 1000, width = 3840, height = 2160)
        val found = Cleaner.heavy(listOf(video("4k", 1500 * mb, 300), video("ya ligero", 700 * mb, 5400), video("corto", 60 * mb, 20), video("sin datos", 900 * mb, 0)))
        assertEquals(listOf("4k"), found.map { it.entry.name })
        assertTrue(found.single().saving in 1200 * mb..1450 * mb)
    }

    @Test
    fun `warns when the conversion does not fit`() {
        val mb = 1024L * 1024
        assertNull(SpaceCheck.check(100 * mb, 500 * mb))
        assertNull("If it is unknown how much is left, it does not bother", SpaceCheck.check(100 * mb, 0))
        assertEquals(160 * mb, SpaceCheck.check(100 * mb, 120 * mb)!!.needed)
        val hour = SourceInfo(3_600_000, listOf(AudioTrackInfo(0, "aac", 2, 48_000)), 1920, 1080, 4000 * mb)
        fun size(task: ConvertTask, vararg s: SourceInfo) = ConvertManager.expectedBytes(task, s.toList()) / mb
        assertEquals(82, size(ConvertTask.Audio(ConvertOptions(bitrate = 192)), hour))
        assertEquals("Half an hour, half", 41, size(ConvertTask.Audio(ConvertOptions(bitrate = 192, startMs = 0, endMs = 1_800_000)), hour))
        assertTrue("WAV weighs much more", size(ConvertTask.Audio(ConvertOptions(AudioFormat.WAV)), hour) > 600)
        assertEquals(1000, size(ConvertTask.Cut(0, 900_000, exact = false), hour))
        assertEquals(8000, size(ConvertTask.Join(listOf("a", "b")), hour, hour))
        assertTrue(size(ConvertTask.Compress(CompressPreset.SMALL), hour) < 600)
    }

    // endregion
    // region Repair

    /** With a desktop FFmpeg: FFMPEG=/path ./gradlew testDebugUnitTest */
    @Test
    fun `really rescues a cut video and one with damaged data`() {
        assumeTrue("Sin FFMPEG en el entorno", ffmpeg != null && File(ffmpeg).canExecute())
        // Noisy images, so the video has plenty of data to cut and corrupt.
        val w = 320; val h = 240
        repeat(100) { n -> File(temp.root, "cuadro%03d.png".format(n)).writeBytes(noise(w, h, n)) }
        val good = File(temp.root, "bueno.mp4")
        val (made, log) = run(listOf("-y", "-framerate", "10", "-i", File(temp.root, "cuadro%03d.png").path, "-c:v", "libx264", "-pix_fmt", "yuv420p", "-g", "10", "-movflags", "+faststart", good.path))
        assertEquals(log, 0, made)
        assertEquals(10.0, seconds(good)!!, 0.3)

        val cut = File(temp.root, "cortado.mp4").apply { writeBytes(good.readBytes().let { it.copyOf(it.size * 6 / 10) }) }
        val hurt = File(temp.root, "dañado.mp4").apply {
            writeBytes(good.readBytes().also { b -> for (i in b.size / 2 until b.size / 2 + 20_000) b[i] = 0 })
        }
        val info = SourceInfo(10_000, emptyList(), w, h, cut.length())
        for (source in listOf(cut, hurt)) for (mode in RepairMode.entries) {
            val out = File(temp.root, "${source.nameWithoutExtension}-$mode.mp4")
            val args = if (mode == RepairMode.QUICK) VideoRepair.quick(source.path, out.path, "mp4") else VideoRepair.deep(source.path, out.path, info, "libx264")
            val (code, text) = run(args)
            assertEquals(text.takeLast(1500), 0, code)
            println("${source.name} $mode -> ${seconds(out)} s")
            assertTrue("${source.name} $mode: ${seconds(out)}", seconds(out)!! >= if (source == cut) 5.0 else 8.0)
        }
        // What was repaired thoroughly is read in full without a single error.
        assertEquals("", run(listOf("-v", "error", "-i", File(temp.root, "cortado-DEEP.mp4").path, "-c:v", "libx264", "-y", File(temp.root, "leido.mp4").path)).second.trim())
        val mkv = File(temp.root, "a.mkv")
        assertEquals(0, run(VideoRepair.quick(cut.path, mkv.path, "mkv")).first)
        assertTrue(seconds(mkv)!! >= 5.0)
    }

    private val ffmpeg: String? = System.getenv("FFMPEG")

    private fun run(args: List<String>): Pair<Int, String> {
        val p = ProcessBuilder(listOf(ffmpeg) + args).redirectErrorStream(true).apply { environment()["LD_LIBRARY_PATH"] = File(ffmpeg!!).parent }.start()
        return p.inputStream.bufferedReader().readText().let { p.waitFor() to it }
    }

    private fun seconds(f: File) = Regex("Duration: 00:00:(\\d\\d\\.\\d+)").find(run(listOf("-i", f.path)).second)?.groupValues?.get(1)?.toDouble()

    /** Video of [length] seconds, with a tone if [sound]. */
    private fun video(name: String, w: Int, h: Int, length: Int, sound: Boolean): File {
        val dir = temp.newFolder()
        repeat(length * 10) { n -> File(dir, "c%03d.png".format(n)).writeBytes(noise(w, h, n)) }
        val out = File(temp.root, name)
        val tone = File(dir, "t.wav").apply {
            val n = 48_000 * length
            val b = java.nio.ByteBuffer.allocate(44 + n * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            b.put("RIFF".toByteArray()).putInt(36 + n * 2).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(48_000).putInt(96_000).putShort(2).putShort(16).put("data".toByteArray()).putInt(n * 2)
            repeat(n) { b.putShort((Math.sin(it * 0.0576) * 9000).toInt().toShort()) }
            writeBytes(b.array())
        }
        val (code, log) = run(
            listOf("-y", "-framerate", "10", "-i", File(dir, "c%03d.png").path) + (if (sound) listOf("-i", tone.path, "-c:a", "aac") else emptyList()) +
                listOf("-c:v", "libx264", "-pix_fmt", "yuv420p", "-g", "10", "-shortest", out.path)
        )
        assertEquals(log.takeLast(1500), 0, code)
        return out
    }

    /**
     * The tests' desktop FFmpeg does not include every filter. The three it lacks are removed, which is why the test videos
     * already have the same shape. The app's FFmpeg does include them.
     */
    private fun fitted(args: List<String>): List<String> {
        val known = run(listOf("-hide_banner", "-filters")).second
        return args.map { a ->
            listOf("pad" to ",pad=[^,]*", "setsar" to ",setsar=1", "fps" to ",fps=30").fold(a) { now, (name, pattern) -> if (Regex("\\s$name\\s").containsMatchIn(known)) now else now.replace(Regex(pattern), "") }
        }
    }

    private fun ok(args: List<String>, out: File): File {
        val (code, log) = run(args)
        assertEquals(log.takeLast(2500), 0, code)
        return out
    }

    @Test
    fun `really trims and joins videos and takes a still`() {
        assumeTrue("Sin FFMPEG en el entorno", ffmpeg != null && File(ffmpeg).canExecute())
        val track = AudioTrackInfo(0, "aac", 1, 48_000)
        val a = video("a'b ñ.mp4", 320, 240, 6, sound = true)
        val b = video("b.mp4", 320, 240, 4, sound = true)
        val small = video("chico mudo.mp4", 160, 120, 3, sound = false)
        val info = SourceInfo(6_000, listOf(track), 320, 240, a.length())

        for (container in listOf("mp4", "mkv")) {
            val out = File(temp.root, "corte.$container")
            assertEquals("Sin codificar puede sobrar hasta la imagen completa anterior", 2.5, seconds(ok(VideoCut.copy(a.path, out.path, container, 2_500, 5_000), out))!!, 1.1)
        }
        val exact = File(temp.root, "exacto.mp4")
        assertEquals(2.5, seconds(ok(VideoCut.exact(a.path, exact.path, 2_500, 5_000, info, "libx264"), exact))!!, 0.2)

        val list = File(temp.root, "lista.txt").apply { writeText(VideoCut.list(listOf(a.path, b.path))) }
        val joined = File(temp.root, "unido.mp4")
        assertEquals("Las comillas del nombre no estorban", 10.0, seconds(ok(VideoCut.joinCopy(list.path, joined.path, "mp4"), joined))!!, 0.3)
        val mixed = File(temp.root, "mezcla.mp4")
        val sources = listOf(a.path to info, small.path to SourceInfo(3_000, emptyList(), 160, 120, small.length()), b.path to info.copy(durationMs = 4_000))
        assertEquals(13.0, seconds(ok(fitted(VideoCut.joinEncode(sources, mixed.path, "libx264")), mixed))!!, 0.4)
        assertTrue("All at the size of the first one", "320x240" in run(listOf("-i", mixed.path)).second)

        val photo = File(temp.root, "foto.jpg")
        ok(fitted(FrameGrabber.arguments(a.path, photo.path, 3_000)), photo)
        assertTrue(photo.length() > 500)
        ok(fitted(FrameGrabber.arguments(small.path, photo.path, 1_000, height = 100)), photo)
        assertTrue(run(listOf("-i", photo.path)).second.contains(Regex("13[24]x100")))
    }

    @Test
    fun `only identical videos are joined without encoding`() {
        fun info(signature: String) = SourceInfo(1000, emptyList(), 10, 10, signature = signature)
        assertTrue(VideoCut.canCopy(listOf(info("h264,1920"), info("h264,1920"))))
        assertFalse(VideoCut.canCopy(listOf(info("h264,1920"), info("hevc,1920"))))
        assertFalse("If it is unknown, it takes no risk", VideoCut.canCopy(listOf(info(""), info(""))))
    }

    /** Grey PNG with random blotches, written by hand: no image library is needed. */
    private fun noise(w: Int, h: Int, seed: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        fun chunk(type: String, data: ByteArray) {
            val body = type.toByteArray() + data
            val crc = java.util.zip.CRC32().apply { update(body) }.value.toInt()
            out.write(java.nio.ByteBuffer.allocate(8 + body.size).putInt(data.size).put(body).putInt(crc).array())
        }
        out.write(byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 13, 10, 26, 10))
        chunk("IHDR", java.nio.ByteBuffer.allocate(13).putInt(w).putInt(h).put(byteArrayOf(8, 0, 0, 0, 0)).array())
        val random = java.util.Random(seed.toLong())
        val spots = ByteArray((w / 8 + 1) * (h / 8 + 1)).also(random::nextBytes)
        val pixels = ByteArray((w + 1) * h) { i -> val x = i % (w + 1) - 1; val y = i / (w + 1); if (x < 0) 0 else spots[y / 8 * (w / 8 + 1) + x / 8] }
        chunk("IDAT", java.io.ByteArrayOutputStream().also { o -> java.util.zip.DeflaterOutputStream(o).use { it.write(pixels) } }.toByteArray())
        chunk("IEND", ByteArray(0))
        return out.toByteArray()
    }

    // endregion
}
