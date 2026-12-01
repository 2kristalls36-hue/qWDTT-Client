package com.wdtt.client.ui.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.flow.collectLatest

/**
 * «Параллакс» (beta): the interface in three layers that move as the phone tilts, as a
 * scene seen through a moving window, the nearer the more and the quicker (see
 * [Parallax.Layer]): the background (its glows and dots) a little; the screens with their
 * cards and text more; on top the tab bar and the bypass search bar most. The tilt is the
 * change from the way the phone is held (see TiltFilter): held still at any angle,
 * everything comes back to its place.
 *
 * The phone's tilt while the parallax is on; null while it is off (also with the system's
 * animations off and in battery saver).
 */
val LocalParallax = staticCompositionLocalOf<State<Offset>?> { null }

object Parallax {
    /**
     * One layer: how far it moves at the whole tilt ([depthDp]) and how it follows the
     * tilt (a spring: [stiffness] — how quickly, [damping] — 1 settles without swinging,
     * less swings a little past and back, as something light).
     */
    class Layer(val depthDp: Float, val stiffness: Float, val damping: Float)

    /** The background (glows and dots): a light movement, slow, no swing. */
    val BACK = Layer(depthDp = 6f, stiffness = 40f, damping = 1f)
    /** The screens with their cards and text: a little more. */
    val MID = Layer(depthDp = 11f, stiffness = 120f, damping = 0.9f)
    /** On top, the tab bar and the bypass search bar: the most, the quickest, a light swing. */
    val FRONT = Layer(depthDp = 18f, stiffness = 260f, damping = 0.8f)

    /**
     * Where a layer [depth] dp behind the screen moves for [tilt]: downhill. With the left
     * edge lowered (tilt.x > 0) downhill is to the left; with the top edge lowered
     * (tilt.y < 0), up.
     */
    fun shift(tilt: Offset, depth: Float): Offset = Offset(-tilt.x * depth, tilt.y * depth)
}

/**
 * Where [layer] is now, in dp, following the phone's [tilt] on its own spring (zero, and
 * back there smoothly, while the parallax is off).
 */
@Composable
fun rememberParallaxShift(tilt: State<Offset>?, layer: Parallax.Layer): State<Offset> {
    val shift = remember(layer) { Animatable(Offset.Zero, Offset.VectorConverter) }
    val spec = remember(layer) { spring<Offset>(dampingRatio = layer.damping, stiffness = layer.stiffness) }
    LaunchedEffect(tilt, layer) {
        if (tilt == null) {
            shift.animateTo(Offset.Zero, spec)
            return@LaunchedEffect
        }
        // Each new reading retargets the spring from where it is, keeping its speed.
        snapshotFlow { tilt.value }.collectLatest { t -> shift.animateTo(Parallax.shift(t, layer.depthDp), spec) }
    }
    return shift.asState()
}

/** Moves this layer by [shift] (dp; see [rememberParallaxShift]) times [share]; nothing for null. */
fun Modifier.parallaxShift(shift: State<Offset>?, share: Float = 1f): Modifier =
    if (shift == null) this else graphicsLayer {
        val s = shift.value
        translationX = s.x * share * density
        translationY = s.y * share * density
    }

/** Where the layers are now, for what moves inside the screens. */
class ParallaxShifts(val back: State<Offset>, val mid: State<Offset>, val front: State<Offset>)

val LocalParallaxShifts = staticCompositionLocalOf<ParallaxShifts?> { null }

/**
 * A bar floating over a screen (the bypass search bar) moves as the top layer: the screen
 * around it already moves as the middle one, so it moves by the difference.
 */
fun Modifier.frontLayerInScreen(shifts: ParallaxShifts?): Modifier =
    if (shifts == null) this else graphicsLayer {
        val f = shifts.front.value
        val m = shifts.mid.value
        translationX = (f.x - m.x) * density
        translationY = (f.y - m.y) * density
    }
