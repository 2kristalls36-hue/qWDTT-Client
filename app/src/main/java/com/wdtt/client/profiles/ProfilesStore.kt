package com.wdtt.client

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.util.UUID

data class ConnectionProfile(
    val id: String,
    val name: String,
    val peer: String,
    val vkHashes: String,
    val workersPerHash: Int,
    val listenPort: Int,
    val password: String,
    val trafficMb: Double = 0.0,
    val groupId: String = "",
    /** Ключ диагностики сервера (dk= из ссылки бота), пусто — нет. */
    val diagKey: String = "",
    val symbol: Int = DEFAULT_PROFILE_SYMBOL,
    val tint: Int = 0,
    val pinned: Boolean = false,
    val lastConnected: Long = 0L,
    val iconNames: Map<Int, String> = emptyMap(),
    /** Original profile name from the subscription, independent of local edits. */
    val subscriptionProfileName: String? = null,
)

// An implicit globe was never a user choice. Explicitly saved globes keep id 5.
internal const val DEFAULT_PROFILE_SYMBOL = 0

internal data class DefaultProfileName(val name: String, val fromServer: Boolean = false)

/** A list of profiles added by its address; [groupId] marks the profiles that came with it. */
data class ProfileSubscription(
    val id: String,
    val name: String,
    val url: String,
    val groupId: String = "",
)

/** A subscription that could not be added, in words for the user. */
class SubscriptionError(message: String) : Exception(message)

class ProfilesStore(context: Context) {
    private val appContext = context.applicationContext
    private val settings = SettingsStore(appContext)

    companion object {
        private val Context.dataStore by preferencesDataStore("profiles")
        private val idsKey = stringPreferencesKey("profiles_ids")

        private fun sourceNameKey(id: String) = stringPreferencesKey("profile_source_name_$id")
        private fun iconNamesKey(id: String) = androidx.datastore.preferences.core.stringSetPreferencesKey("profile_icon_names_$id")
        private fun symbolKey(id: String) = intPreferencesKey("profile_symbol_$id")
        private fun tintKey(id: String) = intPreferencesKey("profile_tint_$id")
        private fun pinnedKey(id: String) = booleanPreferencesKey("profile_pinned_$id")
        private fun connectedKey(id: String) = androidx.datastore.preferences.core.longPreferencesKey("profile_connected_$id")
        private fun nameKey(id: String) = stringPreferencesKey("profile_name_$id")
        private fun peerKey(id: String) = stringPreferencesKey("profile_peer_$id")
        private fun hashesKey(id: String) = stringPreferencesKey("profile_hashes_$id")
        private fun workersKey(id: String) = intPreferencesKey("profile_workers_$id")
        private fun portKey(id: String) = intPreferencesKey("profile_port_$id")
        private fun passKey(id: String) = stringPreferencesKey("profile_pass_enc_$id")
        /** Of qWDTT, not used since 1.6.0: only deleted with its profile. */
        private fun useGlobalHashesKey(id: String) = booleanPreferencesKey("profile_use_global_hashes_$id")
        private fun trafficKey(id: String) = doublePreferencesKey("profile_traffic_$id")
        private fun groupIdKey(id: String) = stringPreferencesKey("profile_group_id_$id")
        private fun diagKeyKey(id: String) = stringPreferencesKey("profile_diag_key_enc_$id")

        /** Traffic of all profiles on this device; deleting or moving a profile keeps it (1.5.1). */
        private val deviceTrafficKey = doublePreferencesKey("device_traffic_total")

        /** Until the first count after 1.5.1 the device total is the sum of the profiles kept. */
        internal fun deviceTraffic(stored: Double?, profiles: Collection<Double>): Double =
            stored ?: profiles.sum()

        private val subscriptionsIdsKey = stringPreferencesKey("subscriptions_ids")
        private fun subNameKey(id: String) = stringPreferencesKey("sub_name_$id")
        private fun subUrlKey(id: String) = stringPreferencesKey("sub_url_$id")
        private fun subGroupIdKey(id: String) = stringPreferencesKey("sub_group_id_$id")

        private fun idList(raw: String?): List<String> =
            raw.orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }

