package com.wdtt.client.lite

import android.app.Application
import android.content.Context
import android.os.PowerManager
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.wdtt.client.ui.home.BackgroundWorkText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class BatteryExemptionTest {
    private val app: Application = ApplicationProvider.getApplicationContext()

    @Before fun clean() {
        app.getSharedPreferences("battery", Context.MODE_PRIVATE).edit().clear().commit()
        while (shadowOf(app).nextStartedActivity != null) Unit
    }

    private fun exempt(on: Boolean) =
        shadowOf(app.getSystemService(PowerManager::class.java)).setIgnoringBatteryOptimizations(app.packageName, on)

    /** «Запретить» is not met again at every start: the dialog opens once in the app's life. */
    @Test fun askedOnlyOnce() {
        exempt(false)
        assertTrue(BatteryExemption.askOnce(app))
        val opened = shadowOf(app).nextStartedActivity
        assertEquals(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, opened.action)
        assertEquals("package:${app.packageName}", opened.dataString)
        assertFalse(BatteryExemption.askOnce(app))
        assertNull(shadowOf(app).nextStartedActivity)
    }

    @Test fun notAskedWhenExempt() {
        exempt(true)
        assertFalse(BatteryExemption.askOnce(app))
        assertNull(shadowOf(app).nextStartedActivity)
    }

    /** The settings switch still opens the dialog after a refusal, and the list to take it back. */
    @Test fun settingsOpenSystemScreens() {
        exempt(false)
        BatteryExemption.askOnce(app)
        shadowOf(app).nextStartedActivity
        assertTrue(BatteryExemption.ask(app))
        assertEquals(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, shadowOf(app).nextStartedActivity.action)
        assertTrue(BatteryExemption.openList(app))
        assertEquals(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS, shadowOf(app).nextStartedActivity.action)
    }

    /** Texts per CLAUDE.md: a fact, one sentence, no call to act. */
    @Test fun texts() {
        assertEquals("Работа в фоне", BackgroundWorkText.TITLE)
        listOf(BackgroundWorkText.ON, BackgroundWorkText.OFF).forEach {
            assertTrue(it.endsWith("."))
            assertFalse(it.contains("!"))
            assertFalse(it.contains("Разрешите") || it.contains("рекоменд", ignoreCase = true))
        }
    }
}
