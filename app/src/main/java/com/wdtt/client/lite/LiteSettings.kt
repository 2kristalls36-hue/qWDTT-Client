package com.wdtt.client.lite

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

internal val Context.liteStore: DataStore<Preferences> by preferencesDataStore("lite")

/** Subscription facts for one profile, as last reported by the server. */
data class SubscriptionInfo(
    /** Unix seconds; 0 — the subscription has no end date. */
    val expiresAt: Long,
    val maxDevices: Int,
    val boundDevices: Int,
    /** Unix ms of the last successful server answer. */
    val checkedAt: Long,
)

/** Settings that exist only in qWDTT Client: power level, cached subscription data. */
class LiteSettings(context: Context) {
    private val store = context.applicationContext.liteStore
    private val appContext = context.applicationContext

    companion object {
        /** The transparency under the finger; null when the slider is not being dragged. One for all instances. */
        private val transparencyPreview = MutableStateFlow<Float?>(null)

        private val POWER = intPreferencesKey("power_level")
        private val PRECISE_CALLS = booleanPreferencesKey("precise_call_detection")
        private val CONNECT_ON_BOOT = booleanPreferencesKey("connect_on_boot")
        private val TUNNEL_NOTIFICATION = booleanPreferencesKey("tunnel_notification")
        private val REPORT_AGREEMENT = androidx.datastore.preferences.core.intPreferencesKey("report_agreement")
        private val GUIDE_HIDDEN = booleanPreferencesKey("recording_guide_hidden")
        private val WELCOME_SEEN = booleanPreferencesKey("welcome_film_shown")
        private val WELCOME_BUILD = androidx.datastore.preferences.core.intPreferencesKey("welcome_film_build")
        private val GUIDES_SHOWN = androidx.datastore.preferences.core.stringSetPreferencesKey("guides_shown")
        private val TRUSTED_WIFI = booleanPreferencesKey("trusted_wifi")
        private val TRUSTED_SSIDS = androidx.datastore.preferences.core.stringSetPreferencesKey("trusted_wifi_ssids")
        private val LIQUID_GLASS = booleanPreferencesKey("liquid_glass")
        private val HAPTICS = booleanPreferencesKey("haptics")
        private val FLOATING_BAR = booleanPreferencesKey("floating_bar")
        /** «Упрощённый режим» (1.5.0): the glass is off. */
        private val AUTO_CHECKED = booleanPreferencesKey("simple_mode_auto_checked")
        private val AUTO_NOTICE = booleanPreferencesKey("simple_mode_auto_notice")

        internal fun autoSimpleMode(p: androidx.datastore.preferences.core.MutablePreferences, freshInstall: Boolean, weak: Boolean): Boolean {
            if (AUTO_CHECKED in p) return false
            p[AUTO_CHECKED] = true
            if (!freshInstall || !weak || SIMPLE_MODE in p || LIQUID_GLASS in p || SIMPLE_MODE_SETTLED in p) return false
            p[SIMPLE_MODE] = true
            p[AUTO_NOTICE] = true
            return true
        }

        internal fun chooseSimpleMode(p: androidx.datastore.preferences.core.MutablePreferences, enabled: Boolean) {
            p[SIMPLE_MODE] = enabled
            p[AUTO_NOTICE] = false
        }

        private val SIMPLE_MODE = booleanPreferencesKey("simple_mode")
        /** Set once the glass choice of an older version has been carried over. */
        private val SIMPLE_MODE_SETTLED = booleanPreferencesKey("simple_mode_settled")
        private val MAGNET_REMOVED = booleanPreferencesKey("magnet")
        private val GLASS_TRANSPARENCY = androidx.datastore.preferences.core.floatPreferencesKey("glass_transparency")
        private val WHATS_NEW_SEEN = androidx.datastore.preferences.core.stringPreferencesKey("whats_new_seen")
        private val UPDATE_NOTICES = booleanPreferencesKey("update_notices")
        private val CONNECT_METHOD = androidx.datastore.preferences.core.stringPreferencesKey("connect_method")

        /**
         * The way of connecting: the one chosen, else VK Teams. A call link without the
         * account ("call_link", the way until 1.6.0) becomes VK Teams too: VK closed it.
         */
        internal fun connectMethodOf(p: androidx.datastore.preferences.core.Preferences): ConnectMethod =
            ConnectMethod.fromKey(p[CONNECT_METHOD]) ?: ConnectMethod.Default
        private val ACCOUNT_CALLS = androidx.datastore.preferences.core.stringPreferencesKey("vk_account_calls")
        private val VK_PROFILE_ID = longPreferencesKey("vk_profile_id")
        private val VK_PROFILE_FIRST = androidx.datastore.preferences.core.stringPreferencesKey("vk_profile_first_name")
        private val VK_PROFILE_LAST = androidx.datastore.preferences.core.stringPreferencesKey("vk_profile_last_name")
        /** The address of the photo saved on the device (VkAvatar), blank for none. */
        private val VK_PROFILE_PHOTO = androidx.datastore.preferences.core.stringPreferencesKey("vk_profile_photo")
        private val UPDATE_TOLD_FOR = androidx.datastore.preferences.core.stringPreferencesKey("update_told_for")
        /**
         * Once, on the first start of 1.5: the glass is on by default; a glass that was
         * saved as off (turned off by the user) becomes the simple mode. The removed
         * «Магнит» setting is deleted.
         */
        internal fun settleSimpleMode(p: androidx.datastore.preferences.core.MutablePreferences) {
            if (p[TRANSPARENCY_SETTLED] != true) {
                when (p[GLASS_TRANSPARENCY]) {
                    0.70f, 0.85f -> p.remove(GLASS_TRANSPARENCY)
                }
                p[TRANSPARENCY_SETTLED] = true
            }
            p.remove(MAGNET_REMOVED)
            p.remove(FLOATING_BAR)
            if (p[SIMPLE_MODE_SETTLED] == true) return
            if (p[LIQUID_GLASS] == false) p[SIMPLE_MODE] = true
            p[SIMPLE_MODE_SETTLED] = true
        }

        const val DEFAULT_GLASS_TRANSPARENCY = 0.90f
        // Test builds already used glass_transparency_settled for the move to 70%.
        private val TRANSPARENCY_SETTLED = booleanPreferencesKey("glass_transparency_settled_90")
        const val WARN_DAYS = 3

        private fun expiresKey(id: String) = longPreferencesKey("sub_expires_$id")
        private fun maxDevKey(id: String) = intPreferencesKey("sub_max_dev_$id")
        private fun boundDevKey(id: String) = intPreferencesKey("sub_bound_dev_$id")
        private fun checkedKey(id: String) = longPreferencesKey("sub_checked_$id")
        /** Expiry date the last warning was shown for, so each date warns once. */
        private fun warnedKey(id: String) = longPreferencesKey("sub_warned_for_$id")
    }

