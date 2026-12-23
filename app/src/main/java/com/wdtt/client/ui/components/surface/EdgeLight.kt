package com.wdtt.client.ui.components.surface

import android.graphics.ComposeShader
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.SweepGradient
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wdtt.client.ui.theme.LevelLook
import com.wdtt.client.ui.theme.isDarkSurface
import com.wdtt.client.ui.theme.levelLook

/**
 * How much of its screen a tab shows: 1 — all of it, 0 — it is off the screen, beside the one
 * shown. The light at the side of a card reaches past the edge of its page, and the pages lie
 * side by side: without this the active profile lit the edge of the main screen. Read while
 * drawing.
 */
internal val LocalPagePresence = androidx.compose.runtime.staticCompositionLocalOf<() -> Float> { { 1f } }

/**
 * Light from behind an edge, as round the connect button: what the normal look marks as on or
 * main (the owner's choice, 1.5.2). A crescent at the active profile, light under the main
 * button, dawn over a sheet. All of it is gradients put together in one shader: no blur, no
 * layer off the screen, nothing to work out again while it stands.
 */
internal object EdgeLight {
    /** How far from the edge the light reaches. */
    val Reach = 40.dp

    /**
     * The same under a button on a filled card, and how strong it is: it goes out before the
     * card ends (16 dp round the button). Past the edge of the card it looked like dirt.
     */
    val ReachInCard = 15.dp
    const val IN_CARD = 0.6f

    /** Share of [Reach] to strength, and to how much of the spreading colour there is. */
    private val AT = floatArrayOf(0f, 0.06f, 0.14f, 0.28f, 0.45f, 0.66f, 0.84f, 1f)
    private val FALL = floatArrayOf(1f, 0.74f, 0.50f, 0.32f, 0.19f, 0.08f, 0.02f, 0f)
    private val WIDE = floatArrayOf(0f, 0.15f, 0.45f, 0.85f, 1f, 1f, 1f, 1f)

    private fun colors(near: Color, wide: Color, alpha: Float) =
        IntArray(AT.size) { lerp(near, wide, WIDE[it]).copy(alpha = alpha * FALL[it]).toArgb() }

    /**
     * For the rectangles the light is made of, side by side. Not smoothed at the edges: corner
     * radii are rarely a whole number of pixels, and two smoothed edges in one pixel leave a
     * thin line between the parts (seen on the owner's phone at 2.625).
     */
    private fun paint(shader: Shader) = Paint().apply { isAntiAlias = false; isDither = true; this.shader = shader }

    private fun alpha(share: Float) = (255 * share.coerceIn(0f, 1f)).toInt()

    private fun black(alpha: Float) = Color.Black.copy(alpha = alpha.coerceIn(0f, 1f)).toArgb()

    /** Light round a corner of the radius [r] with its centre at ([cx], [cy]). */
    private fun ring(cx: Float, cy: Float, r: Float, reach: Float, colors: IntArray): RadialGradient {
        val end = r + reach
        // Clear inside: the light only comes out from behind the edge.
        val stops = floatArrayOf(0f, ((r - 1f) / end).coerceAtLeast(0f)) + FloatArray(AT.size) { (r + reach * AT[it]) / end }
        val all = intArrayOf(0, 0) + colors
        return RadialGradient(cx, cy, end, all, stops, Shader.TileMode.CLAMP)
    }

    /**
     * Light under a rounded box of [size]: whole along the bottom edge, dying away round the
     * two lower corners. Drawn before the box itself.
     */
    class Under(size: Size, radius: Float, reach: Float, look: LevelLook, alpha: Float) {
        private val r = radius.coerceAtMost(minOf(size.width, size.height) / 2f)
        private val w = size.width
        private val h = size.height
        private val out = reach
        private val near = look.near
        private val middle = lerp(look.left, look.right, 0.5f)
        private val bottom = paint(LinearGradient(0f, h, 0f, h + reach, colors(near, middle, alpha), AT, Shader.TileMode.CLAMP))
        private val leftCorner = corner(r, colors(near, lerp(middle, look.left, 0.6f), alpha), fromLeft = true)
        private val rightCorner = corner(w - r, colors(near, lerp(middle, look.right, 0.6f), alpha), fromLeft = false)

