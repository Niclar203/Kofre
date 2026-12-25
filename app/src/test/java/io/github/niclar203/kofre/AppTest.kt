package io.github.niclar203.kofre

import androidx.lifecycle.ViewModelProvider
import io.github.niclar203.kofre.core.ThemeMode
import io.github.niclar203.kofre.core.Palette
import androidx.core.view.WindowCompat
import android.Manifest
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performScrollTo
import io.github.niclar203.kofre.core.AppIcon
import androidx.media3.common.Player
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import io.github.niclar203.kofre.core.Collections
import io.github.niclar203.kofre.core.MediaLibrary
import io.github.niclar203.kofre.core.Settings
import io.github.niclar203.kofre.core.Trash
import io.github.niclar203.kofre.core.Vault
import io.github.niclar203.kofre.core.VaultSession
import io.github.niclar203.kofre.core.WatchHistory
import io.github.niclar203.kofre.player.AudioController
import io.github.niclar203.kofre.player.AudioFocus
import io.github.niclar203.kofre.player.AudioService
import io.github.niclar203.kofre.player.Playlist
import io.github.niclar203.kofre.player.QueueStore
import io.github.niclar203.kofre.player.VlcAudioPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.concurrent.CountDownLatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Starts the full app with its real manifest. The native part (VLC, FFmpeg) only runs on a phone. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [29], qualifiers = "es-w393dp-h852dp-420dpi", application = App::class)
class AppTest {
    @get:Rule
    val rule = createEmptyComposeRule()

    private val app: Application = ApplicationProvider.getApplicationContext()

    private fun allowFiles() =
        shadowOf(app).grantPermissions(Manifest.permission.WRITE_EXTERNAL_STORAGE, Manifest.permission.READ_EXTERNAL_STORAGE)

    private fun waitFor(text: String) = rule.waitUntil(15_000) {
        shadowOf(android.os.Looper.getMainLooper()).idle()
        rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    }

    private lateinit var service: ServiceController<AudioService>

    @Before
    fun preparar() {
        Settings.reset(); Collections.reset(); WatchHistory.reset(); Vault.reset()
        // On a phone, Android grants only this internal permission when the app is installed.
        shadowOf(app).grantPermissions("${app.packageName}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION")
        // The simulator does not bind services by itself: it is given the real AudioService.
        val intent = Intent("androidx.media3.session.MediaSessionService").setClass(app, AudioService::class.java)
        service = Robolectric.buildService(AudioService::class.java, intent).create()
        shadowOf(app).setComponentNameAndServiceForBindService(
            ComponentName(app, AudioService::class.java), service.get().onBind(intent),
        )
    }

    @After
    fun cerrar() {
        service.destroy()
    }

    @Test
    fun `without permission it explains why it needs it`() {
        ActivityScenario.launch(HomeActivity::class.java).use {
            rule.onNodeWithText("Da acceso a tus archivos").assertExists()
        }
    }

    @Test
    fun `with permission it opens and goes through the four sections`() {
        allowFiles()
        ActivityScenario.launch(HomeActivity::class.java).use { scenario ->
            waitFor("Nada por aquí todavía")
            rule.onNodeWithText("Archivos").performClick()
            waitFor("Memoria interna")
            rule.onNodeWithText("Convertir").performClick()
            rule.onNodeWithText("Reducir peso").assertExists()
            rule.onNodeWithText("Galería").performClick()
            rule.onNodeWithText("Álbumes").assertExists()
            // Rotating the phone must not close it or change section.
            rule.onNodeWithText("Convertir").performClick()
            scenario.recreate()
            rule.onNodeWithText("Reducir peso").assertExists()
        }
    }

    @Test
    fun `the video folders view turns on, turns off and is remembered`() {
        allowFiles()
        val none = "No se encontraron videos en el teléfono."
        ActivityScenario.launch(HomeActivity::class.java).use {
            waitFor("Álbumes")
            rule.onNodeWithContentDescription("Carpetas de videos").performClick()
            waitFor(none)
            rule.onNodeWithText("Álbumes").assertDoesNotExist()
        }
        Settings.reset()
        ActivityScenario.launch(HomeActivity::class.java).use {
            waitFor(none)
            rule.onNodeWithContentDescription("Carpetas de videos").performClick()
            waitFor("Álbumes")
        }
    }

