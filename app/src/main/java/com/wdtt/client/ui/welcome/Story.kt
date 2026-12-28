package com.wdtt.client.ui.welcome

import com.wdtt.client.lite.PowerLevel
import com.wdtt.client.ui.home.TunnelUiState
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin

internal fun cl(x: Float, a: Float = 0f, b: Float = 1f) = x.coerceIn(a, b)
internal fun mix(a: Float, b: Float, k: Float) = a + (b - a) * k
/** From 0 at [a] to 1 at [b], gathering and braking. */
internal fun pt(t: Float, a: Float, b: Float): Float { val x = cl((t - a) / (b - a)); return x * x * (3f - 2f * x) }
internal fun out3(x: Float): Float { val u = 1f - cl(x); return 1f - u * u * u }
internal fun spring(x: Float) = if (x <= 0f) 0f else 1f - exp(-6f * x) * cos(9f * x)
/** A number from 0 to 1 that is always the same for [i]. */
internal fun chance(i: Int, s: Int = 1): Float { val x = sin(i * 127.1 * s + s * 311.7) * 43758.5453; return (x - kotlin.math.floor(x)).toFloat() }

/**
 * The script of the welcome film: everything as a function of its time, seconds. First the logo,
 * then the tower and the whitelists, then the main screen: the button of the tower, the modes,
 * the profiles and the connection; at the end it lies flat, where the real
 * main screen is.
 */
internal object Story {
    /** The logo is over and the tower begins. */
    const val LAND = 2.7f
    /** The whitelists come. */
    const val LISTS = 5.1f
    /** The interface is there. */
    const val HOME = 7.8f
    /** The rings go out from the button of the tower as the camera leaves it. */
    const val RINGS = 8.35f
    const val SLIDE = 12.9f
    /** The list of profiles under the chip. */
    const val MENU = 16.15f
    const val MENU_END = 18.15f
    const val PICK = 17.45f
    const val PRESS = 19.3f
    const val CONNECT = 19.62f
    const val ON = 21.05f
    const val OFF = 24.4f
    /** The interface lies down between these two. */
    private const val LIES = 22.9f
    private const val LAIN = 27.7f
    /** «Пропустить» is gone before the camera brings the chip of the profile under it. */
    const val SKIP_END = 24.2f
    /** The camera has come to the real screen and stands: only now the film melts into it. */
    const val MELT = 27.8f
    const val END = 29f

    /**
     * The first scenes are slower at the join with the logo: their own time, in which the
     * places of the camera are given; a second behind the film once the interface is there.
     */
    fun scene(t: Float): Float {
        if (t <= LAND) return t * TOWER / LAND
        if (t >= JOINED) return t - 1f
        val h = JOINED - LAND; val u = (t - LAND) / h; val m = h * 0.9f
        val u2 = u * u; val u3 = u2 * u
        return (2 * u3 - 3 * u2 + 1) * TOWER + (u3 - 2 * u2 + u) * m + (3 * u2 - 2 * u3) * (JOINED - 1f) + (u3 - u2) * h
    }
    private const val TOWER = 2.2f
    private const val JOINED = 7.45f

    /** 1 — the interface stands in depth, 0 — it lies flat, as the real one. */
    fun up(t: Float) = 1f - pt(t, LIES, LAIN)
    fun apart(t: Float) = (1.25f * pt(t, HOME, 10.5f) * up(t)).coerceAtLeast(0.004f)
    /** The wall behind the interface: how far it stands, dp. */
    fun wall(t: Float) = -12f * up(t)
    fun menu(t: Float) = pt(t, MENU, MENU + 0.3f) * (1f - pt(t, MENU_END - 0.2f, MENU_END))
    fun melted(t: Float) = pt(t, MELT, END)
    fun homeShown(t: Float) = pt(t, 8f, 9.1f)

    // ---- what the interface does

