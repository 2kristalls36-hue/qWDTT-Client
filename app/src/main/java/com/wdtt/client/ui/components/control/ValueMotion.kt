package com.wdtt.client.ui.components.control

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText

@Composable
internal fun instantValues(): Boolean {
    return !android.animation.ValueAnimator.areAnimatorsEnabled() || com.wdtt.client.ui.motion.powerSaveOn()
}

internal fun changedDigits(old: String, new: String): List<Pair<Int, Int>> {
    val before = old.indices.filter { old[it].isDigit() }.reversed()
    val after = new.indices.filter { new[it].isDigit() }.reversed()
    return before.zip(after).filter { (a, b) -> old[a] != new[b] }
}

// Keep a single Text for intrinsic measurement, wrapping and accessibility.
internal class ValueRoll(val modifier: Modifier, val layout: (TextLayoutResult) -> Unit)

private class Frames {
    var current: TextLayoutResult? = null
    var previous: TextLayoutResult? = null
}

@Composable
internal fun valueRoll(text: String, count: Int? = null): ValueRoll {
    if (instantValues()) return ValueRoll(Modifier) {}
    val frames = remember { Frames() }
    val old = remember(text) { frames.current?.layoutInput?.text?.text ?: text }
    val digits = remember(text) { changedDigits(old, text) }
    val previousCount = if (count != null) old.substringAfterLast(' ').toIntOrNull() ?: 0 else null
    val sign = if (count != null && count < (previousCount ?: 0)) -1 else 1
    val progress = remember(text) { Animatable(if (old == text) 1f else 0f) }
    LaunchedEffect(progress) { if (progress.value < 1f) progress.animateTo(1f, tween(250)) }
    return ValueRoll(Modifier.drawWithContent {
        val p = progress.value
        val now = frames.current
        val prior = frames.previous
        if (p >= 1f || prior == null || now == null || now.hasVisualOverflow) {
            drawContent()
            return@drawWithContent
        }
        if (count != null && count <= 0 && previousCount != null && previousCount > 0) {
            drawContent()
            val start = old.lastIndexOf(' ') + 1
            val box = prior.getBoundingBox(start)
            val shift = (prior.size.width - now.size.width) / 2f
            translate(-shift, 0f) {
                clipRect(box.left, box.top, prior.size.width.toFloat(), box.bottom) {
                    drawText(prior, alpha = 1f - p)
                }
            }
            return@drawWithContent
        }
        val moving = digits.associate { (a, b) -> b to a }
        val added = (text.count(Char::isDigit) - old.count(Char::isDigit)).coerceAtLeast(0)
        val indices = moving.keys + text.indices.filter { text[it].isDigit() }.take(added)
        val mask = Path()
        for (i in indices) mask.addRect(now.getBoundingBox(i))
        val glow = now.layoutInput.style.shadow?.takeIf { it != Shadow.None }
        if (glow != null) {
            // A large figure with light round it: the light stays whole under the rolling digits
            // (cut to their boxes, it showed as a plate), and the digits fade at the edges.
            glow(prior, now, glow, p)
            clipPath(mask, ClipOp.Difference) { drawText(now, shadow = Shadow.None) }
            for (i in indices) {
                val box = now.getBoundingBox(i)
                val from = moving[i]?.let { prior.getBoundingBox(it) }
                clipRect(box.left, box.top, box.right, box.bottom) {
                    if (from != null) rolling(prior, from, box, -sign * p * box.height, 1f - p)
                    rolling(now, box, box, if (from == null) 0f else sign * (1f - p) * box.height, p)
                }
            }
            return@drawWithContent
        }
        clipPath(mask, ClipOp.Difference) { this@drawWithContent.drawContent() }
        for (i in indices) {
            val box = now.getBoundingBox(i)
            val from = moving[i]?.let { prior.getBoundingBox(it) }
            clipRect(box.left, box.top, box.right, box.bottom) {
                if (from != null) translate(box.left - from.left, box.top - from.top - sign * p * box.height) {
                    drawText(prior, alpha = 1f - p)
                }
                translate(0f, if (from == null) 0f else sign * (1f - p) * box.height) {
                    drawText(now, alpha = p)
                }
            }
        }
    }) { result ->
        if (frames.current?.layoutInput?.text != result.layoutInput.text) frames.previous = frames.current
        frames.current = result
    }
}

/** The light round the old value goes over into the light round the new one, as strong all the way. */
private fun DrawScope.glow(prior: TextLayoutResult, now: TextLayoutResult, shadow: Shadow, p: Float) {
    val full = shadow.color.alpha
    val old = full * (1f - p)
    val new = 1f - (1f - full) / (1f - old)
    // The shadow alone: the letters themselves all but clear (not quite, or nothing is drawn).
    fun light(text: TextLayoutResult, alpha: Float) = drawText(
        text, color = shadow.color.copy(alpha = 1f / 255f), shadow = shadow.copy(color = shadow.color.copy(alpha = alpha)),
    )
    if (old > 0f) light(prior, old)
    if (new > 0f) light(now, new)
}

/** The digit of [text] at [from], shown in [box] and moved by [shift]; soft at the upper and lower edges of the box. */
private fun DrawScope.rolling(text: TextLayoutResult, from: Rect, box: Rect, shift: Float, alpha: Float) {
    val dy = box.top - from.top + shift
    val color = text.layoutInput.style.color
    val clear = color.copy(alpha = 0f)
    val edges = Brush.verticalGradient(
        0f to clear, ROLL_EDGE to color, 1f - ROLL_EDGE to color, 1f to clear,
        startY = box.top - dy, endY = box.bottom - dy,
    )
    translate(box.left - from.left, dy) { drawText(text, brush = edges, alpha = alpha, shadow = Shadow.None) }
}

/** Above and below a digit at rest there is more room than this share of its line. */
private const val ROLL_EDGE = 0.14f

@Composable
internal fun DrawnCheck(tint: Color, modifier: Modifier) {
    val instant = instantValues()
    val progress = remember { Animatable(if (instant) 1f else 0f) }
    LaunchedEffect(instant) {
        if (instant) progress.snapTo(1f)
        else progress.animateTo(1f, tween(300, easing = FastOutSlowInEasing))
    }
    Canvas(modifier) {
        val unit = size.minDimension / 24f
        val path = Path().apply {
            moveTo(3.7f * unit, 12.3f * unit)
            lineTo(9f * unit, 17.6f * unit)
            lineTo(20.3f * unit, 6.3f * unit)
        }
        val measure = PathMeasure().apply { setPath(path, false) }
        val shown = Path()
        measure.getSegment(0f, measure.length * progress.value, shown, true)
        drawPath(shown, tint, style = Stroke(2f * unit))
    }
}
