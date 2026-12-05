package com.wdtt.client.ui.motion

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.isOutOfBounds

/** How long a finger rests on a row before it is marked as held: a flick of the list is not. */
const val HOLD_SHOW_MS = 90L

/**
 * Tells while a finger holds this element: true a moment after it comes down and rests,
 * false when it lifts, leaves or the list under it starts scrolling. Only watches: a tap
 * does nothing, nothing is consumed (the list still scrolls), and a press that a child
 * takes (a switch in the row) is not a hold of the row.
 */
fun Modifier.pressHold(onHold: (Boolean) -> Unit): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = true)
        var lit = false
        var last = down.uptimeMillis
        try {
            while (true) {
                // Final pass: by then the list has had its say, a scroll shows as consumed moves.
                val event: PointerEvent? = if (lit) {
                    awaitPointerEvent(PointerEventPass.Final)
                } else {
                    val left = HOLD_SHOW_MS - (last - down.uptimeMillis)
                    if (left <= 0) null else withTimeoutOrNull(left) { awaitPointerEvent(PointerEventPass.Final) }
                }
                if (event == null) {
                    lit = true
                    onHold(true)
                    continue
                }
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                last = change.uptimeMillis
                if (!change.pressed) break
                if (change.isConsumed || change.isOutOfBounds(size, extendedTouchPadding)) break
            }
        } finally {
            if (lit) onHold(false)
        }
    }
}
