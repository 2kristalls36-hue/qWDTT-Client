package com.wdtt.client.ui.home

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wdtt.client.hasCallPermission
import com.wdtt.client.supportsPhoneCalls
import com.wdtt.client.lite.LiteSettings
import com.wdtt.client.ui.components.surface.ArdttConfirmDialog
import kotlinx.coroutines.launch

internal object CallRecoveryText {
    const val GUIDE = "Связь после звонка"
    const val REQUEST = "Запросить доступ"
    const val SKIP = "Продолжить без доступа"
    const val TITLE = "Точное определение звонков"
    const val DEFAULT = "Сейчас звонки определяются по режиму звука. Некоторые звонки можно пропустить."
    const val ENABLED = "После звонка приложение проверяет и при необходимости восстанавливает VPN."
    const val WHY = "Зачем нужен доступ к телефону?"
    const val WHY_CALLS = "Во время звонка мобильный интернет может прерваться. С разрешением «Телефон» Android сообщит приложению, когда разговор закончится. Приложение проверит связь и при необходимости восстановит её."
    const val PRIVACY = "Приложение использует только состояние звонка. Оно не читает номера и журнал звонков, не использует микрофон."
    const val FALLBACK = "Без разрешения проверка тоже работает, но по режиму звука приложение может пропустить звонок."
    const val EXPLANATION = WHY_CALLS + "\n\n" + PRIVACY + "\n\n" + FALLBACK
    const val DENIED = "Приложение продолжит определять звонки по режиму звука. Разрешение «Телефон» можно выдать позже в настройках Android."
}

@Composable
internal fun hasPhoneCalls(): Boolean {
    val context = LocalContext.current
    return remember(context) { supportsPhoneCalls(context) }
}

/** The system picker opens only on an explicit tap, including the tutorial. */
@Composable
internal fun rememberEnablePreciseCalls(lite: LiteSettings, onResult: (Boolean) -> Unit): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val result by rememberUpdatedState(onResult)
    var waiting by rememberSaveable { mutableStateOf(false) }
    fun finish(allowed: Boolean) {
        val granted = allowed && hasCallPermission(context)
        scope.launch {
            lite.savePreciseCallDetection(granted)
            waiting = false
            result(granted)
        }
    }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        recordPermissionResult(context, Manifest.permission.READ_PHONE_STATE, it)
        finish(it)
    }
    var settingsOpened by rememberSaveable { mutableStateOf(false) }
    var showGuide by rememberSaveable { mutableStateOf(false) }
    if (showGuide) SettingsGuide(AccessGuide.Phone, { showGuide = false }) {
        settingsOpened = true
        openAppAccess(context)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (settingsOpened) {
            settingsOpened = false
            finish(hasCallPermission(context))
        }
    }
    return {
        if (!waiting) {
            when (runtimeAccess(context, Manifest.permission.READ_PHONE_STATE)) {
                AccessState.Allowed -> finish(true)
                AccessState.Blocked -> showGuide = true
                else -> {
                    waiting = true
                    request.launch(Manifest.permission.READ_PHONE_STATE)
                }
            }
        }
    }
}

@Composable
internal fun CallRecoverySetting(lite: LiteSettings) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val precise by lite.preciseCallDetection.collectAsStateWithLifecycle(false)
    var granted by remember { mutableStateOf(hasCallPermission(context)) }
    var explain by rememberSaveable { mutableStateOf(false) }
    var denied by rememberSaveable { mutableStateOf(false) }

    val enablePrecise = rememberEnablePreciseCalls(lite) { allowed ->
        granted = allowed
        denied = !allowed
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        granted = hasCallPermission(context)
        if (granted) denied = false
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SwitchLine(CallRecoveryText.TITLE, checked = precise && granted) { enable ->
            when {
                !enable -> scope.launch { lite.savePreciseCallDetection(false) }
                granted || runtimeAccess(context, Manifest.permission.READ_PHONE_STATE) == AccessState.Blocked -> enablePrecise()
                else -> explain = true
            }
        }
        Hint(when {
            precise && granted -> CallRecoveryText.ENABLED
            denied -> CallRecoveryText.DENIED
            else -> CallRecoveryText.DEFAULT
        })
    }
    if (explain) {
        ArdttConfirmDialog(
            title = CallRecoveryText.WHY,
            body = CallRecoveryText.EXPLANATION,
            confirmText = if (granted) "Включить" else "Продолжить",
            dismissText = "Оставить как есть",
            destructive = false,
            onConfirm = {
                explain = false
                enablePrecise()
            },
            onDismiss = { explain = false },
        )
    }
}
