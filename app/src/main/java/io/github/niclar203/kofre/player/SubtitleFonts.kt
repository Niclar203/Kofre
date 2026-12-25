package io.github.niclar203.kofre.player

import android.content.Context
import android.os.Build
import android.os.LocaleList
import android.system.Os
import io.github.niclar203.kofre.core.children
import java.io.File
import java.nio.file.Files

/**
 * The fonts VLC may use for subtitles. Before showing the first video, VLC reads every glyph of some fonts of the phone, and
 * cannot be interrupted: with all of them, the video stays black for a long time. So it is given a folder with links to the
 * usual ones only. VLC remembers what it read, so this only matters once.
 */
internal object SubtitleFonts {
    /** Whether a video has already played with these fonts, so VLC no longer has to read them. */
    @Volatile
    var ready = true
        private set
    private var base: File? = null

    /** To be called after creating LibVLC, which sets its own configuration with every font. */
    fun use(context: Context) {
        // If this fails, VLC reads all the fonts, which takes even longer.
        ready = false
        runCatching {
            val locales = LocaleList.getDefault()
            val asian = (0 until locales.size()).any { locales[it].language in ASIAN }
            val dir = File(context.noBackupFilesDir, "fonts")
            val config = prepare(dir, SYSTEM, asian, "$VERSION ${Build.FINGERPRINT} $asian") ?: return
            Os.setenv("FONTCONFIG_FILE", config.path, true)
            base = dir
            ready = File(dir, READY).exists()
        }
    }

    fun markReady() {
        if (ready) return
        ready = true
        runCatching { File(base ?: return, READY).createNewFile() }
    }

    /** The configuration file, created again when [key] changes, or null if there are no usable fonts. */
    fun prepare(dir: File, sources: List<File>, asian: Boolean, key: String): File? {
        val config = File(dir, "fonts.conf")
        val current = File(dir, "key")
        if (config.exists() && current.exists() && current.readText() == key) return config
        val fonts = sources.flatMap { it.children().orEmpty() }.filter { usable(it.name, it.length(), asian) }.distinctBy { it.name }
        if (fonts.isEmpty()) return null
        dir.deleteRecursively()
        val links = File(dir, "links").apply { mkdirs() }
        fonts.forEach { Files.createSymbolicLink(File(links, it.name).toPath(), it.toPath()) }
        config.writeText(configuration(links, File(dir, "cache")))
        current.writeText(key)
        return config
    }

    /** VLC draws bold and italics by itself, so the other styles of each font are not needed. */
    fun usable(name: String, size: Long, asian: Boolean): Boolean = when {
        name.substringAfterLast('.').lowercase() !in setOf("ttf", "otf", "ttc") -> false
        // Known to cause trouble in fontconfig.
        name.startsWith("MiClock") -> false
        "CJK" in name -> asian && "Serif" !in name && !STYLES.containsMatchIn(name)
        size > MAX_BYTES -> false
        else -> name.startsWith("Roboto-") || !STYLES.containsMatchIn(name)
    }

    private fun configuration(links: File, cache: File): String {
        fun alias(family: String, vararg prefer: String) =
            "  <alias binding=\"same\"><family>$family</family><prefer>${prefer.joinToString("") { "<family>$it</family>" }}</prefer></alias>\n"
        return "<?xml version=\"1.0\"?>\n<!DOCTYPE fontconfig SYSTEM \"fonts.dtd\">\n<fontconfig>\n" +
            "  <dir>$links</dir>\n  <cachedir>$cache</cachedir>\n" +
            listOf("sans-serif", "sans", "Arial", "Helvetica").joinToString("") { alias(it, "Roboto", "Noto Sans") } +
            listOf("serif", "Times New Roman").joinToString("") { alias(it, "Noto Serif") } +
            listOf("monospace", "Courier New").joinToString("") { alias(it, "Droid Sans Mono", "Cutive Mono") } +
            "</fontconfig>\n"
    }

    private val SYSTEM = listOf(File("/system/fonts"), File("/product/fonts"))
    private val ASIAN = setOf("zh", "ja", "ko")
    private val STYLES = Regex("(Bold|Italic|Oblique|Light|Thin|Medium|Black|Condensed)")

    /** The bigger ones are for Chinese, Japanese and Korean, or emojis, which VLC cannot draw. */
    private const val MAX_BYTES = 2_000_000L
    private const val READY = "ready"

    /** To be increased when the rules or the configuration change. */
    private const val VERSION = 1
}
