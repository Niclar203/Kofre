package io.github.niclar203.kofre.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.draw.DrawResult
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.niclar203.kofre.core.MediaKind

/*
 * "Red poster" style: three flat inks (red, black and bone) cut out like a stencil.
 * Everything about it is in this file; screens only ask for [LocalPoster]. With any
 * other palette none of this is created or drawn.
 */

internal object Ink {
    val Red = Color(0xFFC10C16)
    /** The shadow red, for dark mode. */
    val RedDeep = Color(0xFF990B12)
    val RedBright = Color(0xFFEB2A34)
    val Black = Color(0xFF0B0506)
    val Bone = Color(0xFFF1EFEA)
}

class Poster(val dark: Boolean, val oled: Boolean = false) {
    val red = if (dark) Ink.RedDeep else Ink.Red
    /** What is painted on large surfaces. On OLED the red is kept only for strokes and small pieces. */
    val field = if (oled) Color.Black else red
    internal val onRed = if (oled) PosterDark.oled() else posterOnRed(red)
    internal val onBlack = if (oled) PosterDark.oled() else PosterOnBlack
}

/** Null when the chosen palette is not the poster one. */
val LocalPoster = staticCompositionLocalOf<Poster?> { null }

// region Colors
// With "by lazy", whoever uses another palette does not pay for creating them when the app opens.

internal val PosterLight by lazy {
    lightColorScheme(
        primary = Color(0xFFB40E16), onPrimary = Ink.Bone, primaryContainer = Ink.Black, onPrimaryContainer = Ink.Bone,
        secondary = Color(0xFF3A3130), onSecondary = Ink.Bone, secondaryContainer = Color(0xFFC6C2B8), onSecondaryContainer = Ink.Black,
        tertiary = Ink.RedDeep, onTertiary = Ink.Bone, tertiaryContainer = Color(0xFFC6C2B8), onTertiaryContainer = Ink.Black,
        background = Color(0xFFE6E4DE), onBackground = Ink.Black, surface = Color(0xFFE6E4DE), onSurface = Ink.Black,
        surfaceVariant = Color(0xFFCFCEC9), onSurfaceVariant = Color(0xFF4A4240),
        surfaceContainerLowest = Ink.Bone, surfaceContainerLow = Color(0xFFE1DED7), surfaceContainer = Color(0xFFDDDAD3),
        surfaceContainerHigh = Color(0xFFD9D6CE), surfaceContainerHighest = Color(0xFFCFCCC3),
        outline = Color(0xFF6B625F), outlineVariant = Color(0xFFB7B2A8),
        error = Color(0xFFA00A12), onError = Ink.Bone, errorContainer = Ink.Red, onErrorContainer = Ink.Bone,
        inverseSurface = Ink.Black, inverseOnSurface = Ink.Bone, inversePrimary = Ink.RedBright, surfaceTint = Ink.Red,
    )
}

internal val PosterDark by lazy {
    darkColorScheme(
        primary = Ink.RedBright, onPrimary = Ink.Black, primaryContainer = Ink.RedDeep, onPrimaryContainer = Ink.Bone,
        secondary = Color(0xFFCFCEC9), onSecondary = Ink.Black, secondaryContainer = Color(0xFF4A1013), onSecondaryContainer = Ink.Bone,
        tertiary = Color(0xFFCFCEC9), onTertiary = Ink.Black, tertiaryContainer = Color(0xFF4A1013), onTertiaryContainer = Ink.Bone,
        background = Ink.Black, onBackground = Ink.Bone, surface = Ink.Black, onSurface = Ink.Bone,
        surfaceVariant = Color(0xFF3A2425), onSurfaceVariant = Color(0xFFC7C1BB),
        surfaceContainerLowest = Color.Black, surfaceContainerLow = Color(0xFF150A0B), surfaceContainer = Color(0xFF1B0E0F),
        surfaceContainerHigh = Color(0xFF241314), surfaceContainerHighest = Color(0xFF33191B),
        outline = Color(0xFF9A8B88), outlineVariant = Color(0xFF45282A),
        error = Color(0xFFFF6B70), onError = Ink.Black, errorContainer = Ink.RedDeep, onErrorContainer = Ink.Bone,
        inverseSurface = Ink.Bone, inverseOnSurface = Ink.Black, inversePrimary = Ink.Red, surfaceTint = Ink.RedBright,
    )
}

