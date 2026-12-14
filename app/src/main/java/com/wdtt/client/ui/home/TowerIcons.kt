package com.wdtt.client.ui.home

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.abs

internal enum class TowerStyle { A, B, C, D, E, F }

internal fun DrawScope.drawTower(style: TowerStyle, tone: Color, phase: Float) {
    val u = size.minDimension / 24f
    fun point(x: Float, y: Float) = Offset(x * u, y * u)
    fun line(x: Float, y: Float, endX: Float, endY: Float, width: Float = 2f) {
        drawLine(tone, point(x, y), point(endX, endY), width * u, StrokeCap.Round)
    }

    val y = when (style) {
        TowerStyle.B -> 13f
        TowerStyle.E, TowerStyle.F -> 10f
        else -> 8f
    }
    val hub = point(12f, y)
    fun wave(radius: Float, peak: Float, start: Float, sweep: Float) {
        val pulse = (1f - abs(phase - peak) / 0.33f).coerceAtLeast(0f)
        val width = 2f + 1.5f * pulse * pulse * (3f - 2f * pulse)
        val r = radius * u
        drawArc(
            tone, start, sweep, false, hub - Offset(r, r), Size(2 * r, 2 * r),
            style = Stroke(width * u, cap = StrokeCap.Round),
        )
    }
    fun sides(sweep: Float) {
        for (start in listOf(-sweep / 2, 180f - sweep / 2)) {
            wave(5f, 0.33f, start, sweep)
            wave(9f, 0.67f, start, sweep)
        }
    }

    when (style) {
        TowerStyle.A -> {
            sides(78f)
            line(12f, y, 6f, 22f)
            line(12f, y, 18f, 22f)
            line(9f, 15f, 17f, 21f, 1.7f)
            line(15f, 15f, 7f, 21f, 1.7f)
        }
        TowerStyle.B -> {
            line(12f, y, 12f, 22f, 1.7f)
            wave(4.5f, 0.25f, 220f, 100f)
            wave(8f, 0.5f, 220f, 100f)
            wave(11.5f, 0.75f, 220f, 100f)
        }
        TowerStyle.C -> {
            wave(4f, 0.33f, 0f, 360f)
            wave(7f, 0.67f, 0f, 360f)
            line(12f, 15f, 6f, 22f)
            line(12f, 15f, 18f, 22f)
            line(6f, 22f, 18f, 22f)
        }
        TowerStyle.D -> {
            sides(94f)
            line(12f, y, 7f, 22f)
            line(12f, y, 17f, 22f)
            line(9f, 17f, 15f, 17f)
        }
        TowerStyle.E -> {
            sides(120f)
            line(12f, y, 12f, 21f)
            line(6f, 21f, 18f, 21f)
        }
        TowerStyle.F -> {
            sides(60f)
            line(12f, y, 12f, 20f)
        }
    }
    drawCircle(tone, (if (style == TowerStyle.C) 1.4f else 2f) * u, hub)
}
