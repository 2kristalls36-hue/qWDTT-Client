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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wdtt.client.ui.theme.mainColor
import com.wdtt.client.ui.profiles.ProfileAction

/** The films for those who are new to the application; [key] marks in the settings that the film has opened by itself. */
internal enum class UserGuide(val key: String, val film: GuideFilm) {
    Start("start", StartFilm),
    Profiles("profiles", ProfilesFilm),
    Bypass("bypass", BypassFilm),
    Access("access", AccessFilm),
}

/** The film a tab opens the first time it is tapped. */
internal fun guideOfTab(route: String?): String? = when (route) {
    com.wdtt.client.ui.Routes.PROFILES -> UserGuide.Profiles.key
    com.wdtt.client.ui.Routes.APPS -> UserGuide.Bypass.key
    com.wdtt.client.ui.Routes.SETTINGS -> RECORDING_GUIDE.takeIf { com.wdtt.client.report.ReportSender.available }
    else -> null
}

/** The window of the film [key], if one is open. */
@Composable
internal fun GuideByKey(key: String?, onDismiss: () -> Unit) {
    if (key == RECORDING_GUIDE) RecordingGuideSheet(onStart = null, onDismiss = onDismiss)
    else UserGuide.entries.firstOrNull { it.key == key }?.let { UserGuideSheet(it, onDismiss) }
}

@Composable
internal fun UserGuideSheet(guide: UserGuide, onDismiss: () -> Unit) =
    GuideSheet(guide.film, onDismiss)

// ——— «Первое подключение» ———

private val StartFilm: GuideFilm by lazy {
    GuideFilm(
        title = "Первое подключение",
        steps = listOf("Добавьте профиль", "Выберите режим", "Нажмите «Подключиться»", "Разрешите подключение в окне системы"),
        seconds = 21.4f,
        starts = listOf(0f, 9.0f, 13.1f, 14.4f),
        stills = listOf(3.4f, 12.4f, 14.15f, 16.0f),
        taps = listOf(
            GuideTap(224f, 346f, 1.6f), GuideTap(229f, 286f, 4.1f), GuideTap(212f, 397f, 6.8f), GuideTap(47f, 399f, 8.9f),
            GuideTap(39f, 323f, 10.5f, 11.3f, 130f, 323f), GuideTap(164f, 194f, 14.2f), GuideTap(211f, 255f, 16.8f),
        ),
        tips = listOf(
            GuideTip(2.5f, 3.9f, 150f, false, "Ссылку даёт владелец сервера"),
            GuideTip(5.2f, 6.5f, 302f, true, "Сведения о сервере и подписке"),
            GuideTip(7.6f, 8.6f, 126f, true, "Профиль добавлен"),
            GuideTip(11.6f, 13.0f, 286f, false, "Выберите скорость и расход батареи"),
            GuideTip(15.0f, 16.4f, 157f, false, "Окно появляется один раз"),
            GuideTip(19.0f, 21.0f, 252f, true, "Подключение работает"),
        ),
        moves = listOf(
            GuideMove(0f, 0.01f, GuidePlace.LIST), GuideMove(1.7f, 2.3f, GuidePlace.BOTTOM), GuideMove(6.95f, 7.55f, GuidePlace.TABS), GuideMove(9.1f, 9.7f, GuidePlace.HOME),
        ),
        focus = listOf(13.1f..14.4f),
    ) { at ->
        GuideTurn(at, 9.0f, 1, home = {
            val state by remember { derivedStateOf { at().let { if (it < 16.95f) 0 else if (it < 18.7f) 1 else 2 } } }
            val slid: () -> Float = { part(at(), 10.65f, 11.2f) }
            GuideHome(at, state, listOf("Не подключено", "Подключение…", "Подключено")[state], 16.95f, 18.7f, { pressAt(it, 14.2f) }, multipleProfiles = false) {
                val balanced by remember { derivedStateOf { slid() >= 0.5f } }
                ModePicture(if (balanced) "Сбалансированный" else "Стабильный", locked = state != 0) { 0.5f * slid() }
            }
        }) {
            val added by remember { derivedStateOf { at() >= 6.9f } }
            ListScreen("Профили") {
                if (added) ProfilePicture("Дом", "30 дней", 80f, { true })
                else Label("Профилей нет", 15.sp, Modifier.align(Alignment.TopCenter).offset(y = 180.dp), FontWeight.SemiBold)
                BarButton("Добавить профиль")
            }
        }
        val open: (Float) -> Float = { maxOf(part(it, 1.75f, 2.25f) * (1 - part(it, 4.25f, 4.65f)), part(it, 4.6f, 5.05f) * (1 - part(it, 6.95f, 7.35f))) }
        GuideDim { open(at()) }
        GuideWindow({ 1 - open(at()) }) {
            val check by remember { derivedStateOf { at() >= 4.63f } }
            if (check) CheckPicture() else AddPicture()
        }
        // The window of Android, in its plain look.
        SystemPicture(at)
    }
}