    val powerLevel: Flow<PowerLevel> = store.data.map { PowerLevel.fromIndex(it[POWER] ?: PowerLevel.Default.ordinal) }
    suspend fun savePowerLevel(level: PowerLevel) = store.edit { it[POWER] = level.ordinal }

    internal suspend fun migrateSettings() {
        val done = booleanPreferencesKey("simplified_settings_migrated")
        if (store.data.first()[done] == true) return

        androidx.work.WorkManager.getInstance(appContext).cancelUniqueWork("whitelist-watch").result.get()
        appContext.getSystemService(android.app.NotificationManager::class.java)
            .deleteNotificationChannel("whitelists")
        val prefs = appContext.getSharedPreferences(Whitelists.PREFS, Context.MODE_PRIVATE)
        val editor = prefs.edit()
        prefs.all.keys.filter { it.startsWith("watch.") }.forEach { editor.remove(it) }
        editor.commit()

        store.edit { values ->
            for (key in listOf("warn_enabled", "expiry_warn_enabled", "scheduled_reconnect", "whitelist_watch")) {
                values.remove(booleanPreferencesKey(key))
            }
            for (key in listOf("warn_days", "expiry_warn_days", "scheduled_reconnect_hours", "reconnect_limit")) {
                values.remove(intPreferencesKey(key))
            }
            values[done] = true
        }
    }

    /** «Упрощённый режим»: no glass (the liquid glass tab bar, Android 13+, is the default). */
    val simpleMode: Flow<Boolean> = store.data.map { it[SIMPLE_MODE] ?: false }
    val simpleModeNotice = store.data.map { it[AUTO_NOTICE] == true }
    suspend fun dismissSimpleModeNotice() { store.edit { it[AUTO_NOTICE] = false } }
    suspend fun saveSimpleMode(enabled: Boolean) = store.edit { chooseSimpleMode(it, enabled) }
    /** 0 — frosted, 1 — almost clear. */
    /** The saved transparency, or the one under the finger while the slider is dragged ([previewGlassTransparency]). */
    val glassTransparency: Flow<Float> = kotlinx.coroutines.flow.combine(store.data, transparencyPreview) { prefs, preview ->
        preview ?: prefs[GLASS_TRANSPARENCY] ?: DEFAULT_GLASS_TRANSPARENCY
    }.distinctUntilChanged()

    /** Shows [value] at once without writing it; [saveGlassTransparency] writes it and ends the preview. */
    fun previewGlassTransparency(value: Float) { transparencyPreview.value = value.coerceIn(0f, 1f) }
    suspend fun saveGlassTransparency(value: Float) {
        val saved = value.coerceIn(0f, 1f)
        store.edit { it[GLASS_TRANSPARENCY] = saved }
        // A newer drag keeps its own preview.
        transparencyPreview.compareAndSet(saved, null)
    }