/** What is printed on top of the black: bottom bar and header menus. */
internal val PosterOnBlack by lazy { PosterDark.copy(secondaryContainer = Ink.Red, secondary = Ink.Bone, surfaceContainer = Ink.Black) }

/** What is printed on top of the red: header and music player. */
internal fun posterOnRed(red: Color): ColorScheme = PosterDark.copy(
    primary = Ink.Bone, onPrimary = Ink.Black, primaryContainer = Ink.Bone, onPrimaryContainer = Ink.Black,
    secondaryContainer = Ink.Black, onSecondaryContainer = Ink.Bone,
    background = red, surface = red, onSurfaceVariant = Color(0xFFF7DAD6), outline = Ink.Bone, error = Ink.Bone,
    surfaceContainerLow = Ink.Black, surfaceContainer = Ink.Black, surfaceContainerHigh = Ink.Black, surfaceContainerHighest = Ink.Black,
)

@Composable
private fun Inks(scheme: ColorScheme, content: @Composable () -> Unit) = MaterialTheme(scheme) {
    CompositionLocalProvider(LocalContentColor provides scheme.onSurface, content = content)
}

@Composable
fun OnRed(content: @Composable () -> Unit) {
    val poster = LocalPoster.current
    if (poster == null) content() else Inks(poster.onRed, content)
}

@Composable
fun OnBlack(content: @Composable () -> Unit) {
    val poster = LocalPoster.current
    if (poster == null) content() else Inks(poster.onBlack, content)
}

@Composable
@ReadOnlyComposable
internal fun posterKindColor(kind: MediaKind): Color {
    val s = MaterialTheme.colorScheme
    return when (kind) {
        MediaKind.VIDEO -> s.primary
        MediaKind.IMAGE -> s.onSurface
        MediaKind.AUDIO -> Color(0xFF8A7F76)
        MediaKind.OTHER -> s.onSurfaceVariant
    }
}

/** Box and drawing for what has no preview: each type gets its pair of inks. */
@Composable
@ReadOnlyComposable
fun tileColors(kind: MediaKind): Pair<Color, Color> {
    val s = MaterialTheme.colorScheme
    val poster = LocalPoster.current
    if (LocalOled.current) return s.surface to kindColor(kind)
    if (poster == null) return s.surfaceContainerHigh to kindColor(kind)
    return when (kind) {
        MediaKind.VIDEO -> if (poster.dark) s.surfaceContainerHighest to Ink.RedBright else Ink.Black to Ink.RedBright
        MediaKind.IMAGE -> if (poster.dark) Color(0xFFCFCEC9) to Ink.Black else s.surfaceContainerHighest to Ink.Black
        MediaKind.AUDIO -> if (s.background == poster.red) Ink.Black to Ink.RedBright else poster.red to Ink.Bone
        MediaKind.OTHER -> s.surfaceContainerHigh to s.onSurfaceVariant
    }
}

// endregion
// region Shapes

/** Leaf-shaped corners, like the eyes and flowers of the poster: two very round and two pointed. */
private fun leaf(size: Dp) = RoundedCornerShape(topStart = size * 1.75f, topEnd = size * 0.25f, bottomEnd = size * 1.75f, bottomStart = size * 0.25f)

@Composable
@ReadOnlyComposable
fun corner(size: Dp): RoundedCornerShape = if (LocalPoster.current == null) RoundedCornerShape(size) else leaf(size)

internal val PosterShapes by lazy { Shapes(extraSmall = leaf(6.dp), small = leaf(8.dp), medium = leaf(12.dp), large = leaf(16.dp), extraLarge = leaf(20.dp)) }

