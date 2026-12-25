package com.wdtt.client.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import com.wdtt.client.ui.components.control.FitText
import com.wdtt.client.ui.components.layout.rememberTabLabelGroup
import org.junit.Assert.assertTrue
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.github.takahirom.roborazzi.captureRoboImage
import androidx.compose.foundation.background
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.swipe
import androidx.compose.ui.geometry.Offset
import com.wdtt.client.ui.components.layout.ArdttNavItem
import com.wdtt.client.ui.components.layout.ArdttNavigationBar
import com.wdtt.client.ui.motion.Haptic
import com.wdtt.client.ui.theme.ArdttTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h300dp-xhdpi")
class NavDragTest {
    @get:Rule val compose = createComposeRule()

    @Test fun glassLabelsDrawWhileFitting() {
        // The panel can record the tabs before both weights report their size: the labels of
        // the glass bar must be drawn meanwhile, or the recorded frame has none.
        var group: com.wdtt.client.ui.components.control.FitGroup? = null
        compose.setContent { group = rememberTabLabelGroup() }
        compose.runOnIdle { assertTrue(group?.showWhileFitting == true) }
    }

    @Test fun dragAcrossTabsSelectsWhereReleased() {
        var route by mutableStateOf("a")
        compose.setContent {
            ArdttTheme {
                Box(Modifier.fillMaxWidth()) {
                    ArdttNavigationBar(
                        items = listOf("a", "b", "c", "d").map { ArdttNavItem(it, "Tab $it", Icons.Outlined.Home) },
                        selectedRoute = route,
                        onSelect = { route = it },
                    )
                }
            }
        }
        val a = compose.onNodeWithText("Tab a").fetchSemanticsNode().boundsInRoot.center
        val c = compose.onNodeWithText("Tab c").fetchSemanticsNode().boundsInRoot.center
        compose.onRoot().performTouchInput { swipe(Offset(a.x, a.y), Offset(c.x + 10f, c.y), durationMillis = 400) }
        compose.waitForIdle()
        assertEquals("c", route)
    }

    @Test fun dragBackAfterSwitchingTabs() {
        // Regression: tap to the second tab, then drag back to the first one.
        var route by mutableStateOf("a")
        compose.setContent {
            ArdttTheme {
                Box(Modifier.fillMaxWidth()) {
                    ArdttNavigationBar(
                        items = listOf("a", "b", "c", "d").map { ArdttNavItem(it, "Tab $it", Icons.Outlined.Home) },
                        selectedRoute = route,
                        onSelect = { route = it },
                    )
                }
            }
        }
        compose.onNodeWithText("Tab b").performClick()
        compose.waitForIdle()
        assertEquals("b", route)
        val a = compose.onNodeWithText("Tab a").fetchSemanticsNode().boundsInRoot.center
        val b = compose.onNodeWithText("Tab b").fetchSemanticsNode().boundsInRoot.center
        compose.onRoot().performTouchInput { swipe(Offset(b.x, b.y), Offset(a.x - 10f, a.y), durationMillis = 400) }
        compose.waitForIdle()
        assertEquals("a", route)
    }

    @Test fun dragVibratesOnceWhenTakenAndOnceWhenLetGo() {
        // Without glass: one vibration when the drag starts, one on release; none on the
        // tabs the droplet passes.
        val felt = mutableListOf<com.wdtt.client.ui.motion.Haptic>()
        val haptics = com.wdtt.client.ui.motion.AppHaptics(null, { felt += it }) { true }
        var route by mutableStateOf("a")
        compose.setContent {
            ArdttTheme {
                androidx.compose.runtime.CompositionLocalProvider(com.wdtt.client.ui.motion.LocalAppHaptics provides haptics) {
                    Box(Modifier.fillMaxWidth()) {
                        ArdttNavigationBar(
                            items = listOf("a", "b", "c", "d").map { ArdttNavItem(it, "Tab $it", Icons.Outlined.Home) },
                            selectedRoute = route,
                            onSelect = { route = it },
                        )
                    }
                }
            }
        }
        val a = compose.onNodeWithText("Tab a").fetchSemanticsNode().boundsInRoot.center
        val c = compose.onNodeWithText("Tab c").fetchSemanticsNode().boundsInRoot.center
        compose.onRoot().performTouchInput {
            down(a)
            val steps = 40
            for (i in 1..steps) moveTo(Offset(a.x + (c.x - a.x) * i / steps, a.y))
            up()
        }
        compose.waitForIdle()
        assertEquals("c", route)
        assertEquals(listOf(Haptic.Grab, Haptic.Drop), felt)
    }

