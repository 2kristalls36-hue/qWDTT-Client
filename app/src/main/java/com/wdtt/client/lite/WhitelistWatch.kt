package com.wdtt.client.lite

import android.content.Context

/**
 * The watch for whitelists of the mobile network (the background side of [Whitelists]):
 * what was confirmed and what the user was last told, and when a notification is due.
 * The state lives next to the findings of [Whitelists] and is also moved by its checks
 * on the screen, without a notification: what the user has seen in the app is known.
 */
object WhitelistWatch {
    /** What a notification says. */
    enum class Notice(val text: String) {
        Appeared("В мобильной сети обнаружены белые списки."),
        Disappeared("Белые списки в мобильной сети больше не обнаруживаются."),
    }

    /** Between two notifications at least this long; also how often the watch looks. */
    const val QUIET_MS = 30 * 60_000L
    /** A finding that differs from the confirmed one is asked once more after this. */
    const val CONFIRM_MS = 20_000L

    private const val CONFIRMED = "watch.confirmed"
    private const val NOTIFIED_STATE = "watch.notifiedState"
    private const val NOTIFIED_AT = "watch.notifiedAt"
    private const val LAST_SKIP = "watch.lastSkip"

    /** The state of the watch: confirmed finding, the finding last told, and when. */
    data class State(val confirmed: Boolean, val notifiedState: Boolean, val notifiedAt: Long)

    /**
     * Whether to tell: the confirmed state differs from the one last told and the quiet
     * period since the last notification is over. Otherwise nothing: a state that comes
     * back before the next look is never told, one that stays is told by the next look.
     */
    fun decide(lastNotified: Boolean, lastNotifiedAt: Long, confirmed: Boolean, now: Long): Notice? {
        if (confirmed == lastNotified) return null
        val since = now - lastNotifiedAt
        // A clock set back counts as time passed.
        if (since in 0L until QUIET_MS) return null
        return if (confirmed) Notice.Appeared else Notice.Disappeared
    }

    /**
     * Why a look is skipped (for the journal), null when it is made: the switch is off, the
     * tunnel is on or on pause, the active network is not mobile, a phone call goes on, or
     * the app is in front (the screen checks then).
     */
    fun skipReason(
        enabled: Boolean,
        tunnelActive: Boolean,
        cellular: Boolean,
        inCall: Boolean,
        foreground: Boolean,
    ): String? = when {
        !enabled -> "выключено"
        tunnelActive -> "подключение запущено"
        foreground -> "приложение на экране"
        inCall -> "идёт звонок"
        !cellular -> "не мобильная сеть"
        else -> null
    }

    /**
     * The verdict of a look against the confirmed state: null when it changes nothing
     * (no internet, or the same as confirmed), else the state to confirm by a second look.
     */
    fun candidate(verdict: Whitelists.Verdict, confirmed: Boolean): Boolean? = when (verdict) {
        Whitelists.Verdict.NoInternet -> null
        Whitelists.Verdict.Detected -> true.takeIf { !confirmed }
        Whitelists.Verdict.None -> false.takeIf { confirmed }
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(Whitelists.PREFS, Context.MODE_PRIVATE)

    fun state(context: Context): State {
        val p = prefs(context)
        return State(
            confirmed = p.getBoolean(CONFIRMED, false),
            notifiedState = p.getBoolean(NOTIFIED_STATE, false),
            notifiedAt = p.getLong(NOTIFIED_AT, 0L),
        )
    }

    /** A finding the user saw in the app: confirmed and counted as told, with no notification. */
    internal fun seen(context: Context, detected: Boolean) {
        runCatching {
            prefs(context).edit()
                .putBoolean(CONFIRMED, detected)
                .putBoolean(NOTIFIED_STATE, detected)
                .apply()
        }
    }

    /** Keeps the reason of the last skip ([reason] null: a look was made); true when it differs. */
    internal fun skipChanged(context: Context, reason: String?): Boolean = runCatching {
        val p = prefs(context)
        val last = p.getString(LAST_SKIP, null)
        if (last != reason) p.edit().putString(LAST_SKIP, reason).apply()
        last != reason
    }.getOrDefault(true)

    /** A finding the watch confirmed itself. */
    internal fun confirm(context: Context, detected: Boolean) {
        runCatching { prefs(context).edit().putBoolean(CONFIRMED, detected).apply() }
        Whitelists.markSince(context.applicationContext, detected)
    }

    /** A notification was shown for [detected]. */
    internal fun told(context: Context, detected: Boolean, at: Long) {
        runCatching {
            prefs(context).edit()
                .putBoolean(NOTIFIED_STATE, detected)
                .putLong(NOTIFIED_AT, at)
                .apply()
        }
    }
}
