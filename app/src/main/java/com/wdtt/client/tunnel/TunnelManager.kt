package com.wdtt.client

import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.util.concurrent.TimeUnit

/**
 * Gate of automatic transport restarts after a network loss: [TunnelManager.pause] sets the
 * wait, and only a confirmed network clears it. While waiting, queued restarts are dropped.
 */
internal class NetworkRestartGate {
    @Volatile var waiting: Boolean = false
        private set

    /** pause(): the network is gone, queued restarts must wait for a new one. */
    fun pause() {
        waiting = true
    }

    /** start(), stop() and a network return clear the wait. */
    fun clear() {
        waiting = false
    }

    /** networkConfirmed(): only a running tunnel clears the wait. */
    fun networkConfirmed(running: Boolean) {
        if (running) waiting = false
    }

    /** Whether a restart may proceed for a tunnel that is [running]. */
    fun mayRestart(running: Boolean): Boolean = running && !waiting
}

/**
 * The connection: runs the engine (go_client, a separate process), reads its output and
 * brings it back when it dies or stops working.
 *
 * A session lasts from the connect button to [stop]. Its states:
 * - [isConnecting] — connecting for the first time; [running] is already true once the
 *   engine is launched, but nothing works until its first stream does ([connectionUp]);
 * - [running] alone — connected;
 * - [running] and [isReconnecting] — the tunnel does not work at the moment and is being
 *   brought back; the VPN, the time and the traffic of the session stay.
 */
object TunnelManager {
    // Patterns for the engine output: compiled once, used on every line.
    private val LOG_TIME_PREFIX = Regex("^\\d{4}/\\d{2}/\\d{2}\\s\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?\\s")
    private val ACTIVE_WORKERS = Regex("Активных:\\s*(\\d+)")
    private val STATS_TRAFFIC = Regex("Трафик:\\s*([\\d.,]+)")
    private val STATS_DOWN = Regex("↓\\s*([\\d.,]+)")
    private val STATS_UP = Regex("↑\\s*([\\d.,]+)")
    private val STATS_PING = Regex("Пинг:\\s*(\\d+)")

    // 100% защита от утечек: единый управляемый глобальный Scope
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile private var process: Process? = null
    private var readerJob: Job? = null
    private var watchdogJob: Job? = null

    private val processGeneration = java.util.concurrent.atomic.AtomicLong(0L)
    private val retiringGenerations = java.util.concurrent.ConcurrentHashMap<Long, Boolean>()
    private data class GenerationDeadline(val generation: Long = 0L, val untilMs: Long = 0L)
    private data class RecoveryDeadline(
        val generation: Long = 0L,
        val untilMs: Long = 0L,
        val state: EngineSignals.RecoveryState? = null,
    )
    @Volatile private var netChangedUntil = GenerationDeadline()
    @Volatile private var recoveringUntil = RecoveryDeadline()

    /** Joins the account's calls; replaced in tests. */
    @Volatile internal var accountSignIn: suspend (Context, List<String>) -> Map<String, VkTurnCreds> =
        { context, calls -> VkAuthWebViewManager.authenticateAll(context, calls) }

    /** VK_TEAMS_UNAVAILABLE already handled for this engine run (see [fallBackToAccount]). */
    @Volatile private var teamsFallbackHandled = false
    @Volatile private var processStartedAtMs = 0L
    @Volatile private var lastStatsReceivedAtMs = 0L
    /** Held by a restart of the engine from its beginning to the moment the tunnel is up. */
    private val reconnectMutex = Mutex()

    private const val STALE_STATS_MS = 90_000L
    private const val HEALTH_CHECK_GRACE_MS = 120_000L
    /** The first connection is over if nothing works for this long (a VK limit not counted). */
    private const val FIRST_CONNECT_MS = 90_000L
    /** Crashes in a row before the first connection that are tried over; the next one ends it. */
    private const val FIRST_START_CRASHES = 2
    private const val CRASH_PAUSE_MAX_MS = 30_000L
    /** A restart lets the next one begin after this long at the latest. */
    private const val RESTART_SETTLE_MS = 20_000L
    private val ERROR_WORDS = listOf("ошибка", "error", "fail", "timeout", "refused")
    private const val NET_CHANGED_NOISE_MS = 3_000L
    private const val RECOVERING_NOISE_MS = 30_000L
    private const val RECOVERED_NOISE_MS = 2_000L

    /** Time for pauses and limits: the clock of the phone may be set back or forth. */
    private fun clock() = android.os.SystemClock.elapsedRealtime()

    @Volatile private var currentParams: TunnelParams? = null
    // Имя unix-сокета (без "@") для передачи TUN fd в go_client в режиме rawtun.
    // Генерируется заново на каждый запуск, читается в startLogReader().
    @Volatile
    private var rawTunSockName: String = ""
    private var lastContext: java.lang.ref.WeakReference<Context>? = null
    /** The update check after connecting runs once per session. */
    private val updateCheckAfterConnect = java.util.concurrent.atomic.AtomicBoolean(false)
    /** Engine crashes in a row without a live stream in between. */
    @Volatile private var crashes = 0
    /** TURN credentials of VK Teams between engine runs (go_client/creds_store.go). */
    private const val VK_TURN_CACHE_FILE = "vk_turn_cache.json"

    /**
     * Key of the network the transport goes out through: the handle of the app's default
     * network (the app is excluded from its own VPN, so it is the real one). A new
     * connection to the same Wi‑Fi gets a new handle as well — credentials of the previous
     * run are then not reused, which is the safe side. Empty — unknown.
     */
    private fun currentNetworkKey(context: Context): String = runCatching {
        val cm = context.getSystemService(android.net.ConnectivityManager::class.java)
        cm?.activeNetwork?.networkHandle?.toString().orEmpty()
    }.getOrDefault("")

    /** Counters of the current session for the connection log (see SessionMetrics). */
    private val metrics = SessionMetrics()
    private var lastSummaryAtMs = 0L

    /** Engine restarts in a row for running with no live streams (see EngineSignals). */
    private var zombieRestarts = 0
    /** Failed automatic recoveries in a row (ReconnectPolicy); not changed by network restarts. */
    private val recoveryCounter = ReconnectPolicy.Counter()
    private val restartGate = NetworkRestartGate()
    /** The network is gone and the engine is stopped until it returns (pause() .. next start). */
    private val waitingNetwork: Boolean get() = restartGate.waiting

    /**
     * Connection session: [stop] starts a new one. A restart or a start queued in an
     * older session must not bring the engine back or mark the connection running.
     * Changed and compared under [processLock] together with [process].
     */
    private val sessionGen = java.util.concurrent.atomic.AtomicLong(0L)

    /**
     * Guards [sessionGen], [process] and the state flows together. Not [goStdinLock]: a write
     * to the engine's stdin can block, and stop() on the main thread must never wait for it.
     */
    private val processLock = Any()

    private fun isCurrent(session: Long) = sessionGen.get() == session

    @Volatile private var activeProfileId = ""
    private var lastSavedTrafficMb = 0.0
    private var lastSessionTrafficMb = 0.0
    private var trafficSavedAtMs = 0L

    /** The engine of a session is launched; it may not work yet, see [isConnecting]. */
    val running = MutableStateFlow(false)
    /** From the tap on «Подключиться» until the tunnel works for the first time, or the attempt ends. */
    val isConnecting = MutableStateFlow(false)
    /** The session goes on, but the tunnel does not work and is being brought back. */
    val isReconnecting = MutableStateFlow(false)
    /** Epoch ms when the tunnel of this session came up for the first time; 0 — not yet. */
    val connectedSinceMs = MutableStateFlow(0L)
    /** Why the last attempt ended, for the user; stays until the next one. */
    val lastFatalError = MutableStateFlow<String?>(null)
    val activeWorkers = MutableStateFlow(0)
    /** Server round trip from tunnel keepalives, ms; 0 — no data yet. */
    val pingMs = MutableStateFlow(0L)
    /** Session traffic in MB, down and up; null — no stats yet. */
    val trafficDownMb = MutableStateFlow<Double?>(null)
    val trafficUpMb = MutableStateFlow<Double?>(null)
    /** Data moved in that direction during the last stats window (beyond keepalives). */
    val downActive = MutableStateFlow(false)
    val upActive = MutableStateFlow(false)

