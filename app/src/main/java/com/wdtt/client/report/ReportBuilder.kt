package com.wdtt.client.report

import android.content.Context
import android.os.Build
import android.provider.Settings
import com.wdtt.client.BuildConfig
import com.wdtt.client.ProfilesStore
import com.wdtt.client.SettingsStore
import com.wdtt.client.lite.BatteryExemption
import com.wdtt.client.lite.CrashLog
import com.wdtt.client.lite.LiteSettings
import com.wdtt.client.lite.ProfileStatusClient
import com.wdtt.client.lite.RawLog
import com.wdtt.client.lite.UptimeLog
import com.wdtt.client.ui.home.ReportSource
import com.wdtt.client.ui.home.SignalHistory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** A cleaned report. What is shown to the user is [lines] and what is sent is [text] of the same lines. */
class Report(val lines: List<String>, private val redactor: ReportRedactor) {
    fun comment(words: String): String = COMMENT + redactor.line(words.trim().take(MAX_COMMENT).replace('\n', ' ')).ifEmpty { "—" }

    fun text(words: String): String = (listOf(comment(words)) + lines).joinToString("\n")

    companion object {
        const val COMMENT = "Что произошло: "
        const val MAX_COMMENT = 1000
    }
}

/** Collects a report: the device and the settings, the last crash, the recording or the journal. */
object ReportBuilder {
    private const val MAX_LINE = 1500
    private const val UPTIME_MS = 3 * 24 * 60 * 60_000L

