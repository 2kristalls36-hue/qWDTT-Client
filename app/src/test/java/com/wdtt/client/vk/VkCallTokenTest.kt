package com.wdtt.client

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The token the account's calls are created with: a refusal is a result, never an exception. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class VkCallTokenTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private suspend fun ask(
        web: suspend (Context) -> String? = { null },
        http: (Context) -> String? = { null },
        window: suspend (Context) -> String? = { null },
    ) = VkCallHashGenerator.obtainAccessToken(context, web, http, window)

    /** The 1.5.1 crash: oauth.vk.com refused the connection. */
    @Test fun noConnectionIsAFailureAndOpensNoWindow() { runBlocking {
        var opened = false
        val r = ask(
            http = { throw java.net.ConnectException("Failed to connect to oauth.vk.com") },
            window = { opened = true; "t" },
        )
        assertEquals(VkCallHashGenerator.NO_ANSWER, r.exceptionOrNull()?.message)
        assertFalse(opened)
    } }

    @Test fun theWaysAreTriedInOrder() { runBlocking {
        assertEquals("web", ask(web = { "web" }, http = { error("not expected") }).getOrNull())
        assertEquals("http", ask(http = { "http" }, window = { error("not expected") }).getOrNull())
        assertEquals("window", ask(window = { "window" }).getOrNull())
        assertEquals(VkCallHashGenerator.NO_ACCESS, ask().exceptionOrNull()?.message)
    } }

    /** The window that waited in vain is a refusal: the caller goes on and takes the button back. */
    @Test fun theWindowsTimeoutIsAFailure() { runBlocking {
        val r = ask(window = { withTimeout(20) { awaitCancellation() } })
        assertEquals(VkCallHashGenerator.NO_ACCESS, r.exceptionOrNull()?.message)
    } }

    /** «Отключить» while the window is open is still a cancellation. */
    @Test fun aCancellationStaysOne() { runBlocking {
        val open = CompletableDeferred<Unit>()
        val job = async(kotlinx.coroutines.SupervisorJob()) { ask(window = { open.complete(Unit); awaitCancellation() }) }
        open.await()
        job.cancel()
        assertTrue(runCatching { job.await() }.exceptionOrNull() is CancellationException)
    } }
}