    private val history = SessionStats()
    // Session traffic: the engine's counters start over when its process restarts.
    private val downCounter = SessionCounter()
    private val upCounter = SessionCounter()
    private val totalCounter = SessionCounter()
    private fun resetCounters() { downCounter.reset(); upCounter.reset(); totalCounter.reset() }
    internal val sessionStats = history.snapshot
    private val mobileNetwork = MutableStateFlow(false)
    internal val mobile: kotlinx.coroutines.flow.StateFlow<Boolean> = mobileNetwork

    /** Breaks of the session for its history: only after the tunnel has come up once. */
    private fun trackConnection() {
        if (running.value && connectedSinceMs.value > 0L) {
            history.connected(!isReconnecting.value && trustedPause.value == null, clock())
        }
    }

    fun resetLiveStats() {
        history.reset()
        resetCounters()
        pingMs.value = 0L
        trafficDownMb.value = null
        trafficUpMb.value = null
        downActive.value = false
        upActive.value = false
    }
    /** Traffic per stats window (3 s) that counts as activity: more than keepalives make. */
    private const val ACTIVITY_MB = 0.01
    val connectionPipeline = MutableStateFlow(ConnectionPipelineState())
    /** Экран включён — Go реже шлёт keepalive, пока он выключен (go_client/liveness.go). */
    @Volatile private var screenOn = true
    /** Строки в stdin Go-процесса пишутся из разных потоков — не даём им перемешаться. */
    private val goStdinLock = Any()

    /** The engine is gone: its local entrances into the tunnel went with it. */
    private fun entrancesClosed() {
        com.wdtt.client.lite.ProfileStatusClient.tunnelReady = false
        com.wdtt.client.lite.AppUpdate.tunnelReady = false
    }

    /**
     * The tunnel works. The first time in a session it starts the session's clock; later it
     * ends a restart, the time and the history go on. [engine] — the one that reported it.
     */
    private fun connectionUp(engine: Process) {
        synchronized(processLock) {
            if (process !== engine || !running.value) return
            if (connectedSinceMs.value == 0L) connectedSinceMs.value = System.currentTimeMillis()
            isConnecting.value = false
            isReconnecting.value = false
            trackConnection()
        }
        finishConnectionPipeline()
    }

    /** The tunnel does not work until [connectionUp]; the session goes on. False — it is over. */
    private fun tunnelDown(session: Long): Boolean = synchronized(processLock) {
        if (!isCurrent(session) || !running.value) return false
        // Before the first connection the state stays «Подключение».
        if (connectedSinceMs.value > 0L) isReconnecting.value = true
        activeWorkers.value = 0
        pingMs.value = 0L
        downActive.value = false
        upActive.value = false
        trackConnection()
        true
    }

    private var startJob: Job? = null
    private var stopJob: Job? = null
    private var pipelineHideJob: Job? = null
    private var pipelineStepTimeoutJob: Job? = null
    @Volatile
    private var connectingStartedAtMs = 0L
    private val startGate = Any()
    private const val CONNECT_STOP_GRACE_MS = 2_500L
    private const val TRAFFIC_SAVE_MS = 5_000L
    /** After a successful connection the stages are shown this long. */
    private const val PIPELINE_HIDE_AFTER_SUCCESS_MS = 4_000L
    /** The longest a stage may take (the streams and the sign-in to VK have no limit). */
    private const val PIPELINE_STEP_TIMEOUT_MS = 10_000L
    private const val PIPELINE_RAW_STEP_TIMEOUT_MS = 25_000L
    /** Two attempts of VK Teams, 20 s each at most (go_client/creds_teams.go). */
    private const val PIPELINE_VK_STEP_TIMEOUT_MS = 45_000L

    /** «Подключение» at once, before the preparation and the start of the service. */
    fun beginConnecting() {
        if (running.value) return
        connectingStartedAtMs = clock()
        isConnecting.value = true
        resetConnectionPipeline()
    }

    fun cancelConnectingIfNeeded() {
        if (!isConnecting.value || running.value) return
        stop(force = true)
    }

    fun addNetworkLog(message: String) {
        runCatching { com.wdtt.client.lite.RawLog.add(message) }
    }

    private const val NOTE_GAP_MS = 60_000L
    private val notes = java.util.concurrent.ConcurrentHashMap<String, Long>()

    /** The hint for an error of the engine, in words for the user; the same one once a minute. */
    private fun hint(text: String) {
        val now = clock()
        val last = notes[text]
        if (last != null && now - last < NOTE_GAP_MS) return
        notes[text] = now
        text.lines().forEach { addNetworkLog(com.wdtt.client.lite.LogErrors.HINT_PREFIX + it) }
    }

    /** A new connection. A second start while one goes on (the service, the interface) is ignored. */
    fun start(context: Context, params: TunnelParams) {
        val appContext = context.applicationContext
        val session = sessionGen.get()
        synchronized(startGate) {
            if (running.value || startJob?.isActive == true) return
            lastFatalError.value = null
            stopNotice.value = null
            resetVkWait()
            restartGate.clear()
            zombieRestarts = 0
            crashes = 0
            softRetryStep = 0
            resetEngineRecovery()
            recoveryCounter.reset()
            notes.clear()
            metrics.start()
            lastSummaryAtMs = clock()
            currentParams = params
            lastContext = java.lang.ref.WeakReference(appContext)
            activeProfileId = ""
            lastSavedTrafficMb = 0.0
            lastSessionTrafficMb = 0.0
            activeWorkers.value = 0
            connectingStartedAtMs = clock()
            isConnecting.value = true
            resetConnectionPipeline()
            startJob = scope.launch { launchEngine(appContext, params, session, restart = false) }
        }
    }

    /** The engine of the running [session] is replaced by a new one. */
    private suspend fun startAgain(context: Context, params: TunnelParams, session: Long) {
        val job = synchronized(startGate) {
            scope.launch { launchEngine(context, params, session, restart = true) }.also { startJob = it }
        }
        job.join()
    }

