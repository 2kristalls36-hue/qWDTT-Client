package com.wdtt.client.ui.home

import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.semantics.heading
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import com.wdtt.client.ui.components.control.CappedFont
import com.wdtt.client.ui.components.surface.ArdttBottomSheet
import com.wdtt.client.ui.components.surface.ArdttSheetDefaults

/**
 * Fallback share of the screen (55 %) for the home-screen sheets (time, traffic, ping,
 * whitelists) when the position of the stats tiles is unknown. On the home screen the sheet
 * rises up to a little under the stats tiles, keeping «Время», «Трафик» and
 * «Пинг» fully visible above it; [SHEET_FRACTION] applies only while that position is unknown
 * (tests, other screens). A short sheet does not leave a gap at the bottom: the part marked
 * [SheetStretch] takes the rest. When the other content is taller (large font, landscape), no part
 * gets less than it needs, a chart included: the sheet grows (and scrolls) instead of cutting them.
 */
internal const val SHEET_FRACTION = 0.55f

/** Window Y of the bottom edge of the home stats row, px. */
internal object SheetAnchor {
    var bottomPx by mutableStateOf<Float?>(null)
    /**
     * Height of the main window, taken with the tiles: the sheet's own window is not measured
     * on its first frame, and the sheet used to open at the fallback height and then jump.
     */
    var windowPx by mutableStateOf<Int?>(null)
    /** Window Y of the top edge of the «Режим» card, px: the sheets end a little under it. */
    var powerTopPx by mutableStateOf<Float?>(null)
}

/**
 * How far under the stats tiles a sheet ends, so their figures stand clear of its edge and light;
 * [SheetUnderPower] — but no lower than this under the top of the «Режим» card.
 */
internal val SheetUnderTiles = 16.dp
internal val SheetUnderPower = 12.dp

/** The part of a sheet that takes the spare height, never lower than its content. */
internal object SheetStretch

/** Lower than this (at the usual font) a home sheet has a small handle and margin: the height goes to its chart. */
private val CompactSheet = 430.dp

/** Letters of the home sheets grow with the system font up to this: larger, words and figures no longer fit the tiles. */
private const val SheetFontMax = 1.4f

/**
 * On a low sheet they grow less: with larger ones its rows no longer fit under the stats tiles, and
 * the sheet covers them. The sheet at which the letters grow by a tenth for each 34.5 dp of its height.
 */
private val SheetPerFont = 345.dp
private const val LowSheetFontMax = 1.15f

/**
 * Lower than this a sheet of the normal mode is tight: a smaller sign in the title, smaller gaps,
 * the amount of a tile on the line of its name. Otherwise the highest card (the traffic) did not fit
 * under the stats tiles and stood above the others, over their figures.
 */
private val TightSheet = 390.dp
internal val LocalTightSheet = compositionLocalOf { false }

/** The sheet of a tile of the main screen: all of them rise to one height. The child marked [SheetStretch] takes the spare one. */
@Composable
internal fun HomeSheet(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val height = homeSheetHeight()
    val compact = height < CompactSheet * LocalDensity.current.fontScale.coerceIn(1f, SheetFontMax)
    val tight = height < TightSheet && !com.wdtt.client.ui.LocalSimpleMode.current
    val bottom = when {
        tight -> 10.dp
        compact -> ArdttSheetDefaults.CompactBottomPadding
        else -> ArdttSheetDefaults.BottomPadding
    }
    val around = (if (compact) ArdttSheetDefaults.CompactHandle else ArdttSheetDefaults.Handle) + bottom
    ArdttBottomSheet(onDismissRequest = onDismiss, modifier = Modifier.padding(horizontal = 20.dp), compact = compact, bottomPadding = bottom) {
        CompositionLocalProvider(LocalTightSheet provides tight) {
            CappedFont((height / SheetPerFont).coerceIn(LowSheetFontMax, SheetFontMax)) {
                StretchColumn((height - around).coerceAtLeast(0.dp), spacing = if (tight) 6.dp else 10.dp, content = content)
            }
        }
    }
}

/**
 * The one layout of the cards of the main screen (the owner's decision): the title with its icon,
 * under it the rows of tiles, and at the bottom the chart, which takes the spare height. A message
 * instead of the chart comes first ([mainFirst]). A new card is made of this and lays out nothing itself.
 */
@Composable
internal fun HomeCard(
    title: String,
    tone: Color,
    onDismiss: () -> Unit,
    icon: @Composable () -> Unit,
    main: @Composable (Modifier) -> Unit,
    /** Rows ([TileRow]) and whole-width tiles; null — nothing but the main thing. */
    tiles: (@Composable () -> Unit)?,
    mainFirst: Boolean = false,
) = HomeSheet(onDismiss) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
            Modifier.size(if (LocalTightSheet.current) 32.dp else 40.dp).clip(CircleShape).background(tone.copy(alpha = .16f)).border(1.dp, tone.copy(alpha = .45f), CircleShape),
            contentAlignment = Alignment.Center,
        ) { icon() }
        Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    }
    val stretch = Modifier.layoutId(SheetStretch).fillMaxWidth()
    if (mainFirst) main(stretch)
    if (tiles != null) TileGroup(content = tiles)
    if (!mainFirst) main(stretch)
}

