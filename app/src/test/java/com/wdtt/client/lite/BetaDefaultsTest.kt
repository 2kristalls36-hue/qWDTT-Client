package com.wdtt.client.lite

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Beta functions are off on a fresh install; an install updated from 1.2 keeps them. */
class BetaDefaultsTest {
    private val magnet = booleanPreferencesKey("magnet")
    private val screenFit = booleanPreferencesKey("screen_fit")

    @Test fun freshInstallLeavesThemOff() {
        val p = mutablePreferencesOf()
        LiteSettings.settleBetaDefaults(p, updated = false)
        // Nothing written: the defaults (off) apply.
        assertNull(p[magnet])
        assertNull(p[screenFit])
    }

    @Test fun updatedInstallKeepsWhatItHad() {
        val p = mutablePreferencesOf()
        LiteSettings.settleBetaDefaults(p, updated = true)
        assertEquals(true, p[magnet])
        assertEquals(true, p[screenFit])

        // Turned off before the update: stays off.
        val off = mutablePreferencesOf(magnet to false)
        LiteSettings.settleBetaDefaults(off, updated = true)
        assertEquals(false, off[magnet])
        assertEquals(true, off[screenFit])
    }

    @Test fun settledOnce() {
        val p = mutablePreferencesOf()
        LiteSettings.settleBetaDefaults(p, updated = false)
        // A later update (1.3.0 → 1.3.1) does not turn them on.
        LiteSettings.settleBetaDefaults(p, updated = true)
        assertNull(p[magnet])
        assertNull(p[screenFit])
    }
}
