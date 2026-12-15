package io.github.niclar203.kofre.ui

import android.os.Build
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import io.github.niclar203.kofre.core.Palette
import io.github.niclar203.kofre.core.ThemeMode
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import io.github.niclar203.kofre.core.MediaKind

private val Light = lightColorScheme(
    primary = Color(0xFF0B6670), onPrimary = Color.White,
    primaryContainer = Color(0xFFC6EBEF), onPrimaryContainer = Color(0xFF032F35),
    secondary = Color(0xFF45606A), onSecondary = Color.White,
    secondaryContainer = Color(0xFFD5E6EB), onSecondaryContainer = Color(0xFF12292F),
    tertiary = Color(0xFF8A5200), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFDDB5), onTertiaryContainer = Color(0xFF2C1700),
    background = Color(0xFFF6F8F9), onBackground = Color(0xFF14191B),
    surface = Color(0xFFF6F8F9), onSurface = Color(0xFF14191B),
    surfaceVariant = Color(0xFFDFE6E9), onSurfaceVariant = Color(0xFF465358),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF0F3F5),
    surfaceContainer = Color(0xFFEAEFF1), surfaceContainerHigh = Color(0xFFE3E9EC), surfaceContainerHighest = Color(0xFFDCE4E7),
    outline = Color(0xFF75848A), outlineVariant = Color(0xFFC6D0D4),
    error = Color(0xFFB3261E), onError = Color.White, errorContainer = Color(0xFFF9DEDC), onErrorContainer = Color(0xFF410E0B),
    inverseSurface = Color(0xFF293134), inverseOnSurface = Color(0xFFEDF2F4), inversePrimary = Color(0xFF7FD4DE),
    surfaceTint = Color(0xFF0B6670),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF7FD4DE), onPrimary = Color(0xFF00363C),
    primaryContainer = Color(0xFF0D4D55), onPrimaryContainer = Color(0xFFC6EBEF),
    secondary = Color(0xFFAECBD4), onSecondary = Color(0xFF18343C),
    secondaryContainer = Color(0xFF2B434B), onSecondaryContainer = Color(0xFFD5E6EB),
    tertiary = Color(0xFFFFB95C), onTertiary = Color(0xFF482A00),
    tertiaryContainer = Color(0xFF673D00), onTertiaryContainer = Color(0xFFFFDDB5),
    background = Color(0xFF101618), onBackground = Color(0xFFE1E8EA),
    surface = Color(0xFF101618), onSurface = Color(0xFFE1E8EA),
    surfaceVariant = Color(0xFF3C484C), onSurfaceVariant = Color(0xFFB7C4C9),
    surfaceContainerLowest = Color(0xFF0B1012), surfaceContainerLow = Color(0xFF151C1F),
    surfaceContainer = Color(0xFF1A2225), surfaceContainerHigh = Color(0xFF232C30), surfaceContainerHighest = Color(0xFF2D373B),
    outline = Color(0xFF84939A), outlineVariant = Color(0xFF3C484C),
    error = Color(0xFFF2B8B5), onError = Color(0xFF601410), errorContainer = Color(0xFF8C1D18), onErrorContainer = Color(0xFFF9DEDC),
    inverseSurface = Color(0xFFE1E8EA), inverseOnSurface = Color(0xFF293134), inversePrimary = Color(0xFF0B6670),
    surfaceTint = Color(0xFF7FD4DE),
)

/** Pure black: on OLED screens the pixels turn off and it saves battery. */
private fun ColorScheme.pureBlack() = copy(
    background = Color.Black, surface = Color.Black, surfaceContainerLowest = Color.Black, surfaceContainerLow = Color(0xFF0B0B0B),
    surfaceContainer = Color(0xFF121212), surfaceContainerHigh = Color(0xFF1B1B1B), surfaceContainerHighest = Color(0xFF252525),
)

/**
 * Builds a complete scheme from one hue. It works in OKLCH, where the same lightness looks equally light in every hue:
 * that way text contrast holds in any palette.
 */
