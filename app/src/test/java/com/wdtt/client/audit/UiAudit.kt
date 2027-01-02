package com.wdtt.client.audit

import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.net.Uri
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontFamily
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.wdtt.client.ConnectionPipelineState
import com.wdtt.client.ConnectionStep
import com.wdtt.client.MainActivity
import com.wdtt.client.ProfilesStore
import com.wdtt.client.Sample
import com.wdtt.client.SettingsStore
import com.wdtt.client.Snapshot
import com.wdtt.client.TunnelManager
import com.wdtt.client.VkAccountProfile
import com.wdtt.client.lite.AppUpdate
import com.wdtt.client.lite.ConnectMethod
import com.wdtt.client.lite.LiteSettings
import com.wdtt.client.lite.PowerLevel
import com.wdtt.client.lite.RawLog
import com.wdtt.client.lite.SubscriptionInfo
import com.wdtt.client.lite.UpdateDownload
import com.wdtt.client.lite.Whitelists
import com.wdtt.client.testing.FakeAndroidKeyStore
import com.wdtt.client.testing.shownList
import com.wdtt.client.testing.tab
import com.wdtt.client.ui.home.SignalHistory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowNetwork
import java.io.File

/**
 * Walks every screen, sheet and state of the real app and writes what is on it: each text with
 * its font, size, lines and cuts, each control with its touch area and label (TSV), and a
 * picture. Not an assertion: the tables are for review (build/outputs/roborazzi/audit).
 */
