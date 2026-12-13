package com.wdtt.client.ui.profiles

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlin.math.roundToInt
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wdtt.client.ConnectionProfile
import com.wdtt.client.PeerAddress
import com.wdtt.client.lite.LiteSettings
import com.wdtt.client.lite.SubscriptionText
import com.wdtt.client.lite.SubscriptionTone
import com.wdtt.client.lite.TunnelActions
import com.wdtt.client.ui.components.control.ArdttButton
import com.wdtt.client.ui.components.control.ArdttButtonVariant
import com.wdtt.client.ui.components.control.ArdttChoiceChip
import com.wdtt.client.ui.components.control.ArdttTextField
import com.wdtt.client.ui.components.surface.ArdttBottomSheet
import com.wdtt.client.ui.home.PingColors
import com.wdtt.client.ui.home.ToneColors
import kotlinx.coroutines.launch

/**
 * Profile details: subscription end, expiry warning setting, server facts.
 * A standard bottom sheet: closes by swiping down, tapping outside or the system back.
 */
@Composable
fun ProfileSheet(
    profile: ConnectionProfile,
    isActive: Boolean,
    ping: Long,
    onDismiss: () -> Unit,
    onOtherProfiles: (() -> Unit)? = null,
    onMakeActive: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lite = remember { LiteSettings(context) }
    val sub by remember(profile.id) { lite.subscription(profile.id) }.collectAsState(null)
    val warnDays by lite.warnDays.collectAsStateWithLifecycle(LiteSettings.DEFAULT_WARN_DAYS)
    val view = SubscriptionText.view(sub, warnDays)

    LaunchedEffect(profile.id) { TunnelActions.refreshSubscription(context, profile.id) }
    var transferOpen by remember { mutableStateOf(false) }
    if (transferOpen) {
        TransferSheet(profile = profile, onDismiss = { transferOpen = false }, onFinished = onDismiss)
        return
    }
    var editOpen by remember { mutableStateOf(false) }
    if (editOpen) {
        ProfileEditSheet(profile = profile, onDismiss = { editOpen = false })
        return
    }

    ArdttBottomSheet(onDismissRequest = onDismiss, modifier = Modifier.padding(horizontal = 20.dp), maxHeightFraction = 0.82f) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                profile.name.ifBlank { "Профиль" },
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                modifier = Modifier.weight(1f, fill = false),
            )
            if (isActive) {
                Text(
                    "Активный",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }

        Block("Подписка") { SubscriptionFace(view) }

        // The profile's own call link matters only when connecting with a call link and no
        // VK account (off by default since VK closed anonymous joining).
        val linkMode by remember { com.wdtt.client.lite.LiteSettings(context).callLinkMode }.collectAsStateWithLifecycle(false)
        if (linkMode) {
        Block("Звонок VK") {
            var link by remember(profile.id, profile.vkHashes) { mutableStateOf(profile.vkHashes) }
            val saved = profile.vkHashes.isNotBlank()
            // The default link from the settings applies when the profile has none.
            val defaultLink by remember { com.wdtt.client.SettingsStore(context).globalVkHashes }.collectAsStateWithLifecycle("")
            val usesDefault = !saved && defaultLink.isNotBlank()
            Text(
                when {
                    saved -> "Ссылка указана."
                    usesDefault -> VkAccountText.USING_DEFAULT
                    else -> "Для подключения нужна ссылка на звонок VK."
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (saved || usesDefault) MaterialTheme.colorScheme.onSurfaceVariant else ToneColors.Critical,
            )
            // While the field is empty and not active, the default link shows in it
            // half-transparent as a preview; typing replaces it with the profile's own link.
            var focused by remember { mutableStateOf(false) }
            val preview = usesDefault && !focused && link.isEmpty()
            ArdttTextField(
                value = link,
                onValueChange = { link = it },
                placeholder = if (preview) defaultLink else "https://vk.com/call/join/…",
                placeholderColor = if (preview) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f) else null,
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { focused = it.isFocused },
            )
            if (link.trim() != profile.vkHashes.trim()) {
                ArdttButton(
                    text = "Сохранить",
                    onClick = { scope.launch { TunnelActions.saveCallLink(context, profile.id, link) } },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            // A new call made through the signed-in VK account.
            var vkSignedIn by rememberVkSignedIn()
            var creating by remember { mutableStateOf(false) }
            var vkNote by remember { mutableStateOf<String?>(null) }
            val haptics = com.wdtt.client.ui.motion.LocalAppHaptics.current
            ArdttButton(
                text = if (saved) VkAccountText.CREATE_NEW_LINK else VkAccountText.CREATE_LINK,
                variant = ArdttButtonVariant.Outlined,
                busy = creating,
                enabled = !creating,
                onClick = {
                    scope.launch {
                        creating = true
                        vkNote = VkAccountText.CREATING
                        if (!vkSignedIn) {
                            val activity = context as? android.app.Activity
                            val login = com.wdtt.client.vkauth.VkLoginActivity.login(activity ?: context)
                            vkSignedIn = com.wdtt.client.vkauth.VkSession.hasSessionCookie()
                            if (login.isFailure || !vkSignedIn) {
                                creating = false
                                vkNote = VkAccountText.LOGIN_CANCELLED
                                haptics.perform(com.wdtt.client.ui.motion.Haptic.Reject)
                                return@launch
                            }
                        }
                        val r = TunnelActions.createCallLink(context, profile.id)
                        creating = false
                        r.onSuccess {
                            vkNote = VkAccountText.CREATED
                            haptics.perform(com.wdtt.client.ui.motion.Haptic.Confirm)
                        }.onFailure {
                            vkNote = it.message ?: "Не удалось создать ссылку."
                            haptics.perform(com.wdtt.client.ui.motion.Haptic.Reject)
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            vkNote?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        }

        Block("Сервер") {
            InfoRow("Адрес", PeerAddress.host(profile.peer))
            // Without the tunnel to this server: measured directly (unreachable on networks
            // that let only listed services through).
            val running by com.wdtt.client.TunnelManager.running.collectAsStateWithLifecycle()
            val direct = com.wdtt.client.lite.rememberServerPing(PeerAddress.host(profile.peer), active = !(running && isActive))
            val shown = pingShown(ping, direct)
            InfoRow("Пинг", shown.second, PingColors.of(shown.first))
            InfoRow("Устройства", sub?.let { "${it.boundDevices} из ${it.maxDevices}" } ?: "нет данных")
        }

        ArdttButton(
            text = "Изменить профиль",
            onClick = { editOpen = true },
            modifier = Modifier.fillMaxWidth(),
        )

        ArdttButton(
            text = "Перенести на другое устройство",
            variant = ArdttButtonVariant.Outlined,
            icon = Icons.Rounded.Devices,
            onClick = { transferOpen = true },
            modifier = Modifier.fillMaxWidth(),
        )

        if (onMakeActive != null && !isActive) {
            ArdttButton(text = "Сделать активным", onClick = onMakeActive, modifier = Modifier.fillMaxWidth())
        }
        if (onDelete != null) {
            ArdttButton(
                text = "Удалить профиль",
                onClick = onDelete,
                variant = ArdttButtonVariant.Danger,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (onOtherProfiles != null) {
            TextButton(onClick = onOtherProfiles) {
                Text("Другие профили")
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, Modifier.padding(start = 6.dp).size(16.dp))
            }
        }
    }
}

@Composable
private fun Block(title: String?, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (title != null) {
            Text(
                title.uppercase(),
                style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.sp, fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.outline,
            )
        }
        content()
    }
}

/** The colour of the subscription's state: green while active, amber near the end, red at it. */
@Composable
private fun toneColor(tone: SubscriptionTone): Color = when (tone) {
    SubscriptionTone.Normal -> ActiveGreen
    SubscriptionTone.Warn -> ToneColors.Warn
    SubscriptionTone.Critical, SubscriptionTone.Expired -> ToneColors.Critical
    SubscriptionTone.Unknown -> MaterialTheme.colorScheme.outline
}

private val ActiveGreen = Color(0xFF22C55E)

/**
 * Days left as a large figure with the word beside it, the same span in months below, and
 * the last day as a calendar leaf on the right; the state sentence under a coloured dot.
 */
@Composable
internal fun SubscriptionFace(view: com.wdtt.client.lite.SubscriptionView, animate: Boolean = true) {
    val tone = toneColor(view.tone)
    // On opening, the calendar turns from today to the end date while the days are counted up
    // to the figure; once for each opening and end date (see CalendarFlip). Nothing turns
    // without a day ahead or with the system's animations off.
    val end = view.endDate
    val left = view.daysLeft
    val reduced = com.wdtt.client.ui.home.reducedMotion()
    val steps = remember(end, left) {
        if (end != null && left != null && left > 0) CalendarFlip.schedule(end.minusDays(left), end) else emptyList()
    }
    val play = animate && !reduced && steps.isNotEmpty() && end != null && left != null
    var shown by remember(end, left, play) { mutableStateOf(if (play && end != null && left != null) end.minusDays(left) else end) }
    var before by remember(end, left, play) { mutableStateOf<java.time.LocalDate?>(null) }
    val turn = remember(end, left, play) { androidx.compose.animation.core.Animatable(0f) }
    val haptics = com.wdtt.client.ui.motion.LocalAppHaptics.current
    if (play) {
        LaunchedEffect(end, left, play) {
            // One clock avoids accumulating frame rounding delays on short turns.
            var index = -1
            turn.animateTo(
                CalendarFlip.TOTAL_MS.toFloat(),
                tween(CalendarFlip.TOTAL_MS, easing = androidx.compose.animation.core.LinearEasing),
            ) {
                val current = steps.indexOfLast { it.startMs <= value }
                if (current != index) {
                    index = current
                    before = steps.getOrNull(index - 1)?.date ?: end!!.minusDays(left!!)
                    shown = steps[index].date
                    if (steps[index].shouldTick) haptics.perform(com.wdtt.client.ui.motion.Haptic.Tick)
                }
            }
            before = null
        }
    }
    val progress = if (before == null) 1f else {
        val step = steps.last { it.startMs <= turn.value }
        val fraction = (turn.value - step.startMs) / step.flipMs
        androidx.compose.animation.core.FastOutLinearInEasing.transform(fraction.coerceIn(0f, 1f))
    }
    // The count follows the leaf being turned, so the figure and the calendar stop together.
    val countedDays = if (play) shown?.let { CalendarFlip.countAt(end!!.minusDays(left!!), before, it, progress).toLong() } else left
    val figure = if (view.tone == SubscriptionTone.Normal) MaterialTheme.colorScheme.onSurface else tone
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (left != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        (countedDays ?: left).toString(),
                        style = MaterialTheme.typography.displayMedium.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-1).sp,
                            fontFeatureSettings = "tnum",
                        ),
                        color = figure,
                        modifier = Modifier.alignByBaseline(),
                    )
                    Text(
                        SubscriptionText.dayWord(countedDays ?: left),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.alignByBaseline(),
                    )
                }
            } else {
                Text(
                    view.short.replaceFirstChar { it.uppercase() },
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                    color = figure,
                )
            }
            if (view.period.isNotEmpty()) {
                Text(view.period, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        shown?.let { FlippingLeaf(it, before, progress, view.untilText, tone) }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(8.dp).background(tone, CircleShape))
        Text(view.hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Months shortened by the rules of Russian, without the dot on the leaf: «март» and «май» in full. */
internal val MONTHS = listOf("ЯНВ", "ФЕВР", "МАРТ", "АПР", "МАЙ", "ИЮН", "ИЮЛ", "АВГ", "СЕНТ", "ОКТ", "НОЯБ", "ДЕК")

/**
 * The leaf for [date]; while [before] is still turning away ([progress] 0 to 1) it hangs from
 * its top edge over the new one, swinging up, lifting and fading.
 */
@Composable
private fun FlippingLeaf(date: java.time.LocalDate, before: java.time.LocalDate?, progress: Float, said: String, band: Color) {
    Box(Modifier.size(width = 72.dp, height = 84.dp).clearAndSetSemantics { contentDescription = said }) {
        CalendarLeaf(date, band)
        if (before != null && progress < 1f) {
            val lift = with(androidx.compose.ui.platform.LocalDensity.current) { 10.dp.toPx() }
            Box(
                Modifier.graphicsLayer {
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0f)
                    cameraDistance = 14f * density
                    rotationX = -85f * progress
                    translationY = -lift * progress
                    alpha = 1f - progress * progress
                },
            ) { CalendarLeaf(before, band) }
        }
    }
}

/** A leaf of a tear-off calendar: the month on a coloured band, the day, the year. */
@Composable
private fun CalendarLeaf(date: java.time.LocalDate, band: Color) {
    Column(
        Modifier
            .size(width = 72.dp, height = 84.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surface),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.fillMaxWidth().height(24.dp).background(band), contentAlignment = Alignment.Center) {
            Text(
                MONTHS[date.monthValue - 1],
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
                color = Color.White,
            )
        }
        Text(
            date.dayOfMonth.toString(),
            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(top = 2.dp),
        )
        Text(
            date.year.toString(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun InfoRow(label: String, value: String, dot: Color? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        if (dot != null) Box(Modifier.padding(end = 6.dp).size(7.dp).background(dot, CircleShape))
        Text(value, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold))
    }
}

/**
 * The ping to show: the tunnel's while it runs to this server, otherwise the one measured
 * directly; with its text.
 */
internal fun pingShown(tunnelPing: Long, direct: com.wdtt.client.lite.ServerPing.Result?): Pair<Long, String> = when {
    tunnelPing > 0 -> tunnelPing to "$tunnelPing мс"
    direct is com.wdtt.client.lite.ServerPing.Result.Ms -> direct.ms to "${direct.ms} мс"
    direct == com.wdtt.client.lite.ServerPing.Result.Unreachable -> 0L to "сервер недоступен"
    else -> 0L to "измеряется"
}
