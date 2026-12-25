package io.github.niclar203.kofre.core

import org.json.JSONObject
import org.json.JSONArray
import android.content.Context
import android.content.SharedPreferences
import androidx.annotation.StringRes
import io.github.niclar203.kofre.R
import io.github.niclar203.kofre.convert.AudioFormat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class ThemeMode(@param:StringRes val label: Int) {
    SYSTEM(R.string.theme_system), LIGHT(R.string.theme_light), DARK(R.string.theme_dark), BLACK(R.string.theme_black), OLED(R.string.theme_oled)
}

enum class Palette(@param:StringRes val label: Int) {
    NEON(R.string.palette_neon), VIOLET(R.string.palette_violet), DUSK(R.string.palette_dusk), MANGO(R.string.palette_mango),
    MINT(R.string.palette_mint), LIVELY(R.string.palette_lively), JUNGLE(R.string.palette_jungle),
    PETROL(R.string.palette_petrol), OCEAN(R.string.palette_ocean), FOREST(R.string.palette_forest),
    SUNSET(R.string.palette_sunset), PLUM(R.string.palette_plum), GRAPHITE(R.string.palette_graphite),
    /** Also changes the shapes and the header: see ui/Cartel.kt. */
    POSTER(R.string.palette_poster),
    PHONE(R.string.palette_phone),
}

enum class SubtitleSize(@param:StringRes val label: Int, val relative: Int) {
    SMALL(R.string.size_small, 20), NORMAL(R.string.size_normal, 16), LARGE(R.string.size_large, 12), HUGE(R.string.size_huge, 8)
}

enum class GalleryLayout(@param:StringRes val label: Int) {
    GRID(R.string.layout_grid), MOSAIC(R.string.layout_mosaic), LIST(R.string.layout_list), FEED(R.string.layout_feed)
}

enum class GallerySort(@param:StringRes val label: Int) {
    ARRIVED(R.string.sort_arrived), ORIGINAL(R.string.sort_original), NAME(R.string.sort_name),
    SIZE(R.string.sort_size), DURATION(R.string.sort_duration), TYPE(R.string.sort_type),
}

enum class GalleryGroup(@param:StringRes val label: Int) {
    DAY(R.string.group_day), MONTH(R.string.group_month), YEAR(R.string.group_year),
    FOLDER(R.string.group_folder), TYPE(R.string.group_type), NONE(R.string.group_none),
}

enum class AlbumSort(@param:StringRes val label: Int) {
    RECENT(R.string.album_recent), NAME(R.string.sort_name), COUNT(R.string.album_count), SIZE(R.string.sort_size)
}

enum class MusicSort(@param:StringRes val label: Int) {
    TITLE(R.string.sort_title), ARTIST(R.string.sort_artist), ALBUM(R.string.sort_album),
    RECENT(R.string.sort_arrived), ORIGINAL(R.string.sort_original), DURATION(R.string.sort_duration),
}

data class GalleryView(
    val layout: GalleryLayout = GalleryLayout.GRID,
    val columns: Int = 3,
    val sort: GallerySort = GallerySort.ARRIVED,
    val descending: Boolean = true,
    val group: GalleryGroup = GalleryGroup.DAY,
    val albumSort: AlbumSort = AlbumSort.RECENT,
    val showNames: Boolean = false,
    /** Shows the folders with videos instead of the individual photos and videos. */
    val videoFolders: Boolean = false,
    val folderSort: AlbumSort = AlbumSort.NAME,
)

data class EqualizerSettings(
    val enabled: Boolean = false,
    val preamp: Float = 0f,
    val bands: List<Float> = List(BANDS) { 0f },
) {
    companion object {
        const val BANDS = 10
        const val LIMIT = 15f
    }
}

data class SettingsData(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val palette: Palette = Palette.PETROL,
    /** "" follows the phone's language. */
    val language: String = "",
    val startTab: Int = 0,
    val skipSeconds: Int = 10,
    val autoNext: Boolean = true,
    val resumeVideos: Boolean = true,
    val resumeAudio: Boolean = true,
    val gestures: Boolean = true,
    val gestureGuideSeen: Boolean = false,
    val subtitleSize: SubtitleSize = SubtitleSize.NORMAL,
    /** Days something stays in the trash; 0 = until emptied by hand. */
    val trashDays: Int = 30,
    val convertFormat: AudioFormat = AudioFormat.MP3,
    val convertBitrate: Int = 192,
    /** "" uses Music/Convertidos. */
    val outputDir: String = "",
    val slideSeconds: Int = 4,
    val slideShuffle: Boolean = false,
    val stripLocation: Boolean = false,
    val hiddenFolders: Set<String> = emptySet(),
    val gallery: GalleryView = GalleryView(),
    val musicSort: MusicSort = MusicSort.TITLE,
    /** Music is shown by folders instead of by songs, artists… */
    val musicFolders: Boolean = false,
    val musicFolderSort: AlbumSort = AlbumSort.NAME,
    val fileSort: SortBy = SortBy.NAME,
    val fileDescending: Boolean = false,
    val showHidden: Boolean = false,
    val gridFiles: Boolean = false,
    val equalizer: EqualizerSettings = EqualizerSettings(),
    /** The user's correction, in every video, to the measured Bluetooth latency. */
    val bluetoothDelayMs: Int = 0,
)