internal fun schemeFor(palette: Palette, dark: Boolean): ColorScheme {
    val (hue, chroma) = when (palette) {
        Palette.OCEAN -> 258f to 0.13f
        Palette.FOREST -> 150f to 0.10f
        Palette.SUNSET -> 42f to 0.13f
        Palette.PLUM -> 340f to 0.12f
        Palette.GRAPHITE -> 250f to 0.012f
        Palette.POSTER -> return if (dark) PosterDark else PosterLight
        Palette.NEON, Palette.VIOLET, Palette.DUSK, Palette.MANGO, Palette.MINT, Palette.LIVELY, Palette.JUNGLE -> return vividScheme(vividTones(palette, dark), dark)
        Palette.PETROL, Palette.PHONE -> return if (dark) Dark else Light
    }
    fun accent(light: Float, strength: Float = 1f) = oklch(light, chroma * strength, hue)
    fun neutral(light: Float) = oklch(light, minOf(chroma, 0.012f), hue)
    fun warm(light: Float, c: Float = 0.10f) = oklch(light, c, hue + 60f)
    return if (dark) Dark.copy(
        primary = accent(0.82f, 0.85f), onPrimary = accent(0.26f, 0.7f), primaryContainer = accent(0.40f, 0.8f), onPrimaryContainer = accent(0.93f, 0.4f),
        secondary = accent(0.82f, 0.35f), onSecondary = accent(0.28f, 0.3f), secondaryContainer = accent(0.36f, 0.35f), onSecondaryContainer = accent(0.92f, 0.25f),
        tertiary = warm(0.83f), onTertiary = warm(0.28f, 0.07f), tertiaryContainer = warm(0.41f, 0.08f), onTertiaryContainer = warm(0.93f, 0.05f),
        background = neutral(0.19f), onBackground = neutral(0.93f), surface = neutral(0.19f), onSurface = neutral(0.93f),
        surfaceVariant = neutral(0.39f), onSurfaceVariant = neutral(0.80f), outline = neutral(0.65f), outlineVariant = neutral(0.39f),
        surfaceContainerLowest = neutral(0.16f), surfaceContainerLow = neutral(0.22f), surfaceContainer = neutral(0.25f),
        surfaceContainerHigh = neutral(0.29f), surfaceContainerHighest = neutral(0.33f),
        inverseSurface = neutral(0.93f), inverseOnSurface = neutral(0.30f), inversePrimary = accent(0.48f), surfaceTint = accent(0.82f, 0.85f),
    ) else Light.copy(
        primary = accent(0.47f), onPrimary = Color.White, primaryContainer = accent(0.91f, 0.4f), onPrimaryContainer = accent(0.27f, 0.7f),
        secondary = accent(0.47f, 0.35f), onSecondary = Color.White, secondaryContainer = accent(0.91f, 0.25f), onSecondaryContainer = accent(0.28f, 0.35f),
        tertiary = warm(0.47f), onTertiary = Color.White, tertiaryContainer = warm(0.91f, 0.05f), onTertiaryContainer = warm(0.28f, 0.07f),
        background = neutral(0.98f), onBackground = neutral(0.21f), surface = neutral(0.98f), onSurface = neutral(0.21f),
        surfaceVariant = neutral(0.91f), onSurfaceVariant = neutral(0.43f), outline = neutral(0.60f), outlineVariant = neutral(0.85f),
        surfaceContainerLowest = Color.White, surfaceContainerLow = neutral(0.963f), surfaceContainer = neutral(0.945f),
        surfaceContainerHigh = neutral(0.925f), surfaceContainerHighest = neutral(0.905f),
        inverseSurface = neutral(0.30f), inverseOnSurface = neutral(0.96f), inversePrimary = accent(0.82f, 0.85f), surfaceTint = accent(0.47f),
    )
}

/**
 * Themes matching the icons. Unlike the single-hue ones, they carry the drawing's three colors: the main one, the one for
 * selected items ([second]) and the one for details ([third]), plus a background that is also tinted ([tint], towards [ground]).
 */
internal class Tones(
    val hue: Float, val chroma: Float, val second: Float, val third: Float, val ground: Float, val tint: Float, val lightPrimary: Float = 0.49f, val darkPrimary: Float = 0.78f,
)

internal fun vividTones(palette: Palette, dark: Boolean): Tones = when (palette) {
    Palette.NEON -> Tones(hue = 345f, chroma = 0.21f, second = 290f, third = 205f, ground = 292f, tint = 0.028f, darkPrimary = 0.74f)
    Palette.VIOLET -> Tones(hue = 289f, chroma = 0.20f, second = 348f, third = 92f, ground = 290f, tint = 0.022f, darkPrimary = 0.77f)
    Palette.DUSK -> Tones(hue = 18f, chroma = 0.19f, second = 48f, third = 82f, ground = 25f, tint = 0.016f, darkPrimary = 0.75f)
    // Yellow is unreadable on white: in light mode the folder's navy blue leads and mango is kept for selected items.
    Palette.MANGO -> if (dark) Tones(hue = 83f, chroma = 0.16f, second = 268f, third = 42f, ground = 268f, tint = 0.030f, darkPrimary = 0.84f)
    else Tones(hue = 268f, chroma = 0.11f, second = 86f, third = 42f, ground = 88f, tint = 0.014f, lightPrimary = 0.36f)
    Palette.MINT -> Tones(hue = 175f, chroma = 0.13f, second = 175f, third = 84f, ground = 255f, tint = 0.026f, lightPrimary = 0.46f, darkPrimary = 0.86f)
    Palette.LIVELY -> Tones(hue = 28f, chroma = 0.16f, second = 205f, third = 72f, ground = 205f, tint = 0.020f)
    else -> Tones(hue = if (dark) 124f else 148f, chroma = if (dark) 0.17f else 0.12f, second = 148f, third = 5f, ground = 148f, tint = 0.020f, lightPrimary = 0.44f, darkPrimary = 0.84f)
}