        private fun corner(cx: Float, colors: IntArray, fromLeft: Boolean): Paint {
            // Sweep: 0 at the right, clockwise; the bottom is a quarter, the left a half.
            // Both end in nothing on the side of the box, on either side of the place where the sweep closes.
            val turn = if (fromLeft) floatArrayOf(0.25f, 0.33f, 0.42f, 0.5f) else floatArrayOf(0f, 0.08f, 0.17f, 0.25f, 0.5f, 0.75f)
            val fade = intArrayOf(black(1f), black(0.72f), black(0.22f), 0).let { if (fromLeft) it else it.reversedArray() + intArrayOf(black(1f), 0) }
            return paint(ComposeShader(ring(cx, h - r, r, out, colors), SweepGradient(cx, h - r, fade, turn), PorterDuff.Mode.DST_IN))
        }

        fun DrawScope.draw(share: Float = 1f) = drawIntoCanvas {
            val c = it.nativeCanvas
            for (p in arrayOf(bottom, leftCorner, rightCorner)) p.alpha = alpha(share)
            c.drawRect(r, h, w - r, h + out, bottom)
            c.drawRect(-out, h - r, r, h + out, leftCorner)
            c.drawRect(w - r, h - r, w + out, h + out, rightCorner)
        }
    }

    /**
     * Light from behind the left edge of a rounded box: whole along that edge and its corners,
     * running out along the top and the bottom.
     */
    class Crescent(size: Size, radius: Float, reach: Float, tail: Float, line: Float, look: LevelLook, alpha: Float) {
        private val r = radius.coerceAtMost(minOf(size.width, size.height) / 2f)
        private val h = size.height
        private val out = reach
        private val run = tail.coerceAtMost((size.width - r).coerceAtLeast(1f))
        private val side = paint(LinearGradient(0f, 0f, -reach, 0f, colors(look.near, look.left, alpha), AT, Shader.TileMode.CLAMP))
        private val top = tailPaint(0f, -reach, look, alpha)
        private val bottom = tailPaint(h, h + reach, look, alpha)
        private val upper = cornerPaint(r, look, alpha, up = true)
        private val lower = cornerPaint(h - r, look, alpha, up = false)
        /** The lit edge itself. */
        private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = line
            shader = LinearGradient(
                0f, 0f, r + run * 0.8f, 0f,
                intArrayOf(look.near.copy(alpha = alpha).toArgb(), look.near.copy(alpha = alpha * 0.7f).toArgb(), look.near.copy(alpha = 0f).toArgb()),
                floatArrayOf(0f, 0.35f, 1f), Shader.TileMode.CLAMP,
            )
        }
        private val contour = android.graphics.Path().apply {
            val i = line / 2f
            moveTo(r + run, i)
            lineTo(r, i)
            arcTo(i, i, 2 * r - i, 2 * r - i, 270f, -90f, false)
            lineTo(i, h - r)
            arcTo(i, h - 2 * r + i, 2 * r - i, h - i, 180f, -90f, false)
            lineTo(r + run, h - i)
        }

        private fun tailPaint(from: Float, to: Float, look: LevelLook, alpha: Float) = paint(ComposeShader(
            LinearGradient(0f, from, 0f, to, colors(look.near, look.left, alpha), AT, Shader.TileMode.CLAMP),
            RadialGradient(r, from, run, intArrayOf(black(TURN), black(TURN * 0.42f), 0), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP),
            PorterDuff.Mode.DST_IN,
        ))

        private fun cornerPaint(cy: Float, look: LevelLook, alpha: Float, up: Boolean): Paint {
            // From the left (half a turn) to the top (three quarters) or to the bottom (a quarter).
            val turn = if (up) floatArrayOf(0.5f, 0.75f) else floatArrayOf(0.25f, 0.5f)
            val fade = intArrayOf(black(1f), black(TURN)).let { if (up) it else it.reversedArray() }
            return paint(ComposeShader(ring(r, cy, r, out, colors(look.near, look.left, alpha)), SweepGradient(r, cy, fade, turn), PorterDuff.Mode.DST_IN))
        }

        /** [share] of the light round the card; its lit edge is always whole. */
        fun DrawScope.draw(share: Float = 1f) = drawIntoCanvas {
            val c = it.nativeCanvas
            for (p in arrayOf(side, top, bottom, upper, lower)) p.alpha = alpha(share)
            if (h > 2 * r) c.drawRect(-out, r, 0f, h - r, side)
            c.drawRect(-out, -out, r, r, upper)
            c.drawRect(-out, h - r, r, h + out, lower)
            c.drawRect(r, -out, r + run, 0f, top)
            c.drawRect(r, h, r + run, h + out, bottom)
            c.drawPath(contour, edge)
        }

