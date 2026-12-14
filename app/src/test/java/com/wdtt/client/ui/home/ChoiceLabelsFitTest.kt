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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Every real label of the shared switcher fits inside its lens with 6 dp to spare on each side:
 * on one line on 360 and 320 dp phones, on up to two lines with 1.3x font scale.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ChoiceLabelsFitTest {
    @get:Rule val compose = createComposeRule()

    /** Groove width = screen width minus the paddings around each switcher. */
    private val cases = listOf(
        "settings" to (64 to listOf("VK Teams", "Аккаунт VK", "Ссылка")),
        "theme" to (64 to listOf("Системная", "Светлая", "Тёмная")),
        "apps" to (32 to listOf("Приложения", "Сайты")),
        "journal" to (40 to listOf("Ошибки 999", "Все события")),
    )

    private val shown = androidx.compose.runtime.mutableStateOf(Triple(0, listOf<String>(), 1f))

    private fun check(screen: Int, fontScale: Float): List<String> {
        val report = mutableListOf<String>()
        for ((name, case) in cases) {
            val (paddings, labels) = case
            val groove = screen - paddings
            shown.value = Triple(groove, labels, fontScale)
            compose.waitForIdle()
            val density = compose.density.density
            val lens = groove.toFloat() / labels.size - 4f
            for (label in labels) {
                val results = mutableListOf<TextLayoutResult>()
                compose.onNodeWithText(label, useUnmergedTree = true)
                    .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
                val layout = results.single()
                val width = (0 until layout.lineCount).maxOf { layout.getLineRight(it) - layout.getLineLeft(it) } / density
                val size = layout.layoutInput.style.fontSize.value
                val oneLine = layout.lineCount == 1 || (fontScale > 1f && ' ' in label)
                val ok = oneLine && !layout.hasVisualOverflow && width <= lens - 12f + 0.5f &&
                    (0 until layout.lineCount).none { layout.isLineEllipsized(it) }
                report += "%s %ddp x%.1f %-12s text %.0fdp (%.1fsp, %d lines) lens %.0fdp %s"
                    .format(name, screen, fontScale, label, width, size, layout.lineCount, lens, if (ok) "OK" else "FAIL")
            }
        }
        return report
    }

    @Test fun labelsFit() {
        compose.setContent {
            val (groove, labels, fontScale) = shown.value
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, fontScale)) {
                ArdttTheme("dark") {
                    if (labels.isNotEmpty()) androidx.compose.runtime.key(labels, groove) {
                        Column(Modifier.width(groove.dp)) {
                            SettingsChoices(labels.map { ArdttChoice(it, it) }, labels.first(), {})
                        }
                    }
                }
            }
        }
        val report = check(360, 1f) + check(320, 1f) + check(360, 1.3f)
        println(report.joinToString("\n", "CHOICE-FIT\n"))
        org.junit.Assert.assertTrue(report.filter { it.endsWith("FAIL") }.joinToString("\n"), report.none { it.endsWith("FAIL") })
    }
}
