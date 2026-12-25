package com.wdtt.client.tunnel

import com.wdtt.client.ConnectionDiagnostics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Verdicts of the engine's own check that end a connection, and those that do not. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class ConnectionDiagnosticsTest {
    private fun verdict(code: String, ev: String = "verdict", hasWorked: Boolean = false) =
        ConnectionDiagnostics.fatalVerdict("""DIAG|{"ev":"$ev","run":1,"code":"$code","title":"Причина"}""", hasWorked)

    @Test fun onlyWhatWaitingCannotMend() {
        for (code in listOf("password_unknown", "password_expired", "password_deactivated", "device_limit")) assertEquals(code, "Причина", verdict(code))
        for (code in listOf("path_ok", "no_reply", "turn_quota", "vk_teams_creds", "relay_blocked", "")) {
            assertNull(code, verdict(code))
        }
        assertNull(verdict("password_expired", ev = "step"))
        assertNull(ConnectionDiagnostics.fatalVerdict("DIAG|{обрыв", hasWorked = false))
        assertNull(ConnectionDiagnostics.fatalVerdict("[КЛИЕНТ] строка", hasWorked = false))
    }

    @Test fun aServerWithoutRawEndsOnlyASessionThatNeverWorked() {
        assertEquals("Причина", verdict("raw_off"))
        // It took RAW connections a minute ago: a restart, not a server without RAW.
        assertNull(verdict("raw_off", hasWorked = true))
        assertEquals("Причина", verdict("password_expired", hasWorked = true))
        // On, but silent through VK: may pass.
        assertNull(verdict("port_closed"))
    }
}
