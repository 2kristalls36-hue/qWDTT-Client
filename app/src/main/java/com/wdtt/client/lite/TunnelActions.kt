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

    enum class Problem { NoProfile, NoVkAccount, NoAccountCalls }

    fun problemText(problem: Problem): String = when (problem) {
        Problem.NoProfile -> "Профиль не выбран."
        Problem.NoVkAccount -> "Для подключения нужен вход в аккаунт VK."
        Problem.NoAccountCalls -> "Не удалось создать звонок VK."
    }

    /**
     * Applies the active profile, RAW mode and power. Returns why it cannot connect, or null.
     * [offline]: only what is on the device, nothing asked of VK (the account's
     * calls) — for a start that goes straight to the pause on a trusted Wi‑Fi network;
     * the rest is done when the pause ends (TunnelService.prepareThenStart).
     */
    suspend fun prepareActive(context: Context, offline: Boolean = false): Problem? {
        val settings = SettingsStore(context)
        val profileId = settings.currentProfileId.first()
        if (profileId.isBlank() || ProfilesStore(context).getProfileOnce(profileId) == null) return Problem.NoProfile
        prepareSettings(context, profileId)
        return when (LiteSettings(context).connectMethod.first()) {
            // The main way: VK Teams, a call of its own for each group, made by the engine.
            ConnectMethod.Teams -> prepareTeams(context)
            // The VK account and its calls, as many as the power level.
            ConnectMethod.Account -> if (offline) Problem.NoVkAccount.takeUnless { vkSignedIn() } else prepareAccount(context)
        }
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

    /** Copies the profile into the engine settings with the RAW mode; the way of connecting comes after. */
    private suspend fun prepareSettings(context: Context, profileId: String) {
        ProfilesStore(context).applyProfile(context, profileId)
        SettingsStore(context).saveConnectionMode(SettingsStore.CONNECTION_MODE_RAWTUN)
    }

    /**
     * VK Teams: no account and no call link; the engine creates a call for each group of 8
     * streams, as many calls as the power level (1, 2, 5). Over the profile's settings.
     */
    private suspend fun prepareTeams(context: Context): Problem? {
        val level = LiteSettings(context).powerLevel.first()
        val settings = SettingsStore(context)
        settings.saveVkAuthMode(SettingsStore.VK_AUTH_TEAMS)
        settings.saveWorkersPerHash(level.workers)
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
        settings.saveVkAuthMode(SettingsStore.VK_AUTH_ACCOUNT)
        settings.saveVkHashes(calls.joinToString(","))
        settings.saveWorkersPerHash(calls.size * SettingsStore.VK_ACCOUNT_WORKERS_PER_CALL)
        RawLog.add("[VK] аккаунт: звонков ${calls.size}, уровень ${level.title}")
        return null
    }

    /** Best effort: the server may be unreachable before the tunnel is up. */
    suspend fun refreshSubscription(context: Context, profileId: String) {
        val profile = ProfilesStore(context).getProfileOnce(profileId) ?: return
        ProfileStatusClient.fetch(context, profile.peer, profile.password)?.let {
            LiteSettings(context).saveSubscription(profileId, it)
        }
    }
}
