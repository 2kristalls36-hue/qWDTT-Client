package com.wdtt.client.lite

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.wdtt.client.SettingsStore
import kotlinx.coroutines.flow.first

/**
 * The settings the look of the first frame depends on (theme, power level, simple mode, screen
 * fit), read once when the app starts. The first frame is held back until they are here
 * (see MainActivity), and the screens fall back on them until their own reading of the
 * settings arrives: so the app opens as it was left instead of opening with the defaults
 * and then jumping to the saved values. On a cold start, as the first one after an update,
 * the settings take long enough to read for that jump to be seen.
 *
 * Kept up to date afterwards with what the screens read ([keep]): a screen made again later
 * in the same process (the window made again after a configuration change) starts from the
 * values as they are now, not from those of the start. A level changed since the start
 * showed on the main screen as the starting level sliding over to the saved one.
 */
object StartupSettings {
    var themeMode: String? by mutableStateOf(null)
        private set
    var powerLevel: PowerLevel? by mutableStateOf(null)
        private set
    var simpleMode: Boolean? by mutableStateOf(null)
        private set
    var glassTransparency: Float? by mutableStateOf(null)
        private set

    /** The values as the screens read them now; null leaves a value as it is. */
    fun keep(
        themeMode: String? = null,
        powerLevel: PowerLevel? = null,
        simpleMode: Boolean? = null,
        glassTransparency: Float? = null,
    ) {
        themeMode?.let { if (it != this.themeMode) this.themeMode = it }
        powerLevel?.let { if (it != this.powerLevel) this.powerLevel = it }
        simpleMode?.let { if (it != this.simpleMode) this.simpleMode = it }
        glassTransparency?.let { if (it != this.glassTransparency) this.glassTransparency = it }
    }

    /** The settings are being read: whether the welcome film comes is not known yet. */
    var loading by mutableStateOf(false)
        private set

    /** Whether films open by themselves; the tests of other things open the application without them. */
    internal var films = true

    /** Everything is read (or reading failed and the defaults stand). */
    var ready by mutableStateOf(false)
        private set

    @androidx.annotation.VisibleForTesting
    internal fun resetLaunchForTest() {
        ready = false
    }

    /**
     * The welcome film is for a device that shows motion: not in simple mode, without
     * animations, in battery saver, or where the screen is read aloud.
     */
    internal fun welcomes(context: Context, simple: Boolean): Boolean {
        if (simple) return false
        val scale = android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        val spoken = context.getSystemService(android.view.accessibility.AccessibilityManager::class.java)?.isTouchExplorationEnabled == true
        return scale > 0f && !saving(context) && !spoken
    }

    private fun saving(context: Context) = context.getSystemService(android.os.PowerManager::class.java)?.isPowerSaveMode == true

    /** [opensPlain]: opened by its icon, not by a link, a file or a notification. */
    suspend fun load(context: Context, opensPlain: Boolean = false) {
        if (ready) return
        loading = true
        try {
            val lite = LiteSettings(context)
            // Before anything is read: the glass choice of an older version is carried over (see there).
            runCatching { lite.settleSimpleMode(context) }
            themeMode = SettingsStore(context).themeMode.first()
            powerLevel = lite.powerLevel.first()
            simpleMode = lite.simpleMode.first()
            glassTransparency = lite.glassTransparency.first()
            runCatching {
                // Once for everyone, after an update too. Opened by a link or a notification, the
                // application goes where it was asked to, and after a crash it offers the report:
                // the film waits for the next time. So it does in battery saver.
                val clear = opensPlain && CrashLog.read(context) == null && !saving(context)
                if (films && clear) {
                    if (lite.takeWelcome() && welcomes(context, simpleMode == true)) com.wdtt.client.ui.welcome.WelcomeShow.start()
                }
            }
        } finally {
            loading = false
            ready = true
        }
    }
}
