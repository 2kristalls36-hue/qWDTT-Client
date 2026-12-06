package com.wdtt.client.ui.theme

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** One full turn of the flowing neon (behind the logo in «О приложении», under the bright wallpaper), ms. */
internal const val NEON_FLOW_MS = 24_000

/** The length of one cycle of the neon's colours behind the logo in «О приложении» (its diagonal), dp. */
internal const val NEON_SPAN_DP = 390f

/**
 * The neon of the app icon (#B026FF → #3D5AFE → #FF2BD6) at [t] (0..1, one turn of
 * [NEON_FLOW_MS]): the colours drift along a diagonal that sways a little, and two soft
 * lights wander over it, one white, one pink. [blendMode] [BlendMode.SrcAtop] keeps only
 * what is already drawn under it and paints it with the neon (the bright wallpaper: the
 * dots its lights open). [span] — the length of one cycle of the colours, px: by default the
 * diagonal of the area, as behind the logo.
 */
internal fun DrawScope.drawFlowingNeon(
    t: Float,
    blendMode: BlendMode = BlendMode.SrcOver,
    span: Float = hypot(size.width, size.height),
) {
    val (b, v, p) = Brand.IconNeon
    val turn = (2.0 * Math.PI * t).toFloat()
    val w = size.width
    val h = size.height
    val cx = w / 2f
    val cy = h / 2f
    // The diagonal of the icon, swaying ±14° and back.
    val angle = (Math.PI / 4).toFloat() + 0.25f * sin(turn)
    val half = span / 2f
    val dx = cos(angle) * half
    val dy = sin(angle) * half
    // The colours slide along it by one period per turn: the stripe repeats seamlessly.
    val shift = t * 2f * half
    val sx = cos(angle) * shift
    val sy = sin(angle) * shift
    drawRect(
        Brush.linearGradient(
            0f to b, 0.25f to v, 0.5f to p, 0.75f to v, 1f to b,
            start = Offset(cx - dx - sx, cy - dy - sy),
            end = Offset(cx + dx - sx, cy + dy - sy),
            tileMode = TileMode.Repeated,
        ),
        blendMode = blendMode,
    )
    // Two soft lights wandering on slow loops.
    val r = h * 0.9f
    val light = Offset(cx + w * 0.32f * cos(turn), cy + h * 0.28f * sin(2f * turn))
    drawRect(
        Brush.radialGradient(listOf(Color.White.copy(alpha = 0.16f), Color.Transparent), center = light, radius = r),
        blendMode = blendMode,
    )
    val pink = Offset(cx - w * 0.34f * cos(turn + 1.3f), cy - h * 0.3f * sin(turn + 1.3f))
    drawRect(
        Brush.radialGradient(listOf(p.copy(alpha = 0.28f), Color.Transparent), center = pink, radius = r * 1.1f),
        blendMode = blendMode,
    )
}
