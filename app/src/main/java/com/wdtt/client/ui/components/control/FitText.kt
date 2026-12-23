package com.wdtt.client.ui.components.control

import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.isSpecified

/**
 * Labels that keep one size: in a row of chips, when one label has to shrink to fit, the
 * others shrink with it, so the row does not show the same kind of label in two sizes.
 */
class FitGroup(val showWhileFitting: Boolean = false) {
    internal val needs = mutableStateMapOf<Any, Float>()
    internal val settled = mutableStateMapOf<Any, Boolean>()
    internal val scale: Float get() = needs.values.minOrNull() ?: 1f
    internal val allSettled: Boolean get() = settled.values.all { it }
}

internal val LocalFitGroup = compositionLocalOf<FitGroup?> { null }

/** The [FitText] labels inside [content] keep one size. */
@Composable
fun FitTogether(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalFitGroup provides remember { FitGroup() }, content = content)
}

/**
 * Text for controls of fixed width: with a large system font a label that does not fit
 * is scaled down a little (to [minScale] at most) instead of being cut or broken mid-word.
 * Inside [FitTogether] the labels shrink together.
 * A single word never takes a second line, whatever [maxLines] says. [oneLineScale] — a label
 * of several words shrinks down to this first to stay on one line, and wraps only below it.
 */
@Composable
fun FitText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    maxLines: Int = 1,
    color: Color = Color.Unspecified,
    fontWeight: FontWeight? = null,
    textAlign: TextAlign = TextAlign.Center,
    minScale: Float = 0.85f,
    rollingCount: Int? = null,
    oneLineScale: Float = 1f,
    /** Draws the laid out label itself, for a colour that changes from frame to frame without composing it. */
    paint: (androidx.compose.ui.graphics.drawscope.DrawScope.(TextLayoutResult) -> Unit)? = null,
) {
    val lines = if (text.any { it.isWhitespace() }) maxLines else 1
    val base: TextUnit = style.fontSize.takeIf { it.isSpecified } ?: LocalTextStyle.current.fontSize
    // How far this label itself has to shrink; in a group the smallest of them is shown.
    var scale by remember(text, base) { mutableFloatStateOf(1f) }
    var ready by remember(text, base) { mutableStateOf(false) }
    var laidOut by remember { mutableStateOf<TextLayoutResult?>(null) }
    val group = LocalFitGroup.current
    val key = remember { Any() }
    if (group != null) {
        SideEffect {
            group.needs[key] = scale
            group.settled[key] = ready
        }
        DisposableEffect(group) {
            onDispose {
                group.needs.remove(key)
                group.settled.remove(key)
            }
        }
    }
    val shown = if (group != null) minOf(scale, group.scale) else scale
    val roll = if (rollingCount != null) valueRoll(text, rollingCount) else null
    Text(
        text,
        modifier = modifier.drawWithContent {
            if (group?.showWhileFitting == true || (group?.allSettled ?: ready)) {
                if (paint == null) drawContent() else laidOut?.let { paint(it) }
            }
        }.then(roll?.modifier ?: Modifier),
        style = style.copy(fontSize = base * shown),
        color = color,
        fontWeight = fontWeight,
        maxLines = lines,
        overflow = TextOverflow.Ellipsis,
        textAlign = textAlign,
        onTextLayout = { layout ->
            roll?.layout?.invoke(layout)
            if (paint != null) laidOut = layout
            val room = layout.layoutInput.constraints.maxWidth.toFloat()
            val natural = layout.multiParagraph.intrinsics.maxIntrinsicWidth
            val oneLine = shown * room / natural.coerceAtLeast(1f) * 0.98f
            if (layout.lineCount > 1 && shown == 1f && oneLine < 1f && oneLine >= oneLineScale) {
                scale = oneLine
                ready = false
            } else if (doesNotFit(layout, text) && shown > minScale) {
                // One line: straight to the size that fits (text width goes with the font
                // size), so the label is hidden for a frame, not for one frame per 5% step.
                // Two lines (a word broken): 5% at a time, as the fit is not linear there.
                scale = fitStep(
                    shown, minScale, lines, room = room, natural = natural,
                )
                ready = false
            } else {
                ready = true
            }
        },
    )
}

/**
 * The next scale for a label at [shown] that does not fit: on one line straight to where
 * its [natural] width (at [shown]) meets the [room]; on more lines 5% down.
 */
internal fun fitStep(shown: Float, minScale: Float, maxLines: Int, room: Float, natural: Float): Float {
    val next = if (maxLines == 1 && natural > 0f && room > 0f && room < Float.MAX_VALUE / 2) shown * room / natural * 0.98f
        else shown - 0.05f
    return next.coerceIn(minScale, (shown - 0.01f).coerceAtLeast(minScale))
}

private fun doesNotFit(layout: TextLayoutResult, text: String): Boolean {
    if (layout.hasVisualOverflow) return true
    // A word broken across lines also counts as not fitting.
    for (line in 0 until layout.lineCount - 1) {
        val end = layout.getLineEnd(line)
        if (end in 1 until text.length && !text[end - 1].isWhitespace() && !text[end].isWhitespace() && text[end - 1] != '-') return true
    }
    return false
}
