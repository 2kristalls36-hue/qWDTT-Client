package com.wdtt.client.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.wdtt.client.lite.SubscriptionInfo
import com.wdtt.client.lite.SubscriptionText
import com.wdtt.client.lite.SubscriptionTone
import com.wdtt.client.ui.theme.ArdttTheme
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h900dp-xxhdpi")
class TermColorsTest {
    @get:Rule val compose = createComposeRule()

    private fun of(days: Long) = TermColors.of(SubscriptionTone.Normal, days)!!

    @Test fun endsAndUnknown() {
        assertNull(TermColors.of(SubscriptionTone.Unknown, null))
        assertEquals(PingColors.Good.toArgb(), of(30).toArgb())
        assertEquals(PingColors.Good.toArgb(), of(365).toArgb())
        // No end date: a colour of its own.
        assertEquals(TermColors.Endless.toArgb(), TermColors.of(SubscriptionTone.Normal, null)!!.toArgb())
        for (tone in listOf(SubscriptionTone.Critical, SubscriptionTone.Expired)) {
            assertEquals(PingColors.Bad.toArgb(), TermColors.of(tone, null)!!.toArgb())
        }
    }

    @Test fun spanColorsOnlyTheNumberOrTheWholeEndlessWord() {
        val dark = androidx.compose.ui.graphics.Color.Black
        for (n in listOf(1L, 2L, 20L, 365L)) {
            val text = SubscriptionText.days(n)
            val styled = TermColors.label(text, of(n), dark)
            assertEquals(text, styled.text)
            val span = styled.spanStyles.single()
            assertEquals(0, span.start)
            assertEquals(n.toString().length, span.end)
            assertEquals(of(n), span.item.color)
        }
        val endless = TermColors.label("бессрочно", TermColors.Endless, dark)
        assertEquals(TermColors.Endless, endless.spanStyles.single().item.color)
        assertEquals(0, endless.spanStyles.single().start)
        assertEquals(endless.length, endless.spanStyles.single().end)
        assertTrue(TermColors.label("нет данных", null, dark).spanStyles.isEmpty())
    }

    @Test fun everyDayMovesTheColourALittle() {
        for (d in 1L..29L) {
            val a = of(d); val b = of(d + 1)
            val step = maxOf(abs(a.red - b.red), abs(a.green - b.green), abs(a.blue - b.blue))
            assertTrue("day $d: $step", step in 0.001f..0.15f)
        }
    }

    private fun shot(theme: String) {
        val now = System.currentTimeMillis()
        compose.setContent {
            ArdttTheme(themeMode = theme) {
                Column(Modifier.background(MaterialTheme.colorScheme.background).padding(12.dp)) {
                    val endless = SubscriptionText.view(SubscriptionInfo(0, 0, 0, now), 3, now)
                    ProfileChip("Дом", endless.short, endless.tone, endless.daysLeft) {}
                    for (row in listOf(45L, 30L, 21L, 14L, 10L, 7L, 5L, 3L, 1L, -2L).chunked(2)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            for (d in row) {
                                val v = SubscriptionText.view(SubscriptionInfo(now / 1000 + d * 86_400, 0, 0, now), 3, now)
                                ProfileChip("Дом", v.short, v.tone, v.daysLeft) {}
                            }
                        }
                    }
                }
            }
        }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/term_$theme.png")
    }

    @Test fun light() = shot("light")
    @Test fun dark() = shot("dark")
}