/** Settings for the whole app. There is a single live copy, and every change is saved at once. */
class Settings private constructor(context: Context) {
    private val store: SharedPreferences = context.getSharedPreferences("ajustes", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(read())
    val state: StateFlow<SettingsData> = _state
    val value: SettingsData get() = _state.value

    @Synchronized
    fun update(change: (SettingsData) -> SettingsData) {
        val next = change(_state.value)
        if (next == _state.value) return
        _state.value = next
        write(next)
    }

    fun updateGallery(change: (GalleryView) -> GalleryView) = update { it.copy(gallery = change(it.gallery)) }

    private inline fun <reified T : Enum<T>> enum(key: String, default: T): T =
        safe(null) { store.getString(key, null) }?.let { name -> enumValues<T>().firstOrNull { it.name == name } } ?: default

    /** A value saved with another type (by a different version) must not prevent the app from opening. */
    private inline fun <T> safe(default: T, read: () -> T): T = try { read() } catch (_: ClassCastException) { default }

    private fun int(key: String, default: Int, range: IntRange) = safe(default) { store.getInt(key, default) }.coerceIn(range)
    private fun flag(key: String, default: Boolean) = safe(default) { store.getBoolean(key, default) }
    private fun text(key: String) = safe("") { store.getString(key, "").orEmpty() }

    private fun read(): SettingsData {
        val d = SettingsData()
        return SettingsData(
            theme = enum("tema", d.theme), palette = enum("paleta", d.palette),
            language = text("idioma").takeIf { it in Lang.supported } ?: "",
            startTab = int("inicio", d.startTab, 0..3),
            skipSeconds = int("salto", d.skipSeconds, 5..60),
            autoNext = flag("siguiente", d.autoNext), resumeVideos = flag("reanudar", d.resumeVideos),
            resumeAudio = flag("reanudar_audio", d.resumeAudio),
            gestures = flag("gestos", d.gestures), gestureGuideSeen = flag("guia_vista", d.gestureGuideSeen),
            subtitleSize = enum("subtitulos", d.subtitleSize),
            trashDays = int("papelera_dias", d.trashDays, 0..365),
            convertFormat = enum("formato", d.convertFormat), convertBitrate = int("calidad", d.convertBitrate, 32..320),
            outputDir = text("salida"),
            slideSeconds = int("diapositiva", d.slideSeconds, 2..60), slideShuffle = flag("diapositiva_azar", d.slideShuffle),
            stripLocation = flag("sin_ubicacion", d.stripLocation),
            hiddenFolders = safe(emptySet()) { store.getStringSet("carpetas_ocultas", emptySet()).orEmpty().toSet() },
            gallery = GalleryView(
                layout = enum("galeria_vista", d.gallery.layout), columns = int("galeria_columnas", d.gallery.columns, COLUMNS),
                sort = enum("galeria_orden", d.gallery.sort), descending = flag("galeria_desc", d.gallery.descending),
                group = enum("galeria_grupo", d.gallery.group), albumSort = enum("albumes_orden", d.gallery.albumSort),
                showNames = flag("galeria_nombres", d.gallery.showNames),
                videoFolders = flag("galeria_carpetas", d.gallery.videoFolders), folderSort = enum("carpetas_orden", d.gallery.folderSort),
            ),
            musicSort = enum("musica_orden", d.musicSort),
            musicFolders = flag("musica_carpetas", d.musicFolders), musicFolderSort = enum("musica_carpetas_orden", d.musicFolderSort),
            fileSort = enum("orden", d.fileSort), fileDescending = flag("descendente", d.fileDescending),
            showHidden = flag("ocultos", d.showHidden), gridFiles = flag("cuadricula", d.gridFiles),
            equalizer = EqualizerSettings(
                enabled = flag("eq", false),
                preamp = safe(0f) { store.getFloat("eq_pre", 0f) }.coerceIn(-20f, 20f),
                bands = text("eq_bandas").split(';').mapNotNull { it.toFloatOrNull() }
                    .takeIf { it.size == EqualizerSettings.BANDS }?.map { it.coerceIn(-EqualizerSettings.LIMIT, EqualizerSettings.LIMIT) }
                    ?: d.equalizer.bands,
            ),
            bluetoothDelayMs = int("ajuste_bluetooth", d.bluetoothDelayMs, -MAX_AUDIO_DELAY..MAX_AUDIO_DELAY),
        )
    }

    private fun write(s: SettingsData) = store.edit().apply {
        putString("tema", s.theme.name); putString("paleta", s.palette.name); putString("idioma", s.language)
        putInt("inicio", s.startTab); putInt("salto", s.skipSeconds)
        putBoolean("siguiente", s.autoNext); putBoolean("reanudar", s.resumeVideos)
        putBoolean("reanudar_audio", s.resumeAudio)
        putBoolean("gestos", s.gestures); putBoolean("guia_vista", s.gestureGuideSeen)
        putString("subtitulos", s.subtitleSize.name); putInt("papelera_dias", s.trashDays)
        putString("formato", s.convertFormat.name); putInt("calidad", s.convertBitrate); putString("salida", s.outputDir)
        putInt("diapositiva", s.slideSeconds); putBoolean("diapositiva_azar", s.slideShuffle)
        putBoolean("sin_ubicacion", s.stripLocation); putStringSet("carpetas_ocultas", s.hiddenFolders)
        putString("galeria_vista", s.gallery.layout.name); putInt("galeria_columnas", s.gallery.columns)
        putString("galeria_orden", s.gallery.sort.name); putBoolean("galeria_desc", s.gallery.descending)
        putString("galeria_grupo", s.gallery.group.name); putString("albumes_orden", s.gallery.albumSort.name)
        putBoolean("galeria_nombres", s.gallery.showNames); putString("musica_orden", s.musicSort.name)
        putBoolean("musica_carpetas", s.musicFolders); putString("musica_carpetas_orden", s.musicFolderSort.name)
        putBoolean("galeria_carpetas", s.gallery.videoFolders); putString("carpetas_orden", s.gallery.folderSort.name)
        putString("orden", s.fileSort.name); putBoolean("descendente", s.fileDescending)
        putBoolean("ocultos", s.showHidden); putBoolean("cuadricula", s.gridFiles)
        putBoolean("eq", s.equalizer.enabled); putFloat("eq_pre", s.equalizer.preamp)
        putString("eq_bandas", s.equalizer.bands.joinToString(";"))
        putInt("ajuste_bluetooth", s.bluetoothDelayMs)
    }.apply()

    /** For the backup. Each value goes in the group of its type, which JSON would otherwise lose. */
    internal fun export(): JSONObject {
        val groups = listOf("texto", "si_no", "entero", "decimal", "conjunto").associateWith { JSONObject() }
        store.all.forEach { (key, v) ->
            when (v) {
                is String -> groups.getValue("texto").put(key, v)
                is Boolean -> groups.getValue("si_no").put(key, v)
                is Int -> groups.getValue("entero").put(key, v)
                is Float -> groups.getValue("decimal").put(key, v.toDouble())
                is Set<*> -> groups.getValue("conjunto").put(key, JSONArray(v))
            }
        }
        return JSONObject(groups)
    }

    /** Whatever is missing or not understood keeps its default value: [read] already checks each one. */
    @Synchronized
    internal fun import(json: JSONObject) {
        if (json.length() == 0) return
        val edit = store.edit().clear()
        fun group(name: String, put: (JSONObject, String) -> Unit) = json.optJSONObject(name)?.let { g -> g.keys().forEach { put(g, it) } }
        group("texto") { g, k -> edit.putString(k, g.getString(k)) }
        group("si_no") { g, k -> edit.putBoolean(k, g.getBoolean(k)) }
        group("entero") { g, k -> edit.putInt(k, g.getInt(k)) }
        group("decimal") { g, k -> edit.putFloat(k, g.getDouble(k).toFloat()) }
        group("conjunto") { g, k -> edit.putStringSet(k, g.getJSONArray(k).let { a -> List(a.length()) { a.getString(it) } }.toSet()) }
        edit.commit()
        // The folder chosen for audio files may not exist on this phone.
        _state.value = read().let { if (it.outputDir.isEmpty() || java.io.File(it.outputDir).isDirectory) it else it.copy(outputDir = "") }
        write(_state.value)
    }

    companion object {
        val COLUMNS = 2..7
        const val MAX_AUDIO_DELAY = 10_000

        @Volatile
        private var instance: Settings? = null

        fun get(context: Context): Settings = instance ?: synchronized(this) {
            instance ?: Settings(context.applicationContext ?: context).also { instance = it }
        }
    }
}
