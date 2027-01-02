package com.wdtt.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import com.wdtt.client.testing.tab
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.performSemanticsAction
import kotlinx.coroutines.flow.first
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.wdtt.client.ui.home.GuidePlayer
import com.wdtt.client.ui.home.LEAST_H
import com.wdtt.client.ui.home.SCREEN_H
import com.wdtt.client.ui.home.top
import com.wdtt.client.ui.home.turned
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import com.wdtt.client.ui.home.RecordingFilm
import com.wdtt.client.ui.home.UserGuide
import com.wdtt.client.ui.home.UserGuideSheet
import com.wdtt.client.ui.theme.ArdttTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The films for newcomers: their windows, their still pictures and, with GUIDE_FILM=1, the whole films. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h804dp-xhdpi")
class UserGuidesFilm {
    @get:Rule val compose = createComposeRule()

    private fun sheet(guide: UserGuide, name: String, theme: String, at: Long, simple: Boolean = false) {
        compose.mainClock.autoAdvance = false
        compose.setContent { ArdttTheme(theme) { CompositionLocalProvider(LocalSimpleMode provides simple) { UserGuideSheet(guide) {} } } }
        compose.mainClock.advanceTimeBy(guide.film.shownAt(at))
        compose.onNode(isDialog()).captureRoboImage("build/outputs/roborazzi/guide_$name.png")
    }

    @Test fun start() = sheet(UserGuide.Start, "first", "light", 16_400)
    /** The code in the film is a real one: read from the picture, it leads to the page of the application. */
    @Test fun profiles() {
        sheet(UserGuide.Profiles, "profiles", "dark", 19_000)
        val image = javax.imageio.ImageIO.read(File("build/outputs/roborazzi/guide_profiles.png"))
        val source = com.google.zxing.RGBLuminanceSource(image.width, image.height, image.getRGB(0, 0, image.width, image.height, null, 0, image.width))
        val read = com.google.zxing.MultiFormatReader().decode(
            com.google.zxing.BinaryBitmap(com.google.zxing.common.HybridBinarizer(source)), mapOf(com.google.zxing.DecodeHintType.TRY_HARDER to true),
        )
        assertEquals("https://github.com/2kristalls36-hue/qWDTT-Client", read.text)
    }
    @Test fun bypassSimple() = sheet(UserGuide.Bypass, "bypass_simple", "dark", 9_000, simple = true)
    @Test @Config(qualifiers = "w320dp-h640dp-xhdpi", fontScale = 1.3f) fun small() = sheet(UserGuide.Bypass, "bypass_small", "light", 12_700)

    private fun still(guide: UserGuide, theme: String) {
        compose.setContent { ArdttTheme(theme) { Box(Modifier.fillMaxWidth().background(com.wdtt.client.ui.home.TrainingColors.Ground).testTag("still").padding(20.dp)) { GuidePlayer(guide.film, still = true) } } }
        compose.onNodeWithTag("still").captureRoboImage("build/outputs/roborazzi/guide_still_${guide.key}.png")
    }

    @Test fun startStill() = still(UserGuide.Start, "dark")
    @Test fun accessStill() = still(UserGuide.Access, "light")
    @Test fun accessConnection() = sheet(UserGuide.Access, "connection", "dark", 5_650)
    @Test fun accessList() = sheet(UserGuide.Access, "access", "dark", 7_450)
    @Test fun accessPath() = checkHint("light")
    @Test fun accessPathDark() = checkHint("dark")