@Composable
private fun ColumnScope.AddPicture() {
    Label("Добавить профиль", 17.sp, weight = FontWeight.Bold)
    for ((icon, line) in listOf(
        Icons.Outlined.QrCodeScanner to "Сканировать QR-код", Icons.Outlined.ContentPaste to "Вставить из буфера обмена",
        Icons.Outlined.FolderOpen to "Открыть файл", Icons.Outlined.Link to "Добавить подписку по ссылке",
    )) Row(
        Modifier.fillMaxWidth().height(42.dp).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f), RoundedCornerShape(13.dp)).padding(horizontal = 11.dp),
        Arrangement.spacedBy(9.dp), Alignment.CenterVertically,
    ) {
        Picture(icon, 17.dp, mainColor())
        Label(line, 11.sp)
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
    GuideButton("Добавить")
}

@Composable
private fun BoxScope.SystemPicture(at: () -> Float) {
    val shown by remember { derivedStateOf { at() in 14.3f..17.0f } }
    if (!shown) return
    val open: () -> Float = { during(at(), 14.35f, 16.95f, 0.2f) }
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
        steps = listOf("Добавьте профиль", "Сделайте профиль активным", "Удерживайте строку и перетащите её", "Откройте «⋯» и выберите «Перенести»"),
        seconds = 32f,
        starts = listOf(0f, 5.2f, 10.0f, 14.5f),
        stills = listOf(3.0f, 8.7f, 11.9f, 17.15f),
        taps = listOf(
            GuideTap(224f, 346f, 1.6f), GuideTap(229f, 231f, 4.0f), GuideTap(150f, 198f, 6.3f), GuideTap(222f, 397f, 8.9f),
            GuideTap(150f, 198f, 11.0f, 12.6f, 150f, 86f), GuideTap(150f, 86f, 15.4f),
            GuideTap(228f, 145f, 16.35f), GuideTap(194f, 267f, 17.3f),
            GuideTap(210f, 399f, 25.7f), GuideTap(190f, 278f, 27.7f),
        ),
        tips = listOf(
            GuideTip(2.4f, 3.8f, 150f, false, "Выберите ссылку, QR-код или файл"),
            GuideTip(7.1f, 8.4f, 240f, true, "Срок задаёт владелец сервера"),
            GuideTip(12.9f, 14.3f, 222f, true, "Первые три — на главном экране"),
            GuideTip(17.9f, 19.3f, 320f, true, "Отсканируйте на новом телефоне"),
            GuideTip(28.9f, 31.3f, 176f, true, "Профиль удалён с этого телефона"),
        ),
        moves = listOf(
            GuideMove(0f, 0.01f, GuidePlace.LIST), GuideMove(1.7f, 2.3f, GuidePlace.BOTTOM), GuideMove(4.1f, 4.7f, GuidePlace.LIST),
            GuideMove(6.4f, 7.0f, GuidePlace.BOTTOM), GuideMove(9.1f, 9.7f, GuidePlace.LIST), GuideMove(15.5f, 16.1f, GuidePlace.BOTTOM),
            GuideMove(28.0f, 28.6f, GuidePlace.LIST),
        ),
        // The scan and what came of it.
        focus = listOf(9.7f..10.2f, 16.45f..17.3f, 20.0f..21.7f, 22.3f..23.6f, 25.85f..27.7f),
    ) { at ->
        val work by remember { derivedStateOf { at() >= 8.95f } }
        ListScreen("Профили") {
            // The third goes up under the finger and pushes the other two one row down, one after the other.
            val up: (Float) -> Float = { 112f * part(it, 11.15f, 12.5f) }
            val moved by remember { derivedStateOf { at() >= 28.5f } }
            // Moved to the new phone, it leaves this one: the others take its place.
            val gone: (Float) -> Float = { part(it, 28.5f, 28.9f) }
            ProfilePicture("Дом", "30 дней", 64f, { !work || moved }) { translationY = (56f * (part(up(at()), 60f, 110f) - gone(at()))).dp.toPx() }
            ProfilePicture("Дача", "12 дней", 120f, { false }) { translationY = (56f * (part(up(at()), 10f, 55f) - gone(at()))).dp.toPx() }
            val held: (Float) -> Float = { during(it, 10.95f, 12.85f) }
            ProfilePicture("Работа", "24 дня", 176f, { work }, lift = { held(at()) }) {
                val t = at()
                translationY = -up(t).dp.toPx(); alpha = part(t, 4.4f, 4.8f) * (1 - part(t, 28.3f, 28.6f)); scaleX = 1 + 0.03f * held(t); scaleY = scaleX
                shadowElevation = 10.dp.toPx() * held(t); shape = RowShape
            }
            BarButton("Добавить профиль")
        }
        GuideTabs(1)
        val add: (Float) -> Float = { part(it, 1.75f, 2.25f) * (1 - part(it, 4.15f, 4.55f)) }
        val card: (Float) -> Float = { maxOf(part(it, 6.45f, 6.95f) * (1 - part(it, 9.1f, 9.5f)), part(it, 15.55f, 16.05f) * (1 - part(it, 27.9f, 28.3f))) }
        GuideDim { maxOf(add(at()), card(at())) }
        GuideWindow({ 1 - add(at()) }) { AddPicture() }
        GuideWindow({ 1 - card(at()) }, 334.dp) {
            val code by remember { derivedStateOf { at() >= 17.4f } }
            val active by remember { derivedStateOf { at() >= 12f } }
            if (code) CodePicture(at) else CardPicture(active)
        }
        val menu by remember { derivedStateOf { at() in 16.45f..<17.4f } }
        if (menu) ProfileMenuPicture()
        NewPhone(at)
        val confirm by remember { derivedStateOf { at() in 25.8f..<27.8f } }
        if (confirm) TransferConfirmationPicture()
    }
}

