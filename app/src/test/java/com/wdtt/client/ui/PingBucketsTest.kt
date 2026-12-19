package com.wdtt.client.ui

import com.wdtt.client.ui.home.ChartPoint
import com.wdtt.client.ui.home.pingBuckets
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class PingBucketsTest {
    @Test fun bucketBoundariesStayStableWithinTheSameSlot() {
        val points = listOf(
            ChartPoint(709_999L, 100.0),
            ChartPoint(710_000L, 25.0),
            ChartPoint(719_999L, 40.0),
            ChartPoint(725_000L, 30.0),
            ChartPoint(1_000_000L, 60.0),
        )
        val expected = LongArray(30).apply {
            this[0] = 40
            this[1] = 30
            this[29] = 60
        }

        assertArrayEquals(expected, pingBuckets(points, 1_000_000L))
        assertArrayEquals(expected, pingBuckets(points, 1_005_000L))
    }

    @Test fun enteringTheNextSlotShiftsBucketsLeftByOne() {
        val points = (71L..100L).map { slot ->
            ChartPoint(slot * 10_000L + 5_000L, (slot - 70L).toDouble())
        }

        val before = pingBuckets(points, 1_000_000L)
        val after = pingBuckets(points, 1_010_000L)

        assertArrayEquals(LongArray(30) { it + 1L }, before)
        for (i in 1 until before.size) assertEquals(before[i], after[i - 1])
        assertEquals(0L, after.last())
    }

    @Test fun usesMaxPerBucketAndSkipsOldAndNonPositivePoints() {
        val points = listOf(
            ChartPoint(699_999L, 500.0),
            ChartPoint(710_000L, 20.0),
            ChartPoint(715_000L, 75.0),
            ChartPoint(719_999L, 55.0),
            ChartPoint(720_000L, 0.0),
            ChartPoint(725_000L, 35.0),
            ChartPoint(726_000L, 0.0),
            ChartPoint(730_000L, -10.0),
            ChartPoint(1_010_000L, 900.0),
        )
        val expected = LongArray(30).apply {
            this[0] = 75
            this[1] = 35
        }

        assertArrayEquals(expected, pingBuckets(points, 1_000_000L))
    }
}
