package com.wdtt.client.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wdtt.client.ui.components.control.ArdttButton
import com.wdtt.client.ui.components.surface.ArdttBottomSheet
import com.wdtt.client.ui.theme.mainColor

/** The films for those who are new to the application: [key] in the settings, [offer] on the notice shown once. */
internal enum class UserGuide(val key: String, val offer: String, val film: GuideFilm) {
    Start("start", "Первое подключение в четырёх шагах.", StartFilm),
    Profiles("profiles", "Работа с профилями в четырёх шагах.", ProfilesFilm),
    Bypass("bypass", "Настройка обхода в четырёх шагах.", BypassFilm),
}

@Composable
internal fun UserGuideSheet(guide: UserGuide, onDismiss: () -> Unit) =
    ArdttBottomSheet(onDismissRequest = onDismiss, maxHeightFraction = 0.92f, modifier = Modifier.padding(horizontal = 20.dp)) {
        Text(guide.film.title, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), modifier = Modifier.semantics { heading() })
        GuidePlayer(guide.film)
        guide.film.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        ArdttButton(text = ReportText.CLOSE, onClick = onDismiss, modifier = Modifier.fillMaxWidth())
    }

/** Offers a film once; floats over the screen like [SimpleModeNotice], nothing under it moves. */
@Composable
internal fun GuideOffer(guide: UserGuide, onOpen: () -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Surface(modifier.fillMaxWidth(), RoundedCornerShape(18.dp), scheme.surfaceContainerHigh, shadowElevation = 6.dp) {
        Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(guide.offer, Modifier.weight(1f).padding(vertical = 8.dp), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurface)
            TextButton(onClick = onOpen, modifier = Modifier.sizeIn(minHeight = 48.dp)) { Text("Посмотреть", color = mainColor()) }
            IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) { Icon(Icons.Outlined.Close, "Закрыть", tint = scheme.onSurfaceVariant) }
        }
    }
}

// ——— «Первое подключение» ———

private val StartFilm: GuideFilm by lazy {
    GuideFilm(
        title = "Первое подключение",
        steps = listOf("Добавьте профиль", "Выберите режим", "Нажмите «Подключиться»", "Разрешите подключение в окне системы"),
        seconds = 19.5f,
        starts = listOf(0f, 7.3f, 10.9f, 12.9f),
        stills = listOf(3.2f, 9.9f, 12.3f, 14.2f),
        taps = listOf(
            GuideTap(190f, 346f, 1.6f), GuideTap(200f, 286f, 4.1f), GuideTap(198f, 402f, 6.4f),
            GuideTap(37f, 346f, 8.6f, 9.4f, 130f, 346f), GuideTap(160f, 208f, 12.3f), GuideTap(212f, 256f, 14.9f),
        ),
        tips = listOf(
            GuideTip(2.5f, 4.0f, 309f, true, "Ссылку даёт владелец сервера"),
            GuideTip(5.1f, 6.3f, 300f, true, "Сведения о сервере и подписке"),
            GuideTip(9.6f, 10.7f, 302f, false, "Скорость и расход батареи"),
            GuideTip(13.2f, 14.6f, 157f, false, "Окно появляется один раз"),
            GuideTip(17.1f, 19.0f, 284f, true, "Подключение работает"),
        ),
        shots = listOf(
            0f to GuideView(130f, 300f, 1f), 0.8f to GuideView(130f, 300f, 1f), 1.5f to GuideView(130f, 345f, 1.1f), 1.8f to GuideView(130f, 345f, 1.1f),
            2.5f to GuideView(130f, 290f, 1.1f), 4.3f to GuideView(130f, 290f, 1.1f), 5.0f to GuideView(130f, 290f, 1.1f), 5.5f to GuideView(130f, 290f, 1.1f), 6.1f to GuideView(130f, 342f, 1.1f), 6.6f to GuideView(130f, 342f, 1.1f),
            7.3f to GuideView(130f, 270f, 1f), 7.7f to GuideView(130f, 270f, 1f), 8.4f to GuideView(130f, 320f, 1.13f), 10.6f to GuideView(130f, 320f, 1.13f),
            11.5f to GuideView(130f, 190f, 1f), 12.9f to GuideView(130f, 190f, 1f), 13.6f to GuideView(130f, 205f, 1.12f), 15.1f to GuideView(130f, 205f, 1.12f),
            16.0f to GuideView(130f, 195f, 1f), 17.0f to GuideView(130f, 225f, 1.1f),
        ),
        note = "Приложение не выдаёт профили: ссылку или QR-код предоставляет владелец сервера.",
    ) { at ->
        val home by remember { derivedStateOf { at() >= 7.3f } }
        if (home) {
            val state by remember { derivedStateOf { at().let { if (it < 15.1f) 0 else if (it < 16.8f) 1 else 2 } } }
            GuideHome(at, state, listOf("Не подключено", "Подключение…", "Подключено")[state], 15.1f, 16.8f, { pressAt(it, 12.3f) }) { ModePicture(at) }
        } else {
            val added by remember { derivedStateOf { at() >= 6.6f } }
            ListScreen("Профили", 1) {
                if (added) ProfilePicture("Дом", "30 дней", 64f, { true })
                else Label("Профилей нет", 15.sp, Modifier.align(Alignment.TopCenter).offset(y = 180.dp), FontWeight.SemiBold)
                BarButton("Добавить профиль")
            }
            val open: (Float) -> Float = { maxOf(part(it, 1.75f, 2.25f) * (1 - part(it, 4.25f, 4.65f)), part(it, 4.6f, 5.05f) * (1 - part(it, 6.5f, 6.9f))) }
            GuideDim { open(at()) }
            GuideWindow({ 1 - open(at()) }) {
                val check by remember { derivedStateOf { at() >= 4.62f } }
                if (check) CheckPicture() else AddPicture()
            }
        }
        // The window of Android, in its plain look.
        SystemPicture(at)
    }
}

