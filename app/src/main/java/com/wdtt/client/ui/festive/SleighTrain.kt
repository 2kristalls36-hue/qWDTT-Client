package com.wdtt.client.ui.festive

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * New Year: the four tabs are one train going right, drawn large in place of the tab icons
 * and labels: a trailer of presents (home), a bullfinch on its lantern, Santa in his
 * sleigh, and two reindeer, the lead one with a red nose. The trailer is coupled to the
 * sleigh by a rigid bar; the sleigh and the reindeer are joined by reins and traces sagging
 * across the gaps between the tabs.
 *
 * Each figure is drawn twice over: in the plain colour of the tab, a silhouette with its
 * details cut out of it (planks, ribbons, belt, collar, eyes), and in its own colours. The
 * colours show only under the droplet, as the accent colour of the other tabs does, so the
 * figure takes its colours as the droplet passes over it.
 *
 * Figures are on a [WIDE] by [TALL] grid, made of parts hung on joints (a leg on its hip,
 * the hat on the head on Santa), which [TrainPose] turns and moves (see [SleighMotion]).
 */
object SleighTrain {
    const val WIDE = 36f
    const val TALL = 24f

    /** The tallest the figures are drawn. */
    val height = 46.dp

    /** At most this share of its tab is taken by a figure, the rest is the gap to the next. */
    private const val FILL = 0.88f

    /** The figures, tab by tab, and the bullfinch. */
    internal val figures: List<FigureData> by lazy {
        listOf(trailer(), sleigh(), reindeer(leads = false), reindeer(leads = true))
    }
    internal val bird: FigureData by lazy { bullfinch() }
    /** At night an owl sits there instead of the bullfinch. */
    internal val owl: FigureData by lazy { owl() }

    const val count = 4

    /**
     * Works out every shape of the train ahead of its first drawing: half a second's work for
     * a phone, done off the main thread as the app opens. What the first frame needs before
     * it is ready is worked out there and then.
     */
    fun prepare() {
        for (figure in figures + bird + owl) for (p in figure.parts) {
            p.lineShape
            p.ringShape
            p.edgeShapeRound
            p.dayShades
            p.nightShades
            p.dayLit
            p.dayShaded
            p.nightLit
            p.nightShaded
        }
        // What of the reindeer bends, cut into lines.
        for (figure in figures.drop(2)) for (p in figure.parts) {
            if ((p.joint != J.ROOT && p.joint != J.NECK && p.joint != J.SCARF) || p.stiff) continue
            for (shape in listOf(p.lineShape ?: p.path, p.ringShape, p.dayLit, p.dayShaded, p.nightLit, p.nightShaded)) shape?.let { p.soft(it) }
        }
        FirShape
        BushShape
        BareShape
    }

    /** The figure's height in a tab [width] wide, given the tallest it may be. */
    fun figureHeight(width: Float, tallest: Float): Float = minOf(tallest, width * FILL * TALL / WIDE)

    /**
     * Where the figures stand, pixels from the top of a bar [barWidth] by [barHeight] with
     * the tabs [padX], [padY] inside it: the snow there comes up to the runners and hooves,
     * a little over their bottoms.
     */
    fun groundIn(barWidth: Float, barHeight: Float, padX: Float, padY: Float, tallest: Float): Float {
        val slot = (barWidth - 2f * padX) / count
        val tabHeight = barHeight - 2f * padY
        val tall = figureHeight(slot, tallest)
        return padY + (tabHeight - tall) / 2f + tall * (GROUND - 0.35f) / TALL
    }

    internal const val COUPLING_Y = 19.6f
    /** Where the coupling bar is pinned: under the front of the trailer, under the back of the sleigh. */
    internal val TOW = Offset(28.9f, COUPLING_Y)
    internal val TOWED = Offset(4.6f, COUPLING_Y)
    internal const val REINS_Y = 12f
    /** Where the bullfinch sits on the trailer (its feet on the lantern's arm), grid units. */
    internal val PERCH = Offset(31.75f, 7f)
    /** Where the reins leave Santa's mitten, in the hand's own place. */
    internal val MITTEN = Offset(20.1f, 11.5f)
    /** Where the traces fasten to the front of the sleigh. */
    internal val HITCH = Offset(28.05f, 16.35f)
    /** On a reindeer: the ring on its girth the trace from behind comes to, where the one ahead leaves its collar. */
    internal val TUG = Offset(16.82f, 13.3f)
    internal val COLLAR = Offset(26.75f, 12.35f)
    /** The ring on its pad the reins run through, and the ring of its bridle (on its head). */
    internal val TERRET = Offset(16.8f, 9.35f)
    internal val BIT = Offset(30.1f, 6.2f)
    /** How wide the traces and the reins are, and the dark edge along them, grid units. */
    internal const val TRACE_WIDE = 0.34f
    internal const val REIN_WIDE = 0.22f
    internal const val ROPE_EDGE = 0.08f
    /** How large the rings are the traces are made fast to, and those the reins go through. */
    internal const val RING = 0.46f
    internal const val SMALL_RING = 0.34f
    /** Where Santa lays the reins down: over the post on the side of the sleigh. */
    internal val REINS_LAID = Offset(20.25f, 13.05f)
    /** The ground under the runners and hooves. */
    internal const val GROUND = 22.6f
}

/** Joints of the figures: each figure uses its own ones of these. A parent comes first. */
internal object J {
    const val ROOT = 0
    // The trailer.
    const val LANTERN = 1
    // The sleigh.
    const val SANTA = 1
    const val HEAD = 2
    const val HAT = 3
    const val HAT_TIP = 4
    const val ARM = 5
    const val SANTA_EYE = 6
    const val HAND = 7
    const val CLOCK = 8
    /** The fingers over the reins, while he holds them. */
    const val GRIP = 9
    // A reindeer.
    const val NECK = 1
    const val DEER_HEAD = 2
    const val EAR = 3
    const val EYE = 4
    const val PUPIL = 5
    const val TAIL = 6
    const val HIND_FAR = 7
    const val HOCK_FAR = 8
    const val HIND_NEAR = 9
    const val HOCK_NEAR = 10
    const val FORE_FAR = 11
    const val KNEE_FAR = 12
    const val FORE_NEAR = 13
    const val KNEE_NEAR = 14
    const val SCARF = 15
    const val FETLOCK_HIND_FAR = 16
    const val FETLOCK_FORE_FAR = 17
    const val FETLOCK_HIND_NEAR = 18
    const val FETLOCK_FORE_NEAR = 19
    // The bullfinch.
    const val BIRD_HEAD = 1
    const val BIRD_WING = 2
    const val BIRD_TAIL = 3
    const val BIRD_EYE = 4
    const val BIRD_LEGS = 5

    const val COUNT = 20
}

/**
 * Where everything of the train is just now: for each figure (the tabs, then the bird as
 * [BIRD]) each joint's turn (degrees, clockwise), shift (grid units) and stretch; how fast
 * the train goes and how far it has gone; the reins, the bird's flight.
 */
class TrainPose {
    internal val joints = Array(FIGURES) { FloatArray(J.COUNT * 5) }

    /** 0 standing, 1 at full speed. */
    var speed = 0f
    /** How far the train has gone, in tab widths (the trees and the wind go by with it). */
    var distance = 0f
    /** Seconds, for the snow thrown up behind and the wind. */
    var time = 0f
    /** How Santa holds the reins: 1 slack, 0 taut. */
    var reinSlack = 1f
    /**
     * The reins from Santa's mitten to the ring on the first reindeer's pad: how far each of
     * [REIN_NODES] points spread along them is below the straight line between the two, grid
     * units (see [Reins]).
     */
    val rein = FloatArray(REIN_NODES)
    /**
     * How a reindeer's back is bent: more than 0, the loin rounded and the rump drawn under
     * it (gathered in the air); less, stretched out behind (pushing off). By figure.
     */
    val tuck = FloatArray(FIGURES)
    /** The wave running along the ends of the lead reindeer's scarf: how high (grid units), and where it is. */
    var scarfWave = 0f
    var scarfPhase = 0f
    /** How brightly the lead reindeer's nose glows, 0..1 more than usual. */
    var noseGlow = 0f
    /** How much the figures are in their colours outside the droplet (all of them, going). */
    var colour = 0f
    /** Santa's big clock is out (it is drawn only then). */
    var clock = 0f
    /** The reins lie on the side of the sleigh instead of in Santa's mitten. */
    var reinsLaid = 0f
    /** Snow thrown up by the hooves and runners: figure, place (grid units), size, age 0..1. */
    internal val dustFigure = IntArray(MAX_DUST) { -1 }
    internal val dustX = FloatArray(MAX_DUST)
    internal val dustY = FloatArray(MAX_DUST)
    internal val dustSize = FloatArray(MAX_DUST)
    internal val dustAge = FloatArray(MAX_DUST)
    /** The bullfinch: its feet in the trailer's grid units, its size, which way it faces. */
    var birdX = SleighTrain.PERCH.x
    var birdY = SleighTrain.PERCH.y
    var birdScale = 1f
    var birdFacing = 1f
    var birdAlpha = 1f

    init {
        rest()
    }

    /** Everything as at rest. */
    fun rest() {
        for (f in joints) for (j in 0 until J.COUNT) {
            f[j * 5] = 0f
            f[j * 5 + 1] = 0f
            f[j * 5 + 2] = 0f
            f[j * 5 + 3] = 1f
            f[j * 5 + 4] = 1f
        }
        speed = 0f
        reinSlack = 1f
        Reins.hang(1f, rein)
        tuck.fill(0f)
        scarfWave = 0f
        noseGlow = 0f
        colour = 0f
        clock = 0f
        reinsLaid = 0f
        dustFigure.fill(-1)
        birdX = SleighTrain.PERCH.x
        birdY = SleighTrain.PERCH.y
        birdScale = 1f
        birdFacing = 1f
        birdAlpha = 1f
    }

    internal fun set(figure: Int, joint: Int, turn: Float = 0f, dx: Float = 0f, dy: Float = 0f, sx: Float = 1f, sy: Float = 1f) {
        val f = joints[figure]
        val k = joint * 5
        f[k] = turn
        f[k + 1] = dx
        f[k + 2] = dy
        f[k + 3] = sx
        f[k + 4] = sy
    }

    internal fun add(figure: Int, joint: Int, turn: Float = 0f, dx: Float = 0f, dy: Float = 0f) {
        val f = joints[figure]
        val k = joint * 5
        f[k] += turn
        f[k + 1] += dx
        f[k + 2] += dy
    }

    companion object {
        const val BIRD = 4
        internal const val FIGURES = 5
        internal const val MAX_DUST = 96
        const val REIN_NODES = 15
        /** At rest, for the still pictures. */
        val Rest = TrainPose()
    }
}

/** How a part shows in the silhouette. */
internal enum class Mono {
    /** Filled with the plain colour. */
    Fill,
    /** Cut out of what is under it. */
    Cut,
    /** Not there: only a colour detail. */
    Skip,
    /** In its own colour even so (the red nose). */
    Own,
}

/**
 * One part: its [path] filled (or stroked [stroke] wide) with [color]; [gap] wide around it
 * the parts under it are cut away in the silhouette, and outlined in a darker shade in
 * colour, so it stands apart from them; [outline] wide around it a dark edge in both (so it
 * stands apart from the snow it is on). It moves with [joint].
 */
internal class Part(
    val path: Path,
    val color: Color?,
    val mono: Mono,
    val stroke: Float,
    val gap: Float,
    val dash: Float,
    val joint: Int,
    val outline: Float = 0f,
    /** A light (the lantern, the bulbs, the red nose, an owl's eyes): bright at night too. */
    val lit: Boolean = false,
    /**
     * Parts of one limb (a leg's segments): drawn as one piece, outlined round the whole of
     * it and not at each joint, without light and shade of their own (they would mark the
     * joints like a wooden toy's).
     */
    val group: Int = -1,
    /** In a group, but with light and shade of its own all the same (a reindeer's body). */
    val edges: Boolean = false,
    /**
     * The shape its light and shade are taken from, when not its own: where a part is set
     * into another (a neck into the body) its edge there is not an edge and gets none.
     */
    val edgeShape: Path? = null,
    /** Drawn after the ropes, over them: the fingers round the reins, the front of a ring. */
    val over: Boolean = false,
    /** Without light and shade of its own: small things in one part (dots, berries), snow. */
    val flat: Boolean = false,
) {
    /** Its colour by moonlight. */
    val nightColor: Color? by lazy { color?.let { if (lit) it else moon(it) } }

    /** The shades of its colour round it and on it, by day and by night: worked out once, not at every drawing. */
    val dayShades by lazy { Shades(color ?: Color.Black) }
    val nightShades by lazy { Shades(nightColor ?: Color.Black) }

    /** The line itself, the ring round the part and its dark edge as shapes to fill: a stroke is worked out anew each time it is drawn, a shape is not. */
    val lineShape: Path? by lazy { if (stroke > 0f && dash <= 0f) path.stroked(stroke) else null }
    val ringShape: Path? by lazy { if (gap > 0f) path.stroked(stroke + 2f * gap, whole = stroke <= 0f) else null }
    val edgeShapeRound: Path? by lazy { if (outline > 0f) path.stroked(stroke + 2f * outline, whole = stroke <= 0f) else null }

    /**
     * The edges of the part the light falls on and the side away from it, by day (the sun
     * up on the left) and by night (the moon up on the right): the part less itself moved
     * a little away from the light, or towards it. Only for parts large enough to show them.
     */
    val dayLit: Path? by lazy { edge(LIGHT_X, LIGHT_Y) }
    val dayShaded: Path? by lazy { edge(-SHADE_X, -SHADE_Y) }
    val nightLit: Path? by lazy { edge(-LIGHT_X, LIGHT_Y) }
    val nightShaded: Path? by lazy { edge(SHADE_X, -SHADE_Y) }

    /** Its shapes as they are bent: worked out once as lines (see [Soft]). */
    private val softs = java.util.concurrent.ConcurrentHashMap<Path, Soft>()
    fun soft(shape: Path): Soft = softs.getOrPut(shape) { Soft(shape) }

    /** On the trunk, but in front of where it bends (the collar, the bells): it stays as it is. */
    val stiff: Boolean by lazy { joint == J.ROOT && path.getBounds().left - stroke - gap >= Bend.LOIN }

    /** [shape] (one of its own) as [bend] has it now. */
    fun bent(shape: Path, bend: Bend?): Path = if (bend == null || !bend.bends(joint) || stiff) shape else soft(shape).at(bend, joint)

    private fun edge(dx: Float, dy: Float): Path? {
        if (flat || stroke > 0f || color == null || mono == Mono.Cut || lit || (group >= 0 && !edges)) return null
        val b = path.getBounds()
        if (b.width < 1.4f && b.height < 1.4f) return null
        val base = edgeShape ?: path
        val moved = Path().apply { addPath(base, Offset(dx, dy)) }
        val band = Path().apply { op(base, moved, androidx.compose.ui.graphics.PathOperation.Difference) }
        return if (edgeShape == null) band else Path().apply { op(band, path, androidx.compose.ui.graphics.PathOperation.Intersect) }
    }
}

/** How far the lit edge reaches in from the side of the light, and the shaded one from the other side, grid units. */
private const val LIGHT_X = 0.32f
private const val LIGHT_Y = 0.28f
private const val SHADE_X = 0.42f
private const val SHADE_Y = 0.36f

/**
 * How a reindeer's body, neck and scarf are bent just now. A trunk in one piece on a pin and
 * a neck on another look like a puppet's: so their shapes themselves are bent, the loin as
 * the legs gather and push, the neck along its length, the scarf in a wave.
 */
internal class Bend {
    private var tuck = 0f
    private var neck = 0f
    private var wave = 0f
    private var phase = 0f
    /** Bumped when the bend changes. */
    var version = 0
        private set

    /** From [pose], of figure [f]. */
    fun take(pose: TrainPose, f: Int) {
        val t = pose.tuck[f]
        val n = pose.joints[f][J.NECK * 5] * (PI / 180.0).toFloat()
        val w = pose.scarfWave
        if (t == tuck && n == neck && w == wave && (w == 0f || pose.scarfPhase == phase)) return
        tuck = t
        neck = n
        wave = w
        phase = pose.scarfPhase
        version++
    }

    /** Whether what hangs on [joint] is bent now. */
    fun bends(joint: Int) = when (joint) {
        J.ROOT -> tuck != 0f
        J.NECK -> neck != 0f
        J.SCARF -> wave != 0f
        else -> false
    }

    /** Where the point [p] ([at], [at]+1) of what hangs on [joint] goes, into [out]. */
    fun apply(joint: Int, p: FloatArray, at: Int, out: FloatArray) {
        val x = p[at]
        val y = p[at + 1]
        out[0] = x
        out[1] = y
        when (joint) {
            J.ROOT -> {
                out[0] = x + spineX(x, tuck)
                out[1] = y + spineY(x, tuck)
            }
            J.NECK -> {
                // The joint turns all of it by the whole angle: at its foot it stays with the
                // body, further up it comes to the whole of the turn.
                val w = ((NECK_FOOT - y) / (NECK_FOOT - NECK_TOP)).coerceIn(0f, 1f)
                val a = -neck * (1f - w * w * (3f - 2f * w))
                val c = cos(a)
                val s = sin(a)
                val dx = x - NECK_X
                val dy = y - NECK_Y
                out[0] = NECK_X + c * dx - s * dy
                out[1] = NECK_Y + s * dx + c * dy
            }
            J.SCARF -> {
                val d = (SCARF_X - x).coerceAtLeast(0f)
                out[1] = y + wave * min(1f, d / 3f) * sin(d * 1.55f - phase)
            }
        }
    }

    companion object {
        /** The back bends behind here; the chest does not. */
        const val LOIN = 18.5f
        private const val NECK_X = 23f
        private const val NECK_Y = 10f
        private const val NECK_FOOT = 12.6f
        private const val NECK_TOP = 6.4f
        private const val SCARF_X = 23.7f

        /** How far a point of the trunk at [x] is moved by a [tuck]: down (up) and forward (back), the more the further behind. */
        fun spineY(x: Float, tuck: Float): Float {
            val q = ((LOIN - x) / 8f).coerceAtLeast(0f)
            return tuck * q * q
        }
        fun spineX(x: Float, tuck: Float): Float {
            val q = ((LOIN - x) / 8f).coerceAtLeast(0f)
            return 0.45f * tuck * q * q
        }
        /** How the back is turned there, degrees. */
        fun spineTurn(x: Float, tuck: Float): Float =
            kotlin.math.atan(-tuck * (LOIN - x).coerceAtLeast(0f) / 32f) * (180.0 / PI).toFloat()
    }
}

/** A shape cut into short lines, to be bent (see [Bend]). */
internal class Soft(private val source: Path) {
    /** The points of each line round it (x, y, …), and whether it is closed. */
    private val lines = ArrayList<FloatArray>()
    private val closed = ArrayList<Boolean>()
    private val bent = Path()
    private var version = -1
    private val spot = FloatArray(2)

    init {
        // In a large scale: a path is measured to a fraction of its own unit.
        val big = 64f
        val large = android.graphics.Path(source.asAndroidPath()).apply {
            transform(android.graphics.Matrix().apply { setScale(big, big) })
        }
        val measure = android.graphics.PathMeasure(large, false)
        do {
            val length = measure.length
            if (length <= 0f) continue
            val n = kotlin.math.ceil(length / (STEP * big)).toInt().coerceAtLeast(2)
            val p = FloatArray((n + 1) * 2)
            for (k in 0..n) {
                measure.getPosTan(length * k / n, spot, null)
                p[k * 2] = spot[0] / big
                p[k * 2 + 1] = spot[1] / big
            }
            lines += thinned(p)
            closed += measure.isClosed
        } while (measure.nextContour())
    }

    /** The shape bent as [bend] is now, as what hangs on [joint]. */
    fun at(bend: Bend, joint: Int): Path {
        if (version == bend.version) return bent
        version = bend.version
        bent.reset()
        bent.fillType = source.fillType
        for ((i, p) in lines.withIndex()) {
            for (k in p.indices step 2) {
                bend.apply(joint, p, k, spot)
                if (k == 0) bent.moveTo(spot[0], spot[1]) else bent.lineTo(spot[0], spot[1])
            }
            if (closed[i]) bent.close()
        }
        return bent
    }

    private companion object {
        /** How long the lines are, grid units, and how far off the curve they may be. */
        const val STEP = 0.1f
        const val OFF = 0.02f

        /** [p] without the points that lie on a straight line between others (none longer than about a unit, so it can bend). */
        fun thinned(p: FloatArray): FloatArray {
            val n = p.size / 2
            val out = ArrayList<Float>()
            var from = 0
            out += p[0]
            out += p[1]
            while (from < n - 1) {
                var to = from + 1
                while (to + 1 < n && to + 1 - from <= 12 && straight(p, from, to + 1)) to++
                out += p[to * 2]
                out += p[to * 2 + 1]
                from = to
            }
            return out.toFloatArray()
        }

        fun straight(p: FloatArray, a: Int, b: Int): Boolean {
            val x0 = p[a * 2]
            val y0 = p[a * 2 + 1]
            val dx = p[b * 2] - x0
            val dy = p[b * 2 + 1] - y0
            val l = kotlin.math.hypot(dx, dy)
            if (l < 1e-5f) return false
            for (k in a + 1 until b) {
                if (kotlin.math.abs((p[k * 2] - x0) * dy - (p[k * 2 + 1] - y0) * dx) / l > OFF) return false
            }
            return true
        }
    }
}

/** What a part's colour gives: the ring round it, its dark edge, the side away from the light. */
internal class Shades(c: Color) {
    val ring = c.shade(0.45f)
    val edge = c.shade(0.55f)
    val dark = c.shade(0.32f)
}

/** The shape a stroke [width] wide along this path covers, its ends and corners round, in as few lines as it takes; [whole] with what is inside the path (a part's ring lies under it). */
private fun Path.stroked(width: Float, whole: Boolean = false): Path {
    // In a large scale: the curves are cut into pieces a fraction of a unit long.
    val big = 64f
    val m = android.graphics.Matrix().apply { setScale(big, big) }
    val from = android.graphics.Path(asAndroidPath()).apply { transform(m) }
    val to = android.graphics.Path()
    android.graphics.Paint().apply {
        style = android.graphics.Paint.Style.STROKE
        strokeWidth = width * big
        strokeCap = android.graphics.Paint.Cap.ROUND
        strokeJoin = android.graphics.Paint.Join.ROUND
    }.getFillPath(from, to)
    val plain = android.graphics.Path()
    if (plain.op(to, if (whole) from else to, android.graphics.Path.Op.UNION)) to.set(plain)
    m.setScale(1f / big, 1f / big)
    to.transform(m)
    return to.asComposePath()
}

/** A figure: its parts in drawing order and its joints (pivot, parent). */
internal class FigureData(
    val parts: Array<Part>,
    val pivotX: FloatArray,
    val pivotY: FloatArray,
    val parent: IntArray,
)

