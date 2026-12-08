package com.wdtt.client.ui.motion

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow

/**
 * The lightest patter while a list scrolls: a touch for each row that goes by, no faster
 * than [AppHaptics.SCROLL_MIN_GAP_MS] in a fling. Only while the screen is in view and the
 * list is moving; nothing on a plain motor.
 */
@Composable
fun ScrollTicks(state: LazyListState) {
    val haptics = LocalAppHaptics.current
    val shown = LocalScreenShown.current
    LaunchedEffect(state, shown, haptics) {
        if (!shown) return@LaunchedEffect
        var last = state.firstVisibleItemIndex
        snapshotFlow { state.firstVisibleItemIndex }.collect { row ->
            if (row != last && state.isScrollInProgress) haptics.perform(Haptic.Scroll)
            last = row
        }
    }
}