    private suspend fun launchEngine(context: Context, params: TunnelParams, session: Long, restart: Boolean) {
        try {
            // The teardown of an earlier stop() goes on aside (stopJob): a new VPN must not
            // come up over the one still being closed.
            stopJob?.join()
            if (restart) {
                if (connectedSinceMs.value == 0L) resetConnectionPipeline() else hideConnectionPipeline()
            } else {
                activeProfileId = runCatching { SettingsStore(context).currentProfileId.first() }.getOrDefault("")
            }
            val authMode = SettingsStore.normalizeVkAuthMode(params.vkAuthMode)
            val teamsMode = authMode == SettingsStore.VK_AUTH_TEAMS
            // VK Teams: the engine creates its calls itself; the account's calls are made
            // and stored by the app (AccountCalls).
            val calls = if (teamsMode) listOf(SettingsStore.VK_TEAMS_PLACEHOLDER) else params.vkHashes
                .split(',', ' ', '\n', '\t', '\r')
                .filter { it.isNotEmpty() }
                .take(SettingsStore.MAX_VK_HASHES)
            val libs = context.applicationInfo.nativeLibraryDir
            val binary = File(libs, "libclient.so")
            val problem = when {
                calls.isEmpty() -> "Звонки аккаунта VK не найдены."
                params.connectionPassword.isBlank() -> "Пароль подключения не указан."
                params.isSocksMode && !params.socksAuthValid -> "Данные авторизации SOCKS5 не указаны."
                !binary.exists() -> "Компонент подключения не найден."
                else -> null
            }
            if (problem != null) {
                giveUp(problem, session)
                return
            }
            ensureTransportStopped(params.port)

            // DNS текущей сети (оператор или роутер Wi-Fi): запасной, если
            // выбранный DNS не отвечает, и основной для «Операторского».
            val networkDns = NetworkDns.current(context)
            val cmd = engineCommand(context, binary, params, authMode, calls, networkDns)

            if (!checkDns(params.goDnsArg, networkDns, attempts = if (restart) 4 else 1)) {
                failConnectionPipeline(ConnectionStep.DNS)
                if (restart) restartFailed("DNS недоступен", session) else stopSession(session)
                return
            }
            reachStage(ConnectionStep.VK)

            if (!teamsMode) {
                try {
                    val creds = accountSignIn(context, calls)
                    cmd += listOf("-vk-creds-file", VkAuthWebViewManager.writeCredsFile(context, creds).absolutePath)
                    repeat(creds.size) { metrics.join() }
                    reachStage(ConnectionStep.WRAP)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val reason = e.message?.take(120) ?: e::class.java.simpleName
                    addNetworkLog("[VK] Ошибка входа в звонок через аккаунт: $reason")
                    failConnectionPipeline(ConnectionStep.VK)
                    // A session that has worked waits for VK; a first connection is over.
                    if (connectedSinceMs.value > 0L) restartFailed(reason, session) else stopSession(session)
                    return
                }
            }

            val builder = ProcessBuilder(cmd).directory(context.filesDir).redirectErrorStream(true)
            builder.environment()["LD_LIBRARY_PATH"] = libs
            com.wdtt.client.lite.RawLog.marker("запуск клиента: режим ${params.connectionMode}, потоков ${params.workersPerHash}")
            val engine = builder.start()
            val generation = synchronized(processLock) {
                // Disconnected, or the network has gone again, while this was being prepared.
                if (!isCurrent(session) || waitingNetwork) return@synchronized 0L
                process = engine
                processStartedAtMs = clock()
                downCounter.engineRestarted(); upCounter.engineRestarted(); totalCounter.engineRestarted()
                resetEngineRecovery()
                resetVkWait()
                teamsFallbackHandled = false
                lastStatsReceivedAtMs = clock()
                softRetryStep = 0
                // Under the same lock as stop(): a stop between the check and this line
                // cannot be followed by running = true.
                if (!running.value) { history.reset(); resetCounters() }
                running.value = true
                processGeneration.incrementAndGet()
            }
            if (generation == 0L) {
                stopGoProcess(engine)
                return
            }
            // Outside processLock: a write may block, stop() must not wait for it. The
            // process is already published, so a setNetMobile() after this reaches it too.
            synchronized(goStdinLock) {
                if (process === engine) {
                    if (!screenOn) writeGoCommand("SCREEN_OFF")
                    sendNetMobile()
                }
            }
            startLogReader(engine, generation, session)
            startWatchdog(context, engine, session)
        } catch (e: CancellationException) {
            // stop() has already put everything back.
            throw e
        } catch (e: Exception) {
            addNetworkLog("[КЛИЕНТ] Ошибка запуска: ${e.readableMessage()}")
            if (restart && connectedSinceMs.value > 0L) restartFailed(e.readableMessage(), session)
            else giveUp("Не удалось начать подключение.", session)
        }
    }

    /** The command line of the engine, all but the credentials of the account's calls. */
    private fun engineCommand(
        context: Context, binary: File, params: TunnelParams, authMode: String, calls: List<String>, networkDns: List<String>,
    ): MutableList<String> {
        val teamsMode = authMode == SettingsStore.VK_AUTH_TEAMS
        val maxCalls = if (teamsMode) SettingsStore.VK_TEAMS_MAX_CALLS else calls.size
        val workers = params.workersPerHash.coerceIn(1, maxCalls * SettingsStore.VK_ACCOUNT_WORKERS_PER_CALL)
        val cmd = mutableListOf(
            binary.path,
            "-peer", params.peer,
            "-vk", calls.joinToString(","),
            "-n", workers.toString(),
            "-listen", "127.0.0.1:${params.port}",
            // One group of streams per call, 8 each (see SettingsStore).
            "-account-per-hash", SettingsStore.VK_ACCOUNT_WORKERS_PER_CALL.toString(),
            "-device-id",
            android.provider.Settings.Secure.getString(context.contentResolver, android.provider.Settings.Secure.ANDROID_ID) ?: "unknown",
            "-password", params.connectionPassword,
            "-vk-auth", authMode,
        )
        if (teamsMode) {
            // TURN-креды между запусками — только для той же сети (go_client/creds_store.go).
            cmd += listOf("-creds-cache", File(context.filesDir, VK_TURN_CACHE_FILE).absolutePath, "-net-key", currentNetworkKey(context))
        }
        cmd += listOf("-go-dns", params.goDnsArg)
        if (networkDns.isNotEmpty()) cmd += listOf("-dns-fallback", networkDns.joinToString(","))
        cmd += listOf("-obfs", SettingsStore.normalizeObfsMode(params.obfsMode))
        cmd += listOf("-turn-transport", SettingsStore.normalizeTurnTransport(params.turnTransport))
        params.turnHosts.trim().takeIf { it.isNotEmpty() }?.let { cmd += listOf("-turn", it) }
        // The check of the connection through VK, made by the engine when nothing comes up.
        if (params.diagPorts.isNotBlank()) cmd += listOf("-diag-ports", params.diagPorts)
        if (params.diagKey.isNotBlank()) cmd += listOf("-diag-key", params.diagKey)
        if (params.isRawTunMode) {
            // The TUN descriptor comes later over a unix socket (TunFdBridge).
            rawTunSockName = TunFdBridge.newSocketName()
            cmd += listOf("-mode", "rawtun", "-tun-fd-sock", TunFdBridge.goSockPath(rawTunSockName))
            // Requests to the server API go through the tunnel (see go_client/api_tunnel.go).
            val host = PeerAddress.host(params.peer)
            cmd += listOf(
                "-api-proxy", com.wdtt.client.lite.ProfileStatusClient.TUNNEL_PROXY,
                "-api-target", host + ":" + com.wdtt.client.lite.ProfileStatusClient.API_PORT,
            )
            com.wdtt.client.lite.ProfileStatusClient.tunnelHost = host
            // Update checks and downloads go through the tunnel too (go_client/release_proxy.go).
            cmd += listOf("-release-proxy", com.wdtt.client.lite.AppUpdate.TUNNEL_PROXY)
        } else {
            cmd += listOf("-mode", "socks", "-socks", params.socksListenAddress)
            if (params.socksAuthEnabled) {
                cmd += listOf("-socks-auth", "-socks-user", params.socksUsername, "-socks-pass", params.socksPassword)
            }
        }
        return cmd
    }

    /**
     * Whether names can be resolved at all, before the engine is launched: with the chosen DNS
     * or with the spare one (the network's own, for «Операторский» — Yandex); the engine
     * switches over in the same way. After a change of network DNS may need a few seconds.
     */
    private suspend fun checkDns(goDnsArg: String, networkDns: List<String>, attempts: Int): Boolean {
        var probe = GoDnsProbe.check(goDnsArg, networkDns = networkDns)
        for (attempt in 2..attempts) {
            if (probe.reachable) break
            delay(2_000)
            probe = GoDnsProbe.check(goDnsArg, networkDns = networkDns)
        }
        if (probe.reachable) return true
        val spare = when {
            goDnsArg.trim().equals("operator", ignoreCase = true) -> GoDnsProbe.check("yandex")
            networkDns.isNotEmpty() -> GoDnsProbe.checkServers("DNS сети", networkDns)
            else -> null
        }
        if (spare?.reachable == true) {
            addNetworkLog("[СЕТЬ] ${probe.title} не отвечает, используется ${spare.title}")
            return true
        }
        addNetworkLog("[СЕТЬ] DNS недоступен (${probe.title})")
        return false
    }

    /** The attempt is over: nothing more is tried. A failed stage stays shown with its cross. */
    private fun stopSession(session: Long) {
        if (isCurrent(session)) stop(force = true)
    }

    /** Another attempt would end the same way: the connection is over, [shown] says why. */
    private fun giveUp(shown: String, session: Long) {
        if (!isCurrent(session)) return
        addNetworkLog("[КЛИЕНТ] Ошибка, подключение остановлено: $shown")
        lastFatalError.value = shown
        stop(force = true)
    }

    /** Why the last connection ended without the user stopping it; shown under the button until the next attempt. */
    val stopNotice = MutableStateFlow<String?>(null)

    /**
     * The engine waits out a VK limit and will retry by itself (VK_WAIT from the engine):
     * the step timeout of the connection scheme is held, and the home screen says so.
     */
    val vkWait = MutableStateFlow(false)
    private var vkWaitJob: Job? = null

