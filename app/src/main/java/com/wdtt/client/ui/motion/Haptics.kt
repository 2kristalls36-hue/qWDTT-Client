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
    /** It was let go (the droplet shrinks back); lighter than [Grab]. */
    Drop,
    /** The tunnel is up: a swell that locks in with a firm double click. */
    Connected,
    /** The tunnel went down: a falling ladder of three steps. */
    Disconnected,
    /** A soft heartbeat while connecting. */
    Pulse,
    /** A fine notch of the power slider between its stops. */
    Detent,
    /** The highest power level reached: a low, full knock. */
    Heavy,
    /** The tab bar droplet passes over a tab. */
    TabPass,
    /** A step of the charge while the logo is held; stronger as it grows. */
    Charge,
    /** The hidden window opened: a spin and «WDTT» in Morse code. */
    Secret,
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
    private var lastHeavyAt = Long.MIN_VALUE / 2

    private val vibrator: android.os.Vibrator? by lazy { view?.context?.let(::vibratorOf) }

    /** The slow swell is not on every fine motor: the quick one stands in for it. */
    private val slowRise: Boolean by lazy {
        Build.VERSION.SDK_INT >= 31 && runCatching { vibrator?.areAllPrimitivesSupported(P_SLOW_RISE) == true }.getOrDefault(false)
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
        if (kind == Haptic.Tick || kind == Haptic.Detent || kind == Haptic.TabPass) {
            val now = android.os.SystemClock.uptimeMillis()
            val gap = now - lastTickAt
            // Closer than a frame or two: felt as one, not played again.
            if (gap < TICK_MIN_GAP_MS) return
            lastTickAt = now
            // A run of ticks is lighter than a single one.
            if (gap < TICK_RUN_MS) scale *= 0.7f
        }
        if (kind == Haptic.Heavy) {
            // The top level is reached once, however many ways tell of it.
            val now = android.os.SystemClock.uptimeMillis()
            if (now - lastHeavyAt < HEAVY_MIN_GAP_MS) return
            lastHeavyAt = now
        }
        record?.invoke(kind)
        val v = view ?: return
        val motor = motor
        val vib = vibrator
        if (motor != Motor.Basic && vib != null && touchFeedbackOn(v)) {
            val played = runCatching {
                val steps = beats(kind).map { if (it.primitive == P_SLOW_RISE && !slowRise) it.copy(primitive = P_RISE) else it }
                if (motor == Motor.Rich) vib.playComposition(steps, scale) else vib.playPattern(steps, scale)
            }.isSuccess
            if (played) return
        }
        systemConstant(kind)?.let { v.performHapticFeedback(it) }
    }

    fun toggle(on: Boolean) = perform(if (on) Haptic.ToggleOn else Haptic.ToggleOff)

    companion object {
        val Off = AppHaptics(null, null) { false }
        internal const val TICK_MIN_GAP_MS = 35L
        internal const val TICK_RUN_MS = 120L
        internal const val HEAVY_MIN_GAP_MS = 300L
    }
}

