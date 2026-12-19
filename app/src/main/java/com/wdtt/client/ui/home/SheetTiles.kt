package com.wdtt.client.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import com.wdtt.client.ui.components.surface.ArdttSheetDefaults

/**
 * Fallback share of the screen (55 %) for the home-screen sheets (time, traffic, ping,
 * whitelists) when the position of the stats tiles is unknown. On the home screen the sheet
 * rises up to 12 dp below the bottom edge of the stats tiles, keeping «Время», «Трафик» and
 * «Пинг» fully visible above it; [SHEET_FRACTION] applies only while that position is unknown
 * (tests, other screens). A short sheet does not leave a gap at the bottom: the part marked
 * [SheetStretch] (tiles or a chart) takes the rest. When the other content is taller (large
 * font, landscape), the stretch part shrinks towards the remaining space, but not below the
 * smaller of its minimum intrinsic height and 96 dp.
 */
internal const val SHEET_FRACTION = 0.55f

/** The drag handle of the modal sheet above the content. */
private val SheetHandle = 48.dp

/** Window Y of the bottom edge of the home stats row, px. */
internal object SheetAnchor {
    var bottomPx by mutableStateOf<Float?>(null)
    /**
     * Height of the main window, taken with the tiles: the sheet's own window is not measured
     * on its first frame, and the sheet used to open at the fallback height and then jump.
     */
    var windowPx by mutableStateOf<Int?>(null)
    /** Window Y of the top edge of the «Режим» card, px: the sheets rise a little above it. */
    var powerTopPx by mutableStateOf<Float?>(null)
}

/** How far the sheet's top edge rises above the «Режим» card. */
internal val SheetAbovePower = 4.dp

internal object SheetStretch

/**
 * The content height that makes the sheet's top stand [SheetAbovePower] above the «Режим» card
 * (below the stats tiles), or 12 dp under the tiles when the card's position is unknown.
 * When the tiles' position is unknown (or the window is not measured yet), falls back to
 * [SHEET_FRACTION] of the screen. The anchored sheet height is clamped between 0.40 and 0.85
 * of the window so odd layouts stay sane.
 */
@Composable
internal fun sheetBodyMinHeight(): Dp {
    val density = LocalDensity.current
    val nav = with(density) { WindowInsets.navigationBars.getBottom(this).toDp() }
    val screen = LocalConfiguration.current.screenHeightDp.dp
    val windowHeightPx = SheetAnchor.windowPx ?: LocalView.current.rootView.height
    val anchorPx = SheetAnchor.bottomPx
    if (anchorPx != null && windowHeightPx > 0) {
        // Just above the «Режим» card when it stands under the tiles (not beside them in
        // landscape), never over the tiles themselves; otherwise 12 dp under the tiles.
        val powerTop = SheetAnchor.powerTopPx?.takeIf { it > anchorPx }
        val topPx = if (powerTop != null) {
            maxOf(powerTop - with(density) { SheetAbovePower.toPx() }, anchorPx + with(density) { 2.dp.toPx() })
        } else {
            anchorPx + with(density) { 12.dp.toPx() }
        }
        val sheetHeightPx = (windowHeightPx - topPx)
            .coerceIn(windowHeightPx * 0.40f, windowHeightPx * 0.85f)
        val sheetHeight = with(density) { sheetHeightPx.toDp() }
        return (sheetHeight - SheetHandle - ArdttSheetDefaults.BottomPadding - nav).coerceAtLeast(0.dp)
    }
    return (screen * SHEET_FRACTION - SheetHandle - ArdttSheetDefaults.BottomPadding - nav).coerceAtLeast(0.dp)
}

/**
 * A column at least [minHeight] tall: the child with `Modifier.layoutId(SheetStretch)` gets
 * the height the others leave, growing into spare room. If its content would make the column
 * taller, it shrinks with the sheet, down to the smaller of its minimum intrinsic height and
 * 96 dp. Works inside a vertical scroll.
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
            val floor = minOf(m.minIntrinsicHeight(width), 96.dp.roundToPx())
            val height = maxOf(minHeight.roundToPx() - others, floor)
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

/** Fitted value sizes reported by the [StatTile]s of one [TileRow]. */
private val LocalRowValueSize = compositionLocalOf<SnapshotStateMap<Any, TextUnit>?> { null }