    /** The clock of the simulator only moves when asked to: here, any wait before loading would last forever. */
    @Test
    fun `the gallery starts loading right away when the app opens`() {
        allowFiles()
        val free = CountDownLatch(1)
        // With the disk busy, the load is still waiting its turn while the screen is drawn.
        repeat(64) { CoroutineScope(Dispatchers.IO).launch { free.await() } }
        try {
            ActivityScenario.launch(HomeActivity::class.java).use { scenario ->
                lateinit var model: LibraryViewModel
                scenario.onActivity { model = ViewModelProvider(it)[LibraryViewModel::class.java] }
                rule.waitForIdle()
                assertTrue(model.state.value.loading)
                free.countDown()
                val end = System.nanoTime() + 10_000_000_000
                while (model.state.value.loading && System.nanoTime() < end) {
                    Thread.sleep(5)
                    shadowOf(android.os.Looper.getMainLooper()).idle()
                }
                assertFalse(model.state.value.loading)
            }
        } finally {
            free.countDown()
        }
    }

    @Test
    fun `the clock and battery follow the app's mode, not the phone's`() {
        allowFiles()
        ActivityScenario.launch(HomeActivity::class.java).use { scenario ->
            waitFor("Álbumes")
            // The simulator's phone is in light mode.
            fun darkIcons(theme: ThemeMode, palette: Palette): Pair<Boolean, Boolean> {
                Settings.get(app).update { it.copy(theme = theme, palette = palette) }
                rule.waitForIdle()
                var icons = false to false
                scenario.onActivity { a ->
                    icons = WindowCompat.getInsetsController(a.window, a.window.decorView).run { isAppearanceLightStatusBars to isAppearanceLightNavigationBars }
                }
                return icons
            }
            assertEquals(false to false, darkIcons(ThemeMode.DARK, Palette.PETROL))
            assertEquals(true to true, darkIcons(ThemeMode.LIGHT, Palette.PETROL))
            assertEquals("The red header and black bar call for light icons", false to false, darkIcons(ThemeMode.LIGHT, Palette.POSTER))
            assertEquals(true to true, darkIcons(ThemeMode.SYSTEM, Palette.PETROL))
            assertEquals(false to false, darkIcons(ThemeMode.BLACK, Palette.PETROL))
        }
    }

    @Test
    fun `the menus lead to each screen and back returns`() {
        allowFiles()
        ActivityScenario.launch(HomeActivity::class.java).use { scenario ->
            waitFor("Nada por aquí todavía")
            listOf("Papelera" to "La papelera está vacía", "Espacio usado" to "Archivos más grandes", "Archivos repetidos" to "Buscar", "Ajustes" to "Aspecto").forEach { (item, expected) ->
                rule.onNodeWithContentDescription("Más opciones").performClick()
                rule.onNodeWithText(item).performClick()
                waitFor(expected)
                scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
                waitFor("Nada por aquí todavía")
            }
            rule.onNodeWithContentDescription("Buscar").performClick()
            waitFor("Escribe parte del nombre, el artista o la carpeta. Las tildes no importan.")
            // Rotating with a screen open keeps it.
            scenario.recreate()
            waitFor("Escribe parte del nombre, el artista o la carpeta. Las tildes no importan.")
        }
    }