/** The system's touch effect for [kind]: the best the Android version has; null — none. */
private fun systemConstant(kind: Haptic): Int? {
    val sdk = Build.VERSION.SDK_INT
    return when (kind) {
        Haptic.Tick -> if (sdk >= 34) HapticFeedbackConstants.SEGMENT_FREQUENT_TICK else HapticFeedbackConstants.CLOCK_TICK
        Haptic.Click -> if (sdk >= 23) HapticFeedbackConstants.CONTEXT_CLICK else HapticFeedbackConstants.VIRTUAL_KEY
        Haptic.ToggleOn -> if (sdk >= 34) HapticFeedbackConstants.TOGGLE_ON else HapticFeedbackConstants.CLOCK_TICK
        Haptic.ToggleOff -> if (sdk >= 34) HapticFeedbackConstants.TOGGLE_OFF else HapticFeedbackConstants.CLOCK_TICK
        Haptic.Confirm, Haptic.Connected -> if (sdk >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY
        Haptic.Reject -> if (sdk >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS
        Haptic.LongPress, Haptic.Secret, Haptic.Heavy -> HapticFeedbackConstants.LONG_PRESS
        // The system key press / release pair: supported everywhere, unlike the
        // gesture start / end signals that some firmware leaves silent.
        Haptic.Grab -> HapticFeedbackConstants.VIRTUAL_KEY
        Haptic.Drop, Haptic.Disconnected -> HapticFeedbackConstants.CONTEXT_CLICK
        // Too fine for a plain motor: it would only buzz.
        Haptic.Pulse, Haptic.Detent, Haptic.TabPass, Haptic.Charge -> null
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
    if (Build.VERSION.SDK_INT >= 31) context.getSystemService(android.os.VibratorManager::class.java)?.defaultVibrator
    else @Suppress("DEPRECATION") context.getSystemService(android.os.Vibrator::class.java)
}.getOrNull()?.takeIf { it.hasVibrator() }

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

/** Morse code of «WDTT», the engine the app is built on: dot, dash, the pauses between. */
private fun morseWdtt(): List<Beat> {
    val dot = { delay: Int -> Beat(P_CLICK, 0.75f, delay) }
    val dash = { delay: Int -> Beat(P_THUD, 0.9f, delay) }
    // Within a letter 110 ms, between letters 330 ms.
    return listOf(
        dot(260), dash(110), dash(110), // W  ·−−
        dash(330), dot(110), dot(110), // D  −··
        dash(330), // T  −
        dash(330), // T  −
    )
}

/** What each kind is made of on a motor with the fine effects, at full strength. */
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
    // Picked up and let go: the drop lighter than the grab.
    Haptic.Grab -> listOf(Beat(P_RISE, 0.35f), Beat(P_CLICK, 0.55f))
    Haptic.Drop -> listOf(Beat(P_LOW_TICK, 0.6f))
    // Connected: a slow swell that locks in — click, then a firmer click.
    Haptic.Connected -> listOf(Beat(P_SLOW_RISE, 0.5f), Beat(P_CLICK, 0.7f), Beat(P_CLICK, 1f, delayMs = 90))
    // Disconnected: three steps down, each softer.
    Haptic.Disconnected -> listOf(Beat(P_FALL, 0.7f), Beat(P_LOW_TICK, 0.8f, delayMs = 60), Beat(P_LOW_TICK, 0.5f, delayMs = 90), Beat(P_LOW_TICK, 0.3f, delayMs = 110))
    // A heartbeat: two soft beats close together.
    Haptic.Pulse -> listOf(Beat(P_LOW_TICK, 0.45f), Beat(P_LOW_TICK, 0.3f, delayMs = 130))
    // The finest notch.
    Haptic.Detent -> listOf(Beat(P_TICK, 0.35f))
    Haptic.Heavy -> listOf(Beat(P_THUD, 1f), Beat(P_CLICK, 0.6f, delayMs = 40))
    Haptic.TabPass -> listOf(Beat(P_TICK, 0.45f))
    Haptic.Charge -> listOf(Beat(P_LOW_TICK, 0.7f))
    // A swell like a spin, a knock, and «WDTT» tapped out in Morse.
    Haptic.Secret -> listOf(Beat(P_SLOW_RISE, 0.8f), Beat(P_THUD, 1f)) + morseWdtt()
}

@androidx.annotation.RequiresApi(31)
private fun android.os.Vibrator.playComposition(beats: List<Beat>, scale: Float) {
    val composition = android.os.VibrationEffect.startComposition()
    beats.forEach { composition.addPrimitive(it.primitive, (it.scale * scale).coerceIn(0f, 1f), it.delayMs) }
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
        val (ms, weight) = when (b.primitive) {
            P_TICK -> 8L to 0.7f
            P_LOW_TICK -> 12L to 0.6f
            P_CLICK -> 14L to 1f
            P_THUD -> 40L to 1f
            P_RISE, P_SLOW_RISE -> 30L to 0.5f
            P_FALL -> 30L to 0.4f
            else -> 12L to 0.8f
        }
        timings += ms; amplitudes += (255 * b.scale * scale * weight).toInt().coerceIn(1, 255)
    }
    playTouch(android.os.VibrationEffect.createWaveform(timings.toLongArray(), amplitudes.toIntArray(), -1))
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

@Composable
fun rememberAppHaptics(enabled: Boolean): AppHaptics {
    val view = LocalView.current
    val on = rememberUpdatedState(enabled)
    return remember(view) {
        AppHaptics(view, null) { on.value }.also { h ->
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
