package com.wdtt.client.ui.components.surface

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import com.wdtt.client.report.recordTaps
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.unit.Dp
import com.wdtt.client.ui.theme.ArdttLayout
import com.wdtt.client.ui.theme.ArdttShapes
import com.wdtt.client.ui.theme.ArdttSpacing
import com.wdtt.client.ui.theme.LevelTheme
import com.wdtt.client.ui.theme.sheetContainerColor

/**
 * Scrollable modal sheet for content that is not a confirm/cancel dialog —
 * use [ArdttDialog] for those. Shared so the corner radius, navigation-bar
 * inset and trailing padding cannot drift between sheets.
 *
 * Children get no horizontal padding: rows that must reach the rim (dividers,
 * device lists) opt out, the rest apply [ArdttSheetDefaults.HorizontalPadding].
 * The sheet fill is opaque.
 */
object ArdttSheetDefaults {
    val HorizontalPadding: Dp = ArdttLayout.SheetPadding
    val ItemSpacing: Dp = ArdttSpacing.Large
    val BottomPadding: Dp = ArdttSpacing.XXXLarge
    val CompactBottomPadding: Dp = ArdttSpacing.XLarge
    /** Height of the handle with its margins (Material's). */
    val Handle: Dp = 48.dp
    val CompactHandle: Dp = 28.dp
    /** Between the status bar and the highest sheet. */
    val TopGap: Dp = 12.dp
}

/** The bar of Material's handle (32×4 dp), closer to the edge and to the content. */
@Composable
private fun CompactHandle() = Box(Modifier.height(ArdttSheetDefaults.CompactHandle), contentAlignment = Alignment.Center) {
    Box(Modifier.size(32.dp, 4.dp).background(MaterialTheme.colorScheme.onSurfaceVariant, CircleShape))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArdttBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    scrollable: Boolean = true,
    /** Caps the sheet at this share of the screen height; null — up to the full screen. */
    maxHeightFraction: Float? = null,
    /** A smaller handle and bottom margin, for a sheet short of height. */
    compact: Boolean = false,
    bottomPadding: Dp = if (compact) ArdttSheetDefaults.CompactBottomPadding else ArdttSheetDefaults.BottomPadding,
    verticalArrangement: Arrangement.Vertical =
        Arrangement.spacedBy(ArdttSheetDefaults.ItemSpacing),
    content: @Composable ColumnScope.() -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val dawn = rememberDawn(sheetState)
    val ceiling = sheetCeiling()
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = dawn?.over() ?: Modifier,
        sheetState = sheetState,
        shape = sheetShape(),
        containerColor = sheetContainerColor(),
        dragHandle = {
            val handle: @Composable () -> Unit = { if (compact) CompactHandle() else BottomSheetDefaults.DragHandle() }
            if (dawn != null) dawn.Handle(handle) else handle()
        },
    ) { LevelTheme {
        com.wdtt.client.ui.home.RecordingEdge()
        Column(
            modifier = ceiling
                .recordTaps(window = true)
                .then(modifier)
                .fillMaxWidth()
                .then(
                    if (maxHeightFraction != null) {
                        Modifier.heightIn(max = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * maxHeightFraction).dp)
                    } else Modifier
                )
                .navigationBarsPadding()
                .then(if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .padding(bottom = bottomPadding),
            verticalArrangement = verticalArrangement,
            content = content,
        )
    } }
}

/**
 * For the content of a sheet: however long, the sheet ends [ArdttSheetDefaults.TopGap] under the
 * status bar (and the camera) and what does not fit scrolls. Read outside the sheet: its own
 * window has no insets in the first frame.
 */
@Composable
internal fun sheetCeiling(): Modifier {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val bars = WindowInsets.statusBars.union(WindowInsets.displayCutout)
    return Modifier.layout { measurable, constraints ->
        // The sheet is offered the whole window, so what is left out here stays free above it.
        val free = bars.getTop(density) + ArdttSheetDefaults.TopGap.roundToPx()
        val max = if (constraints.hasBoundedHeight) (constraints.maxHeight - free).coerceAtLeast(constraints.minHeight) else constraints.maxHeight
        val placed = measurable.measure(constraints.copy(maxHeight = max))
        layout(placed.width, placed.height) { placed.place(0, 0) }
    }
}

/** A sheet runs edge to edge: its top corners take the screen's own radius. */
@Composable
internal fun sheetRadius(): Dp =
    com.wdtt.client.ui.components.layout.fitRadius(com.wdtt.client.ui.theme.ArdttRadius.Section, inset = 0.dp)

@Composable
internal fun sheetShape(): androidx.compose.ui.graphics.Shape = sheetRadius().let {
    androidx.compose.foundation.shape.RoundedCornerShape(topStart = it, topEnd = it)
}
