package com.wdtt.client.ui.welcome

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import androidx.compose.ui.geometry.Rect
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.PathParser
import com.wdtt.client.R
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

/** A mix of two colours, both opaque. */
internal fun blend(a: Int, b: Int, k: Float): Int {
    val q = cl(k)
    fun one(shift: Int) = mix(((a shr shift) and 255).toFloat(), ((b shr shift) and 255).toFloat(), q).toInt() shl shift
    return (0xFF shl 24) or one(16) or one(8) or one(0)
}
private fun Int.at(alpha: Float) = (this and 0xFFFFFF) or ((cl(alpha) * 255f).toInt() shl 24)
private fun rgb(r: Int, g: Int, b: Int) = Color.rgb(r, g, b)
private fun between(three: IntArray, v: Float) = if (v < 1f) blend(three[0], three[1], v) else blend(three[1], three[2], v - 1f)

/**
 * What of the welcome film is not the interface itself: the wall with the light on it, the rings
 * going down from the button, the tower with the services and the logo written by a running light.
 * Everything is drawn from the time of the [scene]; nothing is kept between frames but tools.
 */
internal class WelcomeArt(
    private val context: Context, private val scene: Scene,
    private val dark: Boolean,
    /** The page of the theme. */
    private val page: Int,
    /** The circle of the tower button as the main screen has it. */
    private val coin: Int, private val amber: Int,
) {
    private val warp = Matrix()
    private val seen = FloatArray(3)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val spot = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val box = RectF()
    private val t get() = scene.time
    /** The own time of the scenes, see [Story.scene]. */
    private val s get() = Story.scene(scene.time)

    private inline fun Canvas.onPlane(z: Float, block: Canvas.() -> Unit) {
        scene.eye.plane(z, scene.width / 2f, scene.height / 2f, warp)
        save(); concat(warp); block(); restore()
    }

    // ---- light

    /** A soft round spot, strongest in the middle. */
    private val soft: Bitmap by lazy {
        val n = 96
        val out = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
        val px = IntArray(n * n) { i ->
            val r = hypot(i % n + 0.5f - n / 2f, i / n + 0.5f - n / 2f) / (n / 2f)
            val a = if (r >= 1f) 0f else if (r < 0.45f) mix(1f, 0.35f, r / 0.45f) else 0.35f * (1f - (r - 0.45f) / 0.55f).pow(1.4f)
            Color.WHITE.at(a)
        }
        out.setPixels(px, 0, n, 0, 0, n, n)
        out
    }
    private fun Canvas.glow(x: Float, y: Float, r: Float, color: Int, alpha: Float) {
        if (alpha <= 0.004f) return
        spot.colorFilter = PorterDuffColorFilter(color.at(1f), PorterDuff.Mode.SRC_IN)
        spot.alpha = (cl(alpha) * 255f).toInt()
        box.set(x - r, y - r, x + r, y + r)
        drawBitmap(soft, null, box, spot)
    }

    /** How the light of the button falls on the wall: a point of light a little over it. */
    private val fall = RadialGradient(
        0f, 0f, 1f,
        IntArray(25) { i ->
            val r = 760f * (i / 24f).pow(1.6f); val h2 = 150f * 150f
            val last = (1f + 760f * 760f / h2).pow(-1.5f)
            Color.WHITE.at((1f + r * r / h2).pow(-1.5f) - last)
        },
        FloatArray(25) { (it / 24f).pow(1.6f) }, Shader.TileMode.CLAMP,
    )
    private fun Canvas.pool(x: Float, y: Float, reach: Float, color: Int, alpha: Float) {
        if (alpha <= 0.004f) return
        fill.shader = fall; fill.isDither = true
        fill.colorFilter = PorterDuffColorFilter(color.at(1f), PorterDuff.Mode.SRC_IN)
        fill.alpha = (cl(alpha) * 255f).toInt()
        save(); translate(x, y); scale(760f * reach / 150f, 760f * reach / 150f)
        drawCircle(0f, 0f, 1f, fill)
        restore()
        fill.shader = null; fill.colorFilter = null
    }

    private val first = intArrayOf(rgb(96, 160, 255), rgb(52, 224, 132), rgb(38, 214, 255))
    private val second = intArrayOf(rgb(70, 120, 255), rgb(30, 190, 120), rgb(232, 52, 255))
    private val rooms = intArrayOf(rgb(25, 34, 54), rgb(20, 40, 42), rgb(36, 27, 62))

    private fun wallColor(): Int {
        val lv = Story.knob(t, scene.home) * 2f
        val home = if (dark) between(rooms, lv) else blend(page, between(first, lv), 0.07f)
        val tower = blend(rgb(17, 41, 38), rgb(43, 33, 28), pt(s, 4.3f, 5.3f))
        return blend(blend(rgb(25, 30, 56), tower, pt(s, 2.12f, 2.6f)), home, pt(s, 6.7f, 8.7f))
    }

    /** The colour of the wall for the glass of the tab bar. */
    fun homeWall(): Int = (Story.knob(t, scene.home) * 2f).let { if (dark) between(rooms, it) else blend(page, between(first, it), 0.07f) }

    private val shades = HashMap<String, Triple<Rect, Bitmap, Float>>()
    /** The shadow of a piece on the wall: made once, small and soft. */
    private fun shade(name: String, corner: Float): Bitmap? {
        val at = scene.spots[name] ?: return null
        shades[name]?.takeIf { it.first == at }?.let { return it.second }
        val k = SHADE / scene.density
        val pad = 42f * SHADE
        val out = Bitmap.createBitmap((at.width * k + 2 * pad).toInt().coerceAtLeast(1), (at.height * k + 2 * pad).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = rgb(2, 4, 10); maskFilter = BlurMaskFilter(15f * SHADE, BlurMaskFilter.Blur.NORMAL) }
        val c = minOf(corner * SHADE, at.height * k / 2f)
        Canvas(out).drawRoundRect(pad, pad, pad + at.width * k, pad + at.height * k, c, c, p)
        shades[name] = Triple(at, out, corner)
        return out
    }

    /** Behind the interface: the colour of the room, the light, the shadows, the rings. */
    fun back(canvas: Canvas, angle: Float) = with(canvas) {
        drawColor(wallColor())
        if (Story.isLogo(t)) return@with
        val there = pt(s, 6.9f, 7.4f)
        if (there <= 0f) return@with
        val lv = Story.knob(t, scene.home) * 2f
        val con = pt(t, Story.CONNECT, Story.CONNECT + 0.35f) * (1f - pt(t, Story.ON, Story.ON + 0.5f))
        val full = pt(t, Story.ON, Story.ON + 0.7f) * (1f - pt(t, Story.OFF, Story.OFF + 0.6f))
        val pulse = exp(-((t - Story.ON - 0.12f) / 0.13f).pow(2))
        val calm = Story.up(t)
        val power = (0.72f + 0.16f * con + 0.3f * full + 0.8f * pulse) * pt(s, 7.1f, 9.2f) * calm
        val a = between(first, lv); val b = between(second, lv)
        val wall = Story.wall(t) * scene.stretch
        val den = scene.density
        val button = scene.spot(Story.CONNECT_BUTTON).center
        val size = disc() / 108f
        onPlane(wall) {
            translate(button.x, button.y); scale(den, den)
            val far = mix(12f, 46f, cl(lv - 1f)) * size
            val x = 30f * cos(angle) * (1f - full); val y = 30f * sin(angle) * (1f - full)
            val strong = if (dark) 1f else 0.75f
            pool(x, y, 120f * size, rgb(225, 235, 255), 0.13f * power * there)
            pool(x - far, y + 10f, mix(135f, 165f, full) * size, a, 0.8f * power * there * strong)
            pool(x + far, y - 10f, mix(135f, 165f, full) * size, b, 0.7f * power * there * strong)
        }
        for ((name, corner) in cast) {
            val h = (scene.depth * DEPTHS.getValue(name) - wall) / 100f
            val pic = shade(name, corner) ?: continue
            val at = scene.spot(name); val pad = 42f * den
            onPlane(wall + 1f) {
                fill.alpha = (255f * there * cl(h * 2f) * (if (dark) 0.62f else if (name == "card") 0.1f else 0.2f) * Story.homeShown(t)).toInt()
                box.set(at.left - pad, at.top - pad, at.right + pad, at.bottom + pad)
                box.offset(6f * h * den, 20f * h * den)
                drawBitmap(pic, null, box, fill)
            }
        }
        // The light in the gap between the button and the wall.
        val under = scene.depth * 38f - 7f
        for (i in 0..2) onPlane(mix(wall + 3f, under, (i + 0.5f) / 3f)) {
            glow(button.x, button.y, 190f * size * den, if (i == 1) b else a, 0.17f * power * there)
        }
        rings(angle, a, b, under, wall, con, full, power * there, size)
        wave(wall, a, b)
    }

    /** Radius of the disc of the connect button, dp. */
    private fun disc() = scene.spot(Story.CONNECT_BUTTON + ".core").width.let { if (it > 2f) it / 2f / scene.density else 108f }

    /** Rings of neon leave the button and go down to the wall. */
    private fun Canvas.rings(angle: Float, a: Int, b: Int, top: Float, wall: Float, con: Float, full: Float, power: Float, size: Float) {
        val gap = top - (wall + 5f)
        if (gap < 4f || power < 0.01f) return
        val button = scene.spot(Story.CONNECT_BUTTON).center
        val steps = 24
        val colors = IntArray(steps + 1) { i ->
            val x = i / steps.toFloat() * 2f * PI.toFloat()
            val near = mix((0.5f + 0.5f * cos(x - angle)).pow(1.3f), 1f, full)
            blend(a, b, 0.5f + 0.5f * sin(x + 0.6f)).at(mix(0.42f, 1f, near))
        }
        val sweep = SweepGradient(0f, 0f, colors, null)
        val run = 0.42f * (s - 7f) + 2.25f * cl((t - Story.CONNECT) / 1.5f).pow(1.5f) + 1.1f * cl((t - Story.ON - 0.1f) / 1.2f)
        for (i in 0 until RINGS) {
            val u = (((i + run) / RINGS) % 1f + 1f) % 1f
            val alpha = cl(pt(u, 0f, 0.1f) * (1f - u).pow(1.15f) * (0.55f + 0.25f * con + 0.45f * full) * power * 1.3f)
            if (alpha < 0.01f) continue
            onPlane(top - u * gap) {
                translate(button.x, button.y); scale(scene.density, scene.density)
                val r = 104f * size * (1f + 0.1f * u * u)
                line.shader = sweep
                line.strokeWidth = 13f; line.alpha = (alpha * 26f).toInt(); drawCircle(0f, 0f, r, line)
                line.strokeWidth = 6f; line.alpha = (alpha * 64f).toInt(); drawCircle(0f, 0f, r, line)
                line.strokeWidth = 2.2f; line.alpha = (alpha * 235f).toInt(); drawCircle(0f, 0f, r, line)
                line.shader = null
                line.color = (if (dark) Color.WHITE else a).at(alpha * 0.45f); line.strokeWidth = 0.9f
                drawCircle(0f, 0f, r, line)
            }
        }
    }

    /** The connection is there: one ring runs over the wall. */
    private fun Canvas.wave(wall: Float, a: Int, b: Int) {
        val k = cl((t - Story.ON - 0.04f) / 1.1f)
        if (k <= 0f || k >= 1f) return
        val button = scene.spot(Story.CONNECT_BUTTON).center
        onPlane(wall + 4f) {
            translate(button.x, button.y); scale(scene.density, scene.density)
            val r = 300f * mix(0.36f, 3.4f, out3(k))
            line.color = b.at(0.18f * (1f - k)); line.strokeWidth = mix(60f, 90f, k); drawCircle(0f, 0f, r, line)
            line.color = (if (dark) blend(a, Color.WHITE, 0.5f) else a).at(0.8f * (1f - k)); line.strokeWidth = mix(14f, 3f, k); drawCircle(0f, 0f, r, line)
        }
    }

    // ---- the tower

    private fun path(d: String): Path = PathParser.createPathFromPathData(d)
    private val hub = Path().apply { addCircle(12f, 8f, 2f, Path.Direction.CW) }
    private val sides = path("M12 8L6 22M12 8L18 22")
    private val cross = path("M9 15L17 21M15 15L7 21")
    private fun Canvas.mast(color: Int) {
        line.color = color
        line.strokeWidth = 2f; drawPath(sides, line)
        line.strokeWidth = 1.7f; drawPath(cross, line)
        fill.color = color; drawPath(hub, fill)
    }
    private fun Canvas.arcs(r: Float, color: Int, alpha: Float) {
        line.color = color.at(alpha); line.strokeWidth = 1.25f
        box.set(12f - r, 8f - r, 12f + r, 8f + r)
        drawArc(box, -39f, 78f, false, line); drawArc(box, 141f, 78f, false, line)
    }

    /** The tower in its own room, and the same tower as the button of the main screen. */
    fun tower(canvas: Canvas) = with(canvas) {
        if (Story.isLogo(t)) { comet(); return@with }
        val home = scene.spot("badge").center
        val lists = Story.LISTS
        val z = (if (s < 9.6f) Story.towerDepth(scene.stretch) else 26f * scene.depth)
        val go = pt(s, 6.45f, 7.5f)
        if (s < 7.5f) links(1f - pt(s, 6.45f, 7.3f))
        // From below the marks of the services that are farther than the tower.
        if (go < 1f) services(z, go, far = true)
        val thin = mix(1f, 0.03f, pt(s, 7f, 9f))
        fun Canvas.unit() { translate(home.x, home.y); val k = Story.ICON * scene.density; scale(k, k) }
        val round = pt(s, 6.2f, 7.4f)
        if (round > 0f) onPlane(z) {
            unit()
            val w = pt(s, 8.2f, 9.8f)
            fill.color = blend(rgb(44, 42, 41), coin, w).at(round)
            drawCircle(0f, 0f, 281f, fill)
            line.color = amber.at(round * mix(0.65f, 0.45f, w)); line.strokeWidth = 13f
            drawCircle(0f, 0f, 281f - 6.5f, line)
        }
        val turned = pt(t, lists, lists + 0.9f); val grown = out3((t - Story.LAND) / 0.55f)
        val deep = if (thin < 0.05f) 0 else 13
        for (i in deep downTo 0) onPlane(z + (15f - 3.4f * i) * Story.ICON * thin) {
            unit(); translate(-170f, -170f); scale(340f / 24f, 340f / 24f)
            val q = i / 13f
            if (turned < 1f) {
                save()
                if (grown < 1f) clipRect(-4f, -4f, 28f, mix(6.2f, 26.4f, grown))
                mast(if (i == 0) rgb(34, 197, 94) else blend(rgb(18, 140, 66), rgb(8, 62, 34), q))
                restore()
            }
            if (turned > 0f) {
                save()
                if (turned < 1f) clipRect(-4f, -4f, 28f, turned * 27.6f)
                mast(if (i == 0) amber else blend(rgb(190, 110, 8), rgb(90, 48, 8), q))
                restore()
            }
        }
        onPlane(z + 15f * Story.ICON * thin) {
            unit(); translate(-170f, -170f); scale(340f / 24f, 340f / 24f)
            for (i in 0..1) {
                val k = ((t - 2.95f - i * 0.18f) / 0.9f) % 1f
                val w = pt(t, lists + 0.35f + i * 0.25f, lists + 0.7f + i * 0.25f)
                val beat = 0.3f + 0.7f * if (k > 0f) sin(PI.toFloat() * cl(k * 1.3f)) else 0f
                arcs(if (i == 0) 5f else 9f, blend(rgb(34, 197, 94), amber, w),
                    pt(t, 2.95f + i * 0.12f, 3.2f + i * 0.12f) * mix(beat, 1f, pt(s, 6f, 7f)))
            }
        }
        if (go < 1f) services(z, go, far = false)
        // Three rings go out from the button: here it is.
        for (i in 0..2) {
            val k = cl((t - Story.RINGS - i * 0.17f) / 0.8f)
            if (k <= 0f || k >= 1f) continue
            onPlane(26f * scene.depth) {
                translate(home.x, home.y); scale(scene.density, scene.density)
                val r = 85f * mix(0.26f, 1f, out3(k)); val a = (1f - k) * (1f - k * 0.4f) * floatArrayOf(1f, 0.7f, 0.45f)[i]
                line.color = amber.at(0.22f * a); line.strokeWidth = 11f; drawCircle(0f, 0f, r, line)
                line.color = amber.at(a); line.strokeWidth = 3f; drawCircle(0f, 0f, r, line)
            }
        }
        if (t < Story.LAND + 0.5f) comet()
    }

    private val service = Service.At()
    private fun see(x: Float, y: Float, z: Float): FloatArray? {
        val home = scene.spot("badge").center; val u = scene.eye.unit
        val ok = scene.eye.see(
            (home.x - scene.width / 2f) / u + x * Story.ICON, (home.y - scene.height / 2f) / u + y * Story.ICON,
            Story.towerDepth(scene.stretch) + z * Story.ICON, seen,
        )
        if (!ok) return null
        seen[0] += scene.width / 2f; seen[1] += scene.height / 2f; seen[2] *= Story.ICON
        return seen
    }
    private val ringPath = Path()
    private val add = PorterDuffXfermode(PorterDuff.Mode.ADD)

    /** The lines from the aerial to the services, the ring of the lists, the sparks. */
    private fun Canvas.links(alpha: Float) {
        val lists = Story.LISTS
        val fit = Story.sceneScale(scene.width / scene.density, scene.height / scene.density) * scene.density
        see(0f, -57f, 18f)?.let { glow(it[0], it[1], mix(330f, 190f, pt(t, Story.LAND, Story.LAND + 0.6f)) * it[2], rgb(90, 240, 150), 0.85f * exp(-((t - Story.LAND) / 0.32f).pow(2))) }
        val rk = pt(t, lists + 0.25f, lists + 1.15f)
        if (rk > 0f) {
            fun ring(r: Float, width: Float, a: Float, dash: DashPathEffect? = null) {
                ringPath.rewind()
                for (i in 0..72) {
                    val b = i / 72f * 2f * PI.toFloat()
                    val v = see(r * cos(b), -57f + r * sin(b), 6f) ?: return
                    if (i == 0) ringPath.moveTo(v[0], v[1]) else ringPath.lineTo(v[0], v[1])
                }
                line.color = rgb(247, 164, 30).at(a * alpha); line.strokeWidth = width * fit; line.pathEffect = dash
                drawPath(ringPath, line); line.pathEffect = null
            }
            val r = Service.RING * (1f + 0.10f * sin(PI.toFloat() * rk)) * rk
            val beat = 0.85f + 0.15f * sin(t * 3.2f)
            see(0f, -57f, 0f)?.let { fill.color = rgb(247, 154, 12).at(0.08f * alpha * rk); drawCircle(it[0], it[1], r * it[2], fill) }
            ring(r, 15f, 0.07f * rk * beat); ring(r, 7f, 0.13f * rk * beat); ring(r, 2.1f, 0.85f * rk)
            ring(r + 13f * rk, 1.1f, 0.42f * rk, DashPathEffect(floatArrayOf(3f * fit, 9f * fit), -t * 22f * fit))
        }
        for (p in Service.all) {
            p.at(t, service)
            val c = service; val h = t - p.closedAt; val cut = h > 0f; val open = cl(c.out)
            if (p.kind == 0) see(c.x, c.y, c.z - 20f)?.let { glow(it[0], it[1], 95f * c.size * it[2], rgb(255, 176, 50), 0.55f * pt(t, lists + 0.9f, lists + 1.5f) * alpha) }
            if (p.kind == 2 && h > 0f && h < 0.7f) for (j in 0 until 11) {
                val a = chance(j + p.index * 13) * 6.28f; val far = (60f + 110f * chance(j, 3)) * out3(h / 0.7f)
                val v = see(c.x + cos(a) * far, c.y + sin(a) * far + 70f * h * h, c.z + 10f) ?: continue
                fill.color = rgb(255, 90 + (90 * chance(j, 2)).toInt(), 90).at(0.95f * (1f - h / 0.7f))
                drawCircle(v[0], v[1], (2.2f + 2.6f * chance(j, 4)) * v[2], fill)
            }
            val reach = when { p.kind == 1 -> 0.46f; cut -> mix(0.86f, 0.30f, out3(h / 0.5f)); else -> 0.86f }
            val life = when { p.kind == 2 && cut -> 1f - pt(t, p.closedAt + 0.5f, p.closedAt + 1.3f); p.kind == 1 -> 1f - pt(t, lists + 0.6f, lists + 1.3f); else -> 1f }
            if (open < 0.02f || life <= 0f) continue
            val tone = if (p.kind == 0 && t > lists + 0.5f) rgb(255, 190, 80) else rgb(110, 240, 160)
            val from = see(0f, -57f, 18f) ?: continue; val x0 = from[0]; val y0 = from[1]
            val to = see(c.x * reach, mix(-57f, c.y, reach), mix(18f, c.z, reach)) ?: continue
            line.color = if (cut) rgb(255, 70, 85).at(0.34f * alpha * life * open) else tone.at(0.38f * alpha * open)
            line.strokeWidth = 1.6f * fit; drawLine(x0, y0, to[0], to[1], line)
            for (j in 0..2) {
                val u = (t * 0.7f + j / 3f + p.index * 0.17f) % 1f; val q = u * reach
                val v = see(c.x * q, mix(-57f, c.y, q), mix(18f, c.z, q)) ?: continue
                val a = (if (cut) 1f - u * u else sin(PI.toFloat() * u)) * life * open * alpha
                fill.color = if (cut && u > 0.6f) rgb(255, 80, 95).at(a * 1.6f) else (if (cut) rgb(200, 210, 230) else tone).at(a)
                drawCircle(v[0], v[1], 4.6f * v[2], fill)
            }
        }
        // The change goes out from the aerial.
        val k = (t - lists - 0.2f) / 1.05f
        if (k > 0f && k < 1f) see(0f, -57f, 0f)?.let {
            line.color = rgb(247, 154, 12).at(0.25f * (1f - k)); line.strokeWidth = mix(30f, 14f, k) * fit; drawCircle(it[0], it[1], k * 441f * it[2], line)
            line.color = rgb(247, 154, 12).at(0.9f * (1f - k * k)); line.strokeWidth = mix(9f, 2f, k) * fit; drawCircle(it[0], it[1], k * 441f * it[2], line)
        }
    }

    private val marks by lazy { ServiceMarks.paths.mapValues { path(it.value) } }
    private val maxMark by lazy { path(ServiceMarks.MAX).apply { fillType = Path.FillType.EVEN_ODD } }
    private val googleParts by lazy {
        val whole = marks.getValue("google")
        ServiceMarks.google.map { (color, part) -> color to Path().apply { op(whole, path(part), Path.Op.INTERSECT) } }
    }
    private val bold: Typeface? by lazy { ResourcesCompat.getFont(context, R.font.inter_bold) }
    private val letters by lazy { Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { typeface = bold; textAlign = Paint.Align.CENTER } }
    private val wbFill = LinearGradient(-48f, 48f, 48f, -48f, rgb(106, 17, 216), rgb(227, 19, 191), Shader.TileMode.CLAMP)
    private val maxFill = LinearGradient(-48f, 48f, 48f, -48f, intArrayOf(rgb(53, 196, 255), rgb(75, 77, 255), rgb(161, 59, 240)), null, Shader.TileMode.CLAMP)

    /** To grey and darker: a service that does not open. */
    private fun shut(c: Int, cut: Float, light: Float = 1f): Int {
        val g = (0.21f * Color.red(c) + 0.72f * Color.green(c) + 0.07f * Color.blue(c)).toInt()
        return blend(Color.BLACK, blend(c, rgb(g, g, g), cut), light * mix(1f, 0.5f, cut))
    }

    private fun Canvas.services(depth: Float, go: Float, far: Boolean) {
        val home = scene.spot("badge").center
        val layer = go > 0f
        if (layer) saveLayerAlpha(null, ((1f - go) * 255f).toInt())
        for (p in Service.all) {
            p.at(t, service)
            if (service.out <= 0.01f || service.z < 0f != far) continue
            val x = service.x; val y = service.y; val z = service.z; val size = service.size; val turn = service.turn
            val cut = pt(t, p.closedAt, p.closedAt + 0.2f)
            fun Canvas.unit() {
                translate(home.x, home.y); val k = Story.ICON * scene.density; scale(k, k)
                translate(x, y); rotate(turn); scale(size, size)
            }
            for (j in PLATE downTo 0) onPlane(depth + (z - j * 5.2f * size) * Story.ICON) {
                unit()
                fill.shader = null
                fill.color = shut(p.plate, cut, if (j == 0) 1f else 0.55f)
                if (j == 0) fill.shader = when (p.key) { "wb" -> wbFill; "max" -> maxFill; else -> null }
                fill.alpha = 255
                drawRoundRect(-48f, -48f, 48f, 48f, 27f, 27f, fill)
                fill.shader = null
                if (j != 0) return@onPlane
                line.color = Color.WHITE.at(0.18f * (1f - 0.6f * cut)); line.strokeWidth = 1.5f
                drawRoundRect(-47f, -47f, 47f, 47f, 26f, 26f, line)
                mark(p, cut)
                val hit = if (p.kind == 1) 1f else if (p.kind == 2) spring((t - p.closedAt) * 1.6f) else 0f
                if (hit > 0.01f) {
                    save(); translate(42f, -42f); scale(hit, hit)
                    fill.color = rgb(255, 68, 86); drawCircle(0f, 0f, 18.3f, fill)
                    line.color = rgb(10, 13, 22); line.strokeWidth = 2.3f; drawCircle(0f, 0f, 18.3f, line)
                    line.color = Color.WHITE; line.strokeWidth = 4.7f
                    drawLine(-6.7f, -6.7f, 6.7f, 6.7f, line); drawLine(6.7f, -6.7f, -6.7f, 6.7f, line)
                    restore()
                }
            }
        }
        if (layer) restore()
    }

    private fun Canvas.mark(p: Service, cut: Float) {
        when (p.key) {
            "wb" -> { letters.color = Color.WHITE; letters.textSize = 39f; letters.letterSpacing = -0.05f; drawText("WB", 0f, 14f, letters) }
            "gos" -> {
                letters.textSize = 23f; letters.letterSpacing = -0.04f
                letters.color = rgb(13, 76, 211); drawText("гос", 0f, -3f, letters)
                letters.color = rgb(238, 63, 88); drawText("услуги", 0f, 18f, letters)
            }
            else -> {
                val wide = if (p.key == "max") 96f else 54f
                save(); scale(wide / 24f, wide / 24f); translate(-12f, -12f)
                when (p.key) {
                    "max" -> { fill.color = Color.WHITE; drawPath(maxMark, fill) }
                    "google" -> for ((color, part) in googleParts) { fill.color = shut(color, cut); drawPath(part, fill) }
                    else -> { fill.color = shut(p.mark, cut); drawPath(marks.getValue(p.key), fill) }
                }
                restore()
            }
        }
    }

    // ---- the logo

    /** Red — when the light comes to this place, 0..1; green — the letters; blue — their glow. */
    private val ink: Bitmap by lazy { BitmapFactory.decodeResource(context.resources, R.drawable.welcome_ink, BitmapFactory.Options().apply { inScaled = false }) }
    private val inkBox = RectF(-192.5f, -133.5f, 192.5f, 133.5f)
    private val inside = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
    private val over = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
    private val neon = LinearGradient(-165f, 0f, 165f, 0f, intArrayOf(rgb(176, 38, 255), rgb(61, 90, 254), rgb(255, 43, 214)), null, Shader.TileMode.CLAMP)
    private val pale = LinearGradient(-165f, 0f, 165f, 0f, intArrayOf(rgb(238, 214, 255), rgb(217, 223, 255), rgb(255, 216, 247)), null, Shader.TileMode.CLAMP)
    private val inkPaint = Paint(Paint.FILTER_BITMAP_FLAG)

    /** Opacity from one channel (0 red, 1 green, 2 blue): [k] · channel + [add]. */
    private fun channel(which: Int, k: Float, add: Float) = ColorMatrixColorFilter(ColorMatrix(FloatArray(20).also {
        it[4] = 255f; it[9] = 255f; it[14] = 255f; it[15 + which] = k; it[19] = add * 255f
    }))

    private fun Canvas.inkLayer(z: Float, which: Int, head: Float, tail: Float, color: Shader?, alpha: Float) {
        onPlane(z) {
            translate(scene.width / 2f, scene.height / 2f); val k = scene.eye.unit; scale(k, k)
            saveLayerAlpha(inkBox, (cl(alpha) * 255f).toInt())
            inkPaint.xfermode = null; inkPaint.colorFilter = channel(which, 1f, 0f)
            drawBitmap(ink, null, inkBox, inkPaint)
            inkPaint.xfermode = inside
            inkPaint.colorFilter = channel(0, -1f / 0.05f, head / 0.05f); drawBitmap(ink, null, inkBox, inkPaint)
            if (tail > -0.06f) { inkPaint.colorFilter = channel(0, 1f / 0.05f, -tail / 0.05f); drawBitmap(ink, null, inkBox, inkPaint) }
            if (color != null) { fill.shader = color; fill.alpha = 255; fill.xfermode = over; drawRect(inkBox, fill); fill.shader = null; fill.xfermode = null }
            restore()
        }
    }

    /** A light runs along the strokes as ink does; what its end has passed is dark again. */
    fun logo(canvas: Canvas) = with(canvas) {
        if (!Story.isLogo(t)) return@with
        val x = cl((t - 0.15f) / 1.15f)
        val head = mix(-0.04f, 1.12f, x * x * (3f - 2f * x) * 0.45f + x * 0.55f)
        val tail = mix(-0.1f, 1.1f, cl((t - 1.92f) / 0.58f).pow(1.5f))
        if (head < 0f || tail > 1.05f) return@with
        inkLayer(-46f, 2, head, tail, neon, 0.75f)
        inkLayer(-14f, 2, head, tail, neon, 0.75f)
        inkLayer(0f, 1, head, tail, pale, 1f)
        // Where the light is now it is white all round.
        if (head < 1.1f) inkLayer(0f, 2, head, head - 0.09f, null, 0.85f)
        if (tail > 0f) inkLayer(0f, 2, tail + 0.12f, tail, null, 0.7f)
    }

    /** The light that has left the letters flies on as two sparks and lights the tower. */
    private fun Canvas.comet() {
        if (t < 2.27f || t > Story.LAND + 0.02f) return
        val w = scene.width / scene.density; val h = scene.height / scene.density
        val fit = Story.sceneScale(w, h) * scene.density
        val from = Story.eye(minOf(t, Story.LAND - 0.001f), scene); val to = Story.eye(Story.LAND + 0.001f, scene)
        val home = scene.spot("badge").center
        val end = FloatArray(3)
        to.see((home.x - scene.width / 2f) / scene.density, (home.y - scene.height / 2f) / scene.density - 57f * Story.ICON, Story.towerDepth(scene.stretch) + 18f * Story.ICON, end)
        val start = FloatArray(3)
        for (i in 0..1) {
            val u = (t - 2.27f - i * 0.06f) / (Story.LAND - 2.27f - i * 0.06f)
            if (u <= 0f) continue
            if (i == 0) from.see(157f, -18.5f, 0f, start) else from.see(84f, 66f, 0f, start)
            val cx = (if (i == 0) 215f else -40f) * fit; val cy = (if (i == 0) -190f else 250f) * fit
            fun place(q: Float): Pair<Float, Float> {
                val v = cl(q).let { it * it * (1.6f - 0.6f * it) }
                return (1 - v) * (1 - v) * start[0] + 2 * v * (1 - v) * cx + v * v * end[0] + scene.width / 2f to
                    (1 - v) * (1 - v) * start[1] + 2 * v * (1 - v) * cy + v * v * end[1] + scene.height / 2f
            }
            val tone = if (i == 0) rgb(255, 43, 214) else rgb(176, 38, 255)
            for (k in 56 downTo 0) {
                val q = u - 0.5f * k / 56f * u
                val f = 1f - k / 56f; val (x, y) = place(q)
                fill.color = blend(tone, Color.WHITE, f * f * f).at(0.55f * f * f)
                drawCircle(x, y, (0.8f + 5.2f * f * f) * fit, fill)
            }
            val (x, y) = place(u)
            glow(x, y, 46f * fit, rgb(200, 170, 255), 0.7f); glow(x, y, 15f * fit, Color.WHITE, 1f)
        }
    }

    companion object {
        private const val RINGS = 7
        private const val PLATE = 5
        private const val SHADE = 0.4f
        /** Depth of the pieces of the main screen, of the whole depth of the scene. */
        val DEPTHS = mapOf("card" to 24f, "tabs" to 42f, "chip" to 26f, "badge.coin" to 26f, "stats" to 18f, "status" to 12f, Story.CONNECT_BUTTON to 38f)
        private val cast = listOf("card" to 24f, "tabs" to 35f, "chip" to 18f)
    }
}
