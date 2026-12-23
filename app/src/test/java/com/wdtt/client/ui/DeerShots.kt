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
import com.wdtt.client.ui.festive.J
import com.wdtt.client.ui.festive.SleighMotion
import com.wdtt.client.ui.festive.SleighTrain
import com.wdtt.client.ui.festive.TrainPose
import com.wdtt.client.ui.festive.drawSleighTab
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * The New Year train close up for review (build/outputs/deershots): the figures by day, by
 * night and as silhouettes, the lead reindeer through a stride of the trot and of the gallop.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class DeerShots {
    private val density = Density(7f)
    private val slot = 82f * density.density
    private val tabH = 64f * density.density
    private val tallest = 46f * density.density

    private fun shot(name: String, cols: Int, rows: Int, scale: Float, cell: (Int) -> Triple<Int, TrainPose, Int>, before: (Int) -> Unit = {}) {
        val w = (slot * cols * scale).toInt()
        val h = (tabH * rows * scale).toInt()
        val image = ImageBitmap(w, h)
        val canvas = Canvas(image)
        CanvasDrawScope().draw(density, LayoutDirection.Ltr, canvas, Size(w.toFloat(), h.toFloat())) {
            canvas.scale(scale, scale)
            for (n in 0 until cols * rows) {
                before(n)
                val (tab, pose, look) = cell(n)
                translate(slot * (n % cols), tabH * (n / cols)) {
                    val night = look == 1
                    drawRect(if (night) Color(0xFF141C2C) else Color(0xFFC3D4EA), size = Size(slot, tabH))
                    drawRect(if (night) Color(0xFFB9C8E4) else Color(0xFFE9F0FA), Offset(0f, SleighTrain.groundIn(slot * 4, tabH, 0f, 0f, tallest)), Size(slot, tabH / 5f))
                    canvas.saveLayer(Rect(0f, 0f, slot, tabH), Paint())
                    val all = if (look == 2) -1e6f else 1e6f
                    drawSleighTab(tab, slot, tabH, tallest, Color(0xFF3A4454), -1e6f, all, pose, night = night)
                    canvas.restore()
                }
            }
        }
        val dir = File("build/outputs/deershots").apply { mkdirs() }
        FileOutputStream(File(dir, name)).use { image.asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Standing under the droplet: each thing a reindeer does to pass the time, at its height. */
    @Test fun idle() {
        val joints = listOf(J.FORE_NEAR, J.FORE_FAR, J.HIND_NEAR, J.HIND_FAR, J.EAR, J.TAIL, J.NECK, J.DEER_HEAD)
        val cells = ArrayList<Pair<Int, Int>>()
        for (tab in 3 downTo 2) {
            val m = SleighMotion(seed = 7)
            val most = FloatArray(joints.size)
            val at = IntArray(joints.size)
            repeat(60 * 150) { frame ->
                m.advance(1f / 60f, false, tab.toFloat())
                joints.forEachIndexed { k, j ->
                    val turn = Math.abs(m.pose.joints[tab][j * 5])
                    if (turn > most[k]) { most[k] = turn; at[k] = frame }
                }
            }
            at.sorted().forEach { cells += tab to it }
        }
        var m = SleighMotion(seed = 7)
        var frame = -1
        var tab = 3
        shot("idle.png", 4, 4, 0.55f, { Triple(cells[it].first, m.pose, 0) }) {
            if (cells[it].first != tab) { tab = cells[it].first; m = SleighMotion(seed = 7); frame = -1 }
            while (frame < cells[it].second) { m.advance(1f / 60f, false, tab.toFloat()); frame++ }
        }
    }

    /** The trailer and the sleigh close up, by day, by night and as silhouettes; the reins laid down, the clock out. */
    @Test fun figures() {
        val rest = TrainPose()
        shot("figures.png", 2, 1, 1.6f, { Triple(it, rest, 0) })
        shot("figures_more.png", 2, 2, 0.95f, { Triple(it % 2, rest, 1 + it / 2) })
        val clock = TrainPose().apply {
            clock = 1f
            reinsLaid = 1f
        }
        shot("clock.png", 2, 1, 1f, { Triple(1 + it, clock, 0) })
        val m = SleighMotion(seed = 11)
        repeat(60 * 7) { m.advance(1f / 60f, true, 3f) }
        shot("figures_going.png", 2, 2, 0.95f, { Triple(it % 2, m.pose, it / 2) })
        // What passes by: the lead reindeer at eight moments of eight ways.
        val ways = List(8) { k -> SleighMotion(seed = 20 + k).also { w -> repeat(60 * (6 + k % 3)) { w.advance(1f / 60f, true, 3f) } } }
        shot("scenery.png", 4, 2, 0.7f, { Triple(3, ways[it].pose, it / 4) })
    }

    @Test fun shots() {
        val rest = TrainPose()
        shot("close.png", 2, 1, 1.6f, { Triple(3 - it, rest, 0) })
        shot("standing.png", 3, 2, 0.8f, { Triple(if (it < 3) 3 else 2, rest, it % 3) })
        shot("train.png", 4, 3, 0.62f, { Triple(it % 4, rest, it / 4) })
        val m = SleighMotion(seed = 11)
        repeat(60 * 2) { m.advance(1f / 60f, true, 3f) }
        repeat(28) { m.advance(1f / 60f, true, 3f) }
        shot("trot.png", 4, 3, 0.55f, { Triple(3, m.pose, 0) }) { repeat(4) { m.advance(1f / 60f, true, 3f) } }
        repeat(60 * 4) { m.advance(1f / 60f, true, 3f) }
        shot("train_going.png", 4, 3, 0.62f, { Triple(it % 4, m.pose, it / 4) })
        shot("gallop.png", 4, 3, 0.55f, { Triple(3, m.pose, 0) }) { repeat(2) { m.advance(1f / 60f, true, 3f) } }
    }
}
