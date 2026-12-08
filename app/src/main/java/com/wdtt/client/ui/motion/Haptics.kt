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

/** Kinds of touch feedback, mapped to the richest system effect the device has. */
enum class Haptic {
    /** Light tick: a slider stop, a snapped row, a chip. */
    Tick,
    /** Press of a main button or a tab. */
    Click,
    /** A switch turned on / off. */
    ToggleOn, ToggleOff,
    /** Something succeeded: connected, link copied, transfer finished. */
    Confirm,
    /** Something failed: connection error, wrong input. */
    Reject,
    /** Long press opened something. */
    LongPress,
    /** Something was picked up under the finger (the tab bar droplet swells). */
    Grab,
    /** It was let go (the droplet shrinks back); lighter than [Grab]. */
    Drop,
}

/**
 * App vibration, honoring the «Вибрация» setting and the system touch feedback setting.
 *
 * Adapts to the phone: where the motor plays the fine Android effects (Android 12 and newer,
 * all the primitives used here supported) each kind is a short composition of its own, with
 * the strength the moment calls for; elsewhere the system's own touch effects, tuned by the
 * maker for that motor. Ticks that come too close together (a fast drag across stops) are
 * thinned out and softened, so the motor never buzzes.
 */
class AppHaptics(
    private val view: View?,
    /** For tests: receives every vibration that would be played. */
    private val record: ((Haptic) -> Unit)? = null,
    private val enabled: () -> Boolean,
) {
    private var lastTickAt = Long.MIN_VALUE / 2

    /** The motor's fine effects; null where the phone has none (or they are not all there). */
    private val rich: android.os.Vibrator? by lazy { view?.context?.let(::richVibrator) }

    /**
     * Plays [kind]; [strength] (0…1) scales it where the motor can (the power level a tick
     * lands on, say).
     */
    fun perform(kind: Haptic, strength: Float = 1f) {
        if (!enabled()) return
        var scale = strength.coerceIn(0.1f, 1f)
        if (kind == Haptic.Tick) {
            val now = android.os.SystemClock.uptimeMillis()
            val gap = now - lastTickAt
            // Closer than a frame or two: felt as one, not played again.
            if (gap < TICK_MIN_GAP_MS) return
            lastTickAt = now
            // A run of ticks is lighter than a single one.
            if (gap < TICK_RUN_MS) scale *= 0.7f
        }
        record?.invoke(kind)
        val v = view ?: return
        val vibrator = rich
        if (vibrator != null && touchFeedbackOn(v)) {
            if (runCatching { vibrator.vibrateComposition(kind, scale) }.isSuccess) return
        }
        v.performHapticFeedback(systemConstant(kind))
    }

    fun toggle(on: Boolean) = perform(if (on) Haptic.ToggleOn else Haptic.ToggleOff)

    companion object {
        val Off = AppHaptics(null, null) { false }
        internal const val TICK_MIN_GAP_MS = 35L
        internal const val TICK_RUN_MS = 120L
    }
}