        private companion object {
            /** What is left of the light where the corner turns into the top or the bottom edge. */
            const val TURN = 0.7f
        }
    }

    /**
     * Light over the middle of a sheet's top edge, as the sun from behind the horizon. Along the
     * straight edge it is flat; at the corners of the [radius] it goes round with the edge and
     * dies away there: cut off level with the edge, it left a step beside the corner.
     */
    class Dawn(width: Float, radius: Float, private val dp: Float, look: LevelLook) {
        private val half = width / 2f
        private val r = radius.coerceIn(0f, half)
        private val spread = half * 0.92f

        /** One source: where it is, how high and how wide it shines. */
        private inner class Glow(val cx: Float, tall: Float, val near: Color, val wide: Color, val alpha: Float, share: Float) {
            val reach = tall * dp
            val rx = spread * share
            val ry = reach * 1.25f

            /** An ellipse as wide as the sheet allows: what is left of the light [x] along the edge, [up] over it. */
            fun mask(x: Float, up: Float): Float {
                val dx = (x - cx) / rx
                val dy = up / ry
                val p = 1f - kotlin.math.sqrt(dx * dx + dy * dy)
                return if (p <= 0f) 0f else p * p * (3f - 2f * p)
            }

            fun colour(share: Float, mask: Float) =
                lerp(near, wide, share).copy(alpha = alpha * (1f - share) * (1f - share) * mask).toArgb()

            val straight = paint(ComposeShader(
                LinearGradient(0f, 0f, 0f, -reach, IntArray(STOPS) { colour(stopAt(it), 1f) }, null, Shader.TileMode.CLAMP),
                RadialGradient(0f, 0f, rx, IntArray(STOPS) { black(mask(cx + rx * stopAt(it), 0f)) }, null, Shader.TileMode.CLAMP).apply {
                    setLocalMatrix(Matrix().apply { setScale(1f, ry / rx); postTranslate(cx, 0f) })
                },
                PorterDuff.Mode.DST_IN,
            ))
            val left = corner(r, fromLeft = true)
            val right = corner(half * 2f - r, fromLeft = false)

            /**
             * Out from the corner — as the light stands where the corner begins, so there is no
             * seam; round it — as it would have gone on along the edge. Null: none reaches it.
             */
            private fun corner(at: Float, fromLeft: Boolean): Paint? {
                val start = mask(at, 0f)
                if (r < 1f || start <= 0.004f) return null
                val end = r + reach
                val out = RadialGradient(
                    at, r, end,
                    intArrayOf(0, 0) + IntArray(STOPS) { colour(stopAt(it), mask(at, reach * stopAt(it))) },
                    floatArrayOf(0f, (r - 1f) / end) + FloatArray(STOPS) { (r + reach * stopAt(it)) / end },
                    Shader.TileMode.CLAMP,
                )
                // Clockwise from the right: the left is a half of the turn, the top three quarters.
                val round = IntArray(STOPS) {
                    val gone = (if (fromLeft) 1f - stopAt(it) else stopAt(it)) * r * (Math.PI.toFloat() / 2f)
                    black(mask(if (fromLeft) at - gone else at + gone, 0f) / start)
                }
                val turn = FloatArray(STOPS) { (if (fromLeft) 0.5f else 0.75f) + 0.25f * stopAt(it) }
                // Nothing where the sweep closes, at the right: before its first stop it repeats that one.
                val sweep = if (fromLeft) SweepGradient(at, r, round, turn)
                    else SweepGradient(at, r, intArrayOf(0, 0) + round, floatArrayOf(0f, 0.5f) + turn)
                return paint(ComposeShader(out, sweep, PorterDuff.Mode.DST_IN))
            }
        }

        private val glows = listOf(
            Glow(half, 78f, look.near, look.near, 0.52f, 1f),
            Glow(half - spread * 0.36f, 56f, look.left, look.left, 0.52f, 0.72f),
            Glow(half + spread * 0.36f, 56f, look.right, look.right, 0.52f, 0.72f),
            Glow(half, 12f, look.near, look.near, 0.9f, 0.9f),
        )

        private companion object {
            /** Enough for the two sides of a corner's beginning to agree where the light is faint. */
            const val STOPS = 25

            fun stopAt(stop: Int) = stop / (STOPS - 1f)
        }

        /** With the top edge of the sheet at [y]; drawn before the sheet, which covers what is under it. */
        fun DrawScope.draw(y: Float, alpha: Float) = drawIntoCanvas { draw(it.nativeCanvas, y, alpha) }

        fun draw(c: android.graphics.Canvas, y: Float, alpha: Float) {
            c.save()
            c.translate(0f, y)
            val strength = (alpha * 255f).toInt().coerceIn(0, 255)
            for (g in glows) {
                g.straight.alpha = strength
                c.drawRect(r, -g.reach, half * 2f - r, 0f, g.straight)
                g.left?.let { it.alpha = strength; c.drawRect(0f, -g.reach, r, r, it) }
                g.right?.let { it.alpha = strength; c.drawRect(half * 2f - r, -g.reach, half * 2f, r, it) }
            }
            c.restore()
        }
    }
}

