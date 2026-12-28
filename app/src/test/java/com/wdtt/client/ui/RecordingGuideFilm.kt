package com.wdtt.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.wdtt.client.ui.home.RecordingFilm
import com.wdtt.client.ui.home.GuidePlayer
import com.wdtt.client.ui.home.RecordingGuideSheet
import com.wdtt.client.ui.theme.ArdttTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** «Как работает запись»: the window before a recording and, with GUIDE_FILM=1, the whole film. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h804dp-xhdpi")
class RecordingGuideFilm {
    @get:Rule val compose = createComposeRule()

    private fun sheet(name: String, theme: String, at: Long, simple: Boolean = false) {
        compose.mainClock.autoAdvance = false
        compose.setContent { ArdttTheme(theme) { CompositionLocalProvider(LocalSimpleMode provides simple) { RecordingGuideSheet({}, {}) } } }
        compose.mainClock.advanceTimeBy(at)
        compose.onNode(isDialog()).captureRoboImage("build/outputs/roborazzi/guide_$name.png")
    }

    @Test fun start() = sheet("start", "dark", 2_100)
    @Test fun problem() = sheet("problem", "light", 7_000)
    @Test fun simple() = sheet("simple", "dark", 12_300, simple = true)
    @Test @Config(qualifiers = "w320dp-h640dp-xhdpi", fontScale = 1.3f) fun small() = sheet("small", "light", 13_800)

    @Test fun toLookAt() {
        compose.mainClock.autoAdvance = false
        compose.setContent { ArdttTheme("dark") { RecordingGuideSheet(null, {}) } }
        compose.mainClock.advanceTimeBy(8_600)
        compose.onNode(isDialog()).captureRoboImage("build/outputs/roborazzi/guide_look.png")
    }

    @Test fun whatsNew() {
        compose.mainClock.autoAdvance = false
        val notes = com.wdtt.client.lite.ReleaseNotes.sections(com.wdtt.client.lite.WhatsNew.notes(androidx.test.core.app.ApplicationProvider.getApplicationContext())!!)
        compose.setContent { ArdttTheme("light") { com.wdtt.client.ui.home.WhatsNewSheet("1.6.1", notes, guide = true) {} } }
        compose.mainClock.advanceTimeBy(3_400)
        compose.onNode(isDialog()).captureRoboImage("build/outputs/roborazzi/guide_whatsnew.png")
    }

    /** After one update only. */
    @Test fun newsOnce() = kotlinx.coroutines.runBlocking {
        val lite = com.wdtt.client.lite.LiteSettings(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        lite.takeRecordingGuideNews()
        org.junit.Assert.assertFalse(lite.takeRecordingGuideNews())
    }

    @Test fun still() {
        compose.setContent { ArdttTheme("dark") { Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).testTag("still").padding(20.dp)) { GuidePlayer(RecordingFilm, still = true) } } }
        compose.onNodeWithTag("still").captureRoboImage("build/outputs/roborazzi/guide_still.png")
    }

    @Test fun film() {
        org.junit.Assume.assumeTrue(System.getenv("GUIDE_FILM") != null)
        val dir = File("build/outputs/guide").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        compose.mainClock.autoAdvance = false
        compose.setContent { ArdttTheme("dark") { RecordingGuideSheet({}, {}) } }
        compose.mainClock.advanceTimeBy(48)
        for (i in 0 until (RecordingFilm.seconds * 25).toInt()) {
            compose.mainClock.advanceTimeBy(40, ignoreFrameDuration = true)
            compose.onNode(isDialog()).captureRoboImage(File(dir, "%04d.png".format(i)).path)
        }
    }
}
