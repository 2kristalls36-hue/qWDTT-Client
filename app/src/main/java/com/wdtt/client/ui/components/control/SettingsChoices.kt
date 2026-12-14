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
import androidx.compose.runtime.mutableFloatStateOf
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
    if (spoken != null) style.copy(fontSize = style.fontSize * 1.45f, lineHeight = style.lineHeight * 1.1f) else style

internal val GrooveRim = 1.5.dp

internal fun DrawScope.drawGroove(onSurface: Color, dark: Boolean) {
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
        CornerRadius(size.height / 2 - inset), style = Stroke(width),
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
    if (com.wdtt.client.ui.LocalSimpleMode.current) {
        SingleChoiceSegmentedButtonRow(group) {
            choices.forEachIndexed { i, choice ->
                SegmentedButton(
                    selected = choice.value == selected,
                    onClick = { onSelect(choice.value) },
                    shape = SegmentedButtonDefaults.itemShape(i, count),
                    modifier = Modifier.heightIn(min = 48.dp),
                    enabled = enabled,
                    icon = {},
                ) {
                    // Plain Text: FitText re-measures itself, and the row sizes segments from their content,
                    // so the two could keep resizing each other without ever settling. A label of several
                    // words may take two lines; a single word never breaks: it only shrinks, step by step
                    // down to 70 %, until it fits (one way only, so it settles).
                    val words = choice.fullLabel.trim().contains(' ')
                    val base = choice.symbolStyle(style)
                    var scale by remember(choice.fullLabel) { mutableFloatStateOf(1f) }
                    Text(
                        choice.fullLabel, choice.symbolModifier(),
                        style = if (scale < 1f) base.copy(fontSize = base.fontSize * scale) else base,
                        maxLines = if (words) 2 else 1,
                        softWrap = words,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        overflow = if (words) androidx.compose.ui.text.style.TextOverflow.Ellipsis
                            else androidx.compose.ui.text.style.TextOverflow.Clip,
                        onTextLayout = { r ->
                            if (!words && r.didOverflowWidth && scale > SingleWordMinScale) {
                                scale = (scale - 0.05f).coerceAtLeast(SingleWordMinScale)
                            }
                        },
                    )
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
    val position by animateFloatAsState(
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
        val measurer = androidx.compose.ui.text.rememberTextMeasurer()
        // A label keeps LabelInLens clear of the lens edge on both sides.
        val padding = with(density) { 2 * (LensInset + LabelInLens).roundToPx() }
        val available = constraints.maxWidth
        // Equal segments: the lens is the groove divided by the number of choices, so it sits
        // symmetrically around each label's centre.
        val edges = remember(count, available) {
            List(count + 1) { (it.toDouble() * available / count).roundToInt() }
        }
        val widths = edges.zipWithNext { left, right -> right - left }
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

        val pos = (drag ?: position).coerceIn(0f, count - 1f)
        val i = pos.toInt()
        val j = minOf(i + 1, count - 1)
        fun interpolate(values: List<Int>) = with(density) {
            (values[i] + (values[j] - values[i]) * (pos - i)).toDp()
        }
        val slot = interpolate(widths)
        val gap = 4.dp
        // Same clearance from the groove on every side: 2 dp inside its edge, as above and below.
        val inset = LensInset
        val w = (slot - inset * 2).coerceAtLeast(1.dp)
        val start = interpolate(edges) + inset
        // Record the groove and prism-coloured labels together, below the lens.
        Box(Modifier.glassBackdropSource(backdrop, card)) {
            Box(Modifier.matchParentSize()
                .padding(vertical = 2.dp).clip(RoundedCornerShape(50)).drawBehind {
                    drawGroove(onSurface, dark)
                })
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).then(gestures)
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    val width = w.roundToPx().toFloat()
                    val offset = start.roundToPx().toFloat()
                    val left = if (rtl) size.width - offset - width else offset
                    val top = gap.roundToPx().toFloat()
                    val bottom = size.height - top
                    val lens = Path().apply {
                        addRoundRect(RoundRect(left, top, left + width, bottom, CornerRadius((bottom - top) / 2)))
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
                            }.padding(horizontal = LensInset + LabelInLens, vertical = 11.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        val minWidth = measurer.measure(
                            choice.fullLabel, style.copy(fontSize = style.fontSize * 0.85f, fontWeight = weight),
                            softWrap = false,
                        ).size.width
                        FitText(
                            choice.fullLabel, choice.symbolModifier(), rollingCount = choice.count, style = choice.symbolStyle(style), fontWeight = weight,
                            // Only between words: a single word shrinks further rather than break.
                            maxLines = if (minWidth > widths[i] - padding && ' ' in choice.fullLabel.trim()) 2 else 1,
                            minScale = if (' ' in choice.fullLabel.trim()) 0.85f else 0.7f,
                            color = if (active) MaterialTheme.colorScheme.onSurface
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        BoxWithConstraints(Modifier.matchParentSize()) {
            SliderLens(
                backdrop, maxHeight - gap * 2, lift, 1f, card,
                Modifier.offset(start, gap).size(w, maxHeight - gap * 2),
                growOnPress = false,
            )
        }
    }
}

internal fun choiceClicks(from: Float, to: Float, count: Int): Int =
    (0 until count).count { passes(from, to, it.toFloat()) }

/** Clearance between the groove edge and the lens, the same on every side. */
private val LensInset = 2.dp

/** Clearance between a label and the lens edge. */
private val LabelInLens = 6.dp

internal val ArdttChoice<*>.fullLabel: String
    get() = if ((count ?: 0) > 0) "$label $count" else label

/** A single word in a Material segment shrinks to this share of its size rather than break. */
private const val SingleWordMinScale = 0.7f