private val Gold = Color(0xFFE6B740)
private val GoldDeep = Color(0xFFB98A2C)
private val Iron = Color(0xFF555B66)
private val Wood = Color(0xFFA0683A)
private val WoodDark = Color(0xFF5E3A1C)
private val SleighRed = Color(0xFFC8232C)
private val SleighRedDeep = Color(0xFF8E1A21)
private val CoatRed = Color(0xFFE23A3F)
private val Fur = Color(0xFFF8F5EF)
private val Skin = Color(0xFFF3C7A5)
private val Rosy = Color(0xFFEA8C86)
private val Belt = Color(0xFF29221F)
private val Mitten = Color(0xFF2E8B57)
private val ClockFace = Color(0xFFFFF4DC)
/**
 * How far behind the near hind leg the far one stands, grid units: a little, so it shows
 * beside it without sticking out behind the rump.
 */
internal const val FAR_HIND = -0.8f
/** How far in front of the near foreleg the far one stands, and where the near hooves are, grid units. */
internal const val FAR_FORE = 1.2f
internal const val FORE_HOOF = 24f
internal const val HIND_HOOF = 11.65f

/** The drift going by under the train: its shade by day, its top and shade by moonlight. */
private val GroundShade = Color(0xFFA3B6D3)
private val NightGroundTop = Color(0xFFCFDCF5)
private val NightGroundShade = Color(0xFF7890BE)
private val ClockInk = Color(0xFF2A1C14)
private val Burlap = Color(0xFFAF8452)
private val Twine = Color(0xFFDDB86E)
private val Leather = Color(0xFF8A4E2B)
private val Deer = Color(0xFFA56C42)
private val DeerDeep = Color(0xFF7C4E2F)
private val DeerLight = Color(0xFFDDBF97)
private val Cream = Color(0xFFF2E8D6)
private val Antler = Color(0xFFE3CB9F)
private val Hoof = Color(0xFF3A2418)
private val Eye = Color(0xFF1C120C)
private val Harness = Color(0xFFC62828)
private val Lamp = Color(0xFFFFD66B)
private val Flame = Color(0xFFFF9A3C)
private val Silver = Color(0xFFE6EBF2)
private val PresentGreen = Color(0xFF2E9E5B)
private val PresentBlue = Color(0xFF3D7BE0)
private val PresentGold = Color(0xFFF2C14E)
private val Teddy = Color(0xFFB98149)
private val Holly = Color(0xFF2F8A4A)
private val Tartan = Color(0xFF2F7D4F)
private val Fir = Color(0xFF2F6E4A)
private val FirTrunk = Color(0xFF6B4A2E)
private val BirdGrey = Color(0xFF8C95A3)
private val BirdRed = Color(0xFFE8553D)
private val BirdBlack = Color(0xFF24272D)
private val Bulbs = listOf(CandyRed, Color(0xFFFFD54F), Color(0xFF43C46A), Color(0xFF4FA3FF))
private val OwlBrown = Color(0xFF8A6A4C)
private val OwlLight = Color(0xFFE2CFAE)
private val OwlDark = Color(0xFF4A3628)
private val OwlIris = Color(0xFFFFB02E)
private val OwlBeak = Color(0xFF3A2A20)

private fun Color.shade(f: Float) = lerp(this, Color.Black, f)
private fun Color.tint(f: Float) = lerp(this, Color.White, f)

private class Figure {
    val parts = ArrayList<Part>()
    val pivotX = FloatArray(J.COUNT)
    val pivotY = FloatArray(J.COUNT)
    val parent = IntArray(J.COUNT) { -1 }
    private var at = J.ROOT

    fun root(px: Float, py: Float) {
        pivotX[J.ROOT] = px
        pivotY[J.ROOT] = py
    }

    /** The parts made in [body] hang on joint [id], turning about ([px], [py]). */
    fun joint(id: Int, px: Float, py: Float, body: Figure.() -> Unit) {
        require(id > at) { "a joint comes after its parent" }
        pivotX[id] = px
        pivotY[id] = py
        parent[id] = at
        val was = at
        at = id
        body()
        at = was
    }

    private var groupNow = -1
    private var overNow = false

    /** The parts made in [body] go over the ropes (see [Part.over]). */
    fun over(body: Figure.() -> Unit) {
        val was = overNow
        overNow = true
        body()
        overNow = was
    }

    /** The parts made in [body] are one limb (see [Part.group]). */
    fun group(id: Int, body: Figure.() -> Unit) {
        val was = groupNow
        groupNow = id
        body()
        groupNow = was
    }

    fun fill(color: Color?, mono: Mono = Mono.Fill, gap: Float = 0f, outline: Float = 0f, lit: Boolean = false, edges: Boolean = false, edgeShape: (Path.() -> Unit)? = null, flat: Boolean = false, body: Path.() -> Unit) {
        parts += Part(Path().apply(body), color, mono, 0f, gap, 0f, at, outline, lit, groupNow, edges, edgeShape?.let { Path().apply(it) }, overNow, flat)
    }

    fun line(color: Color?, width: Float, mono: Mono = Mono.Fill, gap: Float = 0f, dash: Float = 0f, body: Path.() -> Unit) {
        parts += Part(Path().apply(body), color, mono, width, gap, dash, at, group = groupNow, over = overNow)
    }

    fun build() = FigureData(parts.toTypedArray(), pivotX, pivotY, parent)
}

private fun figure(body: Figure.() -> Unit): FigureData = Figure().apply(body).build()

/**
 * A curve through the points [p] (x, y, …) that thins from [w0] across at the first to [w1]
 * at the last, its end round.
 */
