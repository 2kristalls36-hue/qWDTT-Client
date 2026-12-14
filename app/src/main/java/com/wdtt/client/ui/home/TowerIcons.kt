package com.wdtt.client.ui.home

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.abs

/** Wave thickness at rest, in 1/24 of the icon (thinner than the mast; the owner's choice). */
private const val WAVE_WIDTH = 1.25f

/**
 * The cell tower of the whitelists badge (variant A3): a lattice mast with X bracing and two
 * thin waves on each side. During a check ([phase] 0..1) the near waves thicken first, then
 * the far ones; 0 — at rest.
 */
internal fun DrawScope.drawTower(tone: Color, phase: Float = 0f) {
    val u = size.minDimension / 24f
    fun point(x: Float, y: Float) = Offset(x * u, y * u)
    fun line(x: Float, y: Float, endX: Float, endY: Float, width: Float = 2f) {
        drawLine(tone, point(x, y), point(endX, endY), width * u, StrokeCap.Round)
    }
    val hub = point(12f, 8f)
    fun wave(radius: Float, peak: Float, start: Float) {
        val pulse = (1f - abs(phase - peak) / 0.33f).coerceAtLeast(0f)
        val width = WAVE_WIDTH * (1f + 0.75f * pulse * pulse * (3f - 2f * pulse))
        val r = radius * u
        drawArc(
            tone, start, 78f, false, hub - Offset(r, r), Size(2 * r, 2 * r),
            style = Stroke(width * u, cap = StrokeCap.Round),
        )
    }
    for (start in listOf(-39f, 141f)) {
        wave(5f, 0.33f, start)
        wave(9f, 0.67f, start)
    }
    line(12f, 8f, 6f, 22f)
    line(12f, 8f, 18f, 22f)
    line(9f, 15f, 17f, 21f, 1.7f)
    line(15f, 15f, 7f, 21f, 1.7f)
    drawCircle(tone, 2f * u, hub)
}
