package io.github.niclar203.kofre.core

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import java.util.Locale

/** The app's own language. On Android 13+ the system handles it; before that it is applied by hand. */
object Lang {
    val supported = listOf("es", "en", "pt")

    fun wrap(base: Context): Context {
        if (Build.VERSION.SDK_INT >= 33) return base
        // Read directly: in attachBaseContext, applicationContext does not exist yet.
        val tag = base.getSharedPreferences("ajustes", Context.MODE_PRIVATE).getString("idioma", "").orEmpty()
        if (tag !in supported) return base
        val locale = Locale.forLanguageTag(tag)
        Locale.setDefault(locale)
        // Only the language: copying the whole configuration would freeze rotation, dark mode and font size.
        val config = Configuration().apply {
            fontScale = 0f
            setLocales(LocaleList(locale))
        }
        return base.createConfigurationContext(config)
    }

    /** Returns true if the screen must be recreated for the change to show. */
    fun apply(context: Context, tag: String): Boolean {
        if (Build.VERSION.SDK_INT >= 33) {
            context.getSystemService(LocaleManager::class.java).applicationLocales =
                if (tag.isEmpty()) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(tag)
            return false
        }
        if (tag.isEmpty()) Locale.setDefault(android.content.res.Resources.getSystem().configuration.locales[0])
        return true
    }

    /** The language can also be changed from the Android 13+ settings. */
    fun current(context: Context, saved: String): String {
        if (Build.VERSION.SDK_INT < 33) return saved
        val locales = context.getSystemService(LocaleManager::class.java).applicationLocales
        return if (locales.isEmpty) "" else locales[0].language
    }
}
