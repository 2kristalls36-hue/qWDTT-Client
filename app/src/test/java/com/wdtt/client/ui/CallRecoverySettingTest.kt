package com.wdtt.client.ui

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.app.ActivityOptionsCompat
import androidx.test.core.app.ApplicationProvider
import com.wdtt.client.lite.LiteSettings
import com.wdtt.client.ui.home.CallRecoverySetting
import com.wdtt.client.ui.home.CallRecoveryText
import com.wdtt.client.ui.home.settingsIndex
import com.wdtt.client.supportsPhoneCalls
import com.wdtt.client.ui.theme.ArdttTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h740dp-xhdpi")
class CallRecoverySettingTest {
    @get:Rule val compose = createComposeRule()
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val lite = LiteSettings(app)
    private val requests = mutableListOf<String>()
    private var allow = false
    private val owner = object : ActivityResultRegistryOwner {
        override val activityResultRegistry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(
                requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?,
            ) {
                requests += input as String
                if (allow) shadowOf(app).grantPermissions(Manifest.permission.READ_PHONE_STATE)
                dispatchResult(requestCode, allow)
            }
        }
    }
    private val row get() = compose.onNodeWithText(CallRecoveryText.TITLE)
    private fun enabled() = runBlocking { lite.preciseCallDetection.first() }

    private fun show() {
        shadowOf(app).denyPermissions(Manifest.permission.READ_PHONE_STATE)
        compose.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                ArdttTheme(themeMode = "dark") { CallRecoverySetting(lite) }
            }
        }
    }

    @Test fun explainsBeforeRequestAndCanBeDismissedWithoutAnyPermission() {
        show()
        assertFalse(enabled())
        row.assertIsOff().performClick()
        compose.onNodeWithText(CallRecoveryText.WHY).assertExists()
        compose.onNodeWithText(CallRecoveryText.EXPLANATION).assertExists()
        compose.onNodeWithText("Оставить как есть").performClick()
        row.assertIsOff()
        assertTrue(requests.isEmpty())
        assertFalse(enabled())
    }

    @Test fun denialKeepsAudioDetectionAndDoesNotAskAgain() {
        show()
        row.performClick()
        compose.onNodeWithText("Продолжить").performClick()
        compose.onNodeWithText(CallRecoveryText.DENIED).assertExists()
        row.assertIsOff()
        assertEquals(listOf(Manifest.permission.READ_PHONE_STATE), requests)
        assertFalse(enabled())
    }

    @Test fun grantEnablesPreciseModeAndUserCanTurnItOff() {
        allow = true
        show()
        row.performClick()
        compose.onNodeWithText("Продолжить").performClick()
        compose.waitUntil(5_000) { enabled() }
        row.assertIsOn().performClick()
        compose.waitUntil(5_000) { !enabled() }
        row.assertIsOff()
        assertEquals(listOf(Manifest.permission.READ_PHONE_STATE), requests)
    }

    @Test fun noVoiceHardwareMeansNoEntryInSearch() {
        val pm = shadowOf(app.packageManager)
        for (voice in listOf(false, true)) {
            pm.setSystemFeature(PackageManager.FEATURE_TELEPHONY_CALLING, voice)
            val items = settingsIndex(false, true, true, supportsPhoneCalls(app))
            assertEquals(voice, items.any { it.title == CallRecoveryText.TITLE && it.matches("звонк") })
        }
    }
}
