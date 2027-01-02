package com.wdtt.client.ui.home

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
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

    /** The source stands at [angle], [depth] of the radius from the middle; [share] — how much of its light there is; [hue] — its colour in the letters, null — of the light there. */
    fun DrawScope.fill(light: EclipseLight, dark: Boolean, share: Float, angle: Float, depth: Float, hue: Color? = null) {
        val radius = EclipseDisc.toPx()
        if (share > 0.01f) {
            val at = center + Offset(cos(angle), sin(angle)) * (radius * depth)
            val c = hue?.toArgb() ?: light.hue[(EclipseLight.turns(angle) * EclipseLight.STEPS).toInt()]
            val hot = lit(c, dark, 0.8f)
            val glow = lit(c, dark, 0.3f)
            drawRect(
                Brush.radialGradient(
                    0f to hot.copy(alpha = share), 0.35f to glow.copy(alpha = share), 1f to glow.copy(alpha = FLOOR * share),
                    center = at, radius = radius * 1.35f * EclipseLight.SOURCE,
                ),
                blendMode = BlendMode.SrcAtop,
            )
        }
    }

    companion object {
        /** The least light in any letter, however far the source is (the owner's choice). */
        const val FLOOR = 0.75f
    }
}