private fun vividScheme(t: Tones, dark: Boolean): ColorScheme {
    fun main(light: Float, strength: Float = 1f) = oklch(light, t.chroma * strength, t.hue)
    fun other(light: Float, c: Float) = oklch(light, c, t.second)
    fun detail(light: Float, c: Float) = oklch(light, c, t.third)
    fun ground(light: Float, strength: Float = 1f) = oklch(light, t.tint * strength, t.ground)
    return if (dark) Dark.copy(
        primary = main(t.darkPrimary), onPrimary = main(0.19f, 0.3f), primaryContainer = main(0.40f, 0.75f), onPrimaryContainer = main(0.95f, 0.15f),
        secondary = other(0.83f, 0.08f), onSecondary = other(0.25f, 0.05f), secondaryContainer = other(0.37f, 0.10f), onSecondaryContainer = other(0.95f, 0.03f),
        tertiary = detail(0.85f, 0.11f), onTertiary = detail(0.25f, 0.05f), tertiaryContainer = detail(0.41f, 0.08f), onTertiaryContainer = detail(0.95f, 0.04f),
        background = ground(0.16f), onBackground = ground(0.95f, 0.3f), surface = ground(0.16f), onSurface = ground(0.95f, 0.3f),
        surfaceVariant = ground(0.37f), onSurfaceVariant = ground(0.81f, 0.7f), outline = ground(0.64f), outlineVariant = ground(0.36f),
        surfaceContainerLowest = ground(0.13f), surfaceContainerLow = ground(0.195f), surfaceContainer = ground(0.225f),
        surfaceContainerHigh = ground(0.265f), surfaceContainerHighest = ground(0.31f),
        inverseSurface = ground(0.93f, 0.4f), inverseOnSurface = ground(0.27f), inversePrimary = main(0.46f), surfaceTint = main(t.darkPrimary),
    ) else Light.copy(
        primary = main(t.lightPrimary), onPrimary = Color.White, primaryContainer = main(0.90f, 0.35f), onPrimaryContainer = main(0.28f, 0.6f),
        secondary = other(0.47f, 0.08f), onSecondary = Color.White, secondaryContainer = other(0.89f, 0.075f), onSecondaryContainer = other(0.27f, 0.06f),
        tertiary = detail(0.47f, 0.10f), onTertiary = Color.White, tertiaryContainer = detail(0.91f, 0.06f), onTertiaryContainer = detail(0.28f, 0.06f),
        background = ground(0.98f, 0.4f), onBackground = ground(0.20f), surface = ground(0.98f, 0.4f), onSurface = ground(0.20f),
        surfaceVariant = ground(0.90f, 0.8f), onSurfaceVariant = ground(0.42f), outline = ground(0.59f), outlineVariant = ground(0.84f),
        surfaceContainerLowest = Color.White, surfaceContainerLow = ground(0.962f, 0.6f), surfaceContainer = ground(0.943f, 0.8f),
        surfaceContainerHigh = ground(0.922f), surfaceContainerHighest = ground(0.90f),
        inverseSurface = ground(0.29f), inverseOnSurface = ground(0.96f, 0.4f), inversePrimary = main(0.80f, 0.7f), surfaceTint = main(t.lightPrimary),
    )
}

/** OKLCH → sRGB conversion. If the color falls outside what the screen can show, its chroma is lowered. */
internal fun oklch(light: Float, chroma: Float, hue: Float): Color {
    var c = chroma
    while (true) {
        val rad = Math.toRadians(hue.toDouble())
        val a = c * kotlin.math.cos(rad)
        val b = c * kotlin.math.sin(rad)
        fun cube(x: Double) = x * x * x
        val l = cube(light + 0.3963377774 * a + 0.2158037573 * b)
        val m = cube(light - 0.1055613458 * a - 0.0638541728 * b)
        val s = cube(light - 0.0894841775 * a - 1.2914855480 * b)
        val rgb = listOf(
            4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s,
            -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s,
            -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s,
        )
        if (c <= 0.002f || rgb.all { it in -0.0005..1.0005 }) {
            fun gamma(x: Double): Float {
                val v = x.coerceIn(0.0, 1.0)
                return (if (v <= 0.0031308) 12.92 * v else 1.055 * Math.pow(v, 1 / 2.4) - 0.055).toFloat()
            }
            return Color(gamma(rgb[0]), gamma(rgb[1]), gamma(rgb[2]))
        }
        c -= 0.004f
    }
}

