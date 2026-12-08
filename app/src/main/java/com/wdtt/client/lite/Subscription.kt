package com.wdtt.client.lite

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** How close the subscription end is; drives chip color and texts. */
enum class SubscriptionTone { Normal, Warn, Critical, Expired, Unknown }

data class SubscriptionView(
    val tone: SubscriptionTone,
    /** Short value for the home chip and the sheet headline: «23 дня», «бессрочно». */
    val short: String,
    /** «до 12 декабря 2026», empty when there is no end date. */
    val untilText: String,
    /** One formal sentence under the days left. */
    val hint: String,
    /** Whole days left when there is an end ahead; null otherwise. */
    val daysLeft: Long? = null,
    /** The last day of the subscription; null when there is none. */
    val endDate: LocalDate? = null,
    /** The days left in years, months and days («11 месяцев 14 дней»); empty under a month. */
    val period: String = "",
)

object SubscriptionText {
    private val dateFormat = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale("ru"))

    fun days(n: Long): String = "$n ${dayWord(n)}"

    /** «день», «дня», «дней» for [n]. */
    fun dayWord(n: Long): String = plural(n, "день", "дня", "дней")

    private fun plural(n: Long, one: String, few: String, many: String): String {
        val mod100 = n % 100
        val mod10 = n % 10
        return when {
            mod100 in 11..14 -> many
            mod10 == 1L -> one
            mod10 in 2..4 -> few
            else -> many
        }
    }

    /** «1 год 2 месяца», «11 месяцев 14 дней»; empty for less than a month. */
    fun period(today: LocalDate, end: LocalDate): String {
        val p = java.time.Period.between(today, end)
        if (p.isNegative || (p.years == 0 && p.months == 0)) return ""
        return listOfNotNull(
            p.years.takeIf { it > 0 }?.let { "$it ${plural(it.toLong(), "год", "года", "лет")}" },
            p.months.takeIf { it > 0 }?.let { "$it ${plural(it.toLong(), "месяц", "месяца", "месяцев")}" },
            p.days.takeIf { it > 0 }?.let { days(it.toLong()) },
        ).joinToString(" ")
    }

    fun warnSentence(enabled: Boolean, days: Int): String =
        if (enabled) "Приложение предупредит об окончании подписки за ${days(days.toLong())}."
        else "Приложение не будет предупреждать об окончании подписки."

    /** Whole calendar days from [today] to the expiry date (0 — expires today). */
    fun daysLeft(expiresAt: Long, today: LocalDate, zone: ZoneId): Long {
        val end = Instant.ofEpochSecond(expiresAt).atZone(zone).toLocalDate()
        return ChronoUnit.DAYS.between(today, end)
    }

    fun view(
        info: SubscriptionInfo?,
        warnDays: Int,
        nowMs: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): SubscriptionView {
        if (info == null) {
            return SubscriptionView(
                SubscriptionTone.Unknown, "нет данных", "",
                "Сведения о подписке появятся после первого подключения.",
            )
        }
        if (info.expiresAt <= 0L) {
            return SubscriptionView(SubscriptionTone.Normal, "бессрочно", "", "Подписка бессрочная.")
        }
        val end = Instant.ofEpochSecond(info.expiresAt).atZone(zone).toLocalDate()
        val until = "до " + end.format(dateFormat)
        if (info.expiresAt * 1000 <= nowMs) {
            return SubscriptionView(SubscriptionTone.Expired, "истекла", "", "Срок подписки истёк.")
        }
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        val left = daysLeft(info.expiresAt, today, zone)
        val period = period(today, end)
        return when {
            left <= 0 -> SubscriptionView(SubscriptionTone.Critical, "сегодня", until, "Срок подписки истекает сегодня.", endDate = end)
            left == 1L -> SubscriptionView(SubscriptionTone.Critical, days(1), until, "Срок подписки истекает завтра.", 1L, end)
            left <= warnDays -> SubscriptionView(SubscriptionTone.Warn, days(left), until, "Срок подписки истекает через ${days(left)}.", left, end, period)
            else -> SubscriptionView(SubscriptionTone.Normal, days(left), until, "Подписка активна.", left, end, period)
        }
    }
}
