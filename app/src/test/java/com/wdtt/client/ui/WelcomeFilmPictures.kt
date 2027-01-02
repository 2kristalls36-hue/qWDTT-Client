package com.wdtt.client.ui

import androidx.compose.ui.test.junit4.createComposeRule
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.wdtt.client.ui.theme.ArdttTheme
import com.wdtt.client.ui.welcome.Scene
import com.wdtt.client.ui.welcome.Story
import com.wdtt.client.ui.welcome.WelcomeFilm
import com.wdtt.client.ui.welcome.WelcomeShow
import java.io.File
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertFalse
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** Pictures of the welcome film at given times: WELCOME_AT="1,2.5,6" [WELCOME_THEME=light]. Not a check. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xhdpi")
class WelcomeFilmPictures {
    @get:Rule val compose = createComposeRule()

    @Test fun phone() = shoot("phone")
    @Test @Config(qualifiers = "w800dp-h1280dp-mdpi") fun tablet() = shoot("tablet")
    @Test @Config(qualifiers = "w1280dp-h800dp-land-mdpi") fun wide() = shoot("wide")
    @Test @Config(qualifiers = "w853dp-h480dp-land-hdpi") fun headunit() = shoot("headunit")
    @Test @Config(qualifiers = "w360dp-h640dp-xhdpi") fun small() = shoot("small")

    private fun shoot(name: String) {
        val times = System.getenv("WELCOME_AT")?.split(",")?.map { it.toFloat() }
        assumeTrue(times != null)
        val theme = System.getenv("WELCOME_THEME") ?: "dark"
        val dir = File("build/outputs/welcome_${name}_$theme").apply { deleteRecursively(); mkdirs() }
        val scene = Scene()
        compose.mainClock.autoAdvance = false
        compose.setContent { ArdttTheme(theme) { WelcomeFilm(scene, running = false) {} } }
        compose.mainClock.advanceTimeBy(100)
        for (t in times!!) {
            // The elements move by their own clock: a little of it before every picture.
            for (i in 12 downTo 0) {
                scene.time = (t - i * 0.05f).coerceAtLeast(0f)
                androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
                ShadowLooper.idleMainLooper()
                compose.mainClock.advanceTimeBy(50)
            }
            captureScreenRoboImage(File(dir, "%05.2f.png".format(java.util.Locale.ROOT, t)).path)
        }
    }

    /** With WELCOME_FILM=1: the whole film over the real application, as on a device, 25 frames a second. */
    @Test @Config(qualifiers = "w393dp-h804dp-hdpi") fun film() {
        assumeTrue(System.getenv("WELCOME_FILM") != null)
        val dir = File("build/outputs/welcome_film").apply { deleteRecursively(); mkdirs() }
        com.wdtt.client.testing.FakeAndroidKeyStore.install()
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        kotlinx.coroutines.runBlocking {
            val lite = com.wdtt.client.lite.LiteSettings(context)
            lite.saveSimpleMode(false); lite.saveWhatsNewSeen(com.wdtt.client.BuildConfig.VERSION_NAME)
            val profiles = com.wdtt.client.ProfilesStore(context)
            val profile = profiles.profiles.first().firstOrNull() ?: profiles.createProfile("Работа", "203.0.113.5:443", "", 8, 9000, "secret")
            profiles.applyProfile(context, profile.id)
        }
        compose.mainClock.autoAdvance = false
        compose.setContent { ArdttTheme("dark") { AppRoot(com.wdtt.client.SettingsStore(context)) } }
        fun step() {
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
            ShadowLooper.idleMainLooper()
            compose.mainClock.advanceTimeBy(40, ignoreFrameDuration = true)
        }
        repeat(40) { step(); Thread.sleep(20) }
        WelcomeShow.start()
        while (WelcomeShow.time == 0f) step()
        var i = 0; var after = 25
        while (after > 0 && i < 1000) {
            step()
            if (!WelcomeShow.open) after--
            captureScreenRoboImage(File(dir, "%04d.png".format(i++)).path)
        }
        assertFalse(WelcomeShow.open)
    }
}
