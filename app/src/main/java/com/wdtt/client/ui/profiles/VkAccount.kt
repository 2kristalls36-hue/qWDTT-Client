package com.wdtt.client.ui.profiles

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.wdtt.client.vkauth.VkSession

/** Whether a VK account is signed in; re-read when the screen resumes (after the login page). */
@Composable
fun rememberVkSignedIn(): MutableState<Boolean> {
    val state = remember { mutableStateOf(VkSession.hasSessionCookie()) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) state.value = VkSession.hasSessionCookie()
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    return state
}

/** Formal texts of the VK account features. */
object VkAccountText {
    const val SIGNED_IN = "Вход в аккаунт VK выполнен.\nПриложение подключается через звонки этого аккаунта."
    const val SIGNED_OUT = "Вход в аккаунт VK не выполнен.\nДля подключения нужен вход в аккаунт VK."
    const val SIGNED_IN_LINK = "Вход в аккаунт VK выполнен.\nПриложение создаёт ссылку на звонок, если она не указана ни в профиле, ни в настройках."
    const val SIGNED_OUT_LINK = "Вход в аккаунт VK не выполнен.\nСсылку на звонок можно указать вручную."
    const val SIGNED_IN_TEAMS = "Вход в аккаунт VK выполнен.\nАккаунт используется, если VK Teams недоступен."
    const val SIGNED_OUT_TEAMS = "Вход в аккаунт VK не выполнен.\nДля подключения через VK Teams вход не требуется."

    /** What the section says about the account: by the way of connecting. */
    fun status(signedIn: Boolean, method: com.wdtt.client.lite.ConnectMethod): String = when (method) {
        com.wdtt.client.lite.ConnectMethod.Teams -> if (signedIn) SIGNED_IN_TEAMS else SIGNED_OUT_TEAMS
        com.wdtt.client.lite.ConnectMethod.Account -> if (signedIn) SIGNED_IN else SIGNED_OUT
        com.wdtt.client.lite.ConnectMethod.CallLink -> if (signedIn) SIGNED_IN_LINK else SIGNED_OUT_LINK
    }

    const val METHOD_TITLE = "Способ подключения"
    const val ACCOUNT_TITLE = "Аккаунт VK"
    const val METHOD_LOCKED = "Изменение способа подключения доступно после отключения."

    /** What each way of connecting does. */
    fun methodHint(method: com.wdtt.client.lite.ConnectMethod): String = when (method) {
        com.wdtt.client.lite.ConnectMethod.Teams ->
            "Приложение подключается через звонки VK Teams без аккаунта VK и ссылки на звонок.\n" +
                "Если VK Teams недоступен, приложение подключается через аккаунт VK при выполненном входе."
        com.wdtt.client.lite.ConnectMethod.Account -> "Приложение подключается через звонки аккаунта VK."
        com.wdtt.client.lite.ConnectMethod.CallLink -> LINK_MODE_ON
    }

    const val PREPARING = "Подготовка звонков…"
    const val READY = "Звонки VK готовы."
    fun notPrepared(error: Throwable): String {
        val reason = error.message?.trim().orEmpty()
        return if (reason.isEmpty()) "Звонки VK не созданы." else "Звонки VK не созданы.\n$reason"
    }

    const val LINK_MODE_ON = "Приложение подключается по ссылке на звонок без входа в аккаунт VK.\nVK может отклонять такие подключения."
    const val SIGN_IN = "Войти через VK"
    const val SIGN_OUT = "Выйти из аккаунта"
    const val SIGN_OUT_TITLE = "Выйти из аккаунта VK?"
    const val SIGN_OUT_BODY = "Сессия будет удалена с этого устройства.\nДля подключения потребуется повторный вход."
    const val CREATE_LINK = "Создать ссылку через VK"
    const val CREATE_NEW_LINK = "Создать новую ссылку через VK"
    const val CREATING = "Создание ссылки…"
    const val CREATED = "Ссылка на звонок создана."
    const val RECREATE_TITLE = "Пересоздавать ссылку на звонок"
    const val RECREATE_ON = "Если ссылка на звонок перестанет работать, приложение создаст новую и подключится повторно."
    const val RECREATE_OFF = "Если ссылка на звонок перестанет работать, подключение будет остановлено."
    const val LOGIN_CANCELLED = "Вход не выполнен."
    const val DEFAULT_TITLE = "Ссылка на звонок по умолчанию"
    const val DEFAULT_HINT = "Ссылка используется для профилей, в которых ссылка на звонок не указана.\nСсылка, указанная в профиле, имеет приоритет."
    const val USING_DEFAULT = "Используется ссылка из настроек."

    /** VK refused: the reason in plain words on the next line. */
    fun notCreated(error: Throwable): String {
        val reason = error.message?.trim().orEmpty()
        return if (reason.isEmpty()) "Ссылка на звонок не создана." else "Ссылка на звонок не создана.\n$reason"
    }
}