    suspend fun build(context: Context, source: ReportSource, now: Long = System.currentTimeMillis()): Report = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val redactor = ReportRedactor(secrets(app))
        val recording = (source as? ReportSource.Recording)?.saved
        // A crash belongs to a recording when it happened while that was going on.
        val crash = when {
            recording != null -> CrashLog.read(app).takeIf { CrashLog.at(app) in recording.since..recording.until }
            source == ReportSource.Crash -> CrashLog.read(app)
            else -> null
        }
        val journal = when {
            recording != null -> ReportRecorder.read(app, recording)
            crash != null -> CrashLog.journal(app)
            else -> RawLog.snapshot()
        }
        val head = buildList {
            addAll(device(app, now))
            (source as? ReportSource.Journal)?.let { source ->
                source.previous?.let { add("Повторный отчёт к №$it") }
                add("Вид проблемы: ${source.topic.title}")
            }
            section("Настройки"); addAll(settings(app))
            if (crash != null) { section("Сбой"); addAll(crash.trim().lines()) }
            signal(android.os.SystemClock.elapsedRealtime()).takeIf { it.isNotEmpty() }?.let { section("Сигнал мобильной сети"); addAll(it) }
            uptime(now).takeIf { it.isNotEmpty() }?.let { section("Подключение за 3 дня"); addAll(it) }
        }
        compose(head, if (recording != null) "Запись" else "Журнал", journal, redactor)
    }

    /** Head whole, then as many of the newest lines of [log] as one report holds. */
    internal fun compose(head: List<String>, title: String, log: List<String>, redactor: ReportRedactor, room: Int = ReportSeal.MAX_PACKED - 1500): Report {
        val top = redactor.lines(head.map(::short))
        var tail = redactor.lines(log.map(::short))
        fun all(): List<String> = top + listOf("", "=== $title") +
            (if (tail.size < log.size) listOf("… пропущено строк: ${log.size - tail.size}") else emptyList()) +
            tail.ifEmpty { listOf("Записей нет.") }
        while (tail.isNotEmpty()) {
            val size = ReportSeal.pack(all().joinToString("\n")).size
            if (size <= room) break
            // By how much it is too long, and a little more: two or three rounds are enough.
            val keep = (tail.size * (room.toDouble() / size) * 0.97).toInt().coerceIn(0, tail.size - 1)
            tail = tail.takeLast(keep)
        }
        return Report(all(), redactor)
    }

    private fun MutableList<String>.section(title: String) { add(""); add("=== $title") }

    private fun short(line: String) = if (line.length > MAX_LINE) line.take(MAX_LINE) + "…" else line

    private fun device(app: Context, now: Long): List<String> {
        val m = app.resources.displayMetrics
        val c = app.resources.configuration
        return listOf(
            "qWDTT Client ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
            "Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}, ${Build.SUPPORTED_ABIS.firstOrNull()}",
            "Экран ${m.widthPixels}×${m.heightPixels}, ${c.screenWidthDp}×${c.screenHeightDp} dp, шрифт ×${c.fontScale}",
            "Собран: " + SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US).format(Date(now)),
        )
    }

    private suspend fun settings(app: Context): List<String> {
        val lite = LiteSettings(app)
        val store = SettingsStore(app)
        fun yes(on: Boolean) = if (on) "да" else "нет"
        fun count(list: String) = list.split(',', '\n').count { it.isNotBlank() }
        val animations = runCatching { Settings.Global.getFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) }.getOrDefault(1f)
        return listOf(
            "Способ подключения: ${lite.connectMethod.first().name}, режим: ${lite.powerLevel.first().name}",
            "Профилей: ${ProfilesStore(app).profiles.first().size}, вход в VK: ${yes(lite.vkProfile.first() != null)}",
            "Приложений в обходе: ${count(store.excludedApps.first())}, только выбранных: ${count(store.allowedApps.first())}",
            "Доверенные сети: ${yes(lite.trustedWifi.first())}, сетей: ${lite.trustedSsids.first().size}",
            "Автоподключение: ${yes(lite.connectOnBoot.first())}, уведомление: ${yes(lite.tunnelNotification.first())}, " +
                "работа в фоне: ${yes(runCatching { BatteryExemption.exempt(app) }.getOrDefault(false))}",
            "Тема: ${store.themeMode.first()}, упрощённый режим: ${yes(lite.simpleMode.first())}, вибрация: ${yes(lite.haptics.first())}, анимации ×$animations",
        )
    }

    /** [now] is on the clock of the readings: since the start of the device, not the time of day. */
    private fun signal(now: Long): List<String> {
        val points = SignalHistory.snapshot()
        if (points.isEmpty()) return emptyList()
        return listOf(points.joinToString(", ") { p -> "−${(now - p.at) / 1000} с: ${p.dbm?.let { "$it дБм" } ?: "уровень ${p.level}"}" })
    }

    private fun uptime(now: Long): List<String> {
        val time = SimpleDateFormat("dd.MM HH:mm:ss", Locale.US)
        return UptimeLog.marks.value.filter { it.time >= now - UPTIME_MS }.takeLast(300).map { "${time.format(Date(it.time))} ${it.state.name}" }
    }

    /** Everything the app knows that points at the user. */
    private suspend fun secrets(app: Context): List<ReportRedactor.Secret> = buildList {
        fun put(label: String, vararg values: String?) = values.forEach { if (!it.isNullOrBlank()) add(ReportRedactor.Secret(it, label)) }
        fun server(address: String) {
            put("сервер", address, com.wdtt.client.PeerAddress.host(address))
        }
        fun links(list: String) = list.split(',', '\n', ' ').forEach { put("ссылка на звонок", it, it.trimEnd('/').substringAfterLast('/')) }
        val lite = LiteSettings(app)
        val store = SettingsStore(app)
        val profiles = ProfilesStore(app)
        for (p in profiles.profiles.first()) {
            server(p.peer); links(p.vkHashes)
            put("пароль", p.password); put("ключ", p.diagKey); put("профиль", p.name)
        }
        for (s in profiles.subscriptions.first()) {
            put("подписка", s.url, runCatching { java.net.URI(s.url).host }.getOrNull(), s.name)
        }
        server(store.peer.first())
        links(store.vkHashes.first())
        lite.accountCalls().forEach(::links)
        put("пароль", store.connectionPassword.first()); put("ключ", store.diagKey.first())
        lite.trustedSsids.first().forEach { put("сеть Wi‑Fi", it) }
        lite.vkProfile.first()?.let { put("аккаунт VK", "${it.firstName} ${it.lastName}", it.firstName, it.lastName, it.id.toString()) }
        put("устройство", ProfileStatusClient.deviceId(app).takeIf { it != "unknown" })
    }

    /** The journal cleaned the same way, for «Поделиться». */
    suspend fun cleanJournal(context: Context, lines: List<String>): List<String> = withContext(Dispatchers.IO) {
        ReportRedactor(secrets(context.applicationContext)).lines(lines)
    }
}
