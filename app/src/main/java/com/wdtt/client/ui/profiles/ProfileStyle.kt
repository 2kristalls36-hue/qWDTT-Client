package com.wdtt.client.ui.profiles

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.wdtt.client.ui.components.control.ArdttTextField
import com.wdtt.client.ui.motion.Haptic
import com.wdtt.client.ui.motion.LocalAppHaptics
import com.wdtt.client.ui.motion.hapticClick
import com.wdtt.client.ui.theme.ArdttSurface
import com.wdtt.client.ConnectionProfile
import com.wdtt.client.DEFAULT_PROFILE_SYMBOL
import com.wdtt.client.ProfilesStore
import com.wdtt.client.ui.components.control.ArdttButton
import com.wdtt.client.ui.components.control.ArdttButtonVariant
import com.wdtt.client.ui.components.surface.ArdttBottomSheet
import com.wdtt.client.ui.home.*
import com.wdtt.client.ui.theme.mainColor

// Positions are persisted. Append new choices without renumbering earlier ones.
private val symbols = listOf(
    "Без значка" to Icons.Rounded.Remove, "Дом" to Icons.Rounded.Home,
    "Работа" to Icons.Rounded.Work, "В дороге" to Icons.Rounded.DirectionsCar,
    "VPN" to Icons.Rounded.Shield, "Интернет" to Icons.Rounded.Public,
    "Самолёт" to Icons.Rounded.Flight, "Поезд" to Icons.Rounded.Train,
    "Автобус" to Icons.Rounded.DirectionsBus, "Мотоцикл" to Icons.Rounded.TwoWheeler,
    "Кафе" to Icons.Rounded.LocalCafe, "Учёба" to Icons.Rounded.School,
    "Смартфон" to Icons.Rounded.Smartphone, "Ноутбук" to Icons.Rounded.Laptop,
    "Телевизор" to Icons.Rounded.Tv, "Игры" to Icons.Rounded.SportsEsports,
    "Музыка" to Icons.Rounded.Headphones, "Кино" to Icons.Rounded.Movie,
    "Wi‑Fi" to Icons.Rounded.Wifi, "Вышка" to Icons.Rounded.CellTower,
    "Облако" to Icons.Rounded.Cloud, "Сервер" to Icons.Rounded.Dns,
    "Ключ" to Icons.Rounded.Key, "Замок" to Icons.Rounded.Lock,
    "Ракета" to Icons.Rounded.RocketLaunch, "Молния" to Icons.Rounded.Bolt,
    "Горы" to Icons.Rounded.Landscape, "Отдых" to Icons.Rounded.BeachAccess,
    "Сердце" to Icons.Rounded.Favorite, "Лапка" to Icons.Rounded.Pets,
    "Роутер" to Icons.Rounded.Router, "Защита" to Icons.Rounded.VerifiedUser,
    "VPN-ключ" to Icons.Rounded.VpnKey, "Фильтр" to Icons.Rounded.Policy,
    "Антенна" to Icons.Rounded.SatelliteAlt, "Точка доступа" to Icons.Rounded.WifiTethering,
    "Wi-Fi с паролем" to Icons.Rounded.WifiLock, "Кабель" to Icons.Rounded.Cable,
    "Локальная сеть" to Icons.Rounded.Lan, "Сетевой узел" to Icons.Rounded.Hub,
    "Хранилище" to Icons.Rounded.Storage, "Процессор" to Icons.Rounded.Memory,
    "Плата" to Icons.Rounded.DeveloperBoard, "Терминал" to Icons.Rounded.Terminal,
    "Маршрут" to Icons.Rounded.Route, "Пинг" to Icons.Rounded.NetworkPing,
    "Скорость" to Icons.Rounded.Speed, "Трафик" to Icons.Rounded.DataUsage,
)

// Old artwork stays available for saved profiles. The picker only offers network icons.
private val mainSymbols = listOf(0, 4, 5, 18, 21, 30)
private val extraSymbols = listOf(22, 23, 31, 32, 33, 19, 34, 35, 36, 37, 38, 39, 20, 40, 41, 42, 43, 44, 45, 46, 47, 12, 13, 14)
internal fun ConnectionProfile.hasProfileIcon() = symbol in 1..symbols.lastIndex

internal fun ConnectionProfile.iconCaption(): String? =
    if (hasProfileIcon()) iconNames[symbol]?.trim()?.takeIf { it.isNotEmpty() } else null

/** Keep the full label in the model. Only the button knows how much space is available. */
internal fun ConnectionProfile.homeTitle(): String =
    if (hasProfileIcon()) iconCaption() ?: name.trim()
    else subscriptionProfileName?.takeIf { it.isNotBlank() } ?: name

private val swatches = listOf(
    "Синий" to Color(0xFF438DF4), "Зелёный" to Color(0xFF24AB7B), "Лиловый" to Color(0xFF9867E9),
    "Оранжевый" to Color(0xFFED8827), "Розовый" to Color(0xFFE35488), "Бирюзовый" to Color(0xFF149FAC),
)

