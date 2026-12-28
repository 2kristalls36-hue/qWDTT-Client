package com.wdtt.client.ui.welcome

import android.graphics.Matrix
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.LayoutAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.platform.InspectorInfo
import kotlin.math.cos
import kotlin.math.sin

/**
 * The eye of the welcome film. The world lies in the window: its middle is the origin, x to the
 * right, y down, z towards the viewer; one step of the world is [unit] px. A plane at z = 0 seen
 * from [d] = [f] straight on is drawn exactly as without a camera. Angles in degrees.
 */
internal class Eye(
    val f: Float, val d: Float,
    val tx: Float, val ty: Float, val tz: Float,
    yaw: Float, pitch: Float, val unit: Float,
) {
    private val cy = cos(yaw * RAD); private val sy = sin(yaw * RAD)
    private val cp = cos(pitch * RAD); private val sp = sin(pitch * RAD)

    /** Where a point is seen, px from the middle of the window, and its scale; false — behind the eye. */
    fun see(x: Float, y: Float, z: Float, out: FloatArray): Boolean {
        val a = x - tx; val b = y - ty; val c = z - tz
        val zy = -a * sy + c * cy
        val w = d - (b * sp + zy * cp)
        if (w < d * 0.02f) return false
        val g = f / w
        out[0] = (a * cy + c * sy) * g * unit
        out[1] = (b * cp - zy * sp) * g * unit
        out[2] = g * unit
        return true
    }

    /** The plane at the depth [z] on the screen: px of the window to px of the window, its middle at [mx], [my]. */
    fun plane(z: Float, mx: Float, my: Float, out: Matrix) {
        val a = -tx; val b = -ty; val c = z - tz
        val zy = -a * sy + c * cy
        values[0] = f * cy; values[1] = 0f; values[2] = f * (a * cy + c * sy) * unit
        values[3] = f * sy * sp; values[4] = f * cp; values[5] = f * (b * cp - zy * sp) * unit
        values[6] = sy * cp / unit; values[7] = -sp / unit; values[8] = d - (b * sp + zy * cp)
        out.setValues(values)
        out.preTranslate(-mx, -my)
        out.postTranslate(mx, my)
    }

    private val values = FloatArray(9)

    private companion object { const val RAD = 0.017453293f }
}

/** Where a piece of the interface is in the scene: its depth and a move within its plane, dp. */
internal class Place {
    var z = 0f; var dx = 0f; var dy = 0f; var scale = 1f; var alpha = 1f
    fun reset() { z = 0f; dx = 0f; dy = 0f; scale = 1f; alpha = 1f }
}

/** A plane of the scene; [at] is asked in every frame, while drawing. */
internal class Plane(val at: Scene.(Place) -> Unit)

/** What the parts of the film share: the time, the eye and where the pieces of the interface stand. */
internal class Scene {
    /** The time of the film, seconds: read while drawing only. */
    var time by mutableFloatStateOf(0f)
    /** Where the slider of the real main screen stands, 0..1: at the end the film has the same colours. */
    var home = 1f
    var root: LayoutCoordinates? = null

    /**
     * Where [c] stands in the film, px without the camera; null — it cannot be told now. One is
     * measured from another only within one window: a measure across two closes the application.
     */
    fun find(c: LayoutCoordinates): Rect? {
        val root = root?.takeIf { it.isAttached && c.isAttached && it.findRootCoordinates() === c.findRootCoordinates() } ?: return null
        val a = root.localPositionOf(c, Offset.Zero)
        val b = root.localPositionOf(c, Offset(c.size.width.toFloat(), c.size.height.toFloat()))
        return Rect(a, b)
    }
    var width = 0f; var height = 0f; var density = 1f

    /** How far the interface stands apart: 0 — flat, 1 — in full. */
    val depth: Float get() = Story.apart(time) * stretch
    /** Deeper on a large window, so that the depth looks the same. */
    val stretch: Float get() = Story.windowScale(width / density, height / density).coerceIn(0.85f, 1.6f)