@Composable
private fun ColumnScope.CardPicture(active: Boolean) {
    val scheme = MaterialTheme.colorScheme
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Label("Работа", 17.sp, weight = FontWeight.Bold)
        if (active) Label("Активный", 11.sp, Modifier.background(mainColor().copy(alpha = 0.14f), CircleShape).padding(horizontal = 8.dp, vertical = 2.dp), FontWeight.SemiBold, mainColor())
        Spacer(Modifier.weight(1f))
        Box(Modifier.size(28.dp).background(scheme.onSurface.copy(alpha = 0.06f), CircleShape), Alignment.Center) {
            Picture(Icons.Rounded.MoreHoriz, 18.dp, mainColor())
        }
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
    Column(Modifier.fillMaxWidth().background(scheme.onSurface.copy(alpha = 0.07f), RoundedCornerShape(14.dp)).padding(12.dp), Arrangement.spacedBy(6.dp)) {
        Label("СЕРВЕР", 10.sp, weight = FontWeight.SemiBold, color = scheme.onSurfaceVariant)
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Label("Пинг", 12.sp, color = scheme.onSurfaceVariant)
            Label("43 мс", 12.sp, weight = FontWeight.SemiBold)
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Label("Устройства", 12.sp, color = scheme.onSurfaceVariant)
            Label("1 из 3", 12.sp, weight = FontWeight.SemiBold)
        }
    }
    Box(Modifier.weight(1f))
    if (!active) GuideButton("Сделать активным")
}

