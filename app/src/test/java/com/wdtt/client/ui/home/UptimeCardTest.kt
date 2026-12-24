package com.wdtt.client.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.wdtt.client.Snapshot
import com.wdtt.client.lite.Uptime
import com.wdtt.client.lite.UptimeMark
import com.wdtt.client.ui.LocalSimpleMode
import com.wdtt.client.ui.theme.ArdttTheme
import java.time.LocalDate
import java.time.ZoneId
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The time card: the ribbon of the chosen day and the columns of 30 days. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
class UptimeCardTest {
    @get:Rule val compose = createComposeRule()

    private val zone: ZoneId = ZoneId.systemDefault()
    private val today = LocalDate.of(2026, 12, 24)
    private fun at(day: Int, h: Int, m: Int = 0) = today.minusDays(day.toLong()).atTime(h, m).atZone(zone).toInstant().toEpochMilli()
    private val now = at(0, 21, 10)

    private val month: List<UptimeMark> = buildList {
        val r = java.util.Random(7)
        for (d in 29 downTo 1) {
            if (d in setOf(16, 17, 24)) continue
            val from = 7 + r.nextInt(3)
            add(UptimeMark(at(d, from), Uptime.Works))
            if (r.nextInt(3) == 0) {
                add(UptimeMark(at(d, from + 1), Uptime.Lists)); add(UptimeMark(at(d, from + 2 + r.nextInt(2)), Uptime.Works))
            }
            if (r.nextInt(2) == 0) { add(UptimeMark(at(d, 14), Uptime.Down)); add(UptimeMark(at(d, 14, 8 + r.nextInt(40)), Uptime.Works)) }
            if (d % 6 == 0) { add(UptimeMark(at(d, 16), Uptime.Paused)); add(UptimeMark(at(d, 17, 30), Uptime.Works)) }
            add(UptimeMark(at(d, 18 + r.nextInt(5), 20), Uptime.Off))
        }
        add(UptimeMark(at(0, 7), Uptime.Works))
        add(UptimeMark(at(0, 8, 20), Uptime.Lists))
        add(UptimeMark(at(0, 9, 40), Uptime.Works))
        add(UptimeMark(at(0, 13), Uptime.Off))
        add(UptimeMark(at(0, 14), Uptime.Works))
        add(UptimeMark(at(0, 16, 36), Uptime.Down))
        add(UptimeMark(at(0, 17, 3), Uptime.Lists))
        add(UptimeMark(at(0, 19), Uptime.Works))
    }

    @After fun clean() { SheetAnchor.bottomPx = null; SheetAnchor.windowPx = null; SheetAnchor.powerTopPx = null }

