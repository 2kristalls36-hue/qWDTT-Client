package com.wdtt.client.ui.profiles

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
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

/**
 * The signed-in VK account: the photo (or initials on the neon of the app icon), the first and last
 * name, the ID below. The user sees which account the calls are made in.
 */
@Composable
fun VkAccountRow(profile: com.wdtt.client.VkAccountProfile.Profile, modifier: androidx.compose.ui.Modifier = androidx.compose.ui.Modifier) {
    androidx.compose.foundation.layout.Row(
        modifier.semantics(mergeDescendants = true) {},
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
    ) {
        androidx.compose.foundation.layout.Box(
            androidx.compose.ui.Modifier
                .size(40.dp)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .background(androidx.compose.ui.graphics.Brush.linearGradient(com.wdtt.client.ui.theme.Brand.IconNeon)),
            contentAlignment = androidx.compose.ui.Alignment.Center,
        ) {
            androidx.compose.material3.Text(
                profile.initials.ifBlank { "VK" },
                style = androidx.compose.material3.MaterialTheme.typography.titleSmall.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
                color = androidx.compose.ui.graphics.Color.White,
            )
            // The photo over the initials, faded in once read; none saved — the initials stay.
            val context = androidx.compose.ui.platform.LocalContext.current
            val photo by androidx.compose.runtime.produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, profile.photo) {
                value = if (profile.photo.isBlank()) null else com.wdtt.client.VkAvatar.load(context)
            }
            val shown by androidx.compose.animation.core.animateFloatAsState(
                if (photo != null) 1f else 0f,
                androidx.compose.animation.core.tween(220),
                label = "vk photo",
            )
            photo?.let {
                androidx.compose.foundation.Image(
                    it,
                    contentDescription = null,
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = androidx.compose.ui.Modifier.matchParentSize().graphicsLayer { alpha = shown },
                )
            }
        }
        androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.weight(1f)) {
            if (profile.name.isNotBlank()) {
                androidx.compose.material3.Text(
                    profile.name,
                    style = androidx.compose.material3.MaterialTheme.typography.bodyLarge.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
                    color = androidx.compose.material3.MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
            }
            androidx.compose.material3.Text(
                VkAccountText.profileId(profile.id),
                style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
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

    const val PROFILE_LOADING = "Определение аккаунта…"
    const val PROFILE_UNKNOWN = "Аккаунт не определён."
    fun profileId(id: Long) = "ID $id"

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