@Composable
private fun BoxScope.ProfileMenuPicture() {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.align(Alignment.TopEnd).offset((-18).dp, 165.dp).size(158.dp, 156.dp)
        .background(scheme.surfaceVariant, RoundedCornerShape(14.dp))
        .border(1.dp, scheme.outlineVariant, RoundedCornerShape(14.dp)).padding(vertical = 6.dp)) {
        for (action in ProfileAction.entries) {
            val color = if (action == ProfileAction.Delete) scheme.error else scheme.onSurface
            Row(Modifier.fillMaxWidth().height(36.dp).padding(horizontal = 12.dp),
                Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                Picture(action.icon, 16.dp, color)
                Label(action.label, 12.sp, weight = FontWeight.Medium, color = color)
            }
        }
    }
}

@Composable
private fun BoxScope.TransferConfirmationPicture() {
    val scheme = MaterialTheme.colorScheme
    GuideDim { .45f }
    Column(Modifier.align(Alignment.TopCenter).offset(y = 156.dp).size(226.dp, 146.dp)
        .background(scheme.surface, RoundedCornerShape(18.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Label("Завершить перенос?", 15.sp, weight = FontWeight.Bold)
        Label("Проверьте профиль на новом телефоне. На этом он удалится.", 11.sp)
        Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(20.dp, Alignment.End)) {
            Label("Отмена", 12.sp)
            Label("Завершить", 12.sp, weight = FontWeight.Bold, color = scheme.error)
        }
    }
}

/** A real code: a camera pointed at the film opens the page of the application, not a profile. */
@Composable
private fun ColumnScope.CodePicture(at: () -> Float) {
    val code = remember { com.wdtt.client.ui.components.surface.encodeQrMatrix(AboutLinks.SOURCE) }
    Label("Перенос на другое устройство", 13.5.sp, weight = FontWeight.Bold)
    Spacer(
        Modifier.align(Alignment.CenterHorizontally).size(154.dp).graphicsLayer { alpha = part(at(), 17.4f, 17.7f) }.drawWithCache {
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
    Box(Modifier.weight(1f))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        GuideButton("Скопировать ссылку", main = false)
        GuideButton("Завершить перенос", main = false, tint = MaterialTheme.colorScheme.error)
    }
}

/** The new phone: comes over the code, reads it through its camera and has the profile. */
@Composable
private fun BoxScope.NewPhone(at: () -> Float) {
    val shown by remember { derivedStateOf { at() in 19.3f..25.2f } }
    if (!shown) return
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(24.dp)
    val away: (Float) -> Float = { 1 - part(it, 19.3f, 20.0f) + part(it, 24.5f, 25.1f) }
    Box(
        // The middle of its camera is over the middle of the code.
        Modifier.align(Alignment.TopCenter).offset(y = 108.dp).size(196.dp, 320.dp)
            .graphicsLayer { translationX = 236.dp.toPx() * away(at()); rotationZ = 9f * away(at()) }.clip(shape),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val t = at()
            val c = Offset(size.width / 2, 129.dp.toPx())
            val half = 86.dp.toPx()
            val hole = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(c.x - half, c.y - half, c.x + half, c.y + half, androidx.compose.ui.geometry.CornerRadius(18.dp.toPx()))) }
            clipPath(hole, androidx.compose.ui.graphics.ClipOp.Difference) { drawRect(Color.Black.copy(alpha = 0.78f)) }
            // The corners of the frame turn green once the code is read.
            val read = part(t, 21.4f, 21.6f)
            val ink = lerp(Color.White, PingColors.Good, read)
            val arm = 24.dp.toPx(); val pen = 3.5.dp.toPx(); val at0 = half - 1.dp.toPx() + 3.dp.toPx() * read
            for (sx in listOf(-1f, 1f)) for (sy in listOf(-1f, 1f)) {
                val p = c + Offset(sx * at0, sy * at0)
                drawLine(ink, p, p - Offset(sx * arm, 0f), pen, StrokeCap.Round); drawLine(ink, p, p - Offset(0f, sy * arm), pen, StrokeCap.Round)
            }
            val y = c.y - half + 2 * half * (0.5f - 0.5f * kotlin.math.cos((t - 20.0f).coerceAtLeast(0f) * 4.5f))
            drawLine(PingColors.Good.copy(alpha = 0.9f * part(t, 20.0f, 20.2f) * (1 - read)), Offset(c.x - half * 0.9f, y), Offset(c.x + half * 0.9f, y), 2.dp.toPx(), StrokeCap.Round)
        }
        Label("Наведите камеру на QR-код", 11.sp, Modifier.align(Alignment.TopCenter).offset(y = 236.dp), FontWeight.Medium, Color.White)
        // Its own list, with the profile and the rest of its term.
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = part(at(), 21.75f, 22.1f) }.background(scheme.background)) {
            Label("Профили", 18.sp, Modifier.offset(x = 18.dp, y = 50.dp), FontWeight.Bold, mainColor())
            Row(
                Modifier.align(Alignment.TopCenter).offset(y = 84.dp).size(166.dp, 48.dp).graphicsLayer { val k = part(at(), 22.0f, 22.4f); alpha = k; scaleX = 0.9f + 0.1f * k; scaleY = scaleX }
                    .background(scheme.onSurface.copy(alpha = 0.08f), RowShape).padding(horizontal = 12.dp),
                Arrangement.SpaceBetween, Alignment.CenterVertically,
            ) {
                Label("Работа", 13.sp, weight = FontWeight.SemiBold)
                Column(horizontalAlignment = Alignment.End) {
                    Label("Активный", 11.sp, weight = FontWeight.SemiBold, color = mainColor())
                    Label("24 дня", 11.sp, color = scheme.onSurfaceVariant)
                }
            }
            Canvas(Modifier.align(Alignment.TopCenter).offset(y = 168.dp).size(56.dp)) {
                val k = part(at(), 22.4f, 22.9f)
                drawCircle(PingColors.Good.copy(alpha = 0.18f * k))
                val a = Offset(size.width * 0.29f, size.height * 0.52f); val b = Offset(size.width * 0.44f, size.height * 0.67f); val c = Offset(size.width * 0.72f, size.height * 0.36f)
                if (k > 0f) drawLine(PingColors.Good, a, a + (b - a) * (k / 0.4f).coerceAtMost(1f), 4.dp.toPx(), StrokeCap.Round)
                if (k > 0.4f) drawLine(PingColors.Good, b, b + (c - b) * ((k - 0.4f) / 0.6f), 4.dp.toPx(), StrokeCap.Round)
            }
            Label("Подписка перенесена", 13.sp, Modifier.align(Alignment.TopCenter).offset(y = 236.dp).graphicsLayer { alpha = part(at(), 22.5f, 22.8f) }, FontWeight.SemiBold)
        }
        Label(
            "Новый телефон", 11.sp,
            Modifier.align(Alignment.TopCenter).offset(y = 14.dp).background(com.wdtt.client.ui.theme.levelLook()?.button ?: scheme.primary, CircleShape).padding(horizontal = 12.dp, vertical = 4.dp),
            FontWeight.SemiBold, com.wdtt.client.ui.theme.levelLook()?.onButton ?: scheme.onPrimary,
        )
        Box(Modifier.fillMaxSize().border(6.dp, Color(0xFF05070B), shape).border(1.5.dp, Color(0xFF8A93A3), shape))
    }
}

