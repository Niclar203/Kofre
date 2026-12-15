package io.github.niclar203.kofre.core

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import io.github.niclar203.kofre.R

/**
 * Icons that can be chosen. Each one is an "activity-alias" in the manifest: another entry point to the same screen, with its
 * own drawing, and only one is enabled. They all have exactly the same measurements, and a test checks it. [palette]: the
 * matching theme.
 */
enum class AppIcon(
    @param:StringRes val label: Int, private val alias: String, @param:DrawableRes val background: Int, @param:DrawableRes val drawing: Int, val palette: Palette,
) {
    /** The default one: its entry point is the one that opens the app after installing it. */
    NEON(R.string.palette_neon, "MainActivity", R.drawable.icono_neon_fondo, R.drawable.icono_neon, Palette.NEON),
    VIOLET(R.string.palette_violet, "IconoVioleta", R.drawable.icono_violeta_fondo, R.drawable.icono_violeta, Palette.VIOLET),
    DUSK(R.string.palette_dusk, "IconoOcaso", R.drawable.icono_ocaso_fondo, R.drawable.icono_ocaso, Palette.DUSK),
    MANGO(R.string.palette_mango, "IconoMango", R.drawable.icono_mango_fondo, R.drawable.icono_mango, Palette.MANGO),
    MINT(R.string.palette_mint, "IconoMenta", R.drawable.icono_menta_fondo, R.drawable.icono_menta, Palette.MINT),
    LIVELY(R.string.palette_lively, "IconoPetroleo", R.drawable.icono_petroleo_fondo, R.drawable.icono_petroleo, Palette.LIVELY),
    POSTER(R.string.palette_poster, "IconoCartel", R.drawable.icono_cartel_fondo, R.drawable.icono_cartel, Palette.POSTER),
    OCEAN(R.string.palette_ocean, "IconoOceano", R.drawable.icono_oceano_fondo, R.drawable.icono_oceano, Palette.OCEAN),
    JUNGLE(R.string.palette_jungle, "IconoSelva", R.drawable.icono_selva_fondo, R.drawable.icono_selva, Palette.JUNGLE);

    private fun component(context: Context) = ComponentName(context.packageName, "io.github.niclar203.kofre.$alias")

    companion object {
        /** Android knows it and keeps it across updates; also saving it in the settings could let the two drift apart. */
        fun current(context: Context): AppIcon = entries.firstOrNull {
            it != NEON && context.packageManager.getComponentEnabledSetting(it.component(context)) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        } ?: NEON

        /** The new one is enabled first and the others are disabled afterwards: the app is never left without an icon. */
        fun use(context: Context, icon: AppIcon) {
            fun set(which: AppIcon, state: Int) = context.packageManager.setComponentEnabledSetting(which.component(context), state, PackageManager.DONT_KILL_APP)
            set(icon, PackageManager.COMPONENT_ENABLED_STATE_ENABLED)
            entries.filter { it != icon }.forEach { set(it, PackageManager.COMPONENT_ENABLED_STATE_DISABLED) }
        }
    }
}
