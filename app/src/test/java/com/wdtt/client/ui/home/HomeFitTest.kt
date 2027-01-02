package com.wdtt.client.ui.home

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.wdtt.client.MainActivity
import com.wdtt.client.TunnelManager
import com.wdtt.client.lite.LiteSettings
import com.wdtt.client.lite.PowerLevel
import com.wdtt.client.lite.Whitelists
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowNetwork

/**
 * The connect button and what stands round it on phones, with a large font and on tablets: the
 * button keeps its size whatever the state and the level are, nothing lies over anything else.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h752dp-xhdpi")
class HomeFitTest {
    @get:Rule val compose = createEmptyComposeRule()

    @After fun reset() {
        TunnelManager.running.value = false
        TunnelManager.isConnecting.value = false
        com.wdtt.client.lite.DefaultNetwork.override = null
    }

    private val context get() = ApplicationProvider.getApplicationContext<android.content.Context>()

    private fun settle(rounds: Int = 6) = repeat(rounds) {
        Thread.sleep(20)
        ShadowLooper.idleMainLooper()
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeBy(250)
    }

    private fun find(m: SemanticsMatcher): Rect? = compose.onAllNodes(m, useUnmergedTree = true).fetchSemanticsNodes()
        .map { it.boundsInRoot }.firstOrNull { it.width > 0f && it.height > 0f }

    /** Sizes and gaps of one state, in dp. */
    private data class Fit(
        val disc: Float, val header: Float, val badge: Float?, val status: Float, val tiles: Float, val card: Float, val bar: Float, val cardHeight: Float,
    )

    private fun fit(label: String, status: String, level: PowerLevel, tilesShown: Boolean): Fit {
        val d = context.resources.displayMetrics.density
        val disc = requireNotNull(find(hasContentDescription(label))) { "no button «$label»" }
        val chip = requireNotNull(find(hasText("Нет профиля")))
        val line = requireNotNull(find(hasText(status))) { "no «$status»" }
        val card = requireNotNull(find(androidx.compose.ui.test.hasTestTag(POWER_CARD_TAG)))
        // Below the edge on the smallest screens: there it comes with a scroll.
        val end = find(androidx.compose.ui.test.hasTestTag(POWER_DETAILS_TAG)) ?: card
        // The festive train replaces the label with an accessible icon.
        val bar = requireNotNull(find(hasText("Главная") or hasContentDescription("Главная")))
        val tiles = if (tilesShown) requireNotNull(find(hasText("Время"))) else null
        val badge = find(hasContentDescription("белые списки", substring = true, ignoreCase = true))?.let {
            val dx = it.center.x - disc.center.x
            val dy = it.center.y - disc.center.y
            kotlin.math.hypot(dx, dy) / d - disc.width / d / 2f - 43f / 2f
        }
        return Fit(
            disc = disc.width / d, header = (disc.top - chip.bottom) / d, badge = badge,
            status = (line.top - disc.bottom) / d,
            tiles = if (tiles == null) 0f else (tiles.top - line.bottom) / d,
            card = if (tiles == null) (card.top - line.bottom) / d else (card.top - tiles.bottom) / d,
            bar = (bar.top - end.bottom) / d,
            // The whole card, the part under the edge of the screen too.
            cardHeight = compose.onAllNodes(androidx.compose.ui.test.hasTestTag(POWER_CARD_TAG), useUnmergedTree = true)
                .fetchSemanticsNodes().first().size.height / d,
        )
    }

    private fun look(name: String, qualifiers: String, font: Float = 1f, simple: Boolean = false, level: PowerLevel = PowerLevel.Balanced): Map<String, Fit> {
        RuntimeEnvironment.setQualifiers(qualifiers)
        RuntimeEnvironment.setFontScale(font)
        runBlocking {
            LiteSettings(context).run {
                savePowerLevel(level)
                saveSimpleMode(simple)
                saveWhatsNewSeen(com.wdtt.client.BuildConfig.VERSION_NAME)
            }
        }
        reset()
        val network = ShadowNetwork.newInstance(301)
        Whitelists.pretend(network, detected = false)
        com.wdtt.client.lite.DefaultNetwork.override = com.wdtt.client.lite.DefaultNetwork.Info(network, cellular = true)
        compose.mainClock.autoAdvance = false
        val found = LinkedHashMap<String, Fit>()
        ActivityScenario.launch(MainActivity::class.java).use {
            settle(10)
            fun shot(state: String) = captureScreenRoboImage("build/outputs/roborazzi/fit/${name}_$state.png")
            found["off"] = fit("Подключиться", "Не подключено", level, false); shot("off")
            TunnelManager.isConnecting.value = true
            settle()
            found["connecting"] = fit("Подключение", "Подключение…", level, false)
            TunnelManager.isConnecting.value = false
            TunnelManager.running.value = true
            TunnelManager.connectedSinceMs.value = System.currentTimeMillis() - 4_000_000
            settle(10)
            found["on"] = fit("Отключиться", "Подключено", level, true); shot("on")
        }
        return found
    }

    private fun check(name: String, found: Map<String, Fit>, least: Float, fits: Boolean = true, across: Boolean = false, simple: Boolean = false) {
        val sizes = found.values.map { it.disc }
        assertTrue("$name: the disc is ${sizes.min()} dp, $least expected", sizes.min() >= least - 0.5f)
        assertEquals("$name: one size in every state", sizes.min(), sizes.max(), 0.6f)
        // Locked or not, the card has one height (the simple mode keeps its own card).
        val heights = found.values.map { it.cardHeight }
        if (!simple) assertEquals("$name: the card has one height", heights.min(), heights.max(), 2f)
        found.forEach { (state, f) ->
            assertTrue("$name $state: under the header $f", f.header >= 12f)
            assertTrue("$name $state: the badge $f", f.badge == null || f.badge >= 6f)
            assertTrue("$name $state: the status line $f", f.status >= 18f)
            assertTrue("$name $state: the tiles $f", f.tiles >= 0f)
            // Held across, the card stands beside the button.
            if (!across) assertTrue("$name $state: the card $f", f.card >= 0f)
            if (fits) assertTrue("$name $state: the card over the tab bar $f", f.bar >= 0f)
        }
    }

    @Test fun phone() = check("360x752", look("360x752", "w360dp-h752dp-xhdpi"), 140f)
    @Test fun phoneSmall() = check("360x640", look("360x640", "w360dp-h640dp-xhdpi"), 120f, fits = false)
    @Test fun phoneMid() = check("393x804", look("393x804", "w393dp-h804dp-xhdpi", level = PowerLevel.Stable), 170f)
    @Test fun phoneTall() = check("411x867", look("411x867", "w411dp-h867dp-night-xhdpi", level = PowerLevel.Maximum), 195f)
    @Test fun phoneNarrow() = check("320x640", look("320x640", "w320dp-h640dp-xhdpi"), 120f, fits = false)
    @Test fun largeFont() = check("393x804 ×1.3", look("393x804_f130", "w393dp-h804dp-night-xhdpi", font = 1.3f), 120f)
    // A small phone with the largest «Display size» and a large font.
    @Test fun scale360f150() = check("360x640 ×1.5", look("360x640_f150", "w360dp-h640dp-xhdpi", font = 1.5f), 120f, fits = false)
    @Test fun scale360f200() = check("360x752 ×2", look("360x752_f200", "w360dp-h752dp-xhdpi", font = 2f, level = PowerLevel.Maximum), 120f, fits = false)
    @Test fun scale320f130() = check("320x568 ×1.3", look("320x568_f130", "w320dp-h568dp-xhdpi", font = 1.3f, level = PowerLevel.Maximum), 120f, fits = false)
    @Test fun scale320f200() = check("320x568 ×2", look("320x568_f200", "w320dp-h568dp-xhdpi", font = 2f), 120f, fits = false)
    @Test fun scale411f130() = check("411x867 ×1.3", look("411x867_f130", "w411dp-h867dp-xhdpi", font = 1.3f), 150f)
    @Test fun tablet() = check("800x1280", look("800x1280", "w800dp-h1280dp-xhdpi"), 230f)
    @Test fun tabletAcross() = check("1280x800", look("1280x800", "w1280dp-h800dp-land-xhdpi"), 200f, across = true)
    /** The right edge of the main screen, where the page of the profiles begins. */
    private fun rightEdge(name: String): List<Int> {
        val file = java.io.File("build/outputs/roborazzi/fit/$name.png")
        captureScreenRoboImage(file.path)
        val b = android.graphics.BitmapFactory.decodeFile(file.path)
        return (0 until b.height step 4).map { b.getPixel(b.width - 3, it) }
    }

    /** The light at the active profile stays on its own page and does not shine into the main screen. */
    @Test fun noLightFromTheNextPage() {
        com.wdtt.client.testing.FakeAndroidKeyStore.install()
        RuntimeEnvironment.setQualifiers("w360dp-h752dp-xhdpi")
        val store = com.wdtt.client.ProfilesStore(context)
        fun clear() = runBlocking { store.profiles.first().forEach { store.deleteProfile(it.id) } }
        clear()
        look("light_none", "w360dp-h752dp-xhdpi")
        fun edge(name: String): List<Int> {
            reset()
            // The same light in both runs: by themselves they are up to a dozen shades apart.
            LightWander.chance = kotlin.random.Random(7)
            com.wdtt.client.ui.components.layout.backdropChance = kotlin.random.Random(7)
            try {
                ActivityScenario.launch(MainActivity::class.java).use {
                    settle(24)
                    return rightEdge(name)
                }
            } finally {
                LightWander.chance = kotlin.random.Random.Default
                com.wdtt.client.ui.components.layout.backdropChance = kotlin.random.Random.Default
            }
        }
        val plain = edge("edge_no_profile")
        runBlocking {
            val home = store.createProfile("Дом", "203.0.113.10:56002", "AbCdEfGhIjKlMnOpQrStUvWxYz0123456789abcdefg", 18, 9000, "secret")
            store.applyProfile(context, home.id)
        }
        val lit = edge("edge_profile")
        clear()
        val most = plain.zip(lit).maxOf { (a, b) ->
            maxOf(
                kotlin.math.abs(android.graphics.Color.red(a) - android.graphics.Color.red(b)),
                kotlin.math.abs(android.graphics.Color.green(a) - android.graphics.Color.green(b)),
                kotlin.math.abs(android.graphics.Color.blue(a) - android.graphics.Color.blue(b)),
            )
        }
        assertTrue("the edge of the main screen is lit by the next page: $most", most <= 10)
    }

    /** The simple mode keeps its former sizes. */
    @Test fun simple() = check("simple", look("411x867_simple", "w411dp-h867dp-xhdpi", simple = true), 156f, simple = true)
}
