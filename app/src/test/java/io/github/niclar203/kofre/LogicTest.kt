package io.github.niclar203.kofre

import android.media.AudioDeviceInfo
import org.junit.Assert.assertThrows
import org.junit.Assert.assertSame
import io.github.niclar203.kofre.core.UserError
import io.github.niclar203.kofre.core.AppInstaller
import android.content.pm.PackageInstaller
import android.content.Intent
import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import io.github.niclar203.kofre.core.AlbumSort
import io.github.niclar203.kofre.core.Collections
import io.github.niclar203.kofre.core.CrashLog
import io.github.niclar203.kofre.core.CropRect
import io.github.niclar203.kofre.core.EqualizerSettings
import io.github.niclar203.kofre.core.GalleryGroup
import io.github.niclar203.kofre.core.GalleryLayout
import io.github.niclar203.kofre.core.GalleryOrganizer
import io.github.niclar203.kofre.core.GallerySort
import io.github.niclar203.kofre.core.GalleryView
import io.github.niclar203.kofre.core.GroupKey
import io.github.niclar203.kofre.core.MediaFile
import io.github.niclar203.kofre.core.MediaKind
import io.github.niclar203.kofre.core.MusicSort
import io.github.niclar203.kofre.core.Palette
import io.github.niclar203.kofre.core.PhotoEdit
import io.github.niclar203.kofre.core.PhotoEditor
import io.github.niclar203.kofre.core.Progress
import io.github.niclar203.kofre.core.Settings
import io.github.niclar203.kofre.core.SortBy
import io.github.niclar203.kofre.core.ThemeMode
import io.github.niclar203.kofre.core.Vault
import io.github.niclar203.kofre.core.WatchHistory
import io.github.niclar203.kofre.player.EqualizerPreset
import io.github.niclar203.kofre.player.AudioRoute
import io.github.niclar203.kofre.player.LatencyProbe
import io.github.niclar203.kofre.player.LatencyTracker
import io.github.niclar203.kofre.player.QueueStore
import io.github.niclar203.kofre.player.VlcAudioPlayer
import io.github.niclar203.kofre.player.SubtitleFonts
import io.github.niclar203.kofre.player.VlcCloser
import io.github.niclar203.kofre.player.VlcEvents
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.interfaces.IMedia
import io.github.niclar203.kofre.ui.centeredCrop
import io.github.niclar203.kofre.ui.drag
import io.github.niclar203.kofre.ui.mirror
import io.github.niclar203.kofre.ui.Ink
import io.github.niclar203.kofre.ui.PosterDark
import io.github.niclar203.kofre.ui.PosterLight
import io.github.niclar203.kofre.ui.PosterOnBlack
import io.github.niclar203.kofre.ui.oled
import io.github.niclar203.kofre.ui.posterOnRed
import io.github.niclar203.kofre.ui.schemeFor
import io.github.niclar203.kofre.ui.turnRight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.Calendar
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "es", application = Application::class)
class LogicTest {
    @get:Rule
    val temp = TemporaryFolder()
    private val app: Application = ApplicationProvider.getApplicationContext()

    @Before
    fun limpiar() {
        Settings.reset(); Collections.reset(); WatchHistory.reset(); Vault.reset()
    }

    // region Gallery

    private fun at(y: Int, m: Int, d: Int, h: Int = 12) = Calendar.getInstance().apply { clear(); set(y, m - 1, d, h, 0) }.timeInMillis
    private fun photo(name: String, date: Long, size: Long = 100, folder: String = "/s/DCIM") = MediaFile("$folder/$name", MediaKind.IMAGE, size, date)
    private val now = at(2026, 1, 1, 10)

    @Test
    fun `today and yesterday work across the new year`() {
        val items = listOf(photo("a", at(2026, 1, 1, 9)), photo("b", at(2025, 12, 31)), photo("c", at(2025, 12, 30)), photo("sin reloj", 0))
        val keys = GalleryOrganizer.organize(items, GalleryView(), now).map { it.key }
        assertEquals(GroupKey.Today, keys[0])
        assertEquals(GroupKey.Yesterday, keys[1])
        assertTrue(keys[2] is GroupKey.Day)
        assertEquals("Impossible dates go last", GroupKey.NoDate, keys[3])
    }