    private fun onEngineVkWait(seconds: Int) {
        vkWaitJob?.cancel()
        if (seconds <= 0) {
            resetVkWait()
            armPipelineStepTimeout()
            addNetworkLog("[VK] ограничение запросов снято, подключение продолжается")
            return
        }
        if (!vkWait.value) metrics.vkLimit()
        vkWait.value = true
        // Пока движок выжидает, шаг схемы не считается зависшим; после паузы
        // (с запасом) таймаут шага снова в силе.
        cancelPipelineStepTimeout()
        addNetworkLog("[VK] запросы ограничены, повтор через $seconds с")
        vkWaitJob = scope.launch {
            delay(seconds * 1000L + 15_000L)
            vkWait.value = false
            armPipelineStepTimeout()
        }
    }

    private fun resetVkWait() {
        vkWaitJob?.cancel()
        vkWaitJob = null
        vkWait.value = false
    }

    // Recovery coordinator of the engine (RECOVERY|epoch|state): the last state and since when.
    @Volatile private var engineRecoveryState: EngineSignals.RecoveryState? = null
    @Volatile private var engineRecoverySinceMs = 0L
    private val netEpoch = java.util.concurrent.atomic.AtomicLong(0)
    private val restartLimiter = NetworkRestartLimiter()
    private val restartLimiterLock = Any()
    @Volatile private var recoveryEpoch = 0L
    private var engineRestartJob: Job? = null

    /** Tells the engine the network changed ([kind]: address, caps); returns the new epoch. */
    fun sendNetChanged(kind: String): Long {
        val epoch = netEpoch.incrementAndGet()
        recoveryEpoch = epoch
        engineRestartJob?.cancel()
        engineRestartJob = null
        netChangedUntil = GenerationDeadline(processGeneration.get(), clock() + NET_CHANGED_NOISE_MS)
        writeGoCommand(EngineSignals.netChangedCommand(epoch, kind))
        return epoch
    }

    private fun resetEngineRecovery() {
        recoveryEpoch = 0L
        engineRecoveryState = null
        engineRecoverySinceMs = 0L
        recoveringUntil = RecoveryDeadline()
        engineRestartJob?.cancel()
        engineRestartJob = null
    }

    private fun retireCurrentGeneration() {
        val generation = processGeneration.get()
        if (process != null) retiringGenerations[generation] = true
    }

    private fun isRetiring(generation: Long): Boolean =
        generation > 0L && retiringGenerations.containsKey(generation)

    private fun transitionSnapshot(generation: Long): TransitionSnapshot {
        val net = netChangedUntil
        val recovering = recoveringUntil
        return TransitionSnapshot(
            retiring = isRetiring(generation),
            netChangedUntilMs = if (net.generation == generation) net.untilMs else 0L,
            recoveringUntilMs = if (recovering.generation == generation) recovering.untilMs else 0L,
        )
    }

    private fun updateRecoveryWindow(state: EngineSignals.RecoveryState, generation: Long) {
        val current = recoveringUntil
        if (current.generation > generation) return
        val now = clock()
        if (state == EngineSignals.RecoveryState.Recovering) {
            if (current.generation != generation ||
                current.untilMs <= 0L ||
                current.state != EngineSignals.RecoveryState.Recovering
            ) {
                recoveringUntil = RecoveryDeadline(generation, now + RECOVERING_NOISE_MS, state)
            }
        } else {
            recoveringUntil = RecoveryDeadline(generation, now + RECOVERED_NOISE_MS, state)
        }
    }

    private fun onEngineRecovery(signal: EngineSignals.RecoverySignal, generation: Long) {
        val state = signal.state
        if (signal.epoch < recoveryEpoch) return
        if (signal.epoch != recoveryEpoch || state != EngineSignals.RecoveryState.Restart) {
            engineRestartJob?.cancel()
            engineRestartJob = null
            recoveryEpoch = signal.epoch
        }
        updateRecoveryWindow(state, generation)
        if (state != engineRecoveryState) {
            addNetworkLog("[Восстановление] движок: состояние ${state.wire} (epoch ${signal.epoch})")
        }
        if (state == EngineSignals.RecoveryState.Restart) {
            if (!running.value || isReconnecting.value || trustedPause.value != null || waitingNetwork) return
            // Not a recovery attempt (takeRecoveryAttempt is not called); the network limiter is shared.
            if (engineRestartJob?.isActive == true) return
            engineRestartJob = scope.launch {
                restartTransportLimited("восстановление: нет рабочих потоков") {
                    EngineSignals.restartCurrent(signal.epoch, recoveryEpoch, engineRecoveryState) &&
                        !isReconnecting.value && trustedPause.value == null && !waitingNetwork
                }
            }
            return
        }
        if (state != engineRecoveryState) engineRecoverySinceMs = clock()
        engineRecoveryState = state
    }

    /**
     * A transport restart caused by the network: at most once in 20 s and 5 in 5 min,
     * shared by every such restart; over the limit it is journaled and waits.
     */
    suspend fun restartTransportLimited(reason: String, valid: () -> Boolean = { true }) {
        var logged = false
        while (true) {
            if (!running.value || !valid()) return
            val wait = synchronized(restartLimiterLock) { restartLimiter.tryAcquire() }
            if (wait <= 0L) break
            if (!logged) {
                logged = true
                addNetworkLog("[Восстановление] перезапуск ($reason) ограничен по частоте, ожидание ${(wait + 999) / 1000} с")
            }
            delay(wait)
        }
        if (running.value && valid()) restartTransport(reason)
    }

    /**
     * Name of the trusted Wi‑Fi network the connection is paused on (tunnel and VPN down,
     * the service waits for the device to leave it); null — not paused.
     */
    val trustedPause = MutableStateFlow<String?>(null)

    /** Connected, connecting or paused on a trusted network: a tap on a toggle stops it. */
    fun sessionActive(): Boolean = running.value || isConnecting.value || trustedPause.value != null
    // The same revoke comes when the user turns the VPN off in system settings.
    const val NOTICE_VPN_TAKEN = "Подключение прервано: VPN отключён в системе или используется другим приложением."

    /**
     * Called from RawTunVpnService.onRevoke(): Android gave the VPN to another app.
     * Only one VPN can be active, so the connection is stopped completely (client,
     * service, notification, widget, tile) instead of looking connected.
     */
    fun onRawTunRevoked() {
        RawTunEngine.onVpnRevoked()
        if (!running.value && !isConnecting.value) return
        stopNotice.value = NOTICE_VPN_TAKEN
        addNetworkLog("[RAW] VPN передан другому приложению — подключение остановлено")
        stopLikeUser(lastContext?.get())
    }

    /** The network changed: the count of failed recoveries starts over. */
    fun noteNetworkChanged() {
        recoveryCounter.reset()
    }

    /**
     * An automatic recovery is needed ([reason]). True — it is made (counted and logged);
     * false — the limit is reached and the connection has been stopped.
     */
    internal fun takeRecoveryAttempt(context: Context, reason: String): Boolean {
        val counts = ReconnectPolicy.counts(waitingNetwork, trustedPause.value != null, vkWait.value)
        val step = recoveryCounter.attempt(counts)
        if (step.stop) {
            stopNotice.value = ReconnectPolicy.STOP_NOTICE
            runCatching { com.wdtt.client.lite.RecoveryNotice.show(context) }
            addNetworkLog(ReconnectPolicy.LIMIT_LINE)
            stopLikeUser(context)
            return false
        }
        if (counts) addNetworkLog(ReconnectPolicy.attemptLine(step.attempt, reason))
        return true
    }

    /** The usual stop, through the service so that the notification goes too. */
    private fun stopLikeUser(context: Context?) {
        if (context == null) {
            stop(force = true)
            return
        }
        runCatching {
            context.startService(Intent(context, TunnelService::class.java).apply { action = TunnelService.ACTION_STOP_REVOKED })
        }.onFailure { stop(force = true) }
    }

    // ==================== RESTARTS WITHIN A SESSION ====================

    /** The next start of the engine after a crash or a failed restart. */
    private var retryJob: Job? = null
    private var softRetryStep = 0

