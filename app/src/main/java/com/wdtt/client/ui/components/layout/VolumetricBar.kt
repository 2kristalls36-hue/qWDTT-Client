package com.wdtt.client.ui.components.layout

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import kotlin.math.abs

/**
 * «Объёмная панель» (beta): the tab bar as a solid tray. A groove runs along it, and the
 * selection lies in the groove as a puck, its top level with the tray or a little above;
 * the finger slides the puck along the groove. The tray leans with the phone, and the
 * light stays with the world: the shade of the groove's wall, the puck's shadow and the
 * glare on it move as the phone turns. Under the finger the puck is pushed down a little,
 * and the tray turns towards the press, more at its ends, not at all in the middle, where
 * it is pushed in a little as a whole.
 */
val LocalVolumetricBar = staticCompositionLocalOf { false }

internal object Volumetric {
    /** Turn of the tray pressed at its very end, degrees. */
    const val PRESS_TILT_DEG = 8f
    /** How much the tray is pushed in, pressed in the middle (scale). */
    const val PRESS_PUSH = 0.02f
    /** Lean with the phone at the whole tilt, degrees: around the vertical, the horizontal axis. */
    const val DEVICE_TURN_DEG = 10f
    const val DEVICE_NOD_DEG = 8f
    /** While pressed the tray follows the finger; the phone's tilt is mostly held back. */
    const val HELD_TILT_SHARE = 0.3f
    /** The puck at rest stands a little proud of the tray: this much larger than pushed down. */
    const val RAISE = 0.04f
    /** The puck slides in its groove with the phone's tilt, at the whole tilt, dp. */
    const val PUCK_SLIDE_DP = 2f
    /** Gap between the puck at rest and the wall of its groove, dp. */
    const val GROOVE_CLEAR_DP = 2.5f
    /** How far the wall's shade reaches over the groove's floor with the light straight above, dp. */
    const val GROOVE_SHADE_DP = 3.5f
    /** How far the shadows move at the whole tilt of the phone, dp. */
    const val LIGHT_SHIFT_DP = 3f
    /** Camera distance for the tray's perspective, in multiples of the density. */
    const val CAMERA = 10f

    /** Where a press is along the tray: −1 at the left end, 0 in the middle, 1 at the right end. */
    fun along(x: Float, width: Float): Float =
        if (width <= 0f) 0f else ((x - width / 2f) / (width / 2f)).coerceIn(-1f, 1f)

    /** The tray's turn for a press at [n] (see [along]): the end pressed goes in. */
    fun pressTurn(n: Float): Float = PRESS_TILT_DEG * n

    /** The tray's scale for a press at [n], [amount] 0..1 of the press. */
    fun pressScale(n: Float, amount: Float): Float = 1f - PRESS_PUSH * amount * (1f - abs(n))

    /**
     * Where shadows fall, in dp: down from a light above the screen, and moved by the
     * phone's [tilt] (−1..1 on each axis) as the light stays with the world.
     */
    fun shade(tilt: Offset): Offset =
        Offset(tilt.x * LIGHT_SHIFT_DP, GROOVE_SHADE_DP + tilt.y * LIGHT_SHIFT_DP)

    /** The puck's slide in its groove with the phone's [tilt], dp. */
    fun slide(tilt: Offset): Offset = Offset(-tilt.x * PUCK_SLIDE_DP, -tilt.y * PUCK_SLIDE_DP * 0.5f)

    /**
     * The groove for a puck of height [puckH] at rest: along the whole tray, [clear] wider
     * than the puck's path all round (the puck keeps the same gap to the tray's edge at its
     * sides as at the top and bottom, see dropletCenter).
     */
    fun groove(width: Float, height: Float, puckH: Float, clear: Float, puckRadius: Float): RoundRect {
        val inset = ((height - puckH) / 2f - clear).coerceAtLeast(0f)
        val r = (puckRadius + clear).coerceAtMost((height - inset * 2f) / 2f)
        return RoundRect(inset, inset, width - inset, height - inset, CornerRadius(r))
    }
}