@Composable
private fun ColumnScope.ModePicture(at: () -> Float) {
    val color = mainColor()
    val rest = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)
    val moved by remember { derivedStateOf { at() >= 9.0f } }
    Label(if (moved) "Сбалансированный" else "Стабильный", 12.sp, Modifier.align(Alignment.CenterHorizontally), FontWeight.SemiBold, color)
    Canvas(Modifier.fillMaxWidth().height(12.dp)) {
        val y = size.height / 2
        val x = 9.dp.toPx() + (size.width - 18.dp.toPx()) * 0.5f * part(at(), 8.75f, 9.3f)
        drawLine(rest, Offset(0f, y), Offset(size.width, y), 5.dp.toPx(), StrokeCap.Round)
        drawLine(color, Offset(0f, y), Offset(x, y), 5.dp.toPx(), StrokeCap.Round)
        drawCircle(color, 6.dp.toPx(), Offset(x, y)); drawCircle(Color.White, 3.dp.toPx(), Offset(x, y))
    }
}

@Composable
private fun ColumnScope.AddPicture() {
    Label("Добавить профиль", 17.sp, weight = FontWeight.Bold)
    for (line in listOf("Сканировать QR-код", "Вставить из буфера обмена", "Открыть файл", "Добавить подписку по ссылке")) Row(
        Modifier.fillMaxWidth().height(42.dp).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f), RoundedCornerShape(13.dp)).padding(horizontal = 12.dp),
        Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
    ) {
        Box(Modifier.size(14.dp).border(2.dp, mainColor(), RoundedCornerShape(4.dp)))
        Label(line, 12.sp)
    }
}

@Composable
private fun ColumnScope.CheckPicture() {
    Label("Новый профиль", 17.sp, weight = FontWeight.Bold)
    Column(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f), RoundedCornerShape(14.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Label("Дом", 14.sp, weight = FontWeight.SemiBold)
        for (line in listOf("Сервер доступен.", "Подписка активна.")) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(7.dp).background(PingColors.Good, CircleShape))
            Label(line, 12.sp)
        }
    }
    Box(Modifier.weight(1f))
    MainButton("Добавить")
}

@Composable
private fun BoxScope.SystemPicture(at: () -> Float) {
    val shown by remember { derivedStateOf { at() in 12.4f..15.2f } }
    if (!shown) return
    val open: () -> Float = { during(at(), 12.5f, 15.15f, 0.2f) }
    GuideDim(open)
    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier.align(Alignment.TopCenter).offset(y = 158.dp).size(224.dp, 118.dp).graphicsLayer { alpha = open(); scaleX = 0.92f + 0.08f * alpha; scaleY = scaleX }
            .background(lerp(scheme.surface, scheme.onSurface, 0.1f), RoundedCornerShape(20.dp)).padding(horizontal = 16.dp, vertical = 13.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Label("Запрос на подключение", 14.sp, weight = FontWeight.SemiBold)
        Label("Приложение запрашивает подключение к сети VPN.", 11.sp, color = scheme.onSurfaceVariant)
        Box(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(22.dp, Alignment.End)) {
            Label("Отмена", 13.sp, weight = FontWeight.SemiBold, color = scheme.onSurfaceVariant)
            Label("ОК", 13.sp, Modifier.padding(end = 6.dp), FontWeight.SemiBold, mainColor())
        }
    }
}