    private fun checkHint(theme: String) {
        sheet(UserGuide.Access, "access_path_$theme", theme, 13_400)
        // Only the text bounds, so neither the tinted path nor buttons affect the measurement.
        val bounds = compose.onNode(hasText(com.wdtt.client.ui.home.AccessGuide.Location.step), useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val image = javax.imageio.ImageIO.read(File("build/outputs/roborazzi/guide_access_path_$theme.png"))
        val width = bounds.width.toInt()
        val height = bounds.height.toInt()
        assertTrue("Missing hint or wrong bounds: $bounds", width in 1 until image.width && height in 1 until image.height / 3)
        val colors = image.getRGB(bounds.left.toInt(), bounds.top.toInt(), width, height, null, 0, width)
        val light = colors.distinct().map {
            com.wdtt.client.ui.theme.ArdttSurface.relativeLuminance(androidx.compose.ui.graphics.Color(it))
        }
        val contrast = (light.max() + .05f) / (light.min() + .05f)
        println("Guide hint ($theme): $bounds, contrast $contrast")
        assertTrue("$theme, contrast $contrast", contrast >= 4.5f)
    }
    @Test fun actionsMenu() = sheet(UserGuide.Profiles, "profile_actions", "light", 16_950)
    @Test fun confirmTransfer() = sheet(UserGuide.Profiles, "profile_transfer", "dark", 26_800)
    @Test fun profilesStill() = still(UserGuide.Profiles, "light")
    @Test fun bypassStill() = still(UserGuide.Bypass, "dark")

    /** Steps, pictures, presses, notes and camera follow one another; notes never overlap. */
    @Test fun order() = (UserGuide.entries.map { it.film } + RecordingFilm).forEach { film ->
        assertEquals(4, film.steps.size); assertEquals(4, film.starts.size); assertEquals(4, film.stills.size)
        film.stills.forEachIndexed { i, at -> assertTrue("${film.title}: $at", at >= film.starts[i] && at < film.starts.getOrElse(i + 1) { film.seconds }) }
        film.taps.zipWithNext { a, b -> assertTrue("${film.title}: ${b.at}", a.until < b.at) }
        film.tips.zipWithNext { a, b -> assertTrue("${film.title}: ${b.text}", a.to <= b.from) }
        // The camera stands before it goes again, and stands while the finger is on something.
        film.moves.zipWithNext { a, b -> assertTrue("${film.title}: ${b.from}", a.from < a.to && a.to <= b.from) }
        film.taps.forEach { tap -> assertTrue("${film.title}: ${tap.at}", film.moves.none { it.from < tap.until && it.to > tap.at }) }
        assertTrue(film.moves.last().to < film.seconds && film.tips.last().to < film.seconds)
    }

    /** The lines on top promise stories: a tap at the right goes on a step, at the left back, a hold stops. */
    @Test fun turning() {
        val film = UserGuide.Profiles.film
        val begins = film.starts.map { film.pace.real(it) }
        assertEquals(begins[1], film.turned(begins[0] + 1f, true), 0.01f)
        assertEquals(0f, film.turned(begins[3] + 1f, true), 0.01f)
        assertEquals(begins[2], film.turned(begins[2] + 3f, false), 0.01f)
        assertEquals(begins[1], film.turned(begins[2] + 0.5f, false), 0.01f)
        assertEquals(0f, film.turned(0.5f, false), 0.01f)

        compose.mainClock.autoAdvance = false
        compose.setContent { ArdttTheme("light") { UserGuideSheet(UserGuide.Profiles) {} } }
        compose.mainClock.advanceTimeBy(1_500)
        val picture = compose.onNode(androidx.compose.ui.test.hasContentDescription(film.title, substring = true) and SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions))
        fun look(name: String): java.awt.image.BufferedImage {
            picture.captureRoboImage("build/outputs/roborazzi/guide_turn_$name.png")
            return javax.imageio.ImageIO.read(File("build/outputs/roborazzi/guide_turn_$name.png"))
        }
        fun same(a: java.awt.image.BufferedImage, b: java.awt.image.BufferedImage): Boolean {
            var far = 0
            for (y in 0 until a.height step 4) for (x in 0 until a.width step 4) if (a.getRGB(x, y) != b.getRGB(x, y)) far++
            return far < 30
        }
        fun tapAt(share: Float) { picture.performTouchInput { click(androidx.compose.ui.geometry.Offset(width * share, height / 2f)) }; compose.mainClock.advanceTimeBy(700) }
        val first = look("first")
        tapAt(0.8f); val second = look("second")
        assertTrue(!same(first, second))
        tapAt(0.8f); assertTrue(!same(second, look("third")))
        // Back at once: to the step before, at the same moment of it.
        tapAt(0.1f); assertTrue(same(second, look("back")))
        // Held: the picture stands however long.
        picture.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(200); val stands = look("held")
        compose.mainClock.advanceTimeBy(3_000); assertTrue(same(stands, look("held_on")))
        picture.performTouchInput { up() }
        compose.mainClock.advanceTimeBy(2_000); assertTrue(!same(stands, look("goes_on")))
    }