internal val PosterType by lazy {
    Typography().run {
        copy(
            headlineSmall = headlineSmall.copy(fontWeight = FontWeight.Black, letterSpacing = (-0.5).sp),
            titleLarge = titleLarge.copy(fontWeight = FontWeight.Black, letterSpacing = (-0.5).sp),
            titleMedium = titleMedium.copy(fontWeight = FontWeight.Bold), titleSmall = titleSmall.copy(fontWeight = FontWeight.Bold),
            labelLarge = labelLarge.copy(fontWeight = FontWeight.Bold),
        )
    }
}

/** Lock of hair: a stroke that thins at both ends, rotated [angle] degrees. */
private fun Path.lock(at: Offset, length: Float, width: Float, angle: Float) {
    val rad = Math.toRadians(angle.toDouble())
    val cos = kotlin.math.cos(rad).toFloat()
    val sin = kotlin.math.sin(rad).toFloat()
    fun x(dx: Float, dy: Float) = at.x + dx * cos - dy * sin
    fun y(dx: Float, dy: Float) = at.y + dx * sin + dy * cos
    moveTo(at.x, at.y)
    quadraticTo(x(length * 0.45f, -width), y(length * 0.45f, -width), x(length, -width * 0.2f), y(length, -width * 0.2f))
    quadraticTo(x(length * 0.5f, width * 0.5f), y(length * 0.5f, width * 0.5f), at.x, at.y)
    close()
}

/**
 * Red field with a cut-out edge and a black silhouette behind the buttons, which start at [buttons].
 * The paths are built once per size; after that each frame only paints them.
 */
private fun CacheDrawScope.header(red: Color, buttons: Float, oled: Boolean): DrawResult {
    val w = size.width
    val h = size.height
    fun d(v: Float) = v * density
    val field = Path().apply {
        // On OLED only the edge is drawn, as a line; otherwise it is closed and filled.
        if (oled) moveTo(0f, h - d(1f)) else lineTo(0f, h - d(1f))
        cubicTo(w * 0.05f, h + d(1f), w * 0.09f, h, w * 0.13f, h - d(7f))
        cubicTo(w * 0.18f, h - d(15f), w * 0.27f, h - d(13f), w * 0.36f, h - d(9f))
        cubicTo(w * 0.44f, h - d(5f), w * 0.5f, h - d(12f), w * 0.62f, h - d(13f))
        lineTo(w, h - d(13f))
        if (!oled) {
            lineTo(w, 0f)
            close()
        }
    }
    val x = (if (buttons <= 0f || buttons >= w - d(8f)) w - d(44f) else buttons) - d(10f)
    val span = w - x
    val hair = Path().apply {
        moveTo(x + d(26f), 0f)
        cubicTo(x - d(2f), h * 0.14f, x - d(16f), h * 0.52f, x + d(6f), h - d(17f))
        // With a single button the two loops of the bun do not fit.
        if (span < d(100f)) cubicTo(x + d(16f), h - d(2f), x + span * 0.65f, h, w, h - d(6f))
        else {
            cubicTo(x + d(18f), h - d(3f), x + span * 0.36f, h + d(1f), x + span * 0.52f, h - d(8f))
            cubicTo(x + span * 0.64f, h - d(1f), x + span * 0.86f, h, w, h - d(9f))
        }
        lineTo(w, 0f)
        close()
    }
    // Highlights in the hair: next to the edge of the silhouette, where they do not get in the way of the buttons.
    val shine = Path().apply { for (i in 0..3) lock(Offset(x + d(7f + i * 8f), h - d(16f - i * 2.8f)), d(12f - i), d(2.8f), -58f + i * 9f) }
    return onDrawBehind {
        if (oled) drawPath(field, red, style = Stroke(d(2f))) else drawPath(field, red)
        drawPath(hair, if (oled) Color.Black else Ink.Black)
        drawPath(shine, red)
    }
}

