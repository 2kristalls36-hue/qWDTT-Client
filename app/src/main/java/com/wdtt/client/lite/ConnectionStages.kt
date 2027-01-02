package com.wdtt.client.lite

import com.wdtt.client.ConnectionPipelineState
import com.wdtt.client.ConnectionStep

/** One connection attempt as the home screen shows it: which stage, out of how many. */
data class StageView(
    /** 0-based index of the current stage; equals [total] once connected. */
    val index: Int,
    val total: Int,
    val title: String,
    val failed: Boolean,
    val failedStep: ConnectionStep? = null,
)

/**
 * Connection stages reported by the client, in user words: no protocol names or
 * internal terms (interface text rules in CLAUDE.md).
 */
object ConnectionStages {
    fun title(step: ConnectionStep): String = when (step) {
        ConnectionStep.DNS -> "Проверка сети"
        ConnectionStep.VK -> "Получение доступа к звонку"
        ConnectionStep.WRAP -> "Подготовка соединения"
        ConnectionStep.TURN -> "Подключение через звонок"
        ConnectionStep.WORKERS -> "Соединение с сервером"
        ConnectionStep.RAW -> "Запуск туннеля"
        ConnectionStep.DONE -> "Подключено"
    }

    fun view(state: ConnectionPipelineState): StageView? {
        if (!state.visible) return null
        val steps = state.stepsToShow()
        val step = state.failed ?: state.current ?: return null
        val index = when {
            step == ConnectionStep.DONE -> steps.size
            else -> steps.indexOf(step)
        }
        return StageView(index = index, total = steps.size, title = title(step), failed = state.failed != null, failedStep = state.failed)
    }

    /** Status line under the button. */
    fun line(view: StageView): String = when {
        view.failed -> when (view.failedStep) {
            ConnectionStep.DNS -> "Сеть недоступна. Проверьте доступ в интернет."
            ConnectionStep.VK -> "Нет доступа к звонку. Проверьте вход в VK."
            ConnectionStep.TURN -> "Не удалось подключиться через звонок. Попробуйте другую сеть."
            ConnectionStep.WORKERS -> "Нет ответа от сервера. Проверьте профиль."
            ConnectionStep.RAW -> "Не удалось запустить соединение. Проверьте разрешение на VPN."
            ConnectionStep.WRAP -> "Не удалось подготовить соединение. Подключитесь ещё раз."
            else -> "Этап «${view.title}» не выполнен."
        }
        view.index >= view.total -> "Подключено"
        else -> view.title
    }
}