    /** Every note and every step stays long enough to be read, and nothing drags on. */
    @Test fun pace() = (UserGuide.entries.map { it.film } + RecordingFilm).forEach { film ->
        val pace = film.pace
        println("${film.title}: ${film.seconds} → ${pace.seconds} s")
        film.tips.forEach { assertTrue("${film.title}: ${it.text}", pace.real(it.to) - pace.real(it.from) >= com.wdtt.client.ui.home.readingTime(it.text) - 0.25f) }
        film.starts.forEachIndexed { i, from ->
            val lasts = pace.real(film.starts.getOrElse(i + 1) { film.seconds }) - pace.real(from)
            assertTrue("${film.title}: ${film.steps[i]} $lasts", lasts >= 1f + 0.06f * film.steps[i].length)
        }
        assertTrue(pace.seconds in film.seconds * 1.4f..film.seconds * 2f)
        for (t in listOf(0f, 3.3f, film.seconds / 2, film.seconds - 0.1f)) assertEquals(t, pace.at(pace.real(t)), 0.01f)
    }

    /** What is pressed and what is said is wholly in the window, on the lowest one too. */
    @Test fun inView() = (UserGuide.entries.map { it.film } + RecordingFilm).forEach { film ->
        for (height in listOf(LEAST_H, 365f, 390f, SCREEN_H)) {
            film.taps.forEach { tap ->
                val top = film.top(tap.at, height)
                assertTrue("${film.title}: ${tap.at} of $height", tap.y - 13f >= top && tap.y + 13f <= top + height)
                if (tap.until > tap.at) assertTrue(film.title, tap.toY - 13f >= top && tap.toY + 13f <= top + height)
            }
            film.tips.filterNot { it.pinned }.forEach { tip ->
                for (at in listOf(tip.from + 0.3f, tip.to - 0.2f)) {
                    val top = film.top(at, height)
                    val from = if (tip.under) tip.y else tip.y - 35f
                    assertTrue("${film.title}: ${tip.text} of $height", from >= top && from + 35f <= top + height)
                }
            }
        }
    }

    /** Each opens by itself once: without a profile on the main screen, the others on the first tap of their tab. */
    @Test fun byThemselves() {
        com.wdtt.client.testing.FakeAndroidKeyStore.install()
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val lite = com.wdtt.client.lite.LiteSettings(context)
        kotlinx.coroutines.runBlocking {
            lite.forgetGuides()
            lite.saveSimpleMode(false); lite.saveWhatsNewSeen(com.wdtt.client.BuildConfig.VERSION_NAME)
            val profiles = com.wdtt.client.ProfilesStore(context)
            profiles.profiles.first().forEach { profiles.deleteProfile(it.id) }
        }
        com.wdtt.client.lite.StartupSettings.films = true
        try {
            compose.mainClock.autoAdvance = false
            compose.setContent { ArdttTheme("dark") { AppRoot(com.wdtt.client.SettingsStore(context)) } }
            settle(); settle(); shot("home")
            assertEquals(1, opened(UserGuide.Start.film))
            close()
            val tabs = listOf("Профили" to UserGuide.Profiles.film, "Обход" to UserGuide.Bypass.film) +
                if (com.wdtt.client.report.ReportSender.available) listOf("Настройки" to RecordingFilm) else emptyList()
            for ((tab, film) in tabs) {
                tap(tab); shot(tab)
                assertEquals(tab, 1, opened(film))
                close()
            }
            for ((tab, film) in tabs) { tap(tab); assertEquals(tab, 0, opened(film)) }
            tap("Обход")
            compose.onNode(hasContentDescription("Как настроить обход")).performSemanticsAction(SemanticsActions.OnClick)
            settle()
            assertEquals(1, opened(UserGuide.Bypass.film))
        } finally {
            com.wdtt.client.lite.StartupSettings.films = false
        }
    }

