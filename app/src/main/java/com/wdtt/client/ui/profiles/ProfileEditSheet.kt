package com.wdtt.client.ui.profiles

import android.widget.Toast
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wdtt.client.ConnectionProfile
import com.wdtt.client.PeerAddress
import com.wdtt.client.ProfilesStore
import com.wdtt.client.SettingsStore
import com.wdtt.client.TunnelManager
import com.wdtt.client.ui.components.control.ArdttButton
import com.wdtt.client.ui.components.control.ArdttTextField
import com.wdtt.client.ui.components.surface.ArdttBottomSheet
import com.wdtt.client.ui.home.ToneColors
import kotlinx.coroutines.launch

/**
 * Changing a profile by hand: its name and the server address (when the server moved to
 * another address). The connection password is not shown and not changed here.
 */
@Composable
fun ProfileEditSheet(profile: ConnectionProfile, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = com.wdtt.client.ui.motion.LocalAppHaptics.current
    val store = remember { ProfilesStore(context) }
    val running by TunnelManager.running.collectAsStateWithLifecycle()
    val activeId by remember { SettingsStore(context).currentProfileId }.collectAsStateWithLifecycle("")
    val fromSubscription by produceState(false, profile.groupId) { value = store.isSubscriptionGroup(profile.groupId) }
    var name by remember(profile.id) { mutableStateOf(profile.name) }
    var address by remember(profile.id) { mutableStateOf(profile.peer) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val changed = name.trim() != profile.name.trim() || address.trim() != profile.peer.trim()

    fun save() {
        val peer = address.trim()
        if (!PeerAddress.isValidInput(peer)) {
            error = "Адрес не распознан."
            haptics.perform(com.wdtt.client.ui.motion.Haptic.Reject)
            return
        }
        busy = true
        scope.launch {
            val moved = peer != profile.peer.trim()
            store.saveProfile(profile.copy(name = name.trim().ifBlank { profile.name }, peer = peer))
            // The active profile: the connection takes the new address (at the next connection).
            if (profile.id == activeId) store.applyProfile(context, profile.id)
            haptics.perform(com.wdtt.client.ui.motion.Haptic.Confirm)
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                Toast.makeText(context, "Профиль сохранён.", Toast.LENGTH_SHORT).show()
            }
            busy = false
            // Another server: its subscription is asked anew (outlives this sheet).
            if (moved) {
                val app = context.applicationContext
                kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                    runCatching { com.wdtt.client.lite.TunnelActions.refreshSubscription(app, profile.id) }
                }
            }
            onDismiss()
        }
    }

    ArdttBottomSheet(onDismissRequest = onDismiss, modifier = Modifier.padding(horizontal = 20.dp)) {
        Text("Изменение профиля", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
        ArdttTextField(
            value = name,
            onValueChange = { name = it.replace("\n", "") },
            label = "Название",
            modifier = Modifier.fillMaxWidth(),
        )
        ArdttTextField(
            value = address,
            onValueChange = { address = it.filter { c -> c != '\n' && c != '\r' }; error = null },
            label = "Адрес сервера",
            placeholder = "203.0.113.10",
            supportingText = error,
            isError = error != null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done, autoCorrectEnabled = false),
            modifier = Modifier.fillMaxWidth(),
        )
        if (running && profile.id == activeId) {
            Text(
                "Изменения применяются при следующем подключении.",
                style = MaterialTheme.typography.bodySmall,
                color = com.wdtt.client.ui.theme.mainColor(),
            )
        }
        if (fromSubscription) {
            Text(
                "Профиль получен из подписки.\nПри обновлении подписки изменения будут заменены.",
                style = MaterialTheme.typography.bodySmall,
                color = ToneColors.Warn,
            )
        }
        ArdttButton(
            text = "Сохранить",
            busy = busy,
            enabled = changed && !busy && address.isNotBlank(),
            onClick = { save() },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
