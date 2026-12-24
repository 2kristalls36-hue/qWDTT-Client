package com.wdtt.client.lite

import android.content.Context
import com.wdtt.client.MainActivity
import com.wdtt.client.ProfilesStore
import com.wdtt.client.SettingsStore
import com.wdtt.client.TunnelControl
import com.wdtt.client.TunnelManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Connect / disconnect for the home screen. Lite always runs the RAW tunnel. */
object TunnelActions {

    enum class Problem { NoProfile, NoCallLink, NoVkAccount, NoAccountCalls }

    fun problemText(problem: Problem): String = when (problem) {
        Problem.NoProfile -> "Профиль не выбран."
        Problem.NoCallLink -> "Для подключения нужна ссылка на звонок VK."
        Problem.NoVkAccount -> "Для подключения нужен вход в аккаунт VK."
        Problem.NoAccountCalls -> "Не удалось создать звонок VK."
    }

    /**
     * Applies the active profile, RAW mode and power. Returns why it cannot connect, or null.
     * [offline]: only what is on the device, nothing asked of VK (the account's calls, a new
     * call link) — for a start that goes straight to the pause on a trusted Wi‑Fi network;
     * the rest is done when the pause ends (TunnelService.prepareThenStart).
     */
    suspend fun prepareActive(context: Context, offline: Boolean = false): Problem? {
        val settings = SettingsStore(context)
        val profileId = settings.currentProfileId.first()
        if (profileId.isBlank() || ProfilesStore(context).getProfileOnce(profileId) == null) return Problem.NoProfile
        prepareSettings(context, profileId)
        when (LiteSettings(context).connectMethod.first()) {
            // The main way: VK Teams, a call of its own for each group, made by the engine.
            ConnectMethod.Teams -> return prepareTeams(context)
            // The VK account and its calls, as many as the power level.
            ConnectMethod.Account -> return if (offline) Problem.NoVkAccount.takeUnless { vkSignedIn() } else prepareAccount(context)
            ConnectMethod.CallLink -> Unit
        }
        // Without a VK call link the tunnel service stops silently; say so instead —
        // unless the VK account is signed in: then the link is created automatically.
        // Neither the profile nor the settings have a link: with a signed-in VK account a
        // default link is created (then every profile without its own link uses it).
        if (settings.vkHashes.first().isBlank()) {
            if (offline) return Problem.NoCallLink.takeUnless { vkSignedIn() }
            if (!createDefaultCallLink(context).isSuccess) return Problem.NoCallLink
            prepareSettings(context, profileId)
        }
        return null
    }

    private suspend fun vkSignedIn(): Boolean =
        withContext(Dispatchers.Main) { com.wdtt.client.vkauth.VkSession.hasSessionCookie() }

    /** The preparation before the tunnel starts (the account's calls), while it runs. */
    @Volatile private var preparing: kotlinx.coroutines.Job? = null

    /**
     * Connects. The button shows «Подключение» at once: the preparation (with the VK
     * account it asks VK about the calls and may create one, which takes seconds, longer
     * right after a disconnect while the network settles) runs inside that state, so a tap
     * never looks lost. A tap while it runs is a disconnect and cancels it; a preparation
     * that cannot connect takes the button back and says why.
     */
    fun connect(activity: MainActivity, onProblem: (Problem) -> Unit) {
        if (preparing?.isActive == true) return
        val appContext = activity.applicationContext
        // Why the last connection ended no longer matters: a new one is asked for (and the
        // pause on a trusted network never reaches TunnelManager.start, which clears it).
        TunnelManager.stopNotice.value = null
        preparing = TunnelManager.scope.launch {
            // On a trusted Wi‑Fi network the connection goes straight to its pause: no
            // «Подключение» first, nothing asked of VK until the pause ends.
            val trusted = TrustedWifi.current(appContext)
            if (trusted == null) withContext(Dispatchers.Main) { TunnelManager.beginConnecting() }
            val problem = prepareActive(appContext, offline = trusted != null)
            if (!isActive) return@launch
            if (problem != null) {
                withContext(Dispatchers.Main) {
                    TunnelManager.cancelConnectingIfNeeded()
                    onProblem(problem)
                }
                return@launch
            }
            withContext(Dispatchers.Main) {
                activity.prepareVpnThen {
                    // Shown paused at once; the service confirms it (or, off that network by
                    // then, connects after all).
                    if (trusted != null) TunnelManager.trustedPause.value = trusted
                    TunnelControl.startPrepared(appContext, preparedOffline = trusted != null)
                }
            }
            val profileId = SettingsStore(appContext).currentProfileId.first()
            refreshSubscription(appContext, profileId)
        }
    }