// endregion
// region Pieces

/** Same as the Material bar, except with the poster style on. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TopAppBar(title: @Composable () -> Unit, modifier: Modifier = Modifier, navigationIcon: @Composable () -> Unit = {}, actions: @Composable RowScope.() -> Unit = {}) {
    val poster = LocalPoster.current ?: return androidx.compose.material3.TopAppBar(title, modifier, navigationIcon, actions)
    var left by remember { mutableFloatStateOf(0f) }
    var buttons by remember { mutableFloatStateOf(0f) }
    OnRed {
        androidx.compose.material3.TopAppBar(
            title, modifier.onGloballyPositioned { left = it.positionInRoot().x }.drawWithCache { header(poster.red, buttons - left, poster.oled) }.padding(bottom = 12.dp), navigationIcon,
            {
                Row(Modifier.onGloballyPositioned { buttons = it.positionInRoot().x }, verticalAlignment = Alignment.CenterVertically, content = actions)
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = Color.Transparent, scrolledContainerColor = Color.Transparent, titleContentColor = Ink.Bone,
                navigationIconContentColor = Ink.Bone, actionIconContentColor = Ink.Bone,
            ),
        )
    }
}

@Composable
fun FilterChip(selected: Boolean, onClick: () -> Unit, label: @Composable () -> Unit, modifier: Modifier = Modifier, leadingIcon: (@Composable () -> Unit)? = null) {
    val poster = LocalPoster.current ?: return androidx.compose.material3.FilterChip(selected, onClick, label, modifier, leadingIcon = leadingIcon)
    androidx.compose.material3.FilterChip(
        selected, onClick, label, modifier, leadingIcon = leadingIcon, shape = leaf(8.dp),
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = if (poster.dark) poster.red else Ink.Black, selectedLabelColor = Ink.Bone, selectedLeadingIconColor = Ink.Bone, labelColor = MaterialTheme.colorScheme.onSurface,
        ),
    )
}

/** The icon for empty screens, on an ink blot. */
@Composable
fun EmptyIcon(icon: ImageVector) {
    val poster = LocalPoster.current
    if (poster == null) {
        Icon(icon, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
        return
    }
    Box(
        Modifier.size(132.dp).drawWithCache {
            val w = size.width
            fun blob(dx: Float, dy: Float) = Path().apply {
                moveTo(w * (0.50f + dx), w * (0.04f + dy))
                cubicTo(w * (0.80f + dx), w * (0.00f + dy), w * (1.00f + dx), w * (0.26f + dy), w * (0.93f + dx), w * (0.50f + dy))
                cubicTo(w * (1.00f + dx), w * (0.78f + dy), w * (0.74f + dx), w * (0.98f + dy), w * (0.54f + dx), w * (0.88f + dy))
                cubicTo(w * (0.30f + dx), w * (1.00f + dy), w * (0.02f + dx), w * (0.82f + dy), w * (0.10f + dx), w * (0.54f + dy))
                cubicTo(w * (0.00f + dx), w * (0.26f + dy), w * (0.24f + dx), w * (0.02f + dy), w * (0.50f + dx), w * (0.04f + dy))
                close()
            }
            val shadow = blob(-0.06f, 0.05f)
            val stain = blob(0.04f, -0.02f)
            val shine = Path().apply { for (i in 0..3) lock(Offset(w * (0.62f + i * 0.075f), w * (0.10f + i * 0.035f)), w * (0.17f - i * 0.012f), w * 0.03f, 52f + i * 7f) }
            onDrawBehind {
                drawPath(shadow, if (poster.oled) Color(0xFF1C1C1C) else if (poster.dark) Color(0xFFCFCEC9) else Ink.Black)
                drawPath(stain, if (poster.oled) poster.red else Ink.Red)
                drawPath(shine, Ink.Black)
            }
        },
        Alignment.Center,
    ) { Icon(icon, null, Modifier.size(52.dp), tint = Ink.Bone) }
}

// endregion
