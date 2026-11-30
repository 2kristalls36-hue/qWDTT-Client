package com.wdtt.client.ui.components.layout

import androidx.compose.runtime.staticCompositionLocalOf
import kotlin.math.abs

/**
 * «Объёмная панель» (beta): the tab bar as a solid plate. It leans a little with the phone,
 * and under the finger it gives: the droplet, raised over the plate at rest, is pressed
 * flush with it and dents it; the plate turns towards the press, more at its ends, not at
 * all in the middle, where it is pushed in a little as a whole.
 */
val LocalVolumetricBar = staticCompositionLocalOf { false }

internal object Volumetric {
    /** Turn of the plate pressed at its very end, degrees. */
    const val PRESS_TILT_DEG = 5f
    /** How much the plate is pushed in, pressed in the middle (scale). */
    const val PRESS_PUSH = 0.015f
    /** Lean with the phone at the whole tilt, degrees: around the vertical, the horizontal axis. */
    const val DEVICE_TURN_DEG = 4f
    const val DEVICE_NOD_DEG = 3f
    /** While pressed the plate follows the finger; the phone's tilt is mostly held back. */
    const val HELD_TILT_SHARE = 0.3f
    /** The droplet at rest, raised over the plate: this much larger than pressed. */
    const val RAISE = 0.07f
    /** The droplet leans with the phone like a drop of liquid: stretch and shift at the whole tilt. */
    const val LIQUID_STRETCH = 0.04f
    const val LIQUID_SHIFT_DP = 1.5f
    /** Camera distance for the plate's perspective, in multiples of the density. */
    const val CAMERA = 14f

    /** Where a press is along the plate: −1 at the left end, 0 in the middle, 1 at the right end. */
    fun along(x: Float, width: Float): Float =
        if (width <= 0f) 0f else ((x - width / 2f) / (width / 2f)).coerceIn(-1f, 1f)

    /** The plate's turn for a press at [n] (see [along]): the end pressed goes in. */
    fun pressTurn(n: Float): Float = PRESS_TILT_DEG * n

    /** The plate's scale for a press at [n], [amount] 0..1 of the press. */
    fun pressScale(n: Float, amount: Float): Float = 1f - PRESS_PUSH * amount * (1f - abs(n))
}