private fun horn(w0: Float, w1: Float, vararg p: Float): Path {
    val n = p.size / 2
    val steps = 8 * (n - 1)
    val xs = FloatArray(steps + 1)
    val ys = FloatArray(steps + 1)
    fun at(i: Int, k: Int) = p[i.coerceIn(0, n - 1) * 2 + k]
    for (s in 0..steps) {
        val i = (s / 8).coerceAtMost(n - 2)
        val t = s / 8f - i
        for (k in 0..1) {
            val a = at(i - 1, k)
            val b = at(i, k)
            val c = at(i + 1, k)
            val d = at(i + 2, k)
            val v = 0.5f * (2f * b + (c - a) * t + (2f * a - 5f * b + 4f * c - d) * t * t + (3f * b - a - 3f * c + d) * t * t * t)
            if (k == 0) xs[s] = v else ys[s] = v
        }
    }
    val path = Path()
    // One side out to the tip, the other back.
    for (side in 0..1) for (q in 0..steps) {
        val s = if (side == 0) q else steps - q
        val dx = xs[(s + 1).coerceAtMost(steps)] - xs[(s - 1).coerceAtLeast(0)]
        val dy = ys[(s + 1).coerceAtMost(steps)] - ys[(s - 1).coerceAtLeast(0)]
        val l = kotlin.math.hypot(dx, dy).coerceAtLeast(1e-4f)
        val h = (w0 + (w1 - w0) * s / steps) / 2f * (if (side == 0) 1f else -1f)
        val x = xs[s] - dy / l * h
        val y = ys[s] + dx / l * h
        if (side == 0 && q == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    val tip = Path().apply { circle(xs[steps], ys[steps], w1 / 2f) }
    return Path().apply { op(path, tip, androidx.compose.ui.graphics.PathOperation.Union) }
}

/**
 * A reindeer's antler growing at ([x], [y]): the beam sweeps back and up and comes forward
 * at its end, a tine over the brow, two along the beam, one behind. [lean] degrees forward.
 */
private fun Path.antler(x: Float, y: Float, lean: Float, size: Float) {
    val a = lean * PI.toFloat() / 180f
    val c = kotlin.math.cos(a) * size
    val s = sin(a) * size
    fun horned(w0: Float, w1: Float, vararg p: Float) {
        val q = FloatArray(p.size)
        for (i in p.indices step 2) {
            q[i] = x + p[i] * c - p[i + 1] * s
            q[i + 1] = y + p[i] * s + p[i + 1] * c
        }
        op(this, horn(w0 * size, w1 * size, *q), androidx.compose.ui.graphics.PathOperation.Union)
    }
    horned(0.82f, 0.36f, 0.05f, 0.15f, -0.75f, -1.15f, -2.35f, -1.95f, -3.75f, -2.75f, -4.45f, -4.1f, -4.05f, -5.5f)
    horned(0.6f, 0.3f, -0.1f, -0.4f, 0.45f, -1.35f, 1.35f, -1.85f)
    horned(0.56f, 0.3f, -1.35f, -1.45f, -1.15f, -2.7f, -0.45f, -3.55f)
    horned(0.52f, 0.3f, -3.05f, -2.3f, -3f, -3.6f, -2.35f, -4.55f)
    horned(0.46f, 0.28f, -4.05f, -3.05f, -4.9f, -3.3f, -5.45f, -3.95f)
}

/** The reindeer's trunk, from the rump over the withers to the chest and back along the belly. */
private fun Path.deerBody() {
    moveTo(10.6f, 9.75f)
    cubicTo(12.9f, 9.45f, 15.2f, 10.25f, 17.4f, 10.05f)
    cubicTo(18.9f, 9.9f, 19.9f, 9.1f, 21.2f, 8.85f)
    cubicTo(23.5f, 8.5f, 25.7f, 9.8f, 26.2f, 11.9f)
    cubicTo(26.5f, 13.4f, 25.8f, 14.7f, 24.3f, 15.1f)
    cubicTo(22.5f, 15.5f, 20.5f, 15.3f, 18.7f, 14.85f)
    cubicTo(16.8f, 14.35f, 15.1f, 13.7f, 13.9f, 13.3f)
    cubicTo(13.3f, 14.1f, 12.3f, 14.7f, 11.2f, 14.6f)
    cubicTo(9.6f, 14.45f, 8.6f, 13.2f, 8.5f, 11.8f)
    cubicTo(8.45f, 10.6f, 9.3f, 9.9f, 10.6f, 9.75f)
    close()
}

/** A reindeer's head, facing right (grid units of its figure). */
private fun Path.deerHead() {
    moveTo(24.8f, 4.8f)
    // The back of the skull over to the forehead.
    cubicTo(24.8f, 3.5f, 25.9f, 2.75f, 27.1f, 2.8f)
    cubicTo(28.1f, 2.85f, 28.7f, 3.25f, 29.3f, 3.65f)
    // The bridge of the nose, gently down to the muzzle.
    cubicTo(30.1f, 4.1f, 31.1f, 4.2f, 31.9f, 4.55f)
    // The blunt muzzle and the chin.
    cubicTo(32.9f, 5f, 33f, 6.2f, 32.2f, 6.75f)
    cubicTo(31.5f, 7.25f, 30.5f, 7.2f, 29.7f, 7f)
    // The round cheek, back into the throat and up to the poll.
    cubicTo(28.8f, 7.1f, 28f, 7.35f, 27.1f, 7f)
    cubicTo(25.8f, 6.6f, 24.8f, 5.9f, 24.8f, 4.8f)
    close()
}

private fun Path.rect(x: Float, y: Float, w: Float, h: Float) = addRect(Rect(x, y, x + w, y + h))
private fun Path.round(x: Float, y: Float, w: Float, h: Float, r: Float) =
    addRoundRect(RoundRect(x, y, x + w, y + h, CornerRadius(r)))
private fun Path.circle(cx: Float, cy: Float, r: Float) = addOval(Rect(cx - r, cy - r, cx + r, cy + r))
private fun Path.oval(cx: Float, cy: Float, rx: Float, ry: Float) = addOval(Rect(cx - rx, cy - ry, cx + rx, cy + ry))
private fun Path.poly(vararg p: Float) {
    moveTo(p[0], p[1])
    for (i in 2 until p.size step 2) lineTo(p[i], p[i + 1])
    close()
}
private fun Path.seg(x0: Float, y0: Float, x1: Float, y1: Float) {
    moveTo(x0, y0)
    lineTo(x1, y1)
}
/** A five-pointed star of radius [r] at ([cx], [cy]). */
private fun Path.star(cx: Float, cy: Float, r: Float) {
    for (k in 0 until 10) {
        val a = -PI / 2 + k * PI / 5
        val rr = if (k % 2 == 0) r else r * 0.45f
        val x = cx + (cos(a) * rr).toFloat()
        val y = cy + (sin(a) * rr).toFloat()
        if (k == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

/** The points of a smooth curve through [p] (x, y, …), eight to each stretch, and the way it goes at each. */
private class Curve(vararg p: Float) {
    val steps: Int
    val x: FloatArray
    val y: FloatArray

    init {
        val n = p.size / 2
        steps = 8 * (n - 1)
        x = FloatArray(steps + 1)
        y = FloatArray(steps + 1)
        fun at(i: Int, k: Int) = p[i.coerceIn(0, n - 1) * 2 + k]
        for (s in 0..steps) {
            val i = (s / 8).coerceAtMost(n - 2)
            val t = s / 8f - i
            for (k in 0..1) {
                val a = at(i - 1, k)
                val b = at(i, k)
                val c = at(i + 1, k)
                val d = at(i + 2, k)
                val v = 0.5f * (2f * b + (c - a) * t + (2f * a - 5f * b + 4f * c - d) * t * t + (3f * b - a - 3f * c + d) * t * t * t)
                if (k == 0) x[s] = v else y[s] = v
            }
        }
    }

    /** The point [off] to the side of point [s] (to the left of the way it goes). */
    fun beside(s: Int, off: Float): Offset {
        val i = s.coerceIn(0, steps)
        val dx = x[(i + 1).coerceAtMost(steps)] - x[(i - 1).coerceAtLeast(0)]
        val dy = y[(i + 1).coerceAtMost(steps)] - y[(i - 1).coerceAtLeast(0)]
        val l = kotlin.math.hypot(dx, dy).coerceAtLeast(1e-4f)
        return Offset(x[i] + dy / l * off, y[i] - dx / l * off)
    }
}

/** The shape of a curve [width] across along it (given how far along, 0 to 1); its ends round. */
private fun stem(vararg p: Float, width: (Float) -> Float): Path {
    val c = Curve(*p)
    val body = Path()
    for (side in 0..1) for (q in 0..c.steps) {
        val s = if (side == 0) q else c.steps - q
        val at = c.beside(s, width(s / c.steps.toFloat()) / 2f * (if (side == 0) 1f else -1f))
        if (side == 0 && q == 0) body.moveTo(at.x, at.y) else body.lineTo(at.x, at.y)
    }
    body.close()
    for (s in intArrayOf(0, c.steps)) {
        val end = Path().apply { circle(c.x[s], c.y[s], width(s / c.steps.toFloat()) / 2f) }
        body.op(body, end, androidx.compose.ui.graphics.PathOperation.Union)
    }
    return body
}

/** Slanting stripes across a curve [width] wide, [every] steps apart, each [wide] steps. */
private fun Path.stripes(c: Curve, width: Float, every: Int, wide: Int, slant: Int) {
    var s = 0
    while (s + wide + slant <= c.steps) {
        val a = c.beside(s, width / 2f)
        val b = c.beside(s + wide, width / 2f)
        val d = c.beside(s + wide + slant, -width / 2f)
        val e = c.beside(s + slant, -width / 2f)
        poly(a.x, a.y, b.x, b.y, d.x, d.y, e.x, e.y)
        s += every
    }
}

/** One soft shape of round tufts at [p] (x, y, radius, …): fur. */
private fun Path.tufts(vararg p: Float) {
    for (i in p.indices step 3) op(this, Path().apply { circle(p[i], p[i + 1], p[i + 2]) }, androidx.compose.ui.graphics.PathOperation.Union)
}

/** Snow lying from [x0] to [x1] with its top at [y], [thick] deep, its lower edge hanging in soft drops. */
private fun Path.snow(x0: Float, x1: Float, y: Float, thick: Float) {
    val w = x1 - x0
    val n = max(2, (w / 1.5f).toInt())
    val step = w / n
    moveTo(x0, y + thick * 0.55f)
    cubicTo(x0, y, x0 + 0.3f, y - 0.05f, x0 + min(0.9f, w * 0.2f), y - 0.1f)
    lineTo(x1 - min(0.9f, w * 0.2f), y - 0.1f)
    cubicTo(x1 - 0.3f, y - 0.05f, x1, y, x1, y + thick * 0.55f)
    for (k in 0 until n) {
        val a = x1 - k * step
        val deep = thick * (0.75f + 0.75f * hash01(17, k * 3 + (w * 10f).toInt()))
        cubicTo(a - step * 0.12f, y + deep * 1.25f, a - step * 0.62f, y + deep * 1.25f, a - step * 0.7f, y + thick * 0.5f)
        quadraticTo(a - step * 0.86f, y + thick * 0.3f, a - step, y + thick * 0.55f)
    }
    close()
}

/** A garland of fir along swags from ([x0], [y]), [n] of them [step] wide and [drop] deep: the bough and its needles. */
private fun Figure.garland(x0: Float, y: Float, step: Float, n: Int, drop: Float, rise: Float = 0f) {
    fun px(t: Float) = x0 + t * step
    fun py(t: Float): Float {
        val u = t - floor(t)
        return y + rise * t / n + 4f * drop * u * (1f - u)
    }
    line(Holly.shade(0.35f), 0.42f, Mono.Skip) {
        for (k in 0..n * 10) {
            val t = k / 10f
            if (k == 0) moveTo(px(t), py(t)) else lineTo(px(t), py(t))
        }
    }
    for (layer in 0..1) fill(if (layer == 0) Holly else Holly.tint(0.25f), Mono.Skip, flat = true) {
        for (k in 0 until n * 10) {
            val t = (k + 0.25f + 0.5f * layer) / 10f
            val cx = px(t)
            val cy = py(t)
            val lean = 0.24f * (if (k % 2 == 0) 1f else -1f)
            // A needle: broad at the twig, to a blunt tip.
            if (layer == 0) poly(cx - 0.12f, cy, cx + 0.12f, cy, cx + lean + 0.06f, cy + 0.54f, cx + lean - 0.06f, cy + 0.54f)
            else poly(cx - 0.12f, cy, cx + 0.12f, cy, cx - lean + 0.06f, cy - 0.42f, cx - lean - 0.06f, cy - 0.42f)
        }
    }
}

/** A ribbon's bow with its knot at ([x], [y]), its loops [s] large: the loops with their hollows, two tails. */
private fun Figure.bow(x: Float, y: Float, s: Float, color: Color) {
    for (side in floatArrayOf(-1f, 1f)) {
        fill(color.shade(0.14f), gap = 0.12f) {
            moveTo(x, y - 0.1f * s)
            cubicTo(x + side * 0.55f * s, y + 0.15f * s, x + side * 0.85f * s, y + 0.55f * s, x + side * 1.3f * s, y + 0.95f * s)
            lineTo(x + side * 0.88f * s, y + 0.93f * s)
            lineTo(x + side * 0.72f * s, y + 1.3f * s)
            cubicTo(x + side * 0.5f * s, y + 0.8f * s, x + side * 0.25f * s, y + 0.5f * s, x, y + 0.3f * s)
            close()
        }
    }
    for (side in floatArrayOf(-1f, 1f)) {
        fill(color, gap = 0.14f) {
            moveTo(x, y)
            cubicTo(x + side * 0.35f * s, y - 1.25f * s, x + side * 1.55f * s, y - 1.75f * s, x + side * 1.75f * s, y - 0.85f * s)
            cubicTo(x + side * 1.9f * s, y - 0.05f * s, x + side * 0.75f * s, y + 0.3f * s, x, y)
            close()
        }
        fill(color.shade(0.4f), if (s > 1.4f) Mono.Cut else Mono.Skip) {
            moveTo(x + side * 0.5f * s, y - 0.28f * s)
            cubicTo(x + side * 0.7f * s, y - 0.85f * s, x + side * 1.35f * s, y - 1.15f * s, x + side * 1.4f * s, y - 0.72f * s)
            cubicTo(x + side * 1.42f * s, y - 0.32f * s, x + side * 0.9f * s, y - 0.12f * s, x + side * 0.5f * s, y - 0.28f * s)
            close()
        }
        line(color.shade(0.28f), 0.1f, Mono.Skip) {
            moveTo(x + side * 0.15f * s, y - 0.12f * s)
            quadraticTo(x + side * 0.4f * s, y - 0.62f * s, x + side * 0.85f * s, y - 1.05f * s)
        }
    }
    fill(color.tint(0.08f), gap = 0.12f) { round(x - 0.3f * s, y - 0.4f * s, 0.6f * s, 0.72f * s, 0.22f * s) }
}

/** The runner of a sled: along the snow, curled up behind, and in front sweeping up into a scroll. */
private fun Figure.runner() {
    // A dark edge, so the runner stands apart from the snow it slides on.
    parts += Part(
        stem(
            1.35f, 18.75f, 0.75f, 19.6f, 1.15f, 20.95f, 2.6f, 21.75f, 5f, 21.88f, 10f, 21.88f, 17f, 21.88f, 24f, 21.88f, 28f, 21.8f,
            31f, 20.9f, 33.1f, 19.1f, 33.75f, 17f, 32.85f, 15.55f, 31.5f, 15.75f, 31.25f, 16.9f, 32.1f, 17.3f,
        ) { t -> if (t < 0.12f) 0.6f + 0.42f * t / 0.12f else if (t < 0.6f) 1.02f else 1.02f - 0.5f * (t - 0.6f) / 0.4f },
        Gold, Mono.Fill, 0f, 0f, 0f, J.ROOT, outline = 0.18f,
    )
    // The shine along it, and a darker groove under it.
    line(Gold.tint(0.6f), 0.2f, Mono.Skip) {
        moveTo(2.9f, 21.58f)
        lineTo(28f, 21.58f)
        quadraticTo(30.6f, 21.2f, 32.2f, 19.3f)
    }
    line(GoldDeep, 0.16f, Mono.Skip) { seg(3.2f, 22.12f, 28.2f, 22.12f) }
}

/** The turned posts of a sled from its floor down to the runner, a curl of iron on each side. */
private fun Figure.posts(vararg xs: Float) {
    for (x in xs) {
        line(GoldDeep, 0.3f, gap = 0.1f) {
            moveTo(x - 1.35f, 18.95f)
            quadraticTo(x - 0.35f, 19.2f, x - 0.1f, 20.7f)
            moveTo(x + 1.35f, 18.95f)
            quadraticTo(x + 0.35f, 19.2f, x + 0.1f, 20.7f)
        }
        fill(GoldDeep.tint(0.12f), gap = 0.12f) {
            moveTo(x - 0.55f, 18.5f)
            lineTo(x + 0.55f, 18.5f)
            cubicTo(x + 0.2f, 19.3f, x + 0.24f, 20.5f, x + 0.6f, 21.6f)
            lineTo(x - 0.6f, 21.6f)
            cubicTo(x - 0.24f, 20.5f, x - 0.2f, 19.3f, x - 0.55f, 18.5f)
            close()
        }
    }
}

/**
 * A present [w] by [h] at ([x], [y]): a box a little narrower at its foot, a lid with snow on
 * it, a ribbon over it through [rx] (and across at [ry], if any), a bow [bowSize] large on
 * top (0 for none); [pattern] adds its print.
 */
private fun Figure.present(
    x: Float, y: Float, w: Float, h: Float, box: Color, ribbon: Color, rx: Float, ry: Float, bowSize: Float,
    pattern: Figure.() -> Unit = {},
) {
    val band = max(0.7f, w * 0.115f)
    val lid = min(1.75f, h * 0.27f)
    fill(box, gap = 0.16f) {
        moveTo(x, y + lid * 0.5f)
        lineTo(x + w, y + lid * 0.5f)
        lineTo(x + w - 0.16f, y + h)
        lineTo(x + 0.16f, y + h)
        close()
    }
    pattern()
    fill(ribbon, Mono.Cut) {
        rect(rx, y + lid * 0.5f, band, h - lid * 0.5f)
        if (ry > 0f) rect(x + 0.1f, ry, w - 0.2f, band * 0.9f)
    }
    line(ribbon.shade(0.24f), 0.16f, Mono.Skip) {
        seg(rx + band - 0.08f, y + lid, rx + band - 0.08f, y + h)
        if (ry > 0f) seg(x + 0.2f, ry + band * 0.9f - 0.08f, x + w - 0.2f, ry + band * 0.9f - 0.08f)
    }
    line(ribbon.tint(0.4f), 0.12f, Mono.Skip) {
        seg(rx + 0.16f, y + lid, rx + 0.16f, y + h)
        if (ry > 0f) seg(x + 0.2f, ry + 0.14f, x + w - 0.2f, ry + 0.14f)
    }
    // The lid's shadow on the box, and the lid.
    line(Color.Black.copy(alpha = 0.2f), 0.4f, Mono.Skip) { seg(x + 0.25f, y + lid + 0.2f, x + w - 0.25f, y + lid + 0.2f) }
    fill(box.tint(0.1f), gap = 0.16f) { round(x - 0.35f, y, w + 0.7f, lid, 0.34f) }
    fill(ribbon, Mono.Cut) { rect(rx, y, band, lid) }
    line(ribbon.shade(0.24f), 0.16f, Mono.Skip) { seg(rx + band - 0.08f, y + 0.4f, rx + band - 0.08f, y + lid - 0.05f) }
    fill(SnowWhite, Mono.Skip, flat = true) { snow(x - 0.42f, x + w + 0.42f, y - 0.12f, 0.42f) }
    if (bowSize > 0f) bow(rx + band / 2f, y - 0.02f, bowSize, ribbon)
}

/** Where the bulbs hang along the side of the trailer. */
private const val BULB_FIRST = 3.65f
private const val BULB_STEP = 3.675f
private const val BULB_Y = 17.75f

/** Home: a trailer of presents with a lantern and a teddy, coupled to the sleigh in front. */
private fun trailer() = figure {
    root(17f, 18f)
    posts(5.4f, 12.8f, 20.2f, 27.6f)
    runner()
    // The lantern's post, turned, a knob with snow on its top, its arm on a scroll of iron;
    // the lantern swings on its hook. Large: its light is seen from far off.
    fill(WoodDark.tint(0.08f), gap = 0.12f) {
        moveTo(30.2f, 7f)
        lineTo(30.95f, 7f)
        lineTo(31.1f, 15.9f)
        lineTo(30.05f, 15.9f)
        close()
    }
    line(Iron, 0.24f, gap = 0.08f) {
        moveTo(30.8f, 10.2f)
        cubicTo(31f, 8.7f, 31.6f, 7.9f, 32.5f, 7.5f)
    }
    fill(WoodDark.tint(0.08f), gap = 0.12f) { round(29.95f, 7f, 3.75f, 0.6f, 0.28f) }
    fill(Gold, gap = 0.12f) { circle(30.57f, 6.65f, 0.45f) }
    line(Gold, 0.2f, Mono.Skip) { seg(30.15f, 9.3f, 31f, 9.3f) }
    joint(J.LANTERN, 32.9f, 7.55f) {
        line(Iron, 0.2f, gap = 0.06f) { oval(32.9f, 7.95f, 0.24f, 0.36f) }
        // The body tapers to its foot; a roof with curved eaves, a little snow on it.
        fill(Iron, gap = 0.12f) { poly(31.72f, 9.6f, 34.08f, 9.6f, 33.8f, 12.75f, 32f, 12.75f) }
        fill(Lamp, Mono.Cut, lit = true) { poly(32.08f, 9.85f, 33.72f, 9.85f, 33.5f, 12.45f, 32.3f, 12.45f) }
        fill(Flame, Mono.Skip, lit = true) {
            moveTo(32.95f, 10.25f)
            cubicTo(33.5f, 11f, 33.45f, 11.95f, 32.9f, 12.1f)
            cubicTo(32.35f, 11.95f, 32.35f, 11.2f, 32.95f, 10.25f)
            close()
        }
        fill(Color(0xFFFFF3C4), Mono.Skip, lit = true) { oval(32.9f, 11.7f, 0.18f, 0.3f) }
        line(Iron, 0.14f, Mono.Skip) {
            seg(32.55f, 9.7f, 32.65f, 12.5f)
            seg(33.25f, 9.7f, 33.15f, 12.5f)
        }
        fill(Iron.tint(0.06f), gap = 0.12f) { round(31.6f, 12.6f, 2.6f, 0.55f, 0.22f) }
        fill(Iron.tint(0.06f), gap = 0.12f) {
            moveTo(31.3f, 9.8f)
            cubicTo(32.1f, 9.6f, 32.45f, 9.1f, 32.55f, 8.4f)
            lineTo(33.25f, 8.4f)
            cubicTo(33.35f, 9.1f, 33.7f, 9.6f, 34.5f, 9.8f)
            quadraticTo(32.9f, 10.05f, 31.3f, 9.8f)
            close()
        }
        fill(SnowWhite, Mono.Skip, flat = true) {
            moveTo(32.45f, 8.3f)
            quadraticTo(32.9f, 8.02f, 33.35f, 8.3f)
            cubicTo(33.45f, 8.8f, 33.6f, 9.1f, 33.75f, 9.3f)
            quadraticTo(33.35f, 9.25f, 33.2f, 8.95f)
            quadraticTo(33f, 9.3f, 32.75f, 8.95f)
            quadraticTo(32.5f, 9.4f, 32.1f, 9.3f)
            cubicTo(32.35f, 9f, 32.42f, 8.7f, 32.45f, 8.3f)
            close()
        }
    }
    // A candy cane standing between the presents, its stripes winding round it.
    val cane = floatArrayOf(19.55f, 15.6f, 19.5f, 12.6f, 19.5f, 9.4f, 20.05f, 7.75f, 21.25f, 7.45f, 22.05f, 8.4f, 22.1f, 9.5f)
    parts += Part(stem(*cane) { 0.95f }, Color.White, Mono.Fill, 0f, 0.14f, 0f, J.ROOT)
    fill(CandyRed, Mono.Cut) { stripes(Curve(*cane), 0.95f, 6, 3, 3) }
    // A teddy bear sitting at the front in a scarf, holding a present before him.
    group(1) {
        fill(Teddy, gap = 0.14f, edges = true) { oval(27.6f, 13.4f, 1.75f, 1.9f) }
    }
    group(2) {
        fill(Teddy, gap = 0.14f, edges = true) {
            circle(26.25f, 8.95f, 0.72f)
            circle(29.05f, 8.95f, 0.72f)
        }
        fill(Teddy, gap = 0.14f, edges = true) { oval(27.65f, 10.15f, 1.72f, 1.5f) }
    }
    fill(Teddy.tint(0.38f), Mono.Skip, flat = true) {
        circle(26.2f, 8.95f, 0.36f)
        circle(29.1f, 8.95f, 0.36f)
        oval(27.85f, 10.75f, 0.86f, 0.64f)
    }
    fill(Eye, Mono.Cut, flat = true) {
        oval(27.05f, 9.95f, 0.2f, 0.25f)
        oval(28.55f, 9.95f, 0.2f, 0.25f)
    }
    fill(Color.White, Mono.Skip, flat = true) {
        circle(27.11f, 9.87f, 0.075f)
        circle(28.61f, 9.87f, 0.075f)
    }
    fill(Eye, Mono.Skip) { oval(27.9f, 10.4f, 0.29f, 0.2f) }
    line(Eye, 0.1f, Mono.Skip) {
        moveTo(27.45f, 10.95f)
        quadraticTo(27.7f, 11.2f, 27.9f, 10.9f)
        quadraticTo(28.1f, 11.2f, 28.35f, 10.95f)
    }
    fill(Rosy.copy(alpha = 0.55f), Mono.Skip, flat = true) {
        oval(26.6f, 10.6f, 0.3f, 0.2f)
        oval(29f, 10.6f, 0.25f, 0.2f)
    }
    fill(CandyRed, gap = 0.12f) {
        moveTo(26.05f, 11.25f)
        quadraticTo(27.7f, 12.15f, 29.25f, 11.25f)
        lineTo(29.35f, 11.95f)
        quadraticTo(27.7f, 12.85f, 25.95f, 11.95f)
        close()
    }
    // The presents: a big red one with stars and a tag, a green one with dots, a round blue
    // hatbox with stripes, the small gold one of the teddy.
    present(2.7f, 7.5f, 8.7f, 8.5f, CandyRed, Gold, 6.55f, 11.5f, 1.45f) {
        fill(CandyRed.tint(0.4f), Mono.Skip, flat = true) {
            for (k in 0 until 4) for (m in 0 until 3) {
                if ((k + m) % 2 == 0) star(3.75f + k * 2.2f, 10.35f + m * 2f, 0.42f) else circle(3.75f + k * 2.2f, 10.35f + m * 2f, 0.13f)
            }
        }
    }
    present(11.95f, 9.9f, 6.9f, 6f, PresentGreen, CandyRed, 15f, 0f, 1.15f) {
        fill(Color.White.copy(alpha = 0.85f), Mono.Skip, flat = true) {
            for (k in 0 until 5) for (m in 0 until 3) circle(12.65f + k * 1.45f + (m % 2) * 0.72f, 12.25f + m * 1.25f, 0.2f)
        }
    }
    // The hatbox: round, so its stripes crowd towards its sides.
    fill(PresentBlue, gap = 0.16f) { rect(20.7f, 12f, 4.7f, 4f) }
    fill(Color.White.copy(alpha = 0.85f), Mono.Skip, flat = true) {
        for (k in -2..2) {
            val a = k * 0.62f
            val b = a + 0.26f
            rect(23.05f + 2.35f * sin(a - 0.13f), 12.5f, 2.35f * (sin(b - 0.13f) - sin(a - 0.13f)), 3.5f)
        }
    }
    line(Color.Black.copy(alpha = 0.2f), 0.36f, Mono.Skip) { seg(20.95f, 13.2f, 25.15f, 13.2f) }
    fill(PresentBlue.tint(0.08f), gap = 0.16f) {
        moveTo(20.35f, 11.75f)
        cubicTo(20.8f, 11.2f, 25.3f, 11.2f, 25.75f, 11.75f)
        lineTo(25.7f, 12.8f)
        cubicTo(25f, 13.15f, 21.1f, 13.15f, 20.4f, 12.8f)
        close()
    }
    line(Silver, 0.3f, Mono.Cut) {
        moveTo(20.55f, 12.62f)
        cubicTo(21.2f, 12.92f, 24.9f, 12.92f, 25.55f, 12.62f)
    }
    fill(SnowWhite, Mono.Skip, flat = true) { snow(20.5f, 25.6f, 11.42f, 0.4f) }
    bow(23.05f, 11.4f, 0.95f, Silver)
    present(26f, 13.2f, 3.6f, 2.8f, PresentGold, CandyRed, 27.35f, 0f, 0f) {
        line(GoldDeep, 0.2f, Mono.Skip) {
            for (k in 0 until 4) seg(26.35f + k * 0.85f, 15.9f, 26.85f + k * 0.85f, 14.1f)
        }
    }
    // His paws on its lid.
    fill(Teddy, gap = 0.14f) {
        oval(26.3f, 13.35f, 0.62f, 0.5f)
        oval(29.25f, 13.35f, 0.62f, 0.5f)
    }
    line(DeerDeep, 0.1f, Mono.Skip) {
        for (x in floatArrayOf(26.3f, 29.25f)) {
            seg(x - 0.18f, 13.5f, x - 0.18f, 13.78f)
            seg(x + 0.18f, 13.5f, x + 0.18f, 13.78f)
        }
    }
    // A tag on the big present's bow.
    line(Gold.shade(0.3f), 0.12f, Mono.Skip) {
        moveTo(6.9f, 7.7f)
        quadraticTo(5.6f, 8.1f, 4.75f, 9.35f)
    }
    fill(Fur, gap = 0.12f) { poly(3.85f, 9.45f, 4.5f, 8.95f, 5.25f, 9.3f, 5f, 10.75f, 3.6f, 10.5f) }
    fill(CandyRed, Mono.Cut) { circle(4.52f, 9.4f, 0.14f) }
    line(CandyRed, 0.12f, Mono.Skip) {
        seg(4.1f, 9.95f, 4.85f, 10.08f)
        seg(4.05f, 10.28f, 4.6f, 10.36f)
    }
    // The box of the sled: boards with a grain, flaring a little to a rail, bound in iron.
    fill(Wood, gap = 0.16f) {
        moveTo(1.8f, 15.6f)
        lineTo(31.2f, 15.6f)
        cubicTo(31.1f, 17f, 30.7f, 18f, 29.9f, 18.95f)
        lineTo(3.1f, 18.95f)
        cubicTo(2.3f, 18f, 1.9f, 17f, 1.8f, 15.6f)
        close()
    }
    line(WoodDark, 0.2f, Mono.Cut) { seg(2.3f, 17.35f, 30.7f, 17.35f) }
    line(WoodDark.copy(alpha = 0.55f), 0.12f, Mono.Skip) {
        for (k in 0 until 7) {
            val x = 4.4f + k * 3.9f
            seg(x, 16.55f, x + 1.5f, 16.55f)
            seg(x + 1.2f, 18.35f, x + 2.6f, 18.35f)
        }
    }
    fill(Iron, Mono.Skip) {
        poly(1.85f, 15.7f, 3f, 15.7f, 3.75f, 18.95f, 3.1f, 18.95f, 2.3f, 17.8f)
        poly(31.15f, 15.7f, 30f, 15.7f, 29.25f, 18.95f, 29.9f, 18.95f, 30.7f, 17.8f)
    }
    fill(Iron.tint(0.5f), Mono.Skip, flat = true) {
        circle(2.65f, 16.5f, 0.16f)
        circle(3.15f, 18.2f, 0.16f)
        circle(30.35f, 16.5f, 0.16f)
        circle(29.85f, 18.2f, 0.16f)
    }
    fill(Wood.tint(0.14f), gap = 0.14f) { round(1.15f, 15f, 30.7f, 0.85f, 0.42f) }
    fill(SnowWhite, Mono.Skip, flat = true) {
        snow(1.1f, 3.6f, 14.95f, 0.34f)
        snow(18.4f, 20.9f, 14.95f, 0.3f)
        snow(29.7f, 31.9f, 14.95f, 0.34f)
    }
    // A garland of fir along it, a coloured bulb at the foot of each swag.
    garland(BULB_FIRST - BULB_STEP / 2f, 16.25f, BULB_STEP, 8, 0.62f)
    for (k in 0 until 8) {
        val x = BULB_FIRST + k * BULB_STEP
        fill(GoldDeep, Mono.Skip) { round(x - 0.22f, 16.95f, 0.44f, 0.35f, 0.1f) }
        fill(Bulbs[k % Bulbs.size], Mono.Cut, lit = true) {
            moveTo(x - 0.2f, BULB_Y - 0.5f)
            lineTo(x + 0.2f, BULB_Y - 0.5f)
            cubicTo(x + 0.62f, BULB_Y - 0.05f, x + 0.36f, BULB_Y + 0.55f, x, BULB_Y + 0.68f)
            cubicTo(x - 0.36f, BULB_Y + 0.55f, x - 0.62f, BULB_Y - 0.05f, x - 0.2f, BULB_Y - 0.5f)
            close()
        }
        fill(Color.White.copy(alpha = 0.75f), Mono.Skip, lit = true) { oval(x - 0.13f, BULB_Y - 0.08f, 0.09f, 0.17f) }
    }
    // What the coupling bar is pinned to; the pin's head over the bar.
    fill(Iron, gap = 0.12f) { round(27.9f, SleighTrain.COUPLING_Y - 0.72f, 2f, 1.44f, 0.4f) }
    over {
        fill(Iron.tint(0.35f), gap = 0.1f) { circle(SleighTrain.TOW.x, SleighTrain.TOW.y, 0.36f) }
    }
}

/** The scroll the front of the sleigh ends in, and how wide it is along its way. */
private val SleighScroll = FloatArray(2 * 10) { i ->
    val k = i / 2
    when {
        i < 4 -> floatArrayOf(27.85f, 12f, 28.4f, 10.7f)[i]
        // Round and round, ever closer.
        else -> {
            val a = (180f + 42f * (k - 2)) * PI.toFloat() / 180f
            val r = 1.8f - 0.125f * (k - 2)
            if (i % 2 == 0) 30.5f + r * cos(a) else 9.35f + r * sin(a)
        }
    }
}
private fun scrollWide(t: Float) = 2.45f - 1.85f * t.pow(0.65f)

/** The side of the sleigh: high behind, low at the seat, sweeping up to the scroll in front. */
private fun Path.sleighSide() {
    // The side runs on into the scroll a little way up it, so the two meet without a corner.
    val c = Curve(*SleighScroll)
    val half = scrollWide(5 / c.steps.toFloat()) / 2f
    val back = c.beside(5, half)
    val front = c.beside(5, -half)
    val lower = c.beside(2, half)
    val side = Path().apply {
        moveTo(2.35f, 11.9f)
        cubicTo(3.6f, 13.3f, 5.6f, 13.75f, 8f, 13.8f)
        lineTo(20.4f, 14.1f)
        cubicTo(23.6f, 14.15f, back.x - 2.6f * (back.x - lower.x) - 0.5f, back.y - 3.4f * (back.y - lower.y), back.x, back.y)
        lineTo(front.x, front.y)
        cubicTo(front.x - 0.25f, front.y + 0.9f, 28.6f, 13.6f, 28.1f, 14.7f)
        cubicTo(27f, 17.3f, 24.9f, 19f, 21.2f, 19f)
        lineTo(6.6f, 19f)
        cubicTo(3.7f, 19f, 2.35f, 17.4f, 2.15f, 14.9f)
        cubicTo(2.1f, 13.8f, 2.15f, 12.8f, 2.35f, 11.9f)
        close()
    }
    op(side, stem(*SleighScroll) { scrollWide(it) }, androidx.compose.ui.graphics.PathOperation.Union)
}

/** Santa's fingers and thumb closed round the reins. */
private fun Figure.fingers() {
    fill(Mitten, gap = 0.12f) {
        moveTo(19.4f, 11.35f)
        cubicTo(19.75f, 11f, 20.7f, 11.05f, 20.95f, 11.45f)
        cubicTo(21.2f, 12f, 20.95f, 12.6f, 20.45f, 12.75f)
        cubicTo(19.95f, 12.9f, 19.45f, 12.7f, 19.3f, 12.3f)
        close()
    }
    line(Mitten.shade(0.3f), 0.12f, Mono.Skip) {
        moveTo(19.95f, 12f)
        quadraticTo(20.4f, 11.9f, 20.85f, 12.05f)
    }
    fill(Mitten.tint(0.1f), gap = 0.12f) {
        moveTo(19.3f, 10.7f)
        cubicTo(19.75f, 10.15f, 20.65f, 10.25f, 20.85f, 10.85f)
        cubicTo(20.95f, 11.25f, 20.5f, 11.5f, 20.05f, 11.45f)
        lineTo(19.35f, 11.5f)
        close()
    }
}

/** Santa in his sleigh, a sack of presents behind him, the reins in his hand. */
private fun sleigh() = figure {
    root(18f, 18f)
    posts(6.6f, 14.2f, 21.8f)
    runner()
    // Bells along the bottom of the sleigh.
    for (x in floatArrayOf(9.1f, 11.7f, 16.7f, 19.3f)) {
        line(GoldDeep, 0.15f) { seg(x, 18.8f, x, 19.3f) }
        fill(Gold, gap = 0.12f) { circle(x, 19.7f, 0.46f) }
        line(GoldDeep.shade(0.35f), 0.12f, Mono.Cut) { seg(x - 0.28f, 19.85f, x + 0.28f, 19.85f) }
        fill(Color.White.copy(alpha = 0.55f), Mono.Skip) { circle(x - 0.15f, 19.52f, 0.12f) }
    }
    // The brace from the front of the sleigh to the runner.
    parts += Part(
        stem(26f, 17f, 28.2f, 17.6f, 29.8f, 18.9f, 30.3f, 20.9f) { t -> 0.75f - 0.2f * t },
        GoldDeep.tint(0.12f), Mono.Fill, 0f, 0.12f, 0f, J.ROOT,
    )
    // What the coupling bar from the trailer is pinned to.
    fill(Iron, gap = 0.12f) { round(3.6f, SleighTrain.COUPLING_Y - 0.72f, 2f, 1.44f, 0.4f) }
    // The high back, quilted inside, rolling over at its top, edged in gold.
    val back = floatArrayOf(4.3f, 14.6f, 3.75f, 11.6f, 3.5f, 8.9f, 4.1f, 6.75f, 5.75f, 6.25f, 6.75f, 7.4f, 6f, 8.5f, 5.25f, 8f)
    parts += Part(stem(*back) { t -> 2.3f - 1.65f * t }, SleighRedDeep, Mono.Fill, 0f, 0.16f, 0f, J.ROOT)
    line(Gold, 0.24f, Mono.Cut) {
        moveTo(3.2f, 13f)
        cubicTo(2.7f, 10.6f, 2.6f, 8.6f, 3.25f, 7f)
        cubicTo(3.9f, 5.7f, 5.7f, 5.5f, 6.4f, 6.5f)
        cubicTo(6.95f, 7.4f, 6.4f, 8.3f, 5.75f, 8.1f)
    }
    // Out of the mouth of the sack: a candy cane and two presents.
    val cane = floatArrayOf(6f, 8.8f, 5.75f, 6.7f, 5.55f, 5f, 4.75f, 4f, 3.75f, 4.35f, 3.55f, 5.3f)
    parts += Part(stem(*cane) { 0.68f }, Color.White, Mono.Fill, 0f, 0.12f, 0f, J.ROOT)
    fill(CandyRed, Mono.Cut) { stripes(Curve(*cane), 0.68f, 6, 3, 2) }
    fill(CandyRed.shade(0.06f), gap = 0.14f) { poly(5.9f, 5.1f, 8.6f, 4.35f, 9.4f, 8f, 6.7f, 8.6f) }
    fill(Gold, Mono.Cut) {
        poly(7f, 4.8f, 7.55f, 4.65f, 8.35f, 8.2f, 7.8f, 8.35f)
        poly(6.2f, 6.4f, 8.95f, 5.7f, 9.05f, 6.2f, 6.3f, 6.9f)
    }
    bow(7.2f, 4.75f, 0.62f, Gold)
    fill(PresentGreen, gap = 0.14f) { poly(8.75f, 6.3f, 11f, 6.05f, 11.2f, 8.5f, 9f, 8.7f) }
    fill(CandyRed, Mono.Cut) { poly(9.65f, 6.2f, 10.1f, 6.15f, 10.3f, 8.6f, 9.85f, 8.62f) }
    // The sack: full and round, gathered at its neck by a rope, its mouth spreading over it.
    fill(Burlap, gap = 0.16f) {
        moveTo(5.3f, 14.9f)
        cubicTo(3.6f, 13.1f, 3.7f, 10.4f, 5.7f, 8.95f)
        cubicTo(5.35f, 8.45f, 5.1f, 8f, 5f, 7.35f)
        quadraticTo(6f, 7.75f, 6.9f, 7.45f)
        quadraticTo(7.9f, 7.15f, 8.8f, 7.5f)
        quadraticTo(9.8f, 7.85f, 10.85f, 7.25f)
        cubicTo(10.8f, 7.95f, 10.6f, 8.45f, 10.2f, 8.9f)
        cubicTo(12.1f, 10.4f, 12.2f, 13.1f, 10.9f, 14.9f)
        close()
    }
    line(Burlap.shade(0.28f), 0.17f, Mono.Skip) {
        moveTo(6.5f, 9.3f)
        quadraticTo(5.5f, 10.5f, 5.2f, 12f)
        moveTo(7.4f, 9.4f)
        quadraticTo(7.1f, 10.1f, 7.05f, 10.7f)
        moveTo(8.7f, 9.4f)
        quadraticTo(9.1f, 10.2f, 9.25f, 11.2f)
        moveTo(9.6f, 9.3f)
        quadraticTo(10.6f, 10.5f, 10.8f, 12.2f)
        moveTo(6.3f, 8.5f)
        quadraticTo(6.05f, 8.2f, 6f, 7.9f)
        moveTo(8f, 8.5f)
        lineTo(8f, 7.75f)
        moveTo(9.5f, 8.5f)
        quadraticTo(9.75f, 8.2f, 9.8f, 7.9f)
    }
    line(Twine, 0.46f, Mono.Cut, gap = 0.1f) {
        moveTo(5.75f, 8.85f)
        quadraticTo(8f, 9.45f, 10.2f, 8.8f)
    }
    line(Twine.shade(0.3f), 0.1f, Mono.Skip) {
        for (k in 0 until 9) seg(6.1f + k * 0.48f, 9.2f - 0.02f * (k - 4) * (k - 4) + 0.06f, 6.35f + k * 0.48f, 8.8f - 0.02f * (k - 4) * (k - 4) + 0.12f)
    }
    fill(Burlap.shade(0.16f), Mono.Skip) {
        moveTo(6.4f, 11.3f)
        quadraticTo(7.5f, 11f, 8.4f, 11.15f)
        quadraticTo(8.45f, 12.2f, 8.35f, 13.1f)
        quadraticTo(7.4f, 13.15f, 6.5f, 13.05f)
        close()
    }
    line(Twine.tint(0.15f), 0.13f, Mono.Skip, dash = 0.3f) {
        moveTo(6.62f, 11.5f)
        quadraticTo(7.5f, 11.25f, 8.2f, 11.37f)
        quadraticTo(8.25f, 12.2f, 8.15f, 12.9f)
        quadraticTo(7.4f, 12.95f, 6.7f, 12.85f)
        close()
    }
    // A knob on the side of the sleigh to lay the reins over.
    fill(GoldDeep.tint(0.1f), gap = 0.12f) { rect(SleighTrain.REINS_LAID.x - 0.16f, 13.4f, 0.32f, 1.2f) }
    fill(Gold, gap = 0.12f) { oval(SleighTrain.REINS_LAID.x, 13.45f, 0.42f, 0.34f) }
    // Santa, leaning a little as he sits.
    joint(J.SANTA, 13.6f, 14.8f) {
        // His coat, round over his belly, its fur down the front, a broad belt with a buckle.
        fill(CoatRed, gap = 0.16f) {
            moveTo(9.75f, 15.4f)
            cubicTo(9.3f, 12.6f, 10f, 10f, 12.4f, 9.2f)
            cubicTo(14.7f, 8.7f, 16.8f, 9.9f, 17.6f, 11.9f)
            cubicTo(18.05f, 13.1f, 18.05f, 14.3f, 17.8f, 15.4f)
            close()
        }
        line(CoatRed.shade(0.3f), 0.14f, Mono.Skip) {
            moveTo(10.9f, 11.2f)
            quadraticTo(10.5f, 11.9f, 10.45f, 12.6f)
            moveTo(11.7f, 11.6f)
            quadraticTo(11.45f, 12.1f, 11.45f, 12.6f)
        }
        parts += Part(stem(13.6f, 9.8f, 13.35f, 11.6f, 13.3f, 13.4f, 13.4f, 15.2f) { 0.85f }, Fur, Mono.Skip, 0f, 0.1f, 0f, J.SANTA)
        line(Belt, 0.86f, Mono.Cut) {
            moveTo(10f, 12.75f)
            quadraticTo(13.6f, 13.45f, 17.6f, 12.7f)
        }
        fill(Gold, gap = 0.1f) { round(12.62f, 12.42f, 1.4f, 1.25f, 0.3f) }
        fill(Belt, Mono.Cut) { round(12.95f, 12.74f, 0.74f, 0.62f, 0.14f) }
        // The arm in a full sleeve, its elbow kept in at his side, a fur cuff, a mitten on
        // the reins; drawn before the head, so it comes out from under the beard. The cuff
        // and mitten on a joint of their own: when the arm reaches up and straightens, only
        // the sleeve grows.
        joint(J.ARM, 15.6f, 10.6f) {
            fill(CoatRed, gap = 0.16f) {
                moveTo(14.6f, 9.6f)
                cubicTo(16f, 9.5f, 17.6f, 10f, 18.8f, 10.7f)
                lineTo(18.85f, 12.65f)
                cubicTo(17.6f, 13.4f, 16f, 13.6f, 14.9f, 12.8f)
                cubicTo(13.9f, 11.9f, 13.7f, 10.4f, 14.6f, 9.6f)
                close()
            }
            line(CoatRed.shade(0.3f), 0.14f, Mono.Skip) {
                moveTo(16.5f, 13f)
                quadraticTo(16.6f, 12.3f, 17.1f, 11.85f)
                moveTo(17.6f, 12.85f)
                quadraticTo(17.6f, 12.45f, 17.9f, 12.1f)
            }
            joint(J.HAND, 17.6f, 11.7f) {
                // The mitten: a fist round the reins.
                fill(Mitten, gap = 0.14f) {
                    moveTo(19.05f, 10.75f)
                    cubicTo(19.75f, 10.45f, 20.85f, 10.7f, 21.1f, 11.5f)
                    cubicTo(21.25f, 12.3f, 20.65f, 12.85f, 19.85f, 12.85f)
                    lineTo(19.05f, 12.7f)
                    close()
                }
                fingers()
                fill(Fur, gap = 0.12f) {
                    tufts(18.65f, 10.75f, 0.42f, 18.75f, 11.25f, 0.48f, 18.7f, 11.75f, 0.48f, 18.75f, 12.25f, 0.48f, 18.63f, 12.75f, 0.42f)
                }
                line(Fur.shade(0.2f), 0.1f, Mono.Skip) {
                    moveTo(18.6f, 10.95f)
                    quadraticTo(18.85f, 11.05f, 18.9f, 11.3f)
                    moveTo(18.55f, 11.9f)
                    quadraticTo(18.8f, 12f, 18.85f, 12.25f)
                }
                // A big round wall clock, out only while he looks at it, held from behind (the
                // mitten behind it hardly shows); turned to him, so its face is seen from the
                // side: a narrow cream oval with the hands (five to midnight) in a brass rim,
                // the depth of the case behind it, a ring to hang it by.
                joint(J.CLOCK, 19.85f, 11.7f) {
                    val cx = 19.4f
                    val cy = 11.7f
                    // How narrow the round face looks from the side.
                    val k = 0.42f
                    line(GoldDeep, 0.2f) { oval(cx + 0.15f, cy - 2.32f, 0.13f, 0.3f) }
                    fill(GoldDeep, gap = 0.2f) {
                        oval(cx + 0.5f, cy, 2.05f * k, 2.05f)
                        rect(cx, cy - 2.05f, 0.5f, 4.1f)
                    }
                    fill(Gold, gap = 0.15f) { oval(cx, cy, 2.05f * k, 2.05f) }
                    fill(ClockFace, Mono.Cut) { oval(cx, cy, 1.62f * k, 1.62f) }
                    fill(ClockInk, Mono.Skip) {
                        for (h in 0 until 12) {
                            val a = h * PI.toFloat() / 6f
                            val r = if (h % 3 == 0) 0.13f else 0.07f
                            oval(cx + 1.3f * k * sin(a), cy - 1.3f * cos(a), r * 0.6f, r)
                        }
                    }
                    // The hour hand just short of twelve, the minute hand at eleven.
                    val hour = (-2.5f) * PI.toFloat() / 180f
                    val minute = (-30f) * PI.toFloat() / 180f
                    line(ClockInk, 0.22f) { seg(cx, cy, cx + 0.85f * k * sin(hour), cy - 0.85f * cos(hour)) }
                    line(ClockInk, 0.14f) { seg(cx, cy, cx + 1.28f * k * sin(minute), cy - 1.28f * cos(minute)) }
                    fill(CandyRed, Mono.Own) { oval(cx, cy, 0.1f, 0.16f) }
                    line(Color.White.copy(alpha = 0.7f), 0.12f, Mono.Skip) {
                        moveTo(cx - 0.55f, cy - 0.5f)
                        cubicTo(cx - 0.55f, cy - 1f, cx - 0.4f, cy - 1.3f, cx - 0.2f, cy - 1.45f)
                    }
                }
                // While he holds the reins his fingers are over them.
                joint(J.GRIP, 17.6f, 11.7f) { over { fingers() } }
            }
        }
        // A fur collar showing beside the beard.
        fill(Fur, gap = 0.14f) { tufts(11.3f, 10.25f, 0.5f, 11.75f, 9.75f, 0.55f, 12.35f, 9.45f, 0.55f, 12.95f, 9.4f, 0.5f) }
        // The head, turned a little towards us: a round face with rosy cheeks, two bright
        // eyes behind round spectacles, bushy brows, a round red nose, a curly moustache
        // and a long beard in locks, the cap.
        joint(J.HEAD, 13.9f, 9.3f) {
            // White hair behind the ear, curling out at the nape.
            fill(Fur, gap = 0.14f) {
                moveTo(12.7f, 5.6f)
                cubicTo(11.6f, 6f, 11.3f, 7.3f, 11.6f, 8.3f)
                quadraticTo(11.5f, 8.8f, 11f, 8.95f)
                quadraticTo(11.6f, 9.5f, 12.4f, 9.1f)
                quadraticTo(13f, 8.8f, 13.1f, 8f)
                lineTo(13.2f, 5.8f)
                close()
            }
            line(Fur.shade(0.2f), 0.12f, Mono.Skip) {
                moveTo(12.2f, 6.6f)
                quadraticTo(11.8f, 7.5f, 12.1f, 8.5f)
            }
            fill(Skin, gap = 0.12f) { oval(14.6f, 7.05f, 2.1f, 1.95f) }
            fill(Skin.shade(0.05f), gap = 0.12f) { oval(12.95f, 7.3f, 0.46f, 0.66f) }
            fill(Rosy.copy(alpha = 0.8f), Mono.Skip) { oval(12.98f, 7.34f, 0.2f, 0.36f) }
            fill(Rosy.copy(alpha = 0.6f), Mono.Skip) {
                oval(14.75f, 7.95f, 0.72f, 0.46f)
                oval(16.65f, 7.85f, 0.3f, 0.32f)
            }
            joint(J.SANTA_EYE, 15.2f, 6.75f) {
                fill(Eye, Mono.Cut) {
                    oval(15.18f, 6.78f, 0.25f, 0.36f)
                    oval(16.25f, 6.72f, 0.2f, 0.32f)
                }
                fill(Color.White, Mono.Skip) {
                    circle(15.27f, 6.64f, 0.095f)
                    circle(16.32f, 6.59f, 0.08f)
                }
            }
            line(Gold.shade(0.12f), 0.13f, Mono.Skip) {
                circle(15.18f, 6.82f, 0.6f)
                oval(16.27f, 6.77f, 0.46f, 0.56f)
                moveTo(15.78f, 6.72f)
                quadraticTo(15.8f, 6.62f, 15.83f, 6.7f)
                seg(14.58f, 6.75f, 13.2f, 6.6f)
            }
            fill(Color.White.copy(alpha = 0.35f), Mono.Skip) {
                poly(14.78f, 6.75f, 15.05f, 6.4f, 15.2f, 6.4f, 14.85f, 6.92f)
            }
            // Bushy brows.
            fill(Fur, Mono.Skip, gap = 0.06f) {
                moveTo(14.35f, 6.25f)
                cubicTo(14.6f, 5.5f, 15.5f, 5.45f, 15.85f, 5.95f)
                quadraticTo(15.6f, 6.1f, 15.3f, 6.02f)
                quadraticTo(14.8f, 6f, 14.35f, 6.25f)
                close()
                moveTo(15.98f, 6f)
                cubicTo(16.15f, 5.52f, 16.65f, 5.55f, 16.78f, 5.9f)
                quadraticTo(16.35f, 5.9f, 15.98f, 6f)
                close()
            }
            // The beard, in locks.
            fill(Fur, gap = 0.16f) {
                moveTo(12.75f, 7.35f)
                cubicTo(12.1f, 8.4f, 12f, 9.4f, 12.4f, 10.2f)
                quadraticTo(12.4f, 10.75f, 11.95f, 11.1f)
                quadraticTo(12.75f, 11.3f, 13.2f, 10.95f)
                quadraticTo(13.35f, 11.5f, 13.05f, 11.95f)
                quadraticTo(14f, 12f, 14.4f, 11.4f)
                quadraticTo(14.65f, 11.85f, 14.55f, 12.25f)
                quadraticTo(15.35f, 11.95f, 15.55f, 11.15f)
                quadraticTo(15.9f, 11.25f, 16.15f, 11.5f)
                quadraticTo(16.55f, 10.8f, 16.35f, 10.1f)
                quadraticTo(16.7f, 10.05f, 16.95f, 9.8f)
                cubicTo(17.05f, 9.1f, 17.05f, 8.5f, 16.7f, 7.95f)
                cubicTo(15.6f, 8.7f, 14.2f, 8.5f, 13.6f, 7.5f)
                quadraticTo(13.2f, 7.15f, 12.75f, 7.35f)
                close()
            }
            line(Fur.shade(0.2f), 0.13f, Mono.Skip) {
                moveTo(12.85f, 8.7f)
                quadraticTo(12.75f, 9.6f, 13.1f, 10.3f)
                moveTo(13.75f, 9.7f)
                quadraticTo(13.7f, 10.6f, 14.1f, 11.3f)
                moveTo(14.7f, 10f)
                quadraticTo(14.7f, 10.7f, 15.05f, 11.3f)
                moveTo(15.75f, 9.9f)
                quadraticTo(15.75f, 10.4f, 15.95f, 10.9f)
            }
            line(Fur.shade(0.25f), 0.13f, Mono.Cut) {
                moveTo(13.25f, 9.8f)
                quadraticTo(13.25f, 10.5f, 13.6f, 11.1f)
                moveTo(15.25f, 10f)
                quadraticTo(15.25f, 10.5f, 15.5f, 10.95f)
            }
            // The mouth, smiling under the moustache.
            fill(Color(0xFFA8433F), Mono.Skip) {
                moveTo(15.3f, 9f)
                quadraticTo(16.1f, 9.2f, 16.75f, 8.9f)
                quadraticTo(16.5f, 9.75f, 15.95f, 9.7f)
                quadraticTo(15.45f, 9.6f, 15.3f, 9f)
                close()
            }
            // The moustache: two lobes curling up at their ends.
            fill(Fur, gap = 0.13f) {
                moveTo(16.15f, 8.15f)
                cubicTo(15.4f, 7.75f, 14.5f, 8f, 14f, 8.75f)
                quadraticTo(13.6f, 9.25f, 13.05f, 9f)
                quadraticTo(13.3f, 9.85f, 14.2f, 9.6f)
                cubicTo(15f, 9.4f, 15.7f, 9.25f, 16.15f, 8.85f)
                cubicTo(16.5f, 9.15f, 17f, 9.3f, 17.4f, 9.15f)
                quadraticTo(17.85f, 8.95f, 17.85f, 8.5f)
                quadraticTo(17.5f, 8.65f, 17.3f, 8.4f)
                cubicTo(17f, 8f, 16.55f, 7.9f, 16.15f, 8.15f)
                close()
            }
            line(Fur.shade(0.2f), 0.11f, Mono.Skip) {
                moveTo(14.4f, 9.05f)
                quadraticTo(15f, 8.5f, 15.75f, 8.5f)
            }
            // The nose: round, rosy, shining.
            fill(Skin.shade(0.03f), gap = 0.12f) { oval(16.35f, 7.6f, 0.66f, 0.6f) }
            fill(Rosy.copy(alpha = 0.65f), Mono.Skip) { oval(16.45f, 7.72f, 0.48f, 0.42f) }
            fill(Color.White.copy(alpha = 0.75f), Mono.Skip) { circle(16.18f, 7.38f, 0.14f) }
            // The cap, plush, in its colours even in the silhouette: the red crown rising and
            // folding over backwards, its tip hanging down with a fluffy pompom, a thick fur
            // brim.
            joint(J.HAT, 14.4f, 5.2f) {
                fill(CoatRed, Mono.Own, gap = 0.14f) {
                    moveTo(12f, 4.9f)
                    cubicTo(11.9f, 3.2f, 13.1f, 1.5f, 14.9f, 1.25f)
                    cubicTo(16.5f, 1.35f, 17.3f, 3f, 16.95f, 4.7f)
                    close()
                }
                // The plush's sheen and a fold.
                line(CoatRed.tint(0.32f), 0.24f, Mono.Skip) {
                    moveTo(15.75f, 1.95f)
                    cubicTo(16.35f, 2.5f, 16.6f, 3.3f, 16.5f, 4f)
                }
                line(CoatRed.shade(0.3f), 0.15f, Mono.Skip) {
                    moveTo(13.9f, 2.7f)
                    cubicTo(14.4f, 3.1f, 14.6f, 3.6f, 14.6f, 4.2f)
                    moveTo(13f, 3.3f)
                    quadraticTo(13.4f, 3.7f, 13.4f, 4.3f)
                }
                joint(J.HAT_TIP, 13.6f, 1.9f) {
                    fill(CoatRed, Mono.Own, gap = 0.14f) {
                        moveTo(15f, 1.25f)
                        cubicTo(13.2f, 0.85f, 11.4f, 1.5f, 10.55f, 2.85f)
                        lineTo(9.95f, 3.95f)
                        cubicTo(10.95f, 3.75f, 12.1f, 3.3f, 13.1f, 3.35f)
                        cubicTo(13.7f, 2.8f, 14.3f, 2f, 15f, 1.25f)
                        close()
                    }
                    line(CoatRed.shade(0.32f), 0.14f, Mono.Skip) {
                        moveTo(13.5f, 2.35f)
                        cubicTo(12.5f, 2.4f, 11.6f, 2.8f, 10.8f, 3.5f)
                    }
                    line(CoatRed.tint(0.3f), 0.18f, Mono.Skip) {
                        moveTo(13.6f, 1.5f)
                        quadraticTo(12.2f, 1.4f, 11.2f, 2.5f)
                    }
                    // The pompom: a fluffy ball.
                    fill(Fur, Mono.Own, gap = 0.13f) {
                        tufts(
                            9.95f, 4.3f, 0.85f, 9.25f, 4f, 0.4f, 9.2f, 4.6f, 0.4f, 9.6f, 5.05f, 0.42f, 10.25f, 5.1f, 0.42f,
                            10.72f, 4.65f, 0.42f, 10.65f, 4f, 0.42f, 10.2f, 3.55f, 0.42f, 9.6f, 3.55f, 0.4f,
                        )
                    }
                    line(Fur.shade(0.2f), 0.11f, Mono.Skip) {
                        moveTo(9.55f, 4.55f)
                        quadraticTo(9.75f, 4.95f, 10.2f, 4.85f)
                        moveTo(9.75f, 3.95f)
                        quadraticTo(10.1f, 3.9f, 10.3f, 4.2f)
                    }
                }
                // The fur brim: a thick soft roll round the head.
                fill(Fur, Mono.Own, gap = 0.14f) {
                    tufts(
                        12.15f, 5.25f, 0.72f, 12.8f, 5.1f, 0.76f, 13.5f, 5f, 0.78f, 14.2f, 4.92f, 0.8f, 14.9f, 4.88f, 0.8f,
                        15.6f, 4.86f, 0.78f, 16.3f, 4.88f, 0.76f, 16.95f, 4.95f, 0.68f,
                    )
                }
                line(Fur.shade(0.18f), 0.11f, Mono.Skip) {
                    for (k in 0 until 6) {
                        val x = 12.5f + k * 0.76f
                        val y = 5.2f - 0.05f * k
                        moveTo(x, y - 0.15f)
                        quadraticTo(x + 0.32f, y - 0.1f, x + 0.3f, y + 0.25f)
                    }
                }
            }
        }
    }
    // The body of the sleigh, its front sweeping up into a scroll; a gold edge.
    fill(SleighRed, gap = 0.16f) { sleighSide() }
    line(Gold, 0.4f, Mono.Cut) {
        moveTo(2.55f, 12.25f)
        cubicTo(3.8f, 13.5f, 5.8f, 14.05f, 8f, 14.1f)
        lineTo(20.4f, 14.4f)
        cubicTo(23.9f, 14.45f, 26.2f, 13.7f, 27.03f, 11.75f)
        val c = Curve(*SleighScroll)
        for (s in 1..c.steps - 3) c.beside(s, scrollWide(s / c.steps.toFloat()) / 2f - 0.32f).let { lineTo(it.x, it.y) }
    }
    line(Gold, 0.24f, Mono.Cut) {
        moveTo(2.7f, 15f)
        cubicTo(3f, 17.2f, 4.4f, 18.4f, 6.7f, 18.4f)
        lineTo(21.2f, 18.4f)
        cubicTo(24.3f, 18.4f, 26.4f, 16.9f, 27.4f, 14.5f)
    }
    // A vine painted in gold on its front, curling up into a spiral; a star at its back.
    val turn = FloatArray(2 * 11) { i ->
        val k = i / 2
        val a = (90f - 48f * k) * PI.toFloat() / 180f
        val r = 1.2f - 0.095f * k
        if (i % 2 == 0) 24.6f + r * cos(a) else 16.05f + r * sin(a)
    }
    parts += Part(
        stem(18.7f, 16.3f, 20.3f, 17.2f, 22.4f, 17.45f, *turn) { t -> 0.24f + 0.2f * sin(PI.toFloat() * t) },
        Gold, Mono.Skip, 0f, 0f, 0f, J.ROOT, flat = true,
    )
    fill(Gold, Mono.Skip, flat = true) {
        // Its leaves.
        for (k in 0 until 4) {
            val x = floatArrayOf(19.6f, 21.1f, 22.2f, 23.1f)[k]
            val y = floatArrayOf(16.75f, 17.3f, 17.35f, 17.35f)[k]
            val up = if (k % 2 == 0) -1f else 1f
            moveTo(x, y)
            quadraticTo(x + 0.15f, y + up * 0.75f, x + 1f, y + up * 0.8f)
            quadraticTo(x + 0.75f, y + up * 0.15f, x, y)
            close()
        }
    }
    fill(Gold, Mono.Skip) { circle(24.62f, 16.02f, 0.3f) }
    fill(Gold, Mono.Cut) { star(5.6f, 16.6f, 0.95f) }
    fill(Gold, Mono.Skip, flat = true) {
        circle(4f, 16.5f, 0.17f)
        circle(7.2f, 16.5f, 0.17f)
        circle(5.6f, 14.95f, 0.17f)
    }
    // A garland of fir along the rim with red berries, holly at the front.
    garland(3.6f, 13.55f, 3f, 2, 0.5f, rise = 0.55f)
    garland(17.5f, 14.35f, 2.6f, 2, 0.45f, rise = -0.3f)
    fill(CandyRed, Mono.Skip, gap = 0.06f, flat = true) {
        circle(5.1f, 14.35f, 0.25f)
        circle(8.1f, 14.65f, 0.25f)
        circle(18.8f, 14.85f, 0.25f)
        circle(21.4f, 14.7f, 0.25f)
    }
    // A tartan blanket over Santa's knees, hanging over the side in soft folds.
    fill(Tartan, gap = 0.16f) {
        moveTo(9.3f, 13.85f)
        cubicTo(12f, 13.45f, 15.2f, 13.5f, 17.7f, 13.95f)
        cubicTo(17.95f, 14.9f, 17.9f, 15.9f, 17.55f, 16.95f)
        quadraticTo(16.4f, 17.5f, 15.1f, 17.1f)
        quadraticTo(13.8f, 16.8f, 12.6f, 17.3f)
        quadraticTo(11.2f, 17.8f, 9.9f, 17.2f)
        cubicTo(9.3f, 16.1f, 9.1f, 14.9f, 9.3f, 13.85f)
        close()
    }
    line(CandyRed, 0.4f, Mono.Cut) {
        moveTo(9.35f, 15.3f)
        quadraticTo(13.6f, 15f, 17.75f, 15.45f)
        moveTo(11.7f, 13.7f)
        quadraticTo(11.5f, 15.4f, 11.75f, 17.45f)
        moveTo(15.4f, 13.75f)
        quadraticTo(15.55f, 15.3f, 15.3f, 17f)
    }
    line(Gold, 0.13f, Mono.Skip) {
        moveTo(9.5f, 16.2f)
        quadraticTo(13.6f, 15.85f, 17.7f, 16.25f)
        moveTo(9.35f, 14.6f)
        quadraticTo(13.6f, 14.25f, 17.8f, 14.75f)
        moveTo(10.6f, 13.8f)
        quadraticTo(10.4f, 15.4f, 10.7f, 17.4f)
        moveTo(13.55f, 13.7f)
        quadraticTo(13.6f, 15.3f, 13.5f, 16.9f)
        moveTo(16.5f, 13.85f)
        quadraticTo(16.65f, 15.3f, 16.45f, 17.15f)
    }
    line(Tartan.shade(0.4f).copy(alpha = 0.6f), 0.14f, Mono.Skip) {
        moveTo(12.65f, 15.8f)
        quadraticTo(12.75f, 16.6f, 12.6f, 17.2f)
        moveTo(15f, 15.9f)
        quadraticTo(15.2f, 16.5f, 15.1f, 17f)
    }
    line(Tartan.tint(0.35f), 0.15f, Mono.Skip) {
        for (k in 0 until 13) {
            val x = 10.05f + k * 0.6f
            val y = 17.28f + 0.18f * cos(k * 1.05f)
            seg(x, y, x - 0.05f, y + 0.6f)
        }
    }
    // The ring the traces are made fast to, on a plate at the front.
    fill(GoldDeep, gap = 0.1f) { round(26.3f, SleighTrain.HITCH.y - 0.42f, 1.5f, 0.84f, 0.36f) }
    line(Gold, 0.24f, gap = 0.08f) { circle(SleighTrain.HITCH.x, SleighTrain.HITCH.y, SleighTrain.RING) }
    over {
        fill(Iron.tint(0.35f), gap = 0.1f) { circle(SleighTrain.TOWED.x, SleighTrain.TOWED.y, 0.36f) }
    }
}

/**
 * A reindeer standing, facing right; the lead one has a red nose and a scarf, and no traces
 * in front of it. Lean and long-legged: a deep chest, the belly drawn up to the flank, a
 * round haunch, a pale mane down the throat, dark lower legs with a white sock over broad
 * hooves, antlers swept back.
 */
private fun reindeer(leads: Boolean) = figure {
    root(17f, 12f)
    // A leg: the haunch and gaskin (or the shoulder and forearm) on [hip], the cannon on
    // [knee], the pastern with the hoof on [fetlock]. Standing, a hind leg makes its natural
    // zigzag. The coat of the leg and its hoof are one piece in [gid] (outlined round the
    // whole of it). A segment and the round of its joint are separate shapes: drawn as one,
    // their overlap would be left empty (they wind opposite ways).
    fun leg(hip: Int, knee: Int, fetlock: Int, dx: Float, fore: Boolean, coat: Color, low: Color, sock: Color, gap: Float, gid: Int) {
        if (fore) {
            joint(hip, 22.9f + dx, 11.9f) {
                group(gid) {
                    fill(coat, gap = gap) {
                        moveTo(20.8f + dx, 11.8f)
                        lineTo(25.3f + dx, 11.8f)
                        cubicTo(25.7f + dx, 13.2f, 25.2f + dx, 14.5f, 24.55f + dx, 15.5f)
                        cubicTo(24.1f + dx, 16.2f, 23.8f + dx, 16.8f, 23.66f + dx, 17.55f)
                        lineTo(22.46f + dx, 17.55f)
                        cubicTo(22.4f + dx, 16.7f, 22.15f + dx, 15.9f, 21.75f + dx, 15.2f)
                        cubicTo(21.1f + dx, 14.2f, 20.7f + dx, 13.1f, 20.8f + dx, 11.8f)
                        close()
                    }
                }
                joint(knee, 23.05f + dx, 17.5f) {
                    group(gid) {
                        fill(coat, gap = gap) { poly(22.5f + dx, 17.4f, 23.62f + dx, 17.4f, 23.44f + dx, 20.75f, 22.7f + dx, 20.75f) }
                        fill(coat, gap = gap) { circle(23.08f + dx, 17.5f, 0.6f) }
                        fill(low) {
                            moveTo(22.6f + dx, 18.9f)
                            quadraticTo(22.9f + dx, 18.7f, 23.1f + dx, 18f)
                            quadraticTo(23.25f + dx, 18.6f, 23.54f + dx, 18.8f)
                            lineTo(23.44f + dx, 20.75f)
                            lineTo(22.7f + dx, 20.75f)
                            close()
                        }
                    }
                    joint(fetlock, 23.07f + dx, 20.75f) {
                        group(gid) {
                            hoof(23.07f + dx, low, sock, gap)
                        }
                    }
                }
            }
        } else {
            joint(hip, 11.4f + dx, 11.8f) {
                group(gid) {
                    fill(coat, gap = gap) {
                        moveTo(10.2f + dx, 11.1f)
                        lineTo(14.1f + dx, 11.4f)
                        cubicTo(14.7f + dx, 12.8f, 14.3f + dx, 14.3f, 13.3f + dx, 15.2f)
                        cubicTo(12.3f + dx, 16f, 11.2f + dx, 16.6f, 10.72f + dx, 17.6f)
                        lineTo(9.5f + dx, 17.6f)
                        cubicTo(9.6f + dx, 16.8f, 9.75f + dx, 16f, 9.5f + dx, 15.1f)
                        cubicTo(9.25f + dx, 14.2f, 8.75f + dx, 13.5f, 8.85f + dx, 12.7f)
                        cubicTo(8.95f + dx, 11.9f, 9.5f + dx, 11.3f, 10.2f + dx, 11.1f)
                        close()
                    }
                }
                joint(knee, 10.1f + dx, 17.5f) {
                    group(gid) {
                        fill(coat, gap = gap) { poly(9.48f + dx, 17.4f, 10.72f + dx, 17.4f, 11.12f + dx, 20.7f, 10.32f + dx, 20.8f) }
                        fill(coat, gap = gap) { circle(10.1f + dx, 17.5f, 0.63f) }
                        fill(low) {
                            moveTo(9.87f + dx, 19f)
                            quadraticTo(10.15f + dx, 18.7f, 10.3f + dx, 18f)
                            quadraticTo(10.55f + dx, 18.55f, 10.88f + dx, 18.7f)
                            lineTo(11.12f + dx, 20.7f)
                            lineTo(10.32f + dx, 20.8f)
                            close()
                        }
                    }
                    joint(fetlock, 10.72f + dx, 20.75f) {
                        group(gid) {
                            hoof(10.72f + dx, low, sock, gap)
                        }
                    }
                }
            }
        }
    }
    val low = lerp(Deer, DeerDeep, 0.55f)
    // The far legs, a shade darker, behind the body; each outlined thinly.
    leg(J.HIND_FAR, J.HOCK_FAR, J.FETLOCK_HIND_FAR, FAR_HIND, fore = false, coat = DeerDeep, low = DeerDeep.shade(0.14f), sock = Cream.shade(0.22f), gap = 0.16f, gid = 100)
    leg(J.FORE_FAR, J.KNEE_FAR, J.FETLOCK_FORE_FAR, FAR_FORE, fore = true, coat = DeerDeep, low = DeerDeep.shade(0.14f), sock = Cream.shade(0.22f), gap = 0.16f, gid = 101)
    // A short white tail, its hair in tufts.
    joint(J.TAIL, 8.9f, 10.8f) {
        fill(Cream, gap = 0.15f) {
            moveTo(9.5f, 10.1f)
            cubicTo(8.9f, 8.8f, 7.8f, 8.1f, 6.7f, 8.2f)
            quadraticTo(6.9f, 8.65f, 6.3f, 9.05f)
            quadraticTo(6.95f, 9.35f, 6.75f, 9.95f)
            quadraticTo(7.45f, 10.05f, 7.6f, 10.75f)
            quadraticTo(8.3f, 10.9f, 8.9f, 11.7f)
            close()
        }
        line(DeerLight, 0.18f, Mono.Skip) {
            moveTo(7.3f, 9.05f)
            quadraticTo(8.1f, 9.5f, 8.6f, 10.3f)
        }
    }
    // The far antler, darker, behind the head.
    joint(J.NECK, 23f, 10f) {
        joint(J.DEER_HEAD, 26f, 5.4f) {
            fill(Antler.shade(0.2f), gap = 0.12f) { antler(27.9f, 3.25f, lean = 42f, size = 0.86f) }
        }
    }
    // The body, the neck, the head and the near legs, all one piece: their outline is drawn
    // first and they over it, so the legs and the neck come out of the body (outlined only
    // outside it) instead of being set under its edge.
    group(102) {
    fill(Deer, gap = 0.16f, edges = true) { deerBody() }
    // The pale underside from the flank to the chest.
    fill(DeerLight, Mono.Skip) {
        moveTo(14.2f, 13.42f)
        cubicTo(15.4f, 13.8f, 17f, 14.4f, 18.7f, 14.85f)
        cubicTo(20.5f, 15.3f, 22.5f, 15.5f, 24.3f, 15.1f)
        cubicTo(23.2f, 14.9f, 21.2f, 14.7f, 19.4f, 14.2f)
        cubicTo(17.4f, 13.65f, 15.8f, 13.2f, 14.2f, 13.42f)
        close()
    }
    // The coat is darker along the back, in three soft layers.
    for (k in 0..2) fill(DeerDeep.copy(alpha = 0.2f), Mono.Skip) {
        val low = k * 0.33f
        val back = Path().apply {
            moveTo(8f, 9f)
            lineTo(22f, 8f)
            lineTo(22f, 9.55f + low)
            cubicTo(19.8f, 10f + low, 18.8f, 10.75f + low, 17.2f, 10.8f + low)
            cubicTo(15f, 10.9f + low, 12.8f, 10.2f + low, 11f, 10.35f + low)
            cubicTo(9.8f, 10.5f + low, 9.2f, 11f + low, 8.4f, 11.6f)
            close()
        }
        op(Path().apply { deerBody() }, back, androidx.compose.ui.graphics.PathOperation.Intersect)
    }
    joint(J.NECK, 23f, 10f) {
        // Slender, its crest rising in a curve to the poll; set into the body: no light or
        // shade along its foot.
        fill(Deer, gap = 0.16f, edges = true, edgeShape = {
            moveTo(20.6f, 9.7f)
            cubicTo(22.5f, 8.8f, 23.7f, 7.2f, 24.3f, 4.6f)
            lineTo(26.8f, 5.6f)
            cubicTo(26.9f, 8f, 26.7f, 10.2f, 25.9f, 12.4f)
            lineTo(26f, 20f)
            lineTo(19.5f, 20f)
            close()
        }) {
            moveTo(20.6f, 9.7f)
            cubicTo(22.5f, 8.8f, 23.7f, 7.2f, 24.3f, 4.6f)
            lineTo(26.8f, 5.6f)
            cubicTo(26.9f, 8f, 26.7f, 10.2f, 25.9f, 12.4f)
            close()
        }
        joint(J.DEER_HEAD, 26f, 5.4f) {
            // The head: a round skull, a gentle bridge down to a soft blunt muzzle, a round
            // cheek; a bridle, a smile, a blush, a big eye. Where it is set on the neck it gets
            // no light or shade.
            fill(Deer, gap = 0.16f, edges = true, edgeShape = {
                val head = Path().apply { deerHead() }
                val neck = Path().apply { poly(24.3f, 4.9f, 27f, 6.4f, 28.4f, 7.2f, 28.2f, 10f, 23.4f, 10f) }
                op(head, neck, androidx.compose.ui.graphics.PathOperation.Union)
            }) { deerHead() }
        }
    }
    leg(J.HIND_NEAR, J.HOCK_NEAR, J.FETLOCK_HIND_NEAR, 0f, fore = false, coat = Deer, low = low, sock = Cream, gap = 0.16f, gid = 102)
    leg(J.FORE_NEAR, J.KNEE_NEAR, J.FETLOCK_FORE_NEAR, 0f, fore = true, coat = Deer, low = low, sock = Cream, gap = 0.16f, gid = 102)
    // The muscles under the coat: the shoulder blade and the round of the haunch.
    line(DeerDeep.copy(alpha = 0.45f), 0.26f, Mono.Skip) {
        moveTo(21f, 10.3f)
        cubicTo(20.2f, 11.6f, 20.3f, 13.1f, 21.2f, 14.5f)
        moveTo(13.2f, 10.7f)
        cubicTo(14.3f, 11.5f, 14.6f, 12.6f, 13.9f, 13.9f)
    }
    }
    // The harness: a blanket over the back, edged in gold with a fringe, the girth strap
    // (cut) under it; on the lead's blanket a gold star, on the other one a sprig of holly.
    line(Gold, 0.2f, Mono.Skip) {
        for (k in 0 until 8) {
            val x = 14.35f + k * 0.68f
            val y = 12.75f + 0.45f * sin(PI.toFloat() * (k + 0.5f) / 8f)
            seg(x, y, x - 0.05f, y + 0.55f)
        }
    }
    fill(Harness.shade(0.15f), Mono.Cut) { poly(16.35f, 10f, 17.25f, 10f, 17.3f, 14.46f, 16.4f, 14.2f) }
    fill(Harness, Mono.Skip, gap = 0.12f) { blanket() }
    line(Gold, 0.26f, Mono.Skip) {
        moveTo(14.28f, 12.45f)
        cubicTo(15.7f, 13.05f, 17.9f, 13.05f, 19.32f, 12.45f)
    }
    line(Harness.shade(0.3f), 0.16f, Mono.Skip) {
        moveTo(14.35f, 11.95f)
        cubicTo(15.7f, 12.5f, 17.9f, 12.5f, 19.3f, 11.95f)
    }
    if (leads) {
        fill(Gold, Mono.Skip) { star(16.8f, 11.1f, 0.75f) }
    } else {
        fill(Holly, Mono.Skip) {
            oval(16.3f, 10.95f, 0.62f, 0.32f)
            oval(17.3f, 11.1f, 0.62f, 0.32f)
        }
        fill(Gold, Mono.Skip) {
            circle(16.7f, 11.4f, 0.24f)
            circle(17f, 11.05f, 0.24f)
        }
    }
    // The trace along its side from the collar to the ring on the girth; from there on it is
    // drawn across the tabs, as the reins are (see the ropes). A ring on the pad for the reins.
    line(Gold, 0.24f, gap = 0.08f) { circle(SleighTrain.TUG.x, SleighTrain.TUG.y, SleighTrain.RING) }
    line(Leather, SleighTrain.TRACE_WIDE, Mono.Skip, gap = SleighTrain.ROPE_EDGE) {
        moveTo(23.2f, 11.2f)
        cubicTo(21.4f, 12.3f, 19.4f, 13.05f, 17.3f, 13.25f)
    }
    line(Leather, SleighTrain.TRACE_WIDE * 1.55f, Mono.Skip, gap = SleighTrain.ROPE_EDGE) { seg(17.32f, 13.25f, 18.1f, 13.18f) }
    line(Gold, 0.24f, Mono.Skip, gap = 0.08f) { seg(18.48f, 12.88f, 18.55f, 13.42f) }
    fill(GoldDeep, gap = 0.08f) { round(16.2f, 9.72f, 1.2f, 0.36f, 0.18f) }
    line(Gold, 0.2f, gap = 0.08f) { oval(SleighTrain.TERRET.x, SleighTrain.TERRET.y, 0.28f, 0.42f) }
    if (!leads) over {
        // The reins run through it: its near side goes over them.
        line(Gold, 0.2f, gap = 0.08f) {
            arcTo(Rect(SleighTrain.TERRET.x - 0.28f, SleighTrain.TERRET.y - 0.42f, SleighTrain.TERRET.x + 0.28f, SleighTrain.TERRET.y + 0.42f), -80f, 160f, true)
        }
    }
    // On the neck and head, which lift, lower and turn together.
    joint(J.NECK, 23f, 10f) {
        // The mane: long pale hair from the jaw to the chest, in locks.
        fill(Cream) {
            moveTo(25.2f, 6.4f)
            quadraticTo(26.1f, 7f, 27.2f, 7.1f)
            quadraticTo(27.6f, 7.6f, 27.35f, 8.5f)
            quadraticTo(28f, 9.1f, 27.6f, 10.1f)
            quadraticTo(28f, 10.9f, 27.4f, 11.8f)
            quadraticTo(27.5f, 12.8f, 26.7f, 13.5f)
            quadraticTo(26.4f, 14.2f, 25.6f, 14.5f)
            quadraticTo(25.5f, 13.7f, 24.9f, 13.2f)
            quadraticTo(25.1f, 12.3f, 24.6f, 11.7f)
            quadraticTo(25.2f, 11f, 24.9f, 10.2f)
            quadraticTo(25.5f, 9.6f, 25.1f, 8.8f)
            quadraticTo(25.5f, 8.2f, 25.2f, 7.4f)
            quadraticTo(25.4f, 7f, 25.2f, 6.4f)
            close()
        }
        line(DeerLight, 0.2f, Mono.Skip) {
            moveTo(26.7f, 7.9f)
            quadraticTo(26.8f, 8.6f, 26.4f, 9.5f)
            moveTo(26.6f, 10.6f)
            quadraticTo(26.6f, 11.6f, 26f, 12.5f)
        }
        if (leads) {
            // A green scarf with white stripes wound round the neck, its fringed ends flying back.
            joint(J.SCARF, 23.5f, 7.05f) {
                fill(Mitten.shade(0.12f), gap = 0.14f) {
                    moveTo(23.8f, 7f)
                    cubicTo(22.8f, 7.3f, 22.3f, 8.35f, 21.1f, 8.3f)
                    lineTo(21.15f, 9.4f)
                    cubicTo(22.7f, 9.5f, 23.3f, 8.6f, 24f, 8.2f)
                    close()
                }
                fill(Mitten, gap = 0.14f) {
                    moveTo(23.9f, 6.5f)
                    cubicTo(22.7f, 5.95f, 21.7f, 7f, 20.3f, 6.35f)
                    lineTo(19.95f, 7.5f)
                    cubicTo(21.4f, 8.1f, 22.4f, 7.15f, 23.6f, 7.8f)
                    close()
                }
                line(Color.White, 0.24f, Mono.Skip) {
                    seg(21.15f, 6.62f, 20.85f, 7.72f)
                    seg(22.35f, 6.5f, 22.15f, 7.55f)
                    seg(21.9f, 8.25f, 22.1f, 9.3f)
                }
                line(Mitten.shade(0.2f), 0.16f, Mono.Skip) {
                    for (k in 0..3) {
                        seg(20.27f - k * 0.1f, 6.45f + k * 0.32f, 19.75f - k * 0.1f, 6.35f + k * 0.34f)
                        seg(21.12f, 8.4f + k * 0.3f, 20.6f, 8.45f + k * 0.32f)
                    }
                }
            }
            fill(Mitten, gap = 0.14f) {
                moveTo(23.75f, 6.05f)
                cubicTo(24.8f, 7f, 26.3f, 7.45f, 27.65f, 7f)
                cubicTo(28.15f, 7.35f, 28.05f, 8.3f, 27.5f, 8.6f)
                cubicTo(25.8f, 9.05f, 23.9f, 8.5f, 22.85f, 7.45f)
                cubicTo(22.75f, 6.85f, 23.2f, 6.2f, 23.75f, 6.05f)
                close()
            }
            line(Color.White, 0.24f, Mono.Skip) {
                moveTo(24.6f, 6.75f)
                quadraticTo(24.15f, 7.4f, 24.1f, 8.2f)
                moveTo(25.8f, 7.2f)
                quadraticTo(25.4f, 7.9f, 25.45f, 8.68f)
                moveTo(27f, 7.2f)
                quadraticTo(26.75f, 7.9f, 26.85f, 8.68f)
            }
        }
        joint(J.DEER_HEAD, 26f, 5.4f) {
        fill(Antler, gap = 0.12f, edges = true) { antler(26.7f, 3.35f, lean = 0f, size = 1f) }
        // A tuft of hair over the brow.
        fill(DeerDeep) {
            moveTo(26.2f, 3.2f)
            quadraticTo(26.9f, 2.6f, 27.7f, 2.85f)
            quadraticTo(28.2f, 3.1f, 28.7f, 3.75f)
            quadraticTo(28f, 3.6f, 27.7f, 3.65f)
            quadraticTo(27.4f, 3.45f, 27f, 3.75f)
            quadraticTo(26.8f, 3.4f, 26.2f, 3.2f)
            close()
        }
        // The ear laid back.
        joint(J.EAR, 25.9f, 4.4f) {
            fill(DeerDeep, gap = 0.15f) {
                moveTo(26.2f, 3.9f)
                cubicTo(25.2f, 3.1f, 23.9f, 3.2f, 23.1f, 3.8f)
                cubicTo(23.8f, 4.6f, 24.9f, 5f, 25.9f, 4.8f)
                close()
            }
            fill(Rosy, Mono.Skip) {
                moveTo(25.6f, 4.1f)
                cubicTo(24.9f, 3.7f, 24.3f, 3.7f, 23.9f, 3.9f)
                cubicTo(24.4f, 4.3f, 25f, 4.5f, 25.6f, 4.5f)
                close()
            }
        }
        fill(DeerLight, Mono.Skip) { oval(31.3f, 6.05f, 1.4f, 0.98f) }
        line(Hoof, 0.15f, Mono.Skip) {
            moveTo(30.2f, 6.85f)
            cubicTo(30.7f, 7.2f, 31.3f, 7.15f, 31.7f, 6.8f)
        }
        fill(Rosy.copy(alpha = 0.7f), Mono.Skip) { oval(28.7f, 6.35f, 0.55f, 0.36f) }
        line(Harness, 0.28f, Mono.Skip) {
            moveTo(29.95f, 4f)
            lineTo(30.15f, 7.15f)
            moveTo(30.1f, 6.2f)
            cubicTo(28.9f, 5.95f, 27.3f, 5.75f, 26.2f, 4.5f)
        }
        line(Gold, 0.18f, Mono.Skip, gap = 0.07f) { circle(SleighTrain.BIT.x, SleighTrain.BIT.y, SleighTrain.SMALL_RING) }
        joint(J.EYE, 28.3f, 4.75f) {
            fill(Color.White, Mono.Cut) { oval(28.3f, 4.75f, 0.5f, 0.56f) }
            joint(J.PUPIL, 28.4f, 4.8f) {
                fill(Eye, Mono.Skip) { oval(28.38f, 4.8f, 0.4f, 0.47f) }
                fill(Color.White, Mono.Skip) {
                    circle(28.52f, 4.6f, 0.15f)
                    circle(28.24f, 4.98f, 0.07f)
                }
            }
            line(Eye, 0.17f, Mono.Skip) {
                moveTo(27.45f, 4.55f)
                quadraticTo(27.75f, 4.2f, 28.3f, 4.17f)
                quadraticTo(28.7f, 4.2f, 28.85f, 4.5f)
                seg(27.75f, 4.33f, 27.4f, 4.15f)
            }
        }
        if (leads) {
            // The red nose, glowing, in its colour even in the silhouette.
            fill(CandyRed.copy(alpha = 0.14f), Mono.Own, lit = true) { circle(32.5f, 5.6f, 2.1f) }
            fill(CandyRed.copy(alpha = 0.2f), Mono.Own, lit = true) { circle(32.5f, 5.6f, 1.5f) }
            fill(CandyRed, Mono.Own, lit = true) { circle(32.5f, 5.6f, 0.95f) }
            fill(Color.White.copy(alpha = 0.75f), Mono.Own, lit = true) { circle(32.2f, 5.3f, 0.3f) }
        } else {
            fill(Hoof) { oval(32.3f, 5.5f, 0.68f, 0.58f) }
            fill(Color.White.copy(alpha = 0.5f), Mono.Skip) { circle(32.1f, 5.3f, 0.18f) }
        }
        }
    }
    // The collar lying round the foot of the neck, edged in gold, with three bells under it.
    fun collar(dy: Float): Path.() -> Unit = {
        moveTo(21.45f - 0.35f * dy, 8.75f + dy)
        cubicTo(21.9f - 0.3f * dy, 10.5f + dy, 23.9f, 11.65f + dy, 26.75f, 11.45f + dy)
    }
    line(Harness, 1.05f, Mono.Cut, gap = 0.12f, body = collar(0f))
    line(Gold, 0.18f, Mono.Skip, body = collar(-0.4f))
    line(Gold, 0.18f, Mono.Skip, body = collar(0.4f))
    for (k in 0..2) {
        val x = floatArrayOf(22.4f, 23.75f, 25.25f)[k]
        val y = floatArrayOf(11f, 11.95f, 12.4f)[k]
        fill(Gold, gap = 0.13f) { circle(x, y, 0.5f) }
        fill(Color.White.copy(alpha = 0.55f), Mono.Skip) { circle(x - 0.16f, y - 0.18f, 0.13f) }
        line(GoldDeep.shade(0.35f), 0.12f, Mono.Skip) { seg(x - 0.3f, y + 0.16f, x + 0.3f, y + 0.16f) }
    }
    // The ring at its front the next reindeer's trace is made fast to.
    line(Gold, 0.24f, gap = 0.08f) { circle(SleighTrain.COLLAR.x, SleighTrain.COLLAR.y, SleighTrain.RING) }
    fill(GoldDeep, Mono.Skip, gap = 0.08f) { round(26.45f, 11.5f, 0.5f, 0.6f, 0.2f) }
}

/** The blanket on a reindeer's back, following it, its lower edge hanging in a curve. */
private fun Path.blanket() {
    moveTo(14.55f, 9.92f)
    cubicTo(15.9f, 10.15f, 17.6f, 10.15f, 19f, 9.68f)
    cubicTo(19.35f, 10.7f, 19.45f, 11.8f, 19.4f, 12.65f)
    cubicTo(17.9f, 13.3f, 15.7f, 13.3f, 14.2f, 12.65f)
    cubicTo(14.15f, 11.7f, 14.25f, 10.7f, 14.55f, 9.92f)
    close()
}

/** The pastern in its white sock and the broad cloven hoof of a leg whose fetlock is at [x]. */
private fun Figure.hoof(x: Float, low: Color, sock: Color, gap: Float) {
    fill(low, gap = gap) { poly(x - 0.4f, 20.65f, x + 0.4f, 20.6f, x + 0.98f, 21.6f, x + 0.15f, 21.8f) }
    fill(low, gap = gap) { circle(x, 20.75f, 0.42f) }
    // The hoof: two toes, the split between them a lighter line; a dewclaw behind.
    fill(Hoof, gap = gap) {
        moveTo(x + 0.05f, 21.5f)
        lineTo(x + 1f, 21.35f)
        cubicTo(x + 1.4f, 21.7f, x + 1.68f, 22.15f, x + 1.74f, 22.6f)
        lineTo(x + 0.02f, 22.6f)
        cubicTo(x - 0.05f, 22.2f, x - 0.02f, 21.8f, x + 0.05f, 21.5f)
        close()
    }
    line(Hoof.tint(0.3f), 0.1f, Mono.Skip) {
        moveTo(x + 0.62f, 21.75f)
        quadraticTo(x + 0.95f, 22.1f, x + 1.02f, 22.55f)
    }
    fill(Hoof) { circle(x - 0.36f, 21.35f, 0.17f) }
    // The sock, its hair falling over the hoof in points.
    fill(sock) {
        moveTo(x - 0.42f, 20.75f)
        quadraticTo(x - 0.1f, 20.35f, x + 0.4f, 20.6f)
        lineTo(x + 1f, 21.45f)
        lineTo(x + 0.78f, 21.72f)
        lineTo(x + 0.52f, 21.55f)
        lineTo(x + 0.3f, 21.88f)
        lineTo(x + 0.08f, 21.6f)
        close()
    }
}

/**
 * A bullfinch, facing right, its feet at (0, 0): a round grey back, a rosy breast and
 * cheeks, a black cap, wings and tail, a stubby beak.
 */
private fun bullfinch() = figure {
    root(0f, -1.6f)
    joint(J.BIRD_TAIL, -1.2f, -1.3f) {
        fill(BirdBlack, gap = 0.1f) {
            moveTo(-0.9f, -1.85f)
            cubicTo(-1.8f, -1.6f, -2.6f, -1.25f, -3.35f, -0.75f)
            lineTo(-2.95f, -0.6f)
            lineTo(-3f, -0.25f)
            cubicTo(-2.2f, -0.45f, -1.5f, -0.65f, -0.8f, -0.8f)
            close()
        }
        line(BirdGrey, 0.09f, Mono.Skip) { seg(-1.2f, -1.3f, -2.8f, -0.65f) }
    }
    joint(J.BIRD_LEGS, 0f, -0.45f) {
        line(Color(0xFF6B4632), 0.17f) {
            seg(-0.3f, -0.55f, -0.35f, -0.08f)
            seg(0.35f, -0.55f, 0.4f, -0.08f)
            moveTo(-0.62f, 0f)
            quadraticTo(-0.35f, -0.18f, -0.02f, 0f)
            moveTo(0.12f, 0f)
            quadraticTo(0.4f, -0.18f, 0.72f, 0f)
        }
    }
    // The plump body: grey above, rosy in front, white under the tail.
    fill(BirdGrey, gap = 0.12f) {
        moveTo(-1.45f, -1.45f)
        cubicTo(-1.35f, -2.7f, -0.4f, -3.4f, 0.7f, -3.35f)
        cubicTo(1.75f, -3.1f, 2.05f, -2.1f, 1.75f, -1.35f)
        cubicTo(1.4f, -0.55f, 0.6f, -0.3f, -0.2f, -0.38f)
        cubicTo(-0.95f, -0.45f, -1.45f, -0.85f, -1.45f, -1.45f)
        close()
    }
    fill(BirdRed, Mono.Skip) {
        moveTo(0.5f, -3.3f)
        cubicTo(1.75f, -3.2f, 2.05f, -2.1f, 1.75f, -1.35f)
        cubicTo(1.4f, -0.6f, 0.7f, -0.35f, 0.05f, -0.42f)
        cubicTo(-0.5f, -0.9f, -0.5f, -2.2f, 0.5f, -3.3f)
        close()
    }
    fill(SnowWhite, Mono.Skip) {
        moveTo(-1.35f, -1f)
        cubicTo(-0.9f, -0.95f, -0.3f, -0.8f, 0.05f, -0.42f)
        cubicTo(-0.6f, -0.3f, -1.15f, -0.55f, -1.35f, -1f)
        close()
    }
    line(BirdRed.shade(0.22f), 0.09f, Mono.Skip) {
        for (k in 0 until 4) {
            val x = floatArrayOf(0.75f, 1.2f, 0.95f, 0.55f)[k]
            val y = floatArrayOf(-1.9f, -1.55f, -1.1f, -1.4f)[k]
            moveTo(x - 0.16f, y - 0.08f)
            quadraticTo(x, y + 0.1f, x + 0.16f, y - 0.08f)
        }
    }
    joint(J.BIRD_WING, -0.2f, -2f) {
        fill(BirdBlack, gap = 0.1f) {
            moveTo(0.15f, -2.5f)
            cubicTo(-0.9f, -2.75f, -1.9f, -2f, -2.75f, -0.95f)
            quadraticTo(-2.1f, -1.05f, -1.75f, -1f)
            quadraticTo(-1.35f, -0.85f, -0.95f, -0.95f)
            cubicTo(-0.25f, -1.1f, 0.35f, -1.7f, 0.15f, -2.5f)
            close()
        }
        fill(BirdGrey.shade(0.1f), Mono.Skip) {
            moveTo(0.05f, -2.4f)
            cubicTo(-0.6f, -2.55f, -1.1f, -2.2f, -1.45f, -1.85f)
            cubicTo(-0.9f, -1.75f, -0.2f, -1.8f, 0.05f, -2.4f)
            close()
        }
        line(Color(0xFFE8ECF2), 0.2f, Mono.Cut) {
            moveTo(-0.15f, -1.72f)
            quadraticTo(-0.9f, -1.45f, -1.6f, -1.55f)
        }
        line(BirdGrey, 0.08f, Mono.Skip) {
            seg(-1.1f, -1.25f, -2f, -1.15f)
            seg(-0.8f, -1.15f, -1.5f, -1f)
        }
    }
    joint(J.BIRD_HEAD, 0.6f, -2.5f) {
        fill(BirdRed, gap = 0.1f) {
            moveTo(-0.2f, -2.9f)
            cubicTo(-0.3f, -3.9f, 0.5f, -4.35f, 1.15f, -4.2f)
            cubicTo(1.8f, -4.05f, 2.1f, -3.4f, 1.85f, -2.8f)
            cubicTo(1.6f, -2.2f, 0.9f, -2f, 0.35f, -2.15f)
            cubicTo(0f, -2.3f, -0.15f, -2.55f, -0.2f, -2.9f)
            close()
        }
        fill(BirdBlack, Mono.Skip) {
            moveTo(-0.25f, -3.15f)
            cubicTo(-0.25f, -4f, 0.5f, -4.45f, 1.2f, -4.28f)
            cubicTo(1.75f, -4.1f, 2.05f, -3.65f, 2f, -3.05f)
            lineTo(1.95f, -2.65f)
            quadraticTo(1.6f, -2.65f, 1.5f, -2.95f)
            cubicTo(1.1f, -3.3f, 0.4f, -3.45f, -0.25f, -3.15f)
            close()
        }
        line(BirdGrey, 0.13f, Mono.Skip) {
            moveTo(0.35f, -4f)
            quadraticTo(0.8f, -4.2f, 1.25f, -4f)
        }
        fill(BirdBlack.tint(0.16f), gap = 0.08f) {
            moveTo(1.82f, -3.3f)
            quadraticTo(2.25f, -3.28f, 2.4f, -2.92f)
            quadraticTo(2.15f, -2.72f, 1.85f, -2.78f)
            close()
        }
        joint(J.BIRD_EYE, 1.1f, -2.95f) {
            fill(BirdBlack.shade(0.4f), Mono.Cut) { circle(1.2f, -3.2f, 0.22f) }
            fill(Color.White, Mono.Skip) { circle(1.27f, -3.28f, 0.085f) }
        }
    }
}

/**
 * An owl, facing right, its feet at (0, 0): a round brown body with a pale speckled breast,
 * a big round head with ear tufts and a pale face, two big amber eyes, a hooked beak.
 */
private fun owl() = figure {
    root(0f, -2f)
    joint(J.BIRD_TAIL, -0.8f, -0.8f) {
        fill(OwlDark, gap = 0.1f) {
            moveTo(-0.6f, -1.4f)
            cubicTo(-1.2f, -0.9f, -1.7f, -0.3f, -2f, 0.3f)
            quadraticTo(-1.5f, 0.45f, -1.15f, 0.25f)
            lineTo(-0.35f, -0.5f)
            close()
        }
        line(OwlBrown.tint(0.2f), 0.09f, Mono.Skip) {
            seg(-1.55f, -0.2f, -1.05f, 0f)
            seg(-1.25f, -0.6f, -0.75f, -0.35f)
        }
    }
    joint(J.BIRD_LEGS, 0f, -0.4f) {
        fill(OwlLight, gap = 0.08f) {
            oval(-0.3f, -0.34f, 0.36f, 0.34f)
            oval(0.45f, -0.34f, 0.36f, 0.34f)
        }
        line(OwlDark, 0.13f) {
            for (x in floatArrayOf(-0.3f, 0.45f)) {
                seg(x - 0.22f, 0.02f, x - 0.16f, -0.18f)
                seg(x, 0.04f, x, -0.18f)
                seg(x + 0.22f, 0.02f, x + 0.16f, -0.18f)
            }
        }
    }
    fill(OwlBrown, gap = 0.12f) {
        moveTo(-0.9f, -3.9f)
        cubicTo(-1.75f, -2.9f, -1.75f, -1.2f, -0.85f, -0.5f)
        cubicTo(-0.2f, -0.1f, 0.8f, -0.15f, 1.3f, -0.75f)
        cubicTo(1.95f, -1.6f, 1.8f, -3.1f, 1.2f, -3.9f)
        close()
    }
    fill(OwlLight, Mono.Skip) {
        moveTo(0.05f, -3.6f)
        cubicTo(-0.6f, -2.6f, -0.55f, -1.1f, 0.2f, -0.4f)
        cubicTo(0.9f, -0.35f, 1.35f, -0.7f, 1.55f, -1.3f)
        cubicTo(1.8f, -2.2f, 1.6f, -3.1f, 1.2f, -3.7f)
        close()
    }
    line(OwlDark.copy(alpha = 0.75f), 0.11f, Mono.Skip) {
        for (r in 0 until 4) for (k in 0 until 3 - (r % 2)) {
            val x = 0.12f + 0.5f * k + 0.25f * (r % 2)
            val y = -2.75f + 0.52f * r
            moveTo(x - 0.16f, y - 0.12f)
            quadraticTo(x, y + 0.12f, x + 0.16f, y - 0.12f)
        }
    }
    joint(J.BIRD_WING, -0.3f, -3f) {
        // The folded wing: rows of feathers down to the long ones.
        fill(OwlBrown.shade(0.16f), gap = 0.1f) {
            moveTo(-0.35f, -3.7f)
            cubicTo(-1.5f, -3.4f, -1.95f, -2f, -1.75f, -0.45f)
            quadraticTo(-1.45f, -0.55f, -1.3f, -0.8f)
            quadraticTo(-1.05f, -0.65f, -0.9f, -1f)
            quadraticTo(-0.6f, -0.95f, -0.5f, -1.35f)
            cubicTo(-0.1f, -2f, 0.1f, -3f, -0.35f, -3.7f)
            close()
        }
        line(OwlDark, 0.09f, Mono.Skip) {
            for (r in 0 until 3) for (k in 0 until 2 + (r % 2)) {
                val x = -0.95f + 0.42f * k - 0.16f * (r % 2) - 0.12f * r
                val y = -2.85f + 0.55f * r
                moveTo(x - 0.17f, y - 0.1f)
                quadraticTo(x, y + 0.2f, x + 0.17f, y - 0.1f)
            }
            seg(-1.3f, -0.85f, -1.35f, -1.4f)
            seg(-0.9f, -1.05f, -0.95f, -1.5f)
        }
        fill(OwlLight, Mono.Skip) {
            circle(-0.65f, -3.2f, 0.1f)
            circle(-1.15f, -2.9f, 0.09f)
            circle(-0.3f, -2.75f, 0.09f)
        }
    }
    joint(J.BIRD_HEAD, 0.2f, -3.4f) {
        // A broad head with ear tufts, dark at their tips.
        fill(OwlBrown, gap = 0.12f) {
            moveTo(-1.1f, -4.4f)
            cubicTo(-1.15f, -5.1f, -1.2f, -5.8f, -1.15f, -6.35f)
            quadraticTo(-0.65f, -5.95f, -0.2f, -5.65f)
            quadraticTo(0.3f, -5.78f, 0.85f, -5.62f)
            quadraticTo(1.3f, -5.95f, 1.75f, -6.3f)
            cubicTo(1.85f, -5.7f, 1.85f, -5.1f, 1.75f, -4.4f)
            cubicTo(1.6f, -3.3f, 0.9f, -2.95f, 0.35f, -2.95f)
            cubicTo(-0.3f, -2.95f, -1f, -3.3f, -1.1f, -4.4f)
            close()
        }
        fill(OwlDark, Mono.Skip) {
            poly(-1.12f, -6.28f, -0.62f, -5.9f, -1.08f, -5.55f)
            poly(1.73f, -6.22f, 1.25f, -5.88f, 1.73f, -5.5f)
        }
        // The face: two pale discs meeting over the beak, their dark rim, brows between them.
        fill(OwlDark, Mono.Skip) {
            circle(-0.12f, -4.3f, 0.96f)
            circle(1f, -4.3f, 0.9f)
        }
        fill(OwlLight, Mono.Skip) {
            circle(-0.1f, -4.28f, 0.84f)
            circle(1f, -4.28f, 0.78f)
        }
        fill(OwlBrown.tint(0.1f), Mono.Skip) {
            moveTo(-0.85f, -5.15f)
            quadraticTo(-0.05f, -5f, 0.45f, -4.3f)
            quadraticTo(0.9f, -5f, 1.65f, -5.1f)
            quadraticTo(0.9f, -5.45f, 0.42f, -5.2f)
            quadraticTo(-0.1f, -5.5f, -0.85f, -5.15f)
            close()
        }
        joint(J.BIRD_EYE, 0.55f, -4.35f) {
            fill(OwlIris, Mono.Cut, lit = true) {
                circle(1f, -4.28f, 0.5f)
                circle(-0.08f, -4.28f, 0.52f)
            }
            fill(BirdBlack, Mono.Skip) {
                circle(1.04f, -4.28f, 0.29f)
                circle(-0.02f, -4.28f, 0.3f)
            }
            fill(Color.White, Mono.Skip, lit = true) {
                circle(1.14f, -4.41f, 0.1f)
                circle(0.09f, -4.41f, 0.1f)
            }
        }
        fill(OwlBeak, gap = 0.06f) {
            moveTo(0.28f, -4.12f)
            quadraticTo(0.48f, -4.3f, 0.68f, -4.12f)
            quadraticTo(0.72f, -3.7f, 0.48f, -3.4f)
            quadraticTo(0.24f, -3.7f, 0.28f, -4.12f)
            close()
        }
    }
}

// ------------------------------------------------------------------------------ drawing

/** Drawing by night (the dark theme): colours by moonlight, the lights bright. */
private var nightNow = false

/**
 * A colour by moonlight: darker and bluer, its own hue kept and a little richer (a red coat
 * deep red, a reindeer warm brown, white snow pale blue; not grey). The blue is a filter,
 * not a wash over everything: a wash would dull the warm colours to grey. The lights are not
 * changed (see [Part.lit]).
 */
private fun moon(c: Color): Color {
    val l = 0.299f * c.red + 0.587f * c.green + 0.114f * c.blue
    fun ch(v: Float, k: Float, add: Float) = ((v + (v - l) * 0.15f) * k + add).coerceIn(0f, 1f)
    return Color(ch(c.red, 0.72f, 0.01f), ch(c.green, 0.72f, 0.02f), ch(c.blue, 0.88f, 0.06f), c.alpha)
}

/** The moon's light on the lit edges. */
private val MoonRim = Color(0xFFD6E4FF)
/** A shadow on the snow by moonlight. */
private val MoonShadow = Color(0xFF0A1226)

/** The sun's light on the lit edges, and the shadows on the snow by day (blue, as on snow). */
private val SunRim = Color(0xFFFFF2D2)
private val SunShadow = Color(0xFF4A6390)

/**
 * A shadow cast on the snow: a point h above the ground lands run·h along from its foot and
 * drop·h nearer, below the ground line. By night the moon is low on the right, the shadows
 * long to the left; by day the sun is high on the left, the shadows short to the right.
 */
private fun castMatrix(run: Float, drop: Float) = Matrix().apply {
    val g = SleighTrain.GROUND
    values[0] = 1f
    values[1] = 0f
    values[4] = -run
    values[5] = -drop
    values[12] = run * g
    values[13] = (1f + drop) * g
}
private val nightCast = castMatrix(-0.55f, 0.12f)
private val dayCast = castMatrix(0.3f, 0.09f)

/** [c] as it is seen now: by moonlight at night. */
private fun seen(c: Color): Color = if (nightNow) moon(c) else c

/** A soft glow of [color] round ([cx], [cy]), [radius] out. */
private fun DrawScope.glow(cx: Float, cy: Float, radius: Float, color: Color, alpha: Float) {
    drawCircle(
        androidx.compose.ui.graphics.Brush.radialGradient(
            listOf(color.copy(alpha = alpha), color.copy(alpha = alpha * 0.35f), Color.Transparent),
            center = Offset(cx, cy), radius = radius,
        ),
        radius, Offset(cx, cy),
    )
}

private val strokeRound = Stroke(width = 1f, cap = StrokeCap.Round, join = StrokeJoin.Round)

/** The joints' places just now, for one figure at a time (drawing is on one thread). */
internal class JointPlaces {
    val a = FloatArray(J.COUNT)
    val b = FloatArray(J.COUNT)
    val c = FloatArray(J.COUNT)
    val d = FloatArray(J.COUNT)
    val e = FloatArray(J.COUNT)
    val f = FloatArray(J.COUNT)
    val still = BooleanArray(J.COUNT)
    val matrix = Array(J.COUNT) { Matrix() }

    fun place(fig: FigureData, pose: FloatArray) {
        for (j in 0 until J.COUNT) {
            val k = j * 5
            val turn = pose[k]
            val dx = pose[k + 1]
            val dy = pose[k + 2]
            val sx = pose[k + 3]
            val sy = pose[k + 4]
            val px = fig.pivotX[j]
            val py = fig.pivotY[j]
            val r = turn * (PI / 180.0).toFloat()
            val co = cos(r)
            val si = sin(r)
            val la = co * sx
            val lb = si * sx
            val lc = -si * sy
            val ld = co * sy
            val le = px + dx - (la * px + lc * py)
            val lf = py + dy - (lb * px + ld * py)
            val p = fig.parent[j]
            if (j == J.ROOT || p < 0) {
                a[j] = la; b[j] = lb; c[j] = lc; d[j] = ld; e[j] = le; f[j] = lf
            } else {
                a[j] = a[p] * la + c[p] * lb
                b[j] = b[p] * la + d[p] * lb
                c[j] = a[p] * lc + c[p] * ld
                d[j] = b[p] * lc + d[p] * ld
                e[j] = a[p] * le + c[p] * lf + e[p]
                f[j] = b[p] * le + d[p] * lf + f[p]
            }
            still[j] = a[j] == 1f && b[j] == 0f && c[j] == 0f && d[j] == 1f && e[j] == 0f && f[j] == 0f
            val v = matrix[j].values
            v[0] = a[j]; v[1] = b[j]; v[4] = c[j]; v[5] = d[j]; v[12] = e[j]; v[13] = f[j]
        }
    }

    fun x(j: Int, px: Float, py: Float) = a[j] * px + c[j] * py + e[j]
    fun y(j: Int, px: Float, py: Float) = b[j] * px + d[j] * py + f[j]
}

private val placed = JointPlaces()
private val neighbour = JointPlaces()

/** How the figures are bent, and the bend of the one being drawn (null: it does not bend). */
private val bends = Array(TrainPose.FIGURES) { Bend() }
private var bendNow: Bend? = null

/** What figure [f] is drawn with from here on. */
private fun bendOf(f: Int, pose: TrainPose) {
    bendNow = if (f == 2 || f == 3) bends[f].also { it.take(pose, f) } else null
}

/** Draw a part whole, only its outline ring, or only its body (for limbs, see [Part.group]). */
private const val WHOLE = 0
private const val RING = 1
private const val BODY = 2

private fun DrawScope.part(p: Part, coloured: Boolean, plain: Color, alpha: Float = 1f, mode: Int = WHOLE) {
    val own = coloured || p.mono == Mono.Own
    if (!own && p.mono == Mono.Skip) return
    val color = (if (own) (if (nightNow) p.nightColor else p.color) ?: return else plain)
        .let { if (alpha < 1f) it.copy(alpha = it.alpha * alpha) else it }
    val bend = bendNow
    val shape = p.bent(p.lineShape ?: p.path, bend)
    val style = if (p.dash > 0f) dashed(p) else Fill
    if (!own && p.mono == Mono.Cut) {
        if (mode != RING) drawPath(shape, Color.Black, style = style, blendMode = BlendMode.Clear)
        return
    }
    val shades = if (nightNow) p.nightShades else p.dayShades
    if (mode != BODY) {
        p.ringShape?.let {
            val ring = p.bent(it, bend)
            if (own) drawPath(ring, shades.ring.copy(alpha = color.alpha)) else drawPath(ring, Color.Black, blendMode = BlendMode.Clear)
        }
        p.edgeShapeRound?.let { drawPath(it, (if (own) shades.edge else plain.shade(0.7f)).copy(alpha = color.alpha)) }
    }
    if (mode == RING) return
    drawPath(shape, color, style = style)
    // In colour each larger part has a side away from the light, in a deeper shade of its
    // own colour, and an edge the light falls on: the moon's cool light by night, the sun's
    // warm light by day.
    if (coloured) {
        (if (nightNow) p.nightShaded else p.dayShaded)?.let {
            drawPath(p.bent(it, bend), shades.dark.copy(alpha = (if (nightNow) 0.5f else 0.42f) * alpha))
        }
        (if (nightNow) p.nightLit else p.dayLit)?.let {
            drawPath(p.bent(it, bend), (if (nightNow) MoonRim.copy(alpha = 0.42f * alpha) else SunRim.copy(alpha = 0.38f * alpha)))
        }
    }
}

private fun dashed(p: Part) =
    Stroke(p.stroke, cap = strokeRound.cap, join = strokeRound.join, pathEffect = PathEffect.dashPathEffect(floatArrayOf(p.dash, p.dash)))

/** The silhouette of a part, for its shadow (cut details and colour-only ones left out). */
private fun DrawScope.shade(p: Part) {
    if (p.color == null || p.mono == Mono.Cut || p.mono == Mono.Skip) return
    drawPath(p.bent(p.lineShape ?: p.path, bendNow), if (nightNow) MoonShadow else SunShadow, style = if (p.dash > 0f) dashed(p) else Fill)
}

private fun DrawScope.parts(fig: FigureData, at: JointPlaces, coloured: Boolean, plain: Color, alpha: Float = 1f, hide: Int = -1, over: Boolean = false) {
    fun one(p: Part, mode: Int) {
        // What is put away (Santa's clock) is not drawn.
        if (p.joint == hide || p.over != over) return
        if (at.still[p.joint]) part(p, coloured, plain, alpha, mode)
        else withTransform({ transform(at.matrix[p.joint]) }) { part(p, coloured, plain, alpha, mode) }
    }
    val all = fig.parts
    var i = 0
    while (i < all.size) {
        val g = all[i].group
        if (g < 0) {
            one(all[i], WHOLE)
            i++
            continue
        }
        // A limb: the outline round all of it first, then its segments over it, so no
        // line is left across it at the joints.
        var j = i
        while (j < all.size && all[j].group == g) j++
        for (k in i until j) one(all[k], RING)
        for (k in i until j) one(all[k], BODY)
        i = j
    }
}

/**
 * Draws tab [index] of the train in a tab [width] by [height] (pixels), the figure at most
 * [tallest] tall in the middle of it, posed as [pose]: the joints to the neighbours, the
 * bullfinch wherever it is, and, while the train goes, the trees and the wind going by and
 * the snow thrown up behind. From [colourFrom] to [colourTo] along x it is in its colours,
 * elsewhere a silhouette in [plain]. The cut-out details clear what is under them, so this
 * is drawn on a layer of its own (the tab's).
 */
fun DrawScope.drawSleighTab(
    index: Int,
    width: Float,
    height: Float,
    tallest: Float,
    plain: Color,
    colourFrom: Float,
    colourTo: Float,
    pose: TrainPose = TrainPose.Rest,
    /** Which of it: the figures, what is behind them (ropes, trees, wind), or both. */
    layers: Int = SleighLayers.ALL,
    /**
     * By night (the dark theme): the colours by moonlight, the lantern, the bulbs and the
     * red nose glowing, an owl instead of the bullfinch.
     */
    night: Boolean = false,
    /**
     * How far past the sides of the tab it is drawn (pixels). A tab shows its own part of the
     * train, cut at its sides; what goes over the figures as a whole (the legibility border)
     * is made with the ropes going on past the sides, so it has no end of a rope there.
     */
    bleed: Float = 0f,
) {
    nightNow = night
    val count = SleighTrain.count
    val fig = SleighTrain.figures[index]
    val tall = SleighTrain.figureHeight(width, tallest)
    val unit = tall / SleighTrain.TALL
    val wide = SleighTrain.WIDE * unit
    val left = (width - wide) / 2f
    val top = (height - tall) / 2f
    placed.place(fig, pose.joints[index])

    /** Where a point of figure [i] (grid units, after its root moves) is in this tab. */
    fun anchor(i: Int, gx: Float, gy: Float, out: FloatArray) {
        val at = if (i == index) placed else neighbour.also { it.place(SleighTrain.figures[i], pose.joints[i]) }
        out[0] = left + (i - index) * width + at.x(J.ROOT, gx, gy) * unit
        out[1] = top + at.y(J.ROOT, gx, gy) * unit
    }

    val from = FloatArray(2)
    val to = FloatArray(2)
    /** A point of figure [i] in this tab's pixels, on its [joint]. */
    fun point(i: Int, joint: Int, gx: Float, gy: Float, out: FloatArray) {
        val at = if (i == index) placed else neighbour.also { it.place(SleighTrain.figures[i], pose.joints[i]) }
        out[0] = left + (i - index) * width + at.x(joint, gx, gy) * unit
        out[1] = top + at.y(joint, gx, gy) * unit
    }

    /** Paint [path] as leather [wide] grid units across: a thin dark edge, a sheen along it, a soft shadow on what it lies against (only there: not on the sky); or in the silhouette the plain colour cut free of what is under it. */
    fun strap(path: Path, wide: Float, coloured: Boolean, color: Color = Leather) {
        fun round(w: Float) = Stroke(w * unit, cap = StrokeCap.Round, join = StrokeJoin.Round)
        if (!coloured) {
            drawPath(path, Color.Black, style = round(wide + 0.36f), blendMode = BlendMode.Clear)
            drawPath(path, plain, style = round(wide + 0.06f))
            return
        }
        translate(0.06f * unit, 0.26f * unit) {
            drawPath(path, Color.Black.copy(alpha = 0.2f), style = round(wide), blendMode = BlendMode.SrcAtop)
        }
        drawPath(path, seen(color).shade(0.5f), style = round(wide + 2f * SleighTrain.ROPE_EDGE))
        drawPath(path, seen(color), style = round(wide))
        translate(0f, -0.16f * wide * unit) {
            drawPath(path, seen(color.tint(0.4f)).copy(alpha = 0.55f), style = round(wide * 0.26f))
        }
    }

    val spot = FloatArray(2)
    /** Where a strap hung from [from] to [to] is at [t] of its way (into [spot]): down in the middle by [sag] of its length; or, when [sag] is not given, as the reins hang just now. */
    fun hung(t: Float, sag: Float) {
        val dx = to[0] - from[0]
        spot[0] = from[0] + dx * t
        spot[1] = from[1] + (to[1] - from[1]) * t + (if (sag.isNaN()) unit * Reins.at(pose.rein, t) else 4f * dx * sag * t * (1f - t))
    }
    /** What share of the way from [from] to [to] is [d] grid units. */
    fun share(d: Float): Float = d * unit / kotlin.math.hypot(to[0] - from[0], to[1] - from[1]).coerceAtLeast(1f)
    /** That strap from [t0] to [t1] of its way, added to [path] ([begin]: a new line). */
    fun trail(path: Path, sag: Float, t0: Float, t1: Float, begin: Boolean) {
        val steps = 28
        for (k in 0..steps) {
            hung(t0 + (t1 - t0) * k / steps, sag)
            if (k == 0 && begin) path.moveTo(spot[0], spot[1]) else path.lineTo(spot[0], spot[1])
        }
    }
    /** The end of that strap at [t]: folded back round the ring there and held by a gold keeper; [way] 1 when the strap goes on forward from it, -1 back. */
    fun fold(t: Float, way: Float, sag: Float, wide: Float, coloured: Boolean) {
        val path = Path()
        hung(t, sag)
        path.moveTo(spot[0], spot[1])
        hung(t + way * share(0.85f), sag)
        path.lineTo(spot[0], spot[1])
        strap(path, wide * 1.55f, coloured)
        if (!coloured) return
        hung(t + way * share(0.75f), sag)
        val x0 = spot[0]
        val y0 = spot[1]
        hung(t + way * share(1.25f), sag)
        val l = kotlin.math.hypot(spot[0] - x0, spot[1] - y0).coerceAtLeast(1e-4f)
        val nx = -(spot[1] - y0) / l * wide * 0.8f * unit
        val ny = (spot[0] - x0) / l * wide * 0.8f * unit
        val a = Offset(spot[0] + nx, spot[1] + ny)
        val b = Offset(spot[0] - nx, spot[1] - ny)
        drawLine(seen(GoldDeep).shade(0.45f), a, b, strokeWidth = 0.4f * unit, cap = StrokeCap.Round)
        drawLine(seen(Gold), a, b, strokeWidth = 0.24f * unit, cap = StrokeCap.Round)
    }
    /** A trace: a strap made fast to a ring at each end, taut or hanging by [sag]. */
    fun trace(sag: Float, coloured: Boolean) {
        val end = share(SleighTrain.RING)
        val path = Path()
        trail(path, sag, end, 1f - end, begin = true)
        strap(path, SleighTrain.TRACE_WIDE, coloured)
        fold(end, 1f, sag, SleighTrain.TRACE_WIDE, coloured)
        fold(1f - end, -1f, sag, SleighTrain.TRACE_WIDE, coloured)
    }

    /**
     * The harness between the figures, over them. Each strap is drawn whole in every tab it
     * passes (a tab shows its own part, so the parts meet without a step). The traces pull:
     * from the ring on a reindeer's girth back past its haunch to the ring at the front of
     * the sleigh, or to the one on the collar of the reindeer behind; taut as the train
     * goes, hanging a little as it stands. The reins steer: thinner and looser, out of
     * Santa's fist (or over the post on the side of the sleigh where he laid them), through
     * the ring on the first reindeer's pad and on along its neck to its bridle, in one
     * piece; the lead one's from the ring on its pad.
     */
    fun ropes(coloured: Boolean) {
        val slack = pose.reinSlack
        // The traces pull the sleigh: taut as long as it goes, whatever Santa does with the reins.
        val loose = 1f - 0.9f * pose.speed
        val alongNeck = 0.05f + 0.03f * slack
        if (index in 1..2) {
            point(1, J.ROOT, SleighTrain.HITCH.x, SleighTrain.HITCH.y, from)
            point(2, J.ROOT, SleighTrain.TUG.x, SleighTrain.TUG.y, to)
            trace(0.004f + 0.03f * loose, coloured)
        }
        if (index in 2..3) {
            point(2, J.ROOT, SleighTrain.COLLAR.x, SleighTrain.COLLAR.y, from)
            point(3, J.ROOT, SleighTrain.TUG.x, SleighTrain.TUG.y, to)
            trace(0.006f + 0.045f * loose, coloured)
        }
        if (index == 3) {
            point(3, J.ROOT, SleighTrain.TERRET.x, SleighTrain.TERRET.y, from)
            point(3, J.DEER_HEAD, SleighTrain.BIT.x, SleighTrain.BIT.y, to)
            val path = Path()
            val end = share(SleighTrain.SMALL_RING)
            trail(path, alongNeck, end, 1f - end, begin = true)
            strap(path, SleighTrain.REIN_WIDE, coloured)
            fold(end, 1f, alongNeck, SleighTrain.REIN_WIDE, coloured)
            fold(1f - end, -1f, alongNeck, SleighTrain.REIN_WIDE, coloured)
        }
        if (index !in 1..2) return
        point(1, J.HAND, SleighTrain.MITTEN.x, SleighTrain.MITTEN.y, from)
        val laid = pose.reinsLaid
        if (laid > 0f) {
            point(1, J.ROOT, SleighTrain.REINS_LAID.x, SleighTrain.REINS_LAID.y, to)
            from[0] += (to[0] - from[0]) * laid
            from[1] += (to[1] - from[1]) * laid
        }
        val path = Path()
        // Laid over the post: the loose end hangs down on this side of it.
        if (laid > 0f) {
            path.moveTo(from[0] - 0.45f * unit, from[1] + 2.1f * unit * laid)
            path.cubicTo(from[0] - 0.1f * unit, from[1] + 1.5f * unit * laid, from[0] - 0.5f * unit, from[1] + 0.05f * unit, from[0], from[1])
        }
        point(2, J.ROOT, SleighTrain.TERRET.x, SleighTrain.TERRET.y, to)
        // They hang and swing as Santa's hand and the reindeer's back move their ends (see [Reins]).
        val bend = 1.8f
        trail(path, Float.NaN, 0f, if (index == 2) 1f - share(bend) else 1f, begin = laid <= 0f)
        if (index == 2) {
            // Through the ring, turning in it, and on to the bridle.
            val rx = to[0]
            val ry = to[1]
            from[0] = rx
            from[1] = ry
            point(2, J.DEER_HEAD, SleighTrain.BIT.x, SleighTrain.BIT.y, to)
            hung(share(bend), alongNeck)
            path.quadraticTo(rx, ry, spot[0], spot[1])
            val end = 1f - share(SleighTrain.SMALL_RING)
            trail(path, alongNeck, share(bend), end, begin = false)
            strap(path, SleighTrain.REIN_WIDE, coloured)
            fold(end, -1f, alongNeck, SleighTrain.REIN_WIDE, coloured)
        } else {
            strap(path, SleighTrain.REIN_WIDE, coloured)
        }
    }

    /** The coupling bar from the trailer to the sleigh, whole in both their tabs, pinned at each end. */
    fun hitch(coloured: Boolean) {
        if (index > 1) return
        point(0, J.ROOT, SleighTrain.TOW.x, SleighTrain.TOW.y, from)
        point(1, J.ROOT, SleighTrain.TOWED.x, SleighTrain.TOWED.y, to)
        val path = Path().apply {
            moveTo(from[0], from[1])
            lineTo(to[0], to[1])
        }
        strap(path, 0.72f, coloured, Iron)
    }

    fun dust() {
        // Snow thrown up where a hoof strikes or a runner slides: white puffs with a soft blue
        // shade under them, snow in the silhouette too. This figure's, and those drifting in
        // from the next one on the right.
        for (i in index..minOf(index + 1, count - 1)) {
            translate(left + (i - index) * width, top) {
                scale(unit, unit, pivot = Offset.Zero) {
                    for (k in 0 until TrainPose.MAX_DUST) {
                        if (pose.dustFigure[k] != i) continue
                        val age = pose.dustAge[k]
                        val a = (1f - age) * (1f - age) * 0.85f
                        val r = pose.dustSize[k] * (1f + 1.2f * age)
                        val c = Offset(pose.dustX[k], pose.dustY[k])
                        drawCircle(seen(IceBlue).copy(alpha = a * 0.55f), r * 1.1f, c + Offset(0f, r * 0.25f))
                        drawCircle(seen(SnowWhite).copy(alpha = a), r, c)
                    }
                }
            }
        }
    }

    fun bird(coloured: Boolean) {
        if (pose.birdAlpha <= 0.01f) return
        // The bird's feet in this tab: from the trailer's grid (tab 0) to here.
        val bx = left - index * width + pose.birdX * unit
        val by = top + pose.birdY * unit
        val s = pose.birdScale * BIRD_SIZE * unit
        if (bx < -6f * s || bx > width + 6f * s) return
        val who = if (nightNow) SleighTrain.owl else SleighTrain.bird
        neighbour.place(who, pose.joints[TrainPose.BIRD])
        bendNow = null
        translate(bx, by) {
            scale(s * pose.birdFacing, s, pivot = Offset.Zero) {
                parts(who, neighbour, coloured, plain, pose.birdAlpha)
                if (nightNow && coloured) {
                    // The owl's eyes shine a little in the dark.
                    for (ex in floatArrayOf(0.95f, 0.05f)) {
                        glow(neighbour.x(J.BIRD_EYE, ex, -4.35f), neighbour.y(J.BIRD_EYE, ex, -4.35f), 0.75f, OwlIris, 0.35f * pose.birdAlpha)
                    }
                }
            }
        }
    }

    fun snowGoingBy() {
        // Going: the drift under the train goes by with the ground. Its top in soft waves,
        // each shaded on its side away from the light; down through the whole drift to the
        // bottom of the bar, specks, streaks and glints, the lower (nearer) ones larger and a
        // little faster, so the ground is seen to go by in depth. Snow in its own colours,
        // in the silhouette too; it comes and goes with the speed.
        val sp = pose.speed
        if (sp < 0.02f) return
        val fade = min(1f, sp * 1.6f)
        val surface = top + (SleighTrain.GROUND - 0.35f) * unit
        val lump = if (nightNow) NightGroundTop else SnowWhite
        val shade = if (nightNow) NightGroundShade else GroundShade
        // How deep the drift is seen below its top, down to the bottom of the bar.
        val deep = ((height - surface) / unit + 2.5f).coerceIn(2f, 9f)
        // The ends of the bar are round: the texture fades out towards them.
        fun ends(x: Float): Float = when (index) {
            0 -> ((x / width) / 0.35f).coerceIn(0f, 1f)
            count - 1 -> (((width - x) / width) / 0.35f).coerceIn(0f, 1f)
            else -> 1f
        }
        fun along(cell: Float, seed: Int, most: Float, speed: Float, each: (x: Float, h: Float, key: Int) -> Unit) {
            val run = pose.distance * speed
            val k0 = floor((run + index - 0.3f) / cell).toInt()
            val k1 = floor((run + index + 1.3f) / cell).toInt()
            for (k in k0..k1) {
                val n = (hash01(seed, k) * (most + 0.999f)).toInt()
                for (m in 0 until n) {
                    val key = k * 7 + m
                    // In tab widths from tab 0's left edge: it goes by to the left.
                    val barX = (k + hash01(seed + 2, key)) * cell - run
                    val x = (barX - index) * width
                    if (x < -3f * unit || x > width + 3f * unit) continue
                    each(x, hash01(seed + 4, key), key)
                }
            }
        }
        // The top in soft waves going by.
        val away = if (nightNow) -1f else 1f
        val run = pose.distance
        fun crest(x: Float): Float {
            val u = index + x / width + run
            val a = 0.45f * sin(u * 2f * PI.toFloat() * 1.3f + 0.7f) +
                0.3f * sin(u * 2f * PI.toFloat() * 3.1f + 2.1f) +
                0.12f * sin(u * 2f * PI.toFloat() * 6.7f + 4.4f)
            return surface - (0.45f + a) * unit
        }
        fun wave(dx: Float, dy: Float) = Path().apply {
            var x = -4f * unit
            moveTo(x, surface + 1.4f * unit)
            while (x <= width + 4f * unit) {
                lineTo(x + dx, crest(x) + dy)
                x += 3f
            }
            lineTo(width + 4f * unit, surface + 1.4f * unit)
            close()
        }
        val endFade = if (index == 0 || index == count - 1) 0.85f else 1f
        drawPath(wave(0.5f * unit * away, 0.45f * unit), shade, alpha = 0.75f * fade * endFade)
        drawPath(wave(0f, 0f), lump, alpha = fade * endFade)
        // Down through the drift, in bands from its top to the bottom of the bar: the deeper
        // the band, the nearer the snow, so larger and faster.
        val bands = 5
        for (b in 0 until bands) {
            val d0 = 0.5f + (deep - 0.5f) * b / bands
            val d1 = 0.5f + (deep - 0.5f) * (b + 1) / bands
            val near = (b + 0.5f) / bands
            val speed = 1f + 0.4f * near
            // Specks of snow.
            along(0.045f, 101 + b * 11, 1f, speed) { x, h, _ ->
                val y = surface + (d0 + (d1 - d0) * h) * unit
                drawCircle(shade, (0.12f + 0.12f * near + 0.08f * h) * unit, Offset(x, y), alpha = 0.65f * fade * ends(x))
            }
            // Streaks, the snow's grain.
            along(0.14f, 83 + b * 11, 1f, speed) { x, h, _ ->
                val y = surface + (d0 + (d1 - d0) * h) * unit
                val len = (1.2f + 2f * h) * (1f + 0.5f * near) * unit
                drawLine(shade, Offset(x, y), Offset(x + len, y), strokeWidth = (0.22f + 0.12f * near) * unit, cap = StrokeCap.Round, alpha = 0.5f * fade * ends(x))
            }
            // Glints.
            along(0.1f, 97 + b * 11, 1f, speed) { x, h, key ->
                val y = surface + (d0 + (d1 - d0) * h) * unit
                val glint = 0.5f + 0.5f * sin(pose.time * 5f + key * 1.7f)
                drawCircle(Color.White, (0.14f + 0.1f * near) * unit, Offset(x, y), alpha = 0.9f * fade * glint * ends(x))
            }
        }
    }

    fun scenery(coloured: Boolean) {
        val sp = pose.speed
        if (sp < 0.02f) return
        val fade = min(1f, sp * 1.6f)
        // Trees going by behind the train, here and there, at all depths: the near ones
        // larger and faster, the far ones smaller, slower and fainter; firs mostly, a snowy
        // bush, a bare tree; swaying a little. Drawn before the figures, the far ones first.
        for (layer in TREE_LAYERS - 1 downTo 0) {
            val p = TREE_PARALLAX[layer]
            val cell = TREE_CELL[layer]
            val run = pose.distance * p
            val k0 = floor((run - count - 1.2f) / cell).toInt()
            val k1 = floor((run + 0.6f) / cell).toInt()
            for (k in k0..k1) {
                val seed = layer * 1009 + k
                val n = (hash01(61, seed) * (TREE_MOST[layer] + 0.999f)).toInt()
                for (m in 0 until n) {
                    val at = (k + hash01(67, seed * 5 + m)) * cell
                    // In tab widths from tab 0's left edge: it comes in on the right.
                    val barX = at - run + count + 0.4f
                    val x = (barX - index) * width
                    val pick = hash01(71, seed * 5 + m)
                    val size = (TREE_SIZE[layer] * (0.75f + 0.5f * hash01(73, seed * 5 + m))) * unit
                    if (x < -size || x > width + size) continue
                    val base = top + (SleighTrain.GROUND + 0.2f - 0.25f * layer) * unit
                    val a = fade * TREE_ALPHA[layer]
                    val sway = 3f * sp * sin(pose.time * (1.1f + hash01(79, seed * 5 + m)) + 6.28f * pick)
                    withTransform({ rotate(sway, Offset(x, base)) }) {
                        when {
                            layer < 2 && pick < 0.15f -> growth(BushShape, x, base, size * 0.34f, Fir.shade(0.12f), coloured, plain, a)
                            pick > 0.85f -> growth(BareShape, x, base, size, FirTrunk, coloured, plain, a)
                            else -> growth(FirShape, x, base, size, if (layer >= 2) Fir.tint(0.25f) else Fir, coloured, plain, a)
                        }
                    }
                }
            }
        }
        // The wind: thin streaks rushing by.
        val windRun = pose.distance * 2.4f
        val cell = 0.45f
        val k0 = floor((windRun - 1f) / cell).toInt()
        val k1 = floor((windRun + count + 1f) / cell).toInt()
        for (k in k0..k1) {
            if (hash01(83, k) > 0.42f) continue
            val at = k * cell + hash01(89, k) * cell
            val barX = at - windRun + 0.3f
            val len = (0.12f + 0.18f * hash01(97, k)) * width
            val x = (barX - index) * width
            if (x + len < 0f || x > width) continue
            val y = top + (3f + 15f * hash01(101, k)) * unit
            // Each streak comes and goes as it passes.
            val life = ((barX + 0.3f) / (count + 0.6f)).coerceIn(0f, 1f)
            val a = fade * 0.4f * sin(life * PI.toFloat())
            drawLine(plain.copy(alpha = a), Offset(x, y), Offset(x + len, y), strokeWidth = 0.22f * unit, cap = StrokeCap.Round)
        }
    }

    fun shadows() {
        // This figure's shadow and the ends of its neighbours' (by night they fall to the
        // left, by day to the right), all on one layer so overlapping parts do not darken
        // each other.
        val canvas = drawContext.canvas
        val cast = if (nightNow) nightCast else dayCast
        canvas.saveLayer(Rect(-width, -height, width * 2f, height * 2f), androidx.compose.ui.graphics.Paint().apply { alpha = if (nightNow) 0.42f else 0.3f })
        // The neighbour whose shadow can reach into this tab: by day the one on the left (the
        // shadows fall to the right), by night the one on the right.
        val other = if (nightNow) index + 1 else index - 1
        for (i in minOf(index, other)..maxOf(index, other)) {
            if (i < 0 || i >= count) continue
            val figure = SleighTrain.figures[i]
            val at = if (i == index) placed else neighbour.also { it.place(figure, pose.joints[i]) }
            translate(left + (i - index) * width, top) {
                scale(unit, unit, pivot = Offset.Zero) {
                    bendOf(i, pose)
                    withTransform({ transform(cast) }) {
                        for (p in figure.parts) {
                            if (i == 1 && p.joint == J.CLOCK && pose.clock <= 0f) continue
                            if (at.still[p.joint]) shade(p)
                            else withTransform({ transform(at.matrix[p.joint]) }) { shade(p) }
                        }
                    }
                }
            }
        }
        canvas.restore()
    }

    fun pass(coloured: Boolean) {
        clipRect(left = -bleed, top = -height, right = width + bleed, bottom = height * 2f) {
            if (layers and SleighLayers.BACKDROP != 0) {
                scenery(coloured)
                snowGoingBy()
                shadows()
                dust()
            }
            if (layers and SleighLayers.FIGURE == 0) return@clipRect
            val hidden = if (index == 1 && pose.clock <= 0f) J.CLOCK else -1
            translate(left, top) {
                scale(unit, unit, pivot = Offset.Zero) {
                    bendOf(index, pose)
                    parts(fig, placed, coloured, plain, hide = hidden)
                    if (nightNow && coloured) {
                        // By night the lights glow round them.
                        if (index == 0) {
                            glow(placed.x(J.LANTERN, 32.9f, 10.95f), placed.y(J.LANTERN, 32.9f, 10.95f), 6f, Lamp, 0.5f)
                            for (k in 0 until 8) {
                                val bx = BULB_FIRST + k * BULB_STEP
                                glow(placed.x(J.ROOT, bx, BULB_Y), placed.y(J.ROOT, bx, BULB_Y), 1.2f, Bulbs[k % Bulbs.size], 0.55f)
                            }
                        }
                        if (index == 3) {
                            glow(placed.x(J.DEER_HEAD, 32.5f, 5.6f), placed.y(J.DEER_HEAD, 32.5f, 5.6f), 3.4f, CandyRed, 0.45f)
                        }
                    }
                    if (index == 3 && pose.noseGlow > 0f) {
                        // The lead's nose glowing brighter (it is looking at it).
                        val nx = placed.x(J.DEER_HEAD, 32.5f, 5.6f)
                        val ny = placed.y(J.DEER_HEAD, 32.5f, 5.6f)
                        drawCircle(CandyRed.copy(alpha = 0.32f * pose.noseGlow), 2.2f + 1.3f * pose.noseGlow, Offset(nx, ny))
                        drawCircle(Color(0xFFFF6B7A).copy(alpha = 0.8f * pose.noseGlow), 0.95f, Offset(nx, ny))
                        drawCircle(Color.White.copy(alpha = 0.85f * pose.noseGlow), 0.38f, Offset(nx - 0.3f, ny - 0.3f))
                    }
                }
            }
            hitch(coloured)
            ropes(coloured)
            // What holds the ropes and the bar goes over them.
            translate(left, top) {
                scale(unit, unit, pivot = Offset.Zero) {
                    bendOf(index, pose)
                    parts(fig, placed, coloured, plain, hide = if (index == 1 && pose.reinsLaid > 0f) J.GRIP else -1, over = true)
                }
            }
            bird(coloured)
        }
    }

    // Outside the droplet: the silhouette, its colours coming up over it as the train goes.
    fun outside() {
        val c = pose.colour
        if (c >= 0.999f) {
            pass(coloured = true)
            return
        }
        pass(coloured = false)
        if (c <= 0.001f) return
        val canvas = drawContext.canvas
        canvas.saveLayer(Rect(-width, -height, width * 2f, height * 2f), androidx.compose.ui.graphics.Paint().apply { alpha = c })
        pass(coloured = true)
        canvas.restore()
    }

    val reach = height
    when {
        // All in colour (going): the droplet changes nothing, one pass for the whole tab
        // instead of one for each side of the droplet and one under it.
        pose.colour >= 0.999f -> pass(coloured = true)
        colourTo <= 0f || colourFrom >= width -> outside()
        colourFrom <= 0f && colourTo >= width -> pass(coloured = true)
        else -> {
            clipRect(left = -width, top = -reach, right = colourFrom, bottom = height + reach) { outside() }
            clipRect(left = colourTo, top = -reach, right = width * 2f, bottom = height + reach) { outside() }
            clipRect(left = colourFrom, top = -reach, right = colourTo, bottom = height + reach) { pass(coloured = true) }
        }
    }
}

/**
 * The reins from Santa's mitten to the ring on the first reindeer's pad, as a real cord: it
 * has weight and is pulled at its ends. When the hand moves, the cord follows from the hand
 * on, a wave running along it to the reindeer and back; let slack it falls into a deeper
 * curve, drawn in it springs up and quivers a little. In grid units and seconds.
 */
internal class Reins {
    private val y = FloatArray(NODES)
    private val v = FloatArray(NODES)
    private var hand = Float.NaN
    private var ring = Float.NaN

    init {
        hang(1f, y)
    }

    /** It is not at rest. */
    var swinging = false
        private set

    /**
     * On by [h] seconds: its ends at heights [hand] and [ring] now (down is more), [slack]
     * (1 hanging, 0 taut). The shape goes into [out] (see [TrainPose.rein]).
     */
    fun advance(h: Float, hand: Float, ring: Float, slack: Float, out: FloatArray) {
        if (this.hand.isNaN()) {
            this.hand = hand
            this.ring = ring
        }
        // Its ends have moved, the cord between them is still where it was.
        val dHand = hand - this.hand
        val dRing = ring - this.ring
        this.hand = hand
        this.ring = ring
        if (h > 0f) {
            val n = kotlin.math.ceil(h * 300f).toInt().coerceIn(1, 20)
            val dt = h / n
            // How hard it is pulled, from how deep it hangs at rest under its weight.
            val pull = WEIGHT / (8f * depth(slack)) * (NODES - 1) * (NODES - 1)
            for (step in 0 until n) {
                for (k in 1 until NODES - 1) {
                    val t = k / (NODES - 1f)
                    y[k] -= (dHand * (1f - t) + dRing * t) / n
                }
                for (k in 1 until NODES - 1) {
                    val bow = y[k - 1] - 2f * y[k] + y[k + 1]
                    val bowV = v[k - 1] - 2f * v[k] + v[k + 1]
                    v[k] += (pull * bow + WEIGHT - AIR * v[k] + INNER * bowV) * dt
                }
                for (k in 1 until NODES - 1) y[k] += v[k] * dt
            }
        }
        var off = 0f
        val deep = depth(slack)
        for (k in 1 until NODES - 1) {
            val t = k / (NODES - 1f)
            off = maxOf(off, kotlin.math.abs(y[k] - 4f * deep * t * (1f - t)), kotlin.math.abs(v[k]) * 0.1f)
        }
        swinging = off > 0.02f
        if (!swinging) {
            hang(slack, y)
            v.fill(0f)
        }
        y.copyInto(out)
    }

    companion object {
        private const val NODES = TrainPose.REIN_NODES
        /** Its weight, a little more than real: so it swings quicker than the reindeer strides, and their backs do not set it swaying. */
        private const val WEIGHT = 160f
        /** How soon it comes to rest: in the air, and by its own stiffness (the short waves first). */
        private const val AIR = 6f
        private const val INNER = 14f

        /** How deep it hangs in the middle. */
        fun depth(slack: Float) = 0.5f + 1.8f * slack.coerceIn(0f, 1.3f)

        /** At rest. */
        fun hang(slack: Float, out: FloatArray) {
            for (k in out.indices) {
                val t = k / (out.size - 1f)
                out[k] = 4f * depth(slack) * t * (1f - t)
            }
        }

        /** The shape [y] at [t] of its way, smooth between the points. */
        fun at(y: FloatArray, t: Float): Float {
            val x = t.coerceIn(0f, 1f) * (y.size - 1)
            val i = x.toInt().coerceAtMost(y.size - 2)
            val s = x - i
            val b = y[i]
            val c = y[i + 1]
            val a = if (i > 0) y[i - 1] else 2f * b - c
            val d = if (i + 2 < y.size) y[i + 2] else 2f * c - b
            return 0.5f * (2f * b + (c - a) * s + (2f * a - 5f * b + 4f * c - d) * s * s + (3f * b - a - 3f * c + d) * s * s * s)
        }
    }
}

/** Where the bottom of a reindeer's hoof is when it stands (grid units). */
internal fun SleighTrain.hoofRest(fore: Boolean, far: Boolean): Offset {
    val dx = if (far) (if (fore) FAR_FORE else FAR_HIND) else 0f
    return Offset((if (fore) FORE_HOOF else HIND_HOOF) + dx, 22.6f)
}

/** Where the bottom of a hoof is (grid units of the figure, its joints placed). */
internal fun hoofAt(fig: FigureData, pose: FloatArray, fetlock: Int, fore: Boolean, far: Boolean, out: FloatArray) {
    hoofPlaces.place(fig, pose)
    val dx = if (far) (if (fore) FAR_FORE else FAR_HIND) else 0f
    val hx = (if (fore) FORE_HOOF else HIND_HOOF) + dx
    out[0] = hoofPlaces.x(fetlock, hx, 22.6f)
    out[1] = hoofPlaces.y(fetlock, hx, 22.6f)
}

private val hoofPlaces = JointPlaces()

/** The depths trees stand at, near to far: how fast they go by, how far apart, how many
 * together at most, how tall (grid units), how strongly drawn. */
private const val TREE_LAYERS = 4
private val TREE_PARALLAX = floatArrayOf(1f, 0.74f, 0.5f, 0.3f)
private val TREE_CELL = floatArrayOf(2.6f, 2f, 1.5f, 1.1f)
private val TREE_MOST = intArrayOf(2, 2, 3, 3)
private val TREE_SIZE = floatArrayOf(16f, 11f, 7.5f, 5f)
private val TREE_ALPHA = floatArrayOf(0.85f, 0.65f, 0.45f, 0.3f)

/** What stands by the way, [TALL] tall on the ground at (0, 0): its shape, the darker parts of it, the snow on it. */
internal class Growth(val body: Path, val dark: Path, val snow: Path, val trunk: Path? = null, val berries: Path? = null)

private const val TALL = 100f

private fun Path.moved(dx: Float, dy: Float) = Path().also { it.addPath(this, Offset(dx, dy)) }

/** A fir: four tiers of drooping boughs, each with its shadow on the one below and snow lying on it. */
internal val FirShape by lazy {
    val foot = floatArrayOf(-9f, -30f, -50f, -69f)
    val tip = floatArrayOf(-50f, -68f, -85f, -100f)
    val wide = floatArrayOf(32f, 25.5f, 19f, 12.5f)
    val tiers = List(4) { k ->
        Path().apply {
            val h = foot[k] - tip[k]
            val w = wide[k]
            moveTo(0f, tip[k])
            quadraticTo(w * 0.28f, tip[k] + h * 0.5f, w, foot[k] - 1.5f)
            val n = 5 - k / 2
            for (j in 0 until n) {
                val x0 = w - 2f * w * j / n
                val x1 = w - 2f * w * (j + 1) / n
                quadraticTo((x0 + x1) / 2f + 1.2f, foot[k] + 6f, x1, foot[k] + (if (j == n - 1) -1.5f else 0.8f))
            }
            quadraticTo(-w * 0.28f, tip[k] + h * 0.5f, 0f, tip[k])
            close()
        }
    }
    val lying = List(4) { k ->
        Path().apply {
            val h = foot[k] - tip[k]
            val w = wide[k]
            fun q(cx: Float, cy: Float, x: Float, y: Float) = quadraticTo(w * cx, tip[k] + h * cy, w * x, tip[k] + h * y)
            moveTo(0f, tip[k] - 1.2f)
            q(0.24f, 0.34f, 0.64f, 0.7f)
            q(0.5f, 0.84f, 0.36f, 0.66f)
            q(0.2f, 0.86f, 0.04f, 0.62f)
            q(-0.14f, 0.82f, -0.3f, 0.6f)
            q(-0.44f, 0.74f, -0.56f, 0.64f)
            q(-0.22f, 0.32f, 0f, -0.03f)
            close()
            // And on the ends of the boughs.
            oval(w * 0.83f, foot[k] - 3.5f, w * 0.15f, 1.4f)
            oval(-w * 0.83f, foot[k] - 3.5f, w * 0.15f, 1.4f)
        }
    }
    var body = Path()
    var dark = Path()
    var snow = Path()
    for (k in 0 until 4) {
        if (k > 0) dark = dark or ((tiers[k].moved(0f, 5f) and tiers[k - 1]) - tiers[k])
        body = body or tiers[k]
        dark = (dark - tiers[k]) or (tiers[k] - tiers[k].moved(-3f, -2.5f))
        snow = (snow - tiers[k]) or lying[k]
    }
    Growth(body, dark - snow, snow, trunk = Path().apply { poly(-4.5f, -12f, 4.5f, -12f, 5.8f, 0f, -5.8f, 0f) })
}

/** A snowy bush: round clumps of leaves with snow on top and a few red berries. */
internal val BushShape by lazy {
    val clumps = Path().apply {
        tufts(
            -42f, -28f, 30f, 38f, -27f, 28f, -2f, -46f, 38f, -24f, -50f, 26f, 22f, -46f, 26f,
            -66f, -16f, 18f, 60f, -15f, 17f, 0f, -20f, 30f,
        )
    }
    val body = clumps - Path().apply { rect(-200f, 0f, 400f, 200f) }
    val top = body - body.moved(0f, 17f)
    val drops = Path().apply { tufts(-36f, -56f, 10f, -10f, -64f, 11f, 20f, -56f, 10f, 44f, -38f, 8f, -62f, -24f, 7f) }
    val snow = top or (drops and body)
    Growth(
        body, (body - body.moved(-7f, -9f)) - snow, snow,
        berries = Path().apply {
            circle(-30f, -27f, 5f)
            circle(6f, -36f, 5f)
            circle(32f, -20f, 5f)
            circle(-5f, -12f, 4.5f)
        },
    )
}

/** A bare winter tree: a trunk forking into thinning branches, snow lying along their tops. */
internal val BareShape by lazy {
    fun limb(w0: Float, w1: Float, vararg p: Float) = stem(*p) { t -> w0 + (w1 - w0) * t }
    var body = limb(8.5f, 4f, 0f, -1f, 1.2f, -20f, -1.2f, -42f, 0f, -62f)
    for (b in listOf(
        limb(4.5f, 1.4f, 0f, -58f, -6f, -74f, -18f, -86f, -22f, -98f),
        limb(4.5f, 1.4f, 0f, -58f, 8f, -74f, 12f, -88f, 21f, -100f),
        limb(4f, 1.3f, 0f, -38f, 12f, -52f, 22f, -58f, 31f, -70f),
        limb(4f, 1.3f, 0f, -30f, -12f, -42f, -23f, -48f, -31f, -60f),
        limb(2.4f, 1.1f, -12f, -80f, -22f, -82f, -32f, -88f),
        limb(2.4f, 1.1f, 10f, -80f, 20f, -82f, 30f, -88f),
        limb(2.2f, 1.1f, -18f, -45f, -28f, -45f, -36f, -49f),
        limb(2.2f, 1.1f, 17f, -55f, 27f, -55f, 36f, -59f),
        limb(2.2f, 1.1f, 2f, -66f, 0f, -80f, 3f, -92f),
    )) body = body or b
    val snow = body - body.moved(0f, 1.8f)
    Growth(body, (body - body.moved(-1.4f, 0f)) - snow, snow)
}

/** Draws [what] [size] tall on the ground at ([x], [base]), its leaves or wood in [color]. */
private fun DrawScope.growth(what: Growth, x: Float, base: Float, size: Float, color: Color, coloured: Boolean, plain: Color, alpha: Float) {
    withTransform({
        translate(x, base)
        scale(size / TALL, size / TALL, Offset.Zero)
    }) {
        if (!coloured) {
            drawPath(what.body, plain.copy(alpha = alpha * 0.35f))
            return@withTransform
        }
        what.trunk?.let { drawPath(it, seen(FirTrunk).copy(alpha = alpha)) }
        drawPath(what.body, seen(color).copy(alpha = alpha))
        drawPath(what.dark, Color.Black.copy(alpha = 0.24f * alpha))
        what.berries?.let { drawPath(it, seen(CandyRed).copy(alpha = alpha)) }
        drawPath(what.snow, seen(SnowWhite).copy(alpha = alpha))
    }
}

/** The parts of a tab of the train, to draw apart (the figures under a legibility border). */
object SleighLayers {
    /** The trees and the wind going by, the ropes and the bar between the figures. */
    const val BACKDROP = 1
    /** The figures, the bird, the snow thrown up. */
    const val FIGURE = 2
    const val ALL = 3
}

/** How large the bullfinch is against the grid of the figures. */
private const val BIRD_SIZE = 1.05f