    /**
     * The engine is replaced by a new one, the VPN stays up (no traffic past it meanwhile).
     * One restart at a time; a request made before another restart has launched its engine
     * is already served by that one.
     */
    fun restartTransport(reason: String = "смена сети") {
        val context = lastContext?.get() ?: return
        val session = sessionGen.get()
        val replaced = processGeneration.get()
        scope.launch {
            reconnectMutex.withLock {
                val params = currentParams ?: return@launch
                if (!isCurrent(session) || processGeneration.get() != replaced) return@launch
                if (waitingNetwork) {
                    addNetworkLog("[Восстановление] перезапуск ($reason) пропущен: ожидание сети")
                    return@launch
                }
                metrics.reconnect(reason)
                // The raw journal is what users send: the reason must be in it, otherwise
                // a restart looks like the connection dropped on its own.
                com.wdtt.client.lite.RawLog.marker("приложение перезапускает подключение: $reason")
                replaceEngine(context, params, session)
            }
        }
    }

    /** Under [reconnectMutex]: until the tunnel works again, or it is seen that it does not yet. */
    private suspend fun replaceEngine(context: Context, params: TunnelParams, session: Long) {
        if (!tunnelDown(session)) return
        killProcess()
        if (params.isRawTunMode) RawTunEngine.prepareForTransportRestart()
        startAgain(context, params, session)
        withTimeoutOrNull(RESTART_SETTLE_MS) {
            while (isCurrent(session) && process != null && (isReconnecting.value || isConnecting.value)) delay(100)
        }
    }

    /**
     * The engine could not be started again. A session that has worked tries on (nothing
     * else would bring the engine back); a first connection ends with its failed stage.
     */
    private fun restartFailed(reason: String, session: Long) {
        if (!tunnelDown(session)) return
        if (connectedSinceMs.value == 0L) stopSession(session) else scheduleSoftRestartRetry(reason, session)
    }

    /** Again with a growing pause, after the end of a phone call if one goes on. */
    private fun scheduleSoftRestartRetry(reason: String, session: Long) {
        val pause = SoftRestartRetry.delayMs(softRetryStep++)
        addNetworkLog(SoftRestartRetry.failLine(reason, pause))
        startLater(session, pause, SoftRestartRetry.REASON) { context ->
            var callNoted = false
            while (isCurrent(session) && process == null && com.wdtt.client.lite.Whitelists.inCall(context)) {
                if (!callNoted) {
                    callNoted = true
                    addNetworkLog(SoftRestartRetry.CALL_LINE)
                }
                delay(SoftRestartRetry.CALL_POLL_MS)
            }
            true
        }
    }

    /** Starts the engine of [session] after a [pause] if nothing else has done it and [ready] says so. */
    private fun startLater(session: Long, pause: Long, reason: String, ready: suspend (Context) -> Boolean) {
        retryJob?.cancel()
        retryJob = scope.launch {
            delay(pause)
            val context = lastContext?.get() ?: return@launch
            // With the network gone its return starts the engine (resumeAfterNetworkReturn).
            if (!isCurrent(session) || process != null || waitingNetwork || trustedPause.value != null) return@launch
            if (ready(context) && isCurrent(session) && process == null) restartTransport(reason)
        }
    }

    /** The engine process ended by itself: a new one, after a pause that grows with crashes in a row. */
    private fun onEngineDied(session: Long) {
        entrancesClosed()
        watchdogJob?.cancel()
        if (!tunnelDown(session)) return
        crashes++
        if (connectedSinceMs.value == 0L && crashes > FIRST_START_CRASHES) {
            giveUp("Не удалось начать подключение.", session)
            return
        }
        val pause = (1_000L shl (crashes - 1).coerceAtMost(5)).coerceAtMost(CRASH_PAUSE_MAX_MS)
        startLater(session, pause, "процесс упал") { context -> takeRecoveryAttempt(context, "процесс упал") }
    }

    // ==================== OUTPUT OF THE ENGINE ====================

    private fun startLogReader(engine: Process, generation: Long, session: Long) {
        val output = EngineOutput(engine, generation, session)
        val job = scope.launch {
            try {
                engine.inputStream.bufferedReader().forEachLine(output::line)
            } catch (e: Exception) {
                val prefix = if (isRetiring(generation)) TRANSITION_PREFIX else ""
                addNetworkLog("$prefix[КЛИЕНТ] Вывод процесса прерван: ${e.message}")
            } finally {
                onEngineEnded(engine, generation, session)
            }
        }
        readerJob = job
        job.invokeOnCompletion { retiringGenerations.remove(generation) }
    }

    /** The output of the process ended: it has exited, by itself or because it was told to. */
    private fun onEngineEnded(engine: Process, generation: Long, session: Long) {
        val code = runCatching { if (engine.waitFor(1, TimeUnit.SECONDS)) engine.exitValue() else null }.getOrNull()
        if (code == null) runCatching { engine.destroyForcibly() }
        com.wdtt.client.lite.RawLog.marker("клиент завершился, код ${code ?: "неизвестен"}")
        val planned = isRetiring(generation)
        if (code != 0) {
            addNetworkLog((if (planned) TRANSITION_PREFIX else "") + "[КЛИЕНТ] Ошибка: процесс завершился с кодом ${code ?: "неизвестен"}")
        }
        val died = synchronized(processLock) {
            // stop() or a restart has taken it already.
            if (process !== engine) false else { process = null; true }
        }
        if (died) onEngineDied(session)
    }

    /** Reads the output of one run of the engine, line by line. */
    private class EngineOutput(private val engine: Process, private val generation: Long, private val session: Long) {
        private val echoes = WorkerEchoes()
        /** Lines of the box with the settings of the VPN; null — not inside it. */
        private var rawConfig: StringBuilder? = null
        /** Inside another box (the SOCKS mode prints a configuration with keys): not journaled. */
        private var hiddenBox = false

        fun line(line: String) {
            if (hiddenBox || (line.contains("╔") && !line.contains("RAW"))) {
                hiddenBox = !line.contains("╚")
                return
            }
            val now = clock()
            val text = line.replace(LOG_TIME_PREFIX, "").trim()
            // The events of the engine's own check of the connection; its lines for people follow.
            if (text.startsWith(ConnectionDiagnostics.LINE_PREFIX)) {
                ConnectionDiagnostics.fatalVerdict(text, hasWorked = connectedSinceMs.value > 0L)?.let { verdict ->
                    // The server itself has said why: streams would try in vain.
                    if (activeWorkers.value <= 0) giveUp(sentence(verdict), session)
                }
                return
            }
            val expected = isExpected(line, transitionSnapshot(generation), now) || echoes.isEcho(line, now)
            echoes.observe(line, expected, now)
            addNetworkLog(if (expected) TRANSITION_PREFIX + line else line)
            // The last lines of a process that has been replaced change nothing.
            if (process !== engine || ErrorHints.isBenignSocksIpv6Noise(text) || text.startsWith("[ДИАГ]")) return
            if (!signal(text, now)) {
                stage(text)
                if (!expected) error(text)
            }
        }

        /** Signals and data of the engine. False — an ordinary line. */
        private fun signal(text: String, now: Long): Boolean {
            when {
                text.contains("[СТАТИСТИКА]") -> stats(text.substringAfter("[СТАТИСТИКА]").trim(), now)
                text.contains("FATAL_AUTH") -> giveUp(
                    when {
                        // The client appends a generic hint to every reason, so the
                        // specific reasons are checked before the generic one.
                        text.contains("другому устройству") -> "Пароль привязан к другому устройству."
                        text.contains("срок действия пароля истёк") -> "Срок действия пароля истёк."
                        text.contains("неверный пароль") -> "Неверный пароль подключения."
                        else -> "Ошибка авторизации."
                    },
                    session,
                )
                text.startsWith("VK_AUTH_REQUIRED|") -> {
                    val call = text.substringAfter('|').trim()
                    if (call.isNotEmpty()) scope.launch { handleVkAuthRequired(call) }
                }
                text.startsWith("VK_TEAMS_UNAVAILABLE") -> fallBackToAccount(engine, session)
                text.contains("[API] Запросы к серверу через туннель") ->
                    com.wdtt.client.lite.ProfileStatusClient.tunnelReady = true
                text.contains("[UPDATE] Проверка обновлений через туннель") -> {
                    com.wdtt.client.lite.AppUpdate.tunnelReady = true
                    checkUpdateOnce()
                }
                else -> {
                    EngineSignals.vkWaitSeconds(text)?.let { onEngineVkWait(it); return true }
                    EngineSignals.recovery(text)?.let { onEngineRecovery(it, generation); return true }
                    return vpnSettings(text)
                }
            }
            return true
        }