// ——— «Обход» ———

private const val SITE = "example.com"

private val BypassFilm: GuideFilm by lazy {
    GuideFilm(
        title = "Настройка обхода",
        steps = listOf(
            "Исключите приложение из туннеля", "Или выберите приложения для туннеля",
            "Исключите сайт из туннеля", "Подключитесь заново",
        ),
        seconds = 22.4f,
        starts = listOf(0f, 4.4f, 9.4f, 15.4f),
        stills = listOf(2.9f, 8.6f, 12.45f, 17.65f),
        taps = listOf(
            GuideTap(215f, 194f, 1.7f), GuideTap(230f, 122f, 5.6f), GuideTap(215f, 244f, 7.3f), GuideTap(222f, 78f, 10.2f),
            GuideTap(232f, 354f, 13.0f), GuideTap(47f, 399f, 16.2f), GuideTap(164f, 194f, 17.6f), GuideTap(164f, 194f, 18.8f),
        ),
        tips = listOf(
            GuideTip(2.1f, 3.9f, 218f, true, "Вне туннеля, но может видеть VPN"),
            GuideTip(7.7f, 9.2f, 268f, true, "Через туннель", 215f),
            GuideTip(10.9f, 12.7f, 324f, false, "Введите сайт или IP-адрес", 90f),
            GuideTip(13.6f, 15.1f, 210f, true, "Открывается вне туннеля"),
            GuideTip(20.3f, 22.0f, 252f, true, "Изменения применены"),
        ),
        moves = listOf(GuideMove(0f, 0.01f, GuidePlace.LIST), GuideMove(15.3f, 15.9f, GuidePlace.TABS), GuideMove(16.4f, 17.0f, GuidePlace.HOME)),
        // The words under the choice.
        focus = listOf(0f..1.1f, 5.8f..6.7f),
    ) { at ->
        GuideTurn(at, 16.3f, 2, home = {
            val state by remember { derivedStateOf { at().let { if (it < 17.7f) 2 else if (it < 18.9f) 0 else if (it < 20.1f) 1 else 2 } } }
            // On from the first: the light stood all round before the film came here.
            val first by remember { derivedStateOf { at() < 17.7f } }
            GuideHome(
                at, state, listOf("Не подключено", "Подключение…", "Подключено")[state], if (first) 14f else 18.9f, if (first) 15f else 20.1f,
                { maxOf(pressAt(it, 17.6f), pressAt(it, 18.8f)) }, off = 17.7f,
            )
        }) { ListScreen("Обход") { BypassPicture(at) } }
    }
}

