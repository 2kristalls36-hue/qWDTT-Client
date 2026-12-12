package com.wdtt.client.lite

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.wdtt.client.ui.home.WhitelistWatchText
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WhitelistWatchTest {
    private val quiet = WhitelistWatch.QUIET_MS
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @After fun clean() {
        context.getSharedPreferences(Whitelists.PREFS, Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test fun firstFindingIsToldFirstAbsenceIsNot() {
        // Nothing told yet: «no whitelists» is the starting point.
        assertEquals(WhitelistWatch.Notice.Appeared, WhitelistWatch.decide(false, 0L, true, 1_700_000_000_000L))
        assertNull(WhitelistWatch.decide(false, 0L, false, 1_700_000_000_000L))
    }

    @Test fun changeWithinQuietPeriodIsNotToldAndLaterIs() {
        val told = 10 * quiet
        // Told that they appeared; they go away 10 minutes later: not yet.
        assertNull(WhitelistWatch.decide(true, told, false, told + 10 * 60_000L))
        assertNull(WhitelistWatch.decide(true, told, false, told + quiet - 1))
        // The next look after the period: told.
        assertEquals(WhitelistWatch.Notice.Disappeared, WhitelistWatch.decide(true, told, false, told + quiet))
        assertEquals(WhitelistWatch.Notice.Appeared, WhitelistWatch.decide(false, told, true, told + quiet + 1))
    }

    @Test fun returnedStateIsNotTold() {
        val told = 10 * quiet
        // Went away and came back before the period was over: the told state is the confirmed one.
        assertNull(WhitelistWatch.decide(true, told, true, told + 5 * quiet))
        assertNull(WhitelistWatch.decide(false, told, false, told + 5 * quiet))
    }

    @Test fun clockSetBackDoesNotMuteTheWatch() {
        assertEquals(WhitelistWatch.Notice.Appeared, WhitelistWatch.decide(false, 10 * quiet, true, quiet))
    }

    @Test fun noticeTexts() {
        assertEquals("В мобильной сети обнаружены белые списки.", WhitelistWatch.Notice.Appeared.text)
        assertEquals("Белые списки в мобильной сети больше не обнаруживаются.", WhitelistWatch.Notice.Disappeared.text)
    }

    @Test fun skippedUnlessEverythingAllows() {
        fun reason(
            enabled: Boolean = true, tunnel: Boolean = false, cellular: Boolean = true,
            call: Boolean = false, front: Boolean = false,
        ) = WhitelistWatch.skipReason(enabled, tunnel, cellular, call, front)
        assertNull(reason())
        assertNotNull(reason(enabled = false))
        assertNotNull(reason(tunnel = true))
        assertEquals("не мобильная сеть", reason(cellular = false))
        assertNotNull(reason(call = true))
        assertNotNull(reason(front = true))
    }

    @Test fun onlyADifferentVerdictNeedsConfirming() {
        
        assertEquals(true, WhitelistWatch.candidate(Whitelists.Verdict.Detected, confirmed = false))
        assertNull(WhitelistWatch.candidate(Whitelists.Verdict.Detected, confirmed = true))
        assertEquals(false, WhitelistWatch.candidate(Whitelists.Verdict.None, confirmed = true))
        assertNull(WhitelistWatch.candidate(Whitelists.Verdict.None, confirmed = false))
        assertNull(WhitelistWatch.candidate(Whitelists.Verdict.NoInternet, confirmed = true))
        assertNull(WhitelistWatch.candidate(Whitelists.Verdict.NoInternet, confirmed = false))
    }

    @Test fun stateStartsWithNoWhitelistsAndFollowsTheScreen() {
        assertEquals(WhitelistWatch.State(false, false, 0L), WhitelistWatch.state(context))
        WhitelistWatch.confirm(context, true)
        WhitelistWatch.told(context, true, 5_000L)
        assertEquals(WhitelistWatch.State(true, true, 5_000L), WhitelistWatch.state(context))
        // A check on the screen: confirmed and told at once, the time of the notice stays.
        WhitelistWatch.seen(context, false)
        assertEquals(WhitelistWatch.State(false, false, 5_000L), WhitelistWatch.state(context))
    }

    @Test fun screenCheckMovesTheStateWithoutNotice() = runBlocking<Unit> {
        val probe = Whitelists.probe
        val busy = Whitelists.busy
        try {
            val mobile = DefaultNetwork.Info(org.robolectric.shadows.ShadowNetwork.newInstance(31), cellular = true)
            DefaultNetwork.override = mobile
            Whitelists.busy = { false }
            Whitelists.probe = { Whitelists.Verdict.Detected }
            Whitelists.check(context, mobile)
            // Whitelists appearing on a network not checked before need no second look.
            assertEquals(WhitelistWatch.State(true, true, 0L), WhitelistWatch.state(context))
            assertNull(WhitelistWatch.decide(true, 0L, true, System.currentTimeMillis()))
        } finally {
            Whitelists.probe = probe
            Whitelists.busy = busy
            Whitelists.forget()
            DefaultNetwork.override = null
        }
    }

    @Test fun settingIsOffByDefaultAndTextsAreSet() = runBlocking<Unit> {
        val lite = LiteSettings(context)
        assertFalse(lite.whitelistWatch.first())
        lite.saveWhitelistWatch(true)
        assertTrue(lite.whitelistWatch.first())
        lite.saveWhitelistWatch(false)
        assertFalse(lite.whitelistWatch.first())
        assertEquals("Сообщать о белых списках", WhitelistWatchText.TITLE)
        assertEquals(
            "Приложение сообщает, когда в мобильной сети появляются или пропадают белые списки.\nПроверка идёт раз в 30 минут, пока подключение не запущено.",
            WhitelistWatchText.ON,
        )
        assertEquals("Приложение не сообщает о белых списках в мобильной сети.", WhitelistWatchText.OFF)
    }

    @Test fun switchSchedulesAndCancelsTheUniquePeriodicWork() {
        run {
            WorkManager.initialize(
                context,
                Configuration.Builder().build(),
            )
        }
        val wm = WorkManager.getInstance(context)
        fun states() = wm.getWorkInfosForUniqueWork(WhitelistWatchWorker.WORK_NAME).get()
        // The work is queued on WorkManager's own threads: waited for.
        fun waitFor(ok: (List<WorkInfo>) -> Boolean): List<WorkInfo> {
            val end = System.currentTimeMillis() + 10_000
            var now = states()
            while (!ok(now) && System.currentTimeMillis() < end) {
                Thread.sleep(50)
                now = states()
            }
            return now
        }
        WhitelistWatchWorker.sync(context, true)
        val work = waitFor { it.isNotEmpty() }.single()
        assertEquals(WorkInfo.State.ENQUEUED, work.state)
        assertEquals(quiet, work.periodicityInfo?.repeatIntervalMillis)
        assertEquals(androidx.work.NetworkType.CONNECTED, work.constraints.requiredNetworkType)
        WhitelistWatchWorker.sync(context, false)
        val after = waitFor { list -> list.all { it.state == WorkInfo.State.CANCELLED } }
        assertTrue(after.all { it.state == WorkInfo.State.CANCELLED })
    }

    @Test fun aSkipIsWrittenOncePerReason() {
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        org.junit.Assert.assertTrue(WhitelistWatch.skipChanged(ctx, "не мобильная сеть"))
        org.junit.Assert.assertFalse(WhitelistWatch.skipChanged(ctx, "не мобильная сеть"))
        org.junit.Assert.assertTrue(WhitelistWatch.skipChanged(ctx, "подключение запущено"))
        org.junit.Assert.assertTrue(WhitelistWatch.skipChanged(ctx, null))
        org.junit.Assert.assertTrue(WhitelistWatch.skipChanged(ctx, "подключение запущено"))
    }
}
