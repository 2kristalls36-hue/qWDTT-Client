package com.wdtt.client.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.SweepGradient
import com.wdtt.client.ui.components.surface.MaskedLight
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Android 8 cannot multiply two gradients in one shader: the way round it gives the same picture. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class MaskedLightTest {
    private fun picture(ground: Int, gradients: Boolean): Bitmap {
        val b = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)
        val c = Canvas(b).apply { drawColor(ground) }
        MaskedLight(
            SweepGradient(50f, 50f, intArrayOf(Color.GREEN, 0x403060FF, Color.GREEN), null),
            RadialGradient(50f, 50f, 48f, intArrayOf(0, Color.BLACK, 0), floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP),
            antiAlias = true, gradients = gradients,
        ).circle(c, 50f, 50f, 48f)
        MaskedLight(
            LinearGradient(100f, 0f, 200f, 0f, Color.RED, Color.BLUE, Shader.TileMode.CLAMP),
            LinearGradient(0f, 0f, 0f, 100f, Color.BLACK, 0, Shader.TileMode.CLAMP),
            antiAlias = false, gradients = gradients,
        ).apply { alpha = 128 }.rect(c, 110f, 10f, 190f, 90f)
        return b
    }

    @Test fun bothWaysLookTheSame() {
        for (ground in intArrayOf(Color.WHITE, 0xFF0D0D0F.toInt())) {
            val one = picture(ground, gradients = true)
            val through = picture(ground, gradients = false)
            var most = 0
            var drawn = 0
            for (x in 0 until one.width) for (y in 0 until one.height) {
                val a = one.getPixel(x, y)
                val b = through.getPixel(x, y)
                if (a != ground) drawn++
                for (s in intArrayOf(0, 8, 16)) most = maxOf(most, kotlin.math.abs((a shr s and 0xFF) - (b shr s and 0xFF)))
            }
            assertTrue("nothing drawn", drawn > 5000)
            assertTrue("the pictures differ by $most", most <= 8)
        }
    }
}