    @Test
    fun `no mode loses or repeats files`() {
        val random = Random(7)
        val items = List(400) { i ->
            MediaFile("/s/carpeta${random.nextInt(6)}/IMG $i.${listOf("jpg", "MP4", "png", "")[random.nextInt(4)]}", if (i % 3 == 0) MediaKind.VIDEO else MediaKind.IMAGE,
                random.nextLong(1_000_000), if (i % 50 == 0) 0 else random.nextLong(now), random.nextLong(9_000_000))
        }
        for (group in GalleryGroup.entries) for (sort in GallerySort.entries) for (desc in listOf(true, false)) {
            val sections = GalleryOrganizer.organize(items, GalleryView(sort = sort, descending = desc, group = group), now)
            val flat = sections.flatMap { it.items }
            assertEquals("$group $sort $desc", items.map { it.path }.toSet(), flat.map { it.path }.toSet())
            assertEquals(items.size, flat.size)
            assertEquals("Repeated headers in $group", sections.size, sections.map { it.key }.toSet().size)
            assertEquals("Repeated list keys in $group", sections.size, sections.map { "g:${it.key}" }.toSet().size)
        }
    }

    @Test
    fun `the order rules inside each group`() {
        val items = listOf(photo("IMG 10", at(2025, 5, 2), 5), photo("IMG 2", at(2025, 5, 3), 50), photo("IMG 1", at(2025, 7, 1), 500))
        val bySize = GalleryOrganizer.organize(items, GalleryView(sort = GallerySort.SIZE, group = GalleryGroup.MONTH), now)
        assertEquals(listOf("IMG 1", "IMG 2", "IMG 10"), bySize.flatMap { it.items }.map { it.name })
        assertEquals(GroupKey.Month(2025, 6), bySize.first().key)
        val byName = GalleryOrganizer.organize(items, GalleryView(sort = GallerySort.NAME, descending = false, group = GalleryGroup.NONE), now)
        assertEquals(listOf("IMG 1", "IMG 2", "IMG 10"), byName.single().items.map { it.name })
        val oldest = GalleryOrganizer.organize(items, GalleryView(descending = false, group = GalleryGroup.MONTH), now)
        assertEquals(GroupKey.Month(2025, 4), oldest.first().key)
        assertTrue(GalleryOrganizer.organize(emptyList(), GalleryView(), now).isEmpty())
    }

    @Test
    fun `by arrival what just came in goes first, and by original date it goes in its own`() {
        val movie = MediaFile("/s/Download/Película/p.mp4", MediaKind.VIDEO, 1, at(2015, 3, 4), modified = at(2019, 1, 1), arrived = at(2026, 1, 1, 9))
        val items = listOf(photo("ayer", at(2025, 12, 31)), movie)
        val arrived = GalleryOrganizer.organize(items, GalleryView(), now)
        assertEquals(listOf(GroupKey.Today, GroupKey.Yesterday), arrived.map { it.key })
        assertEquals(movie, arrived.first().items.single())
        val original = GalleryOrganizer.organize(items, GalleryView(sort = GallerySort.ORIGINAL, group = GalleryGroup.YEAR), now)
        assertEquals(listOf(GroupKey.Year(2025), GroupKey.Year(2015)), original.map { it.key })
        assertEquals("The folder with something new goes first", "Película", GalleryOrganizer.albums(items, AlbumSort.RECENT).first().name)

        val songs = listOf(3L to 1L, 1L to 3L, 2L to 2L).map { (date, came) -> MediaFile("/m/$date.mp3", MediaKind.AUDIO, 1, date, arrived = came) }
        assertEquals(listOf(1L, 2L, 3L), sortMusic(songs, MusicSort.RECENT).map { it.date })
        assertEquals(listOf(3L, 2L, 1L), sortMusic(songs, MusicSort.ORIGINAL).map { it.date })
    }

    @Test
    fun `albums and hidden folders`() {
        val items = listOf(photo("1", 5, folder = "/s/Zeta"), photo("2", 9, folder = "/s/ábaco"), photo("3", 1, folder = "/s/Zeta"))
        assertEquals(listOf("ábaco", "Zeta"), GalleryOrganizer.albums(items, AlbumSort.NAME).map { it.name })
        assertEquals("Zeta", GalleryOrganizer.albums(items, AlbumSort.COUNT).first().name)
        val hidden = setOf("/s/WhatsApp")
        assertTrue(GalleryOrganizer.isHidden(photo("x", 1, folder = "/s/WhatsApp/Enviadas"), hidden))
        assertFalse("A similar name does not count", GalleryOrganizer.isHidden(photo("x", 1, folder = "/s/WhatsApp2"), hidden))
    }

