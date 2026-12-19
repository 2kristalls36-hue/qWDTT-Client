package com.wdtt.client.ui

import androidx.compose.ui.graphics.Color
import com.wdtt.client.ui.home.ago
import com.wdtt.client.ui.home.niceTicks
import com.wdtt.client.ui.home.pillText
import com.wdtt.client.ui.home.signalPowerColor
import org.junit.Assert.assertEquals
import org.junit.Test

class ChartSelectionTest {
    @Test fun niceTicksKeepsTicksBelowMaxWithinCount() {
        assertEquals(listOf(50.0, 100.0, 150.0), niceTicks(160.0))
        assertEquals(listOf(10.0, 20.0), niceTicks(24.0))
        assertEquals(listOf(1.0, 2.0), niceTicks(3.0))
        assertEquals(listOf(0.2, 0.4, 0.6), niceTicks(0.8))
    }

    @Test fun agoUsesTrueMinusAndCompactUnits() {
        assertEquals("\u221230 с", ago(30_000L))
        assertEquals("\u22123 мин", ago(180_000L))
        assertEquals("\u22121 ч 20 мин", ago(4_800_000L))
        assertEquals("\u22121 ч", ago(3_600_000L))
    }

    @Test fun signalPowerColorUsesAnchorsAndClampsOutside() {
        val red = Color(0xFFE53935)
        val green = Color(0xFF2E7D32)
        assertEquals(red, signalPowerColor(-125))
        assertEquals(red, signalPowerColor(-150))
        assertEquals(green, signalPowerColor(-75))
        assertEquals(green, signalPowerColor(-40))
    }

    @Test fun pillTextPicksReadableContrast() {
        assertEquals(Color.White, pillText(Color(0xFF2E7D32)))
        assertEquals(Color(0xFF111111), pillText(Color(0xFFEAB308)))
    }
}