    private fun glassBar(felt: MutableList<Haptic>, onPosition: (Float) -> Unit = {}, onJump: (Int?) -> Unit = {}, onRoute: (String) -> Unit) {
        val haptics = com.wdtt.client.ui.motion.AppHaptics(null, { felt += it }) { true }
        // The glass is animated without end: the clock is moved by hand.
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ArdttTheme {
                var route by androidx.compose.runtime.remember { mutableStateOf("a") }
                val glass = com.wdtt.client.ui.components.surface.GlassBackdrop(androidx.compose.ui.graphics.rememberGraphicsLayer())
                                androidx.compose.runtime.CompositionLocalProvider(
                    com.wdtt.client.ui.motion.LocalAppHaptics provides haptics,
                    com.wdtt.client.ui.components.surface.LocalGlassBackdrop provides glass,
                ) {
                    Box(Modifier.fillMaxWidth()) {
                        ArdttNavigationBar(
                            items = listOf("a", "b", "c", "d").map { ArdttNavItem(it, "Tab $it", Icons.Outlined.Home) },
                            selectedRoute = route,
                            onSelect = { route = it; onRoute(it) },
                            onPosition = onPosition,
                            onJump = onJump,
                        )
                    }
                }
            }
        }
    }

    @Test fun glassDropletVibratesOnTouchAndOnRelease() {
        // Liquid glass: one vibration when the droplet swells under the finger and one when
        // it is let go; none on the tabs it passes, no click when it lands.
        val felt = mutableListOf<com.wdtt.client.ui.motion.Haptic>()
        var route = "a"
        glassBar(felt) { route = it }
        val a = compose.onNodeWithText("Tab a").fetchSemanticsNode().boundsInRoot.center
        val c = compose.onNodeWithText("Tab c").fetchSemanticsNode().boundsInRoot.center
        compose.onRoot().performTouchInput {
            down(a)
            val steps = 40
            for (i in 1..steps) moveTo(Offset(a.x + (c.x - a.x) * i / steps, a.y))
            up()
        }
        compose.mainClock.advanceTimeBy(2000)
        assertEquals("c", route)
        assertEquals(listOf(Haptic.Grab, Haptic.Drop), felt)
    }

    @Test fun glassTapVibratesOnce() {
        val felt = mutableListOf<com.wdtt.client.ui.motion.Haptic>()
        var route = "a"
        glassBar(felt) { route = it }
        compose.onNodeWithText("Tab c").performClick()
        compose.mainClock.advanceTimeBy(2000)
        assertEquals("c", route)
        // A quick tap: one vibration, on the touch.
        assertEquals(listOf(Haptic.Grab), felt)
    }

    @Test fun dropletSwellsWhenHeldOrPulledNotOnATap() {
        var touching by mutableStateOf(false)
        var dragging by mutableStateOf(false)
        var position by mutableStateOf(1f)
        var lift = 0f
        var most = 0f
        compose.mainClock.autoAdvance = false
        compose.setContent {
            lift = com.wdtt.client.ui.components.layout.dropletLift(touching, dragging) { position < 0.95f }.value
            if (lift > most) most = lift
        }
        fun set(touch: Boolean, drag: Boolean, ms: Long) {
            touching = touch; dragging = drag
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
            compose.mainClock.advanceTimeBy(ms)
        }
        set(false, false, 100)
        // A tap within its limit.
        set(true, false, 90); set(false, false, 800)
        assertEquals(0f, most, 0f)
        // Two taps in a row are not one hold.
        set(true, false, 90); set(false, false, 50); set(true, false, 90); set(false, false, 800)
        assertEquals(0f, most, 0f)
        // Held where it stands: well on its way after a quarter of a second.
        set(true, false, 260)
        assertTrue("lift $lift", lift > 0.5f)
        set(true, false, 1500)
        assertEquals(1f, lift, 0.01f)
        set(false, false, 1500)
        assertEquals(0f, lift, 0.01f)
        // Pulled at once: it swells without the wait, and shrinks as soon as it is let go.
        set(true, true, 150)
        assertTrue("lift $lift", lift > 0.5f)
        set(false, true, 1500)
        assertEquals(0f, lift, 0.01f)
        // Another tab: not on the way, however long that takes, nor on arrival; only if the finger stays.
        most = 0f
        position = 0f
        set(true, false, 600)
        position = 1f
        set(true, false, 200)
        assertEquals(0f, most, 0f)
        set(true, false, 1500)
        assertEquals(1f, lift, 0.01f)
        set(false, false, 1500)
        // Taken on the way and pulled: at once.
        position = 0f
        set(true, true, 150)
        assertTrue("lift $lift", lift > 0.5f)
    }

    @Test fun glassHoldVibratesOnTouchAndOnRelease() {
        val felt = mutableListOf<com.wdtt.client.ui.motion.Haptic>()
        var route = "a"
        glassBar(felt) { route = it }
        val c = compose.onNodeWithText("Tab c").fetchSemanticsNode().boundsInRoot.center
        compose.onRoot().performTouchInput {
            down(c)
            advanceEventTime(com.wdtt.client.ui.motion.DROPLET_TAP_MS + 200)
            up()
        }
        compose.mainClock.advanceTimeBy(2000)
        assertEquals("c", route)
        assertEquals(listOf(Haptic.Grab, Haptic.Drop), felt)
    }

    @Test fun glassPressSlidOffTheBarPutsTheDropletBack() {
        // The droplet goes under the finger on touch; a press that ends off the bar does not
        // select the tab, and the droplet returns to the current one.
        val felt = mutableListOf<Haptic>()
        var route = "a"
        var pos = 0f
        glassBar(felt, onPosition = { pos = it }) { route = it }
        val c = compose.onNodeWithText("Tab c").fetchSemanticsNode().boundsInRoot.center
        compose.onRoot().performTouchInput {
            down(c)
            for (i in 1..20) moveTo(Offset(c.x, c.y - 30f * i))
            up()
        }
        compose.mainClock.advanceTimeBy(2000)
        assertEquals("a", route)
        assertEquals(0f, pos, 0.001f)
    }

    @Test fun dropletTakenOffCentreDoesNotJumpToTheFinger() {
        // Regression: the droplet on the first tab taken right of its centre and pulled
        // left jumped right for a moment (and the screens with it), then came back.
        var pos = 0f
        var maxPos = 0f
        compose.setContent {
            ArdttTheme {
                var route by androidx.compose.runtime.remember { mutableStateOf("a") }
                Box(Modifier.fillMaxWidth()) {
                    ArdttNavigationBar(
                        items = listOf("a", "b", "c", "d").map { ArdttNavItem(it, "Tab $it", Icons.Outlined.Home) },
                        selectedRoute = route,
                        onSelect = { route = it },
                        onPosition = { pos = it; if (it > maxPos) maxPos = it },
                    )
                }
            }
        }
        val a = compose.onNodeWithText("Tab a").fetchSemanticsNode().boundsInRoot
        val start = Offset(a.center.x + a.width * 0.35f, a.center.y)
        compose.onRoot().performTouchInput {
            down(start)
            for (i in 1..20) moveTo(Offset(start.x - 12f * i, start.y))
            up()
        }
        compose.waitForIdle()
        assertEquals(0f, pos, 0.001f)
        assertEquals(0f, maxPos, 0.001f)
    }

    @Test fun dropletStaysInsideTheBar() {
        val bar = 400f
        val pad = 8f
        val slot = (bar - pad * 2) / 4
        // Swollen droplet over the last tab: its edge stays the inset away from the bar edge.
        val half = slot * 0.61f
        val cx = com.wdtt.client.ui.components.layout.dropletCenter(bar, pad, slot, 3f, half, 6f)
        assertEquals(bar - 6f, cx + half, 0.01f)
        val cx0 = com.wdtt.client.ui.components.layout.dropletCenter(bar, pad, slot, 0f, half, 6f)
        assertEquals(6f, cx0 - half, 0.01f)
        // In the middle it is not moved.
        assertEquals(pad + slot * 1.5f, com.wdtt.client.ui.components.layout.dropletCenter(bar, pad, slot, 1f, half, 6f), 0.01f)
    }

    @Test fun heldDropletCornerIsConcentricWithTheBar() {
        val base = 28f; val track = 72f; val margin = 1.6f; val restInset = 5.728f; val min = 10f
        // At rest: the same as before (bar corner less the rest inset).
        assertEquals(base - restInset, com.wdtt.client.ui.components.layout.dropletCorner(base, track, margin, restInset, min, 0f), 1e-4f)
        // Held: the bar corner less the new (smaller) distance to the bar edge.
        val inset = (track - (track - margin)) / 2f
        assertEquals(base - inset, com.wdtt.client.ui.components.layout.dropletCorner(base, track, margin, restInset, min, 1f), 1e-4f)
        // Never sharper than the minimum, never past half the height.
        assertEquals(min, com.wdtt.client.ui.components.layout.dropletCorner(12f, track, margin, restInset, min, 0f), 1e-4f)
        assertEquals((track - margin) / 2f, com.wdtt.client.ui.components.layout.dropletCorner(60f, track, margin, restInset, min, 1f), 1e-4f)
    }

    private fun lensShot(theme: String, clear: Float = 0.5f) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ArdttTheme(themeMode = theme) {
                val glass = com.wdtt.client.ui.components.surface.GlassBackdrop(androidx.compose.ui.graphics.rememberGraphicsLayer())
                glass.transparency = clear
                androidx.compose.runtime.CompositionLocalProvider(com.wdtt.client.ui.components.surface.LocalGlassBackdrop provides glass) {
                    Box(Modifier.fillMaxWidth().background(androidx.compose.material3.MaterialTheme.colorScheme.background)) {
                        ArdttNavigationBar(
                            items = listOf(
                                ArdttNavItem("tunnel", "Главная", Icons.Outlined.Home),
                                ArdttNavItem("profiles", "Профили", Icons.Outlined.Home),
                                ArdttNavItem("exceptions", "Приложения", Icons.Outlined.Home),
                                ArdttNavItem("settings", "Настройки", Icons.Outlined.Home),
                            ),
                            selectedRoute = "tunnel",
                            onSelect = {},
                        )
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(500)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/tab_lens_rest_$theme${if (clear > 0.5f) "_clear" else ""}.png")
        val a = compose.onNodeWithText("Главная").fetchSemanticsNode().boundsInRoot.center
        val b = compose.onNodeWithText("Профили").fetchSemanticsNode().boundsInRoot.center
        compose.onRoot().performTouchInput {
            down(Offset(a.x, a.y))
            moveTo(Offset(a.x + 40f, a.y)); moveTo(Offset((a.x + b.x) / 2f, a.y))
        }
        compose.mainClock.advanceTimeBy(400)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/tab_lens_mid_$theme${if (clear > 0.5f) "_clear" else ""}.png")
        compose.onRoot().performTouchInput { moveTo(Offset((a.x + b.x) / 2f + 30f, a.y)); moveTo(Offset(b.x - 10f, a.y)) }
        compose.mainClock.advanceTimeBy(500)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/tab_lens_$theme${if (clear > 0.5f) "_clear" else ""}.png")
        compose.onRoot().performTouchInput { up() }
        compose.mainClock.advanceTimeBy(800)
    }

    @Test fun tabLensLight() = lensShot("light")
    @Test fun tabLensDark() = lensShot("dark")
    @Test fun tabLensClearDark() = lensShot("dark", clear = 1f)
    @Test fun tabLensClearLight() = lensShot("light", clear = 1f)

    /**
     * The bold part of a label goes with the droplet: held halfway between two tabs, the
     * droplet covers part of each label, and only that part is bold (shot for review). The
     * bold copy is not read out: each label is still one node.
     */
    @Test fun labelWeightFollowsTheDroplet() {
        val felt = mutableListOf<com.wdtt.client.ui.motion.Haptic>()
        glassBar(felt) {}
        val a = compose.onNodeWithText("Tab a").fetchSemanticsNode().boundsInRoot.center
        val b = compose.onNodeWithText("Tab b").fetchSemanticsNode().boundsInRoot.center
        compose.onRoot().performTouchInput {
            down(a)
            val steps = 20
            for (i in 1..steps) moveTo(Offset(a.x + (b.x - a.x) * 0.45f * i / steps, a.y))
        }
        compose.mainClock.advanceTimeBy(600)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/nav_label_weight_midway.png")
        assertEquals(1, compose.onAllNodesWithText("Tab a").fetchSemanticsNodes().size)
        assertEquals(1, compose.onAllNodesWithText("Tab b").fetchSemanticsNodes().size)
        compose.onRoot().performTouchInput { up() }
        compose.mainClock.advanceTimeBy(2000)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/nav_label_weight_rest.png")
    }

    @Test fun farTapJumpsStraightToTheTab() {
        // A tap two tabs away: the droplet travels, the screens are told to go straight
        // to the target at its start, and the jump is over when it lands.
        val jumps = mutableListOf<Int?>()
        var route = "a"
        glassBar(mutableListOf(), onJump = { jumps += it }) { route = it }
        compose.onNodeWithText("Tab d").performClick()
        compose.mainClock.advanceTimeBy(2000)
        assertEquals("d", route)
        assertEquals(true, 3 in jumps)
        assertEquals(null, jumps.last())
        // The next tab over is a plain slide, no jump.
        jumps.clear()
        compose.onNodeWithText("Tab c").performClick()
        compose.mainClock.advanceTimeBy(2000)
        assertEquals(true, jumps.all { it == null })
    }

    @Test fun aTapLiftedLateNeverLeavesTheScreensHeld() {
        // As on a phone: the finger stays down a moment, the droplet is already on its way
        // when the tab is selected on release; then a next tab. Every jump is cleared.
        val jumps = mutableListOf<Int?>()
        var route = "a"
        glassBar(mutableListOf(), onJump = { jumps += it }) { route = it }
        val d = compose.onNodeWithText("Tab d").fetchSemanticsNode().boundsInRoot.center
        compose.onRoot().performTouchInput { down(d) }
        compose.mainClock.advanceTimeBy(250)
        compose.onRoot().performTouchInput { up() }
        compose.mainClock.advanceTimeBy(2000)
        assertEquals("d", route)
        assertEquals(true, 3 in jumps)
        assertEquals(null, jumps.last())
        val b = compose.onNodeWithText("Tab b").fetchSemanticsNode().boundsInRoot.center
        compose.onRoot().performTouchInput { down(b) }
        compose.mainClock.advanceTimeBy(250)
        compose.onRoot().performTouchInput { up() }
        compose.mainClock.advanceTimeBy(2000)
        assertEquals("b", route)
        assertEquals(null, jumps.last())
    }

    @Test fun aFingerLiftedNearTheTargetKeepsTheJump() {
        // The finger stays down until the droplet is within a tab of the target (or has
        // landed): the travel started on release must keep the screens on the target, not
        // let them follow the droplet over the tab in between. The jump is cleared only
        // with the droplet on the target.
        val jumps = mutableListOf<Pair<Int?, Float>>()
        var pos = 0f
        var route = "a"
        glassBar(mutableListOf(), onPosition = { pos = it }, onJump = { jumps += it to pos }) { route = it }
        for (hold in listOf(120L, 250L, 400L, 450L, 500L, 550L, 600L, 900L)) {
            val (label, index) = if (route == "a") "d" to 3 else "a" to 0
            jumps.clear()
            val at = compose.onNodeWithText("Tab $label").fetchSemanticsNode().boundsInRoot.center
            compose.onRoot().performTouchInput { down(at) }
            compose.mainClock.advanceTimeBy(hold)
            compose.onRoot().performTouchInput { up() }
            compose.mainClock.advanceTimeBy(2000)
            assertEquals(label, route)
            assertEquals("hold $hold ms: $jumps", index, jumps.first().first)
            val cleared = jumps.first { it.first == null }
            assertEquals("hold $hold ms, the jump was cleared before the landing: $jumps", index.toFloat(), cleared.second, 0.02f)
            assertEquals(null, jumps.last().first)
        }
    }
}
