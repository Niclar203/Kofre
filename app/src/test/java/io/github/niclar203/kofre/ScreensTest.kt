package io.github.niclar203.kofre

import io.github.niclar203.kofre.ui.AboutScreen
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.inspector.WindowInspector
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onRoot
import io.github.niclar203.kofre.core.Format
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.IntSize
import io.github.niclar203.kofre.convert.AudioFormat
import io.github.niclar203.kofre.convert.AudioTrackInfo
import io.github.niclar203.kofre.convert.CompressPreset
import io.github.niclar203.kofre.convert.ConvertJob
import io.github.niclar203.kofre.convert.ConvertOptions
import io.github.niclar203.kofre.convert.ConvertTask
import io.github.niclar203.kofre.convert.JobStatus
import io.github.niclar203.kofre.convert.SourceInfo
import io.github.niclar203.kofre.core.AlbumSort
import io.github.niclar203.kofre.core.CollectionsData
import io.github.niclar203.kofre.core.DuplicateGroup
import io.github.niclar203.kofre.core.EqualizerSettings
import io.github.niclar203.kofre.core.FileEntry
import io.github.niclar203.kofre.core.FolderUsage
import io.github.niclar203.kofre.core.GalleryGroup
import io.github.niclar203.kofre.core.GalleryLayout
import io.github.niclar203.kofre.core.GalleryOrganizer
import io.github.niclar203.kofre.core.GalleryView
import io.github.niclar203.kofre.core.MediaFile
import io.github.niclar203.kofre.core.MediaKind
import io.github.niclar203.kofre.core.MusicSort
import io.github.niclar203.kofre.core.Palette
import io.github.niclar203.kofre.core.AppIcon
import io.github.niclar203.kofre.core.PhotoEdit
import io.github.niclar203.kofre.core.PlaylistInfo
import io.github.niclar203.kofre.core.Progress
import io.github.niclar203.kofre.core.SettingsData
import io.github.niclar203.kofre.core.StorageReport
import io.github.niclar203.kofre.core.ThemeMode
import io.github.niclar203.kofre.core.Trash
import io.github.niclar203.kofre.core.UserError
import io.github.niclar203.kofre.player.AudioState
import io.github.niclar203.kofre.player.EqualizerPreset
import io.github.niclar203.kofre.player.VideoEngine
import io.github.niclar203.kofre.ui.AppTheme
import io.github.niclar203.kofre.ui.MiniPlayer
import io.github.niclar203.kofre.ui.OnBlack
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import io.github.niclar203.kofre.ui.AudioActions
import io.github.niclar203.kofre.ui.CompressForm
import io.github.niclar203.kofre.ui.Controls
import io.github.niclar203.kofre.ui.ConvertActions
import io.github.niclar203.kofre.convert.RepairMode
import io.github.niclar203.kofre.core.Archives
import io.github.niclar203.kofre.core.FileGroup
import io.github.niclar203.kofre.core.FilePattern
import io.github.niclar203.kofre.core.Numbering
import io.github.niclar203.kofre.core.UiText
import io.github.niclar203.kofre.ui.ArchiveScreen
import io.github.niclar203.kofre.ui.NumberForm
import io.github.niclar203.kofre.ui.RepairForm
import io.github.niclar203.kofre.ui.SelectForm
import io.github.niclar203.kofre.ui.VideoTool
import io.github.niclar203.kofre.core.CleanReport
import io.github.niclar203.kofre.core.HeavyVideo
import io.github.niclar203.kofre.core.SpaceCheck
import io.github.niclar203.kofre.ui.CleanScreen
import io.github.niclar203.kofre.ui.LowSpaceDialog
import io.github.niclar203.kofre.core.Bookmark
import io.github.niclar203.kofre.core.DateFilter
import io.github.niclar203.kofre.core.SearchFilter
import io.github.niclar203.kofre.core.SizeFilter
import io.github.niclar203.kofre.ui.BookmarkList
import io.github.niclar203.kofre.ui.CutForm
import io.github.niclar203.kofre.ui.JoinForm
import io.github.niclar203.kofre.ui.ShareAction
import io.github.niclar203.kofre.ui.ShareForm
import io.github.niclar203.kofre.ui.BackupPasswordDialog
import io.github.niclar203.kofre.ui.ConflictDialog
import io.github.niclar203.kofre.core.OnConflict
import io.github.niclar203.kofre.ui.ExtractDialog
import io.github.niclar203.kofre.ui.SearchScreen
import io.github.niclar203.kofre.ui.ConvertOptionsForm
import io.github.niclar203.kofre.ui.ConvertScreen
import io.github.niclar203.kofre.ui.DuplicatesScreen
import io.github.niclar203.kofre.ui.EditScreen
import io.github.niclar203.kofre.ui.EqualizerControls
import io.github.niclar203.kofre.ui.FilesActions
import io.github.niclar203.kofre.ui.FilesScreen
import io.github.niclar203.kofre.ui.GalleryActions
import io.github.niclar203.kofre.ui.GalleryScreen
import io.github.niclar203.kofre.ui.GestureGuide
import io.github.niclar203.kofre.ui.MusicActions
import io.github.niclar203.kofre.ui.MusicScreen
import io.github.niclar203.kofre.ui.NowPlayingScreen
import io.github.niclar203.kofre.ui.OptionsPanel
import io.github.niclar203.kofre.ui.Panel
import io.github.niclar203.kofre.ui.PhotoActions
import io.github.niclar203.kofre.ui.PhotoScreen
import io.github.niclar203.kofre.ui.SettingsScreen
import io.github.niclar203.kofre.ui.StorageScreen
import io.github.niclar203.kofre.ui.TrashScreen
import io.github.niclar203.kofre.ui.VaultScreen
import io.github.niclar203.kofre.ui.VaultStage
import io.github.niclar203.kofre.ui.ViewOptions
import io.github.niclar203.kofre.ui.sidewaysFit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Draws each screen on the computer, checks its behaviour and saves a screenshot in build/screenshots. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "es-w393dp-h852dp-420dpi", application = App::class)
class ScreensTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private var mode by mutableStateOf(ThemeMode.LIGHT)
    private var palette by mutableStateOf(Palette.PETROL)
    private val now = System.currentTimeMillis()
    private val day = 86_400_000L
    private val camera = "/storage/emulated/0/DCIM/Camera"

    private fun media(path: String, kind: MediaKind, ago: Int, size: Long = 3_000_000, ms: Long = 0, w: Int = 0, h: Int = 0) =
        MediaFile(path, kind, size, now - ago * day, ms, width = w, height = h)

    private val playa = media("$camera/playa.mp4", MediaKind.VIDEO, 0, 48_000_000, 83_000, 1920, 1080)
    private val clasico = media("/storage/emulated/0/Movies/Clásico.avi", MediaKind.VIDEO, 60, 690_000_000, 5_400_000, 640, 480)
    private val library = LibraryState(
        loading = false,
        items = listOf(
            playa, media("$camera/IMG_01.jpg", MediaKind.IMAGE, 0, w = 3000, h = 4000), media("$camera/IMG_02.jpg", MediaKind.IMAGE, 1, w = 4000, h = 3000),
            media("$camera/IMG_03.jpg", MediaKind.IMAGE, 1, w = 8000, h = 1500), clasico,
            media("/storage/emulated/0/Movies/Serie capítulo 1.mkv", MediaKind.VIDEO, 61, 730_000_000, 2_712_000, 1280, 720),
            MediaFile("/storage/emulated/0/Music/Convertidos/Clase de historia.mp3", MediaKind.AUDIO, 9_000_000, now, 3_120_000),
            MediaFile("/storage/emulated/0/Music/Río.flac", MediaKind.AUDIO, 31_000_000, now, 241_000, "Río", "Los Navegantes", "Cauce"),
        ),
    )
    private val data = CollectionsData(setOf("$camera/IMG_01.jpg", "/storage/emulated/0/Music/Río.flac"), listOf(PlaylistInfo(1, "Viaje / verano", listOf("/storage/emulated/0/Music/Río.flac", "/perdida.mp3"))))

    private fun show(content: @Composable () -> Unit) = rule.setContent {
        AppTheme(mode, palette) { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { content() } }
    }

    private fun capture(name: String) {
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        // Menus and messages are separate windows: they have to be drawn on top, each one in its place.
        rule.runOnUiThread {
            WindowInspector.getGlobalWindowViews().forEach { v ->
                val at = IntArray(2).also(v::getLocationOnScreen)
                val canvas = Canvas(bitmap)
                canvas.translate(at[0].toFloat(), at[1].toFloat())
                v.draw(canvas)
            }
        }
        File("build/screenshots/$name.png").apply { parentFile!!.mkdirs() }.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun tap(text: String) = rule.onNodeWithText(text).performClick()
    private fun tapIcon(text: String) = rule.onNodeWithContentDescription(text).performClick()

    @Test
    fun gallery() {
        var filter by mutableStateOf(GalleryFilter.ALL)
        var album by mutableStateOf<String?>(null)
        var view by mutableStateOf(GalleryView())
        var opened: Pair<String, List<String>>? = null
        var compressed = emptyList<MediaFile>()
        var deleted: Pair<Int, Boolean>? = null
        show {
            val items = library.visual.filter { album == null || it.folder == album }
            GalleryScreen(
                if (filter == GalleryFilter.ALBUMS && album == null) GalleryState(albums = GalleryOrganizer.albums(items, AlbumSort.RECENT), ready = true)
                else GalleryState(GalleryOrganizer.organize(items, view), ready = true),
                false, filter, album, view, data.favorites, listOf(Watching(clasico, Progress(2_000_000, 5_400_000, now))), 30,
                GalleryActions(
                    { filter = it }, { album = it }, { f, l -> opened = f.name to l.map { it.name } }, { view = it(view) },
                    delete = { l, forever -> deleted = l.size to forever }, compress = { compressed = it },
                ),
            )
        }
        capture("galeria")
        rule.onNodeWithText("Seguir viendo").assertIsDisplayed()
        tapIcon("Foto IMG_01.jpg")
        assertEquals("IMG_01.jpg", opened?.first)
        assertEquals("The viewer follows the order on screen", 6, opened?.second?.size)

        rule.onNodeWithContentDescription("Video playa.mp4").performTouchInput { longClick() }
        tapIcon("Foto IMG_01.jpg")
        capture("galeria-seleccion")
        tapIcon("Eliminar")
        rule.onNodeWithText("Irá a la papelera. Podrás recuperarlo durante 30 días.").assertExists()
        capture("eliminar")
        tap("Mover a la papelera")
        assertEquals(2 to false, deleted)

        rule.onNodeWithContentDescription("Video playa.mp4").performTouchInput { longClick() }
        tapIcon("Más opciones")
        tap("Reducir peso")
        assertEquals(listOf("playa.mp4"), compressed.map { it.name })

        for (layout in GalleryLayout.entries) {
            view = GalleryView(layout, group = if (layout == GalleryLayout.LIST) GalleryGroup.FOLDER else GalleryGroup.MONTH, showNames = layout == GalleryLayout.MOSAIC)
            capture("galeria-${layout.name.lowercase()}")
            rule.onNodeWithContentDescription("Video playa.mp4").assertExists()
        }
        tap("Álbumes")
        mode = ThemeMode.BLACK
        capture("albumes-negro")
        tap("Movies")
        assertEquals("/storage/emulated/0/Movies", album)
        rule.onNodeWithContentDescription("Foto IMG_01.jpg").assertDoesNotExist()
    }

    /** The full poster style, with header, content, mini player and bottom bar, in light and dark. */
    @Test
    fun poster() {
        var tab by mutableStateOf(0)
        var view by mutableStateOf(GalleryView(videoFolders = true))
        val song = library.audio.last()
        val playing = AudioState(source = song.path, title = song.displayTitle, artist = song.artist, isPlaying = true, durationMs = song.durationMs)
        val icons = listOf(Icons.Rounded.PhotoLibrary to "Galería", Icons.Rounded.Folder to "Archivos", Icons.Rounded.MusicNote to "Música", Icons.Rounded.SwapHoriz to "Convertir")
        palette = Palette.POSTER
        show {
            if (tab == 4) NowPlayingScreen(playing, data, SettingsData().equalizer, AudioActions(position = { 92_000 }), MusicActions()) {}
            else Column {
                Box(Modifier.weight(1f)) {
                    when (tab) {
                        0 -> GalleryScreen(galleryOf(library, GalleryFilter.ALL, null, view, emptySet()), false, GalleryFilter.ALL, null, view, data.favorites, listOf(Watching(clasico, Progress(2_000_000, 5_400_000, now))), 30, GalleryActions())
                        1 -> FilesScreen(FilesState(storages = listOf(Storage(File("/storage/emulated/0"), true, 128_000_000_000, 41_000_000_000))), FilesActions())
                        2 -> MusicScreen(library, data, song.path, 30, MusicSort.TITLE, AudioActions(), MusicActions())
                        3 -> ConvertScreen(emptyList(), ConvertActions())
                        else -> GalleryScreen(GalleryState(ready = true), false, GalleryFilter.FAVORITES, null, GalleryView(), emptySet(), emptyList(), 30, GalleryActions())
                    }
                }
                if (tab == 0 || tab == 2) MiniPlayer(playing, AudioActions(position = { 92_000 })) {}
                OnBlack { NavigationBar { icons.forEachIndexed { i, (icon, label) -> NavigationBarItem(tab == i, { tab = i }, { Icon(icon, null) }, label = { Text(label) }) } } }
            }
        }
        for (m in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
            mode = m
            val name = m.name.lowercase()
            view = GalleryView(); tab = 0
            capture("cartel-$name-galeria")
            view = GalleryView(videoFolders = true)
            capture("cartel-$name-carpetas")
            listOf("archivos" to 1, "musica" to 2, "convertir" to 3, "reproduciendo" to 4, "vacio" to 5).forEach { (n, i) -> tab = i; capture("cartel-$name-$n") }
        }
    }

    /** The same screens in "Pure black" and "OLED", with the usual color and with the poster style. */
    @Test
    fun oled() {
        var page by mutableStateOf(0)
        val song = library.audio.last()
        val playing = AudioState(source = song.path, title = song.displayTitle, artist = song.artist, isPlaying = true, durationMs = song.durationMs)
        val icons = listOf(Icons.Rounded.PhotoLibrary, Icons.Rounded.Folder, Icons.Rounded.MusicNote, Icons.Rounded.SwapHoriz)
        show {
            if (page == 3) NowPlayingScreen(playing, data, SettingsData().equalizer, AudioActions(position = { 92_000 }), MusicActions()) {}
            else Column {
                Box(Modifier.weight(1f)) {
                    when (page) {
                        0 -> FilesScreen(FilesState(storages = listOf(Storage(File("/storage/emulated/0"), true, 128_000_000_000, 41_000_000_000))), FilesActions())
                        1 -> MusicScreen(library, data, song.path, 30, MusicSort.TITLE, AudioActions(), MusicActions())
                        else -> SettingsScreen(SettingsData(theme = mode, palette = palette), {}, {}, {}, {}, {}, {}, {})
                    }
                }
                MiniPlayer(playing, AudioActions(position = { 92_000 })) {}
                OnBlack { NavigationBar { icons.forEachIndexed { i, icon -> NavigationBarItem(page == i, {}, { Icon(icon, null) }) } } }
            }
        }
        for (p in listOf(Palette.PETROL, Palette.POSTER)) for (m in listOf(ThemeMode.BLACK, ThemeMode.OLED)) {
            palette = p
            mode = m
            listOf("archivos", "musica", "ajustes", "reproduciendo").forEachIndexed { i, n -> page = i; capture("oled-${p.name}-${m.name}-$n".lowercase()) }
        }
        page = 1
        rule.waitForIdle()
        tapIcon("Más opciones")
        capture("oled-menu")
    }

    /** Long-presses [from] and, without lifting the finger, moves it to [to]. Finds them by description or, with [byText], by text. */
    private fun dragSelect(from: String, to: String, byText: Boolean = false) {
        fun at(label: String) = (if (byText) rule.onNodeWithText(label) else rule.onNodeWithContentDescription(label)).fetchSemanticsNode().boundsInRoot.center
        val start = at(from)
        val end = at(to)
        rule.onRoot().performTouchInput {
            down(start)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 200)
            for (step in 1..10) moveTo(start + (end - start) * (step / 10f))
            up()
        }
        rule.waitForIdle()
    }

    @Test
    fun slideToSelect() {
        // Twelve photos, newest to oldest, in a grid of 3: F01 F02 F03 / F04 F05 F06 / …
        val photos = (1..12).map { i -> MediaFile("$camera/F%02d.jpg".format(i), MediaKind.IMAGE, 3_000_000, now - i * 60_000L) }
        val view = GalleryView(columns = 3)
        show {
            GalleryScreen(
                galleryOf(LibraryState(false, photos), GalleryFilter.ALL, null, view, emptySet()), false, GalleryFilter.ALL, null, view,
                emptySet(), emptyList(), 30, GalleryActions(),
            )
        }
        fun picked(vararg names: String) = (1..12).map { "F%02d.jpg".format(it) }.forEach { n ->
            val node = rule.onNodeWithContentDescription("Foto $n")
            if (n in names) node.assertIsSelected() else node.assertIsNotSelected()
        }
        // From the first to the fifth: the whole range is marked, the third too even though the finger does not pass over it.
        dragSelect("Foto F01.jpg", "Foto F05.jpg")
        picked("F01.jpg", "F02.jpg", "F03.jpg", "F04.jpg", "F05.jpg")
        capture("seleccionar-deslizando")
        // Starting on one already marked unmarks the range.
        dragSelect("Foto F03.jpg", "Foto F04.jpg")
        picked("F01.jpg", "F02.jpg", "F05.jpg")
        // With something marked, a tap still adds or removes a single one.
        rule.onNodeWithContentDescription("Foto F09.jpg").performClick()
        picked("F01.jpg", "F02.jpg", "F05.jpg", "F09.jpg")
    }

    @Test
    fun foldersWithTheSameName() {
        val wa = "/storage/emulated/0/WhatsApp/Media"
        val videos = listOf("$wa/WhatsApp Video/Private" to 12, "$wa/WhatsApp Animated Gifs/Private" to 3, "/storage/emulated/0/Movies" to 2)
            .flatMap { (dir, n) -> (1..n).map { media("$dir/Video $it.mp4", MediaKind.VIDEO, it) } }
        val lib = LibraryState(false, videos)
        var view by mutableStateOf(GalleryView(videoFolders = true))
        mode = ThemeMode.DARK
        palette = Palette.NEON
        show {
            GalleryScreen(
                galleryOf(lib, GalleryFilter.ALL, null, view, emptySet()), false, GalleryFilter.ALL, null, view, emptySet(), emptyList(), 30,
                GalleryActions(changeView = { view = it(view) }),
            )
        }
        capture("carpetas-mismo-nombre")
        rule.onNodeWithText("WhatsApp Video").assertIsDisplayed()
        rule.onNodeWithText("WhatsApp Animated Gifs").assertIsDisplayed()
        // Movies is not repeated: it gets nothing underneath.
        rule.onAllNodesWithText("Memoria interna").assertCountEquals(0)
    }

    @Test
    fun videoFolders() {
        val root = "/storage/emulated/0"
        val videos = listOf(
            "A" to 11, "VID-2022-DVD" to 1, "VID-2023-1080" to 1, "Conciertos" to 18, "Boda.de.los.abuelos.1983.Restaurada.720p-Dual" to 1, "Download" to 5,
            "Android/media/download" to 2, "Edit" to 49, "Karaoke" to 49, "Movies" to 7,
        ).flatMap { (dir, n) -> (1..n).map { media("$root/$dir/Video $it.mp4", MediaKind.VIDEO, it, 48_000_000, 83_000L * it, 1920, 1080) } }
        val lib = LibraryState(false, videos + media("$root/suelto.mp4", MediaKind.VIDEO, 3) + media("$root/Movies/cartel.jpg", MediaKind.IMAGE, 0))
        var album by mutableStateOf<String?>(null)
        var view by mutableStateOf(GalleryView(columns = 3))
        var played = emptyList<String>()
        var deleted = 0
        var shown: String? = null
        mode = ThemeMode.DARK
        palette = Palette.GRAPHITE
        show {
            GalleryScreen(
                galleryOf(lib, GalleryFilter.ALL, album, view, emptySet()), false, GalleryFilter.ALL, album, view, emptySet(), emptyList(), 30,
                GalleryActions(
                    openAlbum = { album = it }, open = { _, l -> played = l.map { it.name } }, changeView = { view = it(view) },
                    delete = { l, _ -> deleted = l.size }, showInFiles = { shown = it },
                ),
            )
        }
        capture("carpetas-boton")
        tapIcon("Carpetas de videos")
        capture("carpetas-oscuro")
        rule.onNodeWithText("11 CARPETAS").assertIsDisplayed()
        rule.onNodeWithText("Todo").assertDoesNotExist()
        // The root is called "Internal storage", and "Download" and "Android/media/download" show underneath where they are from.
        rule.onAllNodesWithText("Memoria interna").assertCountEquals(2)
        rule.onNodeWithText("media").assertExists()
        rule.onNodeWithContentDescription("18 videos").assertIsDisplayed()

        tapIcon("Opciones de Conciertos")
        capture("carpetas-menu")
        tap("Reproducir todo")
        assertEquals("In natural order: 2 comes before 10", listOf("Video 1.mp4", "Video 2.mp4", "Video 3.mp4"), played.take(3))
        tapIcon("Opciones de Conciertos")
        tap("Ver en Archivos")
        assertEquals("$root/Conciertos", shown)
        tapIcon("Opciones de Conciertos")
        tap("Eliminar videos")
        tap("Mover a la papelera")
        assertEquals(18, deleted)

        tap("Conciertos")
        assertEquals("$root/Conciertos", album)
        capture("carpetas-abierta")
        rule.onNodeWithContentDescription("Video Video 1.mp4").assertExists()
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        tap("Recientes")
        rule.waitForIdle()
        assertEquals(RECENT_VIDEOS, album)
        rule.onNodeWithText("Recientes").assertIsDisplayed()
        tapIcon("Volver")

        tapIcon("Ordenar carpetas")
        capture("carpetas-orden")
        tap("Cantidad")
        assertEquals(AlbumSort.COUNT, view.folderSort)
        mode = ThemeMode.LIGHT
        palette = Palette.PETROL
        capture("carpetas-claro")
        tapIcon("Carpetas de videos")
        assertEquals(false, view.videoFolders)
        rule.onNodeWithText("Todo").assertIsDisplayed()
    }

    @Test
    fun viewAndOrder() {
        var view by mutableStateOf(GalleryView())
        show { ViewOptions(view, false) { view = it(view) } }
        capture("vista-y-orden")
        tap("Mosaico")
        tap("Mes")
        tap("Nombre")
        tap("De la A a la Z")
        assertEquals(GalleryLayout.MOSAIC to GalleryGroup.MONTH, view.layout to view.group)
        assertEquals(false, view.descending)
    }

    @Test
    fun refreshing() {
        var asked = 0
        var state by mutableStateOf(Refreshing())
        var lib by mutableStateOf(LibraryState(false, (1..60).map { media("$camera/IMG_$it.jpg", MediaKind.IMAGE, 1) }))
        var music by mutableStateOf(false)
        val view = GalleryView()
        show {
            if (music) MusicScreen(lib, data, null, 30, MusicSort.TITLE, AudioActions(), MusicActions(refresh = { asked++ }), refreshing = state)
            else GalleryScreen(
                galleryOf(lib, GalleryFilter.ALL, null, view, emptySet()), false, GalleryFilter.ALL, null, view, emptySet(), emptyList(), 30,
                GalleryActions(refresh = { asked++ }), state,
            )
        }
        fun pull() { rule.onRoot().performTouchInput { swipe(center, bottomCenter.copy(y = bottom - 10), 400) }; rule.waitForIdle() }
        capture("refrescar-galeria")
        tapIcon("Buscar archivos nuevos")
        pull()
        assertEquals("The button and the gesture", 2, asked)

        // At the very top, what has just arrived is seen without having to go up.
        lib = LibraryState(false, listOf(media("$camera/nuevo.mp4", MediaKind.VIDEO, 0)) + lib.items)
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Video nuevo.mp4", substring = true).assertIsDisplayed()
        // Further down, a pull only scrolls.
        rule.onRoot().performTouchInput { swipe(center, topCenter.copy(y = 10f), 400) }
        rule.onRoot().performTouchInput { swipe(center, center.copy(y = centerY + 60), 400) }
        rule.waitForIdle()
        assertEquals(2, asked)

        lib = LibraryState(false)
        music = true
        rule.waitForIdle()
        tapIcon("Buscar archivos nuevos")
        pull()
        assertEquals("In Music, even when it is empty", 4, asked)
        state = Refreshing(pulling = true, searching = true)
        capture("refrescar-musica")
        rule.onNodeWithContentDescription("Buscando archivos nuevos").assertIsNotEnabled()
    }

    /** Every palette and mode on the same screen, to see them together. */
    @Test
    fun themes() {
        show { MusicScreen(library, data, "/storage/emulated/0/Music/Río.flac", 30, MusicSort.TITLE, AudioActions(), MusicActions()) }
        listOf(
            ThemeMode.LIGHT to Palette.OCEAN, ThemeMode.DARK to Palette.FOREST, ThemeMode.LIGHT to Palette.SUNSET, ThemeMode.BLACK to Palette.PLUM, ThemeMode.DARK to Palette.GRAPHITE,
        ).forEach { (m, p) ->
            mode = m
            palette = p
            capture("tema-${p.name.lowercase()}-${m.name.lowercase()}")
        }
    }

    /** The themes matching the icons: light, dark and OLED, in the music list and in the player. */
    @Test
    fun iconThemes() {
        var player by mutableStateOf(false)
        val song = library.items.first { it.kind == MediaKind.AUDIO }
        show {
            if (player) NowPlayingScreen(playing(), data, SettingsData().equalizer, AudioActions(position = { 92_000 }), MusicActions()) {}
            else Column {
                Box(Modifier.weight(1f)) { MusicScreen(library, data, song.path, 30, MusicSort.TITLE, AudioActions(), MusicActions()) }
                MiniPlayer(playing(), AudioActions(position = { 92_000 })) {}
            }
        }
        for (p in listOf(Palette.NEON, Palette.VIOLET, Palette.DUSK, Palette.MANGO, Palette.MINT, Palette.LIVELY, Palette.JUNGLE)) for (m in listOf(ThemeMode.LIGHT, ThemeMode.DARK, ThemeMode.OLED)) {
            palette = p
            mode = m
            player = false
            capture("icono-tema-${p.name}-${m.name}-musica".lowercase())
            player = true
            capture("icono-tema-${p.name}-${m.name}-reproduciendo".lowercase())
        }
    }

    @Test
    fun appIcon() {
        palette = Palette.NEON
        mode = ThemeMode.DARK
        var s by mutableStateOf(SettingsData(theme = ThemeMode.DARK, palette = Palette.NEON))
        var chosen: Pair<AppIcon, Boolean>? = null
        show { SettingsScreen(s, {}, { s = it(s) }, {}, {}, {}, {}, {}, icon = AppIcon.NEON, onIcon = { i, theme -> chosen = i to theme }) }
        rule.onNodeWithText("Icono de la app").performScrollTo()
        capture("icono-ajustes")
        rule.onAllNodesWithText("Selva")[1].performScrollTo()
        capture("icono-ajustes-final")
        rule.onAllNodesWithText("Selva")[1].performClick()
        capture("icono-aviso")
        assertEquals("It warns first", null, chosen)
        rule.onNodeWithText("Usar también el tema Selva").performClick()
        tap("Cambiar icono")
        assertEquals(AppIcon.JUNGLE to false, chosen)
        rule.onAllNodesWithText("Neón")[1].performScrollTo().performClick()
        rule.onNodeWithText("Cambiar icono").assertDoesNotExist()
    }

    @Test
    fun theChoiceStaysInView() {
        show { SettingsScreen(SettingsData(palette = Palette.POSTER), {}, {}, {}, {}, {}, {}, {}, icon = AppIcon.JUNGLE) }
        capture("icono-ajustes-elegido")
        rule.onAllNodesWithText("Selva")[1].assertIsDisplayed()
        rule.onAllNodesWithText("Cartel rojo")[0].assertIsDisplayed()
    }

    @Test
    fun about() {
        show { AboutScreen {} }
        rule.onNodeWithText("Kofre es software libre", substring = true).assertExists()
        capture("acerca-de")
        rule.onNodeWithText("Todas las licencias").performScrollTo()
        capture("acerca-de-final")
    }

    @Test
    fun settings() {
        var s by mutableStateOf(SettingsData(hiddenFolders = setOf("/storage/emulated/0/WhatsApp")))
        var language = "?"
        show { SettingsScreen(s, {}, { s = it(s) }, { language = it }, {}, {}, {}, {}) }
        capture("ajustes")
        tap("Negro puro")
        assertEquals(ThemeMode.BLACK, s.theme)
        tap("Idioma")
        tap("Português")
        assertEquals("pt", language)
        rule.onNodeWithText("Pasar al siguiente video").performScrollTo().performClick()
        assertEquals(false, s.autoNext)
        rule.onNodeWithText("Álbumes ocultos").performScrollTo().performClick()
        tap("Mostrar")
        assertTrue(s.hiddenFolders.isEmpty())
        tap("Cerrar")
        rule.onNodeWithText("Vaciar la papelera después de").performScrollTo().performClick()
        tap("Solo cuando yo la vacíe")
        assertEquals(0, s.trashDays)
        capture("ajustes-final")
    }

    @Test
    fun trash() {
        val entries = listOf(
            Trash.Entry("1", File("/s/.p/1/playa.mp4"), File("$camera/playa.mp4"), now - 2 * day, 48_000_000, false),
            Trash.Entry("2", File("/s/.p/2/Viaje"), File("/storage/emulated/0/Viaje"), now - 29 * day, 900_000, true),
        )
        var restored = emptyList<Trash.Entry>()
        var purged = emptyList<Trash.Entry>()
        show { TrashScreen(entries, 30, {}, { restored = it }, { purged = it }) }
        capture("papelera")
        rule.onNodeWithText("queda 1 día", substring = true).assertExists()
        tapIcon("Restaurar playa.mp4")
        assertEquals(listOf("playa.mp4"), restored.map { it.name })
        tap("Vaciar")
        assertTrue("Emptying must be confirmed", purged.isEmpty())
        tap("Eliminar para siempre")
        assertEquals(2, purged.size)
    }

    @Test
    fun musicSlideToSelect() {
        val songs = (1..8).map { MediaFile("/storage/emulated/0/Music/c$it.mp3", MediaKind.AUDIO, 4_000_000, now - it * day, 200_000, "Canción $it", "Los Navegantes", "Cauce") }
        var queued = emptyList<String>()
        var played = emptyList<String>()
        show {
            MusicScreen(
                LibraryState(false, songs), CollectionsData(), null, 30, MusicSort.TITLE,
                AudioActions(enqueueAll = { l -> queued = l.map { it.displayTitle } }, play = { l, _ -> played = l.map { it.displayTitle } }), MusicActions(),
            )
        }
        dragSelect("Canción 2", "Canción 5", byText = true)
        rule.onNodeWithText("4").assertExists()
        capture("musica-seleccion")
        tapIcon("Más opciones")
        tap("Añadir a la cola")
        assertEquals(listOf("Canción 2", "Canción 3", "Canción 4", "Canción 5"), queued)
        // With nothing marked, tapping a song plays it as usual.
        tap("Canción 7")
        assertEquals(8, played.size)
    }

    @Test
    fun trashSlideToSelect() {
        val entries = (1..8).map { Trash.Entry("$it", File("/s/.p/$it/v$it.mp4"), File("$camera/v$it.mp4"), now - it * day, 1_000_000, false) }
        var restored = emptyList<Trash.Entry>()
        show { TrashScreen(entries, 30, {}, { restored = it }, {}) }
        // In a list: from the second to the fifth row.
        dragSelect("v2.mp4", "v5.mp4", byText = true)
        rule.onNodeWithText("4").assertExists()
        tapIcon("Restaurar")
        assertEquals(listOf("v2.mp4", "v3.mp4", "v4.mp4", "v5.mp4"), restored.map { it.name })
    }

    @Test
    fun storageAndDuplicates() {
        fun entry(path: String, size: Long) = FileEntry(File(path), false, size, now, null)
        val copies = listOf(entry("$camera/a.jpg", 4_000_000), entry("/storage/emulated/0/WhatsApp/a.jpg", 4_000_000), entry("/storage/emulated/0/Download/a (1).jpg", 4_000_000))
        val state = ToolsState(
            report = StorageReport(
                mapOf(MediaKind.VIDEO to 42_000_000_000, MediaKind.IMAGE to 12_000_000_000, MediaKind.AUDIO to 3_000_000_000, MediaKind.OTHER to 6_000_000_000),
                listOf(entry("/storage/emulated/0/Movies/Clásico.avi", 690_000_000)), listOf(FolderUsage(File("/storage/emulated/0/Movies"), 40_000_000_000)), 5000,
            ),
            duplicates = listOf(DuplicateGroup(4_000_000, copies)),
        )
        var duplicates by mutableStateOf(false)
        var deleted = emptyList<FileEntry>()
        show { if (duplicates) DuplicatesScreen(state, {}, {}, {}) { deleted = it } else StorageScreen(state, {}, {}, {}, {}) { duplicates = true } }
        capture("espacio")
        tap("Archivos repetidos")
        tap("Marcar copias")
        capture("duplicados")
        // The one left unmarked is the last one: it cannot be marked.
        rule.onAllNodesWithText("a.jpg").onFirst().assertExists()
        tap("Eliminar")
        assertEquals(listOf("a.jpg", "a (1).jpg"), deleted.map { it.name })
        assertEquals("/storage/emulated/0/WhatsApp", deleted.first().file.parent)
    }

    @Test
    fun files() {
        val root = File("/storage/emulated/0")
        var state by mutableStateOf(FilesState(storages = listOf(Storage(root, true, 128_000_000_000, 41_000_000_000))))
        var pasted = false
        var page = ""
        val dir = File(root, "Movies")
        show {
            FilesScreen(
                state,
                FilesActions(
                    open = { state = state.copy(dir = it) }, paste = { pasted = true }, menu = { page = it },
                    toggleSelected = { state = state.copy(selection = state.selection + it) },
                    setSelection = { state = state.copy(selection = it) },
                ),
            )
        }
        capture("archivos-inicio")
        tap("Papelera")
        assertEquals("papelera", page)
        state = state.copy(
            entries = listOf(
                FileEntry(File(dir, "Documentales"), true, 0, now, 12), FileEntry(File(dir, "Clásico.avi"), false, 690_000_000, now, null),
                FileEntry(File(dir, "fotos.zip"), false, 12_000_000, now, null), FileEntry(File(dir, "afiche.jpg"), false, 1_200_000, now, null),
            ),
        )
        tap("Videos")
        assertEquals(dir, state.dir)
        capture("archivos-carpeta")
        rule.onNodeWithText("Clásico.avi").performTouchInput { longClick() }
        tapIcon("Más opciones")
        capture("archivos-menu")
        rule.onNodeWithText("Comprimir en ZIP").assertExists()

        state = state.copy(selection = emptySet(), clipboard = Clipboard(listOf(File(dir, "x")), move = false), operation = Operation(R.string.op_copying, 0.4f))
        rule.onNodeWithText("Copiar aquí").assertIsNotEnabled()
        state = state.copy(operation = null)
        tap("Copiar aquí")
        assertTrue(pasted)
    }

    @Test
    fun music() {
        var played: Pair<String, Int>? = null
        show { MusicScreen(library, data, null, 30, MusicSort.TITLE, AudioActions(play = { l, i -> played = l[i].displayTitle to l.size }), MusicActions()) }
        capture("musica")
        rule.onNodeWithText("Buscar canción, artista o álbum").performTextInput("NAVEGANTES rio")
        rule.onNodeWithText("Clase de historia").assertDoesNotExist()
        tap("Río")
        assertEquals("Río" to 1, played)

        rule.onNodeWithText("Listas").performScrollTo().performClick()
        capture("musica-listas")
        tap("Viaje / verano")
        rule.onNodeWithText("1 canción de esta lista no está en el teléfono.").assertExists()
        rule.onNodeWithContentDescription("Volver").performClick()
        rule.onNodeWithText("Artistas").performScrollTo().performClick()
        rule.onNodeWithText("Artista desconocido").assertExists()
        capture("musica-artistas")
    }

    /**
     * Dialogs with text use the default screen size: with a phone-sized one the
     * simulator gets stuck in a loop, even with a plain Material dialog.
     */
    @Test
    @Config(qualifiers = "es")
    fun createPlaylistAndZip() {
        var created: String? = null
        var zipped: String? = null
        var zip by mutableStateOf(false)
        val file = FileEntry(File("/s/Clásico.avi"), false, 1, now, null)
        show {
            if (zip) FilesScreen(FilesState(dir = File("/s"), entries = listOf(file), selection = setOf(file.path)), FilesActions(zip = { _, name -> zipped = name }))
            else MusicScreen(library, data, null, 30, MusicSort.TITLE, AudioActions(), MusicActions(createPlaylist = { n, _ -> created = n }))
        }
        rule.onNodeWithText("Listas").performScrollTo().performClick()
        tap("Lista nueva")
        rule.onNodeWithText("Nombre").performTextInput("¿Cena? 50/50")
        tap("Guardar")
        assertEquals("A playlist name accepts any symbol", "¿Cena? 50/50", created)
        zip = true
        tapIcon("Más opciones")
        tap("Comprimir en ZIP")
        tap("Crear")
        assertEquals("Clásico.zip", zipped)
    }

    /** When searching, the size and date are not lost, and the folder of each item is still shown. */
    @Test
    fun searchWithDetails() {
        val found = listOf(
            FileEntry(File("/storage/emulated/0/Download/Serie T1.rar"), false, 734_003_200, now, null), FileEntry(File("/storage/emulated/0/Movies/Series"), true, 0, now, 12),
            FileEntry(File("/storage/emulated/0/Documentos/serie de ejercicios.pdf"), false, 2_400_000, now - 40 * day, null),
        )
        val info = "${Format.size(734_003_200)} · ${Format.date(now)}"
        var page by mutableStateOf(0)
        show {
            if (page < 2) FilesScreen(FilesState(dir = File("/storage/emulated/0"), entries = found, searching = true, query = "serie", grid = page == 1), FilesActions())
            else SearchScreen(
                SearchState("serie", library.visual.filter { it.kind == MediaKind.IMAGE }.take(1), library.visual.filter { it.kind == MediaKind.VIDEO }.take(1), library.audio.takeLast(1), found),
                {}, {}, { _, _ -> }, { _, _ -> }, {},
            )
        }
        rule.onNodeWithText(info).assertIsDisplayed()
        rule.onNodeWithText("En Download").assertIsDisplayed()
        rule.onNodeWithText("12 elementos").assertIsDisplayed()
        capture("buscar-carpeta")
        page = 1
        rule.onNodeWithText(info).assertIsDisplayed()
        capture("buscar-cuadricula")
        page = 2
        rule.onNodeWithText(info).assertIsDisplayed()
        capture("buscar-general")
    }

    @Test
    @Config(qualifiers = "es")
    fun extract() {
        var result: String? = "nada"
        var locked by mutableStateOf(false)
        show { ExtractDialog("Serie T1.rar", locked, {}) { result = it } }
        rule.onAllNodesWithText("Extraer").onLast().performClick()
        assertEquals(null, result)
        locked = true
        rule.onAllNodesWithText("Extraer").onLast().assertIsNotEnabled()
        rule.onNodeWithText("Contraseña").performTextInput("abc 123")
        rule.onAllNodesWithText("Extraer").onLast().performClick()
        assertEquals("abc 123", result)
    }

    @Test
    fun alreadyExists() {
        fun entry(dir: String, size: Long, days: Int) = FileEntry(File("/s/$dir/Vacaciones en la playa.mp4"), false, size, now - days * day, null)
        var conflict by mutableStateOf(Conflict(entry("a", 734_003_200, 0), entry("b", 48_000_000, 90), 3, move = false))
        var answer: Pair<OnConflict, Boolean>? = null
        show { ConflictDialog(conflict, {}) { choice, all -> answer = choice to all } }
        capture("ya-existe")
        tap("Hacer lo mismo con los demás")
        tap("Reemplazar")
        assertEquals(OnConflict.REPLACE to true, answer)
        conflict = Conflict(FileEntry(File("/s/a/Fotos"), true, 0, now, 40), FileEntry(File("/s/b/Fotos"), true, 0, now, 12), 0, move = true)
        capture("ya-existe-carpeta")
        tap("Combinar las carpetas")
        assertEquals("The checkbox starts over with each question", OnConflict.REPLACE to false, answer)
        rule.onNodeWithText("Este se queda donde está").assertExists()
    }

    @Test
    fun backup() {
        var pressed = ""
        show { SettingsScreen(SettingsData(), {}, {}, {}, {}, {}, {}, {}, onBackup = { pressed += "g" }, onRestoreBackup = { pressed += "r" }) }
        rule.onNodeWithText("Acerca de").performScrollTo()
        capture("copia-ajustes")
        tap("Guardar una copia")
        tap("Recuperar una copia")
        assertEquals("gr", pressed)
    }

    @Test
    @Config(qualifiers = "es")
    fun backupPassword() {
        var password = ""
        show { BackupPasswordDialog(create = true, {}) { password = it } }
        rule.onNodeWithText("Contraseña").performTextInput("corta")
        rule.onNodeWithText("Usa al menos 8 caracteres").assertExists()
        rule.onNodeWithText("Contraseña").performTextReplacement("larga y mía")
        rule.onNodeWithText("Repite la contraseña").performTextInput("otra")
        rule.onNodeWithText("Continuar").assertIsNotEnabled()
        rule.onNodeWithText("Repite la contraseña").performTextReplacement("larga y mía")
        tap("Continuar")
        assertEquals("larga y mía", password)
    }

    @Test
    fun audioFolders() {
        val root = "/storage/emulated/0"
        val songs = listOf("Music/Conciertos" to 18, "Audiolibros/El principito" to 12, "Recordings/Llamadas" to 34, "Download" to 3).flatMap { (dir, n) ->
            (1..n).map { MediaFile("$root/$dir/Audio $it.mp3", MediaKind.AUDIO, 3_000_000, now - it * day, 60_000L * it) }
        }
        var on by mutableStateOf(false)
        var sort by mutableStateOf(AlbumSort.NAME)
        var played = emptyList<String>()
        var deleted = 0
        var shown = ""
        show {
            MusicScreen(
                LibraryState(false, songs), CollectionsData(), null, 30, MusicSort.TITLE, AudioActions(play = { l, _ -> played = l.map { it.name } }),
                MusicActions(setFolders = { on = it }, setFolderSort = { sort = it }, deleteMany = { l, _ -> deleted = l.size }, showInFiles = { shown = it }), on, sort,
            )
        }
        tapIcon("Carpetas de audios")
        capture("audios-carpetas")
        rule.onNodeWithText("4 CARPETAS").assertIsDisplayed()
        rule.onNodeWithText("Canciones").assertDoesNotExist()
        rule.onNodeWithContentDescription("34 audios").assertIsDisplayed()
        tapIcon("Opciones de El principito")
        capture("audios-carpetas-menu")
        tap("Reproducir todo")
        assertEquals("2 comes before 10", listOf("Audio 1.mp3", "Audio 2.mp3", "Audio 3.mp3"), played.take(3))
        tapIcon("Opciones de El principito")
        tap("Ver en Archivos")
        assertEquals("$root/Audiolibros/El principito", shown)
        tapIcon("Opciones de Llamadas")
        tap("Eliminar audios")
        tap("Mover a la papelera")
        assertEquals(34, deleted)
        tap("Conciertos")
        capture("audios-carpeta-abierta")
        rule.onNodeWithText("Audio 1").assertIsDisplayed()
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        tap("Recientes")
        rule.waitForIdle()
        tapIcon("Volver")
        tapIcon("Ordenar carpetas")
        tap("Cantidad")
        assertEquals(AlbumSort.COUNT, sort)
        tapIcon("Carpetas de audios")
        rule.onNodeWithText("Canciones").assertIsDisplayed()
    }

    private val calls = (1..5).map { FileEntry(File("/s/Audio_llamada 00$it.mp3"), false, 900_000, now - it * day, null) } +
        FileEntry(File("/s/Canción.mp3"), false, 3_000_000, now, null) + FileEntry(File("/s/foto.jpg"), false, 2_000_000, now, null) + FileEntry(File("/s/Viejo"), true, 0, now, 3)

    @Test
    fun selectByNameOrType() {
        var result: Pair<FilePattern, Boolean>? = null
        show { SelectForm(calls, 0) { p, add -> result = p to add } }
        rule.onNodeWithText("Seleccionar").assertIsNotEnabled()
        rule.onNodeWithText("Nombre, o parte de él").performTextInput("audiollamada")
        rule.onNodeWithText("Seleccionar 5").assertExists()
        tap("Audios · 6")
        capture("seleccionar")
        tap("Seleccionar 5")
        assertEquals(FilePattern("audiollamada", groups = setOf(FileGroup.AUDIO)) to false, result)
        tap("Audios · 6")
        tap("Carpetas · 1")
        rule.onNodeWithText("Ninguno coincide").assertIsNotEnabled()
    }

    @Test
    fun renameWithNumbers() {
        var result: Numbering? = null
        show { NumberForm(calls.take(5), calls) { result = it } }
        rule.onNodeWithText("Renombrar 5 elementos").assertExists()
        rule.onNodeWithText("Nombre para todos").performTextInput("audiolibro")
        rule.onNodeWithText("audiolibro 1.mp3").assertExists()
        rule.onNodeWithText("antes: Audio_llamada 001.mp3").assertExists()
        capture("renombrar")
        tap("Rellenar con ceros: 01, 02, 03…")
        rule.onNodeWithText("audiolibro 05.mp3").assertExists()
        tap("Cambiar nombre")
        assertEquals(Numbering("audiolibro", 1, true), result)
        rule.onNodeWithText("audiolibro").performTextReplacement("a/b")
        rule.onNodeWithText("Cambiar nombre").assertIsNotEnabled()
    }

    @Test
    fun insideAnArchive() {
        val items = listOf("Serie/Capítulo 1.mkv" to 300_000_000L, "Serie/Capítulo 2.mkv" to 310_000_000L, "Serie/Subtítulos/1.srt" to 40_000L, "leeme.txt" to 900L).map { (p, n) -> Archives.Item(p, false, n) }
        var state by mutableStateOf(ArchiveState(File("/s/Serie T1.rar"), items = items))
        var extracted: Set<String>? = emptySet()
        var tested = false
        show { ArchiveScreen(state, {}, { extracted = it }) { tested = true } }
        tap("Extraer todo")
        assertEquals(null, extracted)
        tap("Serie")
        tap("Capítulo 2.mkv")
        capture("comprimido")
        tap("Extraer lo elegido")
        assertEquals(setOf("Serie/Capítulo 2.mkv"), extracted)
        tapIcon("Volver")
        tapIcon("Seleccionar Serie")
        tap("Serie")
        rule.onNodeWithContentDescription("Seleccionar Capítulo 1.mkv").assertIsNotEnabled()
        tapIcon("Comprobar si está bien")
        assertTrue(tested)
        state = ArchiveState(File("/s/roto.rar"), problem = UiText.Res(R.string.err_archive_damaged))
        rule.onNodeWithText("El archivo está dañado o su formato no es compatible.").assertExists()
    }

    @Test
    fun repairVideo() {
        var mode: RepairMode? = null
        show { RepairForm(listOf("/v/boda.avi")) { mode = it } }
        capture("reparar")
        tap("A fondo")
        tap("Reparar video")
        assertEquals(RepairMode.DEEP, mode)
    }

    @Test
    fun searchFilters() {
        var state by mutableStateOf(SearchState())
        show { SearchScreen(state, {}, {}, { _, _ -> }, { _, _ -> }, {}) { state = SearchState(filter = it, videos = library.videos) } }
        tap("Tipo de archivo ▾")
        capture("buscar-filtros")
        tap("Videos")
        assertEquals(SearchFilter(FileGroup.VIDEO), state.filter)
        tap("Tamaño ▾")
        tap("Más de 500 MB")
        tap("Fecha ▾")
        tap("Este año")
        assertEquals(SearchFilter(FileGroup.VIDEO, SizeFilter.OVER_500, DateFilter.YEAR), state.filter)
        capture("buscar-filtrado")
        rule.onNodeWithText("Videos ▾").performScrollTo().performClick()
        tap("Cualquiera")
        assertEquals(null, state.filter.type)
    }

    @Test
    fun trimVideo() {
        var result: Triple<Long, Long, Boolean>? = null
        val info = SourceInfo(125_000, listOf(AudioTrackInfo(0, "aac", 2, 48000)), 1920, 1080)
        show { CutForm("/v/boda.mp4", { info }) { a, b, exact -> result = Triple(a, b, exact) } }
        rule.waitForIdle()
        rule.onNodeWithText("Recortar video").assertIsNotEnabled()
        rule.onNodeWithText("Desde").performScrollTo().performTextInput("0:10")
        rule.onNodeWithText("Hasta").performTextInput("1:40")
        capture("recortar")
        rule.onNodeWithText("Corte exacto").performScrollTo().performClick()
        rule.onNodeWithText("Guardar 1:30").performScrollTo().performClick()
        assertEquals(Triple(10_000L, 100_000L, true), result)
        rule.onNodeWithText("Hasta").performScrollTo().performTextReplacement("0:05")
        rule.onNodeWithText("Recortar video").performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun joinVideos() {
        var result = emptyList<String>()
        show { JoinForm(listOf("/v/1.mp4", "/v/2.mp4", "/v/3.mp4")) { result = it } }
        tapIcon("Bajar 1.mp4")
        tapIcon("Subir 3.mp4")
        capture("unir")
        rule.onAllNodesWithText("Unir videos").onLast().performClick()
        assertEquals(listOf("/v/2.mp4", "/v/3.mp4", "/v/1.mp4"), result)
    }

    @Test
    fun receiveFromAnotherApp() {
        val items = listOf("boda.mp4", "fiesta.mp4").map { io.github.niclar203.kofre.core.Incoming.Item(android.net.Uri.EMPTY, it, 40_000_000) }
        var chosen: ShareAction? = null
        var access by mutableStateOf(true)
        var operation by mutableStateOf<Operation?>(null)
        show { ShareForm(items, operation, access, {}) { chosen = it } }
        capture("recibir")
        tap("Convertir a audio")
        assertEquals(ShareAction.AUDIO, chosen)
        operation = Operation(R.string.op_copying, 0.4f)
        rule.onNodeWithText("Copiando… 40 %").assertExists()
        rule.onNodeWithText("Guardar en el teléfono").assertDoesNotExist()
        operation = null
        access = false
        tap("Abrir la app")
        assertEquals(ShareAction.OPEN_APP, chosen)
    }

    @Test
    fun bookmarks() {
        var list by mutableStateOf(listOf(Bookmark(725_000, "Empieza el capítulo 3"), Bookmark(3_730_000)))
        var opened = 0L
        show { BookmarkList(list, 5_025_000, { list = list + Bookmark(it) }, { opened = it }, { _, _ -> }, { at -> list = list.filter { it.positionMs != at } }) }
        capture("marcadores")
        tap("Marcar 1:23:45")
        assertEquals(3, list.size)
        tap("Empieza el capítulo 3")
        assertEquals(725_000, opened)
        tapIcon("Quitar marcador 12:05")
        assertEquals(listOf(3_730_000L, 5_025_000L), list.map { it.positionMs })
    }

    @Test
    fun cleanup() {
        fun entry(path: String, size: Long, days: Int = 120) = FileEntry(File("/storage/emulated/0/$path"), false, size, now - days * day, null)
        val report = CleanReport(
            apps = listOf(entry("Download/juego.apk", 180_000_000), entry("Download/editor.apk", 64_000_000)), unfinished = listOf(entry("Download/serie.mkv.crdownload", 900_000_000)),
            screenshots = (1..12).map { entry("Pictures/Screenshots/Captura $it.png", 1_500_000, 100 + it) },
            emptyFolders = listOf(FileEntry(File("/storage/emulated/0/Vieja app"), true, 0, now, 0), FileEntry(File("/storage/emulated/0/Trabajo/vacía"), true, 0, now, 0)),
            videos = listOf(HeavyVideo(entry("DCIM/Camera/playa.mp4", 2_400_000_000), 1_900_000_000)),
        )
        var state by mutableStateOf(ToolsState(clean = report, trashBytes = 1_200_000_000, freeBytes = 3_100_000_000, duplicatesProgress = 0.4f))
        var page = ""
        var deleted = emptyList<String>()
        var emptied = 0
        var reduced = emptyList<String>()
        show { CleanScreen(state, {}, {}, { page += "p" }, { page += "c" }, { l -> deleted = l.map { it.name } }, { emptied = it.size }) { l -> reduced = l.map { it.name } } }
        capture("limpieza")
        tap("Papelera")
        tap("Archivos repetidos")
        assertEquals("pc", page)
        tap("Instaladores (APK)")
        capture("limpieza-apk")
        tap("editor.apk")
        rule.onAllNodesWithText("Eliminar").onLast().performClick()
        assertEquals("Installers come already marked", listOf("juego.apk", "editor.apk"), deleted)
        state = state.copy(clean = report.copy(apps = emptyList()), duplicatesProgress = null)
        rule.onNodeWithText("Instaladores (APK)").assertDoesNotExist()
        rule.onNodeWithText("Capturas antiguas").performScrollTo().performClick()
        rule.onNodeWithText("Eliminar").assertIsNotEnabled()
        tap("Marcar todo")
        tap("Eliminar")
        assertEquals("Photos only if the user marks them", 12, deleted.size)
        tapIcon("Volver")
        rule.onNodeWithText("Carpetas vacías").performScrollTo().performClick()
        tap("Quitar")
        assertEquals(2, emptied)
        tapIcon("Volver")
        rule.onNodeWithText("Videos pesados").performScrollTo().performClick()
        tap("Marcar todo")
        capture("limpieza-videos")
        tap("Reducir peso")
        assertEquals(listOf("playa.mp4"), reduced)
        tapIcon("Volver")
        state = ToolsState(clean = CleanReport(), freeBytes = 3_100_000_000, duplicates = emptyList())
        rule.onNodeWithText("No hay nada que limpiar").assertIsDisplayed()
    }

    @Test
    fun lowSpace() {
        var pressed = ""
        show { LowSpaceDialog(SpaceCheck.Shortage(900_000_000, 400_000_000), {}, { pressed += "l" }) { pressed += "s" } }
        capture("poco-espacio")
        tap("Liberar espacio")
        tap("Seguir igual")
        assertEquals("ls", pressed)
    }

    private fun playing() = AudioState("/storage/emulated/0/Music/Río.flac", "Río", "Los Navegantes", true, 241_000, shuffle = true, repeat = 2)

    @Test
    fun nowPlaying() {
        mode = ThemeMode.DARK
        show { NowPlayingScreen(playing(), data, EqualizerSettings(), AudioActions(position = { 92_000 }), MusicActions()) {} }
        rule.onNodeWithText("1:32").assertExists()
        rule.onNodeWithContentDescription("Quitar de favoritos").assertExists()
        capture("reproduciendo")
    }

    @Test
    fun videoHeardInBackground() {
        mode = ThemeMode.DARK
        var watched: String? = null
        val video = "/storage/emulated/0/Movies/Boda.de.los.abuelos.1983.Dual.mkv"
        var state by mutableStateOf(AudioState(video, "Boda.de.los.abuelos.1983.Dual", "", true, 9_420_000))
        show { NowPlayingScreen(state, data, EqualizerSettings(), AudioActions(position = { 3_725_000 }, watchVideo = { watched = it }), MusicActions()) {} }
        capture("reproduciendo-video")
        tap("Ver video")
        assertEquals(video, watched)
        // A song has no video to go back to.
        state = playing()
        rule.waitForIdle()
        rule.onNodeWithText("Ver video").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "es-w852dp-h393dp-land-420dpi")
    fun nowPlayingLandscape() {
        show { NowPlayingScreen(playing(), data, EqualizerSettings(), AudioActions(position = { 92_000 }), MusicActions()) {} }
        capture("reproduciendo-acostado")
        rule.onNodeWithContentDescription("Pausar").assertIsDisplayed()
    }

    @Test
    fun equalizer() {
        var eq by mutableStateOf(EqualizerSettings())
        show { EqualizerControls(eq) { eq = it } }
        tap("Graves")
        assertEquals(EqualizerPreset.BASS.bands, eq.bands)
        assertTrue(eq.enabled)
        capture("ecualizador")
    }

    @Test
    fun converter() {
        var picked: VideoTool? = null
        show {
            ConvertScreen(
                listOf(
                    ConvertJob(1, "/v/Clase de historia.mp4", ConvertTask.Audio(ConvertOptions()), JobStatus.DONE, 1f, "/m/Clase de historia.mp3", 9_000_000),
                    ConvertJob(2, "/v/Mudo.mp4", ConvertTask.Audio(ConvertOptions()), JobStatus.FAILED, error = UserError(R.string.err_no_audio)),
                    ConvertJob(3, "/v/playa.mp4", ConvertTask.Compress(CompressPreset.MEDIUM), JobStatus.DONE, 1f, "/m/playa_720p.mp4", 12_000_000, 48_000_000),
                    ConvertJob(5, "/v/boda.avi", ConvertTask.Repair(RepairMode.QUICK), JobStatus.WAITING),
                    ConvertJob(4, "/v/Serie capítulo 1.mkv", ConvertTask.Audio(ConvertOptions(AudioFormat.FLAC)), JobStatus.RUNNING, 0.42f),
                ),
                ConvertActions(pick = { picked = it }),
            )
        }
        rule.onNodeWithText("42 % · FLAC").assertExists()
        capture("conversor")
        tap("Reducir peso")
        assertEquals(VideoTool.COMPRESS, picked)
        tap("Reparar video")
        assertEquals(VideoTool.REPAIR, picked)
    }

    @Test
    fun conversionOptions() {
        var result: ConvertOptions? = null
        var heard: Pair<Long, Long>? = null
        val info = SourceInfo(2_712_000, listOf(AudioTrackInfo(0, "aac", 2, 48000, "spa"), AudioTrackInfo(1, "ac3", 6, 48000, "eng")))
        show { ConvertOptionsForm(listOf("/v/Serie capítulo 1.mkv"), { info }, onPreview = { _, a, b -> heard = a to b }) { result = it } }
        rule.waitForIdle()
        capture("opciones")
        tap("Opus")
        tap("Pista 2 · eng · AC3 · 5.1")
        rule.onNodeWithText("Desde").performScrollTo().performTextInput("2:00")
        rule.onNodeWithText("Hasta").performTextInput("1:00")
        rule.onNodeWithText("Convertir").assertIsNotEnabled()
        rule.onNodeWithText("Hasta").performTextReplacement("3:30.5")
        rule.onNodeWithContentDescription("Desde: después").performScrollTo().performClick()
        tap("Escuchar")
        assertEquals(120_500L to 210_500L, heard)
        rule.onNodeWithText("Título").performScrollTo().performTextInput("Episodio")
        capture("opciones-recorte")
        rule.onNodeWithText("Convertir").performScrollTo().assertIsEnabled().performClick()
        assertEquals(ConvertOptions(AudioFormat.OPUS, 192, 1, 120_500, 210_500, "Episodio"), result)
    }

    @Test
    fun reduceSize() {
        var preset: CompressPreset? = null
        show { CompressForm(listOf("/v/playa.mp4"), { SourceInfo(83_000, listOf(AudioTrackInfo(0, "aac", 2, 48000)), 3840, 2160, 480_000_000) }) { preset = it } }
        rule.waitForIdle()
        capture("reducir-peso")
        tap("Baja (480p)")
        tap("Reducir peso")
        assertEquals(CompressPreset.SMALL, preset)
    }

    @Test
    fun videoControls() {
        mode = ThemeMode.BLACK
        var panel by mutableStateOf<Panel?>(null)
        val engine = VideoEngine(rule.activity)
        show {
            Box(Modifier.fillMaxSize().background(Color(0xFF27343A))) {
                Controls(engine, 0.3f, {}, true, {}, {}, {}, {}, {}, { panel = it }, {})
                panel?.let { Box(Modifier.align(Alignment.CenterEnd)) { OptionsPanel(it, engine, {}, onPanel = { n -> panel = n }) { panel = null } } }
            }
        }
        capture("video-controles")
        listOf("Escuchar en segundo plano", "Ventana flotante", "Bloquear pantalla", "Pista de audio", "Subtítulos", "Girar pantalla", "Velocidad")
            .forEach { rule.onNodeWithContentDescription(it).assertIsDisplayed() }
        tapIcon("Subtítulos")
        capture("video-subtitulos")
        tap("Desactivado")
        tapIcon("Más opciones")
        capture("video-mas")
        tap("Ecualizador")
        rule.onNodeWithText("Voz").assertExists()
    }

    @Test
    fun gestureGuide() {
        mode = ThemeMode.BLACK
        var done = false
        show { GestureGuide(15) { done = true } }
        rule.onNodeWithText("Doble toque a los lados: salta 15 segundos. En el centro: pausa").assertExists()
        capture("guia-gestos")
        tap("Entendido")
        assertTrue(done)
    }

    private fun sample(): File = File(rule.activity.cacheDir, "muestra.jpg").apply {
        val b = Bitmap.createBitmap(600, 400, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.drawColor(0xFF6FB7C9.toInt())
        c.drawRect(0f, 260f, 600f, 400f, android.graphics.Paint().apply { color = 0xFFE7C98A.toInt() })
        c.drawCircle(470f, 90f, 45f, android.graphics.Paint().apply { color = 0xFFFFF1B8.toInt() })
        outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 92, it) }
    }

    @Test
    fun photos() {
        mode = ThemeMode.BLACK
        val a = sample()
        val other = a.copyTo(File(a.parentFile, "otra.jpg"), overwrite = true)
        var saved: Pair<String, Int>? = null
        show { PhotoScreen(listOf(a.path, other.path), 0, PhotoActions(saveRotation = { p, t -> saved = p to t })) }
        rule.waitForIdle()
        Thread.sleep(1500)
        capture("foto")
        rule.onNodeWithText("1 de 2").assertExists()
        tapIcon("Girar")
        tap("Guardar giro")
        assertEquals(a.path to 1, saved)
        rule.onNodeWithContentDescription("Presentación").assertExists()
        tapIcon("Eliminar")
        rule.onNodeWithText("¿Eliminar \"muestra.jpg\"?").assertExists()
    }

    @Test
    fun editor() {
        mode = ThemeMode.BLACK
        val bitmap = android.graphics.BitmapFactory.decodeFile(sample().path)
        var saved: Pair<PhotoEdit, Boolean>? = null
        show { EditScreen(bitmap, false, false, {}, { e, r -> saved = e to r }) }
        rule.onNodeWithText("Guardar").assertIsNotEnabled()
        tap("1:1")
        capture("editor-recorte")
        tapIcon("Girar")
        tap("Ajustar")
        capture("editor-color")
        tap("Guardar")
        tap("Reemplazar")
        val (edit, replace) = saved!!
        assertTrue(replace)
        assertEquals(1, edit.quarterTurns)
        // Still square in pixels after rotating the 600×400 photo.
        assertEquals((edit.crop.right - edit.crop.left) * 400, (edit.crop.bottom - edit.crop.top) * 600, 1f)
    }

    @Test
    fun privateFolder() {
        var stage by mutableStateOf(VaultStage.WELCOME)
        var pin = ""
        var tried = ""
        show {
            VaultScreen(
                stage, emptyList(), null, wrong = tried.isNotEmpty(), checking = false, lockedFor = 0, biometricsOn = true, biometricsAvailable = true, phoneLock = true,
                onBack = {}, onPin = { tried = it }, onNewPin = { pin = it; stage = VaultStage.LOCKED }, onForgot = {}, onBiometric = {}, onToggleBiometric = {}, onChangePin = {},
                onOpen = {}, onRestore = {}, onDelete = {}, onCancel = {},
            )
        }
        capture("privada-bienvenida")
        tap("Crear PIN")
        rule.onNodeWithText("PIN").performTextInput("12a34")
        rule.onNodeWithText("Repite el PIN").performTextInput("9999")
        rule.onNodeWithText("No coincide con el anterior").assertExists()
        rule.onNodeWithText("Guardar").assertIsNotEnabled()
        rule.onNodeWithText("Repite el PIN").performTextReplacement("1234")
        tap("Guardar")
        assertEquals("1234", pin)
        capture("privada-pin")
        rule.onNodeWithText("PIN").performTextInput("1234")
        tap("Desbloquear")
        assertEquals("1234", tried)
        stage = VaultStage.OPEN
        rule.onNodeWithText("La carpeta privada está vacía").assertExists()
    }

    /** Text at 200 %: nothing important may end up out of reach. */
    @Test
    @Config(qualifiers = "es-w360dp-h640dp-320dpi", fontScale = 2f)
    fun largeText() {
        var view by mutableStateOf("galeria")
        show {
            when (view) {
                "galeria" -> GalleryScreen(
                    GalleryState(GalleryOrganizer.organize(library.visual, GalleryView()), ready = true), false, GalleryFilter.ALL, null, GalleryView(), emptySet(), emptyList(), 30, GalleryActions(),
                )
                "carpetas" -> GalleryView(videoFolders = true).let { v ->
                    GalleryScreen(galleryOf(library, GalleryFilter.ALL, null, v, emptySet()), false, GalleryFilter.ALL, null, v, emptySet(), emptyList(), 30, GalleryActions())
                }
                "ajustes" -> SettingsScreen(SettingsData(), {}, {}, {}, {}, {}, {}, {})
                else -> NowPlayingScreen(playing(), data, EqualizerSettings(), AudioActions(), MusicActions()) {}
            }
        }
        capture("grande-galeria")
        rule.onNodeWithText("Álbumes").performScrollTo().assertIsDisplayed()
        view = "carpetas"
        capture("grande-carpetas")
        rule.onNodeWithContentDescription("Opciones de Movies").assertIsDisplayed()
        view = "ajustes"
        capture("grande-ajustes")
        rule.onNodeWithText("Acerca de").performScrollTo().assertIsDisplayed()
        view = "musica"
        capture("grande-musica")
        rule.onNodeWithContentDescription("Pausar").assertIsDisplayed()
        rule.onNodeWithContentDescription("Temporizador para dormir").assertIsDisplayed()
    }

    @Test
    fun rotatedPhoto() {
        // A 3000×4000 photo on a 1080×2400 screen shows at 1080 wide; in landscape it must still fit.
        assertEquals(0.75f, sidewaysFit(Size(3000f, 4000f), IntSize(1080, 2400)), 0.001f)
        assertEquals(1f, sidewaysFit(Size.Unspecified, IntSize(1080, 2400)), 0f)
    }

    @Test
    fun permission() {
        var asked = false
        show { AccessRequest { asked = true } }
        tap("Permitir acceso")
        assertTrue(asked)
    }
}