    @Test
    fun `video folders`() {
        fun video(folder: String, name: String, time: Long) = MediaFile("$folder/$name.mp4", MediaKind.VIDEO, 1, time)
        val items = listOf(video("/s/a", "1", 5), video("/s/a", "2", 9), photo("foto", 10, folder = "/s/a"), photo("sola", 10, folder = "/s/fotos"), video("/x/A", "3", 7)) +
            (1..60L).map { video("/s/serie", "c$it", 100 + it) }
        val lib = LibraryState(false, items)
        val view = GalleryView(videoFolders = true)
        fun state(album: String?, l: LibraryState = lib, v: GalleryView = view) = galleryOf(l, GalleryFilter.PHOTOS, album, v, emptySet())
        assertEquals("Without the ones that only have photos", listOf("/x/A" to 1, "/s/a" to 2, "/s/serie" to 60), state(null).folders!!.map { it.folder to it.items.size })
        assertEquals("The order does not depend on which file arrived first", state(null).folders!!.map { it.folder }, state(null, LibraryState(false, items.reversed())).folders!!.map { it.folder })
        assertEquals("Photos do not show inside either", 2, state("/s/a").flat.size)
        assertEquals("As an album they do show", 3, state("/s/a", v = GalleryView()).flat.size)
        val recent = state(RECENT_VIDEOS).flat
        assertEquals(50 to "c60.mp4", recent.size to recent.first().name)
        assertEquals(listOf("/x/A", "/s/a"), state(null, LibraryState(false, items, setOf("/s/serie"))).folders!!.map { it.folder })
        assertTrue(state(null, LibraryState(false)).folders!!.isEmpty())
        assertEquals("On leaving, the previous filter comes back", 2, state(null, v = GalleryView()).flat.size)
    }

    @Test
    fun `music without metadata goes last`() {
        fun song(t: String, artist: String, album: String, track: Int) = MediaFile("/m/$t.mp3", MediaKind.AUDIO, 1, 1, title = t, artist = artist, album = album, track = track)
        val songs = listOf(song("suelta", "", "", 0), song("tres", "Ana", "Disco", 3), song("uno", "Ana", "Disco", 1), song("diez", "Ana", "Disco", 10), song("z", "Álex", "B", 1))
        assertEquals(listOf("z", "uno", "tres", "diez", "suelta"), sortMusic(songs, MusicSort.ARTIST).map { it.title })
        assertEquals("suelta", sortMusic(songs, MusicSort.ALBUM).last().title)
    }

    // endregion
    // region What gets saved

    @Test
    fun `settings survive closing the app and tolerate odd values`() {
        app.getSharedPreferences("ajustes", Context.MODE_PRIVATE).edit()
            .putBoolean("ocultos", true).putString("orden", "SIZE").putBoolean("descendente", true).putString("tema", "NO_EXISTE").putString("salto", "texto").commit()
        val first = Settings.get(app)
        assertTrue(first.value.showHidden)
        assertEquals(SortBy.SIZE, first.value.fileSort)
        assertEquals("An unknown value breaks nothing", ThemeMode.SYSTEM, first.value.theme)
        assertEquals("Not a single one of another type", 10, first.value.skipSeconds)
        val wanted = first.value.copy(
            theme = ThemeMode.BLACK, palette = Palette.PLUM, hiddenFolders = setOf("/a", "/b"), equalizer = EqualizerSettings(true, -2f, EqualizerPreset.ROCK.bands),
            gallery = GalleryView(GalleryLayout.MOSAIC, 5, GallerySort.NAME, false, GalleryGroup.YEAR, AlbumSort.COUNT, true, true, AlbumSort.SIZE), trashDays = 0, outputDir = "/sd/x",
        )
        first.update { wanted }
        Settings.reset()
        assertEquals(wanted, Settings.get(app).value)
    }

    @Test
    fun `saved progress is understood and updated`() {
        app.getSharedPreferences("posiciones", Context.MODE_PRIVATE).edit().putString("/v/vieja.mkv", "90000;600000;1").putString("/v/rara.mkv", "xx").commit()
        val h = WatchHistory.get(app)
        assertEquals(90_000L, h.position("/v/vieja.mkv"))
        assertEquals(0L, h.position("/v/rara.mkv"))
        h.save("/v/vieja.mkv", 120_000, 600_000, now = 5)
        h.onMoved("/v", "/w")
        WatchHistory.reset()
        assertEquals(Progress(120_000, 600_000, 5), WatchHistory.get(app).state.value["/w/vieja.mkv"])
        assertEquals(0L, WatchHistory.get(app).position("/v/vieja.mkv"))
        WatchHistory.get(app).save("/w/vieja.mkv", 599_000, 600_000)
        assertEquals("Once finished it stops appearing", 0L, WatchHistory.get(app).position("/w/vieja.mkv"))
    }

    @Test
    fun `favorites and playlists follow files that move`() {
        val file = File(temp.root, "c.json")
        val c = Collections.forTest(file)
        val id = c.createPlaylist("  Viaje ", listOf("/m/a.mp3", "/m/b.mp3", "/m/a.mp3"))
        c.toggleFavorite("/m/a.mp3")
        c.move(id, "/m/b.mp3", -1)
        c.move(id, "/m/b.mp3", -1)
        c.onMoved("/m", "/Music/nuevo")
        val again = Collections.forTest(file).state.value
        assertEquals(setOf("/Music/nuevo/a.mp3"), again.favorites)
        assertEquals("Viaje", again.playlists.single().name)
        assertEquals(listOf("/Music/nuevo/b.mp3", "/Music/nuevo/a.mp3"), again.playlists.single().paths)
        assertEquals("/m2/x", Collections.rebase("/m2/x", "/m", "/z"))
    }

