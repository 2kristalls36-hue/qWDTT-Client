package com.wdtt.client.ui.motion

import android.app.Application
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.View
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

/** Touch feedback adapts to the motor and to the moment. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HapticsTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val vibrator: Vibrator get() = app.getSystemService(VibratorManager::class.java).defaultVibrator

    @org.junit.After fun reset() = org.robolectric.shadows.ShadowVibrator.reset()

    /** A fast drag across stops: ticks a frame apart are felt as one. */
    @Test fun ticksTooCloseAreThinnedOut() {
        val felt = mutableListOf<Haptic>()
        val haptics = AppHaptics(null, { felt += it }) { true }
        haptics.perform(Haptic.Tick)
        ShadowSystemClock.advanceBy(Duration.ofMillis(10))
        haptics.perform(Haptic.Tick)
        ShadowSystemClock.advanceBy(Duration.ofMillis(AppHaptics.TICK_MIN_GAP_MS))
        haptics.perform(Haptic.Tick)
        // Other kinds are never dropped.
        haptics.perform(Haptic.Confirm)
        haptics.perform(Haptic.Confirm)
        assertEquals(listOf(Haptic.Tick, Haptic.Tick, Haptic.Confirm, Haptic.Confirm), felt)
    }

    /** A motor without the fine effects: the system's own touch effects, nothing composed. */
    @Test fun plainMotorGetsTheSystemEffects() {
        assertNull(richVibrator(app))
        val view = View(app)
        AppHaptics(view, null) { true }.perform(Haptic.Confirm)
        assertTrue(shadowOf(vibrator).primitiveSegmentsInPrimitiveEffects.orEmpty().isEmpty())
    }

    /** Every kind has its own composition; the stronger moments are firmer. */
    @Test fun compositionsDiffer() {
        // Each its own, but the droplet: taken and let go feel the same.
        assertEquals(beats(Haptic.Grab), beats(Haptic.Drop))
        val all = Haptic.values().filter { it != Haptic.Drop }.map { beats(it) }
        assertEquals(all.size, all.toSet().size)
        // The swell lasts about as long as the droplet's spring.
        val span = beats(Haptic.Grab).sumOf { it.delayMs }
        assertTrue("swell $span ms", span in 250..330)
        assertTrue(beats(Haptic.Confirm).last().scale > beats(Haptic.Confirm).first().scale)
        assertTrue(beats(Haptic.Tick).single().scale < beats(Haptic.Click).single().scale)
        assertTrue(com.wdtt.client.ui.home.levelStrength(0) < com.wdtt.client.ui.home.levelStrength(1))
        assertTrue(com.wdtt.client.ui.home.levelStrength(1) < com.wdtt.client.ui.home.levelStrength(2))
    }

    /** With the fine effects the composition is played, scaled to the moment. */
    @Test fun richMotorPlaysTheComposition() {
        val shadow = shadowOf(vibrator)
        shadow.setSupportedPrimitives(PRIMITIVE_LIST)
        assertTrue(richVibrator(app) != null)
        AppHaptics(View(app), null) { true }.perform(Haptic.Tick, strength = 0.5f)
        ShadowLooper.idleMainLooper()
        val played = shadow.primitiveSegmentsInPrimitiveEffects.orEmpty()
        assertEquals(1, played.size)
        assertEquals(VibrationEffect.Composition.PRIMITIVE_TICK, played[0].id)
        assertEquals(beats(Haptic.Tick)[0].scale * 0.5f, played[0].scale, 0.01f)
        // As touch feedback: the system applies the user's touch vibration strength.
        assertEquals(
            android.os.VibrationAttributes.USAGE_TOUCH,
            (shadow.vibrationAttributesFromLastVibration as android.os.VibrationAttributes).usage,
        )
    }

    /** A power level is felt once; another level right after it is felt too. */
    @Test fun eachLevelFeltOnce() {
        val felt = mutableListOf<Float>()
        val haptics = AppHaptics(null, { if (it == Haptic.Level) felt += 0f }) { true }
        haptics.perform(Haptic.Level, 0.45f)
        haptics.perform(Haptic.Level, 0.45f)
        haptics.perform(Haptic.Level, 0.7f)
        haptics.perform(Haptic.Level, 1f)
        assertEquals(3, felt.size)
    }

    /** Slider notches grow along the track and stay soft at the top; none while it stands. */
    @Test fun notchesGrowButStaySoft() {
        val s = (0..20).map { com.wdtt.client.ui.home.notchStrength(it / 20f) }
        assertTrue(s.zipWithNext().all { (a, b) -> b > a })
        assertTrue(s.last() <= 0.85f)
        // Clear already at the bottom, about 0.8 of full at the top.
        assertTrue(s.first() >= 0.3f)
        assertEquals(0.82f, s.last(), 0.02f)
        // Dense enough to be felt as a roll all along the track.
        assertTrue(com.wdtt.client.ui.home.NOTCHES >= 40)
    }

    /** The droplet's swell is about twice its first tuning, its rise and fall kept. */
    @Test fun dropletSwellTwiceAsStrong() {
        val s = dropletSwell().map { it.scale }
        val first = listOf(0.30f, 0.45f, 0.60f, 0.68f, 0.62f, 0.50f, 0.38f, 0.26f, 0.16f)
        assertTrue(s.sum() >= first.sum() * 1.6f)
        assertEquals(1f, s.max(), 0f)
        val peak = s.indexOf(s.max())
        assertTrue(s.take(peak + 1).zipWithNext().all { (a, b) -> b > a })
        assertTrue(s.drop(peak).zipWithNext().all { (a, b) -> b < a })
    }

    /** A level is felt where the thumb passes its point, not at the halfway between. */
    @Test fun levelFeltAtItsPoint() {
        val p = { a: Float, b: Float, at: Float -> com.wdtt.client.ui.home.passes(a, b, at) }
        assertTrue(p(0.45f, 0.55f, 0.5f))
        assertTrue(!p(0.2f, 0.3f, 0.5f))
        // The halfway between Stable and Balanced is not a point.
        assertTrue(!p(0.24f, 0.26f, 0.5f) && !p(0.24f, 0.26f, 0f))
        // The ends are reached, not crossed.
        assertTrue(p(0.1f, 0f, 0f) && p(0.9f, 1f, 1f))
        assertTrue(!p(0f, 0.05f, 0f))
    }

    /** Scrolling a list: a light patter, never faster than its gap. */
    @Test fun scrollPatterIsSparse() {
        val felt = mutableListOf<Haptic>()
        val haptics = AppHaptics(null, { felt += it }) { true }
        repeat(10) {
            haptics.perform(Haptic.Scroll)
            ShadowSystemClock.advanceBy(Duration.ofMillis(20))
        }
        assertTrue("$felt", felt.size in 2..4)
        assertTrue(beats(Haptic.Scroll).single().scale < beats(Haptic.Tick).single().scale)
    }

    /** A motor whose strength can be set, without the fine effects: the steps as pulses. */
    @Test fun amplitudeMotorPlaysPulses() {
        val shadow = shadowOf(vibrator)
        shadow.setHasAmplitudeControl(true)
        assertEquals(Motor.Amplitude, motorOf(app))
        AppHaptics(View(app), null) { true }.perform(Haptic.Confirm)
        ShadowLooper.idleMainLooper()
        assertTrue(shadow.isVibrating || shadow.pattern != null)
    }

    private companion object {
        val PRIMITIVE_LIST = listOf(
            VibrationEffect.Composition.PRIMITIVE_CLICK, VibrationEffect.Composition.PRIMITIVE_TICK,
            VibrationEffect.Composition.PRIMITIVE_LOW_TICK, VibrationEffect.Composition.PRIMITIVE_QUICK_RISE,
            VibrationEffect.Composition.PRIMITIVE_QUICK_FALL, VibrationEffect.Composition.PRIMITIVE_THUD,
        )
    }
}
