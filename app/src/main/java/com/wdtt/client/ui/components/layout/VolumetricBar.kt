package com.wdtt.client.ui.components.layout

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import kotlin.math.abs

/**
 * The glass tab bar with «Параллакс» on, as a solid tray (without the parallax the glass
 * bar stays flat). A groove runs along it, and the selection lies in the
 * groove as a drop, its top a little proud of the tray; the finger slides the drop along
 * the groove and presses it down on its spring, and the tray turns towards the press, more
 * at its ends, not at all in the middle, where it is pushed in a little as a whole. The
 * tray leans a little with the phone and the light stays with the world: the shade of the groove's wall, the drop's shadow and its glare move as the
 * phone turns.
 */
internal object Volumetric {
    /** Turn of the tray pressed at its very end, degrees. */
    const val PRESS_TILT_DEG = 8f
    /** How much the tray is pushed in, pressed in the middle (scale). */
    const val PRESS_PUSH = 0.02f
    /**
     * Lean with the phone at the whole tilt («Параллакс»), degrees: around the vertical, the
     * horizontal axis. Slight: the tray turns much more under the finger.
     */
    const val DEVICE_TURN_DEG = 3f
    const val DEVICE_NOD_DEG = 2.5f
    /** While pressed the tray follows the finger; the phone's tilt is mostly held back. */
    const val HELD_TILT_SHARE = 0.3f
    /** The puck at rest stands a little proud of the tray: this much larger than the droplet. */
    const val RAISE = 0.04f
    /** How far the puck goes down under the finger: this much smaller than at rest. */
    const val PRESS_DEPTH = 0.09f
    /**
     * The spring under the puck (and the tray): it overshoots by about a fifth, the second
     * swing is small, settled in about 0.4 s.
     */
    val SPRING = androidx.compose.animation.core.spring<Float>(dampingRatio = 0.45f, stiffness = 600f)

    /** Turning the 3D bar on or off: the groove and the lean come in or go, no bounce (about 0.35 s). */
    val CHANGE = androidx.compose.animation.core.spring<Float>(dampingRatio = 1f, stiffness = 300f)
    /** The drop, lifted as the 3D bar comes in, settling into the groove: one soft bounce. */
    val SETTLE = androidx.compose.animation.core.spring<Float>(dampingRatio = 0.4f, stiffness = 320f)
    /** How high the drop is lifted as the 3D bar comes in: this much larger. */
    const val LIFT = 0.07f
    /** The tray giving under the drop as it lands: scale at the deepest of the bounce, per unit. */
    const val LANDING_GIVE = 0.04f
    /** The puck slides in its groove with the phone's tilt, at the whole tilt, dp. */
    const val PUCK_SLIDE_DP = 2f
    /** Gap between the puck at rest and the lip of its groove, dp: the puck lies on the slope. */
    const val GROOVE_CLEAR_DP = 3f
    /** How far the shadows fall with the light straight above, dp. */
    const val GROOVE_SHADE_DP = 3.5f
    /** How wide the groove's sloping wall is, from the lip down to the floor, dp. */
    const val GROOVE_SLOPE_DP = 5f
    /** How far the shadows move at the whole tilt of the phone, dp. */
    const val LIGHT_SHIFT_DP = 3f
    /** Camera distance for the tray's perspective, in multiples of the density. */
    const val CAMERA = 10f

    /** Where a press is along the tray: −1 at the left end, 0 in the middle, 1 at the right end. */
    fun along(x: Float, width: Float): Float =
        if (width <= 0f) 0f else ((x - width / 2f) / (width / 2f)).coerceIn(-1f, 1f)

    /** The tray's turn for a press at [n] (see [along]): the end pressed goes in. */
    fun pressTurn(n: Float): Float = PRESS_TILT_DEG * n

    /**
     * The puck's size against the droplet's for [press]: 0 at rest, 1 pushed down; past 1
     * (the spring's overshoot) deeper, below 0 (the jump back) above rest.
     */
    fun puckScale(press: Float, lifted: Float = 0f): Float =
        (1f + RAISE) * (1f - PRESS_DEPTH * press) * (1f + LIFT * lifted)

    /** The tray's scale as the drop lands in it ([seat] below 0: the drop pressing its spring). */
    fun landing(seat: Float): Float = 1f + LANDING_GIVE * seat.coerceAtMost(0f)

    /** The tray's scale for a press at [n], [amount] 0..1 of the press. */
    fun pressScale(n: Float, amount: Float): Float = 1f - PRESS_PUSH * amount * (1f - abs(n))

    /**
     * Where shadows fall, in dp: down from a light above the screen, and moved by the
     * phone's [tilt] (−1..1 on each axis) as the light stays with the world.
     */
    fun shade(tilt: Offset): Offset =
        Offset(tilt.x * LIGHT_SHIFT_DP, GROOVE_SHADE_DP + tilt.y * LIGHT_SHIFT_DP)

