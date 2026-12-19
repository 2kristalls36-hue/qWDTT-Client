package com.wdtt.client.ui.home

import android.content.Context
import android.os.Build
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Signal level of the mobile network (0–4 bars, as the status bar shows) over the last
 * 5 minutes, for the chart of the whitelists sheet. Read every 10 s while the home screen is
 * in view (no permission needed, Android 9+); kept in memory only.
 */
internal object SignalHistory {
    const val WINDOW_MS = 300_000L
    const val STEP_MS = 10_000L
    const val BUCKETS = (WINDOW_MS / STEP_MS).toInt()
    const val MAX_LEVEL = 4

    /** [dbm] — signal power in dBm, null when the system does not report it (Android 9). */
    data class Point(val at: Long, val level: Int, val dbm: Int? = null)

    data class Reading(val level: Int, val dbm: Int?)

    private val points = ArrayDeque<Point>()
    private val _version = MutableStateFlow(0)
    /** Changes with each new reading: the chart recomposes. */
    val version: StateFlow<Int> = _version

    @Synchronized
    fun add(at: Long, level: Int, dbm: Int? = null) {
        points.addLast(Point(at, level.coerceIn(0, MAX_LEVEL), dbm?.takeIf { it in DBM_RANGE }))
        while (points.isNotEmpty() && points.first().at < at - WINDOW_MS - STEP_MS) points.removeFirst()
        _version.value++
    }

    @Synchronized
    fun snapshot(): List<Point> = points.toList()

    @Synchronized
    fun clear() {
        points.clear()
        _version.value++
    }

    /**
     * 30 steps of 10 s ending at [end]: the lowest level read in each (a drop shows), −1 — none.
     */
    fun buckets(points: List<Point>, end: Long): IntArray {
        val out = IntArray(BUCKETS) { -1 }
        val start = end - WINDOW_MS
        for (p in points) {
            if (p.at < start || p.at > end) continue
            val i = ((p.at - start) / STEP_MS).toInt().coerceAtMost(BUCKETS - 1)
            out[i] = if (out[i] < 0) p.level else minOf(out[i], p.level)
        }
        return out
    }

    fun word(level: Int): String = when (level) {
        0 -> "Нет сигнала"
        1 -> "Слабый"
        2 -> "Средний"
        3 -> "Хороший"
        else -> "Отличный"
    }

    /** Plausible signal power; anything else is the system's «unavailable». */
    val DBM_RANGE = -150..-20

    /** «−87 дБм», with a true minus. */
    fun dbmText(dbm: Int): String = dbm.toString().replace('-', '\u2212') + " дБм"

    /** Whether this device reports the level (Android 9+). */
    val supported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P

    /** The level of the mobile data SIM now; null when unknown (no SIM, older Android). */
    fun read(context: Context): Reading? {
        if (!supported) return null
        return runCatching {
            val base = context.getSystemService(TelephonyManager::class.java) ?: return null
            val sub = SubscriptionManager.getDefaultDataSubscriptionId()
            val tm = if (sub != SubscriptionManager.INVALID_SUBSCRIPTION_ID) base.createForSubscriptionId(sub) else base
            val strength = tm.signalStrength ?: return null
            val dbm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                strength.cellSignalStrengths.map { it.dbm }.firstOrNull { it in DBM_RANGE }
            } else {
                null
            }
            Reading(strength.level, dbm)
        }.getOrNull()
    }
}
