package com.wdtt.client.ui.components.layout

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp

/**
 * Tablets and unfolded foldables (the shorter side of the window 600 dp or more). The phone
 * layout is kept, but the screens' content and the floating tab bar stand in one column of
 * [COLUMN_MAX] in the middle instead of running across the whole width, and the main screen
 * puts its parts in the middle of the window (see HomeColumn).
 */
object Adaptive {
    val ColumnMax = 600.dp

    /** The shorter side of the window decides, so a turn of the device changes nothing. */
    @Composable
    fun wide(): Boolean = LocalConfiguration.current.let { minOf(it.screenWidthDp, it.screenHeightDp) >= 600 }
}

/** A screen of lists and settings: in one column in the middle on a wide window. */
@Composable
fun AdaptiveColumn(content: @Composable () -> Unit) {
    if (!Adaptive.wide()) {
        content()
        return
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.fillMaxHeight().widthIn(max = Adaptive.ColumnMax).fillMaxWidth()) { content() }
    }
}