    /** The thumb of the slider, 0..1: to the middle, a stop, to the end; on the way in to [home], where the real one stands. */
    fun knob(t: Float, home: Float = 1f): Float = shown(t).let { it + (home - it) * pt(t, OFF + 0.5f, OFF + 1.7f) }
    private fun shown(t: Float) = 0.5f * pt(t, SLIDE + 0.5f, SLIDE + 1.25f) + 0.5f * pt(t, SLIDE + 1.6f, SLIDE + 2.35f)
    fun held(t: Float) = t >= SLIDE && t < SLIDE + 2.6f
    fun level(t: Float, home: Float = 1f) = knob(t, home).let { if (it < 0.25f) PowerLevel.Stable else if (it < 0.75f) PowerLevel.Balanced else PowerLevel.Maximum }
    fun tunnel(t: Float) = when {
        t < CONNECT || t >= OFF -> TunnelUiState.Off
        t < ON -> TunnelUiState.Connecting
        else -> TunnelUiState.On
    }
    /** The stage of the connection: three of the six, so that each can be read. */
    fun stage(t: Float) = ((t - CONNECT) / (ON - CONNECT) * 3f).toInt().coerceIn(0, 2) * 2
    fun pressed(t: Float): String? = when {
        t >= PRESS && t < CONNECT || t >= OFF - 0.28f && t < OFF -> CONNECT_BUTTON
        t >= MENU - 0.2f && t < MENU - 0.02f -> "arrow"
        else -> null
    }
    const val CONNECT_BUTTON = "connect"

    // ---- the camera

    /** The size of the window against that of the phone the film was made for. */
    fun windowScale(w: Float, h: Float) = maxOf(h / TALL, w / 700f)
    /** The logo and the tower stand in the middle and must fit both ways. */
    fun sceneScale(w: Float, h: Float) = minOf(w / WIDE, h / TALL).coerceAtMost(1.7f)
    private const val WIDE = 390f
    private const val TALL = 844f

    /** The icon of the tower in the interface is 26 dp, in its own scene 340. */
    const val ICON = 26f / 340f

    /**
     * The flight over the interface is one line without stops: scene time, how long the turn at
     * this point lasts to each side, distance, where it looks (dp from the middle on a phone),
     * angles. Out of the tower, from below down to the modes; close to the profiles; away over the
     * top left corner, to look at it connected from above; and a long way down to where the real
     * screen is.
     */
    private val flight = arrayOf(
        floatArrayOf(9.0f, 1.2f, 800f, 8f, -44f, -9f, 11f),
        floatArrayOf(12.0f, 1.2f, 800f, 0f, 28f, -1f, 10f),
        floatArrayOf(13.6f, 0.9f, 800f, 4f, 18f, 1f, 9f),
        floatArrayOf(15.5f, 0.9f, 585f, 46f, -176f, 5f, 4f),
        floatArrayOf(17.0f, 0.9f, 570f, 45f, -178f, 7f, 1f),
        floatArrayOf(20.0f, 1.6f, 890f, 0f, -2f, 15f, -16f),
        floatArrayOf(22.4f, 1.5f, 850f, 0f, -2f, 11f, -12f),
        floatArrayOf(25.0f, 1.8f, 700f, 0f, 0f, 0f, 0f),
    )
    /** When it leaves the tower, and how gently. */
    private const val LEAVES = 6.6f
    private const val LEAVES_SOFT = 0.9f

    /** The way passed since a point with an even pace, the pace itself gathered over [soft] to both sides of it. */
    private fun ramp(x: Float, soft: Float): Float = when {
        x <= -soft -> 0f
        x >= soft -> x
        else -> { val u = (x + soft) / (2f * soft); val u4 = u * u * u * u; 2f * soft * u4 * (u * u - 3f * u + 2.5f) }
    }
    private val logoKeys = arrayOf(
        floatArrayOf(0f, 800f, 20f, -9f, 0f), floatArrayOf(1.5f, 730f, 2f, -3f, 0f), floatArrayOf(2.2f, 745f, -6f, -2f, 14f),
    )
    private val towerKeys = arrayOf(
        floatArrayOf(2.2f, 1240f, 24f, -10f, -30f), floatArrayOf(3.3f, 1060f, 18f, -10f, -50f), floatArrayOf(6.3f, 930f, 4f, -7f, -50f),
    )

    fun isLogo(t: Float) = t < LAND

    fun eye(scene: Scene): Eye = eye(scene.time, scene)