    private var eyeAt = Float.NaN; private var eyeWidth = 0f
    private lateinit var seen: Eye
    val eye: Eye get() {
        if (eyeAt != time || eyeWidth != width) { seen = Story.eye(this); eyeAt = time; eyeWidth = width }
        return seen
    }

    /** The pieces, px in the window; the shadows and the camera ask for them. */
    val spots = HashMap<String, Rect>()
    fun spot(name: String) = spots[name] ?: Rect(Offset(width / 2f, height / 2f), 1f)

    fun plane(place: Place, out: Matrix, pivotX: Float = width / 2f, pivotY: Float = height / 2f) {
        eye.plane(place.z, width / 2f, height / 2f, out)
        out.preTranslate(place.dx * density, place.dy * density)
        if (place.scale != 1f) out.preScale(place.scale, place.scale, pivotX, pivotY)
    }
}

internal val LocalScene = staticCompositionLocalOf<Scene?> { null }
/** The plane the raised parts ([lifted]) stand over; null — there is no scene. */
internal val LocalPlane = staticCompositionLocalOf<Plane?> { null }
/** The button the film presses by itself, by its name. */
internal val LocalFilmPress = compositionLocalOf<String?> { null }

/** Keeps where this piece stands in the window without the camera. */
internal fun Modifier.spot(scene: Scene, name: String) = onPlaced { c ->
    scene.find(c)?.let { scene.spots[name] = it }
}

/** Draws this piece on its [plane] of the scene. */
internal fun Modifier.on(plane: Plane): Modifier = this then PlaneElement(plane, 0f)

/** In the welcome film: [raise] dp over the plane of its card. Anywhere else nothing changes. */
internal fun Modifier.lifted(raise: Float): Modifier = this then PlaneElement(null, raise)

private data class PlaneElement(val plane: Plane?, val raise: Float) : ModifierNodeElement<PlaneNode>() {
    override fun create() = PlaneNode(plane, raise)
    override fun update(node: PlaneNode) { node.plane = plane; node.raise = raise }
    override fun InspectorInfo.inspectableProperties() { name = "plane" }
}

private class PlaneNode(var plane: Plane?, var raise: Float) : Modifier.Node(),
    DrawModifierNode, LayoutAwareModifierNode, CompositionLocalConsumerModifierNode {
    private var here: LayoutCoordinates? = null
    private val place = Place()
    private val matrix = Matrix(); private val under = Matrix(); private val local = Matrix()

    override fun onPlaced(coordinates: LayoutCoordinates) { here = coordinates }

    override fun ContentDrawScope.draw() {
        val scene = currentValueOf(LocalScene)
        val base = plane ?: currentValueOf(LocalPlane)
        val at = here
        val seen = at?.let { scene?.find(it) }
        if (scene == null || base == null || at == null || seen == null) { drawContent(); return }
        val o = seen.topLeft
        val k = if (at.size.width > 0) seen.width / at.size.width else 1f
        if (k <= 0f) { drawContent(); return }
        place.reset()
        base.at(scene, place)
        val canvas = drawContext.canvas.nativeCanvas
        if (plane != null) {
            if (place.alpha <= 0.004f) return
            scene.plane(place, matrix, o.x + size.width * k / 2f, o.y + size.height * k / 2f)
        } else {
            scene.plane(place, under)
            place.z += raise * scene.depth
            scene.plane(place, matrix)
            // The canvas is on the plane of the card already.
            if (under.invert(under)) matrix.postConcat(under) else return
        }
        // From the px of the window to those of this piece, which may be scaled itself.
        local.setScale(k, k); local.postTranslate(o.x, o.y)
        matrix.preConcat(local)
        local.invert(local)
        matrix.postConcat(local)
        val faded = place.alpha < 0.996f
        if (faded) canvas.saveLayerAlpha(null, (place.alpha * 255f).toInt()) else canvas.save()
        canvas.concat(matrix)
        drawContent()
        canvas.restore()
    }
}