/**
 * The sheet height, without the navigation bar, that makes the sheet's top stand [SheetUnderTiles] under the stats tiles
 * (no lower than [SheetUnderPower] under the top of the «Режим» card).
 * When the tiles' position is unknown (or the window is not measured yet), falls back to
 * [SHEET_FRACTION] of the screen. The anchored sheet height is clamped between 0.33 and 0.85
 * of the window so odd layouts stay sane.
 */
@Composable
private fun homeSheetHeight(): Dp {
    val density = LocalDensity.current
    val nav = with(density) { WindowInsets.navigationBars.getBottom(this).toDp() }
    val screen = LocalConfiguration.current.screenHeightDp.dp
    val windowHeightPx = SheetAnchor.windowPx ?: LocalView.current.rootView.height
    val anchorPx = SheetAnchor.bottomPx
    if (anchorPx != null && windowHeightPx > 0) {
        // The row already has bottom padding. Leave room for the chart minimum on short screens.
        val gap = if (screen <= 640.dp) 4.dp else SheetUnderTiles
        val under = anchorPx + with(density) { gap.toPx() }
        // The card stands beside the tiles in landscape: then only the tiles count.
        val powerTop = SheetAnchor.powerTopPx?.takeIf { it > anchorPx }
        val topPx = if (powerTop == null) under else minOf(under, powerTop + with(density) { SheetUnderPower.toPx() })
        val sheetHeightPx = (windowHeightPx - topPx)
            .coerceIn(windowHeightPx * 0.33f, windowHeightPx * 0.85f)
        val sheetHeight = with(density) { sheetHeightPx.toDp() }
        return (sheetHeight - nav).coerceAtLeast(0.dp)
    }
    return (screen * SHEET_FRACTION - nav).coerceAtLeast(0.dp)
}

/**
 * A column at least [minHeight] tall: the child with `Modifier.layoutId(SheetStretch)` gets the
 * height the others leave, growing into spare room, and never less than its minimum. Works inside
 * a vertical scroll.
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
            val height = maxOf(minHeight.roundToPx() - others, m.minIntrinsicHeight(width))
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

/**
 * A row of tiles, all as high as the tallest one: a label on two lines used to leave the tile
 * beside it shorter.
 */
@Composable
internal fun TileRow(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    val rowSizes = remember { mutableStateMapOf<Any, TextUnit>() }
    CompositionLocalProvider(LocalRowValueSize provides rowSizes) {
        com.wdtt.client.ui.components.control.FitTogether {
            Row(modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp), content = content)
        }
    }
}

/**
 * Rows of tiles, 8 dp apart. They fill the height given to the group: an equal share each, but
 * never less than a row needs (a row with a label of two lines used to lose its value); then
 * the others share what is left. [firstShare] — the share of the first row against the others.
 */
@Composable
internal fun TileGroup(modifier: Modifier = Modifier, firstShare: Float = 1f, content: @Composable () -> Unit) {
    val gap = if (LocalTightSheet.current) 6.dp else 8.dp
    val policy = remember(firstShare, gap) { TileGroupPolicy(firstShare, gap) }
    Layout(content, modifier.fillMaxWidth(), policy)
}

private class TileGroupPolicy(private val firstShare: Float, private val between: Dp) : MeasurePolicy {
    private fun share(i: Int) = if (i == 0) firstShare else 1f

    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val width = constraints.maxWidth
        val gap = between.roundToPx()
        val need = measurables.map { it.minIntrinsicHeight(width) }
        val heights = rowShares(need, List(need.size, ::share), constraints.minHeight - gap * (need.size - 1).coerceAtLeast(0))
        val placeables = measurables.mapIndexed { i, m -> m.measure(Constraints.fixed(width, heights[i])) }
        val height = maxOf(heights.sum() + gap * (need.size - 1).coerceAtLeast(0), constraints.minHeight)
        return layout(width, height) {
            var y = 0
            placeables.forEach { it.placeRelative(0, y); y += it.height + gap }
        }
    }

    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int =
        measurables.sumOf { it.minIntrinsicHeight(width) } + between.roundToPx() * (measurables.size - 1).coerceAtLeast(0)

    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int =
        minIntrinsicHeight(measurables, width)
}

/**
 * Splits [total] between rows by [shares]; a row that needs more than its share ([need]) gets
 * what it needs, and the others share the rest. Never less than the needs, even above [total].
 */
internal fun rowShares(need: List<Int>, shares: List<Float>, total: Int): List<Int> {
    if (need.sum() >= total) return need
    val out = need.toMutableList()
    var open = need.indices.toList()
    var left = total
    while (open.isNotEmpty()) {
        val sum = open.sumOf { shares[it].toDouble() }
        val short = open.filter { need[it] > left * shares[it] / sum }
        if (short.isEmpty()) {
            var given = 0
            open.forEachIndexed { i, row ->
                out[row] = if (i == open.lastIndex) left - given else (left * shares[row] / sum).toInt()
                given += out[row]
            }
            break
        }
        short.forEach { left -= need[it] }
        open = open - short.toSet()
    }
    return out
}

