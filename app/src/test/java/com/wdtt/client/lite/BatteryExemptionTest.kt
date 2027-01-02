package com.wdtt.client.lite

import android.app.Application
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
        while (shadowOf(app).nextStartedActivity != null) Unit
    }

    private fun exempt(on: Boolean) =
        shadowOf(app.getSystemService(PowerManager::class.java)).setIgnoringBatteryOptimizations(app.packageName, on)

    @Test fun readingStatusNeverAsksForPermission() {
        exempt(false)
        assertFalse(BatteryExemption.exempt(app))
        exempt(true)
        assertTrue(BatteryExemption.exempt(app))
        assertNull(shadowOf(app).nextStartedActivity)
    }

    @Test fun settingsOpenSystemScreens() {
        exempt(false)
        assertTrue(BatteryExemption.ask(app))
        val intent = shadowOf(app).nextStartedActivity
        assertEquals(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, intent.action)
        assertEquals("package:${app.packageName}", intent.dataString)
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
