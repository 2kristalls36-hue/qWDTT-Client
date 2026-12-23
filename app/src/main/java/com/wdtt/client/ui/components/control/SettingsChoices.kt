package com.wdtt.client.ui.components.control

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.wdtt.client.ui.components.control.ArdttChoice
import com.wdtt.client.ui.components.control.FitText
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import com.wdtt.client.ui.components.control.liteSwitchOnColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.LayoutDirection
import com.wdtt.client.ui.components.surface.GlassBackdrop
import com.wdtt.client.ui.components.surface.glassBackdropSource
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectableGroup
import com.wdtt.client.ui.home.SliderLens
import com.wdtt.client.ui.home.passes
import com.wdtt.client.ui.home.feelStop

private fun ArdttChoice<*>.symbolModifier(): Modifier =
    spoken?.let { text -> Modifier.clearAndSetSemantics { contentDescription = text } } ?: Modifier

private fun ArdttChoice<*>.symbolStyle(style: androidx.compose.ui.text.TextStyle) =
    if (spoken != null) style.copy(fontSize = style.fontSize * SymbolScale, lineHeight = style.lineHeight * 1.1f) else style

/** A choice shown as a symbol is drawn larger than words. */
private const val SymbolScale = 1.45f

internal val GrooveRim = 1.5.dp

internal fun DrawScope.drawGroove(onSurface: Color, dark: Boolean, corner: androidx.compose.ui.unit.Dp = androidx.compose.ui.unit.Dp.Infinity) {
    val shade = Color.Black.copy(alpha = if (dark) 0.42f else 0.24f)
    drawRect(Brush.verticalGradient(
        listOf(shade, Color.Transparent), endY = 4.dp.toPx(),
    ))

    val light = Color.White.copy(alpha = if (dark) 0.22f else 0.72f)
    val edge = onSurface.copy(alpha = if (dark) 0.16f else 0.14f)
    val width = GrooveRim.toPx()
    val inset = width / 2
    drawRoundRect(
        Brush.verticalGradient(listOf(edge, edge, light)),
        Offset(inset, inset), Size(size.width - width, size.height - width),
        CornerRadius(minOf(size.height / 2, corner.toPx()) - inset), style = Stroke(width),
    )
}

