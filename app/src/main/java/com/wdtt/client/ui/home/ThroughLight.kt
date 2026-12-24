package com.wdtt.client.ui.home

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import kotlin.math.cos
import kotlin.math.sin

/**
 * The light seen through the icon and the word of the connect button, as if they were cut
 * through the disc: drawn over them in their own layer, so only what they cover is lit.
 * The same source that shows past the edge of the disc lights them.
 */
internal class ThroughLight {
    /**
     * The colour of the light in the letters. On a dark disc it goes to white ([white]); on a light
     * one the pale hues (the cyan of the neon) are deepened, or the lit word would be the paler one.
     */
    private fun lit(hue: Int, dark: Boolean, white: Float): Color {
        val c = Color(hue or (0xFF shl 24))
        return if (dark) lerp(c, Color.White, white)
        else lerp(c, Color.Black, ((c.luminance() - 0.27f) * 1.1f).coerceIn(0f, 0.45f))
    }

    /**
     * [off] — the source moves about by itself: it stands at [angle], [depth] of the radius from
     * the middle; [run] — the light goes round the disc and fills what it has passed.
     */
    fun DrawScope.fill(light: EclipseLight, dark: Boolean, off: Float, run: Float, angle: Float, depth: Float) {
        val radius = EclipseDisc.toPx()
        if (off > 0.01f) {
            val hue = light.hue[(EclipseLight.turns(angle) * EclipseLight.STEPS).toInt()]
            val at = center + Offset(cos(angle), sin(angle)) * (radius * depth)
            val hot = lit(hue, dark, 0.8f)
            val glow = lit(hue, dark, 0.3f)
            drawRect(
                Brush.radialGradient(
                    0f to hot.copy(alpha = off), 0.35f to glow.copy(alpha = off), 1f to glow.copy(alpha = FLOOR * off),
                    center = at, radius = radius * 1.35f * EclipseLight.SOURCE,
                ),
                blendMode = BlendMode.SrcAtop,
            )
        }
        if (run > 0.01f) {
            val stops = Array(EclipseLight.STEPS + 1) {
                val near = light.near[it].coerceIn(0f, 1f)
                it / EclipseLight.STEPS.toFloat() to lit(light.hue[it], dark, 0.15f + 0.55f * near).copy(alpha = (FLOOR + (1f - FLOOR) * near) * run)
            }
            drawRect(Brush.sweepGradient(*stops, center = center), blendMode = BlendMode.SrcAtop)
        }
    }

    companion object {
        /** The least light in any letter, however far the source is (the owner's choice). */
        const val FLOOR = 0.75f
    }
}
