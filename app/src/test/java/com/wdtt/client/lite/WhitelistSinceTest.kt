package com.wdtt.client.lite

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The start of the whitelists: when the app first found them, kept per operator. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WhitelistSinceTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val hour = 60 * 60_000L

    @Before fun operator() {
        shadowOf(context.getSystemService(android.telephony.TelephonyManager::class.java)).setNetworkOperator("25001")
    }

    @After fun clean() {
        Whitelists.forget()
        context.getSharedPreferences(Whitelists.PREFS, Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun since() = context.getSharedPreferences(Whitelists.PREFS, Context.MODE_PRIVATE).getLong("25001.since", 0L)

    @Test fun staleRule() {
        val now = 100 * hour
        assertEquals(0L, Whitelists.shownSince(0L, now, now))
        // Recent start: shown whatever the last check.
        assertEquals(now - 2 * hour, Whitelists.shownSince(now - 2 * hour, 0L, now))
        // Older than 24 h with a check within 6 h: shown.
        assertEquals(now - 30 * hour, Whitelists.shownSince(now - 30 * hour, now - 5 * hour, now))
        // Older than 24 h and the last check more than 6 h ago: not shown.
        assertEquals(0L, Whitelists.shownSince(now - 30 * hour, now - 7 * hour, now))
        assertEquals(0L, Whitelists.shownSince(now - 30 * hour, 0L, now))
        // Exactly 24 h: still shown.
        assertEquals(now - 24 * hour, Whitelists.shownSince(now - 24 * hour, 0L, now))
    }

    @Test fun foundSetsKeepsAndNoneClears() {
        Whitelists.markSince(context, true)
        val first = since()
        assertTrue(first > 0L)
        Thread.sleep(5)
        Whitelists.markSince(context, true)
        assertEquals(first, since())
        Whitelists.markSince(context, false)
        assertEquals(0L, since())
        assertEquals(0L, Whitelists.details(context).since)
    }

    @Test fun detailsCarrySince() {
        Whitelists.markSince(context, true)
        assertEquals(since(), Whitelists.details(context).since)
    }

    @Test fun staleStoredStartIsReplacedByANewFinding() {
        val old = System.currentTimeMillis() - 30 * hour
        context.getSharedPreferences(Whitelists.PREFS, Context.MODE_PRIVATE).edit()
            .putLong("25001.since", old).putLong("25001.at", System.currentTimeMillis() - 8 * hour).commit()
        assertEquals(0L, Whitelists.details(context).since)
        Whitelists.markSince(context, true)
        assertTrue(since() > old + 29 * hour)
    }

    @Test fun watchSetsAndClearsLikeTheScreen() {
        WhitelistWatch.confirm(context, true)
        val first = since()
        assertTrue(first > 0L)
        WhitelistWatch.confirm(context, true)
        assertEquals(first, since())
        WhitelistWatch.confirm(context, false)
        assertEquals(0L, since())
    }

    @Test fun aBackgroundFindingIsKeptButNotCountedAsSeen() {
        val p = context.getSharedPreferences(Whitelists.PREFS, Context.MODE_PRIVATE)
        Whitelists.noteBackground(context, Whitelists.Verdict.Detected)
        assertTrue(since() > 0L)
        assertTrue(p.getLong("25001.at", 0L) > 0L)
        assertTrue(p.getBoolean("25001.detected", false))
        // The watch still has to tell: nothing was seen in the app.
        assertEquals(false, WhitelistWatch.state(context).notifiedState)
        Whitelists.noteBackground(context, Whitelists.Verdict.NoInternet)
        assertTrue(since() > 0L)
        Whitelists.noteBackground(context, Whitelists.Verdict.None)
        assertEquals(0L, since())
    }
}
