package io.github.niclar203.kofre

import io.github.niclar203.kofre.core.FileOps
import io.github.niclar203.kofre.core.Format
import io.github.niclar203.kofre.core.MediaKind
import io.github.niclar203.kofre.core.MediaTypes
import io.github.niclar203.kofre.core.CancelledError
import io.github.niclar203.kofre.core.TextSearch
import io.github.niclar203.kofre.core.WatchHistory
import io.github.niclar203.kofre.core.SortBy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import io.github.niclar203.kofre.core.AppInstaller
import io.github.niclar203.kofre.core.FolderNames
import io.github.niclar203.kofre.player.VideoHandoff
import java.io.File
import java.io.IOException

class CoreTest {
    @get:Rule
    val temp = TemporaryFolder()

    private fun file(dir: File, name: String, text: String = "x") = File(dir, name).apply { writeText(text) }

    @Test
    fun `recognises types regardless of case`() {
        assertEquals(MediaKind.VIDEO, MediaTypes.kindOf("Peli.MKV"))
        assertEquals(MediaKind.VIDEO, MediaTypes.kindOf("/sdcard/a.b/clase.rmvb"))
        assertEquals(MediaKind.AUDIO, MediaTypes.kindOf("tema.flac"))
        assertEquals(MediaKind.IMAGE, MediaTypes.kindOf("IMG.HEIC"))
        assertEquals(MediaKind.OTHER, MediaTypes.kindOf("sin_extension"))
        assertEquals(MediaKind.OTHER, MediaTypes.kindOf("/sdcard/carpeta.mp4/leeme"))
        assertEquals(MediaKind.OTHER, MediaTypes.kindOf("/sdcard/.mp4"))
    }

    @Test
    fun `no extension belongs to two types`() {
        assertTrue((MediaTypes.video intersect MediaTypes.audio).isEmpty())
        assertTrue((MediaTypes.video intersect MediaTypes.image).isEmpty())
        assertTrue((MediaTypes.audio intersect MediaTypes.image).isEmpty())
    }

    @Test
    fun `durations round trip`() {
        assertEquals("1:05", Format.duration(65_000))
        assertEquals("1:02:05", Format.duration(3_725_000))
        assertEquals(65_000L, Format.parseDuration("1:05"))
        assertEquals(3_725_000L, Format.parseDuration("1:02:05"))
        assertEquals(90_000L, Format.parseDuration("90"))
        assertEquals(90_500L, Format.parseDuration("1:30.5"))
        assertEquals(90_050L, Format.parseDuration("1:30,05"))
        assertEquals(65_300L, Format.parseDuration(Format.precise(65_350)))
        listOf("", "a", "1:75", "1:2:3:4", "-5", "1::2", "1.2.3", "1:30.", "1.5:20", "99999999999").forEach { assertNull(it, Format.parseDuration(it)) }
    }

    @Test
    fun `natural order with folders first`() {
        val dir = temp.newFolder()
        listOf("cap 10.mp4", "cap 2.mp4", "Árbol.mp4", "zeta.mp4", ".oculto").forEach { file(dir, it) }
        File(dir, "zzz").mkdir()
        val asc = FileOps.list(dir, showHidden = false, sort = SortBy.NAME, descending = false)!!.map { it.name }
        assertEquals(listOf("zzz", "Árbol.mp4", "cap 2.mp4", "cap 10.mp4", "zeta.mp4"), asc)
        val desc = FileOps.list(dir, showHidden = true, sort = SortBy.NAME, descending = true)!!.map { it.name }
        assertEquals("zzz", desc.first())
        assertTrue(".oculto" in desc)
    }

    @Test
    fun `copying never overwrites`() {
        val from = temp.newFolder()
        val to = temp.newFolder()
        val source = file(from, "foto.jpg", "nueva")
        file(to, "foto.jpg", "vieja")
        val copy = FileOps.copy(source, to)
        assertEquals("foto (1).jpg", copy.name)
        assertEquals("vieja", File(to, "foto.jpg").readText())
        assertEquals("nueva", copy.readText())
        assertTrue(source.exists())
    }

