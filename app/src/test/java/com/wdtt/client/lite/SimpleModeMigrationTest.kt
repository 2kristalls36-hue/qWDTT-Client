package com.wdtt.client.lite

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The glass is the default; a glass the user had turned off becomes «Упрощённый режим». */
class SimpleModeMigrationTest {
    private val glass = booleanPreferencesKey("liquid_glass")
    private val simple = booleanPreferencesKey("simple_mode")
    private val magnet = booleanPreferencesKey("magnet")

    @Test fun glassSavedOffBecomesSimpleMode() {
        val p = mutablePreferencesOf(glass to false)
        LiteSettings.settleSimpleMode(p)
        assertEquals(true, p[simple])
    }

    @Test fun glassOnOrNeverSetKeepsTheGlass() {
        val on = mutablePreferencesOf(glass to true)
        LiteSettings.settleSimpleMode(on)
        assertNull(on[simple])
        val fresh = mutablePreferencesOf()
        LiteSettings.settleSimpleMode(fresh)
        assertNull(fresh[simple])
    }

    @Test fun settledOnce() {
        val p = mutablePreferencesOf(glass to false)
        LiteSettings.settleSimpleMode(p)
        p[simple] = false
        LiteSettings.settleSimpleMode(p)
        assertEquals(false, p[simple])
    }

    @Test fun magnetKeyIsRemoved() {
        val p = mutablePreferencesOf(magnet to true)
        LiteSettings.settleSimpleMode(p)
        assertNull(p[magnet])
        p[magnet] = true
        LiteSettings.settleSimpleMode(p)
        assertNull(p[magnet])
    }

    @Test fun oldDefaultTransparencyGivesWayToTheNewOne() {
        val key = androidx.datastore.preferences.core.floatPreferencesKey("glass_transparency")
        val old = mutablePreferencesOf(key to 0.9f)
        LiteSettings.settleSimpleMode(old)
        assertNull(old[key])
        val beta = mutablePreferencesOf(androidx.datastore.preferences.core.booleanPreferencesKey("simple_mode_settled") to true, key to 0.85f)
        LiteSettings.settleSimpleMode(beta)
        assertNull(beta[key])
        beta[key] = 0.85f
        LiteSettings.settleSimpleMode(beta)
        assertEquals(0.85f, beta[key])
        val chosen = mutablePreferencesOf(key to 0.6f)
        LiteSettings.settleSimpleMode(chosen)
        assertEquals(0.6f, chosen[key])
        assertEquals(0.70f, LiteSettings.DEFAULT_GLASS_TRANSPARENCY)
    }
}
