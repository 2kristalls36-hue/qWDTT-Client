package com.wdtt.client.ui.home

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.wdtt.client.lite.PowerLevel
import com.wdtt.client.lite.StageView
import com.wdtt.client.ui.theme.ArdttTheme
import com.wdtt.client.ui.theme.LevelLook
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The small eclipse by the status: lit round as far as the stage, red where one failed. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-420dpi")
class StatusEclipseTest {
    @get:Rule val compose = createComposeRule()

    private data class Now(val state: TunnelUiState, val stage: StageView? = null, val notice: Boolean = false)

    private val now = mutableStateOf(Now(TunnelUiState.Off))
    private fun stage(n: Int, failed: Boolean = false) = StageView(n - 1, 7, "Этап", failed)

    private fun start(dark: Boolean = true) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ArdttTheme(themeMode = if (dark) "dark" else "light") {
                Box(Modifier.size(40.dp).background(MaterialTheme.colorScheme.background), Alignment.Center) {
                    val n = now.value
                    StatusEclipse(LevelLook.of(PowerLevel.Balanced, dark, festive = false), n.state, n.stage, n.notice, Modifier.size(12.dp))
                }
            }
        }
        compose.mainClock.advanceTimeBy(1500)
    }

    private fun show(n: Now, ms: Long = 1500) {
        now.value = n
        Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeBy(ms)
    }

    private fun picture(name: String): Bitmap {
        val file = java.io.File("build/outputs/roborazzi/status_eclipse/$name.png")
        compose.onRoot().captureRoboImage(file.path)
        return android.graphics.BitmapFactory.decodeFile(file.path)
    }

    private fun Bitmap.green(x: Double, y: Double) = getPixel(x.toInt(), y.toInt()).let { Color.green(it) - Color.red(it) > 80 }
    private fun Bitmap.red(x: Double, y: Double) = getPixel(x.toInt(), y.toInt()).let { Color.red(it) - Color.green(it) > 80 }

    /** Which of 36 points of the ring, clockwise from the top, are lit. */
    private fun ring(b: Bitmap, red: Boolean = false): List<Int> {
        val r = 5.0 * b.width / 40
        return (0 until 36).filter {
            val a = Math.toRadians(it * 10.0 + 5)
            val x = b.width / 2.0 + r * sin(a)
            val y = b.height / 2.0 - r * cos(a)
            if (red) b.red(x, y) else b.green(x, y)
        }
    }

    @Test fun reachFollowsTheStages() {
        assertEquals(0f, statusReach(TunnelUiState.Off, null), 0f)
        val steps = (1..7).map { statusReach(TunnelUiState.Connecting, stage(it)) }
        assertEquals(steps.sorted(), steps)
        assertTrue(statusReach(TunnelUiState.Connecting, null) in 0.01f..steps.first())
        assertEquals(1f, steps.last(), 0f)
        assertEquals(4f / 7f, statusReach(TunnelUiState.Off, stage(4, failed = true)), 0.001f)
        assertEquals(1f, statusReach(TunnelUiState.On, null), 0f)
        assertEquals(1f, statusReach(TunnelUiState.Paused, null), 0f)
        assertEquals("waiting for VK looks as a pause", 1f, statusReach(TunnelUiState.Connecting, null, notice = true), 0f)
    }

    @Test fun lightGoesRoundByTheStages() {
        start()
        assertEquals("off, nothing is lit", emptyList<Int>(), ring(picture("off")))
        for (n in 1..6) {
            show(Now(TunnelUiState.Connecting, stage(n)))
            val lit = ring(picture("stage$n"))
            val end = 36 * n / 7
            assertTrue("stage $n: $lit", (1 until end - 1).all { it in lit } && (end + 3..32).none { it in lit })
        }
        show(Now(TunnelUiState.Off))
        assertEquals("off again, nothing is left", emptyList<Int>(), ring(picture("off_again")))
        show(Now(TunnelUiState.On))
        val on = picture("on")
        assertEquals("all round", 36, ring(on).size)
        assertTrue("dark theme: the disc stays dark", !on.green(on.width / 2.0, on.height / 2.0))
    }

    @Test fun discIsFilledOnALightGround() {
        start(dark = false)
        val off = picture("light_off")
        assertTrue(!off.green(off.width / 2.0, off.height / 2.0))
        show(Now(TunnelUiState.On))
        val on = picture("light_on")
        assertTrue(on.green(on.width / 2.0, on.height / 2.0))
    }

    @Test fun failedStageIsRed() {
        start()
        show(Now(TunnelUiState.Connecting, stage(4)))
        show(Now(TunnelUiState.Off, stage(4, failed = true)))
        val b = picture("failed")
        assertEquals("no green left", emptyList<Int>(), ring(b))
        val red = ring(b, red = true)
        assertTrue("$red", (1..18).all { it in red } && (24..32).none { it in red })
    }

    /** Battery saver: the light changes at once. */
    @Test fun atOnceInBatterySaver() {
        val pm = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
            .getSystemService(android.os.PowerManager::class.java)
        org.robolectric.Shadows.shadowOf(pm).setIsPowerSaveMode(true)
        start()
        show(Now(TunnelUiState.On), ms = 48)
        assertEquals(36, ring(picture("saver")).size)
    }
}
