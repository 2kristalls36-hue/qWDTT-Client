package com.wdtt.client.ui.home

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState

/** Held this long the arrow opens the list by itself, without waiting for the finger to move. */
private const val HOLD_MS = 250L

/**
 * One movement from the arrow of the chip to a profile: the arrow is held, the list opens, the
 * finger goes down over the rows and is lifted on the needed one. The finger belongs to the window
 * of the main screen and the rows to the window of the list, so they meet on the screen.
 */
@Stable
internal class MenuDrag {
    /** The profile under the finger. */
    var over by mutableStateOf<String?>(null)
    private val rows = mutableMapOf<String, LayoutCoordinates>()

    fun row(id: String) = Modifier.onGloballyPositioned { rows[id] = it }

    /** [slack]: a finger a little aside of the list still means the row beside it. */
    fun at(point: Offset, slack: Float): String? = rows.entries.firstOrNull { (_, row) ->
        row.isAttached && row.positionOnScreen().let {
            point.y >= it.y && point.y < it.y + row.size.height && point.x >= it.x - slack && point.x <= it.x + row.size.width + slack
        }
    }?.key
}

/**
 * Put after `clickable`: a short tap stays its own. [onOpen] — held or led away; [onOver] — another
 * row under the finger; [onEnd] — lifted: on a row, or beside the list (null). Lifted where it was
 * put, the finger leaves the list open, as after a tap.
 */
internal fun Modifier.dragIntoMenu(drag: MenuDrag, onOpen: () -> Unit, onOver: () -> Unit, onEnd: (String?) -> Unit) = composed {
    val open by rememberUpdatedState(onOpen)
    val over by rememberUpdatedState(onOver)
    val end by rememberUpdatedState(onEnd)
    val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
    onGloballyPositioned { place[0] = it }.pointerInput(drag) {
        val slack = 24.dp.toPx()
        fun under(point: Offset) = place[0]?.takeIf { it.isAttached }?.let { drag.at(it.positionOnScreen() + point, slack) }
        awaitEachGesture {
            val down = awaitFirstDown()
            var lifted = false
            withTimeoutOrNull(HOLD_MS) {
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                    if (change == null || change.changedToUpIgnoreConsumed() || change.isConsumed) { lifted = true; break }
                    if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) { change.consume(); break }
                }
            }
            if (lifted) return@awaitEachGesture
            open()
            var left = false
            try {
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    // Taken away by the system, not lifted: the list stays for a tap.
                    if (change.isConsumed) break
                    val inside = change.position.x in 0f..size.width.toFloat() && change.position.y in 0f..size.height.toFloat()
                    if (!inside) left = true
                    val row = under(change.position)
                    // Consumed: the tap does not come after it, and the screen does not scroll.
                    change.consume()
                    if (change.changedToUpIgnoreConsumed()) {
                        if (row != null || (left && !inside)) end(row)
                        break
                    }
                    if (row != drag.over) { drag.over = row; if (row != null) over() }
                }
            } finally { drag.over = null }
        }
    }
}