    @Test
    fun `videos and songs saved without telling Android appear while the app is open`() {
        allowFiles()
        val root = MediaLibrary.storageRoots(app).first()
        fun save(path: String) = File(root, path).apply { parentFile!!.mkdirs(); writeText("contenido") }
        val model = LibraryViewModel(app)
        fun waitUntil(ready: () -> Boolean) = rule.waitUntil(15_000) { shadowOf(android.os.Looper.getMainLooper()).idle(); ready() }
        fun shown() = (model.state.value.videos + model.state.value.audio).map { it.path }.toSet()
        fun idle() = model.refreshing.value == Refreshing()

        model.refreshNow()
        assertTrue("Without access there is nothing to refresh", idle())
        val first = save("Cosas/Lejos/primero.mp4")
        model.start()
        waitUntil { shown() == setOf(first.path) }
        assertTrue("The automatic search shows nothing", idle())

        // Tapping many times in a row is a single refresh.
        val video = save("VidMate/download/bajado.mp4")
        val song = save("Music/canción.mp3")
        repeat(50) { model.refreshNow() }
        assertTrue(model.refreshing.value.pulling)
        waitUntil { shown() == setOf(first.path, video.path, song.path) }
        waitUntil { idle() }

        // Without doing anything, it shows up on its own a few seconds later.
        val alone = save("VidMate/download/solo.mp4")
        waitUntil { alone.path in shown() }

        model.forget(listOf(first, video, song, alone).onEach { it.delete() })
        waitUntil { shown().isEmpty() }
        model.stop()
        model.refreshNow()
        assertTrue("Nothing is left running when the app is not in view", idle())
        listOf("VidMate", "Cosas", "Music").forEach { File(root, it).deleteRecursively() }
    }

    @Test
    fun `deleting from the file manager goes to the trash and can be undone`() {
        allowFiles()
        val root = MediaLibrary.storageRoots(app).first()
        val file = File(root, "Download/nota.txt").apply { parentFile!!.mkdirs(); writeText("importante") }
        ActivityScenario.launch(HomeActivity::class.java).use {
            waitFor("Nada por aquí todavía")
            rule.onNodeWithText("Archivos").performClick()
            waitFor("Descargas")
            rule.onNodeWithText("Descargas").performClick()
            waitFor("nota.txt")
            rule.onNodeWithText("nota.txt").performTouchInput { longClick() }
            rule.onNodeWithContentDescription("Eliminar").performClick()
            rule.onNodeWithText("Mover a la papelera").performClick()
            waitFor("Deshacer")
            assertFalse(file.exists())
            assertEquals(1, Trash.list(listOf(root)).size)
            rule.onNodeWithText("Deshacer").performClick()
            waitFor("nota.txt")
            assertEquals("importante", file.readText())
        }
        file.delete()
    }

