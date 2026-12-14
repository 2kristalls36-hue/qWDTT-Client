package com.wdtt.client.ui.home

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.ui.graphics.lerp

/** Wave thickness at rest, in 1/24 of the icon (thinner than the mast; the owner's choice). */
private const val WAVE_WIDTH = 1.25f

private fun Float.segment(from: Float, to: Float) = ((this - from) / (to - from)).coerceIn(0f, 1f)

internal fun waveSweep(phase: Float, far: Boolean): Float {
    val delay = if (far) 0.2f else 0f
    return 78f * FastOutSlowInEasing.transform(phase.segment(delay, delay + 0.45f))
}

internal fun waveOpacity(phase: Float) = 1f - FastOutSlowInEasing.transform(phase.segment(0.68f, 1f))

internal data class TowerColors(val tip: Color, val mast: Color, val outer: Color)

internal fun towerColors(old: Color, new: Color, progress: Float): TowerColors =
    towerColors(TowerColors(old, old, old), new, progress)

/**
 * From the colours on screen ([old], possibly mid-way through a previous change) to [new]:
 * the tip first, then the mast and near waves, then the far waves and the circle.
 */
internal fun towerColors(old: TowerColors, new: Color, progress: Float): TowerColors {
    if (progress >= 1f) return TowerColors(new, new, new)
    fun part(from: Color, start: Float, end: Float) =
        lerp(from, new, EaseOutCubic.transform(progress.segment(start, end)))
    return TowerColors(part(old.tip, 0f, 0.4f), part(old.mast, 0.2f, 0.75f), part(old.outer, 0.5f, 1f))
}

internal fun DrawScope.drawTower(tone: Color) = drawTower(TowerColors(tone, tone, tone), null)

internal fun DrawScope.drawTower(colors: TowerColors, phase: Float?) {
    val u = size.minDimension / 24f
    fun point(x: Float, y: Float) = Offset(x * u, y * u)
    fun line(x: Float, y: Float, endX: Float, endY: Float, width: Float = 2f) {
        drawLine(colors.mast, point(x, y), point(endX, endY), width * u, StrokeCap.Round)
    }
    val hub = point(12f, 8f)
    fun wave(radius: Float, far: Boolean, start: Float) {
        val tone = if (far) colors.outer else colors.mast
        val r = radius * u
        val stroke = Stroke(WAVE_WIDTH * u, cap = StrokeCap.Round)
        fun arc(sweep: Float, alpha: Float) {
            drawArc(
                tone, start + (78f - sweep) / 2f, sweep, false,
                hub - Offset(r, r), Size(2 * r, 2 * r), alpha = alpha, style = stroke,
            )
        }
        arc(78f, if (phase == null) 1f else 0.35f)
        if (phase != null) {
            val sweep = waveSweep(phase, far)
            if (sweep > 0f) arc(sweep, waveOpacity(phase))
        }
    }
    for (start in listOf(-39f, 141f)) {
        wave(5f, false, start)
        wave(9f, true, start)
    }
    line(12f, 8f, 6f, 22f)
    line(12f, 8f, 18f, 22f)
    line(9f, 15f, 17f, 21f, 1.7f)
    line(15f, 15f, 7f, 21f, 1.7f)
    drawCircle(colors.tip, 2f * u, hub)
}
