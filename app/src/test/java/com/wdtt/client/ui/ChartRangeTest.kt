package com.wdtt.client.ui

import com.wdtt.client.Sample
import com.wdtt.client.ui.home.ChartRange
import com.wdtt.client.ui.home.availableRanges
import com.wdtt.client.ui.home.bucketSpeeds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChartRangeTest {
    @Test fun availableRangesGrowWithSessionLength() {
        assertEquals(listOf(ChartRange.M5), availableRanges(0))
        assertEquals(listOf(ChartRange.M5), availableRanges(300_000))
        assertEquals(listOf(ChartRange.M5, ChartRange.M30), availableRanges(300_001))
        assertEquals(listOf(ChartRange.M5, ChartRange.M30), availableRanges(1_800_000))
        assertEquals(listOf(ChartRange.M5, ChartRange.M30, ChartRange.H1), availableRanges(1_800_001))
        assertEquals(listOf(ChartRange.M5, ChartRange.M30, ChartRange.H1), availableRanges(3_600_000))
        assertEquals(
            listOf(ChartRange.M5, ChartRange.M30, ChartRange.H1, ChartRange.H3),
            availableRanges(3_600_001),
        )
    }

    @Test fun constantRateGivesConstantBucketSpeed() {
        val step = ChartRange.M30.ms / 60
        val end = 1_800_000L
        val samples = (0..60).map { i ->
            val time = i * step
            Sample(time, time / 1000.0, 0.0, 0)
        }

        val points = bucketSpeeds(samples, end, ChartRange.M30.ms, Sample::downMb)

        assertEquals(60, points.size)
        for (point in points) assertEquals(1.0, point.value, 1e-9)
    }

    @Test fun emptyBucketGivesNoPoint() {
        val step = ChartRange.M30.ms / 60
        val end = 1_800_000L
        val samples = (0..60)
            .filter { it != 30 }
            .map { i ->
                val time = i * step
                Sample(time, time / 1000.0, 0.0, 0)
            }

        val points = bucketSpeeds(samples, end, ChartRange.M30.ms, Sample::downMb)

        assertEquals(59, points.size)
        assertTrue(points.none { it.time in 900_000L until 930_000L })
        for (point in points) assertEquals(1.0, point.value, 1e-9)
    }

    @Test fun counterDropSkipsTheBucket() {
        val step = ChartRange.M30.ms / 60
        val end = 1_800_000L
        val samples = (0..60).map { i ->
            val time = i * step
            val counter = if (i < 3) i * 30.0 else 1.0 + (i - 3) * 30.0
            Sample(time, counter, 0.0, 0)
        }

        val points = bucketSpeeds(samples, end, ChartRange.M30.ms, Sample::downMb)

        assertEquals(59, points.size)
        assertTrue(points.none { it.time in 90_000L until 120_000L })
        for (point in points) assertEquals(1.0, point.value, 1e-9)
    }
}