/** The system's touch effect for [kind]: the best the Android version has. */
private fun systemConstant(kind: Haptic): Int {
    val sdk = Build.VERSION.SDK_INT
    return when (kind) {
        Haptic.Tick -> if (sdk >= 34) HapticFeedbackConstants.SEGMENT_FREQUENT_TICK else HapticFeedbackConstants.CLOCK_TICK
        Haptic.Click -> if (sdk >= 23) HapticFeedbackConstants.CONTEXT_CLICK else HapticFeedbackConstants.VIRTUAL_KEY
        Haptic.ToggleOn -> if (sdk >= 34) HapticFeedbackConstants.TOGGLE_ON else HapticFeedbackConstants.CLOCK_TICK
        Haptic.ToggleOff -> if (sdk >= 34) HapticFeedbackConstants.TOGGLE_OFF else HapticFeedbackConstants.CLOCK_TICK
        Haptic.Confirm -> if (sdk >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY
        Haptic.Reject -> if (sdk >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS
        Haptic.LongPress -> HapticFeedbackConstants.LONG_PRESS
        // The system key press / release pair: supported everywhere, unlike the
        // gesture start / end signals that some firmware leaves silent.
        Haptic.Grab -> HapticFeedbackConstants.VIRTUAL_KEY
        Haptic.Drop -> HapticFeedbackConstants.CONTEXT_CLICK
    }
}

/** The system touch feedback switch (the system effects honour it by themselves). */
private fun touchFeedbackOn(view: View): Boolean = runCatching {
    @Suppress("DEPRECATION")
    android.provider.Settings.System.getInt(view.context.contentResolver, android.provider.Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) != 0
}.getOrDefault(true) && view.isHapticFeedbackEnabled

/** The primitives the compositions are made of. */
private val PRIMITIVES = intArrayOf(
    android.os.VibrationEffect.Composition.PRIMITIVE_CLICK,
    android.os.VibrationEffect.Composition.PRIMITIVE_TICK,
    android.os.VibrationEffect.Composition.PRIMITIVE_LOW_TICK,
    android.os.VibrationEffect.Composition.PRIMITIVE_QUICK_RISE,
    android.os.VibrationEffect.Composition.PRIMITIVE_QUICK_FALL,
    android.os.VibrationEffect.Composition.PRIMITIVE_THUD,
)

/** The vibrator, if its motor plays every primitive used here; Android 12 and newer. */
internal fun richVibrator(context: android.content.Context): android.os.Vibrator? {
    if (Build.VERSION.SDK_INT < 31) return null
    return runCatching {
        val vibrator = context.getSystemService(android.os.VibratorManager::class.java)?.defaultVibrator
        vibrator?.takeIf { it.hasVibrator() && it.areAllPrimitivesSupported(*PRIMITIVES) }
    }.getOrNull()
}

/** A step of a composition: the primitive, its strength, the pause before it (ms). */
internal data class Beat(val primitive: Int, val scale: Float, val delayMs: Int = 0)

/** What each kind is made of on a motor with the fine effects, at full strength. */
internal fun beats(kind: Haptic): List<Beat> {
    // Constants, copied in at build time: safe to read on any Android version.
    val click = android.os.VibrationEffect.Composition.PRIMITIVE_CLICK
    val tick = android.os.VibrationEffect.Composition.PRIMITIVE_TICK
    val lowTick = android.os.VibrationEffect.Composition.PRIMITIVE_LOW_TICK
    val rise = android.os.VibrationEffect.Composition.PRIMITIVE_QUICK_RISE
    val fall = android.os.VibrationEffect.Composition.PRIMITIVE_QUICK_FALL
    val thud = android.os.VibrationEffect.Composition.PRIMITIVE_THUD
    return when (kind) {
        // A crisp, light stop.
        Haptic.Tick -> listOf(Beat(tick, 0.55f))
        Haptic.Click -> listOf(Beat(click, 0.7f))
        // On: a short swell ending in a click. Off: a falling, softer tick.
        Haptic.ToggleOn -> listOf(Beat(rise, 0.3f), Beat(click, 0.65f))
        Haptic.ToggleOff -> listOf(Beat(fall, 0.3f), Beat(lowTick, 0.6f))
        // Done: two clicks, the second firmer.
        Haptic.Confirm -> listOf(Beat(click, 0.5f), Beat(click, 0.9f, delayMs = 70))
        // Refused: two low thuds, the second weaker.
        Haptic.Reject -> listOf(Beat(thud, 0.8f), Beat(thud, 0.5f, delayMs = 90))
        Haptic.LongPress -> listOf(Beat(rise, 0.5f), Beat(click, 1f))
        // Picked up and let go: the drop lighter than the grab.
        Haptic.Grab -> listOf(Beat(click, 0.5f))
        Haptic.Drop -> listOf(Beat(lowTick, 0.5f))
    }
}

@androidx.annotation.RequiresApi(31)
private fun android.os.Vibrator.vibrateComposition(kind: Haptic, scale: Float) {
    val composition = android.os.VibrationEffect.startComposition()
    beats(kind).forEach { composition.addPrimitive(it.primitive, (it.scale * scale).coerceIn(0f, 1f), it.delayMs) }
    val effect = composition.compose()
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

val LocalAppHaptics = staticCompositionLocalOf { AppHaptics.Off }

@Composable
fun rememberAppHaptics(enabled: Boolean): AppHaptics {
    val view = LocalView.current
    val on = rememberUpdatedState(enabled)
    return remember(view) { AppHaptics(view, null) { on.value } }
}

/** Compose's own haptics (used by text selection and our older code) routed through the setting. */
class SettingAwareHapticFeedback(private val app: AppHaptics) : HapticFeedback {
    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
        app.perform(if (hapticFeedbackType == HapticFeedbackType.LongPress) Haptic.LongPress else Haptic.Tick)
    }
}
