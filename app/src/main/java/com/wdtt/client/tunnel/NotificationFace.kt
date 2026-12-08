package com.wdtt.client

import com.wdtt.client.lite.PowerLevel

/**
 * What the connection's notification says, by the state of the connection. Plain words
 * only (interface text rules in CLAUDE.md): no protocols, addresses or internal steps.
 */
sealed interface NotificationPhase {
    /** Starting; [stage] is the step the home screen shows under the button. */
    data class Connecting(val stage: String? = null) : NotificationPhase
    /** Connected: time, traffic and ping, as the tiles of the home screen. */
    data object Connected : NotificationPhase
    /** The connection is being brought back (another network, after sleep, lost streams). */
    data object Restoring : NotificationPhase
    /** No network at all: the connection goes on when one comes. */
    data object WaitingNetwork : NotificationPhase
    /** Paused on a trusted Wi‑Fi network. */
    data class Paused(val ssid: String) : NotificationPhase
}

/** Everything the notification shows; equal faces are not posted again. */
data class NotificationFace(
    val title: String,
    val text: String?,
    /** In the header, after the app's name: the profile, or the whitelists finding. */
    val sub: String?,
    val color: Int,
    /** Start of the session for the system's own running time; null for none. */
    val since: Long?,
    /** A running bar under the text. */
    val progress: Boolean,
    val action: String,
    val icon: Icon,
    /** Raised to a Live Update (Android 16) where the system allows it. */
    val promoted: Boolean,
    /** The status bar chip's own text, where the running time is not shown. */
    val chip: String?,
) {
    enum class Icon { On, Connecting, Paused }
}

/** Facts the notification is made from. */
data class NotificationFacts(
    val phase: NotificationPhase,
    val profile: String = "",
    val level: PowerLevel = PowerLevel.Balanced,
    val whitelists: Boolean = false,
    val sinceMs: Long = 0L,
    val downMb: Double? = null,
    val upMb: Double? = null,
    val pingMs: Long = 0L,
)

object NotificationFaces {
    /**
     * In the header the system ellipsizes the app's name before the text after it: the
     * text is kept short, so «qWDTT Client» stays whole. The orange says the rest.
     */
    const val WHITELISTS = "Белые списки"
    /** The longest header text; a longer profile name is cut with «…». */
    const val SUB_MAX = 12

    fun shortSub(name: String): String =
        if (name.length <= SUB_MAX) name else name.take(SUB_MAX - 1).trimEnd() + "…"

    /** Header and icon colours: the level's, orange for whitelists, grey while waiting. */
    const val STABLE = 0xFF1565C0.toInt()
    const val BALANCED = 0xFF1B9E45.toInt()
    const val MAXIMUM = 0xFFB026FF.toInt()
    const val WARN = 0xFFF59E0B.toInt()
    const val QUIET = 0xFF8C97B8.toInt()

    fun levelColor(level: PowerLevel): Int = when (level) {
        PowerLevel.Stable -> STABLE
        PowerLevel.Balanced -> BALANCED
        PowerLevel.Maximum -> MAXIMUM
    }

    fun of(f: NotificationFacts): NotificationFace {
        val profile = f.profile.trim().takeIf { it.isNotEmpty() }?.let(::shortSub)
        // The finding matters more than the profile's name: it takes its place, in orange.
        val sub = if (f.whitelists) WHITELISTS else profile
        val color = if (f.whitelists) WARN else levelColor(f.level)
        val since = f.sinceMs.takeIf { it > 0 }
        return when (val p = f.phase) {
            NotificationPhase.Connected -> NotificationFace(
                title = "Подключено",
                text = statsLine(f.downMb, f.upMb, f.pingMs),
                sub = sub, color = color, since = since, progress = false,
                action = "Отключить", icon = NotificationFace.Icon.On, promoted = true, chip = null,
            )
            is NotificationPhase.Connecting -> NotificationFace(
                title = "Подключение",
                text = p.stage?.trim()?.trimEnd('.', '…')?.takeIf { it.isNotEmpty() } ?: "Подготовка подключения",
                sub = sub, color = color, since = null, progress = true,
                action = "Отменить", icon = NotificationFace.Icon.Connecting, promoted = true, chip = null,
            )
            NotificationPhase.Restoring -> NotificationFace(
                title = "Восстановление подключения",
                text = null,
                sub = sub, color = color, since = since, progress = true,
                action = "Отключить", icon = NotificationFace.Icon.Connecting, promoted = true, chip = null,
            )
            NotificationPhase.WaitingNetwork -> NotificationFace(
                title = "Ожидание сети",
                text = "Приложение продолжит подключение, когда появится сеть.",
                sub = profile, color = QUIET, since = null, progress = false,
                action = "Отключить", icon = NotificationFace.Icon.Paused, promoted = false, chip = null,
            )
            is NotificationPhase.Paused -> NotificationFace(
                title = "Пауза",
                text = "Доверенная сеть «${p.ssid}».",
                sub = profile, color = QUIET, since = null, progress = false,
                action = "Отключить", icon = NotificationFace.Icon.Paused, promoted = false, chip = null,
            )
        }
    }

    /** «Трафик 1,3 ГБ · Пинг 48 мс», as the tiles; the ping is left out until it is known. */
    fun statsLine(downMb: Double?, upMb: Double?, pingMs: Long): String {
        val total = downMb?.let { it + (upMb ?: 0.0) }
        val traffic = "Трафик " + (total?.let { formatMb(it) } ?: "—")
        return if (pingMs > 0) "$traffic · Пинг $pingMs мс" else traffic
    }

    fun formatMb(mb: Double): String = when {
        mb >= 1024 -> "%.1f ГБ".format(java.util.Locale.ROOT, mb / 1024).replace('.', ',')
        mb >= 10 -> "${mb.toInt()} МБ"
        else -> "%.1f МБ".format(java.util.Locale.ROOT, mb).replace('.', ',')
    }

    /** Only the traffic and the ping moved: posted no more often than this. */
    const val STATS_MIN_GAP_MS = 5_000L

    /** [next] differs from [prev] only in the line of figures. */
    fun onlyFiguresChanged(prev: NotificationFace?, next: NotificationFace): Boolean =
        prev != null && prev != next && prev.copy(text = next.text) == next
}
