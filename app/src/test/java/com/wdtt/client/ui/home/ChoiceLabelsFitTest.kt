package com.wdtt.client.ui.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.wdtt.client.ui.components.control.ArdttChoice
import com.wdtt.client.ui.components.control.SettingsChoices
import com.wdtt.client.ui.theme.ArdttTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Every real label of the shared switcher fits inside its lens with 6 dp to spare on each side:
 * on one line on 360 and 320 dp phones; with 1.3x font scale labels of several words may take
 * two lines, a single word is never broken.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ChoiceLabelsFitTest {
    @get:Rule val compose = createComposeRule()

    /** Paddings around each switcher (screen width minus groove width) and its labels. */
    private val cases = listOf(
        "settings" to (64 to listOf("VK Teams", "Аккаунт VK", "Ссылка")),
        "theme" to (64 to listOf("Системная", "Светлая", "Тёмная")),
        "apps" to (32 to listOf("Приложения", "Сайты")),
        "mode" to (32 to listOf("Мимо туннеля 999", "Только выбранные 999")),
        "journal" to (40 to listOf("Ошибки 999", "Все события")),
    )

    private fun check(screen: Int, fontScale: Float) {
        compose.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, fontScale)) {
                ArdttTheme("dark") {
                    Column {
                        for ((_, case) in cases) {
                            val (paddings, labels) = case
                            Column(Modifier.width((screen - paddings).dp)) {
                                SettingsChoices(labels.map { ArdttChoice(it, it) }, labels.first(), {})
                            }
                        }
                    }
                }
            }
        }
        val density = compose.density.density
        val report = mutableListOf<String>()
        for ((name, case) in cases) {
            val (paddings, labels) = case
            val lens = (screen - paddings).toFloat() / labels.size - 4f
            for (label in labels) {
                val results = mutableListOf<TextLayoutResult>()
                compose.onNodeWithText(label, useUnmergedTree = true)
                    .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
                val layout = results.single()
                val width = (0 until layout.lineCount).maxOf { layout.getLineRight(it) - layout.getLineLeft(it) } / density
                // Two lines: with a large font, or with a three-digit count on the narrowest phone.
                val oneLine = layout.lineCount == 1 || (' ' in label && (fontScale > 1f || "999" in label))
                val ok = oneLine && !layout.hasVisualOverflow && width <= lens - 12f + 0.5f &&
                    (0 until layout.lineCount).none { layout.isLineEllipsized(it) }
                report += "%s %ddp x%.1f %s: text %.0fdp (%.1fsp, %d lines), lens %.0fdp %s".format(
                    name, screen, fontScale, label, width, layout.layoutInput.style.fontSize.value,
                    layout.lineCount, lens, if (ok) "OK" else "FAIL",
                )
            }
        }
        println(report.joinToString("\n"))
        assertTrue(report.filter { it.endsWith("FAIL") }.joinToString("\n"), report.none { it.endsWith("FAIL") })
    }

    @Test fun phone360() = check(360, 1f)
    @Test fun phone320() = check(320, 1f)
    @Test fun largeFont() = check(360, 1.3f)
}
