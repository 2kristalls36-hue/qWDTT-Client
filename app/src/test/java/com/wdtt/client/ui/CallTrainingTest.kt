package com.wdtt.client.ui

import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performScrollToIndex
import com.wdtt.client.ui.home.AboutLinks
import com.wdtt.client.ui.home.AccessGuide
import com.wdtt.client.ui.home.TRUSTED_NETWORKS
import com.wdtt.client.ui.home.recordPermissionResult
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import com.wdtt.client.TunnelManager
import com.wdtt.client.testing.shownList
import com.wdtt.client.testing.tab
import com.wdtt.client.ui.home.UserGuide
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.wdtt.client.MainActivity
import com.wdtt.client.lite.LiteSettings
import com.wdtt.client.lite.StartupSettings
import com.wdtt.client.lite.liteStore
import com.wdtt.client.testing.FakeAndroidKeyStore
import com.wdtt.client.ui.home.CallRecoveryText
import com.wdtt.client.ui.home.TunnelNotificationText
import com.wdtt.client.ui.home.BackgroundWorkText
import com.wdtt.client.ui.welcome.WelcomeShow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h740dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CallTrainingTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val lite = LiteSettings(app)
    private val phone = Manifest.permission.READ_PHONE_STATE
    private val notifications = Manifest.permission.POST_NOTIFICATIONS

    @Before fun setup() {
        compose.mainClock.autoAdvance = false
        StartupSettings.resetLaunchForTest()
        FakeAndroidKeyStore.install()
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_TELEPHONY_CALLING, true)
        shadowOf(app).denyPermissions(phone, notifications)
        runBlocking {
            app.liteStore.edit { it.clear() }
            lite.saveSimpleMode(true)
            lite.takeGuide(UserGuide.Start.key)
            lite.saveWhatsNewSeen(com.wdtt.client.BuildConfig.VERSION_NAME)
        }
        StartupSettings.films = true
    }

    @After fun reset() {
        TunnelManager.running.value = false
        StartupSettings.films = false
        StartupSettings.resetLaunchForTest()
        runBlocking { app.liteStore.edit { it.clear() } }
        WelcomeShow.end()
    }

    private fun open() = ActivityScenario.launch<MainActivity>(
        Intent(app, MainActivity::class.java).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    )

    private fun advance() {
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        compose.mainClock.advanceTimeBy(80)
    }

    private fun waitFor(text: String) {
        compose.waitUntil(10_000) {
            advance()
            compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()
        }
        repeat(8) { advance() }
    }

    @Test fun startupRecreationAndConnectionNeverRequestAccess() {
        open().use { activity ->
            repeat(2) { i ->
                if (i > 0) activity.recreate()
                waitFor("Настройки")
                compose.onNodeWithText(CallRecoveryText.GUIDE).assertDoesNotExist()
                activity.onActivity { assertNull(shadowOf(it).lastRequestedPermission) }
            }
            TunnelManager.running.value = true
            repeat(6) { advance() }
            compose.mainClock.advanceTimeBy(10_000)
            advance()
            activity.onActivity {
                assertNull(shadowOf(it).lastRequestedPermission)
                assertNull(shadowOf(it).nextStartedActivity)
            }
            assertFalse(runBlocking { lite.preciseCallDetection.first() })
        }
    }

    @Test @Config(qualifiers = "w320dp-h680dp-xhdpi")
    fun compactPermissionCountFitsBesideTitle() {
        open().use {
            waitFor("Настройки")
            compose.tab("Настройки").performClick()
            repeat(12) { Thread.sleep(30); advance() }
            compose.shownList().performScrollToIndex(1)
            val row = hasText("Разрешения") and hasText(" из ", substring = true)
            compose.waitUntil(10_000) {
                advance()
                compose.onAllNodes(row).fetchSemanticsNodes().isNotEmpty()
            }
            val texts = compose.onNode(row).assertIsDisplayed().fetchSemanticsNode().config[SemanticsProperties.Text]
            assertTrue(texts.any { it.text.matches(Regex("[0-9]+ из [0-9]+")) })
        }
    }

    @Test fun permissionCountRefreshesAfterReturn() {
        open().use { activity ->
            waitFor("Настройки")
            compose.tab("Настройки").performClick()
            repeat(12) { Thread.sleep(30); advance() }
            compose.shownList().performScrollToIndex(1)
            val row = hasText("Разрешения") and hasText("Разрешено ", substring = true)
            compose.waitUntil(10_000) {
                advance()
                compose.onAllNodes(row).fetchSemanticsNodes().isNotEmpty()
            }
            val label = compose.onNode(row).fetchSemanticsNode().config[SemanticsProperties.Text]
                .single { it.text.startsWith("Разрешено ") }.text
            val (allowed, total) = label.removePrefix("Разрешено ").split(" из ").map(String::toInt)
            activity.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
            shadowOf(app).grantPermissions(phone)
            activity.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
            waitFor("Разрешено ${allowed + 1} из $total")
            activity.onActivity { assertNull(shadowOf(it).lastRequestedPermission) }
        }
    }

    private fun settingsRow(title: String) {
        waitFor("Настройки")
        compose.tab("Настройки").performClick()
        repeat(12) { Thread.sleep(30); advance() }
        val training = if (AboutLinks.DONATE.isBlank()) 4 else 5
        compose.shownList().performScrollToIndex(if (title == "Обучение") training else 1)
        fun tap(text: String) {
            waitFor(text)
            compose.onNode(hasText(text) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        }
        when (title) {
            TunnelNotificationText.TITLE, BackgroundWorkText.TITLE -> tap("Разрешения")
            "Пауза в доверенных сетях Wi‑Fi" -> tap(TRUSTED_NETWORKS)
        }
        tap(title)
    }

    @Test fun wifiAsksOnlyForForegroundAndDoesNotChainAnotherRequest() {
        val fine = Manifest.permission.ACCESS_FINE_LOCATION
        val coarse = Manifest.permission.ACCESS_COARSE_LOCATION
        shadowOf(app).denyPermissions(fine, coarse, Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        open().use { activity ->
            settingsRow("Пауза в доверенных сетях Wi‑Fi")
            waitFor("Геолокация для Wi-Fi")
            activity.onActivity { assertNull(shadowOf(it).lastRequestedPermission) }
            compose.onNodeWithText("Не сейчас").performClick()
            repeat(8) { advance() }
            assertFalse(runBlocking { lite.trustedWifi.first() })
            compose.onNodeWithText("Пауза в доверенных сетях Wi‑Fi").performSemanticsAction(SemanticsActions.OnClick)
            waitFor("Геолокация для Wi-Fi")
            compose.onNodeWithText("Продолжить").performClick()
            activity.onActivity {
                val request = shadowOf(it).lastRequestedPermission
                assertEquals(setOf(fine, coarse), request.requestedPermissions.toSet())
                shadowOf(app).grantPermissions(fine, coarse)
                assertTrue(it.activityResultRegistry.dispatchResult(request.requestCode, mapOf(fine to true, coarse to true)))
            }
            waitFor("Доступ к геолокации в фоновом режиме")
            assertTrue(runBlocking { lite.trustedWifi.first() })
            activity.onActivity { assertEquals(setOf(fine, coarse), shadowOf(it).lastRequestedPermission.requestedPermissions.toSet()) }
        }
    }

    @Test fun notificationRequestIsOptionalAndScopedToTheSwitch() {
        open().use { activity ->
            settingsRow(TunnelNotificationText.TITLE)
            waitFor("Доступ к уведомлениям")
            activity.onActivity { assertNull(shadowOf(it).lastRequestedPermission) }
            compose.onNodeWithText("Не сейчас").performClick()
            repeat(8) { advance() }
            activity.onActivity { assertNull(shadowOf(it).lastRequestedPermission) }
            compose.onNodeWithText(TunnelNotificationText.TITLE).performSemanticsAction(SemanticsActions.OnClick)
            waitFor("Доступ к уведомлениям")
            compose.onNodeWithText("Продолжить").performClick()
            activity.onActivity {
                val request = shadowOf(it).lastRequestedPermission
                assertEquals(listOf(notifications), request.requestedPermissions.toList())
                shadowOf(app).grantPermissions(notifications)
                assertTrue(it.activityResultRegistry.dispatchResult(request.requestCode, true))
            }
            waitFor(TunnelNotificationText.ON)
        }
    }

    @Test fun cancelBackgroundExplanationKeepsAndroidSettingsClosed() {
        open().use { activity ->
            settingsRow(BackgroundWorkText.TITLE)
            waitFor("Не сейчас")
            compose.onNodeWithText("Не сейчас").performClick()
            repeat(8) { advance() }
            activity.onActivity { assertNull(shadowOf(it).nextStartedActivity) }
        }
    }

    @Test fun manualTrainingExplainsAccessAndDenialKeepsTheDefault() {
        open().use { activity ->
            settingsRow("Обучение")
            waitFor(CallRecoveryText.GUIDE)
            compose.onNodeWithText(CallRecoveryText.GUIDE).performSemanticsAction(SemanticsActions.OnClick)
            waitFor(CallRecoveryText.REQUEST)
            compose.onNodeWithText(CallRecoveryText.PRIVACY).assertIsDisplayed()
            activity.onActivity { assertNull(shadowOf(it).lastRequestedPermission) }
            compose.onNodeWithText(CallRecoveryText.REQUEST).performClick()
            activity.onActivity {
                val request = shadowOf(it).lastRequestedPermission
                assertEquals(listOf(phone), request.requestedPermissions.toList())
                assertTrue(it.activityResultRegistry.dispatchResult(request.requestCode, false))
            }
            repeat(12) { advance() }
            assertFalse(runBlocking { lite.preciseCallDetection.first() })
            activity.onActivity { assertEquals(listOf(phone), shadowOf(it).lastRequestedPermission.requestedPermissions.toList()) }
            activity.recreate()
            repeat(10) { advance() }
            activity.onActivity { assertNull(shadowOf(it).lastRequestedPermission) }
        }
    }

    @Test fun blockedPhoneShowsPathBeforeLeavingApp() {
        recordPermissionResult(app, phone, false)
        open().use { activity ->
            settingsRow("Разрешения")
            waitFor("Телефон")
            fun tapPhone() {
                compose.onNodeWithText("Телефон").performSemanticsAction(SemanticsActions.OnClick)
                waitFor(AccessGuide.Phone.path)
                activity.onActivity {
                    assertNull(shadowOf(it).nextStartedActivity)
                    assertNull(shadowOf(it).lastRequestedPermission)
                }
            }
            tapPhone()
            compose.onNodeWithText(AccessGuide.Phone.path).assertIsDisplayed()
            compose.onNodeWithText("Не сейчас").performClick()
            repeat(8) { advance() }
            tapPhone()
            compose.onNodeWithText("Открыть настройки").performClick()
            activity.onActivity {
                val intent = shadowOf(it).nextStartedActivity
                assertEquals(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, intent.action)
                assertEquals("package:${it.packageName}", intent.dataString)
            }
        }
    }

    @Test fun blockedWifiHintCanBeCancelledWithoutTurningOnPause() {
        val fine = Manifest.permission.ACCESS_FINE_LOCATION
        shadowOf(app).denyPermissions(fine, Manifest.permission.ACCESS_COARSE_LOCATION)
        recordPermissionResult(app, fine, false)
        open().use { activity ->
            settingsRow("Пауза в доверенных сетях Wi‑Fi")
            waitFor(AccessGuide.Location.path)
            compose.onNodeWithText("Не сейчас").performClick()
            repeat(8) { advance() }
            activity.onActivity {
                assertNull(shadowOf(it).nextStartedActivity)
                assertNull(shadowOf(it).lastRequestedPermission)
            }
            assertFalse(runBlocking { lite.trustedWifi.first() })
        }
    }

    @Test fun onlyExplicitPhoneRequestEnablesPreciseCalls() {
        open().use { activity ->
            settingsRow("Разрешения")
            waitFor("Телефон")
            activity.onActivity { assertNull(shadowOf(it).lastRequestedPermission) }
            compose.onNodeWithText("Телефон").performSemanticsAction(SemanticsActions.OnClick)
            activity.onActivity {
                val request = shadowOf(it).lastRequestedPermission
                assertEquals(listOf(phone), request.requestedPermissions.toList())
                shadowOf(app).grantPermissions(phone)
                assertTrue(it.activityResultRegistry.dispatchResult(request.requestCode, true))
            }
            compose.waitUntil(5_000) { advance(); runBlocking { lite.preciseCallDetection.first() } }
            activity.onActivity { assertEquals(listOf(phone), shadowOf(it).lastRequestedPermission.requestedPermissions.toList()) }
        }
    }
}
