package com.wdtt.client.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wdtt.client.ui.theme.mainColor

/** Example only. A lesson never reads permissions or opens Android settings. */
internal val AccessFilm = GuideFilm(
    title = "Подключение и разрешения",
    steps = listOf(
        "Откройте настройки", "«Подключение» → «Разрешения»",
        "Нажмите на нужное разрешение", "Запомните путь в настройках Android",
    ),
    seconds = 17f,
    starts = listOf(0f, 3f, 7f, 12f),
    stills = listOf(1.8f, 5.4f, 10.8f, 14.3f),
    taps = listOf(GuideTap(212f, 399f, 2.3f), GuideTap(216f, 234f, 6.3f), GuideTap(206f, 357f, 11.3f)),
    tips = listOf(
        GuideTip(0.4f, 2.0f, 376f, false, "Вкладка «Настройки»", 214f),
        GuideTip(4.2f, 5.9f, 255f, true, "Здесь можно проверить доступы"),
        GuideTip(7.8f, 9.5f, 215f, true, "Зелёная галочка — доступ есть"),
        GuideTip(9.7f, 11.0f, 328f, false, "Красный — доступ запрещён"),
        GuideTip(14.6f, 16.7f, 136f, false, "Можно выбрать «Не сейчас»"),
    ),
    moves = listOf(
        GuideMove(0f, .01f, GuidePlace.TABS), GuideMove(2.6f, 3.2f, GuidePlace.LIST),
        GuideMove(6.5f, 7f, GuidePlace.BOTTOM),
    ),
    focus = listOf(12f..14.5f),
) { at ->
    val settings by remember { derivedStateOf { at() >= 2.4f } }
    if (!settings) GuideHome(at, 0, "Не подключено", 99f, 99f, { 0f })
    else ConnectionPicture()
    GuideTabs(if (settings) 3 else 0)
    val list = { part(at(), 6.4f, 6.9f) }
    val hint = { part(at(), 11.4f, 11.9f) }
    GuideDim(list)
    GuideWindow({ 1 - list() }, 342.dp) {
        Label(permissionsTarget.title, 17.sp, weight = FontWeight.Bold)
        AccessPicture("VPN", AccessState.Allowed)
        AccessPicture("Уведомления", AccessState.Allowed)
        AccessPicture(BackgroundWorkText.TITLE, AccessState.Pending)
        AccessPicture("Геолокация для Wi-Fi", AccessState.Blocked)
    }
    GuideDim(hint)
    GuideWindow({ 1 - hint() }, 304.dp) {
        Label("Что выбрать в Android", 16.sp, weight = FontWeight.Bold)
        Label(AccessGuide.Location.path, 11.sp, Modifier.fillMaxWidth()
            .background(mainColor().copy(alpha = .12f), RoundedCornerShape(10.dp)).padding(10.dp),
            FontWeight.SemiBold, mainColor())
        Text(AccessGuide.Location.step, color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.sp, lineHeight = 14.sp))
        Spacer(Modifier.weight(1f))
        GuideButton("Открыть настройки")
        GuideButton("Не сейчас", main = false)
    }
}

@Composable
private fun BoxScope.ConnectionPicture() {
    val scheme = MaterialTheme.colorScheme
    val tile = scheme.onSurface.copy(alpha = .06f)
    Column(Modifier.align(Alignment.TopCenter).offset(y = 66.dp).size(228.dp, 210.dp)
        .background(tile, RoundedCornerShape(16.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Label("ПОДКЛЮЧЕНИЕ", 11.sp, weight = FontWeight.SemiBold, color = scheme.onSurfaceVariant)
        Row(Modifier.fillMaxWidth().height(24.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Label(AutoConnectText.TITLE, 13.sp, weight = FontWeight.SemiBold)
            GuideSwitch()
        }
        Label(AutoConnectText.DISABLED, 10.sp, color = scheme.onSurfaceVariant)
        for (name in listOf(TRUSTED_NETWORKS, permissionsTarget.title)) {
            Row(Modifier.fillMaxWidth().height(38.dp).background(tile, RoundedCornerShape(10.dp))
                .padding(horizontal = 9.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Label(name, 12.sp, Modifier.weight(1f), weight = FontWeight.SemiBold)
                if (name == permissionsTarget.title) {
                    Label(PermissionCount(2, 4).short, 10.sp, color = scheme.onSurfaceVariant)
                }
                Picture(Icons.AutoMirrored.Rounded.KeyboardArrowRight, 16.dp, scheme.onSurfaceVariant)
            }
        }
    }
    Picture(Icons.Rounded.Search, 18.dp, mainColor(), Modifier.align(Alignment.TopEnd).offset((-23).dp, 34.dp))
    Label("Настройки", 20.sp, Modifier.offset(20.dp, 27.dp), FontWeight.Bold, mainColor())
    Column(Modifier.align(Alignment.TopCenter).offset(y = 288.dp).size(228.dp, 74.dp)
        .background(tile, RoundedCornerShape(16.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Label("ИНТЕРФЕЙС", 11.sp, color = scheme.onSurfaceVariant)
        Label("Тема", 13.sp, weight = FontWeight.SemiBold)
    }
}

@Composable
private fun AccessPicture(name: String, state: AccessState) {
    val scheme = MaterialTheme.colorScheme
    val (icon, ink) = state.indicator()
    Row(Modifier.fillMaxWidth().height(49.dp)
        .background(scheme.onSurface.copy(alpha = .06f), RoundedCornerShape(12.dp))
        .padding(horizontal = 10.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Picture(icon, 17.dp, ink)
        Column(Modifier.weight(1f)) {
            Label(name, 12.sp, weight = FontWeight.SemiBold)
            Label(state.label, 10.sp, color = ink)
        }
        Picture(Icons.AutoMirrored.Rounded.KeyboardArrowRight, 15.dp, scheme.onSurfaceVariant)
    }
}