@Composable
private fun BoxScope.BypassPicture(at: () -> Float) {
    val scheme = MaterialTheme.colorScheme
    val only by remember { derivedStateOf { at() >= 5.7f } }
    val sites by remember { derivedStateOf { at() >= 10.3f } }
    val added by remember { derivedStateOf { at() >= 13.1f } }
    Choice(60f, listOf("Приложения", "Сайты"), if (sites) 1 else 0)
    if (sites) {
        Hint(100f, "Сайты и IP-адреса из списка открываются вне туннеля.")
        if (added) {
            val come: androidx.compose.ui.graphics.GraphicsLayerScope.() -> Unit = { alpha = part(at(), 13.1f, 13.4f) }
            Hint(130f, "Изменения применяются при следующем подключении.", mainColor(), Modifier.graphicsLayer(come))
            RowPicture(164f, come) { Label(SITE, 13.sp, weight = FontWeight.SemiBold) }
        } else Label("Список пуст.", 12.sp, Modifier.align(Alignment.TopCenter).offset(y = 200.dp), color = scheme.onSurfaceVariant)
        val typed by remember { derivedStateOf { if (added) "" else SITE.take((((at() - 11.4f) / 1.0f).coerceIn(0f, 1f) * SITE.length).toInt()) } }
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
    val bank by remember { derivedStateOf { at() >= 1.75f } }
    val maps by remember { derivedStateOf { at() >= 7.35f } }
    Choice(102f, listOf(if (bank) "Мимо туннеля 1" else "Мимо туннеля", if (maps) "Только выбранные 1" else "Только выбранные"), if (only) 1 else 0, 10f)
    Hint(142f, if (only) "Через туннель работают только выбранные приложения." else "Выбранные приложения работают вне туннеля.")
    listOf("Банк" to Color(0xFF2FA36B), "Карты" to Color(0xFFE08A2E), "Почта" to Color(0xFF7A6BE0)).forEachIndexed { i, (name, color) ->
        RowPicture(172f + 50f * i) {
            Box(Modifier.size(28.dp).background(color, RoundedCornerShape(8.dp)), Alignment.Center) { Label(name.take(1), 14.sp, weight = FontWeight.Bold, color = Color.White) }
            Label(name, 13.sp, Modifier.weight(1f), FontWeight.SemiBold)
            SwitchPicture {
                val t = at()
                when (i) {
                    0 -> part(t, 1.7f, 1.9f) * (1 - part(t, 5.6f, 5.8f))
                    1 -> part(t, 7.3f, 7.5f)
                    else -> 0f
                }
            }
        }
    }
    Row(
        Modifier.align(Alignment.TopCenter).offset(y = 326.dp).size(228.dp, 40.dp).background(scheme.onSurface.copy(alpha = 0.09f), CircleShape).padding(horizontal = 14.dp),
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) { Picture(Icons.Outlined.Search, 15.dp, scheme.onSurfaceVariant); Label("Поиск", 12.sp, color = scheme.onSurfaceVariant) }
}

/** What the lines under the choice of the screen say, in two lines at most. */
@Composable
private fun BoxScope.Hint(y: Float, text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant, layer: Modifier = Modifier) =
    Label(text, 9.5.sp, Modifier.align(Alignment.TopCenter).offset(y = y.dp).size(224.dp, 27.dp).then(layer), color = color)

// ——— Shared parts ———

/** A tab with a title, the button that opens this film again and its list. */
@Composable
private fun BoxScope.ListScreen(title: String, content: @Composable BoxScope.() -> Unit) {
    Label(title, 20.sp, Modifier.align(Alignment.TopStart).offset(x = 20.dp, y = 27.dp), FontWeight.Bold, mainColor())
    Box(Modifier.align(Alignment.TopEnd).offset((-16).dp, 28.dp).size(26.dp).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f), CircleShape), Alignment.Center) {
        Picture(Icons.AutoMirrored.Outlined.HelpOutline, 15.dp, MaterialTheme.colorScheme.onSurface)
    }
    content()
}

