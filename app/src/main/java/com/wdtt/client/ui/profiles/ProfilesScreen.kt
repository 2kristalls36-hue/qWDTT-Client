package com.wdtt.client.ui.profiles

import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import com.wdtt.client.ui.festive.frost
import com.wdtt.client.ui.festive.snowCap
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.wdtt.client.ui.components.layout.ArdttBottomAccessory
import com.wdtt.client.ui.motion.hapticClick
import com.wdtt.client.ui.motion.Haptic
import com.wdtt.client.ui.theme.liteCard
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wdtt.client.ConnectionProfile
import com.wdtt.client.MainActivity
import com.wdtt.client.PeerAddress
import com.wdtt.client.ProfilesStore
import com.wdtt.client.SettingsStore
import com.wdtt.client.TunnelManager
import com.wdtt.client.lite.LiteSettings
import com.wdtt.client.lite.ParsedImport
import com.wdtt.client.lite.ProfileImport
import com.wdtt.client.lite.SubscriptionText
import com.wdtt.client.lite.SubscriptionTone
import com.wdtt.client.ui.components.control.ArdttButton
import com.wdtt.client.ui.components.control.ArdttButtonSize
import com.wdtt.client.ui.components.control.ArdttButtonVariant
import com.wdtt.client.ui.components.control.ArdttTextField
import com.wdtt.client.ui.components.layout.ArdttBottomChrome
import com.wdtt.client.ui.components.layout.ArdttPageHeader
import com.wdtt.client.ui.components.surface.ArdttBottomSheet
import com.wdtt.client.ui.components.surface.crescentLight
import com.wdtt.client.ui.components.surface.lightCard
import com.wdtt.client.ui.components.surface.ArdttDialog
import com.wdtt.client.ui.components.surface.ArdttDialogAction
import com.wdtt.client.ui.home.PingColors
import com.wdtt.client.ui.home.ToneColors
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Composable
fun ProfilesScreen(settingsStore: SettingsStore) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { ProfilesStore(context) }
    val storedProfiles by store.profiles.collectAsStateWithLifecycle(emptyList())
    val profiles = remember(storedProfiles) { storedProfiles.sortedByDescending { it.pinned } }
    val activeId by settingsStore.currentProfileId.collectAsStateWithLifecycle("")
    val running by TunnelManager.running.collectAsStateWithLifecycle()
    val ping by TunnelManager.pingMs.collectAsStateWithLifecycle()

    var addOpen by remember { mutableStateOf(false) }
    var guideOpen by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    // Without a profile the first question is how to connect at all.
    if (guideOpen) com.wdtt.client.ui.home.UserGuideSheet(
        if (profiles.isEmpty()) com.wdtt.client.ui.home.UserGuide.Start else com.wdtt.client.ui.home.UserGuide.Profiles,
    ) { guideOpen = false }
    var subscriptionInput by remember { mutableStateOf<String?>(null) }
    var callLinkOffered by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<ParsedImport?>(null) }
    // Where [pending] comes from, when it is a subscription.
    var pendingSubscription by remember { mutableStateOf<com.wdtt.client.LoadedSubscription?>(null) }
    var detailsId by remember { mutableStateOf<String?>(null) }
    val details = profiles.firstOrNull { it.id == detailsId }
    var deleting by remember { mutableStateOf<ConnectionProfile?>(null) }

    val haptics = com.wdtt.client.ui.motion.LocalAppHaptics.current
    fun use(id: String) {
        haptics.perform(Haptic.Click)
        com.wdtt.client.lite.TunnelActions.useProfile(context, context as? MainActivity, id) { problem ->
            Toast.makeText(context, com.wdtt.client.lite.TunnelActions.problemText(problem), Toast.LENGTH_LONG).show()
        }
    }

    fun offer(text: String?, emptyMessage: String) {
        val parsed = text?.let { ProfileImport.parse(it) }
        when {
            parsed != null -> { pendingSubscription = null; pending = parsed }
            text != null && ProfileImport.isCallLink(text) -> callLinkOffered = true
            text != null && ProfileImport.looksLikeSubscriptionUrl(text) -> subscriptionInput = text.trim()
            else -> Toast.makeText(context, emptyMessage, Toast.LENGTH_SHORT).show()
        }
    }

    // Links and files opened from other apps land here.
    val incoming by MainActivity.pendingFileUri
    LaunchedEffect(incoming) {
        val uri = incoming ?: return@LaunchedEffect
        MainActivity.pendingFileUri.value = null
        offer(ProfileImport.readUri(context, uri), "Файл не содержит профиля.")
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch { offer(ProfileImport.readUri(context, uri), "Файл не содержит профиля.") }
    }

    val shown = com.wdtt.client.ui.motion.LocalScreenShown.current
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val screenGlass = com.wdtt.client.ui.components.surface.rememberScreenGlass()
    com.wdtt.client.ui.components.layout.GlassHeaderPage(
        title = "Профили",
        listState = listState.takeIf { profiles.isNotEmpty() },
        backdrop = screenGlass,
        actions = {
            ArdttButton(
                icon = Icons.AutoMirrored.Outlined.HelpOutline,
                contentDescription = "Как работать с профилями",
                variant = ArdttButtonVariant.Icon,
                onClick = hapticClick { guideOpen = true },
            )
        },
        overlay = {
            // Where «Обход» has its search field: the bottom edge stays put between tabs.
            androidx.compose.runtime.CompositionLocalProvider(com.wdtt.client.ui.components.surface.LocalGlassBackdrop provides screenGlass) {
                ArdttBottomAccessory {
                    com.wdtt.client.ui.components.control.ArdttBarButton(
                        text = "Добавить профиль",
                        icon = Icons.Outlined.Add,
                        onClick = hapticClick { addOpen = true },
                    )
                }
            }
        },
    ) { top ->
        if (profiles.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(top = top, bottom = ArdttBottomChrome.scrollContentPadding(extra = 0.dp))) { EmptyProfiles() }
        } else {
            val order = rememberProfileOrder(listState, top, ArdttBottomChrome.scrollContentPadding(extra = 0.dp)) { ids ->
                scope.launch { store.reorderProfiles(ids) }
            }
            LaunchedEffect(profiles) { order.stored(profiles) }
            LazyColumn(
                state = listState,
                // The whole screen, however few the rows: a lifted one is cut off at the edge of the list.
                modifier = Modifier.fillMaxSize(),
                // The last profile can pass under the add button.
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = top + 4.dp, bottom = ArdttBottomChrome.scrollContentPadding(extra = 12.dp)),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(order.arranged(profiles), key = { it.id }) { p ->
                    val raised = order.raised(p.id)
                    val lift by androidx.compose.animation.core.animateFloatAsState(if (order.held == p.id) 1.02f else 1f, label = "lift")
                    Box(
                        Modifier
                            .zIndex(if (raised) 1f else 0f)
                            .animateItem(
                                fadeInSpec = androidx.compose.animation.core.tween(240),
                                // The lifted one goes with the finger.
                                placementSpec = if (raised) null else androidx.compose.animation.core.spring(
                                    stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow,
                                    visibilityThreshold = androidx.compose.ui.unit.IntOffset(1, 1),
                                ),
                                fadeOutSpec = androidx.compose.animation.core.tween(160),
                            )
                            .graphicsLayer { translationY = order.shift(p.id); scaleX = lift; scaleY = lift }
                            .then(if (profiles.size > 1) Modifier.movable(order, p.id) else Modifier)
                            .semantics {
                                if (profiles.size > 1) customActions = listOf(
                                    CustomAccessibilityAction("Переместить выше") { order.step(p.id, -1) },
                                    CustomAccessibilityAction("Переместить ниже") { order.step(p.id, 1) },
                                )
                            },
                    ) {
                        // Not through the tunnel: each server measured directly while the list is in view.
                        val direct = com.wdtt.client.lite.rememberServerPing(
                            PeerAddress.host(p.peer),
                            active = shown && !(running && p.id == activeId),
                            periodMs = 30_000L,
                        )
                        ProfileRow(
                            profile = p,
                            active = p.id == activeId,
                            ping = pingShown(if (running && p.id == activeId) ping else 0L, direct).first,
                            // Let go without moving: that was a hold, not a tap.
                            onClick = {
                                if (order.held == null) {
                                    haptics.perform(Haptic.Click)
                                    detailsId = p.id
                                }
                            },
                            lifted = order.raised(p.id),
                        )
                    }
                }
            }
        }
    }

    if (addOpen) {
        ArdttBottomSheet(onDismissRequest = { addOpen = false }, modifier = Modifier.padding(horizontal = 20.dp)) {
            Text("Добавить профиль", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
            AddOption(Icons.Outlined.QrCodeScanner, "Сканировать QR-код") {
                addOpen = false
                scanQr(context) { offer(it, "QR-код не содержит профиля.") }
            }
            AddOption(Icons.Outlined.ContentPaste, "Вставить из буфера обмена") {
                addOpen = false
                offer(readClipboard(context), "В буфере обмена нет профиля.")
            }
            AddOption(Icons.Outlined.FolderOpen, "Открыть файл") {
                addOpen = false
                runCatching { filePicker.launch(arrayOf("*/*")) }.onFailure {
                    Toast.makeText(context, "Выбор файла недоступен на этом устройстве.", Toast.LENGTH_LONG).show()
                }
            }
            AddOption(Icons.Outlined.Link, "Добавить подписку по ссылке") {
                addOpen = false
                subscriptionInput = ""
            }
        }
    }

    subscriptionInput?.let { initial ->
        var url by remember(initial) { mutableStateOf(initial) }
        var busy by remember { mutableStateOf(false) }
        ArdttDialog(
            title = "Подписка",
            onDismissRequest = { if (!busy) subscriptionInput = null },
            confirmAction = ArdttDialogAction("Загрузить", enabled = url.isNotBlank() && !busy, onClick = {
                if (ProfileImport.isCallLink(url)) {
                    haptics.perform(Haptic.Reject)
                    subscriptionInput = null
                    callLinkOffered = true
                    return@ArdttDialogAction
                }
                busy = true
                scope.launch {
                    val result = store.loadSubscription(url)
                    busy = false
                    result.onSuccess {
                        haptics.perform(Haptic.Click)
                        // Its servers are checked like those of a link before anything is added.
                        subscriptionInput = null
                        pendingSubscription = it
                        pending = it.content
                    }.onFailure {
                        haptics.perform(Haptic.Reject)
                        Toast.makeText(context, (it as? com.wdtt.client.SubscriptionError)?.message ?: "Не удалось загрузить подписку.", Toast.LENGTH_LONG).show()
                    }
                }
            }),
            // While the subscription is being loaded it cannot be taken back: its card would open all the same.
            dismissAction = ArdttDialogAction("Отмена", enabled = !busy, onClick = { subscriptionInput = null }),
        ) {
            ArdttTextField(value = url, onValueChange = { url = it }, label = "Ссылка на подписку", placeholder = "https://…", enabled = !busy)
        }
    }

    if (callLinkOffered) {
        // A dialog and not a toast: a toast ends after two lines, and this says what to do instead.
        ArdttDialog(
            title = "Профиль не добавлен",
            onDismissRequest = { callLinkOffered = false },
            confirmAction = ArdttDialogAction("Закрыть", onClick = { callLinkOffered = false }),
        ) {
            Text(ProfileImport.CALL_LINK, style = MaterialTheme.typography.bodyMedium)
        }
    }

    pending?.let { parsed ->
        ImportPreviewSheet(
            parsed = parsed,
            onDismiss = { pending = null },
            onAdd = { checks ->
                scope.launch {
                    val single = parsed.profiles.singleOrNull()
                    val subscription = pendingSubscription
                    // The server answers go to the ids the profiles are kept with.
                    val ids = when {
                        subscription != null -> store.addSubscription(subscription)
                        single != null -> { store.saveProfile(single); mapOf(single.id to single.id) }
                        else -> store.importProfiles(parsed.profiles)
                    }
                    // Keep what the server reported, so the profile shows its subscription right away.
                    val lite = LiteSettings(context)
                    checks.forEach { (id, c) ->
                        if (c is com.wdtt.client.lite.ProfileStatusClient.Check.Ok) lite.saveSubscription(ids[id] ?: id, c.info)
                    }
                    pending = null
                    ensureActive(context, settingsStore, store)
                    val added = when {
                        subscription != null -> "Подписка добавлена."
                        single != null -> "Профиль добавлен."
                        else -> "Профили добавлены."
                    }
                    haptics.perform(Haptic.Confirm)
                    Toast.makeText(context, added, Toast.LENGTH_SHORT).show()
                }
            },
        )
    }

    details?.let { p ->
        val isActive = p.id == activeId
        ProfileSheet(
            profile = p,
            isActive = isActive,
            ping = if (running && isActive) ping else 0L,
            onDismiss = { detailsId = null },
            onMakeActive = {
                use(p.id)
                detailsId = null
            },
            onDelete = { detailsId = null; deleting = p },
        )
    }

    deleting?.let { p ->
        val isActiveAndRunning = p.id == activeId && running
        ArdttDialog(
            title = "Удалить профиль?",
            onDismissRequest = { deleting = null },
            confirmAction = ArdttDialogAction("Удалить", destructive = true, enabled = !isActiveAndRunning, onClick = {
                scope.launch {
                    store.deleteProfile(p.id)
                    if (p.id == activeId) settingsStore.saveCurrentProfile("", "")
                    ensureActive(context, settingsStore, store)
                    haptics.perform(Haptic.Confirm)
                    deleting = null
                }
            }),
            dismissAction = ArdttDialogAction("Отмена", onClick = { deleting = null }),
        ) {
            Text(
                if (isActiveAndRunning) "Профиль используется. Удаление доступно после отключения."
                else "«${p.name.ifBlank { "Профиль" }}» будет удалён с устройства.",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

/** With no active profile, the first one becomes active, so «Подключиться» works right away. */
private suspend fun ensureActive(context: Context, settings: SettingsStore, store: ProfilesStore) {
    val current = settings.currentProfileId.first()
    if (current.isNotBlank() && store.getProfileOnce(current) != null) return
    store.profiles.first().firstOrNull()?.let { store.applyProfile(context, it.id) }
}

private fun readClipboard(context: Context): String? = try {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
} catch (_: Exception) {
    null
}

private fun scanQr(context: Context, onText: (String?) -> Unit) {
    val activity = MainActivity.currentActivity ?: return
    try {
        com.google.mlkit.vision.codescanner.GmsBarcodeScanning.getClient(activity)
            .startScan()
            .addOnSuccessListener { onText(it.rawValue) }
            .addOnFailureListener { /* cancelled or not available */ }
    } catch (_: Exception) {
        Toast.makeText(context, "Сканер QR-кодов недоступен на этом устройстве.", Toast.LENGTH_LONG).show()
    }
}

@Composable
internal fun ProfileRow(profile: ConnectionProfile, active: Boolean, ping: Long, onClick: () -> Unit, lifted: Boolean = false) {
    val context = LocalContext.current
    val lite = remember { LiteSettings(context) }
    val sub by remember(profile.id) { lite.subscription(profile.id) }.collectAsState(null)
    val view = SubscriptionText.view(sub, LiteSettings.WARN_DAYS)
    val scheme = MaterialTheme.colorScheme
    val toneColor = when (view.tone) {
        SubscriptionTone.Warn -> ToneColors.Warn
        SubscriptionTone.Critical, SubscriptionTone.Expired -> ToneColors.Critical
        else -> scheme.onSurfaceVariant
    }
    val shape = com.wdtt.client.ui.components.layout.fitShape(20.dp)
    val simple = com.wdtt.client.ui.LocalSimpleMode.current
    Row(
        Modifier
            .fillMaxWidth()
            // Over the others: they do not show through it.
            .then(if (lifted) Modifier.shadow(6.dp, shape).background(scheme.surfaceContainerLowest, shape) else Modifier)
            .snowCap(com.wdtt.client.ui.components.layout.fitRadius(20.dp), seed = 5)
            // The active one: a crescent of light from behind its left edge, past the card.
            .then(
                if (simple) Modifier.liteCard(shape) else Modifier.lightCard(shape)
                    .then(if (active) Modifier.crescentLight(com.wdtt.client.ui.components.layout.fitRadius(20.dp)) else Modifier)
                    .clip(shape),
            )
            .frost(seed = 5, strength = 0.5f)
            .clickable(role = Role.Button, onClickLabel = "Открыть сведения о профиле", onClick = onClick)
            .padding(horizontal = if (simple) 16.dp else 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (profile.symbol != 0 || profile.pinned) ProfileMark(profile)
        else if (simple) Box(
            Modifier
                .size(12.dp)
                .background(PingColors.of(ping) ?: if (active) scheme.primary else scheme.outline.copy(alpha = 0.3f), CircleShape),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                profile.name.ifBlank { "Профиль" },
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                // The answer of the server, once measured, stands by its address.
                val quality = PingColors.of(ping)
                if ((!simple || profile.symbol != 0 || profile.pinned) && quality != null) Box(Modifier.size(7.dp).background(quality, CircleShape))
                Text(
                    PeerAddress.host(profile.peer),
                    style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            if (active) Text("Активный", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = com.wdtt.client.ui.theme.mainColor())
            if (sub != null) Text(view.short, style = MaterialTheme.typography.labelMedium, color = toneColor)
        }
    }
}

@Composable
private fun AddOption(icon: ImageVector, text: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(role = Role.Button, onClick = hapticClick(onClick))
            .padding(horizontal = 16.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(icon, contentDescription = null, tint = com.wdtt.client.ui.theme.mainColor())
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun EmptyProfiles() {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text("Профилей нет", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
        Spacer(Modifier.height(8.dp))
        Text(
            "Профиль добавляется по ссылке, QR-коду, файлу или подписке.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}
