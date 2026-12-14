package com.wdtt.client.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.wdtt.client.ui.theme.ArdttTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

class TowerAnimationTest {
    @Test fun sweepAndFade() {
        assertEquals(0f, waveSweep(0f, false), 0f)
        assertEquals(0f, waveSweep(0.2f, true), 0f)
        val partial = waveSweep(0.15f, false)
        assertTrue(partial > 0f && partial < 78f)
        assertEquals(partial, waveSweep(0.35f, true), 0.001f)
        assertEquals(78f, waveSweep(0.45f, false), 0f)
        assertEquals(78f, waveSweep(0.65f, true), 0f)
        assertEquals(1f, waveOpacity(0.65f), 0f)
        assertTrue(waveOpacity(0.9f) < waveOpacity(0.75f))
        assertEquals(0f, waveOpacity(1f), 0f)
    }

    @Test fun colorSpreadsFromTip() {
        val old = Color.Black
        val new = Color.White
        fun at(t: Float) = towerColors(old, new, t)
        assertEquals(TowerColors(old, old, old), at(0f))
        assertTrue(at(0.2f).tip != old)
        assertEquals(old, at(0.2f).mast)
        assertEquals(new, at(0.4f).tip)
        assertTrue(at(0.4f).mast != old)
        assertEquals(old, at(0.5f).outer)
        assertEquals(new, at(0.75f).mast)
        assertTrue(at(0.75f).outer != new)
        assertEquals(TowerColors(new, new, new), at(1f))
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h400dp-xxhdpi")
class TowerAnimationShot {
    @get:Rule val compose = createComposeRule()

    @Test fun storyboard() {
        compose.setContent {
            Column {
                for (theme in listOf("dark", "light")) {
                    ArdttTheme(themeMode = theme) {
                        val scheme = MaterialTheme.colorScheme
                        val gray = scheme.outline
                        Column(Modifier.background(scheme.background)) {
                            Row {
                                for (phase in listOf(0f, 0.15f, 0.3f, 0.45f, 0.6f, 0.75f, 0.9f)) {
                                    TowerBadge(TowerColors(gray, gray, gray), rememberUpdatedState<Float?>(phase))
                                }
                            }
                            Row {
                                for (step in 0..5) {
                                    TowerBadge(towerColors(gray, ToneColors.Warn, step / 5f), rememberUpdatedState<Float?>(null))
                                }
                            }
                        }
                    }
                }
            }
        }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/tower_animation.png")
    }

    @Test fun interruptedChangeStartsFromShownColours() {
        val gray = androidx.compose.ui.graphics.Color.Gray
        val orange = androidx.compose.ui.graphics.Color(0xFFFF9800)
        val green = androidx.compose.ui.graphics.Color(0xFF4CAF50)
        val midway = towerColors(gray, orange, 0.5f)
        val restarted = towerColors(midway, green, 0f)
        org.junit.Assert.assertEquals(midway, restarted)
        org.junit.Assert.assertEquals(TowerColors(green, green, green), towerColors(midway, green, 1f))
    }
}