// Original preset indices stay stable. Custom colours are opaque ARGB values in the same field.
internal fun profileColor(tint: Int): Color =
    if (tint ushr 24 == 0xff) Color(tint) else swatches.getOrNull(tint)?.second ?: swatches.first().second

/** Resolve the swatch once against the actual surface for both the glyph and its text. */
internal fun profileInk(profile: ConnectionProfile, background: Color): Color =
    ArdttSurface.readable(profileColor(profile.tint), background)

@Composable
internal fun ProfileMark(
    profile: ConnectionProfile, compact: Boolean = false, showPin: Boolean = true,
    tint: Color = profileInk(profile, MaterialTheme.colorScheme.surface),
) {
    val symbol = symbols.getOrNull(profile.symbol)?.takeIf { profile.symbol > 0 }
    val pinned = showPin && profile.pinned
    if (symbol == null && !pinned) return
    Box(Modifier.size(if (compact) 22.dp else 38.dp).background(tint.copy(alpha = 0.15f), CircleShape),
        contentAlignment = Alignment.Center) {
        Icon(symbol?.second ?: Icons.Rounded.Star, profile.iconNames[profile.symbol] ?: symbol?.first ?: "В избранном",
            Modifier.size(if (compact) 16.dp else 23.dp), tint = tint)
        if (pinned && symbol != null) {
            Icon(Icons.Rounded.Star, "В избранном", Modifier.align(Alignment.BottomEnd)
                .size(if (compact) 10.dp else 16.dp).background(MaterialTheme.colorScheme.surface, CircleShape),
                tint = Color(0xFFE19721))
        }
    }
}

