package com.wdtt.client

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream

/** The VK account's photo: saved once per address, kept when VK does not answer, gone on sign-out. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class VkAvatarTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val downloader = VkAvatar.downloader
    private val asked = mutableListOf<String>()

    private fun picture(color: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    private fun serve(bytes: ByteArray?) {
        VkAvatar.downloader = { url -> asked += url; bytes }
    }

    @After fun reset() {
        VkAvatar.downloader = downloader
        VkAvatar.forget(context)
    }

    @Test fun savesThePhotoOnce() = runBlocking<Unit> {
        val red = picture(Color.RED)
        serve(red)
        assertEquals(A, VkAvatar.sync(context, A, ""))
        assertArrayEquals(red, VkAvatar.file(context).readBytes())
        assertNotNull(VkAvatar.load(context))
        // The same address: nothing is downloaded again.
        assertEquals(A, VkAvatar.sync(context, A, A))
        assertEquals(listOf(A), asked)
        // A new photo replaces the old one.
        val blue = picture(Color.BLUE)
        serve(blue)
        assertEquals(B, VkAvatar.sync(context, B, A))
        assertArrayEquals(blue, VkAvatar.file(context).readBytes())
    }

    @Test fun theLastPhotoStaysWhenVkDoesNotAnswer() = runBlocking<Unit> {
        val red = picture(Color.RED)
        serve(red)
        VkAvatar.sync(context, A, "")
        serve(null)
        // Kept, under its own address, so the new one is asked for again next time.
        assertEquals(A, VkAvatar.sync(context, B, A))
        assertArrayEquals(red, VkAvatar.file(context).readBytes())
        serve("<html>not a picture</html>".toByteArray())
        assertEquals(A, VkAvatar.sync(context, B, A))
        assertArrayEquals(red, VkAvatar.file(context).readBytes())
        // Nothing saved before: nothing to show.
        VkAvatar.forget(context)
        assertEquals("", VkAvatar.sync(context, B, ""))
        assertNull(VkAvatar.load(context))
    }

    @Test fun theSamePhotoFromAnotherServerIsNotAnotherPhoto() {
        val one = "https://sun1-1.userapi.com/s/v1/ig2/abc.jpg?quality=95&crop=1,2,3,3&as=32x32&cs=200x200"
        assertTrue(VkAvatar.samePhoto(one, "https://sun9-77.userapi.com/s/v1/ig2/abc.jpg?quality=95&crop=1,2,3,3&cs=200x200&sign=9"))
        assertTrue(!VkAvatar.samePhoto(one, one.replace("abc", "abd")))
        assertTrue(!VkAvatar.samePhoto(one, one.replace("crop=1", "crop=5")))
        assertTrue(!VkAvatar.samePhoto(one, ""))
    }

    @Test fun noPhotoAndSignOutLeaveNothing() = runBlocking<Unit> {
        serve(picture(Color.RED))
        VkAvatar.sync(context, A, "")
        assertTrue(VkAvatar.file(context).exists())
        // The account removed its photo.
        assertEquals("", VkAvatar.sync(context, "", A))
        assertFalse(VkAvatar.file(context).exists())
        VkAvatar.sync(context, A, "")
        VkAvatar.forget(context)
        assertFalse(VkAvatar.file(context).exists())
        assertNull(VkAvatar.load(context))
    }

    private companion object {
        const val A = "https://sun1-1.userapi.com/a.jpg"
        const val B = "https://sun1-1.userapi.com/b.jpg"
    }
}