/**
 * Light from under a main button with corners of this [radius]; nothing in the simple mode.
 * [tone] — a button of its own colour; [inCard] — on a filled card, the light stays inside it.
 */
@Composable
internal fun Modifier.lightUnder(radius: Dp, look: LevelLook?, tone: Color? = null, inCard: Boolean = false): Modifier {
    if (look == null) return this
    val dark = isDarkSurface()
    val lit = if (tone == null) look else look.copy(near = tone, left = tone, right = tone)
    val presence = LocalPagePresence.current
    return drawWithCache {
        val reach = if (inCard) EdgeLight.ReachInCard else EdgeLight.Reach
        val strength = (if (dark) 0.85f else 0.62f) * if (inCard) EdgeLight.IN_CARD else 1f
        val light = EdgeLight.Under(size, radius.toPx(), reach.toPx(), lit, strength)
        onDrawBehind { with(light) { draw(presence()) } }
    }
}

/** The crescent of light at the left edge of the active card, over its fill. Nothing in the simple mode. */
@Composable
internal fun Modifier.crescentLight(radius: Dp): Modifier {
    val look = levelLook() ?: return this
    val dark = isDarkSurface()
    val presence = LocalPagePresence.current
    return drawWithCache {
        val light = EdgeLight.Crescent(
            size, radius.toPx(), EdgeLight.Reach.toPx(), tail = 120.dp.toPx(), line = 1.5.dp.toPx(),
            look = look, alpha = if (dark) 0.95f else 0.72f,
        )
        onDrawBehind { with(light) { draw(presence()) } }
    }
}

/**
 * A card of the normal look: no contour and no grey fill, a light edge only along the top, and
 * the bottom melts into the wallpaper. Not clipped: the light of a button in it may go past it.
 */
@Composable
internal fun Modifier.lightCard(shape: Shape): Modifier {
    val dark = isDarkSurface()
    return drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val top = if (dark) DarkFace.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.74f)
        val low = if (dark) DarkFace.copy(alpha = 0.03f) else Color.White.copy(alpha = 0.10f)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            // Dithered: faint shades over a tall card would show as bands.
            isDither = true
            shader = LinearGradient(0f, 0f, 0f, size.height.coerceAtLeast(1f), top.toArgb(), low.toArgb(), Shader.TileMode.CLAMP)
        }
        val path = when (outline) {
            is Outline.Generic -> outline.path
            is Outline.Rounded -> androidx.compose.ui.graphics.Path().apply { addRoundRect(outline.roundRect) }
            is Outline.Rectangle -> androidx.compose.ui.graphics.Path().apply { addRect(outline.rect) }
        }
        val width = 1.dp.toPx()
        val inner = shape.createOutline(Size((size.width - width).coerceAtLeast(0f), (size.height - width).coerceAtLeast(0f)), layoutDirection, this)
        val edge = Brush.verticalGradient(
            listOf(Color.White.copy(alpha = if (dark) 0.20f else 1f), Color.Transparent),
            endY = 46.dp.toPx(),
        )
        onDrawBehind {
            drawIntoCanvas { it.nativeCanvas.drawPath(path.asAndroidPath(), fill) }
            translateBy(width / 2f) { drawOutline(inner, edge, style = Stroke(width)) }
        }
    }
}

private inline fun DrawScope.translateBy(d: Float, block: DrawScope.() -> Unit) {
    drawContext.transform.translate(d, d)
    block()
    drawContext.transform.translate(-d, -d)
}