    @Test
    fun `copying folders keeps the content and reports the bytes`() {
        val from = File(temp.newFolder(), "viaje").apply { mkdirs() }
        file(from, "a.txt", "12345")
        File(from, "sub").mkdir()
        file(File(from, "sub"), "b.txt", "678")
        var bytes = 0L
        val copy = FileOps.copy(from, temp.newFolder()) { bytes += it }
        assertEquals("678", File(copy, "sub/b.txt").readText())
        assertEquals(8L, bytes)
    }

    @Test
    fun `cancelling a copy leaves no leftovers`() {
        val to = temp.newFolder()
        val source = file(temp.newFolder(), "video.mp4", "contenido")
        assertThrows(CancelledError::class.java) { FileOps.copy(source, to, isCancelled = { true }) }
        assertEquals(0, to.list()!!.size)
        assertTrue(source.exists())
    }

    @Test
    fun `a folder cannot be put inside itself`() {
        val dir = temp.newFolder()
        val inner = File(dir, "dentro").apply { mkdir() }
        assertThrows(IOException::class.java) { FileOps.move(dir, inner) }
        assertThrows(IOException::class.java) { FileOps.copy(dir, dir) }
        assertTrue(inner.exists())
    }

    @Test
    fun `moving to the same folder changes nothing`() {
        val dir = temp.newFolder()
        val f = file(dir, "a.mp3")
        assertEquals(f, FileOps.move(f, dir))
        assertEquals(listOf("a.mp3"), dir.list()!!.toList())
    }

    @Test
    fun `renaming validates and protects what exists`() {
        val dir = temp.newFolder()
        val a = file(dir, "a.mp3", "A")
        file(dir, "b.mp3", "B")
        assertThrows(IOException::class.java) { FileOps.rename(a, "b.mp3") }
        assertThrows(IOException::class.java) { FileOps.rename(a, "../fuera.mp3") }
        assertEquals("B", File(dir, "b.mp3").readText())
        assertEquals("c.mp3", FileOps.rename(a, "c.mp3").name)
        assertNotNull(FileOps.validateName("  "))
        assertNull(FileOps.validateName("Canción de cuna.mp3"))
    }

    @Test
    fun `search ignores accents, case and order`() {
        fun found(query: String, vararg fields: String) = TextSearch.matches(TextSearch.words(query), *fields)
        assertTrue(found("cancion", "Canción de cuna.mp3"))
        assertTrue(found("CUNA canción", "cancion_de-cuna.mp3"))
        assertTrue(found("navegantes rio", "Río.flac", "Los Navegantes"))
        assertFalse(found("cuna perro", "Canción de cuna.mp3"))
        assertFalse("An empty search does not return everything", found("   ", "algo"))
    }

    @Test
    fun `only useful positions are remembered`() {
        assertTrue(WatchHistory.shouldResume(60_000, 600_000))
        assertFalse(WatchHistory.shouldResume(5_000, 600_000))
        assertFalse(WatchHistory.shouldResume(595_000, 600_000))
        assertFalse(WatchHistory.shouldResume(20_000, 40_000))
    }

    @Test
    fun `folders with the same name say where they are from`() {
        val sd = "/storage/1A2B-3C4D"
        val o = FolderNames.origins(
            listOf(
                "/storage/emulated/0/WhatsApp/Media/WhatsApp Video/Private",
                "/storage/emulated/0/WhatsApp/Media/WhatsApp Animated Gifs/Private",
                "/storage/emulated/0/Movies", "$sd/Movies", "$sd/Videos/Viaje/Clips", "/storage/emulated/0/DCIM/Viaje/Clips",
                "/storage/emulated/0/Camera", "$sd/Musica/Unica",
            ),
        )
        // The folder above is enough.
        assertEquals(FolderNames.Origin(null, listOf("WhatsApp Video")), o["/storage/emulated/0/WhatsApp/Media/WhatsApp Video/Private"])
        assertEquals(FolderNames.Origin(null, listOf("WhatsApp Animated Gifs")), o["/storage/emulated/0/WhatsApp/Media/WhatsApp Animated Gifs/Private"])
        // Directly on the storage: the storage is named.
        assertEquals(FolderNames.Origin("/storage/emulated/0", emptyList()), o["/storage/emulated/0/Movies"])
        assertEquals(FolderNames.Origin(sd, emptyList()), o["$sd/Movies"])
        // If the folder above also matches, it climbs until they differ.
        assertEquals(FolderNames.Origin(null, listOf("Videos", "Viaje")), o["$sd/Videos/Viaje/Clips"])
        assertEquals(FolderNames.Origin(null, listOf("DCIM", "Viaje")), o["/storage/emulated/0/DCIM/Viaje/Clips"])
        // Those that are not repeated get nothing.
        assertNull(o["/storage/emulated/0/Camera"])
        assertNull(o["$sd/Musica/Unica"])
        // Case aside, they look the same.
        assertEquals(2, FolderNames.origins(listOf("/storage/emulated/0/a/Fotos", "/storage/emulated/0/b/fotos")).size)
        assertEquals("/storage/emulated/0", FolderNames.root("/storage/emulated/0/a"))
        assertEquals(sd, FolderNames.root("$sd/a/b"))
        assertNull(FolderNames.root("/data/a"))
    }