    fun disconnect(context: Context) {
        preparing?.cancel()
        preparing = null
        // Still preparing, nothing started: the button goes back at once.
        TunnelManager.cancelConnectingIfNeeded()
        TunnelControl.stop(context.applicationContext)
    }

    private var switching: kotlinx.coroutines.Job? = null

    /**
     * Another profile becomes the active one. A connection that is on goes over to it: stopped,
     * the profile applied, connected again. Only applied, the old server would go on working
     * under the name of the new profile. Without a connection nothing is started.
     */
    fun useProfile(context: Context, activity: MainActivity?, profileId: String, onProblem: (Problem) -> Unit) {
        val appContext = context.applicationContext
        val before = switching
        switching = TunnelManager.scope.launch {
            // One after another: the last profile tapped is the one that stays.
            before?.join()
            if (SettingsStore(appContext).currentProfileId.first() == profileId) return@launch
            val on = isOn() || preparing?.isActive == true
            if (on) {
                withContext(Dispatchers.Main) { disconnect(appContext) }
                kotlinx.coroutines.withTimeoutOrNull(STOP_WAIT_MS) { while (isOn()) kotlinx.coroutines.delay(50) }
            }
            ProfilesStore(appContext).applyProfile(appContext, profileId)
            if (on && activity != null) withContext(Dispatchers.Main) { connect(activity, onProblem) }
        }
    }

    private const val STOP_WAIT_MS = 5_000L

    private fun isOn() = TunnelManager.running.value || TunnelManager.isConnecting.value ||
        TunnelManager.isReconnecting.value || TunnelManager.trustedPause.value != null

    /**
     * Copies the profile into the engine settings with the chosen power and RAW mode. With
     * a call link (no account): anonymous joining, the old stream counts on one link.
     */
    private suspend fun prepareSettings(context: Context, profileId: String) {
        val settings = SettingsStore(context)
        ProfilesStore(context).applyProfile(context, profileId)
        settings.saveConnectionMode(SettingsStore.CONNECTION_MODE_RAWTUN)
        settings.saveWorkersPerHash(LiteSettings(context).powerLevel.first().workers)
        settings.saveVkAuthMode("anonymous")
    }

    /**
     * VK Teams: no account and no call link; the engine creates a call for each group of 8
     * streams, as many calls as the power level (1, 2, 5). Over the profile's settings.
     */
    private suspend fun prepareTeams(context: Context): Problem? {
        val level = LiteSettings(context).powerLevel.first()
        val settings = SettingsStore(context)
        settings.saveVkAuthMode(SettingsStore.VK_AUTH_TEAMS)
        settings.saveWorkersPerHash(level.accountWorkers)
        RawLog.add("[VK] VK Teams: звонков ${level.calls}, уровень ${level.title}")
        return null
    }

    /**
     * The VK account: the account's calls for the power level (Стабильный 1, Сбалансированный
     * 2, Максимальный 5; created or replaced as needed), 8 streams each, joined through the
     * account. Over the profile's settings (server, password) applied just before. Also the
     * way on when VK Teams gives no access (TunnelManager.fallBackToAccount).
     */
    internal suspend fun prepareAccount(context: Context): Problem? {
        val signedIn = withContext(Dispatchers.Main) { com.wdtt.client.vkauth.VkSession.hasSessionCookie() }
        if (!signedIn) return Problem.NoVkAccount
        val level = LiteSettings(context).powerLevel.first()
        val calls = AccountCalls.ensure(context, level.calls).getOrElse { return Problem.NoAccountCalls }
        val settings = SettingsStore(context)
        settings.saveVkAuthMode("account")
        settings.saveVkHashes(calls.joinToString(","))
        settings.saveWorkersPerHash(calls.size * SettingsStore.VK_ACCOUNT_WORKERS_PER_CALL)
        RawLog.add("[VK] аккаунт: звонков ${calls.size}, уровень ${level.title}")
        return null
    }

    /**
     * Creates a VK call through the signed-in account and saves its link into the
     * profile. Fails when there is no VK session or VK refuses.
     */
    suspend fun createCallLink(context: Context, profileId: String): Result<String> {
        val result = newCallHash(context)
        result.onSuccess { hash ->
            RawLog.add("[VK] call link created for the profile")
            saveCallLink(context, profileId, "https://vk.com/call/join/$hash")
        }.onFailure { RawLog.add("[VK] call link not created: ${it.message}") }
        return result
    }