    @Test
    fun `damaged playlists do not prevent opening and are set aside`() {
        val file = File(temp.root, "c.json").apply { writeText("{\"favoritos\": [") }
        val c = Collections.forTest(file)
        assertTrue(c.state.value.favorites.isEmpty())
        c.toggleFavorite("/a")
        assertTrue(File(temp.root, "c.json.danado").exists())
        assertEquals(setOf("/a"), Collections.forTest(file).state.value.favorites)
    }

    @Test
    fun `the queue comes back where it was even if songs are missing`() {
        val songs = (1..4).map { File(temp.root, "$it.mp3").apply { writeText("x") } }
        val player = VlcAudioPlayer(app)
        player.setMediaItems(songs.map { VlcAudioPlayer.mediaItem(it.path, "Tema ${it.nameWithoutExtension}", "Ana") } + VlcAudioPlayer.mediaItem("content://otra/1", "Nota"), 2, 42_000)
        player.repeatMode = 2
        val store = QueueStore(File(temp.root, "cola.json"))
        store.write(store.snapshot(player))
        player.release()

        val saved = store.read()!!
        assertEquals(4, saved.songs.size)
        assertEquals(2 to 42_000L, saved.index to saved.positionMs)
        assertEquals("Tema 3", saved.songs[saved.index].title)
        assertEquals(2, saved.repeat)

        songs[2].delete()
        val after = store.read()!!
        assertEquals("If it is gone, the next one starts from the beginning", "Tema 4" to 0L, after.songs[after.index].title to after.positionMs)
        songs.forEach { it.delete() }
        assertNull(store.read())
    }

    @Test
    fun `reports are saved without repeating endlessly`() {
        val before = Thread.getDefaultUncaughtExceptionHandler()
        try {
            Thread.setDefaultUncaughtExceptionHandler { _, _ -> }
            CrashLog.install(app)
            Thread.getDefaultUncaughtExceptionHandler()!!.uncaughtException(Thread.currentThread(), IllegalStateException("prueba"))
            val report = CrashLog.list(app).single()
            assertTrue("prueba" in report.readText())
            assertEquals(1, CrashLog.unseen(app))
            CrashLog.markSeen(app)
            assertEquals(0, CrashLog.unseen(app))
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(before)
        }
    }

    // endregion
    // region Private folder

    @Test
    fun `the PIN protects and slows down attempts`() {
        val v = Vault.get(app)
        assertFalse(v.hasPin)
        v.setPin("2468")
        val stored = app.getSharedPreferences("privado", Context.MODE_PRIVATE).all.values.joinToString()
        assertFalse("The PIN is never saved as is", "2468" in stored)
        assertTrue(v.check("2468", 0))
        repeat(4) { assertFalse(v.check("0000", 1000)) }
        assertEquals("The first failures do not lock", 0, v.lockedFor(1000))
        assertFalse(v.check("0000", 1000))
        assertTrue(v.lockedFor(1000) > 0)
        assertFalse("Locked, not even the right one gets in", v.check("2468", 2000))
        assertTrue(v.check("2468", 1000 + 60_000))
        assertEquals(0, v.lockedFor(1000 + 60_000))
    }

    @Test
    fun `saving to private and taking out loses nothing`() {
        val v = Vault.get(app)
        val f = File(temp.newFolder("DCIM"), "secreto.jpg").apply { writeText("datos") }
        val item = v.add(f)
        assertFalse(f.exists())
        assertEquals(listOf("secreto.jpg"), v.list().map { it.name })
        assertTrue(Vault.owns(app, item.file.path))
        assertFalse(Vault.owns(app, f.path))
        assertEquals(f, v.restore(v.list().single(), temp.newFolder("Download")))
        assertEquals("datos", f.readText())
        assertTrue(v.list().isEmpty())

        // Cancelling halfway leaves the original intact.
        runCatching { v.add(f, isCancelled = { true }) }
        assertEquals("datos", f.readText())
        assertTrue(v.list().isEmpty())
    }

    // endregion
    // region Photo editor

    @Test
    fun `four rotations or two flips give back the original photo`() {
        val start = PhotoEdit(crop = CropRect(0.1f, 0.2f, 0.6f, 0.9f))
        fun same(a: PhotoEdit, b: PhotoEdit) {
            assertEquals(a.quarterTurns % 4, b.quarterTurns % 4)
            assertEquals(a.flipped, b.flipped)
            listOf(a.crop.left - b.crop.left, a.crop.top - b.crop.top, a.crop.right - b.crop.right, a.crop.bottom - b.crop.bottom).forEach { assertEquals(0f, it, 1e-5f) }
        }
        same(start, start.turnRight().turnRight().turnRight().turnRight())
        same(start, start.mirror().mirror())
        same(start.mirror(), start.mirror().turnRight().turnRight().turnRight().turnRight())
    }

