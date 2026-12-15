package io.github.niclar203.kofre

import androidx.compose.runtime.remember
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.MutableLongState
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.Image
import android.graphics.BitmapFactory
import androidx.compose.ui.res.stringResource

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.inspector.WindowInspector
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.IntSize
import io.github.niclar203.kofre.convert.AudioFormat
import io.github.niclar203.kofre.convert.AudioTrackInfo
import io.github.niclar203.kofre.convert.CompressPreset
import io.github.niclar203.kofre.convert.ConvertJob
import io.github.niclar203.kofre.convert.ConvertOptions
import io.github.niclar203.kofre.convert.ConvertTask
import io.github.niclar203.kofre.convert.JobStatus
import io.github.niclar203.kofre.convert.RepairMode
import io.github.niclar203.kofre.convert.SourceInfo
import io.github.niclar203.kofre.core.AlbumSort
import io.github.niclar203.kofre.core.AppIcon
import io.github.niclar203.kofre.core.Archives
import io.github.niclar203.kofre.core.Bookmark
import io.github.niclar203.kofre.core.CleanReport
import io.github.niclar203.kofre.core.CollectionsData
import io.github.niclar203.kofre.core.DateFilter
import io.github.niclar203.kofre.core.DuplicateGroup
import io.github.niclar203.kofre.core.EqualizerSettings
import io.github.niclar203.kofre.core.FileEntry
import io.github.niclar203.kofre.core.FileGroup
import io.github.niclar203.kofre.core.FilePattern
import io.github.niclar203.kofre.core.FolderUsage
import io.github.niclar203.kofre.core.Format
import io.github.niclar203.kofre.core.GalleryGroup
import io.github.niclar203.kofre.core.GalleryLayout
import io.github.niclar203.kofre.core.GalleryOrganizer
import io.github.niclar203.kofre.core.GalleryView
import io.github.niclar203.kofre.core.HeavyVideo
import io.github.niclar203.kofre.core.MediaFile
import io.github.niclar203.kofre.core.MediaKind
import io.github.niclar203.kofre.core.MusicSort
import io.github.niclar203.kofre.core.Numbering
import io.github.niclar203.kofre.core.OnConflict
import io.github.niclar203.kofre.core.Palette
import io.github.niclar203.kofre.core.PhotoEdit
import io.github.niclar203.kofre.core.PlaylistInfo
import io.github.niclar203.kofre.core.Progress
import io.github.niclar203.kofre.core.SearchFilter
import io.github.niclar203.kofre.core.SettingsData
import io.github.niclar203.kofre.core.SizeFilter
import io.github.niclar203.kofre.core.SpaceCheck
import io.github.niclar203.kofre.core.StorageReport
import io.github.niclar203.kofre.core.ThemeMode
import io.github.niclar203.kofre.core.Trash
import io.github.niclar203.kofre.core.UiText
import io.github.niclar203.kofre.core.UserError
import io.github.niclar203.kofre.player.AudioState
import io.github.niclar203.kofre.player.EqualizerPreset
import io.github.niclar203.kofre.player.VideoEngine
import io.github.niclar203.kofre.ui.AboutScreen
import io.github.niclar203.kofre.ui.AppTheme
import io.github.niclar203.kofre.ui.ArchiveScreen
import io.github.niclar203.kofre.ui.AudioActions
import io.github.niclar203.kofre.ui.BackupPasswordDialog
import io.github.niclar203.kofre.ui.BookmarkList
import io.github.niclar203.kofre.ui.CleanScreen
import io.github.niclar203.kofre.ui.CompressForm
import io.github.niclar203.kofre.ui.ConflictDialog
import io.github.niclar203.kofre.ui.Controls
import io.github.niclar203.kofre.ui.ConvertActions
import io.github.niclar203.kofre.ui.ConvertOptionsForm
import io.github.niclar203.kofre.ui.ConvertScreen
import io.github.niclar203.kofre.ui.CutForm
import io.github.niclar203.kofre.ui.DuplicatesScreen
import io.github.niclar203.kofre.ui.EditScreen
import io.github.niclar203.kofre.ui.EqualizerControls
import io.github.niclar203.kofre.ui.ExtractDialog
import io.github.niclar203.kofre.ui.FilesActions
import io.github.niclar203.kofre.ui.FilesScreen
import io.github.niclar203.kofre.ui.GalleryActions
import io.github.niclar203.kofre.ui.GalleryScreen
import io.github.niclar203.kofre.ui.GestureGuide
import io.github.niclar203.kofre.ui.JoinForm
import io.github.niclar203.kofre.ui.LowSpaceDialog
import io.github.niclar203.kofre.ui.MiniPlayer
import io.github.niclar203.kofre.ui.MusicActions
import io.github.niclar203.kofre.ui.MusicScreen
import io.github.niclar203.kofre.ui.NowPlayingScreen
import io.github.niclar203.kofre.ui.NumberForm
import io.github.niclar203.kofre.ui.OnBlack
import io.github.niclar203.kofre.ui.OptionsPanel
import io.github.niclar203.kofre.ui.Panel
import io.github.niclar203.kofre.ui.PhotoActions
import io.github.niclar203.kofre.ui.PhotoScreen
import io.github.niclar203.kofre.ui.RepairForm
import io.github.niclar203.kofre.ui.SearchScreen
import io.github.niclar203.kofre.ui.SelectForm
import io.github.niclar203.kofre.ui.SettingsScreen
import io.github.niclar203.kofre.ui.ShareAction
import io.github.niclar203.kofre.ui.ShareForm
import io.github.niclar203.kofre.ui.StorageScreen
import io.github.niclar203.kofre.ui.TrashScreen
import io.github.niclar203.kofre.ui.VaultScreen
import io.github.niclar203.kofre.ui.VaultStage
import io.github.niclar203.kofre.ui.VideoTool
import io.github.niclar203.kofre.ui.ViewOptions
import io.github.niclar203.kofre.ui.sidewaysFit
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
/**
 * The README screenshots: the main screens in English, with the Neon theme and made-up English data. The photos are drawings
 * made for this (`resources/showcase`), with no one's rights attached. They are written to build/screenshots/showcase-*.png.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "en-w393dp-h852dp-420dpi", application = App::class)
class ShowcaseTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val folder = TemporaryFolder()

    private var mode by mutableStateOf(ThemeMode.DARK)
    private val now = System.currentTimeMillis()
    private val day = 86_400_000L

    private fun photo(name: String, ago: Int, w: Int, h: Int): MediaFile {
        val file = File(folder.root, "DCIM/Camera/$name.jpg").apply { parentFile!!.mkdirs() }
        javaClass.getResourceAsStream("/showcase/$name.jpg")!!.use { input -> file.outputStream().use { input.copyTo(it) } }
        return MediaFile(file.path, MediaKind.IMAGE, file.length(), now - ago * day, width = w, height = h)
    }

    private val song = MediaFile("/storage/emulated/0/Music/Riverside.flac", MediaKind.AUDIO, 31_000_000, now, 241_000, "Riverside", "The Navigators", "Open Water")
    private val songs = listOf(
        song,
        MediaFile("/storage/emulated/0/Music/Northern Lights.mp3", MediaKind.AUDIO, 9_000_000, now, 213_000, "Northern Lights", "Aurora Lane", "Skies"),
        MediaFile("/storage/emulated/0/Music/Paper Planes.mp3", MediaKind.AUDIO, 8_000_000, now, 187_000, "Paper Planes", "The Navigators", "Open Water"),
        MediaFile("/storage/emulated/0/Music/Slow Morning.ogg", MediaKind.AUDIO, 7_000_000, now, 254_000, "Slow Morning", "June & the Bay", "Tides"),
        MediaFile("/storage/emulated/0/Music/Summer Tapes.m4a", MediaKind.AUDIO, 6_000_000, now, 199_000, "Summer Tapes", "Aurora Lane", "Skies"),
    )
    private val playing = AudioState(source = song.path, title = song.displayTitle, artist = song.artist, isPlaying = true, durationMs = song.durationMs)

    /**
     * The simulated Android on the computer can only decode images on the main thread: doing it on another one kills the process.
     * Only for these screenshots, the image loader works there. The app does not change.
     */
    @org.junit.Before
    @OptIn(coil3.annotation.DelicateCoilApi::class)
    fun imagenesEnElHiloPrincipal() {
        val main = kotlinx.coroutines.Dispatchers.Main.immediate
        coil3.SingletonImageLoader.setUnsafe(
            coil3.ImageLoader.Builder(rule.activity).fetcherCoroutineContext(main).decoderCoroutineContext(main).interceptorCoroutineContext(main).build()
        )
    }

    private fun show(content: @Composable () -> Unit) = rule.setContent {
        AppTheme(mode, Palette.NEON) { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { content() } }
    }

    /** Photos load separately: wait until they are drawn. */
    private fun capture(name: String) {
        repeat(12) { Thread.sleep(150); ShadowLooper.idleMainLooper(); rule.waitForIdle() }
        val view = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread {
            WindowInspector.getGlobalWindowViews().forEach { v ->
                val at = IntArray(2).also(v::getLocationOnScreen)
                Canvas(bitmap).apply { translate(at[0].toFloat(), at[1].toFloat()); v.draw(this) }
            }
        }
        File("build/screenshots/showcase-$name.png").apply { parentFile!!.mkdirs() }.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /**
     * The player as it looks mid-film. VLC only runs on a phone, so the engine is given a title, a position and the playing
     * state by hand, and one of the drawings stands in for the video frame.
     */
    private fun VideoEngine.pretend(title: String, positionMs: Long, durationMs: Long) {
        fun state(name: String) = VideoEngine::class.java.getDeclaredField("$name\$delegate").apply { isAccessible = true }.get(this)
        @Suppress("UNCHECKED_CAST")
        (state("title") as MutableState<String>).value = title
        @Suppress("UNCHECKED_CAST")
        (state("isPlaying") as MutableState<Boolean>).value = true
        (state("positionMs") as MutableLongState).longValue = positionMs
        (state("durationMs") as MutableLongState).longValue = durationMs
    }

    @Test
    fun showcase() {
        val photos = listOf(
            photo("sunset", 0, 900, 1200), photo("lake", 0, 1200, 900), photo("lights", 0, 1200, 900), photo("forest", 1, 900, 1200),
            photo("dunes", 1, 1200, 900), photo("night", 1, 900, 1200), photo("peaks", 3, 900, 1200), photo("coast", 3, 1200, 900),
        )
        val library = LibraryState(false, photos + songs)
        val data = CollectionsData(setOf(photos[0].path, song.path), listOf(PlaylistInfo(1, "Road trip", songs.map { it.path })))
        val root = File("/storage/emulated/0")
        val files = listOf(
            FileEntry(File(root, "DCIM/Camera"), true, 0, now, 214), FileEntry(File(root, "DCIM/Screenshots"), true, 0, now - day, 37),
            FileEntry(File(root, "DCIM/Holidays 2026.rar"), false, 1_240_000_000, now - 2 * day, null),
            FileEntry(File(root, "DCIM/Album backup.zip"), false, 318_000_000, now - 9 * day, null),
            FileEntry(File(root, "DCIM/Interview.mp3"), false, 41_000_000, now - 12 * day, null),
            FileEntry(File(root, "DCIM/Wedding speech.mp4"), false, 905_000_000, now - 30 * day, null),
            FileEntry(File(root, "DCIM/Subtitles.srt"), false, 64_000, now - 30 * day, null),
        )
        val archive = ArchiveState(
            File(root, "DCIM/Holidays 2026.rar"), "secret",
            listOf(
                Archives.Item("Holidays 2026/Beach day.mp4", false, 812_000_000), Archives.Item("Holidays 2026/Old town.mp4", false, 402_000_000),
                Archives.Item("Holidays 2026/Photos/IMG_2041.jpg", false, 4_100_000), Archives.Item("Holidays 2026/Photos/IMG_2042.jpg", false, 3_900_000),
                Archives.Item("Holidays 2026/Itinerary.pdf", false, 380_000),
            ),
        )
        val jobs = listOf(
            ConvertJob(4, "/v/Concert.mkv", ConvertTask.Audio(ConvertOptions(AudioFormat.FLAC)), JobStatus.RUNNING, 0.62f),
            ConvertJob(3, "/v/Beach day.mp4", ConvertTask.Compress(CompressPreset.MEDIUM), JobStatus.DONE, 1f, "/m/Beach day_720p.mp4", 120_000_000, 812_000_000),
            ConvertJob(1, "/v/Interview.mp4", ConvertTask.Audio(ConvertOptions()), JobStatus.DONE, 1f, "/m/Interview.mp3", 41_000_000),
        )
        val engine = VideoEngine(rule.activity).apply { pretend("Beach day", 754_000, 1_934_000) }
        val framePath = photos.first { it.name == "coast.jpg" }.path
        var page by mutableStateOf("gallery")
        var view by mutableStateOf(GalleryView())
        val tabs = listOf("gallery" to (Icons.Rounded.PhotoLibrary to R.string.tab_gallery), "files" to (Icons.Rounded.Folder to R.string.tab_files),
            "music" to (Icons.Rounded.LibraryMusic to R.string.tab_music), "convert" to (Icons.Rounded.Audiotrack to R.string.tab_convert))
        show {
            when (page) {
                "playing" -> NowPlayingScreen(playing, data, SettingsData().equalizer, AudioActions(position = { 92_000 }), MusicActions()) {}
                "archive" -> ArchiveScreen(archive, {}, {}) {}
                "video" -> Box(Modifier.fillMaxSize().background(Color.Black)) {
                    // Decoded here, on the main thread: elsewhere the simulated Android kills the process.
                    val frame = remember { BitmapFactory.decodeFile(framePath).asImageBitmap() }
                    Image(frame, null, Modifier.fillMaxWidth().aspectRatio(frame.width.toFloat() / frame.height).align(Alignment.Center), contentScale = ContentScale.Fit)
                    Controls(engine, null, {}, true, {}, {}, {}, {}, {}, {}, {})
                }
                "settings" -> SettingsScreen(SettingsData(theme = mode, palette = Palette.NEON), {}, {}, {}, {}, {}, {}, {}, icon = AppIcon.NEON)
                else -> Column {
                    Box(Modifier.weight(1f)) {
                        when (page) {
                            "gallery" -> GalleryScreen(GalleryState(GalleryOrganizer.organize(library.visual, view), ready = true), false, GalleryFilter.ALL, null, view, data.favorites, emptyList(), 30, GalleryActions())
                            "files" -> FilesScreen(FilesState(storages = listOf(Storage(root, true, 128_000_000_000, 41_000_000_000)), dir = File(root, "DCIM"), entries = files), FilesActions())
                            "music" -> MusicScreen(library, data, song.path, 30, MusicSort.TITLE, AudioActions(), MusicActions())
                            else -> ConvertScreen(jobs, ConvertActions())
                        }
                    }
                    if (page == "gallery" || page == "music") MiniPlayer(playing, AudioActions(position = { 92_000 })) {}
                    NavigationBar {
                        tabs.forEach { (key, t) -> NavigationBarItem(page == key, {}, { Icon(t.first, null) }, label = { Text(stringResource(t.second)) }) }
                    }
                }
            }
        }
        capture("gallery")
        view = GalleryView(GalleryLayout.MOSAIC)
        capture("gallery-mosaic")
        view = GalleryView()
        mode = ThemeMode.LIGHT
        capture("gallery-light")
        mode = ThemeMode.DARK
        for (p in listOf("files", "music", "playing", "convert")) { page = p; capture(p) }
        // The real player always uses a black theme.
        mode = ThemeMode.BLACK
        page = "video"
        capture("video")
        mode = ThemeMode.DARK
        page = "archive"
        rule.onNodeWithText("Holidays 2026").performClick()
        capture("archive")
        page = "settings"
        rule.onNodeWithText("App icon").performScrollTo()
        capture("icons")
    }
}