@Composable
internal fun ProfileStyleSheet(
    profile: ConnectionProfile, onDismiss: () -> Unit, onSave: (ConnectionProfile) -> Unit,
) {
    val haptics = LocalAppHaptics.current
    var symbol by rememberSaveable(profile.id) { mutableIntStateOf(profile.symbol.takeIf { profile.hasProfileIcon() } ?: 0) }
    var more by rememberSaveable(profile.id) { mutableStateOf(false) }
    var palette by rememberSaveable(profile.id) { mutableStateOf(false) }
    var tint by rememberSaveable(profile.id) { mutableIntStateOf(profile.tint) }
    var pinned by rememberSaveable(profile.id) { mutableStateOf(profile.pinned) }
    var name by rememberSaveable(profile.id) { mutableStateOf(profile.name) }
    var resetting by rememberSaveable(profile.id) { mutableStateOf(false) }
    var freshName by rememberSaveable(profile.id) { mutableStateOf<String?>(null) }
    var usedFallback by rememberSaveable(profile.id) { mutableStateOf(false) }
    val context = LocalContext.current
    LaunchedEffect(profile.id, resetting) {
        if (!resetting) return@LaunchedEffect
        val original = ProfilesStore(context).defaultProfileName(profile)
        if (original.fromServer) freshName = original.name
        name = freshName ?: original.name
        usedFallback = profile.groupId.isNotBlank() && !original.fromServer
        resetting = false
    }
    // Each icon keeps its own caption when switching away and back, even before saving.
    var titles by rememberSaveable(profile.id) {
        mutableStateOf(ArrayList(symbols.indices.map { profile.iconNames[it].orEmpty() }))
    }
    val names = titles.mapIndexedNotNull { i, s ->
        s.trim().takeIf { it.isNotBlank() }?.let { i to it }
    }.toMap()
    val draft = profile.copy(
        name = name.trim().ifBlank { profile.name }, symbol = symbol, tint = tint, pinned = pinned, iconNames = names,
        subscriptionProfileName = freshName ?: profile.subscriptionProfileName,
    )
    if (palette) {
        ProfileColorSheet(draft, onBack = { palette = false }) { chosen ->
            tint = chosen
            palette = false
        }
        return
    }
    val ink = profileInk(draft, MaterialTheme.colorScheme.surfaceVariant)
    val marked = symbol != 0
    val caption = draft.homeTitle()
    // Keep the most recent extra choice visible, and move the displaced router into “more”.
    val common = if (symbol in extraSymbols) mainSymbols.dropLast(1) + symbol else mainSymbols
    if (more) {
        val extras = (mainSymbols + extraSymbols).filterNot { it in common }
        ArdttBottomSheet(onDismissRequest = { more = false }, modifier = Modifier.padding(horizontal = 20.dp),
            maxHeightFraction = .94f, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PageHeader("Ещё значки", onBack = { more = false })
            SymbolGrid(extras, symbol, ink, names) { symbol = it; more = false }
        }
        return
    }
    ArdttBottomSheet(onDismissRequest = onDismiss, modifier = Modifier.padding(horizontal = 20.dp).imePadding(),
        maxHeightFraction = .94f, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PageHeader("Оформление", onDismiss)
        Row(Modifier.plate().padding(14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            ProfileMark(draft, showPin = false, tint = ink)
            if (caption.isNotBlank()) Text(caption, style = MaterialTheme.typography.titleMedium,
                color = if (marked) ink else MaterialTheme.colorScheme.onSurface)
        }
        ArdttTextField(
            name, { name = it.filterNot(Char::isISOControl); usedFallback = false },
            label = "Название профиля", enabled = !resetting,
            supportingText = when {
                resetting -> "Проверяем название профиля…"
                usedFallback -> "Не удалось обновить имя из подписки. Использовано сохранённое название."
                else -> null
            },
        )
        PartTitle("Значок") {
            IconButton(onClick = hapticClick { more = true }) {
                Icon(Icons.Rounded.MoreHoriz, "Ещё значки", tint = mainColor())
            }
        }
        SymbolGrid(common, symbol, ink, names) { symbol = it }
        if (marked) {
            ArdttTextField(titles[symbol], { value ->
                titles = ArrayList(titles).also { it[symbol] = value.filterNot(Char::isISOControl).take(40) }
            }, label = "Название значка", placeholder = "Название профиля",
                trailingIcon = if (titles[symbol].isBlank()) null else ({
                    IconButton(onClick = hapticClick { titles = ArrayList(titles).also { it[symbol] = "" } }) {
                        Icon(Icons.Rounded.Close, "Убрать подпись")
                    }
                }))
            PartTitle("Цвет значка и подписи")
            val custom = tint ushr 24 == 0xff
            ChoiceGrid(swatches.map { it.first } + "Палитра цветов", if (custom) swatches.size else tint, { index ->
                if (index == swatches.size) {
                    haptics.perform(Haptic.Click)
                    palette = true
                } else if (tint != index) {
                    haptics.perform(Haptic.Tick)
                    tint = index
                }
            }) { index ->
                if (index == swatches.size) PaletteButtonFace(if (custom) profileColor(tint) else null)
                else Box(Modifier.size(26.dp).background(swatches[index].second, CircleShape))
            }
        }
        SwitchLine("Закрепить в избранном", pinned) { pinned = it }
        ArdttButton(
            text = "Сбросить по умолчанию", variant = ArdttButtonVariant.Outlined, modifier = Modifier.fillMaxWidth(),
            enabled = !resetting, busy = resetting,
            onClick = hapticClick {
                symbol = DEFAULT_PROFILE_SYMBOL
                tint = 0
                pinned = false
                titles = ArrayList(symbols.indices.map { "" })
                more = false
                resetting = true
            },
        )
        ArdttButton(text = "Сохранить", onClick = { onSave(draft) }, enabled = !resetting, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun SymbolGrid(ids: List<Int>, selected: Int, ink: Color, names: Map<Int, String>, choose: (Int) -> Unit) {
    val haptics = LocalAppHaptics.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val scale = androidx.compose.ui.platform.LocalDensity.current.fontScale
        val columns = when {
            scale > 1.3f || maxWidth < 290.dp -> 2
            maxWidth >= 540.dp -> 6
            else -> 3
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            ids.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { index ->
                        val label = names[index] ?: symbols[index].first
                        val active = index == selected
                        val shape = RoundedCornerShape(16.dp)
                        val color = if (active && index != 0) ink else MaterialTheme.colorScheme.onSurfaceVariant
                        Column(Modifier.weight(1f).fillMaxHeight().clip(shape)
                            .background(color.copy(alpha = if (active) .13f else .05f))
                            .then(if (active) Modifier.border(1.5.dp, color, shape) else Modifier)
                            .selectable(active, role = Role.RadioButton) {
                                if (!active) {
                                    haptics.perform(Haptic.Tick)
                                    choose(index)
                                }
                            }
                            .padding(horizontal = 6.dp, vertical = 9.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) {
                            Icon(symbols[index].second, label, tint = color)
                            Text(label, color = color, style = MaterialTheme.typography.labelMedium,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChoiceGrid(names: List<String>, selected: Int, choose: (Int) -> Unit, content: @Composable (Int) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val count = when {
            maxWidth >= 48.dp * names.size -> names.size
            names.size == swatches.size + 1 && maxWidth >= 192.dp -> 4
            maxWidth >= 288.dp -> 6
            else -> 3
        }
        val accent = mainColor()
        Column {
            names.indices.chunked(count).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    for (i in row) Box(
                        Modifier.size(48.dp).clip(CircleShape)
                            .selectable(selected == i, role = Role.RadioButton) { choose(i) }
                            .semantics { contentDescription = names[i] }.padding(3.dp)
                            .then(if (selected == i) Modifier.border(2.dp, accent, CircleShape) else Modifier),
                        contentAlignment = Alignment.Center,
                    ) { content(i) }
                }
            }
        }
    }
}
