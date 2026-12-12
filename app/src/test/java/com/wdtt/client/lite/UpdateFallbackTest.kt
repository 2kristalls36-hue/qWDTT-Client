package com.wdtt.client.lite

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateFallbackTest {
    private val loc = "https://github.com/${AppUpdate.REPO}/releases/tag/v1.4.3"

    @Test fun locationGivesVersion() {
        assertEquals("1.4.3", AppUpdate.versionFromLocation(loc))
        assertEquals("1.4.3", AppUpdate.versionFromLocation("v1.4.3"))
        assertEquals("1.4.3", AppUpdate.versionFromLocation("1.4.3"))
        assertNull(AppUpdate.versionFromLocation("https://github.com/x/y/releases"))
        assertNull(AppUpdate.versionFromLocation("мусор"))
        assertNull(AppUpdate.versionFromLocation(null))
        assertEquals("v1.4.3", AppUpdate.tagFromLocation(loc))
        assertNull(AppUpdate.tagFromLocation("https://github.com/x/y/releases/tag/nightly"))
    }

    @Test fun releaseFromTagPicksTheDeviceAbi() {
        val r = AppUpdate.releaseFromTag(loc, " Описание \n", listOf("arm64-v8a", "armeabi-v7a"))!!
        assertEquals("1.4.3", r.version)
        assertEquals("Описание", r.notes)
        assertEquals("qwdtt-client-1.4.3-arm64-v8a.apk", r.apkName)
        assertEquals("https://github.com/${AppUpdate.REPO}/releases/download/v1.4.3/qwdtt-client-1.4.3-arm64-v8a.apk", r.apkUrl)
        assertEquals("https://github.com/${AppUpdate.REPO}/releases/download/v1.4.3/SHA256SUMS.txt", r.sumsUrl)
        assertEquals("https://github.com/${AppUpdate.REPO}/releases/tag/v1.4.3", r.pageUrl)
        assertEquals("qwdtt-client-1.4.3-armeabi-v7a.apk", AppUpdate.releaseFromTag("v1.4.3", "", listOf("armeabi-v7a"))!!.apkName)
        assertEquals("qwdtt-client-1.4.3-x86_64.apk", AppUpdate.releaseFromTag("v1.4.3", "", listOf("x86_64"))!!.apkName)
        assertEquals("qwdtt-client-1.4.3-universal.apk", AppUpdate.releaseFromTag("v1.4.3", "", listOf("mips"))!!.apkName)
        assertNotNull(AppUpdate.releaseFromTag("v1.4.3", "", emptyList()))
        assertNull(AppUpdate.releaseFromTag("мусор", "", listOf("arm64-v8a")))
    }

    @Test fun repeatRule() {
        val h = 3600_000L
        assertTrue(AppUpdate.checkDue(1_000_000L, 0L, false))
        assertFalse(AppUpdate.checkDue(1000L + 14 * 60_000L, 1000L, false))
        assertTrue(AppUpdate.checkDue(1000L + 15 * 60_000L, 1000L, false))
        assertFalse(AppUpdate.checkDue(1000L + 5 * h, 1000L, true))
        assertTrue(AppUpdate.checkDue(1000L + 6 * h, 1000L, true))
    }
}