        private fun server(p: ConnectionProfile) = PeerAddress.ensurePort(p.peer.trim(), PeerAddress.DTLS_PORT).lowercase()

        /**
         * What a list of profiles changes: each imported one under the id it is kept with, and
         * the ids that go. A connection already here (the same server and password) keeps its id,
         * so it stays the active profile and keeps its traffic. In a subscription ([groupId]) so
         * does a server whose password was changed, and what the list no longer has is removed.
         */
        internal fun merge(
            existing: List<ConnectionProfile>,
            imported: List<ConnectionProfile>,
            groupId: String,
        ): Merge {
            val left = existing.toMutableList()
            val ids = LinkedHashMap<String, String>()
            fun take(p: ConnectionProfile, same: (ConnectionProfile) -> Boolean) {
                if (p.id in ids) return
                val match = left.firstOrNull { server(it) == server(p) && same(it) } ?: return
                left.remove(match)
                ids[p.id] = match.id
            }
            imported.forEach { p -> take(p) { it.password == p.password } }
            if (groupId.isNotEmpty()) imported.forEach { p -> take(p) { it.groupId == groupId } }
            val byId = existing.associateBy { it.id }
            val saved = imported.map { p ->
                val kept = ids[p.id]?.let(byId::get)
                // A list opened from a file does not take a profile out of its subscription.
                p.copy(id = kept?.id ?: p.id, groupId = groupId.ifEmpty { kept?.groupId.orEmpty() })
            }
            return Merge(
                saved,
                removed = if (groupId.isEmpty()) emptyList() else left.filter { it.groupId == groupId }.map { it.id },
                ids = imported.associate { it.id to (ids[it.id] ?: it.id) },
            )
        }
    }

    internal class Merge(val saved: List<ConnectionProfile>, val removed: List<String>, val ids: Map<String, String>)

    private val dataStore = appContext.dataStore
    private val secureStore = SecureStringStore(appContext)

    // The passwords are read through the system keystore: not on the main thread.
    val profiles: Flow<List<ConnectionProfile>> = dataStore.data
        .catch { emit(emptyPreferences()) }
        .map { prefs -> idList(prefs[idsKey]).map { read(prefs, it) } }
        .flowOn(Dispatchers.Default)

    private fun read(prefs: Preferences, id: String): ConnectionProfile =
        ConnectionProfile(
            id = id,
            symbol = prefs[symbolKey(id)] ?: DEFAULT_PROFILE_SYMBOL,
            // A local profile's original name is only for reset. Its home label follows edits.
            subscriptionProfileName = prefs[sourceNameKey(id)]?.takeIf { !prefs[groupIdKey(id)].isNullOrBlank() },
            iconNames = prefs[iconNamesKey(id)].orEmpty().mapNotNull { item ->
                val key = item.substringBefore(':').toIntOrNull() ?: return@mapNotNull null
                val title = item.substringAfter(':', "")
                if (title.isBlank()) null else key to title
            }.toMap(),
            tint = prefs[tintKey(id)] ?: 0,
            pinned = prefs[pinnedKey(id)] == true,
            lastConnected = prefs[connectedKey(id)] ?: 0L,
            name = prefs[nameKey(id)] ?: "",
            peer = prefs[peerKey(id)] ?: "",
            vkHashes = prefs[hashesKey(id)] ?: "",
            workersPerHash = prefs[workersKey(id)] ?: 9,
            listenPort = prefs[portKey(id)] ?: 9000,
            password = secureStore.decrypt(prefs[passKey(id)]) ?: "",
            trafficMb = prefs[trafficKey(id)] ?: 0.0,
            groupId = prefs[groupIdKey(id)] ?: "",
            diagKey = secureStore.decrypt(prefs[diagKeyKey(id)]) ?: "",
        )

    private fun write(prefs: MutablePreferences, profile: ConnectionProfile) {
        val id = profile.id
        val ids = idList(prefs[idsKey])
        if (id !in ids) prefs[idsKey] = (ids + id).joinToString(",")
        if (sourceNameKey(id) !in prefs) {
            prefs[sourceNameKey(id)] = prefs[nameKey(id)] ?: profile.name
        }
        prefs[nameKey(id)] = profile.name
        prefs[peerKey(id)] = profile.peer
        prefs[hashesKey(id)] = profile.vkHashes
        prefs[workersKey(id)] = profile.workersPerHash
        prefs[portKey(id)] = profile.listenPort
        prefs[passKey(id)] = secureStore.encrypt(profile.password)
        // Counted while the profile was being edited: the count kept is the newer one.
        prefs[trafficKey(id)] = prefs[trafficKey(id)] ?: profile.trafficMb
        prefs[groupIdKey(id)] = profile.groupId
        if (profile.diagKey.isBlank()) prefs.remove(diagKeyKey(id))
        else prefs[diagKeyKey(id)] = secureStore.encrypt(profile.diagKey)
    }

    private fun remove(prefs: MutablePreferences, id: String) {
        prefs[idsKey] = idList(prefs[idsKey]).filter { it != id }.joinToString(",")
        listOf(
            nameKey(id), peerKey(id), hashesKey(id), workersKey(id), portKey(id), passKey(id),
            symbolKey(id), tintKey(id), pinnedKey(id), connectedKey(id), iconNamesKey(id), sourceNameKey(id),
            useGlobalHashesKey(id), trafficKey(id), groupIdKey(id), diagKeyKey(id),
        ).forEach { prefs.remove(it) }
    }

    /** Traffic of all profiles on this device (1.5.1). */
    val deviceTrafficMb: Flow<Double> = dataStore.data
        .catch { emit(emptyPreferences()) }
        .map { prefs -> deviceTraffic(prefs[deviceTrafficKey], profileTraffic(prefs)) }

    private fun profileTraffic(prefs: Preferences): List<Double> =
        idList(prefs[idsKey]).map { prefs[trafficKey(it)] ?: 0.0 }

    val subscriptions: Flow<List<ProfileSubscription>> = dataStore.data
        .catch { emit(emptyPreferences()) }
        .map(::readSubscriptions)

    private fun readSubscriptions(prefs: Preferences): List<ProfileSubscription> =
        idList(prefs[subscriptionsIdsKey]).mapNotNull { id ->
            val name = prefs[subNameKey(id)] ?: return@mapNotNull null
            ProfileSubscription(id, name, prefs[subUrlKey(id)] ?: "", prefs[subGroupIdKey(id)] ?: "")
        }

    /** What the subscription at [url] holds; nothing is kept yet. */
    suspend fun loadSubscription(url: String): Result<LoadedSubscription> = withContext(Dispatchers.IO) {
        runCatching {
            val address = url.trim()
            val content = SubscriptionImport.fetch(address)
            val name = content.suggestedName?.trim()?.takeIf { it.isNotEmpty() }
                ?: throw SubscriptionError("В подписке не указано название.")
            LoadedSubscription(name, address, content)
        }
    }

    /**
     * Adds a subscription; added again, it brings its profiles up to date. The ids its profiles
     * are kept with, by the ids they had when it was loaded.
     */
    suspend fun addSubscription(loaded: LoadedSubscription): Map<String, String> {
        val known = subscriptions.first().firstOrNull { it.url == loaded.url }
        return saveImported(
            loaded.content.profiles,
            ProfileSubscription(
                id = known?.id ?: UUID.randomUUID().toString(),
                name = loaded.name,
                url = loaded.url,
                groupId = known?.groupId?.ifBlank { null } ?: UUID.randomUUID().toString(),
            ),
        )
    }

    /** Adds a list of profiles; the ids they are kept with, by the ids they had in the list. */
    suspend fun importProfiles(profiles: List<ConnectionProfile>): Map<String, String> = saveImported(profiles, null)

    private suspend fun saveImported(imported: List<ConnectionProfile>, sub: ProfileSubscription?): Map<String, String> =
        withContext(Dispatchers.IO) {
            var ids = emptyMap<String, String>()
            // All in one go: a list cut off halfway would leave neither the old profiles nor the new ones.
            dataStore.edit { prefs ->
                val change = merge(idList(prefs[idsKey]).map { read(prefs, it) }, imported, sub?.groupId.orEmpty())
                change.removed.forEach { remove(prefs, it) }
                change.saved.forEach { profile ->
                    write(prefs, profile)
                    if (sub != null) prefs[sourceNameKey(profile.id)] = profile.name
                }
                if (sub != null) {
                    prefs[subscriptionsIdsKey] = (idList(prefs[subscriptionsIdsKey]) - sub.id + sub.id).joinToString(",")
                    prefs[subNameKey(sub.id)] = sub.name
                    prefs[subUrlKey(sub.id)] = sub.url
                    prefs[subGroupIdKey(sub.id)] = sub.groupId
                }
                forgetEmptySubscriptions(prefs)
                ids = change.ids
            }
            ids
        }

    /** A subscription without a single profile left is not in the app anywhere: its address goes too. */
    private fun forgetEmptySubscriptions(prefs: MutablePreferences) {
        val groups = idList(prefs[idsKey]).mapNotNull { prefs[groupIdKey(it)] }.toSet()
        val empty = readSubscriptions(prefs).filter { it.groupId !in groups }.map { it.id }.ifEmpty { return }
        prefs[subscriptionsIdsKey] = idList(prefs[subscriptionsIdsKey]).filter { it !in empty }.joinToString(",")
        for (id in empty) {
            // Every key with this id, also those written before 1.6.0 (limits, the last error).
            prefs.asMap().keys.filter { it.name.startsWith("sub_") && it.name.endsWith("_$id") }.forEach { prefs.remove(it) }
        }
    }

    suspend fun isSubscriptionGroup(groupId: String): Boolean =
        groupId.isNotBlank() && subscriptions.first().any { it.groupId == groupId }

    /** Read only the name. A style reset must never import, delete or reconfigure servers. */
    internal suspend fun defaultProfileName(profile: ConnectionProfile): DefaultProfileName {
        val prefs = dataStore.data.first()
        val saved = prefs[sourceNameKey(profile.id)]?.takeIf { it.isNotBlank() }
        val fallback = DefaultProfileName(saved ?: profile.name)
        if (profile.groupId.isBlank()) return fallback
        val url = readSubscriptions(prefs).singleOrNull { it.groupId == profile.groupId }?.url
            ?.takeIf { it.isNotBlank() } ?: return fallback
        val remote = try {
            SubscriptionImport.fetch(url, timeoutMs = 4000).profiles
        } catch (_: SubscriptionError) {
            return fallback
        }
        val address = server(profile)
        val candidates = remote.filter { server(it) == address }
        // Several accounts may share one endpoint. If the password changed, use the
        // address alone only when it identifies a single account on both sides.
        val found = candidates.singleOrNull { it.password == profile.password }
            ?: candidates.singleOrNull()?.takeIf {
                profiles.first().count { it.groupId == profile.groupId && server(it) == address } == 1
            } ?: return fallback
        val name = found.name.filterNot(Char::isISOControl).trim().ifEmpty { return fallback }
        return DefaultProfileName(name, fromServer = true)
    }

    /** Local decoration survives subscription refresh and never changes credentials. */
    suspend fun personalize(
        id: String, symbol: Int, tint: Int, pinned: Boolean,
        iconNames: Map<Int, String>? = null, newName: String? = null, refreshedName: String? = null,
    ) {
        dataStore.edit { p ->
            if (id !in idList(p[idsKey])) return@edit
            p[symbolKey(id)] = symbol
            p[tintKey(id)] = tint
            p[pinnedKey(id)] = pinned
            if (iconNames != null) {
                val names = iconNames.mapNotNull { (key, label) ->
                    label.trim().takeIf { it.isNotEmpty() }?.let { "$key:$it" }
                }.toSet()
                if (names.isEmpty()) p.remove(iconNamesKey(id)) else p[iconNamesKey(id)] = names
            }
            if (!refreshedName.isNullOrBlank() && !p[groupIdKey(id)].isNullOrBlank()) {
                p[sourceNameKey(id)] = refreshedName
            }
            if (!newName.isNullOrBlank()) {
                if (sourceNameKey(id) !in p) p[nameKey(id)]?.let { p[sourceNameKey(id)] = it }
                p[nameKey(id)] = newName.trim()
            }
        }
    }

    suspend fun connected(id: String, at: Long) {
        dataStore.edit { p ->
            if (id in idList(p[idsKey])) p[connectedKey(id)] = maxOf(at, p[connectedKey(id)] ?: 0L)
        }
    }

    suspend fun saveProfile(profile: ConnectionProfile) = withContext(Dispatchers.IO) {
        dataStore.edit { write(it, profile) }
    }

    suspend fun deleteProfile(id: String) = withContext(Dispatchers.IO) {
        dataStore.edit { prefs ->
            remove(prefs, id)
            forgetEmptySubscriptions(prefs)
        }
    }

    suspend fun createProfile(name: String, peer: String, vkHashes: String, workers: Int, listenPort: Int, password: String): ConnectionProfile =
        ConnectionProfile(UUID.randomUUID().toString(), name, peer, vkHashes, workers, listenPort, password).also { saveProfile(it) }

    suspend fun getProfileOnce(id: String): ConnectionProfile? {
        // The storage reads on its own threads; only the keystore needs one here.
        val prefs = dataStore.data.first()
        if (prefs[nameKey(id)] == null) return null
        return withContext(Dispatchers.IO) { read(prefs, id) }
    }

    suspend fun incrementProfileTraffic(id: String, additionalTrafficMb: Double) = withContext(Dispatchers.IO) {
        if (id.isBlank() || additionalTrafficMb <= 0.0) return@withContext
        dataStore.edit { prefs ->
            // The device total first: until 1.5.1 it was not kept and starts from the profiles.
            prefs[deviceTrafficKey] = deviceTraffic(prefs[deviceTrafficKey], profileTraffic(prefs)) + additionalTrafficMb
            // The profile may have been deleted since.
            if (id in idList(prefs[idsKey])) prefs[trafficKey(id)] = (prefs[trafficKey(id)] ?: 0.0) + additionalTrafficMb
        }
    }

    /** The order the user gave the profiles; one added or deleted meanwhile keeps its place at the end or stays away. */
    suspend fun reorderProfiles(order: List<String>) = withContext(Dispatchers.IO) {
        dataStore.edit { prefs ->
            val ids = idList(prefs[idsKey])
            prefs[idsKey] = (order.filter { it in ids } + ids.filter { it !in order }).joinToString(",")
        }
    }

    /** Makes the profile the active one: its server and password go to the engine's settings. */
    suspend fun applyProfile(context: Context, id: String) {
        val p = getProfileOnce(id) ?: return
        val peerWithPort = PeerAddress.ensurePort(p.peer, PeerAddress.DTLS_PORT)
        // A call link the profile carries (from qWDTT) is kept with it but not used: the
        // calls come from VK Teams or the account.
        settings.save(peerWithPort, "", p.workersPerHash, p.listenPort)
        settings.saveConnectionPassword(p.password)
        settings.saveDiagKey(p.diagKey)
        settings.saveCurrentProfile(p.id, p.name)
    }
}