    @Test
    fun `the choice made in the video is respected in audio mode and restored once when going back`() {
        val path = "/storage/emulated/0/Movies/doble.mkv"
        VideoHandoff.put(path, VideoHandoff.Choice(audioTrack = 2, audioDelayMs = -300))
        // Audio mode checks it as many times as needed (repeat, seek).
        assertEquals(2, VideoHandoff.peek(path)?.audioTrack)
        assertEquals(2, VideoHandoff.peek(path)?.audioTrack)
        // When going back to the video it is used and forgotten.
        assertEquals(VideoHandoff.Choice(2, -300), VideoHandoff.take(path))
        assertNull(VideoHandoff.take(path))
        assertNull(VideoHandoff.peek("/otro.mkv"))
    }

    @Test
    fun `from a multi-part bundle the parts that work on this phone are installed`() {
        val arm64 = listOf("arm64-v8a", "armeabi-v7a", "armeabi")
        // Like an .xapk: parts at the root, one per processor and per language, plus game data.
        val xapk = listOf(
            "manifest.json", "icon.png", "com.juego.apk", "config.arm64_v8a.apk", "config.x86_64.apk", "config.es.apk",
            "config.xxhdpi.apk", "Android/obb/com.juego/main.1.com.juego.obb",
        )
        assertEquals(
            AppInstaller.Contents(listOf("com.juego.apk", "config.arm64_v8a.apk", "config.es.apk", "config.xxhdpi.apk"), hasObb = true),
            AppInstaller.choose(xapk, arm64),
        )
        // Like an .apks or .apkm: "base.apk" and "split_config.*.apk"; on an x86 phone the x86 part is kept.
        val apks = listOf("base.apk", "split_config.armeabi_v7a.apk", "split_config.x86.apk", "split_config.en.apk", "info.json")
        assertEquals(listOf("base.apk", "split_config.x86.apk", "split_config.en.apk"), AppInstaller.choose(apks, listOf("x86")).parts)
        // With no app inside.
        assertEquals(AppInstaller.Contents(emptyList(), false), AppInstaller.choose(listOf("leeme.txt", "carpeta/"), arm64))
        assertTrue(AppInstaller.isInstallable("Juego.XAPK"))
        assertTrue(AppInstaller.isInstallable("app.apk"))
        assertFalse(AppInstaller.isInstallable("app.zip"))
    }

    @Test
    fun `sliding marks or unmarks the whole range`() {
        val keys = listOf("a", "b", "c", "d", "e", "f")
        // Forwards and backwards, the range includes both ends.
        assertEquals(setOf("b", "c", "d"), io.github.niclar203.kofre.ui.dragSelection(keys, emptySet(), 1, 3, adding = true))
        assertEquals(setOf("b", "c", "d"), io.github.niclar203.kofre.ui.dragSelection(keys, emptySet(), 3, 1, adding = true))
        // What was already marked outside the range is respected.
        assertEquals(setOf("a", "e", "f"), io.github.niclar203.kofre.ui.dragSelection(keys, setOf("a", "f"), 4, 4, adding = true))
        // Starting on a marked one, the range is unmarked.
        assertEquals(setOf("a", "f"), io.github.niclar203.kofre.ui.dragSelection(keys, keys.toSet(), 1, 4, adding = false))
    }
}
