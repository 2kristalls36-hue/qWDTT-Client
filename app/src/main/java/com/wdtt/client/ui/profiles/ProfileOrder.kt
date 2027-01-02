package com.wdtt.client.ui.profiles

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wdtt.client.ConnectionProfile
import com.wdtt.client.ui.motion.AppHaptics
import com.wdtt.client.ui.motion.Haptic
import com.wdtt.client.ui.motion.LocalAppHaptics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Profiles change places (the owner's wish): held for a moment, a row is lifted and follows the
 * finger, the others make room. The order is saved when it is let go.
 */
internal class ProfileOrder(
    private val list: LazyListState,
    private val haptics: AppHaptics,
    private val scope: CoroutineScope,
    private val save: (List<String>) -> Unit,
) {
    /** The order on the screen while it is not saved yet; null — as stored. */
    private var order by mutableStateOf<List<String>?>(null)
    private var ids = emptyList<String>()
    private var pinnedCount = 0

    /** The lifted row, until the finger lets go. */
    var held by mutableStateOf<String?>(null)
        private set
    /** The row that is settling into its place. */
    private var settling by mutableStateOf<String?>(null)
    private val settle = Animatable(0f)
    /** Where the top of the lifted row is: with the finger, not with the list. */
    private var top by mutableFloatStateOf(0f)
    /** The same without the limits: the finger may go further than the row. */
    private var finger = 0f
    private var from = -1
    /** Covered by the header and by the bar. */
    private var edgeTop = 0f
    private var edgeBottom = 0f

    fun arranged(profiles: List<ConnectionProfile>): List<ConnectionProfile> {
        val shown = order?.let { o -> profiles.sortedBy { p -> o.indexOf(p.id).let { if (it < 0) Int.MAX_VALUE else it } } } ?: profiles
        pinnedCount = profiles.count { it.pinned }
        ids = shown.map { it.id }
        return shown
    }

    /** The store has caught up with what is shown. */
    fun stored(profiles: List<ConnectionProfile>) {
        if (held == null && order != null && profiles.map { it.id } == order) order = null
    }

    fun raised(id: String) = id == held || id == settling

    /** How far from its place in the list a row is drawn; read while drawing. */
    fun shift(id: String): Float = when (id) {
        held -> info(id)?.let { top - it.offset } ?: 0f
        settling -> settle.value
        else -> 0f
    }

    private fun info(id: String): LazyListItemInfo? = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == id }

    fun lift(id: String) {
        val row = info(id) ?: return
        settling = null
        top = row.offset.toFloat()
        finger = top
        from = ids.indexOf(id)
        held = id
        haptics.perform(Haptic.Grab)
    }

    fun drag(dy: Float) {
        val size = held?.let { info(it) }?.size ?: return
        finger += dy
        // At least half of the row stays in sight, whatever the finger does.
        val view = list.layoutInfo
        val first = view.viewportStartOffset + edgeTop - size / 2f
        top = finger.coerceIn(first, (view.viewportEndOffset - edgeBottom - size / 2f).coerceAtLeast(first))
        makeRoom()
    }

    private fun makeRoom() {
        val id = held ?: return
        val mine = info(id) ?: return
        val at = ids.indexOf(id)
        // The list is not laid out in the new order yet: its places are still the old ones.
        if (mine.index != at) return
        val to = list.layoutInfo.visibleItemsInfo.filter { row ->
            if ((row.index < pinnedCount) != (at < pinnedCount)) return@filter false
            val middle = row.offset + row.size / 2f
            if (row.index > at) top + mine.size > middle else row.index < at && top < middle
        }.let { passed -> if (passed.any { it.index > at }) passed.maxBy { it.index } else passed.minByOrNull { it.index } } ?: return
        // The list holds on to the row at its top: it would scroll away with it.
        if (at == list.firstVisibleItemIndex || to.index == list.firstVisibleItemIndex) {
            list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
        }
        move(id, to.index)
        haptics.perform(Haptic.Tick)
    }

    private fun move(id: String, to: Int) {
        ids = ids.toMutableList().apply { remove(id); add(to.coerceIn(0, size), id) }
        order = ids
    }

    /** By [step] places without a finger: TalkBack. */
    fun step(id: String, step: Int): Boolean {
        val to = ids.indexOf(id) + step
        if (to !in ids.indices || (to < pinnedCount) != (ids.indexOf(id) < pinnedCount)) return false
        move(id, to)
        save(ids)
        return true
    }

    fun drop() {
        val id = held ?: return
        val from = shift(id)
        haptics.perform(Haptic.Drop)
        com.wdtt.client.report.ReportRecorder.event("Порядок профилей: место ${this.from + 1} → ${ids.indexOf(id) + 1}")
        settling = id
        held = null
        scope.launch {
            settle.snapTo(from)
            settle.animateTo(0f, tween(180))
            if (settling == id) settling = null
        }
        if (order != null) save(ids)
    }

    /** At the edge of the list a held row pulls it along. [edgeTop], [edgeBottom] — covered by the header and the bar. */
    suspend fun scrollAtEdges(edgeTop: Float, edgeBottom: Float, step: Float) {
        this.edgeTop = edgeTop
        this.edgeBottom = edgeBottom
        while (held != null) {
            withFrameNanos { }
            val size = held?.let { info(it) }?.size ?: continue
            val view = list.layoutInfo
            val by = when {
                top < view.viewportStartOffset + edgeTop -> -step
                top + size > view.viewportEndOffset - edgeBottom -> step
                else -> continue
            }
            if (list.scrollBy(by) != 0f) makeRoom()
        }
    }
}

/** [headerHeight], [barHeight]: what covers the list above and below. */
@Composable
internal fun rememberProfileOrder(list: LazyListState, headerHeight: Dp, barHeight: Dp, save: (List<String>) -> Unit): ProfileOrder {
    val haptics = LocalAppHaptics.current
    val scope = rememberCoroutineScope()
    val latest by rememberUpdatedState(save)
    val order = remember(list) { ProfileOrder(list, haptics, scope) { latest(it) } }
    val density = LocalDensity.current
    LaunchedEffect(order.held != null) {
        with(density) { order.scrollAtEdges(headerHeight.toPx(), barHeight.toPx(), 7.dp.toPx()) }
    }
    return order
}

/** Holding this row lifts it. */
internal fun Modifier.movable(order: ProfileOrder, id: String): Modifier = pointerInput(order, id) {
    detectDragGesturesAfterLongPress(
        onDragStart = { order.lift(id) },
        onDrag = { change, by -> change.consume(); order.drag(by.y) },
        onDragEnd = { order.drop() },
        onDragCancel = { order.drop() },
    )
}
