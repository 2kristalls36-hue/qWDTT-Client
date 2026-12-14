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

    @Test fun removesFloatingPreferenceEvenAfterMigration() {
        val key = booleanPreferencesKey("floating_bar")
        val p = mutablePreferencesOf()
        LiteSettings.settleSimpleMode(p)
        p[key] = false
        LiteSettings.settleSimpleMode(p)
        assertNull(p[key])
        assertNull(p[simple])
    }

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
        val settled = androidx.datastore.preferences.core.booleanPreferencesKey("glass_transparency_settled")
        val simple = androidx.datastore.preferences.core.booleanPreferencesKey("simple_mode_settled")
        for (value in listOf(0.85f, 0.70f, 0.90f, 0.7001f, 0.8499f, 0.6f)) {
            val beta = mutablePreferencesOf(simple to true, settled to true, key to value)
            LiteSettings.settleSimpleMode(beta)
            if (value == 0.85f || value == 0.70f) assertNull(beta[key]) else assertEquals(value, beta[key])
            beta[key] = value
            LiteSettings.settleSimpleMode(beta)
            assertEquals(value, beta[key])
        }
        assertEquals(0.90f, LiteSettings.DEFAULT_GLASS_TRANSPARENCY)
    }
}

class AutoSimpleModeTest {
    private val simple = booleanPreferencesKey("simple_mode")
    private val notice = booleanPreferencesKey("simple_mode_auto_notice")

    @Test fun threshold() {
        val limit = 7L shl 29
        assertEquals(true, WeakDevice.isWeak(false, limit - 1))
        assertEquals(false, WeakDevice.isWeak(false, limit))
        assertEquals(true, WeakDevice.isWeak(true, limit + 1))
    }

    @Test fun freshWeakAndManualChoice() {
        val p = mutablePreferencesOf()
        LiteSettings.autoSimpleMode(p, true, true)
        LiteSettings.settleSimpleMode(p)
        assertEquals(true, p[simple])
        assertEquals(true, p[notice])
        LiteSettings.chooseSimpleMode(p, false)
        assertEquals(false, p[notice])
        assertEquals(false, p[simple])
    }

    @Test fun updateIsNeverRechecked() {
        val p = mutablePreferencesOf()
        LiteSettings.autoSimpleMode(p, false, true)
        assertEquals(true, p[booleanPreferencesKey("simple_mode_auto_checked")])
        LiteSettings.autoSimpleMode(p, true, true)
        assertNull(p[simple])
        assertNull(p[notice])
    }

    @Test fun respectsExistingKeys() {
        for (key in listOf(simple, booleanPreferencesKey("liquid_glass"), booleanPreferencesKey("simple_mode_settled"))) {
            val p = mutablePreferencesOf(key to false)
            LiteSettings.autoSimpleMode(p, true, true)
            assertEquals(false, p[key])
            assertNull(p[notice])
        }
    }
}