// ——— «Профили» ———

private val ProfilesFilm: GuideFilm by lazy {
    GuideFilm(
        title = "Работа с профилями",
        steps = listOf("Добавьте профиль", "Сделайте профиль активным", "Удерживайте строку, чтобы изменить порядок", "Перенесите профиль на другое устройство"),
        seconds = 20f,
        starts = listOf(0f, 5.0f, 9.7f, 14.2f),
        stills = listOf(2.9f, 7.6f, 12.5f, 18.4f),
        taps = listOf(
            GuideTap(190f, 346f, 1.6f), GuideTap(200f, 231f, 3.9f), GuideTap(170f, 200f, 6.1f), GuideTap(198f, 339f, 8.7f),
            GuideTap(170f, 200f, 10.7f, 12.3f, 170f, 88f), GuideTap(170f, 88f, 15.0f), GuideTap(198f, 394f, 16.8f),
        ),
        tips = listOf(
            GuideTip(2.4f, 3.8f, 208f, false, "Ссылка, QR-код или файл"),
            GuideTip(6.9f, 8.3f, 268f, true, "Срок подписки"),
            GuideTip(12.7f, 13.9f, 114f, true, "Первые три — на главном экране"),
            GuideTip(17.6f, 19.6f, 378f, true, "Сканируется на новом устройстве"),
        ),
        shots = listOf(
            0f to GuideView(130f, 260f, 1f), 0.8f to GuideView(130f, 300f, 1f), 1.5f to GuideView(130f, 345f, 1.1f), 1.8f to GuideView(130f, 345f, 1.1f),
            2.4f to GuideView(130f, 270f, 1.1f), 4.1f to GuideView(130f, 270f, 1.1f), 4.7f to GuideView(130f, 120f, 1f), 6.2f to GuideView(130f, 140f, 1f),
            7.0f to GuideView(130f, 280f, 1.1f), 8.8f to GuideView(130f, 290f, 1.1f), 9.6f to GuideView(130f, 120f, 1f), 10.4f to GuideView(130f, 135f, 1.12f),
            13.9f to GuideView(130f, 135f, 1.12f), 14.6f to GuideView(130f, 120f, 1f), 15.2f to GuideView(130f, 120f, 1f), 16.1f to GuideView(130f, 340f, 1.1f),
            17.0f to GuideView(130f, 340f, 1.1f), 17.7f to GuideView(130f, 315f, 1f),
        ),
        note = "Срок действия профиля и число устройств задаёт владелец сервера.",
    ) { at ->
        val work by remember { derivedStateOf { at() >= 8.95f } }
        ListScreen("Профили", 1) {
            // Going up, the third pushes the other two one row down, one after the other.
            val up: (Float) -> Float = { 112f * part(it, 10.85f, 12.2f) }
            ProfilePicture("Дом", "30 дней", 64f, { !work }) { translationY = (56f * part(up(at()), 60f, 110f)).dp.toPx() }
            ProfilePicture("Дача", "12 дней", 120f, { false }) { translationY = (56f * part(up(at()), 10f, 55f)).dp.toPx() }
            ProfilePicture("Работа", "24 дня", 176f, { work }) {
                val t = at()
                val held = during(t, 10.6f, 12.6f)
                translationY = -up(t).dp.toPx(); alpha = part(t, 4.2f, 4.6f); scaleX = 1 + 0.03f * held; scaleY = scaleX
            }
            BarButton("Добавить профиль")
        }
        val add: (Float) -> Float = { part(it, 1.75f, 2.25f) * (1 - part(it, 4.05f, 4.45f)) }
        val card: (Float) -> Float = { maxOf(part(it, 6.25f, 6.75f) * (1 - part(it, 8.85f, 9.25f)), part(it, 15.15f, 15.65f)) }
        GuideDim { maxOf(add(at()), card(at())) }
        GuideWindow({ 1 - add(at()) }) { AddPicture() }
        GuideWindow({ 1 - card(at()) }) {
            val code by remember { derivedStateOf { at() >= 16.95f } }
            if (code) CodePicture(at) else CardPicture(work)
        }
    }
}

