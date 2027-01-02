package com.wdtt.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import com.wdtt.client.Sample
import com.wdtt.client.Snapshot
import com.wdtt.client.ui.home.StatKind
import com.wdtt.client.ui.home.StatSheet
import com.wdtt.client.ui.home.formatMb
import com.wdtt.client.ui.theme.ArdttTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h900dp-hdpi")
class StatSheetSemanticsTest {
    @get:Rule val compose = createComposeRule()

    private val now = 1_800_000_000_000L
    private val data = Snapshot((0..100).map { i ->
        Sample(i * 3000L, i * 6.0 + 10 * kotlin.math.sin(i / 4.0),
            i * 1.5 + 3 * kotlin.math.sin(i / 3.0), 38L + i * 13 % 49)
    }, 2, 18000)

    private fun render(kind: StatKind) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ArdttTheme("light") {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    StatSheet(kind, true, data, now - 3_723_000, false, 4280.0, MaterialTheme.colorScheme.primary,
                        wall = { now }, elapsed = { 300_000L }) {}
                }
            }
        }
        compose.mainClock.advanceTimeBy(2000)
    }

    @Test fun trafficDetailRowIsOneMergedNode() {
        render(StatKind.Traffic)
        val amount = formatMb(data.samples.last().downMb)
        compose.onNode(hasText("Получено", substring = true) and hasText(amount, substring = true)).assertExists()
    }

    @Test fun timeHeaderIsHeading() = headerIsHeading(StatKind.Time)
    @Test fun trafficHeaderIsHeading() = headerIsHeading(StatKind.Traffic)
    @Test fun pingIncludesSessionPauses() {
        render(StatKind.Ping)
        compose.onNode(hasText("Пауз за сеанс")).assertExists()
        compose.onNode(hasText("Всего на паузе")).assertExists()
    }

    @Test fun pingHeaderIsHeading() = headerIsHeading(StatKind.Ping)

    private fun headerIsHeading(kind: StatKind) {
        render(kind)
        compose.onNode(
            hasText(kind.title) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
        ).assertExists()
    }

    @Test fun timeDurationHasSessionDescription() {
        render(StatKind.Time)
        val prefix = "Длительность сеанса: "
        compose.onNode(
            SemanticsMatcher("contentDescription starts with \"$prefix\"") { node ->
                node.config.contains(SemanticsProperties.ContentDescription) &&
                    node.config[SemanticsProperties.ContentDescription].any { it.startsWith(prefix) }
            }
        ).assertExists()
    }

    @Test fun chartIsOneMergedNodeWithSummary() {
        render(StatKind.Traffic)
        compose.onNode(
            hasText("Скорость за 5 минут", substring = true) and
                hasContentDescription("Получено до", substring = true)
        ).assertExists()
        compose.onAllNodes(hasText("Скорость за 5 минут", substring = true)).assertCountEquals(1)
    }
}
