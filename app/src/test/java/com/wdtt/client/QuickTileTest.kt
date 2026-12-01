package com.wdtt.client

import android.service.quicksettings.Tile
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The quick settings tile: the full name and its own icon in every state. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class QuickTileTest {
    @Before @After fun reset() {
        TunnelManager.running.value = false
        TunnelManager.isConnecting.value = false
        TunnelManager.isReconnecting.value = false
        TunnelManager.trustedPause.value = null
    }

    private fun tile(): Tile {
        val service = Robolectric.buildService(QuickToggleTileService::class.java).create().get()
        service.onStartListening()
        return service.qsTile
    }

    private fun check(state: Int, subtitle: String) {
        val t = tile()
        assertEquals(state, t.state)
        assertEquals("qWDTT Client", t.label)
        assertEquals(subtitle, t.subtitle)
        assertNotNull(t.icon)
        assertEquals(R.drawable.ic_tile_lite, t.icon.resId)
    }

    @Test fun off() = check(Tile.STATE_INACTIVE, "Отключен")

    @Test fun connecting() {
        TunnelManager.isConnecting.value = true
        check(Tile.STATE_UNAVAILABLE, "Подключение…")
    }

    @Test fun reconnecting() {
        TunnelManager.running.value = true
        TunnelManager.isReconnecting.value = true
        check(Tile.STATE_UNAVAILABLE, "Подключение…")
    }

    @Test fun on() {
        TunnelManager.running.value = true
        check(Tile.STATE_ACTIVE, "Активен")
    }

    @Test fun paused() {
        TunnelManager.trustedPause.value = "Home"
        check(Tile.STATE_ACTIVE, "Пауза")
    }
}