@Composable
private fun ColumnScope.CardPicture(active: Boolean) {
    val scheme = MaterialTheme.colorScheme
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Label("Работа", 17.sp, weight = FontWeight.Bold)
        if (active) Label("Активный", 11.sp, Modifier.background(mainColor().copy(alpha = 0.14f), CircleShape).padding(horizontal = 8.dp, vertical = 2.dp), FontWeight.SemiBold, mainColor())
    }
    Row(
        Modifier.fillMaxWidth().background(scheme.onSurface.copy(alpha = 0.07f), RoundedCornerShape(14.dp)).padding(10.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Column(Modifier.size(38.dp).background(scheme.onSurface.copy(alpha = 0.1f), RoundedCornerShape(9.dp)), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth().height(9.dp).background(PingColors.Good, RoundedCornerShape(topStart = 9.dp, topEnd = 9.dp)))
            Label("24", 16.sp, weight = FontWeight.Bold)
        }
        Column { Label("24 дня", 14.sp, weight = FontWeight.SemiBold); Label("Подписка активна.", 11.sp, color = scheme.onSurfaceVariant) }
    }
    Box(Modifier.weight(1f))
    if (!active) MainButton("Сделать активным")
    Box(
        Modifier.align(Alignment.CenterHorizontally).size(214.dp, 44.dp).background(mainColor().copy(alpha = 0.12f), RoundedCornerShape(16.dp)), Alignment.Center,
    ) { Label("Перенести на другое устройство", 12.sp, weight = FontWeight.SemiBold, color = mainColor()) }
}

/** A real code: a camera pointed at the film opens the page of the application, not a profile. */
@Composable
private fun ColumnScope.CodePicture(at: () -> Float) {
    val code = remember { com.wdtt.client.ui.components.surface.encodeQrMatrix(AboutLinks.SOURCE) }
    Label("Перенос профиля", 17.sp, weight = FontWeight.Bold)
    Spacer(
        Modifier.align(Alignment.CenterHorizontally).size(164.dp).graphicsLayer { alpha = part(at(), 16.95f, 17.3f) }.drawWithCache {
            val cell = size.width / code.width
            // One outline: between separate squares the camera's zoom would show hairlines.
            val ink = Path().apply {
                for (y in 0 until code.height) for (x in 0 until code.width) if (code[x, y]) addRect(Rect(Offset(x * cell, y * cell), Size(cell, cell)))
            }
            onDrawBehind {
                drawRoundRect(Color.White, cornerRadius = androidx.compose.ui.geometry.CornerRadius(14.dp.toPx()))
                drawPath(ink, Color.Black)
            }
        },
    )
}

// ——— «Обход» ———

private const val SITE = "example.com"

private val BypassFilm: GuideFilm by lazy {
    GuideFilm(
        title = "Настройка обхода",
        steps = listOf(
            "Включите приложение, чтобы оно работало вне туннеля", "Или направьте в туннель только выбранные приложения",
            "Добавьте сайт, чтобы он открывался вне туннеля", "Подключитесь заново, чтобы применить изменения",
        ),
        seconds = 21f,
        starts = listOf(0f, 4.7f, 9.6f, 15.2f),
        stills = listOf(3.0f, 8.6f, 14.4f, 16.7f),
        taps = listOf(
            GuideTap(219f, 194f, 1.9f), GuideTap(188f, 119f, 6.0f), GuideTap(219f, 244f, 7.7f), GuideTap(188f, 77f, 10.6f),
            GuideTap(206f, 346f, 13.3f), GuideTap(160f, 208f, 16.8f), GuideTap(160f, 208f, 18.0f),
        ),
        tips = listOf(
            GuideTip(2.3f, 4.2f, 218f, true, "Работает вне туннеля"),
            GuideTip(8.0f, 9.4f, 268f, true, "В туннеле — только оно"),
            GuideTip(11.4f, 12.8f, 322f, false, "Сайт или IP-адрес", 90f),
            GuideTip(13.8f, 15.0f, 174f, true, "Открывается вне туннеля"),
            GuideTip(19.6f, 20.6f, 284f, true, "Изменения применены"),
        ),
        shots = listOf(
            0f to GuideView(130f, 120f, 1f), 0.9f to GuideView(130f, 120f, 1f), 1.7f to GuideView(130f, 185f, 1.08f), 4.3f to GuideView(130f, 185f, 1.08f),
            5.2f to GuideView(130f, 150f, 1f), 6.6f to GuideView(130f, 150f, 1.1f), 7.4f to GuideView(130f, 206f, 1f), 9.4f to GuideView(130f, 206f, 1f), 10.2f to GuideView(130f, 110f, 1f),
            10.9f to GuideView(130f, 110f, 1f), 11.6f to GuideView(130f, 340f, 1.1f), 13.4f to GuideView(130f, 340f, 1.1f), 14.0f to GuideView(130f, 130f, 1.05f),
            15.0f to GuideView(130f, 130f, 1.05f), 15.2f to GuideView(130f, 195f, 1f), 19.2f to GuideView(130f, 195f, 1f), 19.9f to GuideView(130f, 225f, 1.1f),
        ),
        note = "Приложения из списка работают вне туннеля, но могут определять, что на устройстве включён VPN.",
    ) { at ->
        val home by remember { derivedStateOf { at() >= 15.2f } }
        if (home) {
            val state by remember { derivedStateOf { at().let { if (it < 16.9f) 2 else if (it < 18.1f) 0 else if (it < 19.3f) 1 else 2 } } }
            // On from the first: the light stood all round before the film came here.
            val from by remember { derivedStateOf { if (at() < 16.9f) 14f else 18.1f } }
            GuideHome(at, state, listOf("Не подключено", "Подключение…", "Подключено")[state], from, if (from == 14f) 14.5f else 19.3f, { maxOf(pressAt(it, 16.8f), pressAt(it, 18f)) })
        } else ListScreen("Обход", 2) { BypassPicture(at) }
    }
}

