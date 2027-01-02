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
 * Tablets and unfolded foldables (the shorter side of the window 600 dp or more), and low screens
 * lying on their side (a head unit in a car: 853×480 dp and the like). The phone
 * layout is kept, but the screens' content and the floating tab bar stand in one column of
 * [COLUMN_MAX] in the middle instead of running across the whole width, and the main screen
 * puts its parts in the middle of the window (see HomeColumn).
 */
object Adaptive {
    val ColumnMax = 600.dp

    @Composable
    fun wide(): Boolean = LocalConfiguration.current.let { wide(it.screenWidthDp, it.screenHeightDp) }

    /**
     * The shorter side decides, so a turn of a tablet changes nothing. A lower screen counts only
     * lying on its side with room for the button and the power card side by side.
     */
    fun wide(widthDp: Int, heightDp: Int): Boolean = minOf(widthDp, heightDp) >= 600 || (widthDp >= 720 && widthDp > heightDp)

    /** The screen lies on its side by its make (a head unit), whichever way it is turned now ([rotation] — Surface.ROTATION_…). */
    fun lyingByMake(rotation: Int, width: Int, height: Int): Boolean =
        if (rotation == android.view.Surface.ROTATION_0 || rotation == android.view.Surface.ROTATION_180) width > height else height > width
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