/** A row of tiles sharing the height of the row. */
@Composable
internal fun TileRow(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    val rowSizes = remember { mutableStateMapOf<Any, TextUnit>() }
    CompositionLocalProvider(LocalRowValueSize provides rowSizes) {
        Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

/** Tiles fill the height given to the group, each row an equal share. */
@Composable
internal fun TileGroup(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
}

/**
 * One figure: the label in the top-left corner, the value in the bottom-right; one element
 * for TalkBack («label, value»).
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
    sub: String? = null,
    leading: (@Composable () -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val valueStyle = if (compact) {
        MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
    } else {
        MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
    }
    Column(
        modifier
            .heightIn(min = 64.dp)
            .semantics(mergeDescendants = true) {
                if (sub != null) contentDescription = "$label, $value, $sub"
            }
            .clip(TileShape)
            .background(scheme.surfaceVariant)
            .padding(horizontal = if (compact) 8.dp else 12.dp, vertical = 10.dp),
    ) {
        // Narrow tiles shrink a long word a little (to 85 %) instead of breaking it.
        if (compact) {
            com.wdtt.client.ui.components.control.FitText(
                label,
                modifier = Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                textAlign = TextAlign.Start,
            )
        } else {
            Text(
                label,
                Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                minLines = labelLines,
                textAlign = TextAlign.Start,
            )
        }
        Spacer(Modifier.weight(1f))
        // With a sub line the glyph sits beside it, so the value gets the whole width.
        if (sub != null) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                leading?.let {
                    it()
                    Box(Modifier.size(4.dp))
                }
                Text(
                    sub,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.End,
                )
            }
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            leading?.takeIf { sub == null }?.let {
                it()
                Box(Modifier.size(6.dp))
            }
            if (dot && tint != null) {
                Box(Modifier.padding(end = 6.dp).size(6.dp).background(tint, CircleShape))
            }
            AutoSizeValue(
                text = value,
                style = valueStyle,
                color = tint ?: scheme.onSurface,
                maxSize = if (compact) 22.sp else 28.sp,
                minSize = if (compact) 11.sp else 14.sp,
            )
        }
    }
}

/**
 * Text on one line at the largest font size in [minSize]..[maxSize] that fits the available
 * width and height; ellipsizes at [minSize] if nothing fits.
 */
@Composable
internal fun AutoSizeValue(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    maxSize: TextUnit,
    minSize: TextUnit,
) {
    val measurer = rememberTextMeasurer()
    val rowSizes = LocalRowValueSize.current
    val rowKey = remember { Any() }
    DisposableEffect(rowSizes, rowKey) {
        onDispose { rowSizes?.remove(rowKey) }
    }
    // Width at the smallest size (the value may shrink to fit), height at the largest:
    // rows sized by intrinsics must leave room for the value to grow, not pin it at minSize.
    val intrinsic = remember(text, style, minSize, maxSize, measurer) {
        val narrow = measurer.measure(
            text = text,
            style = style.atSize(minSize),
            maxLines = 1,
            softWrap = false,
            constraints = Constraints(),
        ).size
        val tall = measurer.measure(
            text = text,
            style = style.atSize(maxSize),
            maxLines = 1,
            softWrap = false,
            constraints = Constraints(),
        ).size
        androidx.compose.ui.unit.IntSize(narrow.width, tall.height)
    }
    // BoxWithConstraints has no intrinsic measurement; shield it from IntrinsicSize rows.
    val policy = remember(intrinsic) {
        object : MeasurePolicy {
            override fun MeasureScope.measure(
                measurables: List<Measurable>,
                constraints: Constraints,
            ): MeasureResult {
                val placeable = measurables.single().measure(constraints)
                return layout(placeable.width, placeable.height) { placeable.place(0, 0) }
            }

            override fun IntrinsicMeasureScope.minIntrinsicWidth(
                measurables: List<IntrinsicMeasurable>,
                height: Int,
            ): Int = intrinsic.width

            override fun IntrinsicMeasureScope.maxIntrinsicWidth(
                measurables: List<IntrinsicMeasurable>,
                height: Int,
            ): Int = intrinsic.width

            override fun IntrinsicMeasureScope.minIntrinsicHeight(
                measurables: List<IntrinsicMeasurable>,
                width: Int,
            ): Int = intrinsic.height

            override fun IntrinsicMeasureScope.maxIntrinsicHeight(
                measurables: List<IntrinsicMeasurable>,
                width: Int,
            ): Int = intrinsic.height
        }
    }
    Layout(
        content = {
            BoxWithConstraints {
                val fitted = remember(text, style, constraints, maxSize, minSize, measurer) {
                    fitTextStyle(measurer, text, style, constraints, maxSize, minSize)
                }
                val ownSize = fitted.fontSize
                SideEffect {
                    if (rowSizes != null && rowSizes[rowKey] != ownSize) {
                        rowSizes[rowKey] = ownSize
                    }
                }
                val rowMin = rowSizes?.values?.minByOrNull { it.value }
                val renderSize = if (rowMin == null || ownSize.value <= rowMin.value) ownSize else rowMin
                Text(
                    text = text,
                    style = style.atSize(renderSize),
                    color = color,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.End,
                )
            }
        },
        modifier = modifier,
        measurePolicy = policy,
    )
}

private fun fitTextStyle(
    measurer: TextMeasurer,
    text: String,
    style: TextStyle,
    constraints: Constraints,
    maxSize: TextUnit,
    minSize: TextUnit,
): TextStyle {
    val maxWidth = constraints.maxWidth
    val maxHeight = constraints.maxHeight
    fun fits(size: TextUnit): Boolean {
        val layout = measurer.measure(
            text = text,
            style = style.atSize(size),
            maxLines = 1,
            softWrap = false,
            constraints = Constraints(),
        )
        return (maxWidth == Constraints.Infinity || layout.size.width <= maxWidth) &&
            (maxHeight == Constraints.Infinity || layout.size.height <= maxHeight)
    }

    if (maxSize.value < minSize.value) return style.atSize(maxSize)
    if (fits(maxSize)) return style.atSize(maxSize)
    if (!fits(minSize)) return style.atSize(minSize)
    if (!minSize.isSp || !maxSize.isSp) return style.atSize(minSize)

    val minValue = minSize.value
    var low = 0
    var high = (maxSize.value - minValue).toInt()
    var best = minSize
    while (low <= high) {
        val mid = (low + high) ushr 1
        val candidate = (minValue + mid).sp
        if (fits(candidate)) {
            best = candidate
            low = mid + 1
        } else {
            high = mid - 1
        }
    }
    return style.atSize(best)
}

private fun TextStyle.atSize(size: TextUnit): TextStyle {
    val base = fontSize.takeIf { it.isSpecified && it.value > 0f }
    val lineHeight = if (lineHeight.isSp && base != null && size.isSp) {
        lineHeight * (size.value / base.value)
    } else {
        lineHeight
    }
    return copy(fontSize = size, lineHeight = lineHeight)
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
    val scheme = MaterialTheme.colorScheme
    val style = valueStyle ?: if (large) {
        MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.SemiBold)
    } else {
        MaterialTheme.typography.bodyLarge
    }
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
            color = scheme.onSurfaceVariant,
        )
        if (large) {
            val maxSize = valueStyle?.fontSize?.takeIf { it.isSpecified } ?: 56.sp
            AutoSizeValue(
                text = value,
                style = style,
                color = accent,
                modifier = valueModifier,
                maxSize = maxSize,
                minSize = 24.sp,
            )
        } else {
            Text(
                value,
                valueModifier,
                style = style,
                color = scheme.onSurface,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** Fills the tile's share of a [TileRow]. */
internal fun RowScope.cell(): Modifier = Modifier.weight(1f).fillMaxHeight()