    /** Compares the saved result with what is seen while editing, pixel by pixel. */
    @Test
    fun `what is saved is what is seen`() {
        // 2×1: red on the left, blue on the right.
        val b = Bitmap.createBitmap(intArrayOf(0xFFFF0000.toInt(), 0xFF0000FF.toInt()), 2, 1, Bitmap.Config.ARGB_8888)
        fun colors(e: PhotoEdit) = PhotoEditor.render(b, e).let { r -> (r.width to r.height) to List(r.width * r.height) { r.getPixel(it % r.width, it / r.width) and 0xFFFFFF } }
        val red = 0xFF0000
        val blue = 0x0000FF
        assertEquals((1 to 2) to listOf(red, blue), colors(PhotoEdit().turnRight()))
        assertEquals((2 to 1) to listOf(blue, red), colors(PhotoEdit().mirror()))
        assertEquals("Rotating after flipping also rotates to the right", (1 to 2) to listOf(blue, red), colors(PhotoEdit().mirror().turnRight()))
        assertEquals((1 to 1) to listOf(blue), colors(PhotoEdit(crop = CropRect(0.5f, 0f, 1f, 1f))))
        assertEquals((2 to 1) to listOf(red, blue), colors(PhotoEdit(contrast = 0.0001f)))
    }

    @Test
    fun `dragging the crop never leaves the photo nor loses the ratio`() {
        val random = Random(3)
        for (ratio in listOf(null, 1f, 0.5f, 2.3f)) {
            var crop = if (ratio == null) CropRect() else centeredCrop(1f, ratio)
            repeat(3000) {
                crop = crop.drag(random.nextInt(-1, 2) to random.nextInt(-1, 2), random.nextFloat() - 0.5f, random.nextFloat() - 0.5f, ratio)
                val e = 1e-3f
                assertTrue("$crop", crop.left >= -e && crop.top >= -e && crop.right <= 1 + e && crop.bottom <= 1 + e)
                assertTrue("$crop", crop.right > crop.left && crop.bottom > crop.top)
                if (ratio != null) assertEquals(ratio, (crop.right - crop.left) / (crop.bottom - crop.top), ratio * 0.02f)
            }
        }
    }