    private fun open(theme: String = "dark", simple: Boolean = false, marks: List<UptimeMark> = month) {
        SheetAnchor.bottomPx = 784f * RuntimeEnvironment.getApplication().resources.displayMetrics.heightPixels / 1600
        SheetAnchor.windowPx = RuntimeEnvironment.getApplication().resources.displayMetrics.heightPixels
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ArdttTheme(theme) {
                CompositionLocalProvider(LocalSimpleMode provides simple) {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                        StatSheet(StatKind.Time, true, Snapshot(), at(0, 14), false, 4280.0, MaterialTheme.colorScheme.primary,
                            wall = { now }, elapsed = { 300_000L }, uptime = marks) {}
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(2000)
    }

    private fun shot(name: String) = captureScreenRoboImage("build/outputs/roborazzi/uptime/$name.png")
    private fun ribbon(title: String) = compose.onNode(hasText(title))
    private fun shown(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().any { it.boundsInRoot.width > 100f }
    /** Taps the ribbon at the time of the day. */
    private fun tapAt(title: String, hour: Float) {
        ribbon(title).performTouchInput { down(Offset(width * hour / 24f, height * 0.5f)); up() }
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeBy(400)
    }

    @Test fun dark() { open(); shot("dark"); tapAt("Сегодня, 24 декабря", 16.8f); shot("chosen"); assertTrue(shown("Не работало")) }
    @Test fun light() { open("light"); shot("light") }
    @Test fun simple() { open(simple = true); shot("simple") }
    @Test fun firstDay() { open(marks = listOf(UptimeMark(at(0, 19), Uptime.Down), UptimeMark(at(0, 19) + 9000, Uptime.Works))); shot("first") }
    @Test fun nothingYet() { open(marks = emptyList()); shot("empty"); assertTrue(shown("Сегодня, 24 декабря")) }
    @Config(qualifiers = "w320dp-h568dp-xhdpi") @Test fun small() { open(); shot("small") }
    @Test fun largeLetters() { RuntimeEnvironment.setFontScale(1.3f); open(); shot("large"); RuntimeEnvironment.setFontScale(1f) }

    @Test fun aTapTellsTheTimeAndASecondOneTakesItBack() {
        open()
        tapAt("Сегодня, 24 декабря", 16.8f)
        assertTrue(shown("16:36–17:03 · 27 мин"))
        tapAt("16:36–17:03 · 27 мин", 16.8f)
        assertTrue(shown("Сегодня, 24 декабря"))
        // Nothing was on at night.
        tapAt("Сегодня, 24 декабря", 3f)
        assertTrue(shown("Сегодня, 24 декабря"))
    }

    @Test fun theDayBeforeIsPulledIn() {
        open()
        ribbon("Сегодня, 24 декабря").performTouchInput {
            down(Offset(width * .2f, height / 2f)); repeat(20) { moveBy(Offset(width * .03f, 0f), 16) }; advanceEventTime(400); moveBy(Offset(.1f, 0f)); up()
        }
        compose.mainClock.advanceTimeBy(1500)
        assertTrue(shown("Вчера, 23 декабря"))
        shot("yesterday")
    }

    @Test fun aColumnPicksItsDay() {
        open()
        val columns = compose.onNode(hasContentDescription("Включено за 30 дней", substring = true))
        columns.performTouchInput { down(Offset(width * (29 - 10 + .5f) / 30f, height * .5f)); up() }
        compose.mainClock.advanceTimeBy(2000)
        assertTrue(shown("Пн, 14 декабря"))
        // And a drag along them goes through the days under the finger.
        columns.performTouchInput { down(Offset(width * .7f, height * .5f)); repeat(20) { moveBy(Offset(-width * .035f, 0f), 16) } }
        compose.mainClock.advanceTimeBy(300)
        columns.performTouchInput { up() }
        compose.mainClock.advanceTimeBy(500)
        assertTrue(shown("Ср, 25 ноября"))
    }

    @Test fun talkBackGoesThroughTheDays() {
        open()
        ribbon("Сегодня, 24 декабря").fetchSemanticsNode().config[SemanticsActions.CustomActions].single { it.label == "Предыдущий день" }.action()
        compose.mainClock.advanceTimeBy(1500)
        assertTrue(shown("Вчера, 23 декабря"))
    }

    @Test fun daysAreCutAtMidnight() {
        val days = uptimeDays(listOf(UptimeMark(at(1, 22), Uptime.Works), UptimeMark(at(0, 1), Uptime.Off)), now, zone)
        assertEquals(30, days.size)
        assertEquals(3_600_000L, days[0].total)
        assertEquals(7_200_000L, days[1].total)
        assertEquals("22:00–24:00", runTimes(days[1].runs[0], days[1], zone))
        assertEquals(0L, days[2].total)
    }

    @Test fun comingUpIsNotDrawnAsAFault() {
        val runs = listOf(UptimeRun(0, 9_000, Uptime.Down), UptimeRun(9_000, 600_000, Uptime.Works), UptimeRun(600_000, 612_000, Uptime.Down), UptimeRun(612_000, 900_000, Uptime.Works))
        assertEquals(listOf(UptimeRun(0, 900_000, Uptime.Works)), calm(runs))
        val long = listOf(UptimeRun(0, 60_000, Uptime.Works), UptimeRun(60_000, 120_000, Uptime.Down))
        assertEquals(long, calm(long))
    }

    @Test fun words() {
        assertEquals("0 мин", span(0)); assertEquals("меньше минуты", span(5000)); assertEquals("42 мин", span(42 * 60_000L))
        assertEquals("9 ч 12 мин", span(552 * 60_000L)); assertEquals("312 ч", span(312 * 3_600_000L))
        assertEquals("100 %", flawlessText(100.0)); assertEquals("99,9 %", flawlessText(99.99)); assertEquals("96 %", flawlessText(96.9)); assertEquals("—", flawlessText(null))
        assertNull(flawless(emptyList()))
    }
}