/** Sample color for the theme picker. Multi-color themes show two, split diagonally. */
fun swatch(palette: Palette): Pair<Color, Color> = when (palette) {
    Palette.NEON -> Color(0xFFD61F7C) to Color(0xFF5B2BEA)
    Palette.VIOLET -> Color(0xFF5B21D6) to Color(0xFFE0559F)
    Palette.DUSK -> Color(0xFFD61F69) to Color(0xFFF0703A)
    Palette.MANGO -> Color(0xFF1D2755) to Color(0xFFFFC02E)
    Palette.MINT -> Color(0xFF0F1B2D) to Color(0xFF12B5A0)
    Palette.LIVELY -> Color(0xFF0B6670) to Color(0xFFFF7A66)
    Palette.JUNGLE -> Color(0xFF14532D) to Color(0xFFB5E04A)
    else -> schemeFor(palette, dark = false).primary.let { it to it }
}

/**
 * The clock, the battery and the system buttons follow the mode chosen in the app. On its own Android only looks at the
 * phone's: with the app in dark mode and the phone in light mode they ended up black on black.
 */
@Composable
private fun SystemBarIcons(lightTop: Boolean, lightFoot: Boolean) {
    val window = LocalActivity.current?.window ?: return
    SideEffect {
        WindowCompat.getInsetsController(window, window.decorView).run {
            isAppearanceLightStatusBars = !lightTop
            isAppearanceLightNavigationBars = !lightFoot
        }
        // Up to Android 9 the bottom bar has a fixed scrim, which must match its buttons.
        @Suppress("DEPRECATION")
        if (Build.VERSION.SDK_INT < 29) window.navigationBarColor = if (lightFoot) 0x801B1B1B.toInt() else 0xE6FFFFFF.toInt()
    }
}

/** [darkFoot]: what sits at the bottom is black even in light mode, like the poster's bar. */
@Composable
fun AppTheme(mode: ThemeMode = ThemeMode.SYSTEM, palette: Palette = Palette.PETROL, darkFoot: Boolean = false, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK, ThemeMode.BLACK, ThemeMode.OLED -> true
    }
    val context = LocalContext.current
    val scheme = remember(mode, palette, dark, context) {
        val base = if (palette == Palette.PHONE && Build.VERSION.SDK_INT >= 31) {
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        } else schemeFor(palette, dark)
        when (mode) {
            ThemeMode.BLACK -> base.pureBlack()
            ThemeMode.OLED -> base.oled()
            else -> base
        }
    }
    val poster = palette == Palette.POSTER
    SystemBarIcons(lightTop = dark || poster, lightFoot = dark || poster && darkFoot)
    val oled = mode == ThemeMode.OLED
    CompositionLocalProvider(LocalOled provides oled, LocalPoster provides if (poster) remember(dark, oled) { Poster(dark, oled) } else null) {
        if (poster) MaterialTheme(colorScheme = scheme, shapes = PosterShapes, typography = PosterType, content = content)
        else MaterialTheme(
            colorScheme = scheme,
            shapes = Shapes(
                extraSmall = RoundedCornerShape(4.dp), small = RoundedCornerShape(8.dp), medium = RoundedCornerShape(12.dp),
                large = RoundedCornerShape(16.dp), extraLarge = RoundedCornerShape(24.dp),
            ),
            content = content,
        )
    }
}

/** Each file type has its color throughout the app: it is recognised at a glance. */
@Composable
@ReadOnlyComposable
fun kindColor(kind: MediaKind): Color {
    if (LocalPoster.current != null) return posterKindColor(kind)
    val dark = MaterialTheme.colorScheme.background.red < 0.5f
    return when (kind) {
        MediaKind.VIDEO -> if (dark) Color(0xFFFF9C8F) else Color(0xFFB83A2B)
        MediaKind.IMAGE -> if (dark) Color(0xFF93C2FF) else Color(0xFF1F62B5)
        MediaKind.AUDIO -> if (dark) Color(0xFFFFC36B) else Color(0xFF8A5200)
        MediaKind.OTHER -> MaterialTheme.colorScheme.onSurfaceVariant
    }
}
