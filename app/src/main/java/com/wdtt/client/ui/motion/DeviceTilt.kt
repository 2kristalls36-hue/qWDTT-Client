package com.wdtt.client.ui.motion

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.atan2

/**
 * How the phone is tilted from the way it is being held, for the dots of the wallpaper: x — to the
 * left (−) or right (+), y — the top edge away (−) or towards the eyes (+), each −1..1.
 *
 * Measured from where the phone has been held lately, not from the horizon: held at 45°
 * the dots stay and only answers to a change; after some seconds still, it is flat
 * again at the new angle. A change of [FULL_DEG] gives the whole effect.
 */
class TiltFilter(
    /** How fast the resting angle follows the hand, s. */
    private val settleSeconds: Float = 5f,
) {
    private var baseRoll = Float.NaN
    private var basePitch = Float.NaN

    /** [roll], [pitch] in degrees, [dt] in seconds since the last reading. */
    fun update(roll: Float, pitch: Float, dt: Float): Offset {
        if (baseRoll.isNaN()) {
            baseRoll = roll
            basePitch = pitch
        }
        val k = (dt / (settleSeconds + dt)).coerceIn(0f, 1f)
        baseRoll += wrap(roll - baseRoll) * k
        basePitch += (pitch - basePitch) * k
        return Offset(
            (wrap(roll - baseRoll) / FULL_DEG).coerceIn(-1f, 1f),
            ((pitch - basePitch) / FULL_DEG).coerceIn(-1f, 1f),
        )
    }

    /** An angle difference in −180..180, so a roll across ±180° does not jump. */
    private fun wrap(d: Float): Float {
        var x = d
        while (x > 180f) x -= 360f
        while (x < -180f) x += 360f
        return x
    }

    companion object {
        const val FULL_DEG = 12f
        /**
         * Least change of the tilt shown: 0.01 of the whole, 0.12°, under 0.2 dp of the
         * deepest layer's slide; and the tilt dies out to zero below that.
         */
        const val STEP = 0.01f

        fun worthShowing(shown: Offset, next: Offset): Boolean {
            val settled = kotlin.math.abs(next.x) < STEP && kotlin.math.abs(next.y) < STEP
            if (settled) return shown != Offset.Zero
            return kotlin.math.abs(next.x - shown.x) >= STEP || kotlin.math.abs(next.y - shown.y) >= STEP
        }

        /** Roll and pitch, degrees, from the direction of gravity in the phone's axes. */
        fun angles(gx: Float, gy: Float, gz: Float): Pair<Float, Float> {
            val roll = Math.toDegrees(atan2(gx.toDouble(), gz.toDouble())).toFloat()
            val pitch = Math.toDegrees(atan2(gy.toDouble(), gz.toDouble())).toFloat()
            return roll to pitch
        }
    }
}

/**
 * The tilt of the phone (see [TiltFilter]) while [enabled] and the screen is shown; zero
 * otherwise. The sensor is listened to only while the app is resumed, at the game rate.
 * Read the value in drawing (graphicsLayer).
 */
/** Set in tests: the tilt to show instead of the sensor's. */
internal var deviceTiltOverride: State<Offset>? = null

@Composable
fun rememberDeviceTilt(enabled: Boolean): State<Offset> {
    deviceTiltOverride?.let { return it }
    val tilt = remember { mutableStateOf(Offset.Zero) }
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    DisposableEffect(enabled, lifecycle) {
        if (!enabled) {
            tilt.value = Offset.Zero
            return@DisposableEffect onDispose { }
        }
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        // Gravity is fused from the gyroscope and smooth; the bare accelerometer is the fallback.
        val sensor = sm?.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (sm == null || sensor == null) return@DisposableEffect onDispose { }
        val raw = sensor.type == Sensor.TYPE_ACCELEROMETER
        val filter = TiltFilter()
        val g = FloatArray(3)
        var last = 0L
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                if (raw) {
                    // Shakes and steps out of the bare accelerometer.
                    for (i in 0..2) g[i] += (e.values[i] - g[i]) * 0.2f
                } else {
                    for (i in 0..2) g[i] = e.values[i]
                }
                val dt = if (last == 0L) 0f else ((e.timestamp - last) / 1e9f).coerceIn(0f, 0.5f)
                last = e.timestamp
                val (roll, pitch) = TiltFilter.angles(g[0], g[1], g[2])
                // Only a change the eye could see goes out: every new value redraws the
                // layers that move (and the glass over them), and the sensor reports 50
                // times a second, also while the phone lies still.
                val next = filter.update(roll, pitch, dt)
                if (TiltFilter.worthShowing(tilt.value, next)) {
                    tilt.value = if (kotlin.math.abs(next.x) < TiltFilter.STEP && kotlin.math.abs(next.y) < TiltFilter.STEP) Offset.Zero else next
                }
            }

            override fun onAccuracyChanged(s: Sensor?, accuracy: Int) = Unit
        }
        var listening = false
        fun listen(on: Boolean) {
            if (on == listening) return
            listening = on
            if (on) {
                // The UI rate is enough: the dots follow on a spring, which smooths the steps.
                sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
            } else {
                sm.unregisterListener(listener)
                tilt.value = Offset.Zero
                last = 0L
            }
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> listen(true)
                Lifecycle.Event.ON_PAUSE -> listen(false)
                else -> Unit
            }
        }
        lifecycle.lifecycle.addObserver(observer)
        if (lifecycle.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) listen(true)
        onDispose {
            lifecycle.lifecycle.removeObserver(observer)
            listen(false)
        }
    }
    return tilt
}
