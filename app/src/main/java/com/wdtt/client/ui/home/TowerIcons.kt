package com.wdtt.client.ui.home

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.abs

internal enum class TowerStyle { A, A2, A3, D, G, H, I, J }

internal fun DrawScope.drawTower(style: TowerStyle, tone: Color, phase: Float) {
    val u = size.minDimension / 24f
    fun point(x: Float, y: Float) = Offset(x * u, y * u)
    fun line(x: Float, y: Float, endX: Float, endY: Float, width: Float = 2f) {
        drawLine(tone, point(x, y), point(endX, endY), width * u, StrokeCap.Round)
    }

    val y = 8f
    val baseWidth = when (style) {
        TowerStyle.A, TowerStyle.D -> 2f
        TowerStyle.A3 -> 1.25f
        else -> 1.5f
    }
    val hub = point(12f, y)
    fun wave(radius: Float, peak: Float, start: Float, sweep: Float) {
        val pulse = (1f - abs(phase - peak) / 0.33f).coerceAtLeast(0f)
        val width = baseWidth + baseWidth * 0.75f * pulse * pulse * (3f - 2f * pulse)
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
        TowerStyle.A, TowerStyle.A2, TowerStyle.A3 -> {
            sides(78f)
            line(12f, y, 6f, 22f)
            line(12f, y, 18f, 22f)
            line(9f, 15f, 17f, 21f, 1.7f)
            line(15f, 15f, 7f, 21f, 1.7f)
        }
        TowerStyle.D -> {
            sides(94f)
            line(12f, y, 7f, 22f)
            line(12f, y, 17f, 22f)
            line(9f, 17f, 15f, 17f)
        }
        TowerStyle.G -> {
            sides(82f)
            line(12f, y, 6f, 21f, 1.75f)
            line(12f, y, 18f, 21f, 1.75f)
            line(6f, 21f, 18f, 21f, 1.75f)
            line(9f, 15f, 15f, 15f, 1.5f)
        }
        TowerStyle.H -> {
            sides(88f)
            line(12f, y, 12f, 12f)
            line(12f, 12f, 8f, 22f, 1.75f)
            line(12f, 12f, 16f, 22f, 1.75f)
            line(9f, 18f, 15f, 18f, 1.5f)
        }
        TowerStyle.I -> {
            sides(76f)
            line(12f, y, 12f, 16f)
            line(9f, 16f, 15f, 16f)
            line(9f, 16f, 6f, 21f)
            line(15f, 16f, 18f, 21f)
            line(6f, 21f, 18f, 21f)
        }
        TowerStyle.J -> {
            sides(84f)
            line(12f, y, 7f, 22f, 1.75f)
            line(12f, y, 17f, 22f, 1.75f)
            line(9.5f, 15f, 16.5f, 20.5f, 1.5f)
            line(16.5f, 20.5f, 7.5f, 20.5f, 1.5f)
        }
    }
    drawCircle(tone, 2f * u, hub)
}
