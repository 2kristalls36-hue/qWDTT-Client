package com.wdtt.client.ui.motion

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalView

/** Kinds of touch feedback, mapped to the richest effect the phone's motor can play. */
enum class Haptic {
    /** Light tick: a slider stop, a snapped row, a chip. */
    Tick,
    /** Press of a main button or a tab. */
    Click,
    /** A switch turned on / off. */
    ToggleOn, ToggleOff,
    /** Something succeeded: link copied, transfer finished. */
    Confirm,
    /** Something failed: connection error, wrong input. */
    Reject,
    /** Long press opened something. */
    LongPress,
    /** Something was picked up under the finger (the tab bar droplet swells). */
    Grab,
    /** It was let go (the droplet shrinks back); felt the same as [Grab]. */
    Drop,
    /** The tunnel is up: a swell that locks in with a firm double click. */
    Connected,
    /** The tunnel went down: a falling ladder of three steps. */
    Disconnected,
    /** A soft heartbeat while connecting. */
    Pulse,
    /** A notch of the power slider while it is dragged; firmer towards the top. */
    Detent,
    /** A power level reached: a swell into a click, scaled by the level. */
    Level,
    /** A step of the charge while the logo is held; stronger as it grows. */
    Charge,
    /** A row of a list scrolled past: the lightest touch. */
    Scroll,
}

/** What the phone's vibration motor can play. */
enum class Motor {
    /** The fine Android effects (Android 12 and newer): compositions of their own. */
    Rich,
    /** Its strength can be set: patterns of short pulses of different strength. */
    Amplitude,
    /** Neither: the system's own touch effects only. */
    Basic,
}

/**
 * App vibration, honoring the «Вибрация» setting and the system touch feedback setting.
 *
 * Adapts to the phone ([Motor]): where the motor plays the fine Android effects each kind is
 * a composition of its own, with the strength the moment calls for; where only its strength
 * can be set, the same as a pattern of short pulses; elsewhere the system's own touch
 * effects (and the finest kinds — notches, the heartbeat — not at all, a plain motor only
 * buzzes them). Ticks and notches that come too close together are thinned out and softened,
 * so the motor never rattles.
 */
class AppHaptics(
    private val view: View?,
    /** For tests: receives every vibration that would be played. */
    private val record: ((Haptic) -> Unit)? = null,
    private val enabled: () -> Boolean,
) {
    private var lastTickAt = Long.MIN_VALUE / 2
    private var lastLevelAt = Long.MIN_VALUE / 2
    private var lastScrollAt = Long.MIN_VALUE / 2
    private var lastLevel = -1f

    private val vibrator: android.os.Vibrator? by lazy { view?.context?.let(::vibratorOf) }

    /** Only hardware compositions need this primitive. Waveforms synthesize the full rise. */
    internal val slowRise: Boolean by lazy {
        motor != Motor.Rich || (Build.VERSION.SDK_INT >= 31 &&
            runCatching { vibrator?.areAllPrimitivesSupported(P_SLOW_RISE) == true }.getOrDefault(false))
    }

    /** The kind of motor the phone has; read once. */
    val motor: Motor by lazy { view?.context?.let(::motorOf) ?: Motor.Basic }

    /**
     * Plays [kind]; [strength] (0…1) scales it where the motor can (the power level a tick
     * lands on, how far the charge has grown).
     */
    fun perform(kind: Haptic, strength: Float = 1f) {
        if (!enabled()) return
        var scale = strength.coerceIn(0.1f, 1f)
        if (kind == Haptic.Scroll) {
            // Rows passing in a fling: no faster than a light patter.
            val now = android.os.SystemClock.uptimeMillis()
            if (now - lastScrollAt < SCROLL_MIN_GAP_MS) return
            lastScrollAt = now
        }
        if (kind == Haptic.Tick || kind == Haptic.Detent) {
            val now = android.os.SystemClock.uptimeMillis()
            val gap = now - lastTickAt
            // Closer than a frame or two: felt as one, not played again.
            if (gap < TICK_MIN_GAP_MS) return
            lastTickAt = now
            // A run of ticks is lighter than a single one (the notches keep their rise).
            if (gap < TICK_RUN_MS && kind == Haptic.Tick) scale *= 0.7f
        }
        if (kind == Haptic.Level) {
            // A level is reached once, however many ways tell of it (the drag, the magnet).
            val now = android.os.SystemClock.uptimeMillis()
            if (scale == lastLevel && now - lastLevelAt < LEVEL_MIN_GAP_MS) return
            lastLevelAt = now
            lastLevel = scale
        }
        if (view != null && !touchFeedbackOn(view)) return
        record?.invoke(kind)
        val v = view ?: return
        val motor = motor
        val vib = vibrator
        if (motor != Motor.Basic && vib != null) {
            val played = runCatching {
                val steps = beats(kind)
                if (Build.VERSION.SDK_INT >= 31 && motor == Motor.Rich) {
                    vib.playComposition(steps, scale, slowRise)
                } else vib.playPattern(steps, scale)
            }.isSuccess
            if (played) return
        }
        systemConstant(kind)?.let { effect -> runCatching { v.performHapticFeedback(effect) } }
    }

    fun toggle(on: Boolean) = perform(if (on) Haptic.ToggleOn else Haptic.ToggleOff)

    companion object {
        val Off = AppHaptics(null, null) { false }
        internal const val TICK_MIN_GAP_MS = 35L
        internal const val TICK_RUN_MS = 120L
        internal const val LEVEL_MIN_GAP_MS = 250L
        internal const val SCROLL_MIN_GAP_MS = 70L
    }
}