/** The light a dark card is made of. */
private val DarkFace = Color(0xFF96B4DC)

/** What a dark [lightCard] looks like over the page, as one opaque colour: for the lenses that bend a picture of it. */
internal fun lightCardOver(page: Color): Color = lerp(page, DarkFace, 0.10f)

/** The tint of the light inside a sheet, under its top edge, with a thin line of light on the edge. */
@Composable
internal fun Modifier.dawnInside(look: LevelLook, radius: Dp, shine: () -> Float): Modifier {
    val dark = isDarkSurface()
    return drawWithCache {
        val half = size.width / 2f
        val rx = (half * 0.72f).coerceAtLeast(1f)
        val ry = 74.dp.toPx()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            isDither = true
            shader = RadialGradient(0f, 0f, rx, IntArray(9) { i ->
                val p = 1f - i / 8f
                look.near.copy(alpha = (if (dark) 0.22f else 0.17f) * p * p * (3f - 2f * p)).toArgb()
            }, null, Shader.TileMode.CLAMP).apply {
                setLocalMatrix(Matrix().apply { setScale(1f, ry / rx); postTranslate(half, 0f) })
            }
        }
        val line = lerp(look.near, Color.White, if (dark) 0.4f else 0.15f)
        // Along the edge of the sheet and round its corners, fading out there; the sheet itself
        // cuts away the outer half of the stroke.
        val stops = Array(17) {
            val p = (1f - kotlin.math.abs(it / 8f - 1f)).coerceIn(0f, 0.8f) / 0.8f
            it / 16f to line.copy(alpha = p * p * (3f - 2f * p))
        }
        val edge = Brush.horizontalGradient(*stops)
        val r = radius.toPx().coerceAtMost(half)
        val contour = androidx.compose.ui.graphics.Path().apply {
            moveTo(0f, r)
            arcTo(androidx.compose.ui.geometry.Rect(0f, 0f, 2f * r, 2f * r), 180f, 90f, false)
            lineTo(size.width - r, 0f)
            arcTo(androidx.compose.ui.geometry.Rect(size.width - 2f * r, 0f, size.width, 2f * r), 270f, 90f, false)
        }
        val stroke = Stroke(3.dp.toPx())
        onDrawBehind {
            val a = shine()
            if (a > 0f) {
                paint.alpha = (a * 255f).toInt().coerceIn(0, 255)
                drawIntoCanvas { it.nativeCanvas.drawRect(half - rx, 0f, half + rx, ry, paint) }
                drawPath(contour, edge, style = stroke, alpha = 0.75f * a)
            }
        }
    }
}

/**
 * Dawn over a sheet (the owner's choice, 1.5.2): once it opens, light comes up from behind its
 * top edge and goes with it. Null in the simple mode. Without animations it is there at once.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun rememberDawn(sheet: SheetState): SheetDawn? {
    val look = levelLook() ?: return null
    val open = sheet.targetValue != SheetValue.Hidden
    val instant = com.wdtt.client.ui.home.reducedMotion() || com.wdtt.client.ui.motion.powerSaveOn()
    val shine = animateFloatAsState(
        if (open) 1f else 0f,
        if (instant) snap() else if (open) tween(700, delayMillis = 160) else tween(180),
        label = "dawn",
    )
    val radius = sheetRadius()
    return remember(look, sheet, radius) { SheetDawn(look, sheet, radius, shine) }
}

@OptIn(ExperimentalMaterial3Api::class)
internal class SheetDawn(private val look: LevelLook, private val sheet: SheetState, private val radius: Dp, private val shine: State<Float>) {
    /** For the sheet itself: its own node stands at the top of the window, the sheet is moved inside it. */
    fun over(): Modifier = Modifier.drawWithCache {
        val dawn = EdgeLight.Dawn(size.width, radius.toPx(), density, look)
        onDrawBehind {
            val a = shine.value
            if (a > 0f) runCatching { sheet.requireOffset() }.getOrNull()?.let { y -> with(dawn) { draw(y, a) } }
        }
    }

    /** The place of the handle, as wide as the sheet: the light falls inside from the edge there. */
    @Composable
    fun Handle(content: @Composable () -> Unit) = Box(
        Modifier.fillMaxWidth().dawnInside(look, radius) { shine.value },
        contentAlignment = Alignment.Center,
    ) { content() }
}