    @Test
    @Config(qualifiers = "en-w1280dp-h800dp-xhdpi")
    fun `on a tablet and in English the bar goes on the side`() {
        allowFiles()
        ActivityScenario.launch(HomeActivity::class.java).use { scenario ->
            waitFor("Nothing here yet")
            rule.onNodeWithText("Files").performClick()
            waitFor("Internal storage")
            scenario.onActivity { a ->
                val v = a.window.decorView
                val b = android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888)
                v.draw(android.graphics.Canvas(b))
                File("build/screenshots/tableta.png").apply { parentFile!!.mkdirs() }.outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            }
            assertTrue(rule.onAllNodesWithText("Music").fetchSemanticsNodes().any { it.boundsInRoot.right < 400 })
        }
    }

    @Test
    fun `the chosen language overrides the phone's`() {
        Settings.get(app).update { it.copy(language = "pt") }
        ActivityScenario.launch(HomeActivity::class.java).use { rule.onNodeWithText("Dê acesso aos seus arquivos").assertExists() }
        java.util.Locale.setDefault(java.util.Locale.forLanguageTag("es"))
    }

    @Test
    fun `a private photo or video does not open with the folder locked`() {
        val secret = File(app.filesDir, "privado/x/foto.jpg").apply { parentFile!!.mkdirs(); writeText("x") }
        VaultSession.lock()
        Playlist.photos = listOf(secret.path)
        ActivityScenario.launch<PhotoActivity>(Intent(app, PhotoActivity::class.java).putExtra("ruta", secret.path)).use {
            assertEquals(androidx.lifecycle.Lifecycle.State.DESTROYED, it.state)
        }
        secret.delete()
    }

    @Test
    fun `the private folder locks when leaving the app`() {
        Vault.get(app).setPin("1234")
        VaultSession.unlock()
        ActivityScenario.launch(VaultActivity::class.java).use {
            waitFor("La carpeta privada está vacía")
            it.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
            assertFalse(VaultSession.unlocked)
            it.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
            waitFor("Desbloquear")
        }
    }

    @Test
    fun `leaving halfway through a PIN change requires identifying again`() {
        Vault.get(app).setPin("1234")
        VaultSession.unlock()
        ActivityScenario.launch(VaultActivity::class.java).use {
            waitFor("La carpeta privada está vacía")
            rule.onNodeWithContentDescription("Más opciones").performClick()
            rule.onNodeWithText("Cambiar PIN").performClick()
            waitFor("Repite el PIN")
            it.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
            it.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
            waitFor("Desbloquear")
            rule.onNodeWithText("Repite el PIN").assertDoesNotExist()
        }
    }

    @Test
    fun `the queue is restored when the service starts again`() {
        service.destroy()
        val song = File(app.filesDir, "tema.mp3").apply { writeText("x") }
        QueueStore(app).write(QueueStore.Saved(listOf(QueueStore.Song(song.path, "Tema", "Ana", "", 200_000)), 0, 61_000, 0, 1f))
        preparar()
        val controller = AudioController(app)
        controller.connect()
        rule.waitUntil(10_000) {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            controller.state.value.source != null
        }
        assertEquals("Tema", controller.state.value.title)
        assertFalse("It must not start playing by itself", controller.state.value.isPlaying)
        assertEquals(61_000L, controller.position())
        controller.disconnect()
        song.delete()
    }

    @Test
    fun `it offers to open photos, videos and audio from other apps`() {
        fun handler(type: String) = app.packageManager
            .queryIntentActivities(Intent(Intent.ACTION_VIEW).setDataAndType(android.net.Uri.parse("content://x/1"), type), 0)
            .map { it.activityInfo.name.substringAfterLast('.') }
        assertEquals(listOf("VideoActivity"), handler("video/x-matroska"))
        assertEquals(listOf("PhotoActivity"), handler("image/jpeg"))
        assertEquals(listOf("HomeActivity"), handler("audio/flac"))
        assertTrue(handler("text/plain").isEmpty())
    }

    /** The icons in the app drawer: the names of the enabled entry points. */
    private fun launchers() = app.packageManager
        .queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(app.packageName), 0)

    @Test
    fun `changing the icon always leaves exactly one`() {
        assertEquals(AppIcon.NEON, AppIcon.current(app))
        // Freshly installed, only the default icon's entry point is enabled.
        assertEquals(listOf("io.github.niclar203.kofre.MainActivity"), launchers().map { it.activityInfo.name })
        val seen = mutableSetOf<Int>()
        for (icon in AppIcon.entries.drop(1) + AppIcon.NEON) {
            AppIcon.use(app, icon)
            assertEquals(icon, AppIcon.current(app))
            val only = launchers().single().activityInfo
            assertEquals("io.github.niclar203.kofre.HomeActivity", only.targetActivity)
            seen += only.iconResource
        }
        assertEquals("Each entry point has its own drawing", AppIcon.entries.size, seen.size)
    }

    @Test
    fun `all the icons have exactly the same size`() {
        fun shape(id: Int): List<Boolean> {
            val bitmap = android.graphics.Bitmap.createBitmap(432, 432, android.graphics.Bitmap.Config.ARGB_8888)
            app.getDrawable(id)!!.apply { setBounds(0, 0, 432, 432) }.draw(android.graphics.Canvas(bitmap))
            return IntArray(432 * 432).also { bitmap.getPixels(it, 0, 432, 0, 0, 432, 432) }.map { it ushr 24 > 127 }
        }
        val first = shape(AppIcon.NEON.drawing)
        assertTrue(first.any { it } && first.any { !it })
        for (icon in AppIcon.entries) {
            assertEquals(icon.name, first, shape(icon.drawing))
            assertTrue("The background of ${icon.name} fills the canvas", shape(icon.background).all { it })
        }
    }

    @Test
    fun `choosing an icon changes the theme and closes the app`() {
        allowFiles()
        ActivityScenario.launch(HomeActivity::class.java).use { scenario ->
            waitFor("Nada por aquí todavía")
            rule.onNodeWithContentDescription("Más opciones").performClick()
            rule.onNodeWithText("Ajustes").performClick()
            rule.onNodeWithText("Icono de la app").performScrollTo()
            rule.onAllNodesWithText("Mango")[1].performScrollTo().performClick()
            rule.onNodeWithText("Usar también el tema Mango").assertExists()
            rule.onNodeWithText("Cambiar icono").performClick()
            rule.waitForIdle()
            assertEquals(AppIcon.MANGO, AppIcon.current(app))
            assertEquals(Palette.MANGO, Settings.get(app).value.palette)
            if (scenario.state != androidx.lifecycle.Lifecycle.State.DESTROYED) scenario.onActivity { assertTrue(it.isFinishing) }
        }
        AppIcon.use(app, AppIcon.NEON)
    }

    @Test
    fun `the queue respects shuffle, adding and removing`() {
        val player = VlcAudioPlayer(app)
        val songs = (1..20).map { VlcAudioPlayer.mediaItem("/m/$it.mp3", "Tema $it") }
        fun order() = List(player.mediaItemCount) { player.getMediaItemAt(it).mediaId }
        player.setMediaItems(songs, 4, 0)
        assertEquals(4, player.currentMediaItemIndex)

        player.shuffleModeEnabled = true
        assertEquals("The current song does not change when shuffling", "/m/5.mp3", player.currentMediaItem?.mediaId)
        assertEquals(songs.map { it.mediaId }.toSet(), order().toSet())
        player.shuffleModeEnabled = false
        assertEquals(songs.map { it.mediaId }, order())
        assertEquals("/m/5.mp3", player.currentMediaItem?.mediaId)

        player.removeMediaItem(0)
        assertEquals("/m/5.mp3", player.currentMediaItem?.mediaId)
        player.addMediaItem(VlcAudioPlayer.mediaItem("/m/extra.mp3", "Extra"))
        assertEquals("/m/extra.mp3", order().last())
        player.seekToNextMediaItem()
        assertEquals("/m/6.mp3", player.currentMediaItem?.mediaId)
        player.repeatMode = Player.REPEAT_MODE_ALL
        player.clearMediaItems()
        assertEquals(0, player.mediaItemCount)
        player.release()
    }

    @Test
    fun `the interface connects to the audio service and sends it commands`() {
        val controller = AudioController(app)
        controller.connect()
        val idle = { shadowOf(android.os.Looper.getMainLooper()).idle() }
        idle()
        assertEquals(null, controller.state.value.source)
        controller.toggleShuffle()
        controller.cycleRepeat()
        controller.setSpeed(1.5f)
        idle()
        assertTrue(controller.state.value.shuffle)
        assertEquals(Player.REPEAT_MODE_ALL, controller.state.value.repeat)
        assertEquals(1.5f, controller.state.value.speed)
        controller.disconnect()
    }

    @Test
    fun `after a call it only resumes if it was playing`() {
        var playing = true
        val focus = AudioFocus(app, false, { playing }, { playing = false }, { playing = true }, {})
        assertTrue(focus.request())
        val manager = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val listener = shadowOf(manager).lastAudioFocusRequest!!.listener!!
        val change: (Int) -> Unit = { listener.onAudioFocusChange(it) }
        change(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        assertFalse(playing)
        change(AudioManager.AUDIOFOCUS_GAIN)
        assertTrue(playing)
        playing = false
        change(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        change(AudioManager.AUDIOFOCUS_GAIN)
        assertFalse("The user had paused it", playing)
        focus.abandon()
    }
}