/**
 * One figure: the label in the top-left corner, the value in the bottom-right; one element
 * for TalkBack («label, value»).
 */
@Composable
internal fun StatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    sub: String? = null,
    /** A counter: digits of one width, and in the normal mode the changed ones roll. */
    rolling: Boolean = false,
    valueModifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val tight = LocalTightSheet.current
    val valueStyle = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
        .let { if (rolling) it.copy(fontFeatureSettings = "tnum") else it }
    Column(
        modifier
            .heightIn(min = if (tight) 46.dp else 64.dp)
            .semantics(mergeDescendants = true) {
                if (sub != null) contentDescription = "$label, $value, $sub"
            }
            .clip(TileShape)
            .background(scheme.surfaceVariant)
            .padding(horizontal = 12.dp, vertical = if (tight) 5.dp else 10.dp),
    ) {
        val name: @Composable (Modifier) -> Unit = {
            com.wdtt.client.ui.components.control.FitText(
                label,
                it,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 2,
                oneLineScale = 0.85f,
                textAlign = TextAlign.Start,
            )
        }
        val amount: @Composable () -> Unit = {
            leading?.let {
                it()
                Box(Modifier.size(4.dp))
            }
            Text(
                sub.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End,
            )
        }
        if (sub != null && tight) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                name(Modifier.weight(1f).padding(end = 4.dp))
                amount()
            }
        } else name(Modifier.fillMaxWidth())
        Spacer(Modifier.weight(1f))
        // With a sub line the glyph sits beside it, so the value gets the whole width.
        if (sub != null && !tight) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) { amount() }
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
            AutoSizeValue(
                text = value,
                style = valueStyle,
                color = scheme.onSurface,
                modifier = valueModifier,
                maxSize = if (tight) 24.sp else 28.sp,
                minSize = 14.sp,
                rolling = rolling && !com.wdtt.client.ui.LocalSimpleMode.current,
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
    /** The changed digits roll, as in the row of the main screen. */
    rolling: Boolean = false,
) {
    val measurer = rememberTextMeasurer()
    val rowSizes = LocalRowValueSize.current
    val rowKey = remember { Any() }
    DisposableEffect(rowSizes, rowKey) {
        onDispose { rowSizes?.remove(rowKey) }
    }
    // Width at the smallest size (the value may shrink to fit); height at the smallest for the
    // least a tile needs, at the largest for the most: rows sized by the latter leave room for
    // the value to grow, a sheet short of room does not cut it.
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
        Triple(narrow.width, narrow.height, tall.height)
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
            ): Int = intrinsic.first

            override fun IntrinsicMeasureScope.maxIntrinsicWidth(
                measurables: List<IntrinsicMeasurable>,
                height: Int,
            ): Int = intrinsic.first

            override fun IntrinsicMeasureScope.minIntrinsicHeight(
                measurables: List<IntrinsicMeasurable>,
                width: Int,
            ): Int = intrinsic.second

            override fun IntrinsicMeasureScope.maxIntrinsicHeight(
                measurables: List<IntrinsicMeasurable>,
                width: Int,
            ): Int = intrinsic.third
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
                val roll = if (rolling) com.wdtt.client.ui.components.control.valueRoll(text) else null
                Text(
                    text = text,
                    modifier = roll?.modifier ?: Modifier,
                    onTextLayout = roll?.layout,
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

/** The soft light round the main figure of a sheet in the normal mode. */
@Composable
internal fun figureGlow(accent: Color) = androidx.compose.ui.graphics.Shadow(
    accent.copy(alpha = 0.5f), blurRadius = with(LocalDensity.current) { 18.dp.toPx() },
)

/**
 * The main figure of a sheet, large and centred: the session duration, the operator. In the
 * normal mode it stands right on the sheet with a soft glow (the owner's choice, 1.6.0), in the
 * simple one on a plate tinted by [accent], as a message ([large] false) in both. [label] above
 * it, if any. [rolling] — a counter: digits of one width, and in the normal mode the changed
 * ones roll.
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
    rolling: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val bare = large && !com.wdtt.client.ui.LocalSimpleMode.current
    val style = (valueStyle ?: if (large) {
        MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.SemiBold)
    } else {
        MaterialTheme.typography.bodyLarge
    }).let { if (bare) it.copy(shadow = figureGlow(accent)) else it }
        .let { if (bare && rolling) it.copy(fontFeatureSettings = "tnum") else it }
    Column(
        modifier
            .semantics(mergeDescendants = true) {}
            // Not clipped without a plate: the glow used to end in a level line.
            .then(if (bare) Modifier else Modifier.background(accent.copy(alpha = 0.12f), TileShape))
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
                rolling = bare && rolling,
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
