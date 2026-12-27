package com.wdtt.client

import android.util.AndroidRuntimeException
import android.webkit.CookieManager
import com.wdtt.client.vkauth.VkLoginActivity
import com.wdtt.client.vkauth.VkSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowLooper

/** A system without a WebView: removed, switched off, or being updated. Asking for its cookies throws. */
@Implements(CookieManager::class)
class NoCookies {
    companion object {
        @JvmStatic
        @Implementation
        fun getInstance(): CookieManager = throw AndroidRuntimeException("Failed to load WebView provider: No WebView installed")
    }
}

/** 1.6.0 on Android 8 without a WebView closed on the first screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], shadows = [NoCookies::class])
class NoWebViewTest {
    @Test fun nobodyIsSignedIn() {
        assertNull(VkSession.cookies())
        assertFalse(VkSession.hasSessionCookie())
        assertEquals("", VkSession.cookieHeader())
        assertFalse(VkAuthWebViewManager.hasVkSessionCookie())
    }

    @Test fun signingOutEnds() {
        // It goes over to the main thread, which is this one: started and let run, not waited for.
        val out = CoroutineScope(Dispatchers.IO).launch { VkSession.clear() }
        val end = System.currentTimeMillis() + 10_000
        while (!out.isCompleted && System.currentTimeMillis() < end) {
            ShadowLooper.idleMainLooper()
            Thread.sleep(20)
        }
        assertTrue(out.isCompleted && !out.isCancelled)
        VkAuthWebViewManager.clearVkAuthCookies()
    }

    @Test fun theSignInWindowClosesItself() {
        val window = Robolectric.buildActivity(VkLoginActivity::class.java).create().get()
        assertTrue(window.isFinishing)
    }
}
