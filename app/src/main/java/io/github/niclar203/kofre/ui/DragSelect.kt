package io.github.niclar203.kofre.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import kotlinx.coroutines.delay

/** Which item is under the finger in a list or grid, and how to scroll it. */
interface DragArea {
    /** The key (the one from `items(key = …)`) of the item at [point], or null if there is none there. */
    fun keyAt(point: Offset): Any?
    suspend fun scroll(px: Float)
}

fun LazyGridState.dragArea(): DragArea = object : DragArea {
    override fun keyAt(point: Offset) =
        layoutInfo.visibleItemsInfo.firstOrNull { IntRect(it.offset, it.size).contains(point.round()) }?.key
    override suspend fun scroll(px: Float) { scrollBy(px) }
}

fun LazyStaggeredGridState.dragArea(): DragArea = object : DragArea {
    override fun keyAt(point: Offset) =
        layoutInfo.visibleItemsInfo.firstOrNull { IntRect(it.offset, it.size).contains(point.round()) }?.key
    override suspend fun scroll(px: Float) { scrollBy(px) }
}

/** Vertical list: each row takes the full width. */
fun LazyListState.dragArea(): DragArea = object : DragArea {
    override fun keyAt(point: Offset) =
        layoutInfo.visibleItemsInfo.firstOrNull { point.y.toInt() in it.offset until it.offset + it.size }?.key
    override suspend fun scroll(px: Float) { scrollBy(px) }
}

/**
 * What is selected while sliding: what there was at the start ([before]) plus (or minus, if it started on an item already
 * marked) every item in [keys] between the first one pressed and the one now under the finger. When the finger goes back,
 * the items left outside the range return to how they were.
 */
internal fun dragSelection(keys: List<String>, before: Set<String>, from: Int, to: Int, adding: Boolean): Set<String> {
    val span = keys.subList(minOf(from, to), maxOf(from, to) + 1)
    return if (adding) before + span else before - span.toSet()
}

/**
 * Long-pressing an item selects it, and without lifting the finger, sliding over others selects them too, as in photo
 * galleries. Near the top or bottom edge the list scrolls by itself. [keys]: what can be selected, in the order it appears;
 * anything not there (headers, special rows) does not count.
 */
@Composable
fun Modifier.dragToSelect(area: DragArea, keys: List<String>, selection: Set<String>, onChange: (Set<String>) -> Unit): Modifier {
    // Everything is read on the fly: the gesture does not restart even if the list or the selection change while sliding.
    val target by rememberUpdatedState(area)
    val order by rememberUpdatedState(keys)
    val current by rememberUpdatedState(selection)
    val change by rememberUpdatedState(onChange)
    val haptics = LocalHapticFeedback.current
    val edge = with(LocalDensity.current) { 72.dp.toPx() }

    class Drag(val from: Int, val adding: Boolean, val before: Set<String>, var point: Offset, var to: Int)
    var drag by remember { mutableStateOf<Drag?>(null) }
    var speed by remember { mutableFloatStateOf(0f) }

    fun follow(point: Offset) {
        val d = drag ?: return
        d.point = point
        val key = target.keyAt(point) as? String ?: return
        val to = order.indexOf(key)
        if (to < 0 || to == d.to) return
        d.to = to
        change(dragSelection(order, d.before, d.from, to, d.adding))
    }

    // While the finger is near an edge, the list moves on by itself and keeps marking whatever passes under it.
    LaunchedEffect(speed) {
        while (speed != 0f) {
            target.scroll(speed)
            drag?.let { follow(it.point) }
            delay(16)
        }
    }

    fun stop() {
        drag = null
        speed = 0f
    }

    return pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            // If the finger moves before the long press, it is a normal scroll and the list handles it.
            val press = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
            val key = target.keyAt(press.position) as? String
            val from = if (key == null) -1 else order.indexOf(key)
            // Outside an item that can be marked (a header, a special row), everything carries on as usual.
            if (from < 0) return@awaitEachGesture
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            val adding = key !in current
            drag = Drag(from, adding, current, press.position, from)
            change(dragSelection(order, current, from, from, adding))
            try {
                // From here on the gesture belongs to the selection: it is consumed before anyone else, so that on release the item does not take
                // it for a tap (which would unmark it) and the list does not scroll.
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val pointer = event.changes.firstOrNull { it.id == press.id } ?: break
                    pointer.consume()
                    if (!pointer.pressed) break
                    follow(pointer.position)
                    val y = pointer.position.y
                    speed = when {
                        y < edge -> -(edge - y) / 3
                        y > size.height - edge -> (y - (size.height - edge)) / 3
                        else -> 0f
                    }
                }
            } finally {
                stop()
            }
        }
    }
}

/**
 * For an item in a list with [dragToSelect]: the normal tap, and the "select" action for screen reader users
 * (with a finger, long-pressing is already handled by the list).
 */
fun Modifier.selectableItem(label: String, onSelect: () -> Unit): Modifier =
    semantics { onLongClick(label) { onSelect(); true } }
