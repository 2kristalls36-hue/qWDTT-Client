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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.liteStore: DataStore<Preferences> by preferencesDataStore("lite")

/** Subscription facts for one profile, as last reported by the server. */
data class SubscriptionInfo(
    /** Unix seconds; 0 — the subscription has no end date. */
    val expiresAt: Long,
    val maxDevices: Int,
    val boundDevices: Int,
    /** Unix ms of the last successful server answer. */
    val checkedAt: Long,
)

/** Settings that exist only in qWDTT Client: power level, expiry warnings, cached subscription data. */
class LiteSettings(context: Context) {
    private val store = context.applicationContext.liteStore
    private val appContext = context.applicationContext

    companion object {
        private val POWER = intPreferencesKey("power_level")
        private val WARN_ENABLED = booleanPreferencesKey("expiry_warn_enabled")
        private val WARN_DAYS = intPreferencesKey("expiry_warn_days")
        private val RECONNECT_LIMIT = intPreferencesKey("reconnect_limit")
        private val SCHEDULED_RECONNECT = booleanPreferencesKey("scheduled_reconnect")
        private val SCHEDULED_RECONNECT_HOURS = intPreferencesKey("scheduled_reconnect_hours")
        private val CONNECT_ON_BOOT = booleanPreferencesKey("connect_on_boot")
        private val TUNNEL_NOTIFICATION = booleanPreferencesKey("tunnel_notification")
        private val TRUSTED_WIFI = booleanPreferencesKey("trusted_wifi")
        private val TRUSTED_SSIDS = androidx.datastore.preferences.core.stringSetPreferencesKey("trusted_wifi_ssids")
        private val LIQUID_GLASS = booleanPreferencesKey("liquid_glass")
        private val HAPTICS = booleanPreferencesKey("haptics")
        /** «Парящая панель» (until 1.4 the beta «Форма под экран», key screen_fit, no longer read). */
        private val FLOATING_BAR = booleanPreferencesKey("floating_bar")
        /** «Упрощённый режим» (1.5.0): the glass is off. */
        private val SIMPLE_MODE = booleanPreferencesKey("simple_mode")
        /** Set once the glass choice of an older version has been carried over. */
        private val SIMPLE_MODE_SETTLED = booleanPreferencesKey("simple_mode_settled")
        private val MAGNET_REMOVED = booleanPreferencesKey("magnet")
        private val GLASS_TRANSPARENCY = androidx.datastore.preferences.core.floatPreferencesKey("glass_transparency")
        private val WHATS_NEW_SEEN = androidx.datastore.preferences.core.stringPreferencesKey("whats_new_seen")
        private val UPDATE_NOTICES = booleanPreferencesKey("update_notices")
        private val WHITELIST_WATCH = booleanPreferencesKey("whitelist_watch")
        private val RECREATE_CALL_LINK = booleanPreferencesKey("recreate_call_link")
        /** Until 1.4: «Подключение по ссылке на звонок» on or off (read for the method below). */
        private val CALL_LINK_MODE = booleanPreferencesKey("call_link_mode")
        private val CONNECT_METHOD = androidx.datastore.preferences.core.stringPreferencesKey("connect_method")

        /**
         * The way of connecting: the one chosen, or for an install from before 1.4 the one
         * it had — the call link stays, the VK account becomes VK Teams (the account is then
         * used when VK Teams gives no access).
         */
        internal fun connectMethodOf(p: androidx.datastore.preferences.core.Preferences): ConnectMethod =
            ConnectMethod.fromKey(p[CONNECT_METHOD])
                ?: if (p[CALL_LINK_MODE] == true) ConnectMethod.CallLink else ConnectMethod.Default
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
            p.remove(MAGNET_REMOVED)
            if (p[SIMPLE_MODE_SETTLED] == true) return
            if (p[LIQUID_GLASS] == false) p[SIMPLE_MODE] = true
            // 0.9 was saved whenever the glass was turned on: the new default takes its place.
            if (p[GLASS_TRANSPARENCY] == OLD_GLASS_TRANSPARENCY) p.remove(GLASS_TRANSPARENCY)
            p[SIMPLE_MODE_SETTLED] = true
        }

        /** Glass transparency by default (until 1.5.0 it was 0.9, written when the glass was turned on). */
        const val DEFAULT_GLASS_TRANSPARENCY = 0.85f
        /** The old default; a saved value equal to it was never chosen by hand. */
        private const val OLD_GLASS_TRANSPARENCY = 0.9f
        const val DEFAULT_WARN_DAYS = 3
        val WARN_DAY_CHOICES = listOf(1, 3, 7)
        const val DEFAULT_RECONNECT_LIMIT = 10
        val RECONNECT_LIMIT_CHOICES = listOf(3, 5, 10, 0)
        const val DEFAULT_RECONNECT_HOURS = 6
        val RECONNECT_HOUR_CHOICES = listOf(1, 3, 6, 12)

