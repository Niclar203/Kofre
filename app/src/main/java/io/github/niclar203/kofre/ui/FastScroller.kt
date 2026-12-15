package io.github.niclar203.kofre.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.niclar203.kofre.core.GroupKey
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Side handle to jump through years of photos. It only appears if the list is long. */
@Composable
fun FastScroller(firstVisible: () -> Int, total: Int, scrolling: Boolean, scrollTo: suspend (Int) -> Unit, labelAt: (Int) -> GroupKey?) {
    if (total < 60) return
    val scope = rememberCoroutineScope()
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var visible by remember { mutableStateOf(false) }
    val fraction by remember(total) { derivedStateOf { if (dragging) dragFraction else (firstVisible().toFloat() / total).coerceIn(0f, 1f) } }
    val go by rememberUpdatedState(scrollTo)
    LaunchedEffect(scrolling, dragging) {
        if (scrolling || dragging) visible = true else {
            delay(1200)
            visible = false
        }
    }
    AnimatedVisibility(visible, enter = fadeIn(), exit = fadeOut()) {
        // The screen reader already walks through the list: this control would only get in the way.
        BoxWithConstraints(Modifier.fillMaxSize().clearAndSetSemantics {}) {
            val track = constraints.maxHeight.toFloat()
            val handle = with(androidx.compose.ui.platform.LocalDensity.current) { 56.dp.toPx() }
            val range = (track - handle).coerceAtLeast(1f)
            Box(
                Modifier.align(Alignment.TopEnd).offset { IntOffset(0, (fraction * range).roundToInt()) }.size(32.dp, 56.dp)
                    .pointerInput(total, range) {
                        detectVerticalDragGestures(
                            onDragStart = { dragFraction = fraction; dragging = true },
                            onDragEnd = { dragging = false }, onDragCancel = { dragging = false },
                        ) { change, amount ->
                            change.consume()
                            dragFraction = (dragFraction + amount / range).coerceIn(0f, 1f)
                            val target = (dragFraction * (total - 1)).roundToInt()
                            scope.launch { go(target) }
                        }
                    },
                Alignment.CenterEnd,
            ) {
                Box(Modifier.padding(end = 6.dp).width(8.dp).height(48.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
            }
            if (dragging) labelAt((dragFraction * (total - 1)).roundToInt())?.takeIf { it != GroupKey.All }?.let { key ->
                Text(
                    groupLabel(key),
                    Modifier.align(Alignment.TopEnd).offset { IntOffset(-40.dp.roundToPx(), (fraction * range).roundToInt() + 8.dp.roundToPx()) }
                        .background(MaterialTheme.colorScheme.primaryContainer, corner(20.dp)).padding(horizontal = 16.dp, vertical = 8.dp),
                    color = MaterialTheme.colorScheme.onPrimaryContainer, style = MaterialTheme.typography.titleSmall,
                )
            }
        }
    }
}