    fun eye(time: Float, scene: Scene): Eye {
        val w = scene.width / scene.density; val h = scene.height / scene.density
        val fit = sceneScale(w, h)
        val t = scene(time)
        if (time < LAND) {
            val k = keyed(logoKeys, t)
            return Eye(F, k[0], 0f, k[3], 0f, k[1], k[2], fit * scene.density)
        }
        val u = windowScale(w, h); val f = F * u
        val deep = (u).coerceIn(0.85f, 1.6f)
        val badge = scene.spot("badge").center
        val bx = (badge.x - scene.width / 2f) / scene.density; val by = (badge.y - scene.height / 2f) / scene.density
        val bz = towerDepth(deep)
        // Kept as the distance in steps of scale, where on the screen the badge is, and the angles.
        val near = ICON * u / fit
        val k = keyed(towerKeys, t)
        val p = floatArrayOf(ln(k[0] * near), 0f, k[3] / k[0], bz, k[1], k[2])
        var last = floatArrayOf(ln(930f * near), 0f, -50f / 930f, bz, 4f, -7f)
        var from = LEAVES; var soft = LEAVES_SOFT
        for (m in flight) {
            val d = m[2] * u
            val next = floatArrayOf(ln(d), (m[3] * w / WIDE - bx) / d, (m[4] * h / TALL - by) / d, 0f, m[5], m[6])
            val q = (ramp(t - from, soft) - ramp(t - m[0], m[1])) / (m[0] - from)
            for (i in p.indices) p[i] += (next[i] - last[i]) * q
            last = next; from = m[0]; soft = m[1]
        }
        val d = exp(p[0])
        return Eye(f, d, bx + p[1] * d, by + p[2] * d, p[3], p[4], p[5], scene.density)
    }
    private const val F = 700f
    /** How far over the wall the tower button stands, dp. */
    fun towerDepth(stretch: Float) = 32.5f * stretch

    /** A smooth way through the given places that does not run past any of them. */
    private fun keyed(keys: Array<FloatArray>, t: Float): FloatArray {
        val i = keys.indexOfFirst { it[0] > t }
        if (i < 0) return keys.last().copyOfRange(1, keys.last().size)
        if (i == 0) return keys[0].copyOfRange(1, keys[0].size)
        val a = keys[i - 1]; val b = keys[i]; val before = keys.getOrNull(i - 2); val after = keys.getOrNull(i + 1)
        val h = b[0] - a[0]; val u = (t - a[0]) / h; val u2 = u * u; val u3 = u2 * u
        fun slope(x: Float, y: Float) = if (x * y <= 0f) 0f else 2f * x * y / (x + y)
        return FloatArray(a.size - 1) { n ->
            val j = n + 1
            val s = (b[j] - a[j]) / h
            val m0 = slope(before?.let { (a[j] - it[j]) / (a[0] - it[0]) } ?: 0f, s) * h
            val m1 = slope(s, after?.let { (it[j] - b[j]) / (it[0] - b[0]) } ?: 0f) * h
            (2 * u3 - 3 * u2 + 1) * a[j] + (u3 - 2 * u2 + u) * m0 + (3 * u2 - 2 * u3) * b[j] + (u3 - u2) * m1
        }
    }
}