@Composable
private fun BoxScope.BypassPicture(at: () -> Float) {
    val scheme = MaterialTheme.colorScheme
    val only by remember { derivedStateOf { at() >= 6.1f } }
    val sites by remember { derivedStateOf { at() >= 10.7f } }
    val added by remember { derivedStateOf { at() >= 13.4f } }
    Choice(60f, listOf("Приложения", "Сайты"), if (sites) 1 else 0)
    if (sites) {
        Label("Сайты и IP-адреса из списка открываются вне туннеля.", 11.sp, Modifier.align(Alignment.TopCenter).offset(y = 98.dp).size(228.dp, 30.dp), color = scheme.onSurfaceVariant)
        if (added) RowPicture(132f, { alpha = part(at(), 13.4f, 13.7f) }) { Label(SITE, 13.sp, weight = FontWeight.SemiBold) }
        val typed by remember { derivedStateOf { if (added) "" else SITE.take((((at() - 11.7f) / 1.1f).coerceIn(0f, 1f) * SITE.length).toInt()) } }
        Row(Modifier.align(Alignment.TopCenter).offset(y = 326.dp).size(228.dp, 40.dp), Arrangement.spacedBy(8.dp)) {
            Box(
                Modifier.weight(1f).fillMaxHeight().background(scheme.onSurface.copy(alpha = 0.09f), CircleShape).border(1.5.dp, if (typed.isEmpty()) Color.Transparent else mainColor(), CircleShape).padding(horizontal = 14.dp),
                Alignment.CenterStart,
            ) { Label(typed.ifEmpty { "Сайт или IP-адрес" }, 12.sp, color = if (typed.isEmpty()) scheme.onSurfaceVariant else scheme.onSurface) }
            Box(Modifier.size(84.dp, 40.dp).background(com.wdtt.client.ui.theme.levelLook()?.button ?: scheme.primary, CircleShape), Alignment.Center) {
                Label("Добавить", 12.sp, weight = FontWeight.SemiBold, color = com.wdtt.client.ui.theme.levelLook()?.onButton ?: scheme.onPrimary)
            }
        }
        return
    }
    val bank by remember { derivedStateOf { at() >= 1.95f } }
    Choice(102f, listOf(if (bank) "Мимо туннеля 1" else "Мимо туннеля", "Только выбранные"), if (only) 1 else 0, 11f)
    Label(
        if (only) "Через туннель работают только выбранные." else "Выбранные приложения работают вне туннеля.", 10.sp,
        Modifier.align(Alignment.TopCenter).offset(y = 143.dp).size(228.dp, 26.dp), color = scheme.onSurfaceVariant,
    )
    listOf("Банк" to Color(0xFF2FA36B), "Карты" to Color(0xFFE08A2E), "Почта" to Color(0xFF7A6BE0)).forEachIndexed { i, (name, color) ->
        RowPicture(172f + 50f * i) {
            Box(Modifier.size(28.dp).background(color, RoundedCornerShape(8.dp)), Alignment.Center) { Label(name.take(1), 14.sp, weight = FontWeight.Bold, color = Color.White) }
            Label(name, 13.sp, Modifier.weight(1f), FontWeight.SemiBold)
            SwitchPicture {
                val t = at()
                when (i) {
                    0 -> part(t, 1.9f, 2.1f) * (1 - part(t, 6.0f, 6.2f))
                    1 -> part(t, 7.7f, 7.9f)
                    else -> 0f
                }
            }
        }
    }
    Box(
        Modifier.align(Alignment.TopCenter).offset(y = 326.dp).size(228.dp, 40.dp).background(scheme.onSurface.copy(alpha = 0.09f), CircleShape).padding(horizontal = 14.dp),
        Alignment.CenterStart,
    ) { Label("Поиск", 12.sp, color = scheme.onSurfaceVariant) }
}