private val RowShape = RoundedCornerShape(14.dp)

/** A row of a list; [lift] — how far it is raised over the others. */
@Composable
private fun BoxScope.RowPicture(y: Float, layer: androidx.compose.ui.graphics.GraphicsLayerScope.() -> Unit = {}, lift: () -> Float = { 0f }, content: @Composable RowScope.() -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        // Opaque: a lifted row passes over the others.
        Modifier.align(Alignment.TopCenter).offset(y = y.dp).size(228.dp, 44.dp).graphicsLayer(layer)
            .drawBehind { drawRoundRect(lerp(scheme.background, scheme.onSurface, 0.07f + 0.06f * lift()), cornerRadius = androidx.compose.ui.geometry.CornerRadius(14.dp.toPx())) }.padding(horizontal = 12.dp),
        Arrangement.spacedBy(10.dp), Alignment.CenterVertically, content,
    )
}

@Composable
private fun BoxScope.ProfilePicture(name: String, term: String, y: Float, active: () -> Boolean, lift: () -> Float = { 0f }, layer: androidx.compose.ui.graphics.GraphicsLayerScope.() -> Unit = {}) = RowPicture(y, layer, lift) {
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) { Label(name, 13.sp, weight = FontWeight.SemiBold); Bar(62.dp, 5.dp) }
    Column(horizontalAlignment = Alignment.End) {
        if (active()) Label("Активный", 11.sp, weight = FontWeight.SemiBold, color = mainColor())
        Label(term, 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun BoxScope.BarButton(text: String) = Box(Modifier.align(Alignment.TopCenter).offset(y = 325.dp).size(228.dp, 42.dp)) { GuideButton(text, icon = Icons.Outlined.Add) }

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
