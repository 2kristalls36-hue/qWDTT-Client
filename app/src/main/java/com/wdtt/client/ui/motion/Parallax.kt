package com.wdtt.client.ui.motion

import androidx.compose.runtime.State
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer

/**
 * «Параллакс» (beta): the interface in layers that move against each other as the phone
 * tilts. The background lies far behind the screen and slides most, downhill; the screens
 * float a little in front of it and move a little the other way; the tab bar leans a
 * little. The tilt is the change from the way the phone is held (see TiltFilter): held
 * still at any angle, everything comes back to its place.
 *
 * The phone's tilt while the parallax is on; null while it is off (also with the system's
 * animations off and in battery saver).
 */
val LocalParallax = staticCompositionLocalOf<State<Offset>?> { null }

object Parallax {
    /** How far the layers move at the whole tilt, dp: the glow far behind, the dot grid nearer. */
    const val BACK_GLOW_DP = 16f
    const val BACK_GRID_DP = 8f
    /** The screens, a little in front of the background: they move this much the other way. */
    const val SCREEN_DP = -3f

    /**
     * Where a layer [depth] dp behind the screen (negative: in front of it) moves for [tilt]:
     * downhill for one behind. With the left edge lowered (tilt.x > 0) downhill is to the
     * left; with the top edge lowered (tilt.y < 0), up.
     */
    fun shift(tilt: Offset, depth: Float): Offset = Offset(-tilt.x * depth, tilt.y * depth)
}

/** This layer moves with the phone's [tilt] as if [depth] dp behind the screen (see [Parallax.shift]). */
fun Modifier.parallax(tilt: State<Offset>?, depth: Float): Modifier =
    if (tilt == null) this else graphicsLayer {
        val s = Parallax.shift(tilt.value, depth)
        translationX = s.x * density
        translationY = s.y * density
    }