    /**
     * The call link VK reports gone is replaced by a new call: the profile's own link if it
     * has one, otherwise the default link from the settings. The engine settings are then
     * filled again from the profile, so they carry the new link.
     */
    suspend fun recreateDeadCallLink(context: Context): Result<String> {
        val profileId = SettingsStore(context).currentProfileId.first()
        val profile = ProfilesStore(context).getProfileOnce(profileId)
            ?: return Result.failure(IllegalStateException("Профиль не выбран."))
        if (!LiteSettings(context).callLinkMode.first()) {
            // The account's calls: those VK says have ended are replaced.
            prepareSettings(context, profileId)
            return when (val problem = prepareAccount(context)) {
                null -> Result.success(SettingsStore(context).vkHashes.first())
                else -> Result.failure(IllegalStateException(problemText(problem)))
            }
        }
        val made = if (profile.vkHashes.isNotBlank()) createCallLink(context, profileId) else createDefaultCallLink(context)
        if (made.isSuccess) prepareSettings(context, profileId)
        return made
    }

    /**
     * Creates a VK call through the signed-in account and saves it as the default link in
     * the settings (used by profiles without their own link).
     */
    suspend fun createDefaultCallLink(context: Context): Result<String> {
        val result = newCallHash(context)
        result.onSuccess { hash ->
            RawLog.add("[VK] default call link created")
            saveDefaultCallLink(context, hash)
        }.onFailure { RawLog.add("[VK] call link not created: ${it.message}") }
        return result
    }

    /**
     * A new call through the signed-in account. The access token is first asked for over
     * HTTP with the session cookies. VK may answer that with a page that only works in the
     * browser (permission request, a new sign-in flow on another domain): then the same
     * request opens in the VK window, where the session is, and the token is taken from it.
     */
    private suspend fun newCallHash(context: Context): Result<String> {
        val signedIn = withContext(Dispatchers.Main) { com.wdtt.client.vkauth.VkSession.hasSessionCookie() }
        if (!signedIn) return Result.failure(IllegalStateException("Вход в аккаунт VK не выполнен."))
        when (val first = com.wdtt.client.vkauth.VkCallHashGenerator.generateOutcome(context)) {
            is com.wdtt.client.vkauth.CallHashOutcome.Success -> return Result.success(first.hash)
            is com.wdtt.client.vkauth.CallHashOutcome.Failure -> {
                val e = first.error
                RawLog.add("[VK] call link over HTTP failed: ${e.kind} phase=${e.phase} http=${e.httpCode ?: "-"} api=${e.apiCode ?: "-"}")
                if (e.kind != com.wdtt.client.vkauth.CallHashErrorKind.AuthRequired) return Result.failure(IllegalStateException(e.userMessage))
            }
        }
        RawLog.add("[VK] access token: opening the VK window")
        val token = try {
            com.wdtt.client.vkauth.VkLoginActivity.awaitAccessToken(context)
        } catch (c: kotlinx.coroutines.CancellationException) {
            // The caller went away: that is a cancellation, not a refused access. The wait
            // running out (also a cancellation exception) is a refusal like any other.
            if (c !is kotlinx.coroutines.TimeoutCancellationException) throw c
            RawLog.add("[VK] access token not received: timeout")
            return Result.failure(IllegalStateException("Доступ не получен."))
        } catch (t: Throwable) {
            RawLog.add("[VK] access token not received: ${t.message}")
            return Result.failure(IllegalStateException("Доступ не получен."))
        }
        return com.wdtt.client.vkauth.VkCallHashGenerator.generateWithToken(token)
    }

    /** Saves the default call link (or hash) and re-applies the active profile. */
    suspend fun saveDefaultCallLink(context: Context, link: String) {
        val clean = link.split(Regex("[,\\s]+"))
            .map { com.wdtt.client.stripVkUrlStatic(it) }
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString(",")
        val settings = SettingsStore(context)
        settings.saveGlobalVkHashes(clean)
        val active = settings.currentProfileId.first()
        if (active.isNotBlank() && ProfilesStore(context).getProfileOnce(active) != null) {
            ProfilesStore(context).applyProfile(context, active)
        }
    }

    /** Saves the VK call link (or hash) into the profile and re-applies it if active. */
    suspend fun saveCallLink(context: Context, profileId: String, link: String) {
        val store = ProfilesStore(context)
        val profile = store.getProfileOnce(profileId) ?: return
        val clean = link.split(Regex("[,\\s]+"))
            .map { com.wdtt.client.stripVkUrlStatic(it) }
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString(",")
        store.saveProfile(profile.copy(vkHashes = clean, useGlobalHashes = clean.isBlank()))
        if (SettingsStore(context).currentProfileId.first() == profileId) store.applyProfile(context, profileId)
    }

    /** Best effort: the server may be unreachable before the tunnel is up. */
    suspend fun refreshSubscription(context: Context, profileId: String) {
        val profile = ProfilesStore(context).getProfileOnce(profileId) ?: return
        ProfileStatusClient.fetch(context, profile.peer, profile.password)?.let {
            LiteSettings(context).saveSubscription(profileId, it)
        }
    }
}
