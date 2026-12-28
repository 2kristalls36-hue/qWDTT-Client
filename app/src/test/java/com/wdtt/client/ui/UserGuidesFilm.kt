package com.wdtt.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.performSemanticsAction
import kotlinx.coroutines.flow.first
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.wdtt.client.ui.home.GuidePlayer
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
        compose.mainClock.advanceTimeBy(at)
        compose.onNode(isDialog()).captureRoboImage("build/outputs/roborazzi/guide_$name.png")
    }

    @Test fun start() = sheet(UserGuide.Start, "first", "light", 14_300)
    /** The code in the film is a real one: read from the picture, it leads to the page of the application. */
    @Test fun profiles() {
        sheet(UserGuide.Profiles, "profiles", "dark", 18_500)
        val image = javax.imageio.ImageIO.read(File("build/outputs/roborazzi/guide_profiles.png"))
        val source = com.google.zxing.RGBLuminanceSource(image.width, image.height, image.getRGB(0, 0, image.width, image.height, null, 0, image.width))
        val read = com.google.zxing.MultiFormatReader().decode(
            com.google.zxing.BinaryBitmap(com.google.zxing.common.HybridBinarizer(source)), mapOf(com.google.zxing.DecodeHintType.TRY_HARDER to true),
        )
        assertEquals("https://github.com/2kristalls36-hue/qWDTT-Client", read.text)
    }
    @Test fun bypassSimple() = sheet(UserGuide.Bypass, "bypass_simple", "dark", 8_700, simple = true)
    @Test @Config(qualifiers = "w320dp-h640dp-xhdpi", fontScale = 1.3f) fun small() = sheet(UserGuide.Bypass, "bypass_small", "light", 14_500)

    private fun still(guide: UserGuide, theme: String) {
        compose.setContent { ArdttTheme(theme) { Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).testTag("still").padding(20.dp)) { GuidePlayer(guide.film, still = true) } } }
        compose.onNodeWithTag("still").captureRoboImage("build/outputs/roborazzi/guide_still_${guide.key}.png")
    }

    @Test fun startStill() = still(UserGuide.Start, "dark")
    @Test fun profilesStill() = still(UserGuide.Profiles, "light")
    @Test fun bypassStill() = still(UserGuide.Bypass, "dark")

    /** Steps, pictures, presses, notes and camera follow one another; notes never overlap. */
    @Test fun order() = (UserGuide.entries.map { it.film } + RecordingFilm).forEach { film ->
        assertEquals(4, film.steps.size); assertEquals(4, film.starts.size); assertEquals(4, film.stills.size)
        film.stills.forEachIndexed { i, at -> assertTrue("${film.title}: $at", at >= film.starts[i] && at < film.starts.getOrElse(i + 1) { film.seconds }) }
        film.taps.zipWithNext { a, b -> assertTrue("${film.title}: ${b.at}", a.until < b.at) }
        film.tips.zipWithNext { a, b -> assertTrue("${film.title}: ${b.text}", a.to <= b.from) }
        film.shots.zipWithNext { a, b -> assertTrue("${film.title}: ${b.first}", a.first < b.first) }
        assertTrue(film.shots.last().first < film.seconds && film.tips.last().to < film.seconds)
    }

    /** Offered once on each of the three screens; the film opens from there and from «?». */
    @Test fun offers() {
        com.wdtt.client.testing.FakeAndroidKeyStore.install()
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val lite = com.wdtt.client.lite.LiteSettings(context)
        kotlinx.coroutines.runBlocking { lite.saveSimpleMode(false); lite.offerUserGuides(UserGuide.entries.map { it.key }.toSet(), again = true) }
        compose.mainClock.autoAdvance = false
        compose.setContent { ArdttTheme("dark") { AppRoot(com.wdtt.client.SettingsStore(context)) } }
        settle(); shot("home")
        assertEquals(1, compose.onAllNodes(hasText(UserGuide.Start.offer)).fetchSemanticsNodes().size)
        val profiles = com.wdtt.client.ProfilesStore(context)
        val added = com.wdtt.client.lite.ProfileImport.parse("qwdtt://config?name=Home&peer=203.0.113.5%3A56000&hashes=&workers=16&port=9000&pass=x")!!.profiles
        val ids = kotlinx.coroutines.runBlocking { profiles.importProfiles(added) }
        settle()
        for ((tab, guide) in listOf("Профили" to UserGuide.Profiles, "Обход" to UserGuide.Bypass)) {
            compose.onAllNodes(hasText(tab) and isSelectable())[0].performSemanticsAction(SemanticsActions.OnClick)
            settle()
            assertEquals(1, compose.onAllNodes(hasText(guide.offer)).fetchSemanticsNodes().size)
            shot(guide.key)
            compose.onNode(hasContentDescription("Закрыть")).performSemanticsAction(SemanticsActions.OnClick)
            settle()
            assertEquals(0, compose.onAllNodes(hasText(guide.offer)).fetchSemanticsNodes().size)
            shot("${guide.key}_closed")
        }
        compose.onNode(hasContentDescription("Как настроить обход")).performSemanticsAction(SemanticsActions.OnClick)
        settle()
        assertEquals(1, compose.onAllNodes(hasText(UserGuide.Bypass.film.title)).fetchSemanticsNodes().size)
        assertEquals(setOf("start"), kotlinx.coroutines.runBlocking { lite.userGuidesOffered.first() })
        // Who came with a profile is offered nothing, and what was closed does not come back.
        kotlinx.coroutines.runBlocking { lite.offerUserGuides(setOf("bypass")) }
        assertEquals(setOf("start"), kotlinx.coroutines.runBlocking { lite.userGuidesOffered.first() })
        kotlinx.coroutines.runBlocking { lite.offerUserGuides(emptySet(), again = true); ids.values.forEach { profiles.deleteProfile(it) } }
    }

    private fun settle() = repeat(12) { compose.mainClock.advanceTimeBy(150); org.robolectric.shadows.ShadowLooper.idleMainLooper(); Thread.sleep(25) }
    private fun shot(name: String) = com.github.takahirom.roborazzi.captureScreenRoboImage("build/outputs/roborazzi/offer_$name.png")

    @Test fun startFilm() = film(UserGuide.Start)
    @Test fun profilesFilm() = film(UserGuide.Profiles)
    @Test fun bypassFilm() = film(UserGuide.Bypass)

    private fun film(guide: UserGuide) {
        org.junit.Assume.assumeTrue(System.getenv("GUIDE_FILM") != null)
        val dir = File("build/outputs/guide_${guide.key}").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        compose.mainClock.autoAdvance = false
        compose.setContent { ArdttTheme("dark") { UserGuideSheet(guide) {} } }
        compose.mainClock.advanceTimeBy(48)
        for (i in 0 until (guide.film.seconds * 12.5f).toInt()) {
            compose.mainClock.advanceTimeBy(80, ignoreFrameDuration = true)
            compose.onNode(isDialog()).captureRoboImage(File(dir, "%04d.png".format(i)).path)
        }
    }
}