        /** The box with the address, DNS and MTU for the VPN. */
        private fun vpnSettings(text: String): Boolean {
            val box = rawConfig
            when {
                box == null && text.contains("╔") -> {
                    rawConfig = StringBuilder()
                    reachStage(ConnectionStep.RAW)
                }
                box == null -> return false
                text.contains("╚") -> {
                    rawConfig = null
                    startVpn(engine, session, box.lines().associate { it.substringBefore('=').trim() to it.substringAfter('=', "").trim() })
                }
                else -> box.appendLine(text.replace("║", ""))
            }
            return true
        }

        private fun stats(text: String, now: Long) {
            lastStatsReceivedAtMs = now
            val active = ACTIVE_WORKERS.find(text)?.groupValues?.get(1)?.toIntOrNull()
            if (active != null) {
                activeWorkers.value = active
                if (active > 0) {
                    crashes = 0
                    if (vpnReady()) connectionUp(engine)
                }
            }
            // Counters of the engine start over with each process, those of the session go on.
            megabytes(STATS_TRAFFIC, text)?.let { countProfileTraffic(totalCounter.add(it)) }
            pingMs.value = STATS_PING.find(text)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
            megabytes(STATS_DOWN, text)?.let { downCounter.add(it) }?.let { mb ->
                downActive.value = trafficDownMb.value.let { it != null && mb - it >= ACTIVITY_MB }
                trafficDownMb.value = mb
            }
            megabytes(STATS_UP, text)?.let { upCounter.add(it) }?.let { mb ->
                upActive.value = trafficUpMb.value.let { it != null && mb - it >= ACTIVITY_MB }
                trafficUpMb.value = mb
            }
            history.record(Sample(
                now, trafficDownMb.value ?: 0.0, trafficUpMb.value ?: 0.0,
                if (activeWorkers.value == 0) 0L else pingMs.value,
            ))
        }

        private fun megabytes(pattern: Regex, text: String): Double? =
            pattern.find(text)?.groupValues?.get(1)?.replace(",", ".")?.toDoubleOrNull()

        /** Stages of the connection the line tells about. */
        private fun stage(text: String) {
            when {
                text.contains("[VK Teams] Креды получены") -> metrics.join()
                // The masking key is ready before the engine asks for access.
                text.contains("Креды OK") -> reachStage(ConnectionStep.TURN)
                text.startsWith("[WRAP]") -> completeStage(ConnectionStep.WRAP)
                text.contains("Relay:") -> reachStage(ConnectionStep.DTLS)
                text.contains("[ПРЯМОЙ]") || text.contains("[DTLS] Соединение установлено") -> reachStage(ConnectionStep.WORKERS)
                text.contains("[READY]") -> reachStage(transportPipelineStep())
                text.contains("[SOCKS] listening") -> connectionUp(engine)
            }
        }

        private fun error(text: String) {
            // [RAW-DIAG]: handing the descriptor over between the processes, not the network.
            if (ERROR_WORDS.none { text.contains(it, ignoreCase = true) } || text.contains("[RAW-DIAG")) return
            // The engine tries again by itself: the stage is not over, its time is not up.
            if ((connectionPipeline.value.current?.order ?: 0) >= ConnectionStep.TURN.order) cancelPipelineStepTimeout()
            val restricted = com.wdtt.client.lite.Whitelists.shownFor(com.wdtt.client.lite.DefaultNetwork.info.value.network)
            ErrorHints.hint(text, restricted)?.let(::hint)
        }
    }

    /** Streams carry traffic only together with the VPN interface, where there is one. */
    private fun vpnReady(): Boolean = currentParams?.isRawTunMode != true || RawTunEngine.running

    /** The server gave the address: the VPN interface is raised (or kept) and handed to the engine. */
    private fun startVpn(engine: Process, session: Long, settings: Map<String, String>) {
        val context = lastContext?.get()
        val ip = settings["IP"].orEmpty()
        if (context == null || ip.isEmpty()) {
            addNetworkLog("[RAW] Ошибка: в ответе сервера нет адреса")
            return
        }
        scope.launch {
            if (process !== engine) return@launch
            try {
                RawTunEngine.start(context, ip, settings["DNS"].orEmpty(), settings["MTU"]?.toIntOrNull() ?: 1280, rawTunSockName)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Stopped, restarted or crashed meanwhile: that has its own way on.
                if (process !== engine || !engine.isAlive) return@launch
                addNetworkLog("[RAW] Ошибка запуска VPN: ${e.readableMessage()}")
                failConnectionPipeline(ConnectionStep.RAW)
                giveUp("Не удалось запустить VPN.", session)
                return@launch
            }
            connectionUp(engine)
        }
    }

    /** Once per session: looks for a new version through the tunnel; tells with a notification only. */
    private fun checkUpdateOnce() {
        if (!updateCheckAfterConnect.compareAndSet(false, true)) return
        val context = lastContext?.get() ?: return
        scope.launch {
            runCatching { com.wdtt.client.lite.UpdateNoticeWorker.checkAndNotify(context, onlyIfDue = true) }
        }
    }

    /** A title as a sentence for the user: capital first letter, a full stop at the end. */
    private fun sentence(text: String): String {
        val cap = text.trim().replaceFirstChar { it.uppercase() }
        return if (cap.isEmpty() || cap.last() in ".!?") cap else "$cap."
    }

    /**
     * VK Teams gave no access and nothing works yet: with the VK account signed in, this
     * connection goes on through the account's calls (the VPN stays up); the next one tries
     * VK Teams again. Without the account, or with streams already up, the engine keeps
     * trying; [timedOut] — it has had its time, so without the account the attempt is over.
     */
    private fun fallBackToAccount(engine: Process, session: Long, timedOut: Boolean = false) {
        synchronized(processLock) {
            if (process !== engine || (teamsFallbackHandled && !timedOut)) return
            teamsFallbackHandled = true
        }
        val context = lastContext?.get() ?: return
        scope.launch {
            reconnectMutex.withLock {
                val params = currentParams ?: return@launch
                if (SettingsStore.normalizeVkAuthMode(params.vkAuthMode) != SettingsStore.VK_AUTH_TEAMS) return@launch
                val signedIn = runCatching {
                    withContext(Dispatchers.Main) { com.wdtt.client.vkauth.VkSession.hasSessionCookie() }
                }.getOrDefault(false)
                if (!isCurrent(session) || process !== engine) return@launch
                if (!signedIn || activeWorkers.value > 0) {
                    if (timedOut && activeWorkers.value <= 0) stageTimedOut(ConnectionStep.VK, session)
                    else addNetworkLog("[VK Teams] доступ не получен, движок повторяет попытки")
                    return@launch
                }
                addNetworkLog("[VK Teams] доступ не получен — подключение через аккаунт VK")
                if (!tunnelDown(session)) return@launch
                killProcess()
                cancelPipelineStepTimeout()
                val problem = try {
                    com.wdtt.client.lite.TunnelActions.prepareAccount(context)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    com.wdtt.client.lite.TunnelActions.Problem.NoAccountCalls
                }
                if (!isCurrent(session)) return@launch
                if (problem != null) {
                    addNetworkLog("[VK] Ошибка: ${com.wdtt.client.lite.TunnelActions.problemText(problem)}")
                    if (connectedSinceMs.value > 0L) restartFailed("нет доступа к звонкам", session)
                    else giveUp("Не удалось подключиться через VK Teams и аккаунт VK.", session)
                    return@launch
                }
                val store = SettingsStore(context)
                val accountParams = params.copy(
                    vkAuthMode = SettingsStore.VK_AUTH_ACCOUNT,
                    vkHashes = store.vkHashes.first(),
                    workersPerHash = store.workersPerHash.first(),
                )
                // Later restarts of this session keep to the account.
                synchronized(processLock) {
                    if (!isCurrent(session)) return@launch
                    currentParams = accountParams
                }
                replaceEngine(context, accountParams, session)
            }
        }
    }

    // ==================== WATCHDOG ====================