// ——— Shared parts ———

/** A tab with a title, its list and the tab bar with the tab [tab] chosen. */
@Composable
private fun BoxScope.ListScreen(title: String, tab: Int, content: @Composable BoxScope.() -> Unit) {
    Label(title, 20.sp, Modifier.align(Alignment.TopStart).offset(x = 20.dp, y = 22.dp), FontWeight.Bold, mainColor())
    content()
    GuideTabs(tab)
}

@Composable
private fun BoxScope.RowPicture(y: Float, layer: androidx.compose.ui.graphics.GraphicsLayerScope.() -> Unit = {}, content: @Composable RowScope.() -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        // Opaque: a lifted row passes over the others.
        Modifier.align(Alignment.TopCenter).offset(y = y.dp).size(228.dp, 44.dp).graphicsLayer(layer)
            .background(lerp(scheme.background, scheme.onSurface, 0.07f), RoundedCornerShape(14.dp)).padding(horizontal = 12.dp),
        Arrangement.spacedBy(10.dp), Alignment.CenterVertically, content,
    )
}

@Composable
private fun BoxScope.ProfilePicture(name: String, term: String, y: Float, active: () -> Boolean, layer: androidx.compose.ui.graphics.GraphicsLayerScope.() -> Unit = {}) = RowPicture(y, layer) {
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) { Label(name, 13.sp, weight = FontWeight.SemiBold); Bar(62.dp, 5.dp) }
    Column(horizontalAlignment = Alignment.End) {
        if (active()) Label("Активный", 11.sp, weight = FontWeight.SemiBold, color = mainColor())
        Label(term, 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun BoxScope.BarButton(text: String) = Box(
    Modifier.align(Alignment.TopCenter).offset(y = 326.dp).size(228.dp, 40.dp).background(com.wdtt.client.ui.theme.levelLook()?.button ?: MaterialTheme.colorScheme.primary, CircleShape), Alignment.Center,
) { Label(text, 13.sp, weight = FontWeight.SemiBold, color = com.wdtt.client.ui.theme.levelLook()?.onButton ?: MaterialTheme.colorScheme.onPrimary) }

@Composable
private fun BoxScope.Choice(y: Float, words: List<String>, chosen: Int, size: Float = 12f) {
    val scheme = MaterialTheme.colorScheme
    Row(Modifier.align(Alignment.TopCenter).offset(y = y.dp).size(228.dp, 34.dp).border(1.dp, scheme.onSurface.copy(alpha = 0.18f), CircleShape).padding(2.dp)) {
        words.forEachIndexed { i, word ->
            Box(Modifier.weight(1f).fillMaxHeight().background(if (i == chosen) scheme.onSurface.copy(alpha = 0.1f) else Color.Transparent, CircleShape), Alignment.Center) {
                Label(word, size.sp, weight = if (i == chosen) FontWeight.SemiBold else FontWeight.Normal, color = if (i == chosen) mainColor() else scheme.onSurface)
            }
        }
    }
}

@Composable
private fun SwitchPicture(on: () -> Float) {
    val color = mainColor()
    val rest = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f)
    Canvas(Modifier.size(34.dp, 20.dp)) {
        val k = on()
        val r = size.height / 2
        drawRoundRect(lerp(rest, color, k), cornerRadius = androidx.compose.ui.geometry.CornerRadius(r))
        drawCircle(Color.White, r - 2.5.dp.toPx(), Offset(r + (size.width - 2 * r) * k, r))
    }
}