/** The system's touch effect for [kind]: the best the Android version has; null — none. */
private fun systemConstant(kind: Haptic): Int? {
    val sdk = Build.VERSION.SDK_INT
    return when (kind) {
        Haptic.Tick -> if (sdk >= 34) HapticFeedbackConstants.SEGMENT_FREQUENT_TICK else HapticFeedbackConstants.CLOCK_TICK
        Haptic.Click -> HapticFeedbackConstants.CONTEXT_CLICK
        Haptic.ToggleOn -> if (sdk >= 34) HapticFeedbackConstants.TOGGLE_ON else HapticFeedbackConstants.CLOCK_TICK
        Haptic.ToggleOff -> if (sdk >= 34) HapticFeedbackConstants.TOGGLE_OFF else HapticFeedbackConstants.CLOCK_TICK
        Haptic.Confirm, Haptic.Connected -> if (sdk >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY
        Haptic.Reject -> if (sdk >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS
        Haptic.LongPress -> HapticFeedbackConstants.LONG_PRESS
        Haptic.Level -> if (sdk >= 34) HapticFeedbackConstants.SEGMENT_TICK else HapticFeedbackConstants.CLOCK_TICK
        // The system key press / release pair: supported everywhere, unlike the
        // gesture start / end signals that some firmware leaves silent.
        Haptic.Grab, Haptic.Drop -> HapticFeedbackConstants.VIRTUAL_KEY
        Haptic.Disconnected -> HapticFeedbackConstants.CONTEXT_CLICK
        // Too fine for a plain motor: it would only buzz.
        Haptic.Pulse, Haptic.Charge, Haptic.Scroll, Haptic.Detent -> null
    }
}

/** The system touch feedback switch (the system effects honour it by themselves). */
private fun touchFeedbackOn(view: View): Boolean = runCatching {
    @Suppress("DEPRECATION")
    android.provider.Settings.System.getInt(view.context.contentResolver, android.provider.Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) != 0
}.getOrDefault(true) && view.isHapticFeedbackEnabled

// The primitives, as plain numbers: the same on every Android version (copied in at build time).
internal const val P_CLICK = android.os.VibrationEffect.Composition.PRIMITIVE_CLICK
internal const val P_TICK = android.os.VibrationEffect.Composition.PRIMITIVE_TICK
internal const val P_LOW_TICK = android.os.VibrationEffect.Composition.PRIMITIVE_LOW_TICK
internal const val P_RISE = android.os.VibrationEffect.Composition.PRIMITIVE_QUICK_RISE
internal const val P_FALL = android.os.VibrationEffect.Composition.PRIMITIVE_QUICK_FALL
internal const val P_THUD = android.os.VibrationEffect.Composition.PRIMITIVE_THUD
internal const val P_SLOW_RISE = android.os.VibrationEffect.Composition.PRIMITIVE_SLOW_RISE

/** The primitives the compositions are made of: the motor must play all of them. */
private val PRIMITIVES = intArrayOf(P_CLICK, P_TICK, P_LOW_TICK, P_RISE, P_FALL, P_THUD)

private fun vibratorOf(context: android.content.Context): android.os.Vibrator? = runCatching {
    val motor = if (Build.VERSION.SDK_INT >= 31) context.getSystemService(android.os.VibratorManager::class.java)?.defaultVibrator
    else @Suppress("DEPRECATION") context.getSystemService(android.os.Vibrator::class.java)
    motor?.takeIf { it.hasVibrator() }
}.getOrNull()

/** What the motor of this phone plays. */
internal fun motorOf(context: android.content.Context): Motor {
    val vib = vibratorOf(context) ?: return Motor.Basic
    return runCatching {
        when {
            Build.VERSION.SDK_INT >= 31 && vib.areAllPrimitivesSupported(*PRIMITIVES) -> Motor.Rich
            vib.hasAmplitudeControl() -> Motor.Amplitude
            else -> Motor.Basic
        }
    }.getOrDefault(Motor.Basic)
}

/** The vibrator, if its motor plays every primitive used here; Android 12 and newer. */
internal fun richVibrator(context: android.content.Context): android.os.Vibrator? =
    if (motorOf(context) == Motor.Rich) vibratorOf(context) else null

/** A step of a composition: the primitive, its strength, the pause before it (ms). */
internal data class Beat(val primitive: Int, val scale: Float, val delayMs: Int = 0)

/**
 * The droplet: one firm click when it is taken and one when it is let go, the same; a quick
 * tap is felt once (the bar leaves out the second, see [DROPLET_TAP_MS]).
 */
internal val DROPLET_CLICK = Beat(P_CLICK, 0.85f)

/** A press of the droplet shorter than this is a tap: felt once, on the touch. */
const val DROPLET_TAP_MS = 250L

/**
 * All vibration is this much firmer than its steps say (the owner's choice, 1.6.0). A motor
 * gives no more than its full strength: the steps that were near it already stop there.
 */
internal const val FORCE = 1.3f

/** What each kind is made of on a motor with the fine effects, before [FORCE]. */
internal fun beats(kind: Haptic): List<Beat> = when (kind) {
    // A crisp, light stop.
    Haptic.Tick -> listOf(Beat(P_TICK, 0.6f))
    Haptic.Click -> listOf(Beat(P_CLICK, 0.75f))
    // On: a swell ending in a firm click, upwards. Off: a fall into a low soft knock.
    Haptic.ToggleOn -> listOf(Beat(P_RISE, 0.55f), Beat(P_CLICK, 0.9f))
    Haptic.ToggleOff -> listOf(Beat(P_FALL, 0.5f), Beat(P_LOW_TICK, 0.8f, delayMs = 20))
    // Done: two clicks, the second firmer.
    Haptic.Confirm -> listOf(Beat(P_CLICK, 0.5f), Beat(P_CLICK, 0.9f, delayMs = 70))
    // Refused: two low knocks, plain to tell from success.
    Haptic.Reject -> listOf(Beat(P_THUD, 1f), Beat(P_THUD, 0.7f, delayMs = 110))
    Haptic.LongPress -> listOf(Beat(P_RISE, 0.6f), Beat(P_CLICK, 1f))
    // Picked up and let go: the same soft swell, as long as the droplet takes to grow or
    // shrink back (its spring settles in about 300 ms).
    Haptic.Grab, Haptic.Drop -> listOf(DROPLET_CLICK)
    // Connected: a slow swell that locks in — click, then a firmer click.
    Haptic.Connected -> listOf(Beat(P_SLOW_RISE, 0.5f), Beat(P_CLICK, 0.7f), Beat(P_CLICK, 1f, delayMs = 90))
    // Disconnected: three steps down, each softer.
    Haptic.Disconnected -> listOf(Beat(P_FALL, 0.7f), Beat(P_LOW_TICK, 0.8f, delayMs = 60), Beat(P_LOW_TICK, 0.5f, delayMs = 90), Beat(P_LOW_TICK, 0.3f, delayMs = 110))
    // A heartbeat: two soft beats close together.
    Haptic.Pulse -> listOf(Beat(P_LOW_TICK, 0.45f), Beat(P_LOW_TICK, 0.3f, delayMs = 130))
    // A short swell settling into a click; the strength of the level scales both, so the
    // highest level is felt as the fullest. Short enough not to tire on every change.
    Haptic.Level -> listOf(Beat(P_RISE, 0.5f), Beat(P_CLICK, 0.7f))
    // A notch: a plain tick, its strength set by where the thumb is.
    Haptic.Detent -> listOf(Beat(P_TICK, 1f))
    // A step of the charge: a click, its strength the whole of the rise.
    Haptic.Charge -> listOf(Beat(P_CLICK, 1f))
    // The lightest touch there is.
    Haptic.Scroll -> listOf(Beat(P_TICK, 0.18f))
}

@androidx.annotation.RequiresApi(31)
private fun android.os.Vibrator.playComposition(beats: List<Beat>, scale: Float, slowRise: Boolean) {
    val composition = android.os.VibrationEffect.startComposition()
    beats.forEach {
        val primitive = if (it.primitive == P_SLOW_RISE && !slowRise) P_RISE else it.primitive
        composition.addPrimitive(primitive, (it.scale * scale * FORCE).coerceIn(0f, 1f), it.delayMs)
    }
    playTouch(composition.compose())
}

/**
 * The same steps as short pulses for a motor whose strength can be set: each primitive a
 * pulse of its own length, the pauses kept.
 */
private fun android.os.Vibrator.playPattern(beats: List<Beat>, scale: Float) {
    val timings = mutableListOf<Long>()
    val amplitudes = mutableListOf<Int>()
    beats.forEach { b ->
        timings += b.delayMs.toLong(); amplitudes += 0
        pulses(b.primitive, b.scale * scale).forEach { (ms, amplitude) -> timings += ms; amplitudes += amplitude }
    }
    playTouch(android.os.VibrationEffect.createWaveform(timings.toLongArray(), amplitudes.toIntArray(), -1))
}

/** One step as the motor plays it: the slow rise in ten growing parts, the others in one. */
internal fun pulses(primitive: Int, scale: Float): List<Pair<Long, Int>> {
    if (primitive != P_SLOW_RISE) return listOf(pulse(primitive, scale))
    val top = pulse(primitive, scale).second
    return List(RISE_STEPS) { i -> SLOW_RISE_MS.toLong() / RISE_STEPS to (top * (i + 1) / RISE_STEPS).coerceAtLeast(1) }
}

private const val RISE_STEPS = 10
private const val SLOW_RISE_MS = 500

/** A step of a kind in time: when it begins and how long it goes on, ms from the start. */
internal data class TimedBeat(val at: Int, val ms: Int, val scale: Float)

/** When each step of [kind] is felt on [motor]; without a motor for them, as on a fine one. */
internal fun beatTimes(kind: Haptic, motor: Motor, slowRise: Boolean = true): List<TimedBeat> {
    var at = 0
    return beats(kind).map { b ->
        val ms = if (motor == Motor.Amplitude) pulses(b.primitive, b.scale).sumOf { it.first }.toInt() else when (b.primitive) {
            P_SLOW_RISE -> if (slowRise) SLOW_RISE_MS else 150
            P_RISE -> 150
            P_FALL -> 100
            P_THUD -> 300
            else -> 12
        }
        at += b.delayMs
        TimedBeat(at, ms, b.scale).also { at += ms }
    }
}

/** One step as a pulse: its length in ms and its strength, 1..255. Past the full strength it gets longer instead. */
internal fun pulse(primitive: Int, scale: Float): Pair<Long, Int> {
    val (ms, weight) = when (primitive) {
        P_TICK -> 8f to 0.7f
        P_LOW_TICK -> 12f to 0.6f
        P_CLICK -> 14f to 1f
        P_THUD -> 40f to 1f
        P_RISE, P_SLOW_RISE -> 30f to 0.5f
        P_FALL -> 30f to 0.4f
        else -> 12f to 0.8f
    }
    val force = scale * weight * FORCE
    return Math.round(ms * force.coerceAtLeast(1f)).toLong() to (255 * force).toInt().coerceIn(1, 255)
}

private fun android.os.Vibrator.playTouch(effect: android.os.VibrationEffect) {
    if (Build.VERSION.SDK_INT >= 33) {
        // Touch feedback: the system applies the user's touch vibration strength.
        vibrate(effect, android.os.VibrationAttributes.createForUsage(android.os.VibrationAttributes.USAGE_TOUCH))
    } else {
        @Suppress("DEPRECATION")
        vibrate(
            effect,
            android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        )
    }
}

/** The motor is written to the journal once per start. */
private var motorLogged = false

val LocalAppHaptics = staticCompositionLocalOf { AppHaptics.Off }

/** For actions with no separate feedback of their own. Never triggered by recomposition. */
@Composable
internal fun hapticClick(action: () -> Unit): () -> Unit {
    val haptics = LocalAppHaptics.current
    return {
        haptics.perform(Haptic.Click)
        action()
    }
}

@Composable
fun rememberAppHaptics(enabled: Boolean): AppHaptics {
    val view = LocalView.current
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    val on = rememberUpdatedState(enabled)
    return remember(view, lifecycle) {
        AppHaptics(view, null) {
            on.value && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
        }.also { h ->
            if (!motorLogged) {
                motorLogged = true
                com.wdtt.client.lite.RawLog.add(
                    "[Вибрация] " + when (h.motor) {
                        Motor.Rich -> "мотор: точные эффекты"
                        Motor.Amplitude -> "мотор: регулируемая сила"
                        Motor.Basic -> "мотор: системные отклики"
                    }
                )
            }
        }
    }
}

/** Compose's own haptics (used by text selection and our older code) routed through the setting. */
class SettingAwareHapticFeedback(private val app: AppHaptics) : HapticFeedback {
    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
        app.perform(if (hapticFeedbackType == HapticFeedbackType.LongPress) Haptic.LongPress else Haptic.Tick)
    }
}