    /**
     * Watches a run of the engine that lives but does not work: no live streams (or no VPN
     * for them) for too long, or no statistics. A crash is seen by the reader at once.
     */
    private fun startWatchdog(context: Context, engine: Process, session: Long) {
        watchdogJob?.cancel()
        watchdogJob = scope.launch {
            // Since when the streams are alive without a break (0 — not alive now).
            var aliveSince = 0L
            var idleSince = clock()
            while (isActive && isCurrent(session) && process === engine) {
                delay(5_000)
                val now = clock()
                val streams = activeWorkers.value > 0
                if (streams && vpnReady()) {
                    idleSince = now
                    zombieRestarts = 0
                    // A recovery counts as a success once the streams have lived a minute.
                    aliveSince = ReconnectPolicy.aliveSince(aliveSince, now, lastStatsReceivedAtMs)
                    if (aliveSince > 0L && ReconnectPolicy.recovered(now - aliveSince)) recoveryCounter.reset()
                    if (now - processStartedAtMs > HEALTH_CHECK_GRACE_MS && now - lastStatsReceivedAtMs > STALE_STATS_MS) {
                        if (takeRecoveryAttempt(context, "зависшее соединение")) restartTransport("зависшее соединение")
                        return@launch
                    }
                } else {
                    aliveSince = 0L
                    // While the engine waits out a VK limit it is expected to have no streams.
                    if (vkWait.value) idleSince = now
                    val idle = now - idleSince
                    if (connectedSinceMs.value == 0L) {
                        if (idle > FIRST_CONNECT_MS) {
                            stageTimedOut(connectionPipeline.value.current ?: ConnectionStep.WORKERS, session)
                            return@launch
                        }
                    } else if (
                        idle > EngineSignals.zombieRestartDelayMs(zombieRestarts) &&
                        !EngineSignals.zombieSuppressed(engineRecoveryState, engineRecoverySinceMs, now)
                    ) {
                        zombieRestarts = (zombieRestarts + 1).coerceAtMost(10)
                        val reason = if (streams) "VPN не поднялся" else "зомби-процесс"
                        if (takeRecoveryAttempt(context, reason)) restartTransport(reason)
                        return@launch
                    }
                }
                // Раз в час — итог сессии в журнал: долгую сессию видно и без отключения.
                if (metrics.active && now - lastSummaryAtMs > 3_600_000L) {
                    lastSummaryAtMs = now
                    addNetworkLog(metrics.summary())
                }
            }
        }
    }

    fun hasRecentTransportActivity(maxAgeMs: Long = 25_000L): Boolean =
        running.value && activeWorkers.value > 0 && lastStatsReceivedAtMs > 0L &&
            clock() - lastStatsReceivedAtMs <= maxAgeMs

    /** The network is gone: the engine is stopped, the session and its VPN wait for a new one. */
    fun pause() {
        if (!tunnelDown(sessionGen.get())) return
        restartGate.pause()
        retryJob?.cancel()
        cancelPipelineStepTimeout()
        killProcess()
    }

    /**
     * The network is back: called only after the service has a validated underlying network
     * and is not paused. Clears the wait before the limited transport restart: if that
     * fails (DNS right after a call), the retries must not take it for still waiting.
     */
    suspend fun resumeAfterNetworkReturn(reason: String) {
        restartGate.clear()
        restartTransportLimited(reason)
    }

    /** The service has a validated network while the tunnel is running: allow a restart. */
    fun networkConfirmed() {
        restartGate.networkConfirmed(running.value)
    }

    // Stops the engine, the session goes on.
    private fun killProcess() {
        retireCurrentGeneration()
        watchdogJob?.cancel()
        entrancesClosed()
        stopGoProcess(synchronized(processLock) { process.also { process = null } })
    }

    private fun stopGoProcess(engine: Process?) {
        if (engine == null) return
        runCatching {
            engine.outputStream.write("STOP\n".toByteArray(Charsets.UTF_8))
            engine.outputStream.flush()
        }
        runCatching { engine.waitFor(400, TimeUnit.MILLISECONDS) }
        if (!engine.isAlive) return
        runCatching { engine.destroy() }
        runCatching { engine.waitFor(800, TimeUnit.MILLISECONDS) }
        if (!engine.isAlive) return
        runCatching { engine.destroyForcibly() }
        runCatching { engine.waitFor(1500, TimeUnit.MILLISECONDS) }
    }

    private fun canBindUdpPort(port: Int): Boolean = runCatching {
        DatagramSocket(null).use { socket ->
            socket.reuseAddress = true
            socket.bind(InetSocketAddress("127.0.0.1", port))
        }
    }.isSuccess

    private suspend fun ensureTransportStopped(port: Int) {
        killProcess()
        repeat(60) {
            if (canBindUdpPort(port)) return
            delay(100)
        }
        addNetworkLog("[КЛИЕНТ] Порт $port занят дольше обычного")
    }

    /**
     * Traffic of the session goes to the profile it runs with, in steps of a megabyte and not at
     * every report of the engine: each time the settings file is written anew.
     */
    @Synchronized
    private fun countProfileTraffic(totalMb: Double) {
        lastSessionTrafficMb = totalMb
        val now = clock()
        if (totalMb - lastSavedTrafficMb < 1.0 || now - trafficSavedAtMs in 0 until TRAFFIC_SAVE_MS) return
        trafficSavedAtMs = now
        saveProfileTraffic()
    }

    @Synchronized
    private fun saveProfileTraffic() {
        val id = activeProfileId
        val diff = lastSessionTrafficMb - lastSavedTrafficMb
        val context = lastContext?.get()
        if (id.isEmpty() || diff <= 0.0 || context == null) return
        lastSavedTrafficMb = lastSessionTrafficMb
        scope.launch { runCatching { ProfilesStore(context).incrementProfileTraffic(id, diff) } }
    }

    fun stop(force: Boolean = false) {
        if (!force && isConnecting.value && !running.value) {
            val age = clock() - connectingStartedAtMs
            if (age in 0 until CONNECT_STOP_GRACE_MS) {
                android.util.Log.w("WDTT", "Ignoring STOP during connect grace (${age}ms)")
                return
            }
        }
        // Мгновенно отражаем "выключено" в UI — кнопка не должна казаться зависшей, пока
        // процесс и VPN закрываются (до 2,7 с, если движок не отвечает). Само закрытие идёт
        // в stopJob; следующий start() дожидается именно его, не блокируя главный поток.
        saveProfileTraffic()
        retireCurrentGeneration()
        val params = currentParams
        val engine = synchronized(processLock) {
            sessionGen.incrementAndGet()
            running.value = false
            isConnecting.value = false
            isReconnecting.value = false
            connectedSinceMs.value = 0L
            activeWorkers.value = 0
            currentParams = null
            process.also { process = null }
        }
        activeProfileId = ""
        lastSavedTrafficMb = 0.0
        lastSessionTrafficMb = 0.0
        resetLiveStats()
        entrancesClosed()
        updateCheckAfterConnect.set(false)
        restartGate.clear()
        startJob?.cancel()
        startJob = null
        watchdogJob?.cancel()
        retryJob?.cancel()
        resetEngineRecovery()
        resetVkWait()
        runCatching { VkAuthWebViewManager.notifyCancelled() }
        metrics.stop()?.let(::addNetworkLog)
        // При ошибке шага оставляем схему с крестиком; иначе прячем.
        if (connectionPipeline.value.failed == null) hideConnectionPipeline() else cancelPipelineStepTimeout()
        // One teardown after another: an earlier one finishing late would otherwise
        // stop the VPN of a connection started after the later stop().
        val previousStop = stopJob
        stopJob = scope.launch {
            previousStop?.join()
            runCatching { stopGoProcess(engine) }
            val context = lastContext?.get()
            if (params?.isRawTunMode == true && context != null) runCatching { RawTunEngine.stop(context) }
        }
    }

    // ==================== COMMANDS TO THE ENGINE ====================

    fun setNetMobile(mobile: Boolean) {
        synchronized(goStdinLock) {
            if (mobileNetwork.value == mobile) return
            mobileNetwork.value = mobile
            sendNetMobile()
        }
    }

    private fun sendNetMobile() {
        writeGoCommand(if (mobileNetwork.value) "NET_MOBILE|1" else "NET_MOBILE|0")
    }

    /** Одна строка-команда в stdin Go-процесса. false — процесса нет или запись не удалась. */
    private fun writeGoCommand(command: String): Boolean {
        val engine = process
        if (engine == null || !engine.isAlive) return false
        return synchronized(goStdinLock) {
            runCatching {
                engine.outputStream.write("$command\n".toByteArray(Charsets.UTF_8))
                engine.outputStream.flush()
            }.isSuccess
        }
    }