        private fun expiresKey(id: String) = longPreferencesKey("sub_expires_$id")
        private fun maxDevKey(id: String) = intPreferencesKey("sub_max_dev_$id")
        private fun boundDevKey(id: String) = intPreferencesKey("sub_bound_dev_$id")
        private fun checkedKey(id: String) = longPreferencesKey("sub_checked_$id")
        /** Expiry date the last warning was shown for, so each date warns once. */
        private fun warnedKey(id: String) = longPreferencesKey("sub_warned_for_$id")
    }

    val powerLevel: Flow<PowerLevel> = store.data.map { PowerLevel.fromIndex(it[POWER] ?: PowerLevel.Default.ordinal) }
    suspend fun savePowerLevel(level: PowerLevel) = store.edit { it[POWER] = level.ordinal }

    val warnEnabled: Flow<Boolean> = store.data.map { it[WARN_ENABLED] ?: true }
    val warnDays: Flow<Int> = store.data.map { it[WARN_DAYS] ?: DEFAULT_WARN_DAYS }
    suspend fun saveWarnEnabled(enabled: Boolean) = store.edit { it[WARN_ENABLED] = enabled }
    suspend fun saveWarnDays(days: Int) = store.edit { it[WARN_DAYS] = days }

    /** Failed recoveries in a row after which the connection stops; 0 — no limit. */
    val reconnectLimit: Flow<Int> = store.data.map { it[RECONNECT_LIMIT] ?: DEFAULT_RECONNECT_LIMIT }
    suspend fun saveReconnectLimit(limit: Int) = store.edit { it[RECONNECT_LIMIT] = limit }
    val scheduledReconnect: Flow<Boolean> = store.data.map { it[SCHEDULED_RECONNECT] ?: false }
    suspend fun saveScheduledReconnect(enabled: Boolean) = store.edit { it[SCHEDULED_RECONNECT] = enabled }
    val scheduledReconnectHours: Flow<Int> = store.data.map { it[SCHEDULED_RECONNECT_HOURS] ?: DEFAULT_RECONNECT_HOURS }
    suspend fun saveScheduledReconnectHours(hours: Int) = store.edit { it[SCHEDULED_RECONNECT_HOURS] = hours }

    /** «Упрощённый режим»: no glass (the liquid glass tab bar, Android 13+, is the default). */
    val simpleMode: Flow<Boolean> = store.data.map { it[SIMPLE_MODE] ?: false }
    suspend fun saveSimpleMode(enabled: Boolean) = store.edit { it[SIMPLE_MODE] = enabled }
    /** 0 — frosted, 1 — almost clear. */
    val glassTransparency: Flow<Float> = store.data.map { it[GLASS_TRANSPARENCY] ?: DEFAULT_GLASS_TRANSPARENCY }
    suspend fun saveGlassTransparency(value: Float) = store.edit { it[GLASS_TRANSPARENCY] = value.coerceIn(0f, 1f) }

    /**
     * «Парящая панель», on by default: the tab bar floats as a capsule and, with the cards and
     * fields, follows the screen corners. Off: the bar, the search field and the headers lie
     * flat along the screen edges, everything in its usual shape.
     */
    val floatingBar: Flow<Boolean> = store.data.map { it[FLOATING_BAR] ?: true }
    suspend fun saveFloatingBar(enabled: Boolean) = store.edit { it[FLOATING_BAR] = enabled }

    /** See [settleSimpleMode] above. */
    suspend fun settleSimpleMode() = store.edit { settleSimpleMode(it) }


    /** Vibration on presses, switches and results; on by default. */
    val haptics: Flow<Boolean> = store.data.map { it[HAPTICS] ?: true }
    suspend fun saveHaptics(enabled: Boolean) = store.edit { it[HAPTICS] = enabled }

    /** The version «Что нового» was last shown for (or the app first started with). */
    suspend fun whatsNewSeen(): String? = store.data.first()[WHATS_NEW_SEEN]
    suspend fun saveWhatsNewSeen(version: String) = store.edit { it[WHATS_NEW_SEEN] = version }

    /** A dead VK call link is replaced by a new call (needs the VK account); on by default. */
    val recreateCallLink: Flow<Boolean> = store.data.map { it[RECREATE_CALL_LINK] ?: true }
    suspend fun saveRecreateCallLink(enabled: Boolean) = store.edit { it[RECREATE_CALL_LINK] = enabled }

    /** The way of connecting (see [ConnectMethod]); VK Teams by default. */
    val connectMethod: Flow<ConnectMethod> = store.data.map { connectMethodOf(it) }
    suspend fun saveConnectMethod(method: ConnectMethod) = store.edit { it[CONNECT_METHOD] = method.key }

    /**
     * Connect with a call link and no VK account (the mode before VK closed anonymous
     * joining): not the default. To be removed if VK does not open anonymous joining
     * again (see CLAUDE.md).
     */
    val callLinkMode: Flow<Boolean> = connectMethod.map { it == ConnectMethod.CallLink }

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

    /** A notification when whitelists appear or go away on the mobile network (WhitelistWatch); off by default. */
    val whitelistWatch: Flow<Boolean> = store.data.map { it[WHITELIST_WATCH] ?: false }
    suspend fun saveWhitelistWatch(enabled: Boolean) = store.edit { it[WHITELIST_WATCH] = enabled }

    val connectOnBoot: Flow<Boolean> = store.data.map { it[CONNECT_ON_BOOT] ?: false }
    suspend fun saveConnectOnBoot(enabled: Boolean) = store.edit { it[CONNECT_ON_BOOT] = enabled }

    /**
     * The connection's notification in the shade (state, «Отключить»). Off: only the silent
     * entry the system requires while the connection runs (TunnelNotification).
     */
    val tunnelNotification: Flow<Boolean> = store.data.map { it[TUNNEL_NOTIFICATION] ?: true }
    suspend fun saveTunnelNotification(shown: Boolean) = store.edit { it[TUNNEL_NOTIFICATION] = shown }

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
