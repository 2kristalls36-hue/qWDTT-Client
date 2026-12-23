package com.wdtt.client.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.wdtt.client.ui.festive.SleighMotion
import com.wdtt.client.ui.festive.SleighTrain
import com.wdtt.client.ui.festive.drawSleighTab
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * The sleigh and the two reindeer close up as they set off, gallop and stop, for review
 * (build/outputs/deerfilm, 60 frames a second, by day in colour).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class DeerFilm {
    @Test fun film() {
        val dir = File("build/outputs/deerfilm").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        val density = Density(4f)
        val slot = 82f * density.density
        val tabH = 64f * density.density
        val w = (slot * 3).toInt()
        val h = tabH.toInt()
        val tallest = 46f * density.density
        val motion = SleighMotion(seed = 11)
        var frame = 0
        for (s in 0 until 60 * 17) {
            motion.advance(1f / 60f, s < 60 * 14, 3f)
            if (s < 60) continue
            val image = ImageBitmap(w, h)
            val canvas = Canvas(image)
            CanvasDrawScope().draw(density, LayoutDirection.Ltr, canvas, Size(w.toFloat(), h.toFloat())) {
                drawRect(Color(0xFFB9CCE6))
                drawRect(Color(0xFFE9F0FA), Offset(0f, SleighTrain.groundIn(slot * 4, tabH, 0f, 0f, tallest)), size)
                for (i in 1..3) translate(slot * (i - 1), 0f) {
                    canvas.saveLayer(Rect(-slot, -tabH, slot * 2f, tabH * 2f), Paint())
                    drawSleighTab(i, slot, tabH, tallest, Color(0xFF3A4454), -1e5f, 1e5f, motion.pose, night = false)
                    canvas.restore()
                }
            }
            FileOutputStream(File(dir, "f_%04d.png".format(frame++))).use {
                image.asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
        }
        println("deer film: $frame frames")
    }
}