@Composable
internal fun <T> SettingsChoices(
    choices: List<ArdttChoice<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    enabled: Boolean = true,
) {
    if (choices.isEmpty()) return
    val count = choices.size
    val group = Modifier.fillMaxWidth().selectableGroup().alpha(if (enabled) 1f else 0.38f)
    val style = MaterialTheme.typography.labelLarge
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    if (com.wdtt.client.ui.LocalSimpleMode.current) {
        BoxWithConstraints(group) {
            val density = androidx.compose.ui.platform.LocalDensity.current
            val room = with(density) { constraints.maxWidth / count - (SegmentLabelInset * 2).roundToPx() }
            val fit = rememberLabelFit(measurer, choices, style, room)
            // Every segment as high as the highest label needs, so their edges stay in line.
            val height = with(density) { (style.lineHeight * fit.lines).toDp() + 20.dp }.coerceAtLeast(48.dp)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().height(IntrinsicSize.Max)) {
                choices.forEachIndexed { i, choice ->
                    SegmentedButton(
                        selected = choice.value == selected,
                        onClick = { onSelect(choice.value) },
                        shape = SegmentedButtonDefaults.itemShape(i, count),
                        modifier = Modifier.heightIn(min = height).fillMaxHeight(),
                        enabled = enabled,
                        icon = {},
                    ) {
                        // Plain Text at the size worked out above: the row sizes segments from their
                        // content, so a label that re-measured itself could keep resizing them.
                        Text(
                            choice.fullLabel, choice.symbolModifier(),
                            style = choice.symbolStyle(style.copy(fontSize = style.fontSize * fit.scale)),
                            maxLines = fit.lines,
                            softWrap = fit.lines > 1,
                            textAlign = TextAlign.Center,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        return
    }

    val index = choices.indexOfFirst { it.value == selected }.coerceAtLeast(0)
    val current by rememberUpdatedState(index)
    val select by rememberUpdatedState(onSelect)
    val haptics = com.wdtt.client.ui.motion.LocalAppHaptics.current
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    var drag by remember(enabled, choices) { mutableStateOf<Float?>(null) }
    // Read only while laying out and drawing: the row does not recompose while the lens moves.
    val position = animateFloatAsState(
        drag ?: index.toFloat(),
        if (drag != null) androidx.compose.animation.core.snap() else spring(dampingRatio = 1f),
        label = "choice",
    )
    val lift by animateFloatAsState(
        if (pressed || drag != null) 1f else 0f,
        spring(dampingRatio = 0.62f, stiffness = 420f), label = "choiceLift",
    )
    val layer = rememberGraphicsLayer()
    val backdrop = remember(layer) { GlassBackdrop(layer) }
    val card = com.wdtt.client.ui.theme.liteCardColor()
    val dark = com.wdtt.client.ui.theme.isDarkSurface()
    val onSurface = MaterialTheme.colorScheme.onSurface
    val accent = liteSwitchOnColor()
    val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == LayoutDirection.Rtl
    BoxWithConstraints(group) {
        val density = androidx.compose.ui.platform.LocalDensity.current
        // A label keeps LabelInLens clear of the lens edge on both sides.
        val padding = with(density) { ((LensInset + LabelInLens) * 2).roundToPx() }
        val available = constraints.maxWidth
        // Equal segments: the lens is the groove divided by the number of choices, so it sits
        // symmetrically around each label's centre.
        val edges = remember(count, available) {
            List(count + 1) { (it.toDouble() * available / count).roundToInt() }
        }
        val widths = edges.zipWithNext { left, right -> right - left }
        val fit = rememberLabelFit(measurer, choices, style, widths.min() - padding)
        val gestures = if (!enabled) Modifier else Modifier.pointerInput(choices, rtl, haptics, edges) {
            fun move(x: Float) {
                val logicalX = if (rtl) size.width - x else x
                val i = edges.indexOfLast { it <= logicalX }.coerceIn(0, count - 1)
                // Each boundary is halfway between consecutive animation indices.
                val next = (i + (logicalX - edges[i]) / widths[i].coerceAtLeast(1) - 0.5f)
                    .coerceIn(0f, count - 1f)
                val previous = drag ?: current.toFloat()
                repeat(choiceClicks(previous, next, count)) { feelStop(haptics, 1) }
                drag = next
            }
            try {
                detectHorizontalDragGestures(
                    onDragStart = { move(it.x) },
                    onDragCancel = { drag = null },
                    onDragEnd = {
                        val target = drag?.roundToInt()
                        drag = null
                        if (target != null) select(choices[target].value)
                    },
                ) { change, _ -> move(change.position.x) }
            } finally {
                drag = null
            }
        }

        val gap = 4.dp
        // Same clearance from the groove on every side: 2 dp inside its edge, as above and below.
        val inset = with(density) { LensInset.roundToPx() }
        val lensWidth = (widths.min() - inset * 2).coerceAtLeast(1)
        fun lensStart(): Int {
            val pos = (drag ?: position.value).coerceIn(0f, count - 1f)
            val i = pos.toInt()
            val j = minOf(i + 1, count - 1)
            return (edges[i] + (edges[j] - edges[i]) * (pos - i)).roundToInt() + inset
        }
        // Record the groove and prism-coloured labels together, below the lens.
        Box(Modifier.glassBackdropSource(backdrop, card)) {
            Box(Modifier.matchParentSize()
                .padding(vertical = LensInset).clip(RoundedCornerShape(GrooveCorner)).drawBehind {
                    drawGroove(onSurface, dark, GrooveCorner)
                })
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).then(gestures)
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    val left = (if (rtl) available - lensStart() - lensWidth else lensStart()).toFloat()
                    val top = gap.roundToPx().toFloat()
                    val bottom = size.height - top
                    val lens = Path().apply {
                        addRoundRect(RoundRect(left, top, left + lensWidth, bottom, CornerRadius(minOf((bottom - top) / 2, LensCorner.toPx()))))
                    }
                    clipPath(lens) { drawRect(accent, blendMode = BlendMode.SrcAtop) }
                }) {
                choices.forEachIndexed { i, choice ->
                    val active = choice.value == selected
                    val weight = if (active) FontWeight.SemiBold else FontWeight.Normal
                    Box(
                        Modifier.width(with(density) { widths[i].toDp() }).heightIn(min = 52.dp).fillMaxHeight()
                            .selectable(active, interactions, null, enabled, Role.RadioButton) {
                                if (!active) feelStop(haptics, 1)
                                onSelect(choice.value)
                            }.padding(horizontal = LensInset + LabelInLens, vertical = if (fit.lines > 1) 15.dp else 11.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        FitText(
                            choice.fullLabel, choice.symbolModifier(), rollingCount = choice.count,
                            style = choice.symbolStyle(style.copy(fontSize = style.fontSize * fit.scale)), fontWeight = weight,
                            maxLines = fit.lines,
                            color = if (active) MaterialTheme.colorScheme.onSurface
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        BoxWithConstraints(Modifier.matchParentSize()) {
            SliderLens(
                backdrop, maxHeight - gap * 2, lift, 1f, { card },
                Modifier.offset { androidx.compose.ui.unit.IntOffset(lensStart(), gap.roundToPx()) }
                    .size(with(density) { lensWidth.toDp() }, maxHeight - gap * 2),
                growOnPress = false,
                corner = LensCorner,
                sideBend = LabelSideBend,
            )
        }
    }
}

internal fun choiceClicks(from: Float, to: Float, count: Int): Int =
    (0 until count).count { passes(from, to, it.toFloat()) }

/** Clearance between the groove edge and the lens, the same on every side. */
private val LensInset = 2.dp

/** Clearance between a label and the lens edge. */
private val LabelInLens = 7.dp

/**
 * Corners of the groove and of the lens in it: a capsule at the height of one line. A row that
 * grew to two lines keeps them, so its rounded ends do not cut into the labels.
 */
private val GrooveCorner = 24.dp
private val LensCorner = GrooveCorner - LensInset

/**
 * Share of the rim bend at the sides of the lens. A label runs up to [LabelInLens] from them:
 * at the full bend its last letters fold into mirror pieces along the rim.
 */
private const val LabelSideBend = 0.12f

/** Clearance between a label and the edge of a Material segment. */
private val SegmentLabelInset = 12.dp

/** The count stays on the line of the last word. */
internal val ArdttChoice<*>.fullLabel: String
    get() = if ((count ?: 0) > 0) "$label\u00A0$count" else label

/** One size and one number of lines for every label of a row. */
internal data class LabelFit(val scale: Float, val lines: Int)

/** Labels shrink to this share of their size before the ones of several words take two lines. */
private const val OneLineMinScale = 0.8f

/** The least share of its size a label shrinks to, so a single word does not break. */
private const val WordMinScale = 0.55f

@Composable
private fun rememberLabelFit(
    measurer: androidx.compose.ui.text.TextMeasurer, choices: List<ArdttChoice<*>>, style: androidx.compose.ui.text.TextStyle, room: Int,
): LabelFit {
    val labels = choices.map { it.fullLabel to (it.spoken != null) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    return remember(measurer, labels, style, room, density) { fitLabels(measurer, labels, style, room) }
}

/**
 * Labels of one row always share a size: a row where one word is smaller than its neighbours
 * looks like a mistake. On one line down to [OneLineMinScale]; when that is not enough, labels
 * of several words take two lines, and a word that still does not fit shrinks down to
 * [WordMinScale]. Measured in the weight of the selected label, the wider one, so choosing
 * another one changes nothing.
 */
private fun fitLabels(
    measurer: androidx.compose.ui.text.TextMeasurer, labels: List<Pair<String, Boolean>>, style: androidx.compose.ui.text.TextStyle, room: Int,
): LabelFit {
    if (room <= 0) return LabelFit(1f, 1)
    val bold = style.copy(fontWeight = FontWeight.SemiBold)
    fun width(text: String, symbol: Boolean) =
        measurer.measure(text, if (symbol) bold.copy(fontSize = bold.fontSize * SymbolScale) else bold, softWrap = false, maxLines = 1).size.width
    val whole = labels.maxOf { (text, symbol) -> width(text, symbol) }
    // A little less than the exact fit: glyph widths are rounded at each size.
    val oneLine = if (whole <= room) 1f else room * 0.985f / whole
    if (oneLine >= OneLineMinScale) return LabelFit(oneLine, 1)
    if (labels.none { ' ' in it.first }) return LabelFit(oneLine.coerceAtLeast(WordMinScale), 1)
    val word = labels.maxOf { (text, symbol) -> text.split(' ').maxOf { width(it, symbol) } }
    var scale = (if (word <= room) 1f else room * 0.985f / word).coerceAtLeast(WordMinScale)
    while (scale > WordMinScale && labels.any { (text, _) ->
            measurer.measure(text, bold.copy(fontSize = bold.fontSize * scale), constraints = androidx.compose.ui.unit.Constraints(maxWidth = room)).lineCount > 2
        }) scale = (scale - 0.05f).coerceAtLeast(WordMinScale)
    return LabelFit(scale, 2)
}
