package com.wdtt.client.lite

/**
 * Connection power shown to the user. The number of tunnel workers stays internal:
 * the interface never shows it (see CLAUDE.md, «Тексты интерфейса»).
 *
 * With the VK account (the main way since VK closed anonymous joining) a level is a
 * number of calls, [calls], 8 streams each: 8, 16, 40. [workers] is the
 * old count for the mode with a call link and no account (9, 18, 27 on one link).
 */
enum class PowerLevel(
    val title: String,
    /** Both facts in words: the card of the simple mode. */
    val description: String,
    internal val workers: Int,
    /** What the level suits and what it takes from the battery: the two columns of the card. */
    val suits: String,
    val battery: String,
) {
    Stable(
        "Стабильный",
        "Для сообщений, звонков и\u00A0видео.\n" +
            "Низкий расход батареи.",
        9,
        suits = "Сообщения, звонки и\u00A0видео", battery = "Низкий",
    ),
    Balanced(
        "Сбалансированный",
        "Для видео высокой чёткости и\u00A0повседневных задач.\n" +
            "Средний расход батареи.",
        18,
        suits = "Видео высокой чёткости", battery = "Средний",
    ),
    Maximum(
        "Максимальный",
        "Для видео\u00A04K и\u00A0загрузки больших файлов.\n" +
            "Повышенный расход батареи.",
        27,
        suits = "Видео\u00A04K, большие файлы", battery = "Повышенный",
    );

    /**
     * The calls (of VK Teams or of the account) this level runs on. One stream carries about
     * 1.5–1.75 Mbit/s, so the speed is the number of streams: with 24 «Максимальный» gave
     * half of what the server gives with 40 (measured by the owner, 1.6.0).
     */
    internal val calls: Int get() = when (this) { Stable -> 1; Balanced -> 2; Maximum -> 5 }

    /** Streams with the VK account: 8 per call. */
    internal val accountWorkers: Int get() = calls * com.wdtt.client.SettingsStore.VK_ACCOUNT_WORKERS_PER_CALL

    companion object {
        val Default = Balanced
        fun fromIndex(index: Int): PowerLevel = entries.getOrElse(index) { Default }
    }
}
