package com.wdtt.client.lite

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The account's calls: one per power level step, ended ones replaced, missing ones created. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AccountCallsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val lite = LiteSettings(context)
    private val createBefore = AccountCalls.create
    private val endedBefore = AccountCalls.isEnded

    @After fun reset() {
        AccountCalls.create = createBefore
        AccountCalls.isEnded = endedBefore
        runBlocking { lite.saveAccountCalls(emptyList()) }
    }

    @Test fun levelsAreCallsOfEight() {
        assertEquals(listOf(1, 2, 5), PowerLevel.entries.map { it.calls })
        // The engine and the account's list hold as many.
        assertTrue(PowerLevel.entries.all { it.calls <= com.wdtt.client.SettingsStore.VK_TEAMS_MAX_CALLS && it.calls <= com.wdtt.client.SettingsStore.MAX_VK_HASHES })
        assertEquals(listOf(8, 16, 40), PowerLevel.entries.map { it.accountWorkers })
    }

    @Test fun planKeepsLiveDropsEndedCreatesTheRest() {
        val p = AccountCalls.plan(listOf("a", "https://vk.com/call/join/b", "c"), 3) { it == "b" }
        assertEquals(listOf("a", "c"), p.kept)
        assertEquals(listOf("b"), p.dropped)
        assertEquals(1, p.missing)
        // A lower level takes the first calls; the rest stay stored.
        assertEquals(AccountCalls.Plan(listOf("a"), emptyList(), 0), AccountCalls.plan(listOf("a", "c"), 1) { false })
    }

    @Test fun ensureCreatesWhatIsMissingAndKeepsTheRestForLater() { runBlocking {
        lite.saveAccountCalls(listOf("old1", "dead"))
        AccountCalls.isEnded = { _, h -> h == "dead" }
        var asked = 0
        AccountCalls.create = { _, n -> asked = n; Result.success((1..n).map { "new$it" }) }
        val calls = AccountCalls.ensure(context, 3).getOrThrow()
        assertEquals(2, asked)
        assertEquals(listOf("old1", "new1", "new2"), calls)
        assertEquals(listOf("old1", "new1", "new2"), lite.accountCalls())
        // Back to one call: nothing created, the others kept for a higher level.
        AccountCalls.create = { _, _ -> error("not expected") }
        assertEquals(listOf("old1"), AccountCalls.ensure(context, 1).getOrThrow())
        assertEquals(3, lite.accountCalls().size)
    } }

    /** The highest level gets all of its calls, and all of them are kept for the next time. */
    @Test fun theMaximumHasAllOfItsCalls() { runBlocking {
        AccountCalls.isEnded = { _, _ -> false }
        AccountCalls.create = { _, n -> Result.success((1..n).map { "new$it" }) }
        lite.saveAccountCalls(listOf("a", "b", "c"))
        val calls = AccountCalls.ensure(context, PowerLevel.Maximum.calls).getOrThrow()
        assertEquals(listOf("a", "b", "c", "new1", "new2"), calls)
        assertEquals(calls, lite.accountCalls())
    } }

    /** 1.5.1 closed with «Failed to connect to oauth.vk.com»: an error is a result here. */
    @Test fun anErrorWhileCreatingIsAFailureNotACrash() { runBlocking {
        AccountCalls.isEnded = { _, _ -> false }
        AccountCalls.create = { _, _ -> throw java.net.ConnectException("Failed to connect") }
        val r = AccountCalls.ensure(context, 2)
        assertEquals("Не удалось создать звонок VK.", r.exceptionOrNull()?.message)
        lite.saveAccountCalls(listOf("one"))
        assertEquals(listOf("one"), AccountCalls.ensure(context, 2).getOrThrow())
    } }

    @Test fun failsOnlyWhenThereIsNoCallAtAll() { runBlocking {
        AccountCalls.isEnded = { _, _ -> false }
        AccountCalls.create = { _, _ -> Result.failure(IllegalStateException("VK")) }
        assertTrue(AccountCalls.ensure(context, 2).isFailure)
        lite.saveAccountCalls(listOf("one"))
        // One of two: connects on what there is.
        assertEquals(listOf("one"), AccountCalls.ensure(context, 2).getOrThrow())
    } }
}
