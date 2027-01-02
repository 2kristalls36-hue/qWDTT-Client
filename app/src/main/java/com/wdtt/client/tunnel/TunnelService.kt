package com.wdtt.client

import android.app.Notification
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.LinkProperties
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import com.wdtt.client.lite.AutoConnect
import com.wdtt.client.lite.LiteSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged

private const val TUNNEL_NOTIFICATION_ID = 1

class TunnelService : Service() {
    companion object {
        /** Bound the initial wait for a modem after boot or a long ACC sleep. */
        private const val MODEM_WAIT_MS = 90_000L
        /** The Live Update line is written to the journal once per process. */
        private var promotionLogged = false
        /** From a switch of the default network to the restart, screen on / off. */
        const val DEFAULT_SWITCH_DELAY_MS = 1_500L
        const val DEFAULT_SWITCH_DELAY_ASLEEP_MS = 5_000L
        /** Least time between two restarts for a network switch or loss. */
        const val SWITCH_RESTART_GAP_MS = 20_000L
        /**
         * The default-network watch (restart at once when the transport's network is lost).
         * Off until it is tried on a test server: with it on, a phone that moved its default
         * between Wi‑Fi and mobile lost the internet for minutes. Off, the app behaves on a
         * network change as 1.2.2 does.
         */
        const val FAST_NETWORK_SWITCH = false
        /** Stop because Android gave the VPN to another app: forced, no connect grace. */
        const val ACTION_STOP_REVOKED = "STOP_REVOKED"
    }

    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var updateJob: Job? = null
    private var readJob: Job? = null
    private var autoStartJob: Job? = null
    // What the notification is about now; the face is made from it and the live facts.
    private var phase: NotificationPhase = NotificationPhase.Connecting()
    private var profileName = ""
    private var level = com.wdtt.client.lite.PowerLevel.Balanced
    private var factsJob: Job? = null
    private var postedFace: NotificationFace? = null
    private var postedAt = 0L
    // «Уведомление о подключении» in the settings; read once at the start, then followed.
    @Volatile private var notificationShown = true
    private var notificationSettingJob: Job? = null
    // Whether the posted notification was the shown kind (null: nothing posted).
    private var postedShown: Boolean? = null
    
