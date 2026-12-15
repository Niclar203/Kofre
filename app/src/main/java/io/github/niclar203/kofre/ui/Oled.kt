package io.github.niclar203.kofre.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp

/*
 * OLED mode. "Pure black" only turns off the background; here the bars, cards and menus also go black, told apart by a thin
 * border instead of a lit grey. White and color fills are dimmed.
 */

val LocalOled = staticCompositionLocalOf { false }

internal fun ColorScheme.oled(): ColorScheme {
    fun dim(c: Color) = lerp(c, Color.Black, 0.35f)
    val text = Color(0xFFD4D4D4)
    val off = Color.Black
    return copy(
        background = off, surface = off, surfaceContainerLowest = off, surfaceContainerLow = off, surfaceContainer = off,
        // Only for what must show on top: messages, slider tracks and text fields.
        surfaceContainerHigh = Color(0xFF0D0D0D), surfaceContainerHighest = Color(0xFF1C1C1C), surfaceVariant = Color(0xFF1C1C1C),
        onBackground = text, onSurface = text, onSurfaceVariant = Color(0xFF9E9E9E), outline = Color(0xFF6E6E6E), outlineVariant = Color(0xFF2C2C2C),
        primaryContainer = dim(primaryContainer), secondaryContainer = dim(secondaryContainer), tertiaryContainer = dim(tertiaryContainer),
        inverseSurface = Color(0xFF1C1C1C), inverseOnSurface = text, inversePrimary = lerp(primary, Color.White, 0.25f),
    )
}

/** Border of cards and menus; none in the other modes. */
@Composable
@ReadOnlyComposable
fun oledBorder(): BorderStroke? = if (LocalOled.current) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null

/** The Material menu, with a border in OLED mode: black on black, its edge would not show. */
@Composable
fun DropdownMenu(expanded: Boolean, onDismissRequest: () -> Unit, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    androidx.compose.material3.DropdownMenu(expanded, onDismissRequest, modifier, border = oledBorder(), content = content)
