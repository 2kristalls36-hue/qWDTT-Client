package com.wdtt.client.ui.home

import android.os.SystemClock
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.wdtt.client.MainActivity
import com.wdtt.client.Sample
import com.wdtt.client.SessionStats
import com.wdtt.client.TunnelManager
import com.wdtt.client.lite.LiteSettings
import com.wdtt.client.lite.PowerLevel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/**
 * The cards of «Пинг», «Время» and «Трафик», opened on the real main screen: their titles stand on
 * one line, and none of them covers the figures under the button.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xhdpi")
class SheetLineTest {
    @get:Rule val compose = createEmptyComposeRule()

    @After fun reset() {
        TunnelManager.running.value = false
        TunnelManager.connectedSinceMs.value = 0L
        TunnelManager.resetLiveStats()
    }

    private fun settle(rounds: Int = 8) = repeat(rounds) {
        Thread.sleep(20)
        ShadowLooper.idleMainLooper()
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeBy(250)
    }

    private fun check(name: String, qualifiers: String, font: Float = 1f) {
        RuntimeEnvironment.setQualifiers(qualifiers)
        RuntimeEnvironment.setFontScale(font)
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val d = context.resources.displayMetrics.density
        runBlocking {
            LiteSettings(context).run {
                savePowerLevel(PowerLevel.Maximum); saveSimpleMode(false)
                saveWhatsNewSeen(com.wdtt.client.BuildConfig.VERSION_NAME)
            }
        }
        val history = TunnelManager::class.java.getDeclaredField("history").apply { isAccessible = true }.get(TunnelManager) as SessionStats
        val end = SystemClock.elapsedRealtime()
        // Over five minutes: the dots of the longer periods are there too.
        for (i in 0..100) history.record(Sample(end - (100 - i) * 4_000L, i * 6.0, i * 1.0, 40L))
        compose.mainClock.autoAdvance = false
        ActivityScenario.launch(MainActivity::class.java).use {
            settle()
            TunnelManager.connectedSinceMs.value = System.currentTimeMillis() - 4_000_000
            TunnelManager.running.value = true
            settle(10)
            val tiles = compose.onAllNodes(hasText("Время"), useUnmergedTree = true).fetchSemanticsNodes().first().boundsInRoot
            val figures = compose.onAllNodes(hasText("1:0", substring = true), useUnmergedTree = true).fetchSemanticsNodes()
                .map { it.boundsInRoot }.filter { it.top >= tiles.top }.maxOf { it.bottom }
            val tops = listOf("Пинг" to "Задержка", "Время" to "Время подключения", "Трафик" to "Трафик за сеанс").associate { (tile, title) ->
                compose.onAllNodes(hasText(tile) and hasClickAction())[0].performSemanticsAction(SemanticsActions.OnClick)
                settle()
                val heading = compose.onAllNodes(hasText(title) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading), useUnmergedTree = true)
                    .fetchSemanticsNodes().first()
                captureScreenRoboImage("build/outputs/roborazzi/sheetline/${name.filter { it.code < 128 }}_${title.length}.png")
                val centre = heading.boundsInWindow.center.y / d
                compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss))[0].performSemanticsAction(SemanticsActions.Dismiss)
                settle()
                title to centre
            }
            println("LINE $name figures=${figures / d} $tops")
            assertEquals("$name: one line $tops", tops.values.min(), tops.values.max(), 1f)
            // From the middle of the title to the edge of the sheet: half the sign and the handle.
            assertTrue("$name: $tops stand too close to the figures (${figures / d})", tops.values.min() - 16f - 28f >= figures / d + 14f)
        }
    }

    @Test fun long() = check("424x923", "w424dp-h923dp-xhdpi")
    @Test fun tall() = check("411x891", "w411dp-h891dp-xhdpi")
    @Test fun usual() = check("393x804", "w393dp-h804dp-xhdpi")
    @Test fun low() = check("360x752", "w360dp-h752dp-xhdpi")
    @Test fun small() = check("360x640", "w360dp-h640dp-xhdpi")
    @Test fun large() = check("411x891 ×1.3", "w411dp-h891dp-xhdpi", font = 1.3f)
}
