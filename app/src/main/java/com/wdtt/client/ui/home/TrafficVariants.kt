package com.wdtt.client.ui.home

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import kotlin.math.abs
import kotlin.math.sin

internal enum class TrafficStyle { Arrows, Drawn, Chevrons, Particles, Sparkline }

internal fun DrawScope.drawTrafficGlyph(
    style: TrafficStyle, down: Boolean, accent: Color, idle: Color,
    activity: Float, time: Float,
) {
    val unit = minOf(size.width / 14, size.height / 18)
    fun point(x: Float, y: Float) = center + Offset(x, if (down) y else -y) * unit
    fun line(a: Offset, b: Offset, color: Color, width: Float = 1.4f) =
        drawLine(color, a, b, width * unit, StrokeCap.Round)

    val color = lerp(idle, accent, activity)
    // Whole passes keep the loop seamless.
    val phase = time * (1 + activity.toInt()) % 1f
    when (style) {
        TrafficStyle.Arrows -> {
            val y = (time - .5f) * 5 * activity
            val tint = color.copy(alpha = color.alpha * (1 - activity * 1.1f * abs(time - .5f)))
            val tip = point(0f, y + 4.5f)
            line(point(0f, y - 4.5f), tip, tint)
            for (x in listOf(-4.5f, 4.5f)) line(point(x, y), tip, tint)
        }
        TrafficStyle.Drawn -> {
            val t = 1 - activity * (1 - time)
            val tint = color.copy(alpha = color.alpha * (1 - activity * (1 - waveOpacity(time))))
            val tip = point(0f, 6f)
            line(point(0f, -6f), point(0f, -6f + 12 * (t / .45f).coerceAtMost(1f)), tint)
            val wing = ((t - .45f) / .22f).coerceIn(0f, 1f)
            if (wing > 0) for (x in listOf(-5f, 5f)) {
                line(point(x, 1f), point(x * (1 - wing), 1 + wing * 5), tint)
            }
        }
        TrafficStyle.Chevrons -> repeat(3) { i ->
            val distance = abs(time * (if (activity > .5f) 2 else 1) % 1f * 3 - i)
            val glow = (1 - minOf(distance, 3 - distance)).coerceAtLeast(0f)
            val tint = lerp(idle, accent, activity * (.15f + .85f * glow))
            val y = i * 5f - 5
            for (x in listOf(-4f, 4f)) line(point(x, y - 1.5f), point(0f, y + 1.5f), tint)
        }
        TrafficStyle.Particles -> {
            line(point(0f, -6f), point(0f, 6f), idle.copy(alpha = .22f), 5f)
            repeat(4) { i ->
                val p = (phase + i * .25f) % 1f
                val opacity = (activity * 4 - i).coerceIn(0f, 1f) * sin(p * 3.141593f)
                drawCircle(accent, 1.55f * unit, point(0f, p * 14 - 7), alpha = opacity)
            }
        }
        TrafficStyle.Sparkline -> {
            val tint = lerp(idle, if (down) accent else lerp(accent, Color.Cyan, .48f), activity)
            fun sample(x: Int): Offset {
                val i = (x + time * 24) % 24
                val p = i / 24f
                val peak = (1 - abs(p - .5f) * 6).coerceAtLeast(0f)
                return point(x - 6f, 3 - activity * (peak * 10 + sin(p * 12.56637f)))
            }
            repeat(12) { x -> line(sample(x), sample(x + 1), tint) }
        }
    }
}