private fun RoundRect.path() = Path().apply { addRoundRect(this@path) }

private fun RoundRect.shifted(by: Offset) = RoundRect(
    left + by.x, top + by.y, right + by.x, bottom + by.y,
    topLeftCornerRadius, topRightCornerRadius, bottomRightCornerRadius, bottomLeftCornerRadius,
)

private fun RoundRect.grown(by: Float) = RoundRect(
    left - by, top - by, right + by, bottom + by,
    CornerRadius(topLeftCornerRadius.x + by),
)

/** The part of [area] left uncovered by [area] moved by [by]: a band along its walls facing away from [by]. */
private fun band(area: RoundRect, by: Offset): Path =
    Path().apply { op(area.path(), area.shifted(by).path(), PathOperation.Difference) }

/**
 * The groove along the tray: a darker floor, the shade of the wall on the light's side
 * ([shade], px, where the shadows fall) and the lit edge of the opposite wall.
 */
internal fun DrawScope.drawGroove(groove: RoundRect, shade: Offset, dark: Boolean) {
    drawPath(groove.path(), Color.Black.copy(alpha = if (dark) 0.24f else 0.08f))
    val steps = 5
    val a = (if (dark) 0.42f else 0.20f) / steps
    for (i in 1..steps) drawPath(band(groove, shade * (i.toFloat() / steps)), Color.Black.copy(alpha = a))
    val d = shade.getDistance()
    if (d > 0f) {
        val lit = shade * (-1.3f * density / d)
        drawPath(band(groove, lit), Color.White.copy(alpha = if (dark) 0.14f else 0.85f))
    }
}

/**
 * The puck's shadow on the floor of its groove, moved by [shade] (px) times how far the
 * puck stands up ([raise], 0 pushed down .. 1 at rest). [cutOut]: not under the puck
 * itself (a glass puck shows the floor through it).
 */
internal fun DrawScope.drawPuckShadow(puck: RoundRect, groove: RoundRect, shade: Offset, raise: Float, dark: Boolean, cutOut: Boolean) {
    val at = puck.shifted(shade * (0.25f + 0.45f * raise))
    clipPath(groove.path()) {
        val draw = {
            val step = 1.1f * density
            val a = (if (dark) 0.16f else 0.07f) * (0.6f + 0.4f * raise)
            for (i in 0..3) drawPath(at.grown(step * i).path(), Color.Black.copy(alpha = a * (4 - i) / 4f))
        }
        if (cutOut) clipPath(puck.path(), ClipOp.Difference) { draw() } else draw()
    }
}

/**
 * The puck's face for the bar without glass: a light top, the colour of the selection,
 * the rounded edge darker at the bottom and lit at the top.
 */
internal fun DrawScope.drawPuckFace(puck: RoundRect, face: Color, tint: Color, dark: Boolean) {
    val path = puck.path()
    drawPath(path, face)
    drawPath(path, tint)
    clipPath(path) {
        val edge = 1.6f * density
        drawPath(band(puck, Offset(0f, -edge)), Color.Black.copy(alpha = if (dark) 0.30f else 0.10f))
        drawPath(band(puck, Offset(0f, 1.2f * density)), Color.White.copy(alpha = if (dark) 0.16f else 0.9f))
    }
}

/**
 * Glare on the puck's top from the light above, moved against the phone's [tilt]: tipped
 * to the right, the glare slides to the left, as on a real polished top.
 */
internal fun DrawScope.drawPuckGlare(puck: RoundRect, tilt: Offset, dark: Boolean) {
    val w = puck.width
    val h = puck.height
    // Over the upper part of the top: the label at the bottom keeps its contrast.
    val c = Offset(
        puck.left + w * (0.5f - 0.35f * tilt.x),
        puck.top - h * (0.12f + 0.15f * tilt.y),
    )
    val r = maxOf(h * 0.75f, 1f)
    clipPath(puck.path()) {
        drawRect(
            Brush.radialGradient(
                listOf(Color.White.copy(alpha = if (dark) 0.22f else 0.5f), Color.Transparent),
                center = c, radius = r,
            ),
        )
    }
}