    @Test
    fun `saving a copy does not touch the original and keeps the capture date`() {
        val f = File(temp.newFolder("f"), "playa.jpg")
        f.outputStream().use { Bitmap.createBitmap(40, 20, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it) }
        ExifInterface(f).apply {
            setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, "2024:05:01 10:00:00")
            setLatLong(-34.6, -58.4)
            saveAttributes()
        }
        val before = f.readBytes()
        val saved = PhotoEditor.save(app, f, PhotoEdit(crop = CropRect(0f, 0f, 0.5f, 1f)), replace = false)
        assertTrue(before.contentEquals(f.readBytes()))
        assertEquals("playa_editada.jpg", saved.file.name)
        assertEquals("2024:05:01 10:00:00", ExifInterface(saved.file).getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL))
        assertEquals("No temporary files are left", setOf("playa.jpg", "playa_editada.jpg"), f.parentFile!!.list()!!.toSet())

        val turned = PhotoEditor.save(app, f, PhotoEdit(quarterTurns = 1), replace = false)
        assertEquals(90, ExifInterface(turned.file).rotationDegrees)
        val clean = PhotoEditor.withoutLocation(app, f)!!
        assertNull(ExifInterface(clean).latLong)
        assertEquals("2024:05:01 10:00:00", ExifInterface(clean).getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL))
        assertTrue("The original keeps its location", ExifInterface(f).latLong != null)
    }

    // endregion
    // region Appearance

    private fun contrast(a: Color, b: Color): Float {
        val (x, y) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (x + 0.05f) / (y + 0.05f)
    }

    @Test
    fun `text is readable in every palette`() {
        for (palette in Palette.entries) for (dark in listOf(false, true)) {
            val s: ColorScheme = schemeFor(palette, dark)
            mapOf(
                "fondo" to (s.onBackground to s.background), "secundario" to (s.onSurfaceVariant to s.surface), "secundario en tarjeta" to (s.onSurfaceVariant to s.surfaceContainerHigh),
                "principal" to (s.onPrimary to s.primary), "contenedor" to (s.onPrimaryContainer to s.primaryContainer),
                "seleccion" to (s.onSecondaryContainer to s.secondaryContainer), "enlace" to (s.primary to s.background), "error" to (s.error to s.background),
            ).forEach { (name, pair) ->
                val c = contrast(pair.first, pair.second)
                assertTrue("$palette ${if (dark) "dark" else "light"} $name: $c", c >= 4.5f)
            }
        }
    }

    @Test
    fun `OLED mode turns surfaces off and is readable in every palette`() {
        for (palette in Palette.entries) schemeFor(palette, true).oled().run {
            assertEquals(setOf(Color.Black), setOf(background, surface, surfaceContainerLowest, surfaceContainerLow, surfaceContainer))
            mapOf(
                "texto" to (onSurface to background), "secundario" to (onSurfaceVariant to background), "secundario en aviso" to (onSurfaceVariant to surfaceContainerHigh),
                "enlace" to (primary to background), "enlace en aviso" to (primary to surfaceContainerHigh), "principal" to (onPrimary to primary),
                "contenedor" to (onPrimaryContainer to primaryContainer), "seleccion" to (onSecondaryContainer to secondaryContainer),
                "secundario en seleccion" to (onSurfaceVariant to secondaryContainer), "error" to (error to surfaceContainerHigh), "deshacer" to (inversePrimary to inverseSurface),
            ).forEach { (name, pair) -> contrast(pair.first, pair.second).let { c -> assertTrue("$palette $name: $c", c >= 4.5f) } }
        }
    }

    @Test
    fun `the poster style is readable on red and on black`() {
        for (red in listOf(Ink.Red, Ink.RedDeep)) posterOnRed(red).run {
            listOf(onBackground to background, onSurfaceVariant to background, onPrimary to primary, onSurface to surfaceContainer, onSecondaryContainer to secondaryContainer)
        }.plus(PosterOnBlack.run { listOf(onSurface to surfaceContainer, onSurfaceVariant to surfaceContainer, onSecondaryContainer to secondaryContainer, secondary to surfaceContainer) })
            .forEachIndexed { i, (text, back) -> contrast(text, back).let { c -> assertTrue("$red pair $i: $c", c >= 4.5f) } }
        for (s in listOf(PosterLight, PosterDark)) assertTrue(contrast(s.onSurface, s.secondaryContainer) >= 4.5f && contrast(s.onSurfaceVariant, s.secondaryContainer) >= 4.5f)
    }

    @Test
    fun `equalizer settings stay within their limits`() {
        EqualizerPreset.entries.forEach { p ->
            assertEquals(EqualizerSettings.BANDS, p.bands.size)
            assertTrue(p.bands.all { it in -EqualizerSettings.LIMIT..EqualizerSettings.LIMIT })
            assertEquals(p, EqualizerPreset.of(EqualizerSettings(true, p.preamp, p.bands)))
        }
    }

    // endregion

    private fun zip(name: String, vararg entries: String) = temp.newFile(name).apply {
        java.util.zip.ZipOutputStream(outputStream()).use { out ->
            entries.forEach { out.putNextEntry(java.util.zip.ZipEntry(it)); out.write(it.toByteArray()); out.closeEntry() }
        }
    }

    @Test
    fun `prepares installing an apk and a bundle and rejects what does not work`() {
        val apk = temp.newFile("app.apk").apply { writeBytes(ByteArray(4096) { it.toByte() }) }
        assertEquals(AppInstaller.Contents(listOf("app.apk"), false), AppInstaller.install(app, apk))

        val mine = android.os.Build.SUPPORTED_ABIS.first().replace('-', '_')
        val other = if (mine == "x86_64") "arm64_v8a" else "x86_64"
        val bundle = zip("juego.xapk", "manifest.json", "com.juego.apk", "config.$mine.apk", "config.$other.apk", "config.es.apk")
        assertEquals(listOf("com.juego.apk", "config.$mine.apk", "config.es.apk"), AppInstaller.install(app, bundle).parts)
        assertTrue("It was handed to Android", app.packageManager.packageInstaller.allSessions.size >= 2)

        val empty = zip("vacio.apks", "leeme.txt")
        assertEquals(R.string.install_empty, (assertThrows(UserError::class.java) { AppInstaller.install(app, empty) }).res)
        val broken = temp.newFile("roto.apkm").apply { writeText("esto no es un zip") }
        assertEquals(R.string.install_bad, (assertThrows(UserError::class.java) { AppInstaller.install(app, broken) }).res)
    }

    @Test
    fun `translates what android answers when installing`() {
        fun answer(status: Int, confirm: Intent? = null) = AppInstaller.result(
            Intent(AppInstaller.ACTION_RESULT).putExtra(PackageInstaller.EXTRA_STATUS, status).apply { confirm?.let { putExtra(Intent.EXTRA_INTENT, it) } },
        )
        fun text(status: Int) = (answer(status) as AppInstaller.Result.Failed).text.text(app)
        val dialog = Intent("android.content.pm.action.CONFIRM_INSTALL")
        assertEquals(dialog.action, (answer(PackageInstaller.STATUS_PENDING_USER_ACTION, dialog) as AppInstaller.Result.Confirm).intent.action)
        assertSame(AppInstaller.Result.Done, answer(PackageInstaller.STATUS_SUCCESS))
        assertEquals(app.getString(R.string.install_cancelled), text(PackageInstaller.STATUS_FAILURE_ABORTED))
        assertEquals(app.getString(R.string.install_conflict), text(PackageInstaller.STATUS_FAILURE_CONFLICT))
        assertEquals(app.getString(R.string.install_incompatible), text(PackageInstaller.STATUS_FAILURE_INCOMPATIBLE))
        assertEquals(app.getString(R.string.install_storage), text(PackageInstaller.STATUS_FAILURE_STORAGE))
        assertEquals(app.getString(R.string.install_failed), text(PackageInstaller.STATUS_FAILURE_INVALID))
    }

    @Test
    fun `measures how late the sound is heard`() {
        // 48,000 frames accepted, 36,000 heard 50 ms ago: 250 ms behind then, 200 ms now.
        assertEquals(200, LatencyProbe.latency(48_000, 36_000, 50_000_000, 48_000))
        assertEquals(210, LatencyProbe.plausible(listOf(900, 190, 210, 205, 220)))
        assertNull(LatencyProbe.plausible(listOf(20, 25, 22)))
        assertNull(LatencyProbe.plausible(listOf(4_000, 5_000, 4_500)))
        assertNull(LatencyProbe.plausible(emptyList()))
    }

    @Test
    fun `follows the latency while playing but ignores isolated jumps`() {
        val tracker = LatencyTracker(null)
        assertEquals(LatencyTracker.INTERVAL_MS, tracker.add(200))
        assertEquals(200, tracker.latencyMs)
        // Not noticeable.
        assertEquals(LatencyTracker.INTERVAL_MS, tracker.add(220))
        assertEquals(200, tracker.latencyMs)
        // A real change is checked again soon, and then applied.
        assertEquals(LatencyTracker.CONFIRM_MS, tracker.add(300))
        assertEquals(200, tracker.latencyMs)
        assertEquals(LatencyTracker.INTERVAL_MS, tracker.add(310))
        assertEquals(310, tracker.latencyMs)
        // An isolated jump is not.
        tracker.add(500)
        tracker.add(305)
        tracker.add(500)
        assertEquals(310, tracker.latencyMs)
        // Neither are measurements that never agree, nor failed ones.
        tracker.add(100)
        tracker.add(700)
        assertEquals(LatencyTracker.INTERVAL_MS, tracker.add(null))
        assertEquals(310, tracker.latencyMs)
    }

    @Test
    fun `starts from the remembered latency and hardly insists if the phone does not tell`() {
        val tracker = LatencyTracker(180)
        assertEquals(180, tracker.latencyMs)
        assertEquals(LatencyTracker.INTERVAL_MS, tracker.add(null))
        assertEquals(LatencyTracker.INTERVAL_MS, tracker.add(null))
        assertEquals(LatencyTracker.UNABLE_MS, tracker.add(null))
        assertEquals(180, tracker.latencyMs)
        assertEquals(LatencyTracker.INTERVAL_MS, tracker.add(185))
    }

    @Test
    fun `ignores what the previous video reports once another one is open`() {
        fun current(type: Int, state: Int) = VlcEvents.current(type, state)
        assertFalse(current(MediaPlayer.Event.EndReached, IMedia.State.Opening))
        assertFalse(current(MediaPlayer.Event.EndReached, IMedia.State.Playing))
        assertTrue(current(MediaPlayer.Event.EndReached, IMedia.State.Ended))
        assertFalse(current(MediaPlayer.Event.EncounteredError, IMedia.State.Opening))
        assertFalse(current(MediaPlayer.Event.EncounteredError, IMedia.State.Playing))
        assertTrue(current(MediaPlayer.Event.EncounteredError, IMedia.State.Error))
        assertFalse(current(MediaPlayer.Event.TimeChanged, IMedia.State.Opening))
        assertTrue(current(MediaPlayer.Event.TimeChanged, IMedia.State.Playing))
        assertTrue(current(MediaPlayer.Event.TimeChanged, IMedia.State.Paused))
        assertTrue(current(MediaPlayer.Event.Playing, IMedia.State.Playing))
        assertTrue(current(MediaPlayer.Event.LengthChanged, IMedia.State.Opening))
    }

    @Test
    fun `a player that never stops does not block the app and is closed when it can`() {
        val hang = java.util.concurrent.CountDownLatch(1)
        val closed = java.util.concurrent.CountDownLatch(1)
        val start = System.nanoTime()
        assertFalse(VlcCloser.finishes({ hang.await() }, limitMs = 100) { closed.countDown() })
        assertTrue((System.nanoTime() - start) / 1_000_000 < 2_000)
        assertTrue(VlcCloser.hung)
        assertEquals(1L, closed.count)

        // Meanwhile, another one stops normally.
        assertTrue(VlcCloser.finishes({}, limitMs = 5_000) { throw AssertionError() })
        assertTrue(VlcCloser.hung)

        hang.countDown()
        assertTrue(closed.await(5, java.util.concurrent.TimeUnit.SECONDS))
        val end = System.nanoTime() + 5_000_000_000
        while (VlcCloser.hung && System.nanoTime() < end) Thread.sleep(5)
        assertFalse(VlcCloser.hung)
    }

    @Test
    fun `a player that fails while stopping counts as stopped`() {
        assertTrue(VlcCloser.finishes({ throw IllegalStateException() }, limitMs = 5_000) { throw AssertionError() })
        assertFalse(VlcCloser.hung)
    }

    /** They are private in libVLC: an update could rename them, and a hung player would freeze the app again. */
    @Test
    fun `libVLC still has what isolates a hung player`() {
        assertEquals(Int::class.javaPrimitiveType, VlcCloser.voutCount.type)
        assertEquals("registerAudioPlug", VlcCloser.audioPlug.name)
    }

    @Test
    fun `VLC only reads the usual fonts and not the huge ones`() {
        fun usable(name: String, kb: Long, asian: Boolean = false) = SubtitleFonts.usable(name, kb * 1_000, asian)
        assertTrue(usable("Roboto-Regular.ttf", 500))
        assertTrue(usable("Roboto-Bold.ttf", 170))
        assertTrue(usable("NotoNaskhArabic-Regular.ttf", 180))
        assertTrue(usable("DroidSansMono.ttf", 110))
        assertFalse(usable("NotoNaskhArabic-Bold.ttf", 180))
        assertFalse(usable("NotoColorEmoji.ttf", 10_000))
        assertFalse(usable("MiClock.ttf", 20))
        assertFalse(usable("fonts.xml", 20))
        assertFalse(usable("NotoSansCJK-Regular.ttc", 19_000))
        assertTrue(usable("NotoSansCJK-Regular.ttc", 19_000, asian = true))
        assertFalse(usable("NotoSerifCJK-Regular.ttc", 25_000, asian = true))
    }

    @Test
    fun `the font folder is only made again when the phone changes`() {
        val root = java.nio.file.Files.createTempDirectory("fonts").toFile()
        try {
            val system = File(root, "system").apply { mkdirs() }
            val dir = File(root, "own")
            assertEquals(null, SubtitleFonts.prepare(dir, listOf(system, File(root, "missing")), false, "a"))
            File(system, "Roboto-Regular.ttf").writeText("x")
            File(system, "NotoSansCJK-Regular.ttc").writeText("x")
            val config = SubtitleFonts.prepare(dir, listOf(system, system), false, "a")!!
            assertEquals(listOf("Roboto-Regular.ttf"), File(dir, "links").list()!!.toList())
            assertTrue("<dir>${File(dir, "links")}</dir>" in config.readText())

            val kept = File(dir, "cache").apply { mkdirs() }
            SubtitleFonts.prepare(dir, listOf(system), false, "a")
            assertTrue(kept.exists())
            SubtitleFonts.prepare(dir, listOf(system), true, "b")
            assertFalse(kept.exists())
            assertEquals(2, File(dir, "links").list()!!.size)
            // Making it again removes the links, not the phone's fonts.
            assertEquals(2, system.list()!!.size)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `the sound is only corrected when it goes to Bluetooth`() {
        val speaker = AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
        val earpiece = AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
        val bluetooth = AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
        val cables = listOf(AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_USB_HEADSET)
        for (known in listOf(true, false)) {
            assertFalse(AudioRoute.usesBluetooth(emptyList(), known))
            assertFalse(AudioRoute.usesBluetooth(listOf(earpiece, speaker), known))
            // The Bluetooth of phone calls does not carry media.
            assertFalse(AudioRoute.usesBluetooth(listOf(speaker, AudioDeviceInfo.TYPE_BLUETOOTH_SCO), known))
            cables.forEach { assertFalse(AudioRoute.usesBluetooth(listOf(speaker, it), known)) }
            assertTrue(AudioRoute.usesBluetooth(listOf(bluetooth), known))
        }
        assertTrue(AudioRoute.usesBluetooth(listOf(earpiece, speaker, bluetooth), known = false))
        // Both connected, and Android does not say which one is in use.
        cables.forEach { assertFalse(AudioRoute.usesBluetooth(listOf(speaker, bluetooth, it), known = false)) }
    }
}
