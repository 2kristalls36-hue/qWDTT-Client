package com.wdtt.client.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.wdtt.client.lite.PowerLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The colours of the normal look stay readable at every level, in both themes and at New Year. */
class LevelLookTest {
    private fun contrast(a: Color, b: Color): Float {
        val x = a.luminance() + 0.05f
        val y = b.luminance() + 0.05f
        return maxOf(x, y) / minOf(x, y)
    }

    private fun each(check: (String, LevelLook, Boolean) -> Unit) {
        for (level in PowerLevel.entries) for (dark in listOf(false, true)) for (festive in listOf(false, true)) {
            check("$level ${if (dark) "dark" else "light"}${if (festive) " festive" else ""}", LevelLook.of(level, dark, festive), dark)
        }
    }

    private fun grounds(dark: Boolean) = (if (dark) ArdttDarkColorScheme else ArdttLightColorScheme)
        .let { listOf("page" to it.background, "card" to it.surface, "tile" to it.surfaceVariant) }

    @Test fun textReadsOnEveryGroundAndOnASoftButton() = each { name, look, dark ->
        for ((ground, colour) in grounds(dark)) {
            val plain = contrast(look.main, colour)
            assertTrue("$name: main on $ground $plain", plain >= 4.5f)
            // Soft buttons stand on the page, on a card and on a sheet, not on a grey tile.
            if (ground == "tile") continue
            val soft = contrast(look.main, look.soft.compositeOver(colour))
            assertTrue("$name: main on a soft button over $ground $soft", soft >= 4.5f)
        }
    }

    @Test fun labelsReadOnTheMainButton() = each { name, look, _ ->
        for (fill in listOf(look.button, look.buttonLow)) {
            val c = contrast(look.onButton, fill)
            assertTrue("$name: label $c", c >= 4.5f)
        }
        assertTrue("$name: on main", contrast(look.onMain, look.main) >= 4.5f)
    }

    @Test fun neonHeadingReadsOnThePage() = each { name, look, dark ->
        look.heading?.forEach {
            val c = contrast(it, grounds(dark).first().second)
            assertTrue("$name: heading $c", c >= 4.5f)
        }
    }

    @Test fun onlyTheMaximumLevelIsOfSeveralColours() = each { name, look, _ ->
        val many = setOf(look.near, look.left, look.right).size > 1
        assertEquals(name, name.startsWith("Maximum"), many)
        if (look.heading != null) assertTrue(name, name.startsWith("Maximum") && !name.endsWith("festive"))
    }
}