    /** See [settleSimpleMode] above. */
    suspend fun settleSimpleMode(context: Context) =
        settleSimpleMode({ WeakDevice.freshInstall(context) }, { runCatching { WeakDevice.detect(context) }.getOrDefault(false) })

    /** Tests: as on a fresh install, before any choice of the glass or of simple mode. */
    @androidx.annotation.VisibleForTesting
    internal suspend fun forgetSimpleModeChoice() {
        store.edit {
            it.remove(AUTO_CHECKED); it.remove(AUTO_NOTICE); it.remove(SIMPLE_MODE)
            it.remove(SIMPLE_MODE_SETTLED); it.remove(LIQUID_GLASS)
        }
    }

    /** The weak device check (asked only on a fresh install), then the carry-over, in one edit. */
    internal suspend fun settleSimpleMode(freshInstall: () -> Boolean, weakDevice: () -> Boolean) {
        var activated = false
        store.edit {
            if (AUTO_CHECKED !in it) {
                val fresh = freshInstall()
                activated = autoSimpleMode(it, fresh, fresh && weakDevice())
            }
            settleSimpleMode(it)
        }
        if (activated) RawLog.add("[Интерфейс] упрощённый режим включён автоматически: слабое устройство")
    }


    /** Vibration on presses, switches and results; on by default. */
    val haptics: Flow<Boolean> = store.data.map { it[HAPTICS] ?: true }
    suspend fun saveHaptics(enabled: Boolean) = store.edit { it[HAPTICS] = enabled }

    /** The version «Что нового» was last shown for (or the app first started with). */
    suspend fun whatsNewSeen(): String? = store.data.first()[WHATS_NEW_SEEN]
    suspend fun saveWhatsNewSeen(version: String) = store.edit { it[WHATS_NEW_SEEN] = version }

    /** The way of connecting (see [ConnectMethod]); VK Teams by default. */
    val connectMethod: Flow<ConnectMethod> = store.data.map { connectMethodOf(it) }
    suspend fun saveConnectMethod(method: ConnectMethod) = store.edit { it[CONNECT_METHOD] = method.key }

    /** The VK account's calls the tunnel runs on (see AccountCalls). */
    suspend fun accountCalls(): List<String> =
        store.data.first()[ACCOUNT_CALLS].orEmpty().split(',').map { it.trim() }.filter { it.isNotBlank() }
    suspend fun saveAccountCalls(calls: List<String>) = store.edit { it[ACCOUNT_CALLS] = calls.joinToString(",") }

    /** The signed-in VK account, as last asked (see VkAccountProfile); null — not known. */
    val vkProfile: Flow<com.wdtt.client.VkAccountProfile.Profile?> = store.data.map { p ->
        p[VK_PROFILE_ID]?.takeIf { it > 0 }?.let {
            com.wdtt.client.VkAccountProfile.Profile(it, p[VK_PROFILE_FIRST].orEmpty(), p[VK_PROFILE_LAST].orEmpty(), p[VK_PROFILE_PHOTO].orEmpty())
        }
    }
    /** Null (signed out): the name, the ID and the photo on the device are forgotten together. */
    suspend fun saveVkProfile(profile: com.wdtt.client.VkAccountProfile.Profile?) {
        if (profile == null) com.wdtt.client.VkAvatar.forget(appContext)
        store.edit {
            if (profile == null) {
                it.remove(VK_PROFILE_ID); it.remove(VK_PROFILE_FIRST); it.remove(VK_PROFILE_LAST); it.remove(VK_PROFILE_PHOTO)
            } else {
                it[VK_PROFILE_ID] = profile.id
                it[VK_PROFILE_FIRST] = profile.firstName
                it[VK_PROFILE_LAST] = profile.lastName
                it[VK_PROFILE_PHOTO] = profile.photo
            }
        }
    }

    /** A notification once per new version; on by default. */
    val updateNotices: Flow<Boolean> = store.data.map { it[UPDATE_NOTICES] ?: true }
    suspend fun saveUpdateNotices(enabled: Boolean) = store.edit { it[UPDATE_NOTICES] = enabled }
    /** The version the last update notification was shown for. */
    suspend fun updateToldFor(): String? = store.data.first()[UPDATE_TOLD_FOR]
    suspend fun saveUpdateToldFor(version: String) = store.edit { it[UPDATE_TOLD_FOR] = version }


    val preciseCallDetection: Flow<Boolean> = store.data.map { it[PRECISE_CALLS] ?: false }
    suspend fun savePreciseCallDetection(enabled: Boolean) = store.edit { it[PRECISE_CALLS] = enabled }

