package com.wdtt.client

import android.content.Context
import android.content.pm.PackageManager
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class SettingsStore(context: Context) {
    private val appContext = context.applicationContext
    companion object {
        /**
         * Account mode: VK gives 10 relays per call for one account, and the calls' quotas
         * are independent; 8 per call leaves 2 for the relays VK holds a while after a
         * network change (qWDTT 1.4.6). The power level is the number of calls.
         */
        const val VK_ACCOUNT_WORKERS_PER_CALL = 8

        /** The engine's -vk-auth: teams (VK Teams) or account (the VK account's calls). */
        const val VK_AUTH_TEAMS = "teams"
        const val VK_AUTH_ACCOUNT = "account"
        /** VK Teams: no call link; the engine creates a call for each group itself. */
        const val VK_TEAMS_PLACEHOLDER = "vkteams"
        /** VK Teams: calls the engine creates at most in one run (go_client teamsMaxCalls). */
        const val VK_TEAMS_MAX_CALLS = 6

        fun normalizeVkAuthMode(mode: String?): String = when {
            mode.equals(VK_AUTH_ACCOUNT, ignoreCase = true) -> VK_AUTH_ACCOUNT
            // Also "anonymous" (a call link without the account), saved until 1.6.0.
            else -> VK_AUTH_TEAMS
        }
        const val MAX_VK_HASHES = 6
        private val Context.dataStore by preferencesDataStore("settings")
        private val PEER = stringPreferencesKey("peer")
        private val VK_HASHES = stringPreferencesKey("vk_hashes")
        private val WORKERS_PER_HASH = intPreferencesKey("workers_per_hash")
        private val LISTEN_PORT = intPreferencesKey("listen_port")
        /** Старая настройка (TCP вместо UDP), читается для миграции в TURN_TRANSPORT. */
        private val TURN_TCP_ENABLED = booleanPreferencesKey("turn_tcp_enabled")
        /** Транспорт до TURN-relay VK: udp / tcp. Заменяет TURN_TCP_ENABLED. */
        private val TURN_TRANSPORT = stringPreferencesKey("turn_transport")
        /** Свои TURN-адреса вместо адресов VK: IP или IP:порт через запятую. */
        private val TURN_HOSTS = stringPreferencesKey("turn_hosts")

        private val EXCLUDED_APPS = stringPreferencesKey("excluded_apps")
        /** Apps for «Только выбранные»; [EXCLUDED_APPS] is the list for «Мимо туннеля». */
        private val ALLOWED_APPS = stringPreferencesKey("allowed_apps")

        // ═══ Пароли и Управление ═══
        private val CONNECTION_PASSWORD = stringPreferencesKey("connection_password")
        private val CONNECTION_PASSWORD_ENCRYPTED = stringPreferencesKey("connection_password_encrypted")
        /** Ключ диагностики сервера (dk= из ссылки) для текущего профиля. */
        private val DIAG_KEY_ENCRYPTED = stringPreferencesKey("diag_key_encrypted")

        /** Keys nobody reads any more: removed once from the settings of an older version. */
        internal val REMOVED_KEYS = listOf(
            // The captcha solver and joining by a call link (removed in 1.6.0).
            "captcha_mode", "captcha_solve_method", "captcha_wbv_solve_method", "vk_anon_path", "global_vk_hashes", "secondary_vk_hash",
            // Settings of qWDTT that qWDTT Client never showed, secrets of its server setup among them.
            "protocol", "sni", "manual_ports_enabled", "server_dtls_port", "server_wg_port", "server_direct_port", "server_raw_port",
            "no_dtls_enabled", "deploy_ip", "deploy_login", "deploy_password", "deploy_password_encrypted", "deploy_ssh_use_key",
            "deploy_ssh_private_key", "deploy_ssh_private_key_encrypted", "deploy_ssh_key_passphrase", "deploy_ssh_key_passphrase_encrypted",
            "deploy_ssh_key_name", "deploy_ssh_port", "deploy_dns1", "deploy_dns2", "deploy_main_password", "deploy_main_password_encrypted",
            "deploy_admin_id", "deploy_admin_id_encrypted", "deploy_bot_token", "deploy_bot_token_encrypted", "detailed_logs", "interface_role",
            "is_dynamic_color", "theme_palette", "update_last_check_at", "update_latest_version", "update_last_error",
            "update_check_interval_hours", "update_postpone_until", "update_postpone_version", "include_beta_updates",
            "support_notice_shown_version_code", "auto_switch_to_logs", "stop_on_wifi", "bypass_auto_refresh", "connection_pipeline_enabled",
            "sort_profiles_by_ping", "sub_auto_refresh_hours", "has_seen_welcome_dialog",
        )

        private val VK_AUTH_MODE = stringPreferencesKey("vk_auth_mode") // "teams" or "account"
        private val GO_DNS_PRESET = stringPreferencesKey("go_dns_preset") // yandex/cloudflare/google/custom
        private val GO_DNS_CUSTOM = stringPreferencesKey("go_dns_custom")
        private val GO_DNS_DOH_CUSTOM = stringPreferencesKey("go_dns_doh_custom")
        private val OBFS_MODE = stringPreferencesKey("obfs_mode") // "unified" (по умолчанию), "audio" или "video"
        
        // ═══ VPN Exclusions Mode ═══
        private val IS_WHITELIST = booleanPreferencesKey("is_whitelist")
        private val SPLIT_TUNNEL_WHITELIST_MIGRATED = booleanPreferencesKey("split_tunnel_whitelist_migrated")
        /** Обход VPN: IP/CIDR/wildcard/домены, по одному на строку. */
        private val BYPASS_ROUTES = stringPreferencesKey("bypass_routes")

        // ═══ Theme Mode ═══
        private val THEME_MODE = stringPreferencesKey("theme_mode") // "system", "light", "dark"

        val CURRENT_PROFILE_ID = stringPreferencesKey("current_profile_id")
        val CURRENT_PROFILE_NAME = stringPreferencesKey("current_profile_name")

        // ═══ Поведение ═══
        private val CONNECTION_MODE = stringPreferencesKey("connection_mode")
        private val SOCKS_PORT = intPreferencesKey("socks_port")
        private val SOCKS_AUTH_ENABLED = booleanPreferencesKey("socks_auth_enabled")
        private val SOCKS_USERNAME = stringPreferencesKey("socks_username")
        private val SOCKS_PASSWORD = stringPreferencesKey("socks_password")
        private val SOCKS_PASSWORD_ENCRYPTED = stringPreferencesKey("socks_password_encrypted")

        const val DEFAULT_SOCKS_PORT = 1080
        const val CONNECTION_MODE_SOCKS = "socks"
        /** rawtun = IP-пакеты из VPN-интерфейса напрямую в движок; socks = локальный SOCKS5 без VPN. */
        const val CONNECTION_MODE_RAWTUN = "rawtun"

        private val LAST_SEEN_VERSION_CODE = intPreferencesKey("last_seen_version_code")

        private val migrationMutex = Mutex()
        private val migrationReady = CompletableDeferred<Unit>()
        @Volatile
        private var migrationStarted = false

        const val TURN_TRANSPORT_UDP = "udp"
        const val TURN_TRANSPORT_TCP = "tcp"
        /** "tls" из прошлой сборки становится TCP: VK не поддерживает TURN по TLS. */
        fun normalizeTurnTransport(transport: String?): String {
            return when {
                transport.equals(TURN_TRANSPORT_TCP, ignoreCase = true) -> TURN_TRANSPORT_TCP
                transport.equals("tls", ignoreCase = true) -> TURN_TRANSPORT_TCP
                else -> TURN_TRANSPORT_UDP
            }
        }

        /**
         * Маскировка трафика. По умолчанию «unified» (qWDTT 1.5.1): голос и видео —
         * мелкие пакеты идут как аудио (OPUS), крупные отдельным видеопотоком (H.264).
         * Начинается как аудио и делится на два потока, только если сервер объявил
         * поддержку; со старым сервером остаётся аудио. «audio» и «video» — только если
         * сохранены явно (в интерфейсе выбора нет).
         */
        fun normalizeObfsMode(mode: String?): String {
            return when {
                mode.equals("video", ignoreCase = true) -> "video"
                mode.equals("audio", ignoreCase = true) -> "audio"
                else -> "unified"
            }
        }

        fun normalizeConnectionMode(mode: String?): String {
            return when {
                mode.equals(CONNECTION_MODE_SOCKS, ignoreCase = true) -> CONNECTION_MODE_SOCKS
                // Also "vpn" (through WireGuard), which qWDTT had.
                else -> CONNECTION_MODE_RAWTUN
            }
        }

        fun normalizeSocksPort(port: Int): Int = port.coerceIn(1, 65535)

        fun socksListenAddress(port: Int): String = "127.0.0.1:${normalizeSocksPort(port)}"

        /** DNS для Go-резолвера (login.vk.ru, api.vk.me). */
        fun normalizeGoDnsPreset(preset: String?): String {
            return when (preset?.trim()?.lowercase()) {
                "cloudflare", "google", "custom", "operator",
                "doh-yandex", "doh-cloudflare", "doh-google", "doh-custom" -> preset.trim().lowercase()
                else -> "yandex" // включая устаревший "auto"
            }
        }

        fun isDohGoDnsPreset(preset: String?): Boolean {
            return normalizeGoDnsPreset(preset).startsWith("doh")
        }

        fun normalizeGoDnsServers(raw: String?): String {
            if (raw.isNullOrBlank()) return ""
            return raw.split(",", " ", "\n", ";")
                .map { it.trim() }
                .filter { it.matches(Regex("""\d{1,3}(?:\.\d{1,3}){3}""")) }
                .distinct()
                .joinToString(",")
        }

        fun normalizeGoDnsDohUrls(raw: String?): String {
            if (raw.isNullOrBlank()) return ""
            return raw.split(",", "\n", ";")
                .mapNotNull { normalizeGoDnsDohUrlSingle(it) }
                .distinct()
                .joinToString(",")
        }

        private fun normalizeGoDnsDohUrlSingle(raw: String): String? {
            val trimmed = raw.trim()
            if (!trimmed.startsWith("https://", ignoreCase = true)) return null
            return try {
                val url = java.net.URL(trimmed)
                if (url.host.isNullOrBlank()) return null
                val path = url.path.trim('/')
                if (path.isEmpty()) trimmed.trimEnd('/') + "/dns-query" else trimmed
            } catch (_: Exception) {
                null
            }
        }

        data class GoDnsDisplay(
            val preset: String,
            val title: String,
            val servers: List<String>,
        )

        fun goDnsDisplay(preset: String, customRaw: String = ""): GoDnsDisplay {
            return when (normalizeGoDnsPreset(preset)) {
                "cloudflare" -> GoDnsDisplay("cloudflare", "Cloudflare", listOf("1.1.1.1", "1.0.0.1"))
                "google" -> GoDnsDisplay("google", "Google DNS", listOf("8.8.8.8", "8.8.4.4"))
                "doh-yandex" -> GoDnsDisplay("doh-yandex", "Яндекс DoH", listOf("common.dot.dns.yandex.net"))
                "doh-cloudflare" -> GoDnsDisplay("doh-cloudflare", "Cloudflare DoH", listOf("cloudflare-dns.com"))
                "doh-google" -> GoDnsDisplay("doh-google", "Google DoH", listOf("dns.google"))
                "doh-custom" -> {
                    val urls = normalizeGoDnsDohUrls(customRaw)
                        .split(",")
                        .filter { it.isNotEmpty() }
                    GoDnsDisplay("doh-custom", "Свой DoH", urls)
                }
                "custom" -> {
                    val servers = normalizeGoDnsServers(customRaw)
                        .split(",")
                        .filter { it.isNotEmpty() }
                    GoDnsDisplay("custom", "Свой DNS", servers)
                }
                // Адреса берутся у текущей сети в момент подключения (NetworkDns).
                "operator" -> GoDnsDisplay("operator", "Операторский DNS", emptyList())
                else -> GoDnsDisplay("yandex", "Яндекс DNS", listOf("77.88.8.8", "77.88.8.1"))
            }
        }

        fun goDnsDisplayFromArg(arg: String): GoDnsDisplay {
            val trimmed = arg.trim()
            return when {
                trimmed.startsWith("custom:", ignoreCase = true) ->
                    goDnsDisplay("custom", trimmed.removePrefix("custom:").removePrefix("CUSTOM:"))
                trimmed.startsWith("doh:", ignoreCase = true) ->
                    goDnsDisplay("doh-custom", trimmed.removePrefix("doh:").removePrefix("DOH:"))
                else -> goDnsDisplay(trimmed)
            }
        }

        suspend fun resolveGoDnsArg(context: Context): String {
            awaitMigrations(context)
            val store = SettingsStore(context)
            return store.resolveGoDnsArg()
        }

        suspend fun awaitMigrations(context: Context) {
            if (!migrationStarted) {
                SettingsStore(context.applicationContext)
            }
            migrationReady.await()
        }

        private fun scheduleMigrations(store: SettingsStore) {
            if (migrationStarted) return
            synchronized(this) {
                if (migrationStarted) return
                migrationStarted = true
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    migrationMutex.withLock {
                        try {
                            store.migrateSecretsToKeystore()
                            store.migrateLegacyWhitelistMode()
                            store.runVersionMigrations()
                        } finally {
                            if (!migrationReady.isCompleted) {
                                migrationReady.complete(Unit)
                            }
                        }
                    }
                }
            }
        }
    }

    private val dataStore = appContext.dataStore
    private val secureStore = SecureStringStore(appContext)

    init {
        scheduleMigrations(this)
    }

    val peer: Flow<String> = dataStore.data.map { it[PEER] ?: "" }
    val vkHashes: Flow<String> = dataStore.data.map { it[VK_HASHES] ?: "" }
    val workersPerHash: Flow<Int> = dataStore.data.map { it[WORKERS_PER_HASH] ?: 9 }
    val listenPort: Flow<Int> = dataStore.data.map { it[LISTEN_PORT] ?: 9000 }
    /**
     * Транспорт до TURN-relay VK. Пока пользователь не выбрал явно — берётся из
     * старой настройки TURN_TCP_ENABLED (по умолчанию TCP).
     */
    val turnTransport: Flow<String> = dataStore.data.map { prefs ->
        prefs[TURN_TRANSPORT]?.let { normalizeTurnTransport(it) }
            ?: if (prefs[TURN_TCP_ENABLED] ?: true) TURN_TRANSPORT_TCP else TURN_TRANSPORT_UDP
    }
    val turnHosts: Flow<String> = dataStore.data.map { it[TURN_HOSTS] ?: "" }

    val excludedApps: Flow<String> = dataStore.data.map { it[EXCLUDED_APPS] ?: "" }
    val allowedApps: Flow<String> = dataStore.data.map { it[ALLOWED_APPS] ?: "" }

    suspend fun saveAllowedApps(packages: String) {
        dataStore.edit { prefs -> prefs[ALLOWED_APPS] = packages }
    }

    /**
     * Each mode keeps its own list (qWDTT Client). Once: the current selection goes to
     * the list of the current mode, and the legacy qWDTT inversion is marked done — it
     * would otherwise flip a «Только выбранные» list on the first connection.
     */
    /** (excluded, allowed) after the split: the one list goes to the current mode. */
    internal fun splitAppLists(isWhitelist: Boolean, current: String): Pair<String, String> =
        if (isWhitelist) "" to current else current to ""

    suspend fun migrateSplitAppLists() {
        dataStore.edit { prefs ->
            if (prefs[ALLOWED_APPS] == null) {
                val (excluded, allowed) = splitAppLists(prefs[IS_WHITELIST] == true, prefs[EXCLUDED_APPS] ?: "")
                prefs[EXCLUDED_APPS] = excluded
                prefs[ALLOWED_APPS] = allowed
            }
            prefs[SPLIT_TUNNEL_WHITELIST_MIGRATED] = true
        }
    }

    // ═══ Пароли и Управление ═══
    val connectionPassword: Flow<String> = dataStore.data.map {
        readSecret(it, CONNECTION_PASSWORD_ENCRYPTED, CONNECTION_PASSWORD)
    }
    val diagKey: Flow<String> = dataStore.data.map {
        readSecret(it, DIAG_KEY_ENCRYPTED, DIAG_KEY_ENCRYPTED)
    }

    val vkAuthMode: Flow<String> = dataStore.data.map { normalizeVkAuthMode(it[VK_AUTH_MODE]) }
    val goDnsPreset: Flow<String> = dataStore.data.map { normalizeGoDnsPreset(it[GO_DNS_PRESET]) }
    val goDnsCustom: Flow<String> = dataStore.data.map { it[GO_DNS_CUSTOM] ?: "" }
    val goDnsDohCustom: Flow<String> = dataStore.data.map { it[GO_DNS_DOH_CUSTOM] ?: "" }
    val obfsMode: Flow<String> = dataStore.data.map { normalizeObfsMode(it[OBFS_MODE]) }

    // ═══ VPN Exclusions Mode ═══
    val isWhitelist: Flow<Boolean> = dataStore.data.map { it[IS_WHITELIST] ?: false }
    val bypassRoutes: Flow<String> = dataStore.data.map { it[BYPASS_ROUTES] ?: "" }

    // ═══ Theme Mode ═══

    val themeMode: Flow<String> = dataStore.data.map { it[THEME_MODE] ?: "system" }

    val currentProfileId: Flow<String> = dataStore.data.map { it[CURRENT_PROFILE_ID] ?: "" }
    val currentProfileName: Flow<String> = dataStore.data.map { it[CURRENT_PROFILE_NAME] ?: "" }

    // ═══ Поведение ═══
    val connectionMode: Flow<String> = dataStore.data.map { normalizeConnectionMode(it[CONNECTION_MODE]) }
    val socksPort: Flow<Int> = dataStore.data.map { normalizeSocksPort(it[SOCKS_PORT] ?: DEFAULT_SOCKS_PORT) }
    val socksAuthEnabled: Flow<Boolean> = dataStore.data.map { it[SOCKS_AUTH_ENABLED] ?: false }
    val socksUsername: Flow<String> = dataStore.data.map { it[SOCKS_USERNAME] ?: "" }
    val socksPassword: Flow<String> = dataStore.data.map {
        readSecret(it, SOCKS_PASSWORD_ENCRYPTED, SOCKS_PASSWORD)
    }

    suspend fun saveConnectionMode(mode: String) {
        dataStore.edit { prefs -> prefs[CONNECTION_MODE] = normalizeConnectionMode(mode) }
    }

    suspend fun saveThemeMode(mode: String) {
        dataStore.edit { prefs ->
            prefs[THEME_MODE] = mode
        }
    }

    suspend fun saveCurrentProfile(id: String, name: String) {
        dataStore.edit { prefs ->
            prefs[CURRENT_PROFILE_ID] = id
            prefs[CURRENT_PROFILE_NAME] = name
        }
    }

    suspend fun save(
        peer: String,
        vkHashes: String,
        workersPerHash: Int,
        listenPort: Int,
    ) {
        dataStore.edit { prefs ->
            val cleanVkHashes = vkHashes.split(Regex("[,\\s\\n]+"))
                .map { stripVkUrlStatic(it) }
                .filter { it.isNotBlank() }
                .distinct()
                .joinToString(",")

            prefs[PEER] = peer
            prefs[VK_HASHES] = cleanVkHashes
            prefs[WORKERS_PER_HASH] = workersPerHash
            prefs[LISTEN_PORT] = listenPort
        }
    }

    /** The account's calls the engine joins (account mode). */
    suspend fun saveVkHashes(hashes: String) {
        dataStore.edit { prefs -> prefs[VK_HASHES] = hashes }
    }

    suspend fun saveWorkersPerHash(workers: Int) {
        dataStore.edit { prefs -> prefs[WORKERS_PER_HASH] = workers }
    }

    suspend fun saveExcludedApps(packages: String) {
        dataStore.edit { prefs ->
            prefs[EXCLUDED_APPS] = packages
            prefs[SPLIT_TUNNEL_WHITELIST_MIGRATED] = true
        }
    }

    suspend fun saveConnectionPassword(password: String) {
        dataStore.edit { prefs ->
            prefs.putSecret(CONNECTION_PASSWORD_ENCRYPTED, CONNECTION_PASSWORD, password)
        }
    }

    suspend fun saveDiagKey(key: String) {
        dataStore.edit { prefs ->
            prefs.putSecret(DIAG_KEY_ENCRYPTED, DIAG_KEY_ENCRYPTED, key.trim())
        }
    }
    
    suspend fun saveVkAuthMode(mode: String) {
        val normalized = normalizeVkAuthMode(mode)
        dataStore.edit { prefs ->
            prefs[VK_AUTH_MODE] = normalized
        }
    }

    suspend fun resolveGoDnsArg(): String {
        return when (val preset = normalizeGoDnsPreset(goDnsPreset.first())) {
            "custom" -> {
                val servers = normalizeGoDnsServers(goDnsCustom.first())
                if (servers.isNotEmpty()) "custom:$servers" else "yandex"
            }
            "doh-custom" -> {
                val urls = normalizeGoDnsDohUrls(goDnsDohCustom.first())
                if (urls.isNotEmpty()) "doh:$urls" else "doh-yandex"
            }
            else -> preset
        }
    }

    /**
     * Turns one app on or off in the list of a mode. The stored list itself is edited, not a copy
     * shown on the screen: two quick taps used to lose the first of them.
     */
    suspend fun toggleApp(packageName: String, on: Boolean, onlySelected: Boolean) {
        val key = if (onlySelected) ALLOWED_APPS else EXCLUDED_APPS
        dataStore.edit { prefs ->
            val now = prefs[key].orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
            prefs[key] = (if (on) now + packageName else now - packageName).joinToString(",")
            if (!onlySelected) prefs[SPLIT_TUNNEL_WHITELIST_MIGRATED] = true
        }
    }

    /** Changes the bypass addresses as they are stored now (see [toggleApp]). */
    suspend fun editBypassRoutes(change: (List<String>) -> List<String>) {
        dataStore.edit { prefs ->
            prefs[BYPASS_ROUTES] = change(BypassRoutes.parseRules(prefs[BYPASS_ROUTES].orEmpty())).joinToString("\n")
        }
    }

    suspend fun saveBypassRoutes(raw: String) {
        dataStore.edit { prefs -> prefs[BYPASS_ROUTES] = raw.trim() }
    }

    suspend fun saveExceptionsMode(isWhitelist: Boolean) {
        dataStore.edit { prefs ->
            prefs[IS_WHITELIST] = isWhitelist
            prefs[SPLIT_TUNNEL_WHITELIST_MIGRATED] = true
        }
    }

    suspend fun migrateLegacyWhitelistMode() {
        val currentPrefs = dataStore.data.first()
        if (currentPrefs[SPLIT_TUNNEL_WHITELIST_MIGRATED] == true) return

        val hasLegacyWhitelist = currentPrefs[IS_WHITELIST] == true
        val installedApps = if (hasLegacyWhitelist) installedSplitTunnelPackages() else emptySet()
        dataStore.edit { prefs ->
            if (prefs[SPLIT_TUNNEL_WHITELIST_MIGRATED] == true) return@edit

            if (prefs[IS_WHITELIST] == true) {
                val legacyExcluded = prefs[EXCLUDED_APPS]
                    ?.split(",")
                    ?.filter { it.isNotEmpty() }
                    ?.toSet()
                    ?: emptySet()
                prefs[EXCLUDED_APPS] = (installedApps - legacyExcluded).sorted().joinToString(",")
            }

            prefs[SPLIT_TUNNEL_WHITELIST_MIGRATED] = true
        }
    }

    private fun installedSplitTunnelPackages(): Set<String> {
        return runCatching {
            appContext.packageManager
                .getInstalledApplications(PackageManager.GET_META_DATA)
                .map { it.packageName }
                .filter {
                    it != appContext.packageName &&
                        !it.contains("vkontakte") &&
                        !it.contains("vk.calls")
                }
                .toSet()
        }.getOrDefault(emptySet())
    }

    private suspend fun migrateSecretsToKeystore() {
        dataStore.edit { prefs ->
            prefs.migrateSecret(CONNECTION_PASSWORD_ENCRYPTED, CONNECTION_PASSWORD)
            prefs.migrateSecret(SOCKS_PASSWORD_ENCRYPTED, SOCKS_PASSWORD)
        }
    }

    private suspend fun runVersionMigrations() {
        val currentCode = BuildConfig.VERSION_CODE
        dataStore.edit { prefs ->
            val lastSeen = prefs[LAST_SEEN_VERSION_CODE] ?: 0
            if (currentCode <= lastSeen) {
                return@edit
            }
            // A key is found by its name, whatever type its value was.
            for (name in REMOVED_KEYS) prefs -= stringPreferencesKey(name)
            prefs[LAST_SEEN_VERSION_CODE] = currentCode
        }
    }

    private fun readSecret(
        prefs: Preferences,
        encryptedKey: Preferences.Key<String>,
        legacyKey: Preferences.Key<String>
    ): String {
        val encrypted = prefs[encryptedKey]
        val fromSecure = secureStore.decrypt(encrypted)
        if (!fromSecure.isNullOrEmpty()) return fromSecure
        // Если encrypted-ключ ещё хранит legacy plaintext (без v1:)
        if (!encrypted.isNullOrBlank() && !encrypted.startsWith("v1:")) {
            return encrypted
        }
        if (legacyKey != encryptedKey) {
            return prefs[legacyKey] ?: ""
        }
        return ""
    }

    private fun MutablePreferences.putSecret(
        encryptedKey: Preferences.Key<String>,
        legacyKey: Preferences.Key<String>,
        value: String
    ) {
        if (value.isBlank()) {
            remove(encryptedKey)
            if (legacyKey != encryptedKey) remove(legacyKey)
        } else {
            this[encryptedKey] = secureStore.encrypt(value)
            // Важно: для SSH-ключа encryptedKey == legacyKey — нельзя remove после записи.
            if (legacyKey != encryptedKey) {
                remove(legacyKey)
            }
        }
    }

    private fun MutablePreferences.migrateSecret(
        encryptedKey: Preferences.Key<String>,
        legacyKey: Preferences.Key<String>
    ) {
        val legacyValue = this[legacyKey]
        val encryptedValue = this[encryptedKey]
        if (!encryptedValue.isNullOrBlank()) {
            remove(legacyKey)
            return
        }
        if (!legacyValue.isNullOrBlank()) {
            runCatching {
                this[encryptedKey] = secureStore.encrypt(legacyValue)
                remove(legacyKey)
            }
        }
    }
}

/** Извлекает хеш из VK ссылки */
fun stripVkUrlStatic(input: String): String {
    var s = input.trim()
    val lower = s.lowercase()
    val prefixes = listOf(
        "https://vk.com/call/join/",
        "http://vk.com/call/join/",
        "https://m.vk.com/call/join/",
        "http://m.vk.com/call/join/",
        "https://vk.ru/call/join/",
        "http://vk.ru/call/join/",
        "https://m.vk.ru/call/join/",
        "http://m.vk.ru/call/join/",
        "m.vk.com/call/join/",
        "vk.com/call/join/",
        "m.vk.ru/call/join/",
        "vk.ru/call/join/"
    )
    for (prefix in prefixes) {
        if (lower.startsWith(prefix)) {
            s = s.substring(prefix.length)
            break
        }
    }
    val qIdx = s.indexOf('?')
    if (qIdx != -1) s = s.substring(0, qIdx)
    val hIdx = s.indexOf('#')
    if (hIdx != -1) s = s.substring(0, hIdx)
    return s.trimEnd('/')
}
