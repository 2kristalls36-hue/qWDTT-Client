package com.wdtt.client.lite

/**
 * Connection power shown to the user. The number of tunnel workers stays internal:
 * the interface never shows it (see CLAUDE.md, «Тексты интерфейса»).
 *
 * With the VK account (the main way since VK closed anonymous joining) a level is a
 * number of the account's calls, [calls], 8 streams each: 8, 16, 24. [workers] is the
 * old count for the mode with a call link and no account (9, 18, 27 on one link).
 */
enum class PowerLevel(val title: String, val description: String, internal val workers: Int) {
    Stable(
        "Стабильный",
        "Устойчивое соединение с низкой нагрузкой на батарею и сервер.\n" +
            "Подходит для комфортного просмотра видео в качестве\u00A01080p.",
        9,
    ),
    Balanced(
        "Сбалансированный",
        "Оптимальное соотношение скорости и нагрузки при среднем расходе батареи.\n" +
            "Подходит для комфортного просмотра видео в качестве\u00A01440p.",
        18,
    ),
    Maximum(
        "Максимальный",
        "Наибольшая скорость при повышенной нагрузке на батарею и сервер.\n" +
            "Подходит для комфортного просмотра видео в качестве\u00A04K.",
        27,
    );

    /** The account's calls this level runs on. */
    internal val calls: Int get() = ordinal + 1

    /** Streams with the VK account: 8 per call. */
    internal val accountWorkers: Int get() = calls * com.wdtt.client.SettingsStore.VK_ACCOUNT_WORKERS_PER_CALL

    companion object {
        val Default = Balanced
        fun fromIndex(index: Int): PowerLevel = entries.getOrElse(index) { Default }
    }
}