    /**
     * Экран выключился/включился. При выключенном экране Go шлёт keepalive
     * реже, чтобы радио спало; при включении сразу проверяет все потоки.
     */
    fun setScreenOn(on: Boolean) {
        if (screenOn == on) return
        screenOn = on
        writeGoCommand(if (on) "SCREEN_ON" else "SCREEN_OFF")
    }

    /** The engine asks for new access to a call of the account (the old one has expired). */
    private suspend fun handleVkAuthRequired(call: String) {
        addNetworkLog("[VK] Обновление доступа к звонку ${call.take(8)}…")
        val creds = try {
            lastContext?.get()?.let { accountSignIn(it, listOf(call)).values.firstOrNull() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            addNetworkLog("[VK] Ошибка обновления доступа к звонку: ${e.readableMessage()}")
            null
        }
        if (creds != null) metrics.join()
        writeGoCommand(
            if (creds == null) "TURN_CREDS|error:cancelled"
            else VkAuthWebViewManager.encodeTurnCredsPayload(call, creds).trimEnd('\n')
        )
    }

    private fun Throwable.readableMessage(): String {
        val text = message ?: localizedMessage
        return if (text.isNullOrBlank()) this::class.java.simpleName else "${this::class.java.simpleName}: $text"
    }

    // ==================== STAGES OF THE CONNECTION ====================

    private fun resetConnectionPipeline() {
        pipelineHideJob?.cancel()
        pipelineHideJob = null
        val params = currentParams
        connectionPipeline.value = ConnectionPipelineState(
            current = ConnectionStep.DNS,
            visible = true,
            transportKind = if (params?.isSocksMode == true) ConnectionTransportKind.SOCKS else ConnectionTransportKind.RAW,
            // Raw идёт напрямую RTP-obfs AEAD, без DTLS: такого шага нет.
            dtlsUsed = params != null && !params.isRawTunMode,
        )
        armPipelineStepTimeout()
    }

    private fun transportPipelineStep(): ConnectionStep =
        if (currentParams?.isSocksMode == true) ConnectionStep.SOCKS else ConnectionStep.RAW

    private fun hideConnectionPipeline() {
        pipelineHideJob?.cancel()
        pipelineHideJob = null
        cancelPipelineStepTimeout()
        connectionPipeline.value = ConnectionPipelineState()
    }

    private fun cancelPipelineStepTimeout() {
        pipelineStepTimeoutJob?.cancel()
        pipelineStepTimeoutJob = null
    }

    /** The current stage gets its time anew; the longest it may take without a sign of life. */
    private fun armPipelineStepTimeout() {
        cancelPipelineStepTimeout()
        val state = connectionPipeline.value
        val step = state.current ?: return
        // Движок выжидает ограничение VK и повторит сам (VK_WAIT).
        if (!state.visible || state.failed != null || vkWait.value) return
        val account = SettingsStore.normalizeVkAuthMode(currentParams?.vkAuthMode) == SettingsStore.VK_AUTH_ACCOUNT
        val limit = when (step) {
            // Вход по аккаунту VK может ждать пользователя; потоки поднимаются постепенно.
            ConnectionStep.VK -> if (account) return else PIPELINE_VK_STEP_TIMEOUT_MS
            ConnectionStep.WORKERS, ConnectionStep.DONE -> return
            ConnectionStep.RAW -> PIPELINE_RAW_STEP_TIMEOUT_MS
            else -> PIPELINE_STEP_TIMEOUT_MS
        }
        val session = sessionGen.get()
        pipelineStepTimeoutJob = scope.launch {
            delay(limit)
            if (!isCurrent(session) || connectionPipeline.value.let { it.failed != null || it.current != step }) return@launch
            val engine = process
            // The engine may still be trying VK Teams when its time is up.
            if (step == ConnectionStep.VK && engine != null) fallBackToAccount(engine, session, timedOut = true)
            else stageTimedOut(step, session)
        }
    }

    /** The first connection hangs in [step]: it is over, the failed stage stays shown. */
    private fun stageTimedOut(step: ConnectionStep, session: Long) {
        if (!isCurrent(session)) return
        addNetworkLog("[КЛИЕНТ] Ошибка: этап «${com.wdtt.client.lite.ConnectionStages.title(step)}» не завершился вовремя, подключение остановлено")
        failConnectionPipeline(step)
        stopSession(session)
    }

    /** [step] has begun, everything before it is done. Streams come one by one: never back. */
    private fun reachStage(step: ConnectionStep) {
        connectionPipeline.update { state ->
            if (!state.visible) return
            val target = if (step == ConnectionStep.DTLS && !state.dtlsUsed) ConnectionStep.WORKERS else step
            if ((state.current?.order ?: -1) >= target.order) state
            else state.copy(current = target, completed = state.stepsToShow().filterTo(HashSet()) { it.order < target.order })
        }
        armPipelineStepTimeout()
    }

    private fun completeStage(step: ConnectionStep) {
        if (connectionPipeline.value.current?.order == step.order) {
            reachStage(ConnectionStep.entries.first { it.order > step.order })
        }
    }

    private fun failConnectionPipeline(step: ConnectionStep) {
        pipelineHideJob?.cancel()
        pipelineHideJob = null
        cancelPipelineStepTimeout()
        connectionPipeline.update { state -> if (!state.visible) state else state.copy(failed = step) }
    }

    private fun finishConnectionPipeline() {
        metrics.ready()?.let { ms ->
            addNetworkLog("[МЕТРИКИ] Подключение за ${"%.1f".format(java.util.Locale.ROOT, ms / 1000.0).replace('.', ',')} с")
        }
        cancelPipelineStepTimeout()
        val state = connectionPipeline.value
        if (!state.visible || state.current == ConnectionStep.DONE) return
        connectionPipeline.value = state.copy(
            current = ConnectionStep.DONE, completed = state.stepsToShow().toSet() + ConnectionStep.DONE, failed = null,
        )
        pipelineHideJob = scope.launch {
            delay(PIPELINE_HIDE_AFTER_SUCCESS_MS)
            if (connectionPipeline.value.current == ConnectionStep.DONE) hideConnectionPipeline()
        }
    }
}

data class TunnelParams(
    val peer: String,
    val vkHashes: String,
    val workersPerHash: Int,
    val port: Int,
    val connectionPassword: String = "",
    val vkAuthMode: String = SettingsStore.VK_AUTH_TEAMS, // "teams" или "account"
    val goDnsArg: String = "yandex", // yandex/cloudflare/google, doh-*, custom:IP, doh:URL
    val obfsMode: String = "unified", // "unified", "audio" or "video"
    val connectionMode: String = SettingsStore.CONNECTION_MODE_RAWTUN, // rawtun | socks
    val socksPort: Int = SettingsStore.DEFAULT_SOCKS_PORT,
    val socksAuthEnabled: Boolean = false,
    val socksUsername: String = "",
    val socksPassword: String = "",
    /** Транспорт до TURN-relay VK: udp / tcp (TCP — обход UDP-душения, напр. Ростелеком). */
    val turnTransport: String = SettingsStore.TURN_TRANSPORT_UDP,
    /** Свои TURN-адреса вместо адресов VK (IP или IP:порт через запятую), пусто — адреса VK. */
    val turnHosts: String = "",
    /** Ключ диагностики сервера (dk= из ссылки), пусто — нет. */
    val diagKey: String = "",
    /** Порты сервера для проверки: "dtls=56000,direct=56002,raw=56003". */
    val diagPorts: String = ""
) {
    /** The engine opens a local SOCKS5 proxy, without a VPN. */
    val isSocksMode: Boolean
        get() = SettingsStore.normalizeConnectionMode(connectionMode) == SettingsStore.CONNECTION_MODE_SOCKS

    val socksAuthValid: Boolean
        get() = !socksAuthEnabled || listOf(socksUsername, socksPassword).all { it.isNotBlank() && it.toByteArray().size <= 255 }

    /** rawtun: сырые IP-пакеты напрямую в go_client через TUN-fd. */
    val isRawTunMode: Boolean
        get() = !isSocksMode

    val socksListenAddress: String
        get() = SettingsStore.socksListenAddress(socksPort)
}