    /** The puck's slide in its groove with the phone's [tilt], dp. */
    fun slide(tilt: Offset): Offset = com.wdtt.client.ui.motion.Parallax.shift(tilt, 1f).let {
        Offset(it.x * PUCK_SLIDE_DP, it.y * PUCK_SLIDE_DP * 0.5f)
    }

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

/**
 * The groove along the tray, a soft trough with no edge: its walls slope down to the floor
 * over [Volumetric.GROOVE_SLOPE_DP], shaded on the light's side and lit on the other
 * ([shade], px, is where the shadows fall), most where the slope is steepest, fading at
 * the lip and at the floor.
 */
internal fun DrawScope.drawGroove(groove: RoundRect, shade: Offset, dark: Boolean, amount: Float = 1f) {
    if (amount <= 0f) return
    drawPath(groove.path(), Color.Black.copy(alpha = (if (dark) 0.18f else 0.05f) * amount))
    val d = shade.getDistance()
    val dir = if (d > 0f) shade / d else Offset(0f, 1f)
    val c = Offset((groove.left + groove.right) / 2f, (groove.top + groove.bottom) / 2f)
    val reach = abs(dir.x) * groove.width / 2f + abs(dir.y) * groove.height / 2f
    // Leaning the phone deepens the shade of the wall that turns from the light.
    val strength = (d / (Volumetric.GROOVE_SHADE_DP * density)).coerceIn(0.6f, 1.8f)
    val shadeA = (if (dark) 0.32f else 0.17f) * strength * amount
    val litA = (if (dark) 0.09f else 0.5f) * amount
    // Coming in, the walls deepen from a shallow dip.
    val slope = Volumetric.GROOVE_SLOPE_DP * density * (0.4f + 0.6f * amount)
    val rings = 12
    val step = slope / rings
    val radius = groove.topLeftCornerRadius.x
    for (i in 0 until rings) {
        val u = (i + 0.5f) / rings
        // A rounded wall: flat at the lip, steepest halfway, flat again at the floor.
        val k = kotlin.math.sin(Math.PI.toFloat() * u)
        val inset = step * (i + 0.5f)
        drawRoundRect(
            Brush.linearGradient(
                0f to Color.Black.copy(alpha = shadeA * k),
                0.45f to Color.Transparent,
                0.55f to Color.Transparent,
                1f to Color.White.copy(alpha = litA * k),
                start = c - dir * reach, end = c + dir * reach,
            ),
            topLeft = Offset(groove.left + inset, groove.top + inset),
            size = androidx.compose.ui.geometry.Size(groove.width - inset * 2f, groove.height - inset * 2f),
            cornerRadius = CornerRadius((radius - inset).coerceAtLeast(0f)),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = step * 1.5f),
        )
    }
}

/**
 * The puck's shadow on the floor of its groove: soft, close under it, moved by [shade]
 * (px) times how far the puck stands up ([raise], 0 pushed down .. 1 at rest). [cutOut]:
 * not under the puck itself (a glass puck shows the floor through it).
 */
internal fun DrawScope.drawPuckShadow(puck: RoundRect, groove: RoundRect, shade: Offset, raise: Float, dark: Boolean, cutOut: Boolean, amount: Float = 1f) {
    if (amount <= 0f) return
    val at = puck.shifted(shade * (0.15f + 0.3f * raise))
    clipPath(groove.path()) {
        val draw = {
            val steps = 7
            val step = 0.9f * density
            val a = (if (dark) 0.10f else 0.045f) * (0.6f + 0.4f * raise.coerceIn(0f, 1.5f)) * amount
            for (i in 0 until steps) drawPath(at.grown(step * i - step).path(), Color.Black.copy(alpha = a * (steps - i) / steps))
        }
        if (cutOut) clipPath(puck.path(), ClipOp.Difference) { draw() } else draw()
    }
}

/**
 * The light on the drop: the glare on its upper part from the light above, moved against
 * the phone's [tilt] (tipped to the right, it slides to the left, as on a real drop), the
 * light it gathers and lets out at its lower part (opposite the glare), and its edge a
 * little darker, where a drop bends the light away.
 */
internal fun DrawScope.drawPuckGlare(puck: RoundRect, tilt: Offset, dark: Boolean, amount: Float = 1f) {
    if (amount <= 0f) return
    val w = puck.width
    val h = puck.height
    val path = puck.path()
    clipPath(path) {
        // Over the upper part of the top: the label at the bottom keeps its contrast.
        val glare = Offset(puck.left + w * (0.5f - 0.35f * tilt.x), puck.top - h * (0.12f + 0.15f * tilt.y))
        drawRect(
            Brush.radialGradient(
                listOf(Color.White.copy(alpha = (if (dark) 0.22f else 0.5f) * amount), Color.Transparent),
                center = glare, radius = maxOf(h * 0.75f, 1f),
            ),
        )
        val caustic = Offset(puck.left + w * (0.5f + 0.3f * tilt.x), puck.bottom + h * (0.18f + 0.1f * tilt.y))
        drawRect(
            Brush.radialGradient(
                listOf(Color.White.copy(alpha = (if (dark) 0.10f else 0.28f) * amount), Color.Transparent),
                center = caustic, radius = maxOf(h * 0.45f, 1f),
            ),
        )
        val rings = 4
        val step = 0.8f * density
        for (i in 0 until rings) {
            val inset = step * (i + 0.5f)
            drawRoundRect(
                Color.Black.copy(alpha = (if (dark) 0.14f else 0.06f) * amount * (rings - i) / rings),
                topLeft = Offset(puck.left + inset, puck.top + inset),
                size = androidx.compose.ui.geometry.Size(w - inset * 2f, h - inset * 2f),
                cornerRadius = CornerRadius((puck.topLeftCornerRadius.x - inset).coerceAtLeast(0f)),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = step * 1.2f),
            )
        }
    }
}
