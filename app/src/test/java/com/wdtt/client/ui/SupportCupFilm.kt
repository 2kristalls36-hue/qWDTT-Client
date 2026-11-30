package com.wdtt.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.wdtt.client.ui.home.STEAM_MS
import com.wdtt.client.ui.home.SupportCard
import com.wdtt.client.ui.theme.ArdttTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The support card with its steaming cup, by day and by night (build/outputs/supportcup, 10 frames a second). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w720dp-h400dp-xhdpi")
class SupportCupFilm {
    @get:Rule val compose = createComposeRule()

    @Test fun film() {
        val dir = File("build/outputs/supportcup").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        compose.mainClock.autoAdvance = false
        compose.setContent {
            androidx.compose.foundation.layout.Row {
                for (theme in listOf("light", "dark")) {
                    ArdttTheme(theme) {
                        Box(Modifier.width(360.dp).background(MaterialTheme.colorScheme.background).padding(16.dp)) {
                            SupportCard(Modifier.fillMaxWidth())
                        }
                    }
                }
            }
        }
        val frames = STEAM_MS / 100
        for (i in 0 until frames) {
            compose.mainClock.advanceTimeBy(100)
            compose.onRoot().captureRoboImage(File(dir, "f_%04d.png".format(i)).path)
        }
    }
}