    val connectOnBoot: Flow<Boolean> = store.data.map { it[CONNECT_ON_BOOT] ?: false }
    suspend fun saveConnectOnBoot(enabled: Boolean) = store.edit { it[CONNECT_ON_BOOT] = enabled }

    /**
     * The connection's notification in the shade (state, «Отключить»). Off: only the silent
     * entry the system requires while the connection runs (TunnelNotification).
     */
    val tunnelNotification: Flow<Boolean> = store.data.map { it[TUNNEL_NOTIFICATION] ?: true }
    suspend fun saveTunnelNotification(shown: Boolean) = store.edit { it[TUNNEL_NOTIFICATION] = shown }

    /** The user has seen what a report for the developer holds (before the first recording). */
    val reportConsent: Flow<Boolean> = store.data.map { (it[REPORT_AGREEMENT] ?: 0) >= com.wdtt.client.report.RecordingAgreement.VERSION }
    suspend fun saveReportConsent(given: Boolean = true) = store.edit { it[REPORT_AGREEMENT] = if (given) com.wdtt.client.report.RecordingAgreement.VERSION else 0 }

    /** «Больше не показывать»: a recording starts without «Как работает запись» before it. */
    val recordingGuideHidden: Flow<Boolean> = store.data.map { it[GUIDE_HIDDEN] ?: false }
    suspend fun saveRecordingGuideHidden(hidden: Boolean) = store.edit { it[GUIDE_HIDDEN] = hidden }

    /**
     * True once: the welcome film comes by itself the first time this version or a later one is
     * opened. In a test build ([beta]) once for each [build]: the first opening after an update
     * can be tried on the phone again without losing the profiles.
     */
    suspend fun takeWelcome(beta: Boolean = com.wdtt.client.BuildConfig.BETA, build: Int = com.wdtt.client.BuildConfig.VERSION_CODE): Boolean {
        var first = false
        store.edit {
            first = if (beta) it[WELCOME_BUILD] != build else it[WELCOME_SEEN] != true
            it[WELCOME_SEEN] = true
            if (beta) it[WELCOME_BUILD] = build
        }
        return first
    }

    @androidx.annotation.VisibleForTesting
    internal suspend fun forgetGuides() { store.edit { it.remove(GUIDES_SHOWN) } }

    /** True once for each film that opens by itself: on the main screen without a profile and on the first tap of a tab. */
    suspend fun takeGuide(key: String): Boolean {
        var first = false
        store.edit { val shown = it[GUIDES_SHOWN] ?: emptySet(); first = key !in shown; it[GUIDES_SHOWN] = shown + key }
        return first
    }

    /** Pause on trusted Wi‑Fi networks, and the networks (names). */
    val trustedWifi: Flow<Boolean> = store.data.map { it[TRUSTED_WIFI] ?: false }
    val trustedSsids: Flow<Set<String>> = store.data.map { it[TRUSTED_SSIDS] ?: emptySet() }
    suspend fun saveTrustedWifi(enabled: Boolean) = store.edit { it[TRUSTED_WIFI] = enabled }
    suspend fun addTrustedSsid(ssid: String) = store.edit {
        val clean = TrustedWifi.sanitize(ssid)
        if (clean.isEmpty()) return@edit
        val now = it[TRUSTED_SSIDS] ?: emptySet()
        if (now.none { s -> s.equals(clean, ignoreCase = true) }) it[TRUSTED_SSIDS] = now + clean
    }
    suspend fun removeTrustedSsid(ssid: String) = store.edit {
        it[TRUSTED_SSIDS] = (it[TRUSTED_SSIDS] ?: emptySet()) - ssid
    }

    fun subscription(profileId: String): Flow<SubscriptionInfo?> = store.data.map { p ->
        val checked = p[checkedKey(profileId)] ?: return@map null
        SubscriptionInfo(
            expiresAt = p[expiresKey(profileId)] ?: 0L,
            maxDevices = p[maxDevKey(profileId)] ?: 1,
            boundDevices = p[boundDevKey(profileId)] ?: 0,
            checkedAt = checked,
        )
    }

    suspend fun saveSubscription(profileId: String, info: SubscriptionInfo) = store.edit { p ->
        p[expiresKey(profileId)] = info.expiresAt
        p[maxDevKey(profileId)] = info.maxDevices
        p[boundDevKey(profileId)] = info.boundDevices
        p[checkedKey(profileId)] = info.checkedAt
    }

    suspend fun warnedFor(profileId: String): Long = store.data.first()[warnedKey(profileId)] ?: 0L
    suspend fun saveWarnedFor(profileId: String, expiresAt: Long) = store.edit { it[warnedKey(profileId)] = expiresAt }
}
