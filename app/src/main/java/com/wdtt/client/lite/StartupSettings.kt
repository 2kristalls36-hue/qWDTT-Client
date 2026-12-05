package com.wdtt.client.lite

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.wdtt.client.SettingsStore
import kotlinx.coroutines.flow.first

/**
 * The settings the look of the first frame depends on (theme, power level, glass, screen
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
    var liquidGlass: Boolean? by mutableStateOf(null)
        private set
    var glassTransparency: Float? by mutableStateOf(null)
        private set
    var floatingBar: Boolean? by mutableStateOf(null)
        private set

    /** The values as the screens read them now; null leaves a value as it is. */
    fun keep(
        themeMode: String? = null,
        powerLevel: PowerLevel? = null,
        liquidGlass: Boolean? = null,
        glassTransparency: Float? = null,
        floatingBar: Boolean? = null,
    ) {
        themeMode?.let { if (it != this.themeMode) this.themeMode = it }
        powerLevel?.let { if (it != this.powerLevel) this.powerLevel = it }
        liquidGlass?.let { if (it != this.liquidGlass) this.liquidGlass = it }
        glassTransparency?.let { if (it != this.glassTransparency) this.glassTransparency = it }
        floatingBar?.let { if (it != this.floatingBar) this.floatingBar = it }
    }

    /** Everything is read (or reading failed and the defaults stand). */
    var ready by mutableStateOf(false)
        private set

    suspend fun load(context: Context) {
        if (ready) return
        try {
            val lite = LiteSettings(context)
            // Before anything is read: beta functions off on a fresh install (see there).
            runCatching { lite.settleBetaDefaults(WhatsNew.wasUpdated(context)) }
            themeMode = SettingsStore(context).themeMode.first()
            powerLevel = lite.powerLevel.first()
            liquidGlass = lite.liquidGlass.first()
            glassTransparency = lite.glassTransparency.first()
            floatingBar = lite.floatingBar.first()
        } finally {
            ready = true
        }
    }
}
