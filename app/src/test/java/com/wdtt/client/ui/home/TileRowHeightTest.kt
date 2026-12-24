package com.wdtt.client.ui.home

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import com.wdtt.client.Sample
import com.wdtt.client.Snapshot
import com.wdtt.client.ui.theme.ArdttTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Tiles side by side are of one height, whatever the width of the phone and the system font:
 * «Всего на устройстве» on two lines used to leave «Текущий профиль» shorter.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class TileRowHeightTest(private val screen: String, private val font: Float) {
    private val compose = createComposeRule()

    // The screen is set before the rule starts its activity.
    @get:Rule val rules: TestRule = RuleChain.outerRule(object : TestWatcher() {
        override fun starting(description: Description) {
            RuntimeEnvironment.setQualifiers("$screen-xhdpi")
            RuntimeEnvironment.setFontScale(font)
        }
    }).around(compose)

    private val now = 1_800_000_000_000L
    private val data = Snapshot((0..100).map { i -> Sample(i * 3000L, i * 6.0, i * 1.5, 38L + i * 13 % 49) }, 2, 18000)
    private val rows = mapOf(
        StatKind.Time to listOf("Текущий сеанс" to "За 30 дней"),
        StatKind.Traffic to listOf("Получено" to "Отправлено", "Текущий профиль" to "Всего на устройстве"),
        StatKind.Ping to listOf("Сейчас" to "Средняя", "Наименьшая" to "Наибольшая"),
    )

    @Test fun neighboursAreOfOneHeight() {
        var kind by mutableStateOf(StatKind.Time)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ArdttTheme("dark") {
                key(kind) {
                    StatSheet(kind, true, data, now - 3_723_000, false, 0.0, MaterialTheme.colorScheme.primary,
                        wall = { now }, elapsed = { 300_000L }, device = 0.0) {}
                }
            }
        }
        for ((next, pairs) in rows) {
            kind = next
            compose.mainClock.advanceTimeBy(1500)
            for ((left, right) in pairs) {
                val a = compose.onNode(hasText(left)).fetchSemanticsNode().layoutInfo.coordinates.size
                val b = compose.onNode(hasText(right)).fetchSemanticsNode().layoutInfo.coordinates.size
                assertEquals("$left / $right, $screen ×$font", a.height, b.height)
            }
        }
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} ×{1}")
        fun screens() = listOf("w320dp-h640dp", "w360dp-h740dp", "w411dp-h891dp")
            .flatMap { s -> listOf(1f, 1.15f, 1.3f, 2f).map { arrayOf<Any>(s, it) } }
    }
}