    /** The droplet led by the finger to a tab opens its film as a tap does. */
    @Test fun byTheDroplet() {
        com.wdtt.client.testing.FakeAndroidKeyStore.install()
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val lite = com.wdtt.client.lite.LiteSettings(context)
        kotlinx.coroutines.runBlocking {
            lite.forgetGuides()
            lite.saveSimpleMode(false); lite.saveWhatsNewSeen(com.wdtt.client.BuildConfig.VERSION_NAME); lite.takeGuide(UserGuide.Start.key)
        }
        com.wdtt.client.lite.StartupSettings.films = true
        try {
            compose.mainClock.autoAdvance = false
            compose.setContent { ArdttTheme("dark") { AppRoot(com.wdtt.client.SettingsStore(context)) } }
            settle(); settle()
            val bar = compose.onNode(androidx.compose.ui.test.hasTestTag("tabBar"), useUnmergedTree = true)
            fun at(tab: Int, w: Int) = w * (tab + 0.5f) / 4
            fun lead2(from: Int, to: Int) {
                for (i in 1..10) { bar.performTouchInput { moveTo(androidx.compose.ui.geometry.Offset(at(from, width) + (at(to, width) - at(from, width)) * i / 10, centerY)) }; compose.mainClock.advanceTimeBy(32) }
            }
            fun lead(from: Int, to: Int) {
                bar.performTouchInput { down(androidx.compose.ui.geometry.Offset(at(from, width), centerY)) }
                compose.mainClock.advanceTimeBy(400)
                lead2(from, to)
            }
            // Only passed on the way: nothing opens.
            lead(0, 2); lead2(2, 0); bar.performTouchInput { up() }; settle()
            assertEquals(0, opened(UserGuide.Profiles.film)); assertEquals(0, opened(UserGuide.Bypass.film))
            // Held over the tab, the finger not lifted yet: its screen is there, and the film comes.
            lead(0, 1); settle(); shot("held")
            assertEquals(1, opened(UserGuide.Profiles.film))
            bar.performTouchInput { up() }; settle(); shot("led")
            assertEquals(1, opened(UserGuide.Profiles.film))
            close()
            assertEquals(0, opened(UserGuide.Profiles.film))
            // Lifted at once.
            lead(1, 2); bar.performTouchInput { up() }; settle()
            assertEquals(1, opened(UserGuide.Bypass.film))
        } finally {
            com.wdtt.client.lite.StartupSettings.films = false
        }
    }

    private fun opened(film: com.wdtt.client.ui.home.GuideFilm) =
        compose.onAllNodes(hasText(film.title) and SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.Heading)).fetchSemanticsNodes().size
    private fun tap(tab: String) { compose.tab(tab).performSemanticsAction(SemanticsActions.OnClick); settle() }
    private fun close() { compose.onNode(hasContentDescription("Закрыть") and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick); settle() }

    private fun settle() = repeat(12) { compose.mainClock.advanceTimeBy(150); org.robolectric.shadows.ShadowLooper.idleMainLooper(); Thread.sleep(25) }
    private fun shot(name: String) = com.github.takahirom.roborazzi.captureScreenRoboImage("build/outputs/roborazzi/auto_$name.png")

    @Test fun startFilm() = film(UserGuide.Start)
    @Test fun profilesFilm() = film(UserGuide.Profiles)
    @Test fun bypassFilm() = film(UserGuide.Bypass)
    @Test fun accessFilm() = film(UserGuide.Access)

    private fun film(guide: UserGuide) {
        org.junit.Assume.assumeTrue(System.getenv("GUIDE_FILM") != null)
        val dir = File("build/outputs/guide_${guide.key}").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        compose.mainClock.autoAdvance = false
        compose.setContent { ArdttTheme("dark") { UserGuideSheet(guide) {} } }
        compose.mainClock.advanceTimeBy(48)
        for (i in 0 until ((guide.film.pace.seconds + 0.5f) * GUIDE_FPS).toInt()) {
            compose.mainClock.advanceTimeBy(1000L / GUIDE_FPS, ignoreFrameDuration = true)
            compose.onNode(isDialog()).captureRoboImage(File(dir, "%04d.png".format(i)).path)
        }
    }
}

internal const val GUIDE_FPS = 20

/** Milliseconds from the opening of the window to about the moment [at] of the film. */
internal fun com.wdtt.client.ui.home.GuideFilm.shownAt(at: Long) = 450 + (pace.real((at - 450).coerceAtLeast(0) / 1000f) * 1000).toLong()
