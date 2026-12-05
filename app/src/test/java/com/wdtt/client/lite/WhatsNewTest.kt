package com.wdtt.client.lite

import androidx.test.core.app.ApplicationProvider
import com.wdtt.client.BuildConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WhatsNewTest {
    @Test fun shownOnceAfterAnUpdateOnly() {
        // Fresh install: nothing new to someone who has just come.
        assertFalse(WhatsNew.due(seen = null, current = "1.3.0", updated = false))
        // From 1.2 and older, where nothing was recorded.
        assertTrue(WhatsNew.due(seen = null, current = "1.3.0", updated = true))
        assertTrue(WhatsNew.due(seen = "1.2.1", current = "1.3.0", updated = true))
        assertTrue(WhatsNew.due(seen = "1.3.0", current = "1.3.1", updated = true))
        // Already shown for this version, or the app went back to an older one.
        assertFalse(WhatsNew.due(seen = "1.3.0", current = "1.3.0", updated = true))
        assertFalse(WhatsNew.due(seen = "1.3.1", current = "1.3.0", updated = true))
    }

    /** The build puts docs/releases/v<versionName>.md into the app. */
    @Test fun theDescriptionOfThisVersionIsInTheApp() {
        val notes = WhatsNew.notes(ApplicationProvider.getApplicationContext())
        assertNotNull("docs/releases/v${BuildConfig.VERSION_NAME}.md in the app", notes)
        val dir = generateSequence(File("").absoluteFile) { it.parentFile }
            .map { File(it, "docs/releases") }.first { it.isDirectory }
        assertEquals(File(dir, "v${BuildConfig.VERSION_NAME}.md").readText(), notes)
        assertTrue(ReleaseNotes.sections(notes!!).isNotEmpty())
    }
}
