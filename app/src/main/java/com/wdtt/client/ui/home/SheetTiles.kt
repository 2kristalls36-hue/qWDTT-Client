package com.wdtt.client.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wdtt.client.ui.components.surface.ArdttSheetDefaults

/**
 * The sheets of the home screen (time, traffic, ping, whitelists) open to one height: about
 * [SHEET_FRACTION] of the screen. A short sheet does not leave a gap at the bottom: the part
 * marked [SheetStretch] (tiles or a chart) takes the rest. A sheet whose content is taller
 * (large font, landscape) grows as before.
 */
internal const val SHEET_FRACTION = 0.55f

/** The drag handle of the modal sheet above the content. */
private val SheetHandle = 48.dp

internal object SheetStretch

/** The content height that makes the sheet [SHEET_FRACTION] of the screen. */
@Composable
internal fun sheetBodyMinHeight(): Dp {
    val nav = with(LocalDensity.current) { WindowInsets.navigationBars.getBottom(this).toDp() }
    val screen = LocalConfiguration.current.screenHeightDp.dp
    return (screen * SHEET_FRACTION - SheetHandle - ArdttSheetDefaults.BottomPadding - nav).coerceAtLeast(0.dp)
}

/**
 * A column at least [minHeight] tall: the child with `Modifier.layoutId(SheetStretch)` gets
 * the height the others leave (not less than its own). Works inside a vertical scroll.
 */
@Composable
internal fun StretchColumn(
    minHeight: Dp,
    modifier: Modifier = Modifier,
    spacing: Dp = 10.dp,
    content: @Composable () -> Unit,
) {
    Layout(content, modifier) { measurables, constraints ->
        val width = constraints.maxWidth
        val gap = spacing.roundToPx()
        val byWidth = Constraints(minWidth = width, maxWidth = width)
        val stretch = measurables.indexOfFirst { it.layoutId == SheetStretch }
        val placeables = arrayOfNulls<Placeable>(measurables.size)
        measurables.forEachIndexed { i, m -> if (i != stretch) placeables[i] = m.measure(byWidth) }
        val gaps = gap * (measurables.size - 1).coerceAtLeast(0)
        if (stretch >= 0) {
            val m = measurables[stretch]
            val others = placeables.sumOf { it?.height ?: 0 } + gaps
            val height = maxOf(m.minIntrinsicHeight(width), minHeight.roundToPx() - others)
            placeables[stretch] = m.measure(Constraints.fixed(width, height))
        }
        val total = placeables.sumOf { it!!.height } + gaps
        layout(width, total) {
            var y = 0
            placeables.forEach { p ->
                p!!.placeRelative(0, y)
                y += p.height + gap
            }
        }
    }
}

private val TileShape = RoundedCornerShape(16.dp)

/** A row of tiles sharing the height of the row. */
@Composable
internal fun TileRow(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), content = content)
}

/** Tiles fill the height given to the group, each row an equal share. */
@Composable
internal fun TileGroup(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
}

/**
 * One figure: its label above, the value below; one element for TalkBack («label, value»).
 * [dot] — a status point before the value, as the service rows of the whitelists.
 */
@Composable
internal fun StatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    tint: Color? = null,
    dot: Boolean = false,
    /** Three in a row: narrower padding and a smaller value, so a word does not break. */
    compact: Boolean = false,
    /** Lines the label takes at least: tiles of one row keep their values on one line. */
    labelLines: Int = 1,
    leading: (@Composable () -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier
            .semantics(mergeDescendants = true) {}
            .clip(TileShape)
            .background(scheme.surfaceVariant)
            .padding(horizontal = if (compact) 8.dp else 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        // Narrow tiles shrink a long word a little (to 85 %) instead of breaking it.
        if (compact) com.wdtt.client.ui.components.control.FitText(label, style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant, textAlign = TextAlign.Start)
        else Text(label, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, minLines = labelLines)
        Row(verticalAlignment = Alignment.CenterVertically) {
            leading?.let { it(); Box(Modifier.size(6.dp)) }
            if (dot && tint != null) Box(Modifier.padding(end = 6.dp).size(6.dp).background(tint, CircleShape))
            if (compact) com.wdtt.client.ui.components.control.FitText(
                value,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = tint ?: scheme.onSurface,
                textAlign = TextAlign.Start,
            ) else Text(
                value,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = tint ?: scheme.onSurface,
            )
        }
    }
}

/**
 * The main figure of a sheet, large and centred on a plate tinted by [accent]: the session
 * duration, the operator. [label] above it, if any.
 */
@Composable
internal fun HeroTile(
    value: String,
    accent: Color,
    modifier: Modifier = Modifier,
    label: String? = null,
    large: Boolean = true,
    valueModifier: Modifier = Modifier,
    valueStyle: androidx.compose.ui.text.TextStyle? = null,
) {
    Column(
        modifier
            .semantics(mergeDescendants = true) {}
            .clip(TileShape)
            .background(accent.copy(alpha = 0.12f))
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (label != null) Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            value,
            valueModifier,
            style = valueStyle ?: if (large) MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.SemiBold)
                else MaterialTheme.typography.bodyLarge,
            color = if (large) accent else MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
    }
}

/** Fills the tile's share of a [TileRow]. */
internal fun RowScope.cell(): Modifier = Modifier.weight(1f).fillMaxHeight()
