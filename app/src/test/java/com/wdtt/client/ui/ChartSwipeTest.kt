package com.wdtt.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.wdtt.client.Sample
import com.wdtt.client.Snapshot
import com.wdtt.client.ui.home.StatKind
import com.wdtt.client.ui.home.StatSheet
import com.wdtt.client.ui.theme.ArdttTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The periods of a chart follow the finger: past the middle the next one stays, short of it the chart returns. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h900dp-hdpi")
class ChartSwipeTest {
    @get:Rule val compose = createComposeRule()

    private val now = 1_800_000_000_000L
    private val end = 11_000_000L
    private val data = Snapshot((0..1100).map { i ->
        Sample(i * 10_000L, i * 20.0 + 60 * kotlin.math.sin(i / 14.0), i * 5.0 + 20 * kotlin.math.sin(i / 9.0),
            44L + (18 * kotlin.math.sin(i / 37.0) + 14 * kotlin.math.sin(i / 3.1)).toLong())
    })

    private fun open(kind: StatKind) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ArdttTheme("dark") {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    StatSheet(kind, true, data, now - end, false, 4280.0, MaterialTheme.colorScheme.primary,
                        wall = { now }, elapsed = { end }) {}
                }
            }
        }
        compose.mainClock.advanceTimeBy(2000)
    }

    /** Pulls the chart by [dx] px, holds, looks at it in [held], then lets go. */
    private fun pull(caption: String, dx: Float, held: () -> Unit = {}) {
        val node = compose.onNode(hasText(caption) and androidx.compose.ui.test.hasContentDescription("", substring = true))
        node.performTouchInput { down(Offset(width / 2f, height / 2f)); repeat(20) { moveBy(Offset(dx / 20, 0f), 16) } }
        held()
        node.performTouchInput { advanceEventTime(400); moveBy(Offset(0.1f, 0f), 16); up() }
        compose.mainClock.advanceTimeBy(1500)
    }

    private fun shown(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().any { it.boundsInRoot.width > 100f }

    @Test fun theChartFollowsTheFinger() {
        open(StatKind.Ping)
        val start = compose.onNodeWithText("Задержка за 5 минут").fetchSemanticsNode().positionInRoot.x
        pull("Задержка за 5 минут", 330f) {
            val moved = compose.onNodeWithText("Задержка за 5 минут").fetchSemanticsNode().positionInRoot.x - start
            assertTrue("moved by $moved", moved > 250f)
            assertTrue("the longer period is not coming in", shown("Задержка за 30 минут"))
        }
        assertTrue(shown("Задержка за 30 минут"))
        assertTrue(!shown("Задержка за 5 минут"))
        pull("Задержка за 30 минут", -330f)
        assertTrue(shown("Задержка за 5 минут"))
    }

    @Test fun aShortPullComesBack() {
        open(StatKind.Traffic)
        pull("Скорость за 5 минут", 90f)
        assertTrue(shown("Скорость за 5 минут"))
        assertTrue(!shown("Скорость за 30 минут"))
    }

    @Test fun talkBackChangesThePeriod() {
        open(StatKind.Traffic)
        compose.onNode(hasText("Скорость за 5 минут")).fetchSemanticsNode().config[SemanticsActions.CustomActions]
            .single { it.label == "Больший период" }.action()
        compose.mainClock.advanceTimeBy(1500)
        assertTrue(shown("Скорость за 30 минут"))
    }

    /** For the owner: the swipe in motion. */
    @Test fun film() {
        org.junit.Assume.assumeTrue(System.getenv("SWIPE_FILM") != null)
        open(StatKind.Traffic)
        val dir = java.io.File("build/outputs/roborazzi/swipe").apply { deleteRecursively(); mkdirs() }
        var n = 0
        fun frames(count: Int) = repeat(count) {
            compose.mainClock.advanceTimeBy(40)
            captureScreenRoboImage(java.io.File(dir, "%04d.png".format(n++)).path)
        }
        frames(10)
        for ((caption, dx) in listOf("Скорость за 5 минут" to 360f, "Скорость за 30 минут" to 130f, "Скорость за 30 минут" to 360f, "Скорость за 1 час" to -360f)) {
            val node = compose.onNode(hasText(caption))
            node.performTouchInput { down(Offset(width / 2f, height / 2f)) }
            repeat(18) { i ->
                val step = kotlin.math.sin((i + .5f) / 18f * Math.PI.toFloat()) * dx * Math.PI.toFloat() / 36f
                compose.onNode(hasText(caption)).performTouchInput { moveBy(Offset(step, 0f), 40) }
                frames(1)
            }
            compose.onNode(hasText(caption)).performTouchInput { advanceEventTime(300); moveBy(Offset(0.1f, 0f), 16); up() }
            frames(22)
        }
    }
}