abstract class UiAuditBase(
    private val dir: String,
    private val level: PowerLevel,
    private val glass: Boolean,
    /** The New Year decoration, whatever the date is. */
    private val festive: Boolean = false,
) {
    @get:Rule val compose = createEmptyComposeRule()

    private val ctx get() = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val out = File("build/outputs/roborazzi/audit/$dir")
    private val texts = StringBuilder("screen\twin\ttext\tfamily\tsp\tweight\tls\tlines\toverflow\tellipsis\tbroken\tl\tt\tr\tb\tcl\tct\tcr\tcb\n")
    private val touch = StringBuilder("screen\twin\tlabel\trole\tenabled\tw\th\ttw\tth\tl\tt\tr\tb\n")
    private val notes = StringBuilder()
    private var n = 0

    private fun settle(rounds: Int = 5) = repeat(rounds) {
        Thread.sleep(60)
        ShadowLooper.idleMainLooper()
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeBy(200)
    }

    private fun nodes(merged: Boolean): List<SemanticsNode> =
        compose.onAllNodes(SemanticsMatcher("any") { true }, useUnmergedTree = !merged).fetchSemanticsNodes(atLeastOneRootRequired = false)

    private fun look(name: String) {
        val screen = "%02d_%s".format(n++, name)
        runCatching { captureScreenRoboImage("${out.path}/$screen.png") }.onFailure { notes.append("$screen: shot $it\n") }
        val density = ctx.resources.displayMetrics.density
        val roots = LinkedHashMap<Any, Int>()
        fun win(node: SemanticsNode) = roots.getOrPut(node.root ?: node) { roots.size }
        for (node in nodes(merged = false)) {
            val clip = node.boundsInRoot
            if (clip.width <= 0f || clip.height <= 0f) continue
            val at = node.positionInRoot
            val results = mutableListOf<TextLayoutResult>()
            node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
            val r = results.firstOrNull() ?: continue
            val text = r.layoutInput.text.text
            if (text.isBlank()) continue
            val s = r.layoutInput.style
            val family = when (val f = s.fontFamily) {
                null -> "SYSTEM"; FontFamily.Monospace -> "mono"; FontFamily.Default -> "SYSTEM"
                else -> if ("FontList" in f.javaClass.simpleName) "inter" else f.toString()
            }
            var broken = 0
            for (line in 0 until r.lineCount - 1) {
                val e = r.getLineEnd(line)
                if (e in 1 until text.length && text[e - 1].isLetterOrDigit() && text[e].isLetterOrDigit()) broken++
            }
            val ell = (0 until r.lineCount).any { r.isLineEllipsized(it) }
            texts.append(listOf(screen, win(node), text.replace("\n", "⏎").replace("\t", " ").take(120), family, s.fontSize.value,
                s.fontWeight?.weight ?: 400, s.letterSpacing.let { if (it.isSp) it.value else 0f }, r.lineCount, r.multiParagraph.didExceedMaxLines || r.multiParagraph.height > r.size.height + 1.5f || (0 until r.lineCount).any { r.multiParagraph.getLineWidth(it) > r.size.width + 1.5f }, ell, broken,
                at.x.toInt(), at.y.toInt(), (at.x + node.size.width).toInt(), (at.y + node.size.height).toInt(),
                clip.left.toInt(), clip.top.toInt(), clip.right.toInt(), clip.bottom.toInt()).joinToString("\t")).append('\n')
        }
        for (node in nodes(merged = true)) {
            val c = node.config
            if (SemanticsActions.OnClick !in c && SemanticsActions.SetProgress !in c && SemanticsActions.SetText !in c) continue
            val clip = node.boundsInRoot
            if (clip.width <= 0f || clip.height <= 0f) continue
            val label = (c.getOrNull(SemanticsProperties.ContentDescription).orEmpty() + c.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
                listOfNotNull(c.getOrNull(SemanticsProperties.EditableText)?.text, c.getOrNull(SemanticsProperties.StateDescription))).joinToString(" | ").replace("\n", "⏎")
            val t = node.touchBoundsInRoot
            touch.append(listOf(screen, win(node), label.take(120), c.getOrNull(SemanticsProperties.Role) ?: "-", SemanticsProperties.Disabled !in c,
                "%.0f".format(node.size.width / density), "%.0f".format(node.size.height / density), "%.0f".format(t.width / density), "%.0f".format(t.height / density),
                clip.left.toInt(), clip.top.toInt(), clip.right.toInt(), clip.bottom.toInt()).joinToString("\t")).append('\n')
        }
    }

    /** One step of the walk: what fails is written down, the walk goes on. */
    private fun step(name: String, wait: Int = 6, look: Boolean = true, act: () -> Unit) {
        runCatching { act(); settle(wait) }.onFailure { notes.append("$name: ${it.javaClass.simpleName} ${it.message?.lineSequence()?.take(2)?.joinToString(" ")}\n") }
        if (look) runCatching { look(name) }.onFailure { notes.append("$name look: $it\n") }
    }

    private fun shown(m: SemanticsMatcher): androidx.compose.ui.test.SemanticsNodeInteraction {
        val all = compose.onAllNodes(m)
        val found = all.fetchSemanticsNodes()
        val i = found.indexOfLast { it.boundsInRoot.width > 0 && it.boundsInRoot.height > 0 }
        check(i >= 0) { "no visible node: ${m.description} (${found.size} in all)" }
        return all[i]
    }

    private fun press(label: String) {
        val m = (hasText(label) or hasContentDescription(label)) and hasClickAction()
        val seen = compose.onAllNodes(m).fetchSemanticsNodes()
        // In a sheet the button may lie below the edge: swipe the sheet up to it. (performScrollTo
        // never returns while the clock is held.)
        repeat(8) {
            if (compose.onAllNodes(m).fetchSemanticsNodes().any { it.boundsInRoot.height > 2 && it.boundsInRoot.width > 0 } || seen.isEmpty()) return@repeat
            val lists = compose.onAllNodes(androidx.compose.ui.test.hasScrollAction())
            val i = lists.fetchSemanticsNodes().indexOfLast { it.boundsInRoot.height > 0 }
            if (i >= 0) lists[i].performTouchInput { swipeUp(startY = height * 0.7f, endY = height * 0.3f, durationMillis = 200) }
            settle(3)
        }
        shown(m).performClick()
    }
    private fun back() { androidx.test.espresso.Espresso.pressBackUnconditionally(); settle(5) }

    private fun scrollTo(label: String) {
        repeat(14) {
            val f = compose.onAllNodes(hasText(label)).fetchSemanticsNodes().filter { it.boundsInRoot.height > 0 && it.boundsInRoot.width > 0 }
            if (f.isNotEmpty()) return
            compose.shownList().performTouchInput { swipeUp(startY = height * 0.7f, endY = height * 0.3f, durationMillis = 200) }
            settle(2)
        }
    }

    private fun seed() = runBlocking {
        FakeAndroidKeyStore.install()
        // A build with the key of the reports names the journal differently: the same screens with and without it.
        com.wdtt.client.report.ReportSender.available = false
        val store = ProfilesStore(ctx)
        store.profiles.first().forEach { store.deleteProfile(it.id) }
        val home = store.createProfile("Дом", "203.0.113.10:56002", "AbCdEfGhIjKlMnOpQrStUvWxYz0123456789abcdefg", 18, 9000, "secret")
        store.createProfile("Работа и длинное название профиля", "198.51.100.7", "", 9, 9000, "secret2")
        store.applyProfile(ctx, home.id)
        val lite = LiteSettings(ctx)
        lite.savePowerLevel(level)
        lite.saveSimpleMode(!glass)
        lite.saveConnectMethod(ConnectMethod.Teams)
        SettingsStore(ctx).saveBypassRoutes("example.com\n*.example.org\n203.0.113.0/24\nvery-long-subdomain.of-some-service.example.com")
        SettingsStore(ctx).saveExcludedApps("org.example.a0,org.example.a1,org.example.a2")
        SettingsStore(ctx).saveAllowedApps("org.example.a3")
        lite.saveTrustedWifi(true)
        lite.addTrustedSsid("Домашняя сеть")
        lite.saveSubscription(home.id, SubscriptionInfo(expiresAt = System.currentTimeMillis() / 1000 + 23 * 86400 + 3600,
            maxDevices = 2, boundDevices = 1, checkedAt = System.currentTimeMillis()))
        val pm = shadowOf(ctx.packageManager)
        listOf("Банк", "Карты и навигация", "Приложение с очень длинным названием для проверки", "Почта", "Музыка", "Браузер", "Заметки", "Календарь").forEachIndexed { i, label ->
            pm.installPackage(PackageInfo().apply {
                packageName = "org.example.a$i"
                applicationInfo = ApplicationInfo().apply { packageName = "org.example.a$i"; name = label; nonLocalizedLabel = label }
            })
        }
        com.wdtt.client.ui.apps.InstalledApps.forget()
        VkAccountProfile.fetcher = { VkAccountProfile.Profile(123456789, "Александр", "Константинопольский") }
        SignalHistory.clear()
        shadowOf(ctx.getSystemService(android.telephony.TelephonyManager::class.java)!!).setNetworkOperatorName("МегаФон")
        RawLog.clear()
        RawLog.marker("запуск клиента: режим rawtun, потоков 18")
        RawLog.add("2026/11/21 08:00:01.000 [КЛИЕНТ] Режим: rawtun")
        repeat(3) { RawLog.add("2026/11/21 08:00:03.000 [СЕТЬ] Ошибка: сервер не отвечает, i/o timeout") }
        RawLog.add("2026/11/21 08:00:03.000 [СТАТИСТИКА] Активных: 18 | Трафик: 0.55 МБ | ↓0.32 МБ / ↑0.23 МБ | Пинг: 25 мс")
    }

    private fun badge(id: Int, detected: Boolean) {
        val network = ShadowNetwork.newInstance(id)
        Whitelists.pretend(network, detected = detected, since = if (detected) System.currentTimeMillis() - 2_520_000 else 0L)
        com.wdtt.client.lite.DefaultNetwork.override = com.wdtt.client.lite.DefaultNetwork.Info(network, cellular = true)
    }

    private fun sessionData() {
        val history = TunnelManager::class.java.getDeclaredField("history").apply { isAccessible = true }.get(TunnelManager)
        @Suppress("UNCHECKED_CAST")
        val state = history.javaClass.getDeclaredField("state").apply { isAccessible = true }.get(history) as MutableStateFlow<Snapshot>
        val now = android.os.SystemClock.elapsedRealtime()
        state.value = Snapshot((0..200).map { i -> Sample(now - (200 - i) * 3000L, i * 6.0 + 10 * kotlin.math.sin(i / 4.0), i * 1.5 + 3 * kotlin.math.sin(i / 3.0), 38L + i * 13 % 49) }, 2, 18_000)
    }

    private val release = AppUpdate.Release("1.7.0", "Новое:\n- Первая новая функция приложения.\n- Вторая новая функция с описанием на две строки, чтобы проверить перенос.\n\nИсправления:\n- Исправлена ошибка.",
        "qwdtt-client-1.7.0-arm64-v8a.apk", "https://example.com/a.apk", null, "https://example.com")

    protected fun walk() {
        out.deleteRecursively(); out.mkdirs()
        seed()
        if (festive) com.wdtt.client.ui.festive.festiveDateOverride = java.time.LocalDate.of(2027, 1, 1)
        compose.mainClock.autoAdvance = false
        val lite = LiteSettings(ctx)
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            settle(10)
            step("home_off") {}
            // States of the main screen.
            val raw = { cur: ConnectionStep, done: Set<ConnectionStep>, failed: ConnectionStep? ->
                ConnectionPipelineState(current = cur, completed = done, failed = failed, visible = true)
            }
            listOf(ConnectionStep.DNS, ConnectionStep.VK, ConnectionStep.RAW).forEach { s ->
                step("connecting_${s.name}", 3) {
                    TunnelManager.isConnecting.value = true
                    TunnelManager.connectionPipeline.value = raw(s, ConnectionStep.entries.filter { it.order < s.order }.toSet(), null)
                }
            }
            step("vk_wait", 3) { TunnelManager.vkWait.value = true }
            step("stage_failed") { TunnelManager.vkWait.value = false; TunnelManager.isConnecting.value = false
                TunnelManager.connectionPipeline.value = raw(ConnectionStep.TURN, setOf(ConnectionStep.DNS, ConnectionStep.VK), ConnectionStep.TURN) }
            step("vpn_taken") { TunnelManager.connectionPipeline.value = ConnectionPipelineState(); TunnelManager.stopNotice.value = TunnelManager.NOTICE_VPN_TAKEN }
            step("attempts_over") { TunnelManager.stopNotice.value = com.wdtt.client.ReconnectPolicy.STOP_NOTICE }
            step("fatal_error") { TunnelManager.stopNotice.value = null; TunnelManager.lastFatalError.value = "Пароль привязан к другому устройству." }
            back()
            step("trusted_pause") { TunnelManager.lastFatalError.value = null; TunnelManager.trustedPause.value = "Домашняя сеть" }
            step("connected") {
                TunnelManager.trustedPause.value = null
                TunnelManager.running.value = true
                TunnelManager.connectedSinceMs.value = System.currentTimeMillis() - 36_754_000
                TunnelManager.pingMs.value = 134
                TunnelManager.trafficDownMb.value = 12312.4
                TunnelManager.trafficUpMb.value = 1241.2
                TunnelManager.downActive.value = true
                sessionData()
            }
            for ((label, name) in listOf("Время" to "time", "Трафик" to "traffic", "Пинг" to "ping")) {
                step("sheet_$name", 8) { sessionData(); shown(hasText(label, substring = true) and hasClickAction() or (hasContentDescription(label, substring = true) and hasClickAction())).performClick() }
                back()
            }
            step("whitelists_found") { badge(105, true) }
            step("sheet_whitelists_found", 8) { shown(hasContentDescription("белые списки", substring = true, ignoreCase = true) and hasClickAction()).performClick() }
            back()
            step("reconnecting") { TunnelManager.isReconnecting.value = true }
            step("home_clear", 3) {
                TunnelManager.isReconnecting.value = false; TunnelManager.running.value = false
                badge(106, false)
                val end = android.os.SystemClock.elapsedRealtime()
                (0 until 30).forEach { SignalHistory.add(end - (29 - it) * 10_000L, it % 5, -120 + it % 5 * 11) }
            }
            step("sheet_whitelists_clear", 8) { shown(hasContentDescription("белые списки", substring = true, ignoreCase = true) and hasClickAction()).performClick() }
            back()
            // Profile sheets.
            // Two profiles: the chip opens the list, the card is on «Профили».
            step("profile_menu", 6) { shown(hasContentDescription("Выбрать профиль") and hasClickAction()).performClick() }
            back()
            step("profiles_for_sheet", 6, look = false) { compose.tab("Профили").performClick() }
            step("profile_sheet", 10) { shown(hasText("Дом") and hasText("Активный") and hasClickAction()).performClick() }
            step("profile_edit_menu") { shown(hasContentDescription("Действия с профилем")).performClick() }
            step("profile_edit") { press("Изменить") }
            back(); 
            step("profile_sheet_again", 4, look = false) { if (compose.onAllNodes(hasContentDescription("Действия с профилем")).fetchSemanticsNodes().isEmpty()) shown(hasText("Дом") and hasText("Активный") and hasClickAction()).performClick() }
            step("transfer_menu") { shown(hasContentDescription("Действия с профилем")).performClick() }
            step("transfer", 8) { press("Перенести") }
            step("transfer_confirm") { press("Завершить перенос") }
            back(); back(); back()
            step("home_again", 6, look = false) { compose.tab("Главная").performClick() }
            step("about") { shown(hasContentDescription("qWDTT Client")).performTouchInput { longClick(durationMillis = com.wdtt.client.ui.home.LOGO_HOLD_MS + 300) } }
            step("whats_new") { press("Что нового") }
            back(); settle(3)
            // Profiles.
            step("profiles") { compose.tab("Профили").performClick() }
            step("profiles_add") { press("Добавить профиль") }
            step("profiles_subscription") { press("Добавить подписку по ссылке") }
            back(); back()
            step("import_preview", 14) { MainActivity.pendingFileUri.value = Uri.parse("qwdtt://config?name=%D0%A2%D0%B5%D1%81%D1%82&peer=127.0.0.1%3A1&hashes=&workers=18&port=9000&pass=x") }
            back()
            step("other_profile", 8) { shown(hasText("Работа и длинное название профиля", substring = true) and hasClickAction()).performClick() }
            step("profile_delete_menu") { shown(hasContentDescription("Действия с профилем")).performClick() }
            step("profile_delete") { press("Удалить") }
            back(); back()
            // Bypass.
            step("apps", 10) { compose.tab("Обход").performClick() }
            step("apps_search") { shown(hasContentDescription("Поиск")).performClick(); shown(SemanticsMatcher.keyIsDefined(SemanticsActions.SetText)).performTextInput("несуществующее") }
            step("apps_search_cleared", look = false) { press("Очистить") }
            step("apps_only_selected") { shown(hasText("Только выбранные", substring = true) and hasClickAction()).performClick() }
            step("apps_mode_back", look = false) { shown(hasText("Мимо туннеля", substring = true) and hasClickAction()).performClick() }
            step("bypass_transfer") { press("Экспорт и импорт") }
            back()
            step("sites") { shown(hasText("Сайты") and hasClickAction()).performClick() }
            step("sites_invalid") { shown(SemanticsMatcher.keyIsDefined(SemanticsActions.SetText)).performTextInput("не адрес!"); press("Добавить") }
            step("sites_leave", look = false) { shown(hasText("Приложения") and hasClickAction()).performClick() }
            // Settings.
            step("settings_teams", 8) { compose.tab("Настройки").performClick() }
            step("settings_account_out") { runBlocking { lite.saveConnectMethod(ConnectMethod.Account) } }
            step("settings_signed_in", 8) {
                android.webkit.CookieManager.getInstance().setCookie("https://vk.com", "remixsid=0123456789abcdef")
                runBlocking { lite.saveConnectMethod(ConnectMethod.Account) }
                compose.tab("Главная").performClick(); settle(6)
                scenario.moveToState(androidx.lifecycle.Lifecycle.State.STARTED); scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
                compose.tab("Настройки").performClick()
            }
            step("settings_sign_out") { press("Выйти из аккаунта") }
            back()
            step("update_found", look = false) { AppUpdate.available.value = release }
            repeat(9) { i ->
                step("settings_part$i", 3) { compose.shownList().performTouchInput { swipeUp(startY = height * 0.75f, endY = height * 0.25f, durationMillis = 300) } }
            }
            step("journal") { press("Журнал подключения") }
            step("journal_all") { shown(hasText("Все события") and hasClickAction()).performClick() }
            back()
            step("update_running", 4) { UpdateDownload.set(UpdateDownload.State.Running("1.7.0", 0.42f))
                compose.shownList().performTouchInput { swipeDown(startY = height * 0.35f, endY = height * 0.65f, durationMillis = 300) } }
            step("update_failed", 4) { UpdateDownload.set(UpdateDownload.State.Failed("Загрузка не выполнена. Проверьте подключение к интернету.")) }
            step("update_idle", look = false) { UpdateDownload.set(UpdateDownload.State.Idle) }
            // Nothing added yet.
            step("profiles_empty", 8) {
                runBlocking { ProfilesStore(ctx).let { s -> s.profiles.first().forEach { p -> s.deleteProfile(p.id) } } }
                compose.tab("Профили").performClick()
            }
            step("home_no_profile", 8) { compose.tab("Главная").performClick() }
        } finally {
            com.wdtt.client.ui.festive.festiveDateOverride = null
            TunnelManager.running.value = false
            AppUpdate.available.value = null
            android.webkit.CookieManager.getInstance().removeAllCookies(null)
            File(out, "texts.tsv").writeText(texts.toString())
            File(out, "touch.tsv").writeText(touch.toString())
            File(out, "notes.txt").writeText(notes.toString())
        }
    }
}

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h740dp-xhdpi")
class AuditPhoneLight : UiAuditBase("p360_light_glass", PowerLevel.Balanced, true) { @Test fun run() = walk() }

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-night-xhdpi")
class AuditPhoneDarkMax : UiAuditBase("p411_dark_glass_max", PowerLevel.Maximum, true) { @Test fun run() = walk() }

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h740dp-night-xhdpi", fontScale = 1.3f)
class AuditPhoneLargeFont : UiAuditBase("p360_dark_glass_f130", PowerLevel.Maximum, true) { @Test fun run() = walk() }

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w320dp-h640dp-xhdpi")
class AuditSmallSimple : UiAuditBase("p320_light_simple", PowerLevel.Stable, false) { @Test fun run() = walk() }

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h740dp-xhdpi", fontScale = 1.3f)
class AuditSimpleLargeFont : UiAuditBase("p360_light_simple_f130", PowerLevel.Balanced, false) { @Test fun run() = walk() }

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-night-xhdpi", fontScale = 1.15f)
class AuditPhoneMid : UiAuditBase("p393_dark_glass_f115", PowerLevel.Stable, true) { @Test fun run() = walk() }

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-xhdpi", fontScale = 2f)
class AuditHugeFont : UiAuditBase("p393_light_glass_f200", PowerLevel.Balanced, true) { @Test fun run() = walk() }

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h740dp-xhdpi")
class AuditFestiveLight : UiAuditBase("ny_p360_light_glass", PowerLevel.Balanced, true, festive = true) { @Test fun run() = walk() }

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-night-xhdpi", fontScale = 1.3f)
class AuditFestiveDarkMax : UiAuditBase("ny_p411_dark_glass_max_f130", PowerLevel.Maximum, true, festive = true) { @Test fun run() = walk() }

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h740dp-xhdpi")
class AuditFestiveSimple : UiAuditBase("ny_p360_light_simple", PowerLevel.Maximum, false, festive = true) { @Test fun run() = walk() }