    // Network Monitoring
    private var connectivityManager: ConnectivityManager? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    @Volatile private var networkRecoveryJob: Job? = null
    private var lastNetworkRecoveryAttemptMs = 0L
    private var screenStateReceiver: BroadcastReceiver? = null
    private var wakeRecoveryJob: Job? = null
    private var wakeGraceUntilMs = 0L
    private var screenOffAtMs = 0L
    @Volatile private var deviceWasInteractive = true
    private val activeNetworks: MutableSet<Network> = java.util.concurrent.ConcurrentHashMap.newKeySet()
    private val networkFingerprints = java.util.concurrent.ConcurrentHashMap<Network, String>()
    private var lastUnderlyingFingerprint = ""
    // Address sets (NetworkRecovery.addressFingerprint) last evaluated per network; callbacks and the debounce job.
    private val addressBaselines = java.util.concurrent.ConcurrentHashMap<Network, Set<String>>()
    private var addressJob: Job? = null
    // The default network itself (DefaultNetworkWatch): a switch restarts the transport at once.
    @Volatile private var defaultCallback: ConnectivityManager.NetworkCallback? = null
    private val defaultWatch = DefaultNetworkWatch<Network>()
    private val handover = HandoverWatch<Network>()
    @Volatile private var handoverJob: Job? = null
    private val lossGrace = NetworkLossGrace()
    @Volatile private var defaultSwitchJob: Job? = null
    private var lastDefaultSwitchRecoveryMs = 0L
    /** The network the transport runs on: the default one when it last (re)started. */
    @Volatile private var transportNetwork: Network? = null
    @Volatile private var mobileUnderlyingNetwork: Network? = null
    @Volatile private var isTunnelPaused = false
    // Trusted Wi‑Fi: a Wi‑Fi watcher, a settings watcher and one pending evaluation.
    private var trustedCallback: ConnectivityManager.NetworkCallback? = null
    private var trustedSettingsJob: Job? = null
    private var trustedEvalJob: Job? = null
    private var startGateJob: Job? = null
    // The pause is in effect here (the app may show it a moment earlier, see TunnelActions.connect).
    private var pauseApplied = false
    // Preparing a start the app left to the service (after a pause on a trusted network).
    private var prepareJob: Job? = null
    private var lastWifiEventMs = 0L
    @Volatile private var recoveringFromNetworkLoss = false
    private var callRecoveryJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        NotificationHelper.ensureTunnelChannel(this)
        createNotificationChannel()
        followNotificationSetting()
        followNotificationFacts()
        com.wdtt.client.lite.UptimeLog.follow(this, TunnelManager.scope)
        logPromotion()
        // Сразу берем лок при создании
        acquireWakeLock()
        setupNetworkCallback()
        setupDefaultNetworkCallback()
        setupScreenStateReceiver()
        watchPhoneCalls()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            null -> {
                val id = AutoConnect.session(this)
                if (id != 0L) startAutomatic(id) else startSaved(NotificationPhase.Restoring)
            }
            AutoConnect.RESTORE -> startAutomatic(intent.getLongExtra(AutoConnect.EXTRA_SESSION, 0L))
            "START_SAVED" -> {
                autoStartJob?.cancel()
                startSaved(NotificationPhase.Connecting(), intent.getBooleanExtra(TunnelControl.EXTRA_PREPARED_OFFLINE, false))
            }
            "STOP", ACTION_STOP_REVOKED -> {
                AutoConnect.forget(this)
                stopTunnel()
                return START_NOT_STICKY
            }
        }
        return START_STICKY
    }

    /** Promote immediately. A head unit can take a while to bring its modem back. */
    private fun startAutomatic(id: Long) {
        if (TunnelManager.sessionActive() || TunnelManager.isReconnecting.value ||
            autoStartJob?.isActive == true || readJob?.isActive == true ||
            startGateJob?.isActive == true || prepareJob?.isActive == true) return
        updateNotification(NotificationPhase.WaitingNetwork)
        if (id == 0L || id != AutoConnect.session(this)) {
            stopSelf()
            return
        }
        TunnelManager.beginConnecting()
        val app = applicationContext
        autoStartJob = TunnelManager.scope.launch(Dispatchers.Main) {
            val lite = LiteSettings(app)
            val started = android.os.SystemClock.elapsedRealtime()
            TunnelManager.addNetworkLog("[СОН] Автоподключение. Ждём сеть.")
            while (isActive) {
                if (id != AutoConnect.session(app)) {
                    stopTunnel()
                    return@launch
                }
                val elapsed = android.os.SystemClock.elapsedRealtime() - started
                if (readyAfterSleep(elapsed) != null) break
                if (elapsed >= MODEM_WAIT_MS) {
                    // Leave the request armed for the next network callback, without holding a wake lock.
                    TunnelManager.addNetworkLog("[СОН] Сеть пока недоступна. Повторим при её появлении.")
                    stopTunnel()
                    return@launch
                }
                delay(1_000)
            }
            SettingsStore.awaitMigrations(app)
            val trusted = trustedSsidNow()
            if (id != AutoConnect.session(app) || !lite.connectOnBoot.first() || !AutoConnect.granted(app)) {
                AutoConnect.forget(app)
                stopTunnel()
                return@launch
            }
            TunnelManager.addNetworkLog("[СОН] Сеть доступна. Восстанавливаем подключение.")
            watchTrustedWifi()
            if (trusted != null) enterTrustedPause(trusted) else prepareThenStart()
        }
    }

    /** The app is excluded from its own VPN. Some operators block Android validation. */
    private fun readyAfterSleep(elapsed: Long): Network? {
        val network = connectivityManager?.activeNetwork ?: return null
        val caps = nonVpnCaps(network) ?: return null
        if (!dataAvailable(caps)) return null
        if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) return network
        return network.takeIf { elapsed >= 5_000L && !readAddresses(it).isNullOrEmpty() }
    }

    /** Starts the connection on the saved settings; [shown] — what the notification says meanwhile. */
    private fun startSaved(shown: NotificationPhase, preparedOffline: Boolean = false) {
        updateNotification(shown)
        val appContext = applicationContext
        readJob?.cancel()
        readJob = TunnelManager.scope.launch {
            val params = try {
                SettingsStore.awaitMigrations(appContext)
                savedParams(SettingsStore(appContext))
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                TunnelManager.addNetworkLog("[КЛИЕНТ] Ошибка чтения настроек: ${e.message}")
                null
            }
            launch(Dispatchers.Main) {
                // Started anew by the system there may be nothing to connect with.
                val ready = params != null &&
                    (shown != NotificationPhase.Restoring || RestorePolicy.canRestore(params.peer, params.vkHashes, params.vkAuthMode))
                if (ready) startTunnel(params, preparedOffline) else {
                    AutoConnect.forget(appContext)
                    stopTunnel()
                }
            }
        }
    }

    private suspend fun savedParams(store: SettingsStore): TunnelParams {
        val basePeer = store.peer.first()
        return TunnelParams(
            peer = if (basePeer.isBlank()) basePeer else PeerAddress.withPort(basePeer, PeerAddress.RAW_PORT),
            vkHashes = store.vkHashes.first(),
            workersPerHash = store.workersPerHash.first(),
            port = store.listenPort.first(),
            connectionPassword = store.connectionPassword.first(),
            vkAuthMode = store.vkAuthMode.first(),
            goDnsArg = store.resolveGoDnsArg(),
            obfsMode = SettingsStore.normalizeObfsMode(store.obfsMode.first()),
            turnTransport = store.turnTransport.first(),
            turnHosts = store.turnHosts.first(),
            diagKey = store.diagKey.first(),
            diagPorts = PeerAddress.diagPorts(basePeer),
        )
    }

    /**
     * Every start passes here: on a trusted Wi‑Fi network the connection is paused
     * right away instead of being brought up.
     */
    private fun startTunnel(params: TunnelParams, preparedOffline: Boolean) {
        watchTrustedWifi()
        startGateJob?.cancel()
        startGateJob = TunnelManager.scope.launch {
            val trusted = trustedSsidNow()
            launch(Dispatchers.Main) {
                when {
                    trusted != null -> enterTrustedPause(trusted)
                    // The app expected the pause and asked VK nothing: that is done first.
                    preparedOffline -> prepareThenStart()
                    else -> launchTunnel(params)
                }
            }
        }
    }

    /**
     * A start whose preparation was left to the service: after a pause on a trusted network,
     * or when the network changed between the tap and the start. «Подключение» from here on;
     * the account's calls are asked of VK now, then the tunnel starts.
     */
    private fun prepareThenStart() {
        if (prepareJob?.isActive == true) return
        startGateJob?.cancel()
        pauseApplied = false
        TunnelManager.trustedPause.value = null
        TunnelManager.beginConnecting()
        updateNotification(NotificationPhase.Connecting())
        val appContext = applicationContext
        prepareJob = TunnelManager.scope.launch {
            val problem = com.wdtt.client.lite.TunnelActions.prepareActive(appContext)
            launch(Dispatchers.Main) {
                if (problem != null) {
                    val text = com.wdtt.client.lite.TunnelActions.problemText(problem)
                    com.wdtt.client.lite.RawLog.add("[СЕТЬ] Подключение не начато: $text")
                    AutoConnect.forget(appContext)
                    stopTunnel()
                    TunnelManager.stopNotice.value = text
                    return@launch
                }
                startSaved(NotificationPhase.Connecting())
            }
        }
    }

    private fun launchTunnel(params: TunnelParams) {
        // The service may still be the one of the previous connection.
        lossGrace.cancel()
        handoverJob?.cancel()
        isTunnelPaused = false
        recoveringFromNetworkLoss = false
        transportNetwork = defaultWatch.current() ?: transportNetwork
        updateNotification(NotificationPhase.Connecting())
        acquireWakeLock()
        acquireWifiLock()

        TunnelManager.start(this, params)
        startStatsUpdater()
    }

    private fun stopTunnel() {
        autoStartJob?.cancel()
        readJob?.cancel()
        lossGrace.cancel()
        handoverJob?.cancel()
        networkRecoveryJob?.cancel()
        updateJob?.cancel()
        unwatchTrustedWifi()
        pauseApplied = false
        TunnelManager.trustedPause.value = null

        TunnelManager.stop(force = true)
        releaseWakeLock()
        releaseWifiLock()
        stopForeground(STOP_FOREGROUND_REMOVE)
        postedFace = null
        postedShown = null
        getSystemService(NotificationManager::class.java).cancel(TUNNEL_NOTIFICATION_ID)
        TunnelWidgetProvider.updateWidgetState(applicationContext, false, "Нажмите для подключения")
        QuickToggleTileService.requestTileUpdate(applicationContext)
        stopSelf()
    }

    // ── Trusted Wi‑Fi ──────────────────────────────────────────────────────────

    /** The trusted network the device is on now, or null (feature off, other network, name unknown). */
    private suspend fun trustedSsidNow(): String? {
        val lite = com.wdtt.client.lite.LiteSettings(applicationContext)
        val ssids = lite.trustedSsids.first()
        if (!lite.trustedWifi.first() || ssids.isEmpty()) return null
        var wifi = com.wdtt.client.lite.TrustedWifi.read(applicationContext, requireBackground = false)
        // Wi‑Fi is up but its name is not known yet: it usually comes within seconds. Without
        // access in the background it may never come there, so the start is not held up.
        val canRead = com.wdtt.client.lite.TrustedWifi.hasBackgroundPermission(applicationContext)
        val deadline = System.currentTimeMillis() + com.wdtt.client.lite.TrustedWifi.SSID_WAIT_MS
        while (canRead && wifi.connected && wifi.problem == null && wifi.ssid.isBlank() && System.currentTimeMillis() < deadline) {
            delay(com.wdtt.client.lite.TrustedWifi.SSID_RETRY_MS)
            wifi = com.wdtt.client.lite.TrustedWifi.read(applicationContext, requireBackground = false)
        }
        return wifi.ssid.takeIf { wifi.ssidKnown && com.wdtt.client.lite.TrustedWifi.isTrusted(it, ssids) }
    }

    /** Wi‑Fi events and the settings both lead to one evaluation. */
    private fun watchTrustedWifi() {
        val cm = connectivityManager ?: return
        if (trustedCallback == null) {
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    lastWifiEventMs = System.currentTimeMillis()
                    scheduleTrustedEval(
                        if (TunnelManager.trustedPause.value != null) com.wdtt.client.lite.TrustedWifi.EXIT_DELAY_MS
                        else com.wdtt.client.lite.TrustedWifi.ENTER_DELAY_MS,
                    )
                }

                override fun onLost(network: Network) {
                    lastWifiEventMs = System.currentTimeMillis()
                    // A moment for the lost network to leave the system list, then resume.
                    scheduleTrustedEval(
                        if (TunnelManager.trustedPause.value != null) 1_500L else com.wdtt.client.lite.TrustedWifi.EXIT_DELAY_MS,
                    )
                }

                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    // Signal strength changes often: do not push back an evaluation already
                    // pending. While paused this still matters: the name of a network the
                    // device moved to may only become known here.
                    if (trustedEvalJob?.isActive == true) return
                    scheduleTrustedEval(
                        if (TunnelManager.trustedPause.value != null) com.wdtt.client.lite.TrustedWifi.EXIT_DELAY_MS
                        else com.wdtt.client.lite.TrustedWifi.ENTER_DELAY_MS,
                    )
                }
            }
            val request = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                .build()
            runCatching { cm.registerNetworkCallback(request, callback) }
                .onSuccess { trustedCallback = callback }
        }
        if (trustedSettingsJob?.isActive != true) {
            val lite = com.wdtt.client.lite.LiteSettings(applicationContext)
            trustedSettingsJob = TunnelManager.scope.launch {
                kotlinx.coroutines.flow.combine(lite.trustedWifi, lite.trustedSsids) { on, list -> on to list }
                    .distinctUntilChanged()
                    .collect { scheduleTrustedEval(0L) }
            }
        }
    }

    private fun unwatchTrustedWifi() {
        startGateJob?.cancel()
        prepareJob?.cancel()
        trustedEvalJob?.cancel()
        trustedSettingsJob?.cancel()
        trustedSettingsJob = null
        trustedCallback?.let { cb -> runCatching { connectivityManager?.unregisterNetworkCallback(cb) } }
        trustedCallback = null
    }

    private fun scheduleTrustedEval(delayMs: Long) {
        trustedEvalJob?.cancel()
        trustedEvalJob = TunnelManager.scope.launch {
            delay(delayMs)
            evaluateTrustedWifi()
        }
    }

    private suspend fun evaluateTrustedWifi() {
        val lite = com.wdtt.client.lite.LiteSettings(applicationContext)
        val enabled = lite.trustedWifi.first()
        val ssids = lite.trustedSsids.first()
        val wifi = com.wdtt.client.lite.TrustedWifi.read(applicationContext, requireBackground = false)
        val paused = TunnelManager.trustedPause.value != null
        val active = TunnelManager.running.value || TunnelManager.isConnecting.value
        when (com.wdtt.client.lite.TrustedWifi.decide(enabled, active, paused, wifi, ssids)) {
            com.wdtt.client.lite.TrustedWifi.Transition.Pause ->
                kotlinx.coroutines.withContext(Dispatchers.Main) { enterTrustedPause(wifi.ssid) }
            com.wdtt.client.lite.TrustedWifi.Transition.Resume ->
                kotlinx.coroutines.withContext(Dispatchers.Main) { resumeFromTrustedPause() }
            com.wdtt.client.lite.TrustedWifi.Transition.None -> {
                // Shortly after a Wi‑Fi event its name may still be unknown: look again.
                val since = System.currentTimeMillis() - lastWifiEventMs
                if (com.wdtt.client.lite.TrustedWifi.shouldLookAgain(enabled, active, paused, wifi, ssids, since)) {
                    scheduleTrustedEval(com.wdtt.client.lite.TrustedWifi.SSID_RETRY_MS)
                }
            }
        }
    }

    /** Tunnel and VPN down, the service stays with its notification and waits. */
    private fun enterTrustedPause(ssid: String) {
        lossGrace.cancel()
        handoverJob?.cancel()
        if (pauseApplied) return
        pauseApplied = true
        prepareJob?.cancel()
        // The network name stays out of the journal: users send it to others.
        com.wdtt.client.lite.RawLog.add("[СЕТЬ] Доверенная сеть Wi‑Fi: подключение приостановлено")
        updateJob?.cancel()
        networkRecoveryJob?.cancel()
        TunnelManager.stop(force = true)
        TunnelManager.trustedPause.value = ssid
        releaseWakeLock()
        releaseWifiLock()
        updateNotification(NotificationPhase.Paused(ssid))
    }

    private fun resumeFromTrustedPause() {
        if (TunnelManager.trustedPause.value == null) return
        com.wdtt.client.lite.RawLog.add("[СЕТЬ] Выход из доверенной сети Wi‑Fi: подключение восстанавливается")
        // While paused the VPN may have been given to another app: do not take it back.
        if (runCatching { android.net.VpnService.prepare(this) != null }.getOrDefault(true)) {
            AutoConnect.forget(this)
            TunnelManager.stopNotice.value = TunnelManager.NOTICE_VPN_TAKEN
            stopTunnel()
            return
        }
        // The account's calls may have ended during the pause, or were never asked for.
        prepareThenStart()
    }

    private fun setupNetworkCallback() {
        connectivityManager = getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager
        activeNetworks.clear()
        
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                super.onAvailable(network)
                lossGrace.cancel()
                val wasEmpty = activeNetworks.isEmpty()
                activeNetworks.add(network)
                rememberNetworkFingerprint(network)
                readAddresses(network)?.let { addressBaselines[network] = it }
                refreshMobileUnderlying()
                if (wasEmpty) {
                    if (isTunnelPaused) {
                        isTunnelPaused = false
                        Log.d("TunnelService", "Сеть появилась, возобновляем туннель")
                        recoveringFromNetworkLoss = true
                        updateNotification(NotificationPhase.WaitingNetwork)
                        scheduleNetworkReturnRecovery()
                    } else {
                        noteUnderlyingNetworkChange()
                    }
                } else {
                    noteUnderlyingNetworkChange()
                }
            }

            override fun onLost(network: Network) {
                super.onLost(network)
                val carriedTransport = network == transportNetwork
                activeNetworks.remove(network)
                networkFingerprints.remove(network)
                addressBaselines.remove(network)
                val wasMobileUnderlying = network == mobileUnderlyingNetwork
                if (wasMobileUnderlying || activeNetworks.isEmpty()) {
                    if (wasMobileUnderlying) mobileUnderlyingNetwork = null
                    refreshMobileUnderlying(excluding = network)
                }
                if (activeNetworks.isEmpty() && TunnelManager.running.value && !isTunnelPaused) {
                    handover.lost(network)
                    networkRecoveryJob?.cancel()
                    handoverJob?.cancel()
                    // A handover can report loss first and the replacement a few
                    // milliseconds later. Keep the VPN and engine alive across that gap.
                    if (TunnelManager.connectedGeneration() != null) {
                        lossGrace.start(::pauseForNetworkLoss)
                    } else {
                        pauseForNetworkLoss()
                    }
                } else if (FAST_NETWORK_SWITCH && carriedTransport && TunnelManager.running.value && !isTunnelPaused) {
                    // The network the streams went out through is gone, another one is up:
                    // start again on it at once, not after 15 s of silence in every stream.
                    onTransportNetworkLost()
                } else {
                    noteUnderlyingNetworkChange()
                }
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                super.onCapabilitiesChanged(network, networkCapabilities)
                if (network !in activeNetworks) return
                val prev = networkFingerprints[network]
                val next = rememberNetworkFingerprint(network)
                if (prev == null || prev != next) refreshMobileUnderlying()
                if (prev != null && prev != next) {
                    noteUnderlyingNetworkChange()
                }
            }

            override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
                super.onLinkPropertiesChanged(network, linkProperties)
                if (network !in activeNetworks) return
                noteUnderlyingNetworkChange()
                scheduleAddressCheck(network)
            }
        }

        // ВАЖНО: Слушаем только реальные (не VPN) сети с доступом в интернет.
        // Иначе интерфейс VPN (tun0) считается активной сетью, и при "Режиме полёта" activeNetworks не падает до 0.
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
            
        try {
            connectivityManager?.registerNetworkCallback(request, callback)
            networkCallback = callback
        } catch (e: RuntimeException) {
            Log.w("TunnelService", "Не удалось подписаться на изменения сетей", e)
        }
    }

    private fun pauseForNetworkLoss() {
        if (activeNetworks.isNotEmpty() || isTunnelPaused || !TunnelManager.running.value ||
            TunnelManager.trustedPause.value != null) return
        isTunnelPaused = true
        recoveringFromNetworkLoss = true
        lastUnderlyingFingerprint = ""
        Log.d("TunnelService", "Сеть потеряна, приостанавливаем туннель")
        TunnelManager.pause()
        updateNotification(NotificationPhase.WaitingNetwork)
    }

    private fun networkCapabilityFingerprint(caps: NetworkCapabilities): String {
        val transports = buildList {
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) add("wifi")
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) add("cell")
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) add("eth")
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) add("vpn")
        }.joinToString("+")
        val validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        val internet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        return "$transports|validated=$validated|internet=$internet"
    }

    private fun rememberNetworkFingerprint(network: Network): String {
        val cm = connectivityManager ?: return ""
        val caps = cm.getNetworkCapabilities(network) ?: return ""
        val fingerprint = networkCapabilityFingerprint(caps)
        networkFingerprints[network] = fingerprint
        return fingerprint
    }

    /**
     * The network the transport goes out through: the system default for this app (the
     * app is excluded from its own VPN, so this is the real network, not the tunnel),
     * when it is validated; otherwise the validated one Android would usually pick —
     * Wi‑Fi or Ethernet before cellular.
     */
    private fun primaryUnderlyingNetwork(): Network? {
        val cm = connectivityManager ?: return null
        fun validated(n: Network) =
            cm.getNetworkCapabilities(n)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        val default = runCatching { cm.activeNetwork }.getOrNull()
        if (default != null && default in activeNetworks && validated(default)) return default
        return activeNetworks.filter { validated(it) }.minByOrNull { n ->
            val caps = cm.getNetworkCapabilities(n)
            when {
                caps == null -> 3
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> 0
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> 1
                else -> 2
            }
        }
    }

    /**
     * Fingerprint of the primary network only. It used to cover every validated network,
     * so with mobile data kept on next to Wi‑Fi (the default on many phones) a flicker of
     * the cellular network restarted the whole connection while traffic went over Wi‑Fi.
     */
    private fun activeUnderlyingFingerprint(): String {
        val cm = connectivityManager ?: return ""
        val network = primaryUnderlyingNetwork() ?: return ""
        val caps = cm.getNetworkCapabilities(network) ?: return ""
        return "$network:${networkCapabilityFingerprint(caps)}"
    }

    private fun readAddresses(network: Network): Set<String>? {
        val lp = connectivityManager?.getLinkProperties(network) ?: return null
        return NetworkRecovery.addressFingerprint(lp.linkAddresses.map { it.address })
    }

    /**
     * The addresses of the network the transport goes out through changed (after a tower
     * change the phone gets a new address without losing the network). Link properties arrive
     * in bursts: the address set is compared after 2 s of quiet. A lost address — the streams
     * are dead, the engine is told (no process restart); an added one only goes to the journal.
     * The journal gets no addresses.
     */
    private fun scheduleAddressCheck(network: Network) {
        val carrier = transportNetwork ?: primaryUnderlyingNetwork()
        if (addressBaselines[network] == null || network != carrier) {
            // A network the transport does not run on: only keep its baseline current.
            readAddresses(network)?.let { addressBaselines[network] = it }
            return
        }
        addressJob?.cancel()
        addressJob = TunnelManager.scope.launch {
            delay(NetworkRecovery.ADDRESS_DEBOUNCE_MS)
            if (network !in activeNetworks) return@launch
            val old = addressBaselines[network] ?: return@launch
            val next = readAddresses(network) ?: return@launch
            addressBaselines[network] = next
            val change = NetworkRecovery.addressChange(old, next)
            if (change == NetworkRecovery.AddressChange.None) return@launch
            val carrier = transportNetwork ?: primaryUnderlyingNetwork()
            if (network != carrier || !TunnelManager.running.value || isTunnelPaused ||
                recoveringFromNetworkLoss || TunnelManager.trustedPause.value != null) return@launch
            if (change == NetworkRecovery.AddressChange.Lost) {
                val epoch = TunnelManager.sendNetChanged("address")
                TunnelManager.noteNetworkChanged()
                TunnelManager.addNetworkLog("[СЕТЬ] адрес изменился (epoch $epoch)")
            } else {
                TunnelManager.addNetworkLog("[СЕТЬ] добавлен адрес")
            }
        }
    }

    private fun noteUnderlyingNetworkChange() {
        val fingerprint = activeUnderlyingFingerprint()
        if (fingerprint.isEmpty()) return
        if (lastUnderlyingFingerprint.isEmpty()) {
            lastUnderlyingFingerprint = fingerprint
            return
        }
        if (fingerprint == lastUnderlyingFingerprint) return
        val capsOnly = NetworkRecovery.capsOnlyChange(lastUnderlyingFingerprint, fingerprint)
        val handoff = NetworkRecovery.mobileSwitch(lastUnderlyingFingerprint, fingerprint)
        TunnelManager.addNetworkLog("[СЕТЬ] Основная сеть: $lastUnderlyingFingerprint → $fingerprint")
        lastUnderlyingFingerprint = fingerprint
        if (capsOnly && TunnelManager.running.value && !isTunnelPaused && !recoveringFromNetworkLoss &&
            TunnelManager.trustedPause.value == null) {
            // The same network, other capabilities: the engine checks the streams, no restart.
            val epoch = TunnelManager.sendNetChanged("caps")
            TunnelManager.addNetworkLog("[СЕТЬ] свойства сети изменились (epoch $epoch)")
            return
        }
        TunnelManager.noteNetworkChanged()
        // The default callback observes the actual route. The generic callback can fire
        // before Android changes it, or just because the standby network flickered.
        if (handoff && defaultCallback != null && handover.observing() && TunnelManager.connectedGeneration() != null) {
            if (!recoveringFromNetworkLoss) networkRecoveryJob?.cancel()
            return
        }
        handleNetworkChange()
    }

    private fun handleNetworkChange() {
        if (recoveringFromNetworkLoss) {
            if (networkRecoveryJob?.isActive != true) scheduleNetworkReturnRecovery()
        } else {
            scheduleNetworkRecovery()
        }
    }

    private fun scheduleNetworkReturnRecovery() {
        networkRecoveryJob?.cancel()
        networkRecoveryJob = TunnelManager.scope.launch {
            if (!TunnelManager.running.value || isTunnelPaused) return@launch
            TunnelManager.addNetworkLog("[СЕТЬ] Сеть появилась. Ждём подтверждения и стабилизации.")
            val start = android.os.SystemClock.elapsedRealtime()
            delay(HandoverWatch.MOBILE_RETURN_MS)
            // Do not wait forever for Android's validation server if the operator
            // blocks it. Only the actual mobile default with a usable address may try.
            while (isActive && TunnelManager.running.value && !isTunnelPaused && TunnelManager.trustedPause.value == null) {
                val elapsed = android.os.SystemClock.elapsedRealtime() - start
                val network = chooseUnderlyingNetwork()
                val caps = nonVpnCaps(network)
                if (network != null && network in activeNetworks && caps != null) {
                    val mobile = isCellular(caps)
                    val validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                    val addressed = mobile && !validated && elapsed >= HandoverWatch.NORMAL_RETURN_MS &&
                        connectivityManager?.activeNetwork == network && !readAddresses(network).isNullOrEmpty()
                    if (HandoverWatch.canResume(elapsed, mobile, dataAvailable(caps), validated, addressed)) {
                        performNetworkRecovery("сеть появилась", returning = true)
                        if (isActive && !isTunnelPaused) recoveringFromNetworkLoss = false
                        return@launch
                    }
                }
                delay(if (elapsed < HandoverWatch.NORMAL_RETURN_MS) 250L else 1_000L)
            }
        }
    }

    private fun scheduleNetworkRecovery() {
        // The switch of the default network is handled at once (onDefaultNetworkSwitched).
        if (defaultSwitchHandled()) return
        networkRecoveryJob?.cancel()
        networkRecoveryJob = TunnelManager.scope.launch {
            if (!TunnelManager.running.value || isTunnelPaused) return@launch
            TunnelManager.addNetworkLog("[СЕТЬ] Сеть изменилась. Ждём стабилизации и переподключаемся.")
            delay(4_000)
            if (!TunnelManager.running.value || isTunnelPaused || defaultSwitchHandled() ||
                System.currentTimeMillis() < wakeGraceUntilMs || !hasValidatedUnderlyingNetwork()) return@launch
            performNetworkRecovery("смена сети")
        }
    }

    /** A restart for a switch of the default network is pending or was made just now. */
    private fun defaultSwitchHandled(): Boolean =
        defaultSwitchJob?.isActive == true || System.currentTimeMillis() - lastDefaultSwitchRecoveryMs < 15_000L

    private fun nonVpnCaps(network: Network?): NetworkCapabilities? {
        val cm = connectivityManager ?: return null
        val n = network ?: return null
        val caps = runCatching { cm.getNetworkCapabilities(n) }.getOrNull() ?: return null
        return caps.takeUnless { it.hasTransport(NetworkCapabilities.TRANSPORT_VPN) }
    }

    private fun chooseUnderlyingNetwork(preferred: Network? = null, excluding: Network? = null): Network? {
        val cm = connectivityManager ?: return null
        fun caps(n: Network?): NetworkCapabilities? {
            if (n == null || n == excluding) return null
            val c = runCatching { cm.getNetworkCapabilities(n) }.getOrNull() ?: return null
            return c.takeUnless { it.hasTransport(NetworkCapabilities.TRANSPORT_VPN) }
        }
        if (preferred != null && caps(preferred) != null) return preferred
        val default = runCatching { cm.activeNetwork }.getOrNull()
        if (default != null && caps(default) != null) return default
        transportNetwork?.let { if (it in activeNetworks && caps(it) != null) return it }
        val candidates = activeNetworks.filter { it != excluding }
        val ranked = candidates.mapNotNull { n -> caps(n)?.let { n to it } }.sortedWith(
            compareByDescending<Pair<Network, NetworkCapabilities>> {
                it.second.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            }.thenBy { pair ->
                when {
                    pair.second.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                        pair.second.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> 0
                    pair.second.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> 1
                    else -> 2
                }
            }
        )
        return ranked.firstOrNull()?.first ?: candidates.firstOrNull()
    }

    @Synchronized
    private fun setMobileFromCaps(caps: NetworkCapabilities?, isUnderlying: Boolean) {
        val cellular = caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
        val wifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val vpn = caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        val previous = TunnelManager.mobile.value
        val next = NetworkRecovery.mobileFor(cellular, wifi, vpn, isUnderlying, previous)
        if (next == previous) return
        TunnelManager.setNetMobile(next)
        fun word(on: Boolean) = if (on) "да" else "нет"
        TunnelManager.addNetworkLog(
            "[СЕТЬ] сотовая сеть: ${word(next)}; флаги: cellular=${word(cellular)}, wifi=${word(wifi)}, vpn=${word(vpn)}"
        )
    }

    @Synchronized
    private fun refreshMobileUnderlying(
        preferred: Network? = null,
        excluding: Network? = null,
        clearWhenNone: Boolean = true,
    ) {
        val network = chooseUnderlyingNetwork(preferred, excluding)
        if (network == null) {
            if (clearWhenNone) {
                mobileUnderlyingNetwork = null
                setMobileFromCaps(null, isUnderlying = true)
            }
            return
        }
        val caps = nonVpnCaps(network) ?: return
        mobileUnderlyingNetwork = network
        setMobileFromCaps(caps, isUnderlying = true)
    }

    @Synchronized
    private fun applyUnderlyingNetwork(network: Network, caps: NetworkCapabilities) {
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return
        mobileUnderlyingNetwork = network
        setMobileFromCaps(caps, isUnderlying = true)
    }

    @Synchronized
    private fun onDefaultNetworkLost(network: Network) {
        if (network != mobileUnderlyingNetwork) return
        val caps = nonVpnCaps(network)
        if (caps != null) {
            setMobileFromCaps(caps, isUnderlying = true)
            return
        }
        if (network in activeNetworks) return
        mobileUnderlyingNetwork = null
        refreshMobileUnderlying(excluding = network)
    }

    private fun isCellular(caps: NetworkCapabilities) = NetworkRecovery.isMobile(
        caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR),
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI),
        caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN),
    )

    private fun dataAvailable(caps: NetworkCapabilities) =
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL) &&
            (Build.VERSION.SDK_INT < 28 || caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_SUSPENDED))

    /** Ask for real server replies even if the old Wi-Fi remains connected or the screen is off. */
    private fun checkHandover(network: Network, reason: HandoverWatch.Reason) {
        if (isTunnelPaused || recoveringFromNetworkLoss) return
        val generation = TunnelManager.connectedGeneration() ?: return
        handoverJob?.cancel()
        handoverJob = TunnelManager.scope.launch {
            delay(HandoverWatch.SETTLE_MS)
            fun ready() = !isTunnelPaused && !recoveringFromNetworkLoss && handover.ready(network) &&
                nonVpnCaps(network)?.let(::dataAvailable) == true
            if (!ready() || TunnelManager.connectedGeneration() != generation) return@launch
            TunnelManager.addNetworkLog("[СЕТЬ] ${reason.description}, проверяем ответ сервера")
            TunnelManager.checkTunnel(generation, ::ready)
        }
    }

    /** The default callback reports the real path because this app is excluded from its VPN.
     * The optional FAST_NETWORK_SWITCH flag still controls forced restarts only. */
    private fun setupDefaultNetworkCallback() {
        val cm = connectivityManager ?: return
        refreshMobileUnderlying(clearWhenNone = false)
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return
                applyUnderlyingNetwork(network, caps)
                val reason = handover.update(
                    network, cellular = isCellular(caps), available = dataAvailable(caps),
                    confirmed = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
                )
                if (reason != null) checkHandover(network, reason)
            }

            override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
                handover.link(network, linkProperties.interfaceName)?.let { checkHandover(network, it) }
            }

            override fun onAvailable(network: Network) {
                if (FAST_NETWORK_SWITCH) {
                    when (val event = defaultWatch.available(network)) {
                        is DefaultNetworkWatch.Event.First -> if (transportNetwork == null) transportNetwork = network
                        is DefaultNetworkWatch.Event.Switched -> onDefaultNetworkSwitched(event.from, event.to)
                        else -> Unit
                    }
                }
                val caps = nonVpnCaps(network) ?: return
                applyUnderlyingNetwork(network, caps)
            }

            override fun onLost(network: Network) {
                handover.lost(network)
                onDefaultNetworkLost(network)
                if (FAST_NETWORK_SWITCH) defaultWatch.lost(network)
            }
        }
        if (runCatching { cm.registerDefaultNetworkCallback(callback) }.isSuccess) defaultCallback = callback
    }

    /**
     * The default network changed (Wi‑Fi ↔ mobile). While the network the transport runs on
     * is still up, nothing is restarted: its streams go on working, as in 1.2.2 (some phones,
     * OnePlus among them, move the default between Wi‑Fi and mobile by themselves as the
     * Wi‑Fi weakens, and restarting on every move made the connection start over and over,
     * each time joining the VK call anew until VK held it back for minutes). When that
     * network is gone, the transport starts again at once (onTransportNetworkLost).
     */
    private fun onDefaultNetworkSwitched(from: Network, to: Network) {
        if (!TunnelManager.running.value || isTunnelPaused || recoveringFromNetworkLoss ||
            TunnelManager.trustedPause.value != null) return
        val carrier = transportNetwork
        if (carrier != null && carrier in activeNetworks && isValidated(carrier)) {
            TunnelManager.addNetworkLog("[СЕТЬ] Основная сеть: ${networkKind(from)} → ${networkKind(to)}; подключение остаётся на прежней, пока она работает.")
            return
        }
        TunnelManager.addNetworkLog("[СЕТЬ] Основная сеть сменилась: ${networkKind(from)} → ${networkKind(to)}. Переподключаемся.")
        scheduleSwitchRestart("смена сети", to)
    }

    /** The network the transport ran on was lost while another one is up. */
    private fun onTransportNetworkLost() {
        if (recoveringFromNetworkLoss || TunnelManager.trustedPause.value != null) return
        TunnelManager.addNetworkLog("[СЕТЬ] Сеть подключения пропала. Переподключаемся через другую сеть.")
        scheduleSwitchRestart("сеть пропала", defaultWatch.current())
    }

    /**
     * Restart on [to] (the new default) after a short wait, once it is validated. At most
     * one such restart in [SWITCH_RESTART_GAP_MS]: a network that keeps changing does not
     * restart the connection over and over.
     */
    private fun scheduleSwitchRestart(reason: String, to: Network?) {
        networkRecoveryJob?.cancel()
        defaultSwitchJob?.cancel()
        defaultSwitchJob = TunnelManager.scope.launch {
            val settle = if (deviceWasInteractive) DEFAULT_SWITCH_DELAY_MS else DEFAULT_SWITCH_DELAY_ASLEEP_MS
            val sinceLast = System.currentTimeMillis() - lastDefaultSwitchRecoveryMs
            delay(maxOf(settle, SWITCH_RESTART_GAP_MS - sinceLast))
            val deadline = System.currentTimeMillis() + 6_000L
            while (to != null && !isValidated(to) && System.currentTimeMillis() < deadline) delay(250)
            if (!TunnelManager.running.value || isTunnelPaused || !hasValidatedUnderlyingNetwork()) return@launch
            lastDefaultSwitchRecoveryMs = System.currentTimeMillis()
            performNetworkRecovery(reason)
        }
    }

    private fun isValidated(network: Network): Boolean =
        connectivityManager?.getNetworkCapabilities(network)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true

    /** «Wi‑Fi», «мобильная», …: for the journal. */
    private fun networkKind(network: Network): String {
        val caps = connectivityManager?.getNetworkCapabilities(network) ?: return "прежняя"
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi‑Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "мобильная"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            else -> "другая"
        }
    }

    private suspend fun performNetworkRecovery(reason: String, returning: Boolean = false) {
        if (!TunnelManager.running.value || isTunnelPaused || TunnelManager.trustedPause.value != null) return
        if (!returning && !hasValidatedUnderlyingNetwork()) return
        lastNetworkRecoveryAttemptMs = System.currentTimeMillis()
        transportNetwork = defaultWatch.current() ?: transportNetwork
        updateNotification(NotificationPhase.Restoring)
        // VPN-интерфейс не пересоздаётся: он не привязан к сети (следует за
        // системной), а адрес устройства на сервере тот же. Приложения не видят
        // пропажи VPN, трафик не уходит мимо туннеля, пока поднимается транспорт.
        TunnelManager.addNetworkLog("[СЕТЬ] Перезапускаем транспорт для новой сети, VPN сохраняется.")
        TunnelManager.resumeAfterNetworkReturn(reason)
    }

    private fun hasValidatedUnderlyingNetwork(): Boolean {
        val cm = connectivityManager ?: return false
        return activeNetworks.any { network ->
            cm.getNetworkCapabilities(network)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        }
    }

    private fun setupScreenStateReceiver() {
        deviceWasInteractive = (getSystemService(POWER_SERVICE) as PowerManager).isInteractive
        TunnelManager.setScreenOn(deviceWasInteractive)
        if (!deviceWasInteractive) screenOffAtMs = android.os.SystemClock.elapsedRealtime()
        screenStateReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: android.content.Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_SCREEN_OFF -> {
                        deviceWasInteractive = false
                        TunnelManager.setScreenOn(false)
                        screenOffAtMs = android.os.SystemClock.elapsedRealtime()
                        wakeRecoveryJob?.cancel()
                        wakeRecoveryJob = null
                        wakeGraceUntilMs = 0L
                        TunnelManager.addNetworkLog("[СОН] Экран выключен: подключение перезапускается только при смене основной сети.")
                    }
                    Intent.ACTION_SCREEN_ON -> {
                        deviceWasInteractive = true
                        TunnelManager.setScreenOn(true)
                        val now = android.os.SystemClock.elapsedRealtime()
                        val screenOffDurationMs = if (screenOffAtMs > 0L) now - screenOffAtMs else 0L
                        screenOffAtMs = 0L
                        scheduleWakeRecovery(screenOffDurationMs)
                    }
                }
            }
        }
        registerReceiver(screenStateReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        })
    }

    /** The modem or the VPN service itself can be lost during suspend. Android
     * does not always replay network callbacks after the head unit resumes. */
    private suspend fun checkAfterSleep() {
        if (!LiteSettings(applicationContext).connectOnBoot.first()) return
        if (TunnelManager.trustedPause.value != null) {
            scheduleTrustedEval(0L)
            return
        }
        val start = android.os.SystemClock.elapsedRealtime()
        while (deviceWasInteractive && TunnelManager.running.value) {
            val elapsed = android.os.SystemClock.elapsedRealtime() - start
            val network = readyAfterSleep(elapsed)
            if (network == null) {
                if (elapsed >= MODEM_WAIT_MS) return
                delay(1_000)
                continue
            }
            if (isTunnelPaused || recoveringFromNetworkLoss) {
                // A real onAvailable and this reconciliation must not resume twice.
                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    if (!deviceWasInteractive || !TunnelManager.running.value ||
                        connectivityManager?.activeNetwork != network) return@withContext
                    activeNetworks.add(network)
                    refreshMobileUnderlying(preferred = network)
                    if (isTunnelPaused) {
                        isTunnelPaused = false
                        recoveringFromNetworkLoss = true
                    }
                    if (recoveringFromNetworkLoss && networkRecoveryJob?.isActive != true) scheduleNetworkReturnRecovery()
                }
                return
            }
            val generation = TunnelManager.connectedGeneration() ?: return
            fun ready() = deviceWasInteractive && !isTunnelPaused && !recoveringFromNetworkLoss &&
                connectivityManager?.activeNetwork == network && nonVpnCaps(network)?.let(::dataAvailable) == true
            fun hasTun() = RawTunVpnService.instance?.currentTunFd()?.fileDescriptor?.valid() == true
            if (!hasTun()) {
                if (!AutoConnect.granted(applicationContext)) return
                TunnelManager.restartTransportLimited("интерфейс VPN закрыт во сне") {
                    ready() && TunnelManager.connectedGeneration() == generation && !hasTun()
                }
            } else if (handoverJob?.isActive != true) {
                TunnelManager.checkTunnel(generation, ::ready)
            }
            return
        }
    }

    /** With auto-connect, reconcile the modem and the VPN first. Keep the
     * delayed safety check for all sessions while the engine checks its streams. */
    private fun scheduleWakeRecovery(screenOffDurationMs: Long) {
        wakeRecoveryJob?.cancel()
        wakeGraceUntilMs = System.currentTimeMillis() + 30_000L
        wakeRecoveryJob = TunnelManager.scope.launch {
            if (screenOffDurationMs >= 5_000L || isTunnelPaused || RawTunVpnService.instance == null) {
                delay(HandoverWatch.SETTLE_MS)
                checkAfterSleep()
            }
            if (!TunnelManager.running.value || isTunnelPaused) return@launch
            TunnelManager.addNetworkLog(
                "[СОН] Устройство проснулось (экран был выключен ${screenOffDurationMs / 1000} с); потоки проверяют себя сами."
            )
            delay(25_000)
            if (!deviceWasInteractive || !TunnelManager.running.value || isTunnelPaused || !hasValidatedUnderlyingNetwork()) return@launch
            if (TunnelManager.hasRecentTransportActivity(45_000L)) {
                TunnelManager.addNetworkLog("[СОН] Туннель работает после пробуждения.")
                return@launch
            }
            val now = System.currentTimeMillis()
            if (now - lastNetworkRecoveryAttemptMs < 120_000L) return@launch
            val generation = TunnelManager.connectedGeneration() ?: return@launch
            lastNetworkRecoveryAttemptMs = now
            TunnelManager.addNetworkLog("[СОН] Туннель не ожил после пробуждения. Перезапускаем транспорт.")
            TunnelManager.restartTransportLimited("пробуждение после сна") {
                deviceWasInteractive && !isTunnelPaused && TunnelManager.connectedGeneration() == generation &&
                    !TunnelManager.hasRecentTransportActivity(45_000L)
            }
        }
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "wdtt:tunnel_cpu"
        ).apply { 
            setReferenceCounted(false)
            acquire() 
        }
    }

    @Suppress("DEPRECATION")
    private fun acquireWifiLock() {
        if (wifiLock?.isHeld == true) return
        val wm = applicationContext.getSystemService(WIFI_SERVICE) as WifiManager
        
        // Используем WIFI_MODE_FULL_LOW_LATENCY для Android 10+, 
        // это предотвращает отключение радиомодуля при выключенном экране
        val mode = if (Build.VERSION.SDK_INT >= 29) {
            WifiManager.WIFI_MODE_FULL_LOW_LATENCY
        } else {
            WifiManager.WIFI_MODE_FULL_HIGH_PERF
        }
        
        wifiLock = wm.createWifiLock(mode, "wdtt:wifi_perf").apply { 
            setReferenceCounted(false)
            acquire() 
        }
    }

    private fun releaseWakeLock() {
        if (wakeLock?.isHeld == true) {
            wakeLock?.release()
        }
        wakeLock = null
    }

    private fun releaseWifiLock() {
        if (wifiLock?.isHeld == true) {
            wifiLock?.release()
        }
        wifiLock = null
    }

    private fun watchPhoneCalls() {
        val app = applicationContext
        val precise = com.wdtt.client.lite.LiteSettings(app).preciseCallDetection
        callRecoveryJob = TunnelManager.scope.launch(Dispatchers.Main.immediate) {
            kotlinx.coroutines.flow.combine(
                TunnelManager.running, TunnelManager.mobile, TunnelManager.connectedSinceMs, TunnelManager.trustedPause,
            ) { running, mobile, since, pause ->
                running && mobile && since > 0L && pause == null
            }.distinctUntilChanged().collectLatest { watch ->
                if (!watch) return@collectLatest
                recoverAfterCalls(
                    states = callStates(app, precise),
                    session = TunnelManager::connectedMobileGeneration,
                    networkReady = ::mobileDataReady,
                    checkTunnel = { generation ->
                        kotlinx.coroutines.withContext(Dispatchers.IO) {
                            TunnelManager.checkMobileTunnel(generation, ::mobileDataReady)
                        }
                    },
                )
            }
        }
    }

    private fun mobileDataReady(): Boolean {
        if (isTunnelPaused || recoveringFromNetworkLoss || defaultSwitchJob?.isActive == true ||
            networkRecoveryJob?.isActive == true) return false
        val caps = nonVpnCaps(mobileUnderlyingNetwork) ?: return false
        return isCellular(caps) && dataAvailable(caps)
    }

    private fun startStatsUpdater() {
        updateJob?.cancel()
        updateJob = TunnelManager.scope.launch(Dispatchers.Main) {
            val state = listOf(
                TunnelManager.running, TunnelManager.isConnecting, TunnelManager.isReconnecting,
                TunnelManager.connectionPipeline, TunnelManager.trafficDownMb, TunnelManager.pingMs,
            )
            kotlinx.coroutines.flow.combine(state) { }.collect { showState() }
        }
    }

    /** The notification follows the state of the connection; a connection that is over ends the service. */
    private fun showState() {
        // The service says itself what it waits for.
        if (isTunnelPaused || recoveringFromNetworkLoss) return
        when {
            TunnelManager.isConnecting.value -> {
                val stage = com.wdtt.client.lite.ConnectionStages.view(TunnelManager.connectionPipeline.value)
                updateNotification(NotificationPhase.Connecting(stage?.takeIf { !it.failed }?.title))
            }
            TunnelManager.isReconnecting.value -> updateNotification(NotificationPhase.Restoring)
            TunnelManager.running.value -> updateNotification(NotificationPhase.Connected)
            // Do not retry failed starts on every screen or network event. A
            // connection lost while asleep may still be restored on the next wake.
            else -> {
                if (deviceWasInteractive) AutoConnect.forget(this)
                stopTunnel()
            }
        }
    }

    private fun createNotificationChannel() {
        NotificationHelper.ensureTunnelChannel(this)
    }

    /** Whether Android 16 raises the notification to a Live Update: once per process. */
    private fun logPromotion() {
        if (promotionLogged) return
        promotionLogged = true
        val line = when (TunnelNotification.promotionAllowed(this)) {
            true -> "разрешено"
            false -> "выключено в настройках системы"
            null -> "недоступно на этой версии Android"
        }
        com.wdtt.client.lite.RawLog.add("[Уведомление] живое обновление: $line")
    }

    /** The facts the notification shows besides the phase: profile, level, whitelists. */
    private fun followNotificationFacts() {
        val app = applicationContext
        com.wdtt.client.lite.DefaultNetwork.watch(app)
        factsJob?.cancel()
        factsJob = TunnelManager.scope.launch {
            kotlinx.coroutines.flow.combine(
                SettingsStore(app).currentProfileName,
                com.wdtt.client.lite.LiteSettings(app).powerLevel,
                com.wdtt.client.lite.Whitelists.foundOn,
                com.wdtt.client.lite.DefaultNetwork.info,
            ) { name, lvl, _, _ -> name to lvl }.collect { (name, lvl) ->
                launch(Dispatchers.Main) {
                    profileName = name
                    level = lvl
                    if (postedShown != null) render(force = true)
                }
            }
        }
    }

    private fun facts() = NotificationFacts(
        phase = phase,
        profile = profileName,
        level = level,
        // Only the finding for the network the device is on now: after a change of network
        // it waits for the next check (the app on the screen), not shown from the old one.
        whitelists = com.wdtt.client.lite.Whitelists.shownFor(com.wdtt.client.lite.DefaultNetwork.info.value.network),
        sinceMs = TunnelManager.connectedSinceMs.value,
        downMb = TunnelManager.trafficDownMb.value,
        upMb = TunnelManager.trafficUpMb.value,
        pingMs = TunnelManager.pingMs.value,
    )

    /**
     * Posts the notification for the current phase and facts. The same face is not posted
     * again; a change of only the figures waits [NotificationFaces.STATS_MIN_GAP_MS].
     */
    private fun render(force: Boolean = false) {
        val face = NotificationFaces.of(facts())
        val shown = notificationShown
        val prev = postedFace
        if (!force && face == prev && shown == postedShown) return
        val now = android.os.SystemClock.elapsedRealtime()
        if (!force && shown == postedShown && NotificationFaces.onlyFiguresChanged(prev, face) &&
            now - postedAt < NotificationFaces.STATS_MIN_GAP_MS
        ) return
        if (face == prev && shown == postedShown) return
        // The silent entry has no text: it is not posted again for a new one.
        val hiddenAgain = !shown && postedShown == false
        postedFace = face
        if (hiddenAgain) return
        postedAt = now
        startPersistentForeground(TunnelNotification.build(this, face, shown))
        postedShown = shown
        if (prev?.title != face.title) {
            TunnelWidgetProvider.updateWidgetState(applicationContext, TunnelManager.running.value, face.title)
            QuickToggleTileService.requestTileUpdate(applicationContext)
        }
    }

    /**
     * The setting is read before the first notification, so a hidden one never flashes up
     * shown; a change while connected replaces the notification at once.
     */
    private fun followNotificationSetting() {
        val lite = com.wdtt.client.lite.LiteSettings(applicationContext)
        notificationShown = runCatching {
            kotlinx.coroutines.runBlocking { kotlinx.coroutines.withTimeoutOrNull(500) { lite.tunnelNotification.first() } }
        }.getOrNull() ?: true
        notificationSettingJob?.cancel()
        notificationSettingJob = TunnelManager.scope.launch {
            lite.tunnelNotification.distinctUntilChanged().collect { shown ->
                if (shown == notificationShown) return@collect
                notificationShown = shown
                launch(Dispatchers.Main) {
                    // Only while the service is in the foreground (connecting, connected, paused).
                    if (postedShown != null) render(force = true)
                }
            }
        }
    }

    private fun startPersistentForeground(notification: Notification) {
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(TUNNEL_NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(TUNNEL_NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(next: NotificationPhase) {
        val changed = next != phase
        phase = next
        render(force = changed)
    }

    override fun onDestroy() {
        super.onDestroy()
        notificationSettingJob?.cancel()
        callRecoveryJob?.cancel()
        handoverJob?.cancel()
        factsJob?.cancel()
        com.wdtt.client.lite.UptimeLog.release(this, TunnelManager.scope)
        com.wdtt.client.lite.DefaultNetwork.unwatch(applicationContext)
        unwatchTrustedWifi()
        networkRecoveryJob?.cancel()
        addressJob?.cancel()
        wakeRecoveryJob?.cancel()
        screenStateReceiver?.let { receiver -> runCatching { unregisterReceiver(receiver) } }
        networkCallback?.let { cb -> runCatching { connectivityManager?.unregisterNetworkCallback(cb) } }
        defaultSwitchJob?.cancel()
        defaultCallback?.let { cb -> runCatching { connectivityManager?.unregisterNetworkCallback(cb) } }
        stopTunnel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

}
