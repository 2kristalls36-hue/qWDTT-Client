package com.wdtt.client.ui.home

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wdtt.client.lite.LiteSettings
import com.wdtt.client.lite.TrustedWifi
import com.wdtt.client.ui.components.control.ArdttButton
import com.wdtt.client.ui.components.control.ArdttButtonVariant
import com.wdtt.client.ui.motion.hapticClick
import kotlinx.coroutines.launch

private enum class WifiRequest { Enable, AddNetwork, Background }

/**
 * «Пауза в доверенных сетях Wi‑Fi»: the switch, the list of networks and adding the
 * current one. Only the network the device is on can be added: its name is read from
 * the system, which needs access to location (and, for the background, «all the time»).
 */
@Composable
internal fun TrustedWifiSettings(lite: LiteSettings) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val enabled by lite.trustedWifi.collectAsStateWithLifecycle(false)
    val ssids by lite.trustedSsids.collectAsStateWithLifecycle(emptySet())
    var wifi by remember { mutableStateOf(TrustedWifi.read(context, requireBackground = false)) }
    var background by remember { mutableStateOf(TrustedWifi.hasBackgroundPermission(context)) }
    fun refresh() {
        wifi = TrustedWifi.read(context, requireBackground = false)
        background = TrustedWifi.hasBackgroundPermission(context)
    }

    // Back from the system settings or from another network: read again.
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) refresh() }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(enabled, ssids) { refresh() }
    // Wi‑Fi coming, going or changing while the screen stays open (the settings are made at
    // the start, often before Wi‑Fi is back after sleep): read again.
    DisposableEffect(Unit) {
        val cm = context.applicationContext.getSystemService(android.net.ConnectivityManager::class.java)
        val main = androidx.core.content.ContextCompat.getMainExecutor(context)
        val callback = object : android.net.ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: android.net.Network) = main.execute { refresh() }
            override fun onLost(network: android.net.Network) = main.execute { refresh() }
            // Changes with the signal too: only while the name is not known yet.
            override fun onCapabilitiesChanged(network: android.net.Network, caps: android.net.NetworkCapabilities) =
                main.execute { if (!wifi.ssidKnown) refresh() }
        }
        val request = android.net.NetworkRequest.Builder()
            .addTransportType(android.net.NetworkCapabilities.TRANSPORT_WIFI)
            .build()
        val registered = cm != null && runCatching { cm.registerNetworkCallback(request, callback) }.isSuccess
        onDispose { if (registered) runCatching { cm?.unregisterNetworkCallback(callback) } }
    }

    var explanation by rememberSaveable { mutableStateOf<WifiRequest?>(null) }
    var pending by rememberSaveable { mutableStateOf<WifiRequest?>(null) }

    fun addCurrent() {
        val now = TrustedWifi.read(context, requireBackground = false)
        wifi = now
        if (now.ssidKnown) scope.launch { lite.addTrustedSsid(now.ssid) }
    }

    fun finishAccess() {
        refresh()
        val action = pending
        pending = null
        if (wifiLocationAccess(context) == AccessState.Allowed) {
            when (action) {
                WifiRequest.Enable -> scope.launch { lite.saveTrustedWifi(true) }
                WifiRequest.AddNetwork -> addCurrent()
                else -> Unit
            }
        }
    }

    val settings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { finishAccess() }
    val backgroundLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        recordPermissionResult(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION, it)
        finishAccess()
    }
    val locationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        grants.forEach { (permission, granted) -> recordPermissionResult(context, permission, granted) }
        finishAccess()
    }

    // Background permission is requested separately, never as a follow-up prompt.
    fun askAccess(action: WifiRequest) {
        if (action == WifiRequest.Background || wifiLocationAccess(context) != AccessState.Allowed) {
            explanation = action
        } else if (action == WifiRequest.AddNetwork) addCurrent()
        else scope.launch { lite.saveTrustedWifi(true) }
    }
    explanation?.let { action ->
        val backgroundOnly = action == WifiRequest.Background
        val requestBackground = backgroundOnly && Build.VERSION.SDK_INT == 29 &&
            runtimeAccess(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION) != AccessState.Blocked
        val guide = when {
            requestBackground -> null
            backgroundOnly -> AccessGuide.Background
            wifiLocationAccess(context) in setOf(AccessState.Blocked, AccessState.Partial) -> AccessGuide.Location
            else -> null
        }
        if (guide != null) {
            SettingsGuide(guide, { explanation = null }) {
                pending = action
                runCatching { settings.launch(appAccessIntent(context)) }.onFailure {
                    pending = null
                    openAppAccess(context)
                }
            }
        } else {
            PermissionExplanation(
                if (backgroundOnly) "Геолокация в фоне" else "Геолокация для Wi-Fi",
                if (backgroundOnly) BACKGROUND_WHY else WIFI_WHY,
                { explanation = null },
            ) {
                pending = action
                if (requestBackground) backgroundLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                else locationLauncher.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SwitchLine(wifiTarget.title, enabled) { on ->
            if (on) askAccess(WifiRequest.Enable) else scope.launch { lite.saveTrustedWifi(false) }
        }
        Hint(
            if (enabled) "Приложение приостанавливает подключение в доверенных сетях Wi‑Fi.\nПосле выхода из сети подключение восстанавливается."
            else "Приложение не приостанавливает подключение в сетях Wi‑Fi."
        )
    }
    AnimatedVisibility(enabled) {
        Column(Modifier.animateContentSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (ssids.isEmpty()) {
                Hint("Доверенные сети не добавлены.")
            }
            ssids.sortedBy { it.lowercase() }.forEach { ssid ->
                TrustedNetworkRow(ssid, current = wifi.ssidKnown && wifi.ssid.equals(ssid, ignoreCase = true)) {
                    scope.launch { lite.removeTrustedSsid(ssid) }
                }
            }
            accessNote(wifi, background)?.let { Hint(it) }
            val already = wifi.ssidKnown && TrustedWifi.isTrusted(wifi.ssid, ssids)
            ArdttButton(
                text = if (wifi.ssidKnown) "Добавить текущую сеть «${wifi.ssid}»" else "Добавить текущую сеть",
                variant = ArdttButtonVariant.Tonal,
                enabled = wifi.connected && !already,
                onClick = hapticClick { askAccess(WifiRequest.AddNetwork) },
                modifier = Modifier.fillMaxWidth(),
            )
            if (!background && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && wifiLocationAccess(context) == AccessState.Allowed) {
                ArdttButton(
                    text = "Доступ к геолокации в фоновом режиме",
                    variant = ArdttButtonVariant.Tonal,
                    onClick = hapticClick { askAccess(WifiRequest.Background) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/** Why the current network cannot be read or added; null when nothing to say. */
internal fun accessNote(wifi: TrustedWifi.WifiState, background: Boolean): String? = when {
    !wifi.connected -> "Устройство не подключено к Wi‑Fi."
    wifi.problem == TrustedWifi.AccessProblem.Permission -> "Для определения сети Wi‑Fi требуется доступ к геолокации."
    wifi.problem == TrustedWifi.AccessProblem.LocationOff -> "Сеть Wi‑Fi не определяется: геолокация выключена."
    !wifi.ssidKnown -> "Имя сети Wi‑Fi недоступно."
    !background -> "Без доступа к геолокации в фоновом режиме сеть определяется только при открытом приложении."
    else -> null
}

@Composable
internal fun TrustedNetworkRow(ssid: String, current: Boolean, onRemove: () -> Unit) {
    val haptics = com.wdtt.client.ui.motion.LocalAppHaptics.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.7f))
            .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            Icons.Rounded.Wifi,
            contentDescription = null,
            tint = if (current) com.wdtt.client.ui.theme.mainColor() else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(ssid, style = MaterialTheme.typography.bodyMedium)
            if (current) {
                Text("Текущая сеть", style = MaterialTheme.typography.bodySmall, color = com.wdtt.client.ui.theme.mainColor())
            }
        }
        Icon(
            Icons.Rounded.Close,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .clickable {
                    haptics.perform(com.wdtt.client.ui.motion.Haptic.Click)
                    onRemove()
                }
                .semantics { contentDescription = "Удалить сеть «$ssid»" }
                .padding(14.dp),
        )
    }
}