/** A service round the tower: [kind] 0 — in the whitelists, 1 — closed before them too, 2 — closed by them. */
internal class Service(
    val key: String, val x: Float, val y: Float, val z: Float, val plate: Int, val mark: Int,
    val kind: Int, val size: Float, val turn: Float, val order: Int, val index: Int,
    /** On the ring of the lists: the angle, degrees; or where it is thrown. */
    private val ring: Float, private val farX: Float, private val farY: Float,
) {
    val closedAt = when (kind) { 1 -> -9f; 2 -> Story.LISTS + 0.2f + hypot(x, y + 57f) / 430f; else -> 1e9f }

    class At { var x = 0f; var y = 0f; var z = 0f; var size = 0f; var turn = 0f; var out = 0f }

    /** It flies out of the aerial; the lists set the allowed ones on their ring and throw the others out of it. */
    fun at(t: Float, to: At) {
        val lists = Story.LISTS
        val u = cl((t - 2.98f - order * 0.055f) / 0.62f)
        val k = if (u <= 0f) 0f else 1f + 2.1f * (u - 1f).pow(3) + 1.1f * (u - 1f).pow(2)
        var px = x * k; var py = mix(-57f, y, k) + sin(t * 1.5f + index) * 5f * k; var pz = z * k
        var s = size * cl(k, 0f, 1.1f); var r = turn - (1f - cl(k)) * 60f
        if (kind == 0) {
            val m = pt(t, lists + 0.3f + order * 0.05f, lists + 1.25f + order * 0.05f)
            val a = ring * PI.toFloat() / 180f; val hop = sin(PI.toFloat() * m)
            px = mix(px, RING * cos(a), m); py = mix(py, -57f + RING * sin(a), m); pz = mix(pz, 30f, m) + hop * 46f
            s = mix(s, if (key == "wb") 0.98f else 0.80f, m) * (1f + 0.10f * hop); r = mix(r, 0f, m)
        } else {
            val h = t - closedAt
            val shake = if (h > 0f && h < 0.45f) sin(h * 52f) * 8f * (1f - h / 0.45f) else 0f
            val late = if (kind == 1) 0f else order * 0.04f
            val m = pt(t, lists + 0.55f + late, lists + 1.7f + late)
            px = mix(px, farX, m) + shake; py = mix(py, farY, m); pz = mix(pz, -110f, m)
            s *= mix(1f, 0.92f, m); r = mix(r, turn * 2.4f, m)
        }
        // They circle a little, each at a pace of its own, some coming nearer while others go deeper.
        val g = cl(k); val f = 6.283f * chance(index, 5); val q = t * (0.62f + 0.5f * chance(index, 3)) + f
        val a = (if (kind != 0) 0.085f else 0.16f) * sin(q * 0.8f + 1f) * g
        val less = if (kind != 0) 1f else 0.35f
        val yy = py + 57f
        to.x = px * cos(a) - yy * sin(a) + 13f * cos(q * 1.5f) * g * less
        to.y = px * sin(a) + yy * cos(a) - 57f + 11f * sin(q * 1.5f) * g * less
        to.z = pz + (if (kind != 0) 95f else 60f) * sin(q * 1.25f + f) * g
        to.size = s; to.turn = r; to.out = k
    }

    companion object {
        /** The ring of the whitelists round the aerial. */
        const val RING = 188f
        const val WHITE = -1
        val all = listOf(
            Service("twitch", -122f, -300f, 40f, 0xFF9146FF.toInt(), WHITE, 2, .74f, -7f, 0, 0, 0f, -158f, -366f),
            Service("youtube", 74f, -408f, -70f, 0xFFFF0033.toInt(), WHITE, 1, .60f, 8f, 6, 1, 0f, 112f, -448f),
            Service("google", 152f, -300f, -20f, WHITE, 0, 2, .84f, 6f, 2, 2, 0f, 52f, -342f),
            Service("github", 194f, -150f, -60f, WHITE, 0xFF111111.toInt(), 2, .56f, 7f, 5, 3, 0f, 200f, -312f),
            Service("gos", -194f, -142f, -60f, WHITE, 0, 0, .66f, -6f, 4, 4, -156f, 0f, 0f),
            Service("telegram", -178f, 56f, 10f, 0xFF29A9EA.toInt(), WHITE, 1, .84f, -8f, 3, 5, 0f, -172f, 186f),
            Service("max", 194f, 34f, -40f, 0xFF4B4DFF.toInt(), WHITE, 0, .66f, 8f, 1, 6, -42f, 0f, 0f),
            Service("steam", -186f, 214f, -70f, 0xFF14375E.toInt(), WHITE, 2, .54f, 7f, 7, 7, 0f, -150f, 316f),
            Service("wikipedia", -58f, 262f, -30f, 0xFFF4F4F4.toInt(), 0xFF111111.toInt(), 2, .58f, -5f, 9, 8, 0f, -12f, 300f),
            Service("wb", 140f, 204f, 60f, 0xFF9014CC.toInt(), WHITE, 0, 1.02f, 6f, 8, 9, 29f, 0f, 0f),
            Service("pinterest", -44f, -430f, -60f, 0xFFE60023.toInt(), WHITE, 2, .50f, -6f, 10, 10, 0f, -52f, -458f),
            Service("reddit", 48f, 322f, 20f, 0xFFFF4500.toInt(), WHITE, 2, .56f, 6f, 11, 11, 0f, 118f, 244f),
        )
    }
}
