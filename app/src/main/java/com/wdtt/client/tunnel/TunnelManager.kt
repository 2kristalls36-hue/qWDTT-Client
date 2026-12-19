package com.wdtt.client

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.util.concurrent.TimeUnit
import kotlin.math.min
import kotlin.math.pow

import androidx.compose.runtime.Stable

@Stable
data class LogEntry(
    val key: String,
    val message: String,
    val count: Int = 1,
    val priority: Int = 99, // 0 - Creds, 1 - DTLS, 2 - Ready, 3 - Stats, 99 - Errors/Other
    val isError: Boolean = false
)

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

    /** start(), resume(), stop() and a network return clear the wait. */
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

    private var process: Process? = null
    private var readerJob: Job? = null
    private var watchdogJob: Job? = null
    private var detailedLogsJob: Job? = null
    private var wgHelper: WireGuardHelper? = null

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
    
    @Volatile
    private var isDetailedLogsEnabled = false
    @Volatile
    private var isConnectionPipelineEnabled = true

    // Error counters for circuit breaker
    private var currentHashErrorCount = 0
    /** The engine reported the call gone in this run: handled once, not per group. */
    @Volatile private var deadCallHandled = false
    /** VK_TEAMS_UNAVAILABLE already handled in this run (see [fallBackToAccount]). */
    @Volatile private var teamsFallbackHandled = false
    /** When a dead call link was last replaced by a new one: at most once in 10 minutes. */
    @Volatile private var callLinkRecreatedAtMs = 0L
    private var wrapAuthTimeoutCount = 0
    private var processStartedAtMs = 0L
    private var lastActiveAtMs = 0L
    private var lastStatsReceivedAtMs = 0L
    @Volatile private var lastUplinkMb = 0.0
    @Volatile private var lastDownlinkMb = 0.0
    @Volatile private var lastUplinkChangedAtMs = 0L
    @Volatile private var lastDownlinkChangedAtMs = 0L
    private var lastReconnectAtMs = 0L
    private val reconnectMutex = Mutex()
    @Volatile private var keepWireGuardOnNextConfig = false
    @Volatile private var preservedWireGuardConfig: String? = null
    @Volatile
    private var preserveVpnDuringReconnect = false

    private const val STALE_STATS_MS = 90_000L
    private const val HEALTH_CHECK_GRACE_MS = 120_000L
    private const val MIN_RECONNECT_INTERVAL_MS = 10_000L
    private const val NET_CHANGED_NOISE_MS = 3_000L
    private const val RECOVERING_NOISE_MS = 30_000L
    private const val RECOVERED_NOISE_MS = 2_000L
    private var activeHashIndex = 0 // 0: primary, 1: secondary
    private var currentParams: TunnelParams? = null
    // Имя unix-сокета (без "@") для передачи TUN fd в go_client в режиме rawtun.
    // Генерируется заново на каждый запуск в start(), читается в startLogReader().
    @Volatile
    private var rawTunSockName: String = ""
    private var lastContext: java.lang.ref.WeakReference<Context>? = null
    /** The update check after connecting runs once per session. */
    private val updateCheckAfterConnect = java.util.concurrent.atomic.AtomicBoolean(false)
    private var forceRegenerateUA = false // принудительная перегенерация UA при ошибках
    private var currentCaptchaMode = "wv" // режим обхода капчи: "wv" или "rjs"
    private var currentCaptchaSolveMethod = "auto" // "manual" или "auto"
    private var restartAttempts = 0
    /** TURN credentials of the anonymous path between engine runs (go_client/creds_store.go). */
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

    private fun logMetrics(line: String) {
        runCatching { com.wdtt.client.lite.RawLog.add(line) }
        updateLog("session_metrics", line, 2, false)
    }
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
     * Changed and compared under [goStdinLock] together with [process].
     */
    private val sessionGen = java.util.concurrent.atomic.AtomicLong(0L)

    /**
     * Guards [sessionGen], [process] and [running] together. Not [goStdinLock]: a write to the
     * engine's stdin can block, and stop() on the main thread must never wait for it.
     */
    private val processLock = Any()

    private fun isCurrent(session: Long) = sessionGen.get() == session
    private val maxRestartBackoffSec = 30

    private var activeProfileId = ""
    private var lastSavedTrafficMb = 0.0
    private var lastSessionTrafficMb = 0.0

    val running = MutableStateFlow(false)
    /** true с момента нажатия «Подключить» до запуска Go-процесса или ошибки/отмены. */
    val isConnecting = MutableStateFlow(false)
    /** Epoch ms когда текущий Go-процесс стал running; 0 если не подключён. */
    val connectedSinceMs = MutableStateFlow(0L)
    val logs = MutableStateFlow<List<LogEntry>>(emptyList())
    val unreadErrorCount = MutableStateFlow(0)
    /**
     * Последняя фатальная ошибка запуска, переживающая clearLogs(). Без этого
     * пользователь не успевал прочитать/скопировать текст ошибки вроде
     * "Ошибка запуска VPN: ..." — при повторном нажатии "Подключить" start()
     * вызывает clearLogs() и сообщение исчезает мгновенно вместе со всем логом.
     */
    val lastFatalError = MutableStateFlow<String?>(null)
    val config = MutableStateFlow<String?>(null)
    val stats = MutableStateFlow("Ожидание данных...")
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

    private fun trackConnection() {
        if (running.value) history.connected(!isConnecting.value && !isReconnecting.value &&
            trustedPause.value == null, android.os.SystemClock.elapsedRealtime())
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
    val isReconnecting = MutableStateFlow(false)
    val connectionPipeline = MutableStateFlow(ConnectionPipelineState())
    /** Проверка соединения через VK (см. ConnectionDiagnostics, go_client/netdiag.go). */
    val diagnostics = MutableStateFlow(DiagnosticsState())
    @Volatile private var diagTriggerFile: java.io.File? = null
    /** Проверку попросили до запуска процесса — триггер создаётся вместе с ним. */
    @Volatile private var pendingManualDiag = false
    /** Экран включён — Go реже шлёт keepalive, пока он выключен (go_client/liveness.go). */
    @Volatile private var screenOn = true
    /** Строки в stdin Go-процесса пишутся из разных потоков — не даём им перемешаться. */
    private val goStdinLock = Any()
    /** Плановый рестарт транспорта (смена сети): log reader не должен сбрасывать running. */
    @Volatile
    var transportRestartInProgress: Boolean = false
        private set

    fun formatUptime(elapsedMs: Long): String {
        val totalSec = (elapsedMs.coerceAtLeast(0L)) / 1000L
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }

    private fun markRunning(value: Boolean) {
        // A restart of the engine inside a running session (network change, recovery) continues
        // the session: its time and history are kept.
        val continuing = value && running.value && connectedSinceMs.value > 0L
        if (value && !continuing) { history.reset(); resetCounters() }
        running.value = value
        if (!continuing) connectedSinceMs.value = if (value) System.currentTimeMillis() else 0L
        if (!value) {
            resetLiveStats()
            com.wdtt.client.lite.ProfileStatusClient.tunnelReady = false
            com.wdtt.client.lite.AppUpdate.tunnelReady = false
            updateCheckAfterConnect.set(false)
        }
    }
    
    val cooldownSeconds = MutableStateFlow(0)
    private var cooldownJob: Job? = null
    private var startJob: Job? = null
    private var stopJob: Job? = null
    private var pipelineHideJob: Job? = null
    private var pipelineStepTimeoutJob: Job? = null
    @Volatile
    private var connectingStartedAtMs = 0L
    private val startGate = Any()
    private const val CONNECT_STOP_GRACE_MS = 2_500L
    /** После успешного подключения схема скрывается, чтобы не занимать логи. */
    private const val PIPELINE_HIDE_AFTER_SUCCESS_MS = 4_000L
    /** Лимит на один шаг схемы (кроме Потоков и Капчи). */
    private const val PIPELINE_STEP_TIMEOUT_MS = 10_000L
    private const val PIPELINE_RAW_STEP_TIMEOUT_MS = 25_000L
    /** Вход в несколько звонков через аккаунт VK может занять дольше. */
    private const val PIPELINE_VK_STEP_TIMEOUT_MS = 30_000L
    /** Инкремент → MainActivity / SettingsTab открывают диалог ⚙️ настроек. */
    val openAppSettingsRequest = MutableStateFlow(0L)

    fun requestOpenAppSettings() {
        openAppSettingsRequest.value = System.currentTimeMillis()
    }

    /** Сразу показывает статус на вкладке «Логи», ещё до старта сервиса / VK auth. */
    fun beginConnecting(hint: String = "Подключение…") {
        if (running.value) return
        connectingStartedAtMs = System.currentTimeMillis()
        isConnecting.value = true
        trackConnection()
        stats.value = hint
        val ctx = lastContext?.get()
        if (ctx != null) {
            scope.launch {
                isConnectionPipelineEnabled = SettingsStore(ctx).connectionPipelineEnabled.first()
                if (!isConnectionPipelineEnabled) {
                    hideConnectionPipeline()
                } else if (isConnecting.value && !running.value) {
                    resetConnectionPipeline()
                }
            }
        }
        resetConnectionPipeline()
    }

    /** Вызывается из настроек при выключении схемы. */
    fun hideConnectionPipelineForSettings() {
        isConnectionPipelineEnabled = false
        hideConnectionPipeline()
    }

    fun cancelConnectingIfNeeded() {
        if (!isConnecting.value || running.value) return
        stop(force = true)
    }

    fun clearUnreadErrors() {
        unreadErrorCount.value = 0
    }

    // Добавляем лог с Деплоя
    fun addDeployErrorLog(message: String) {
        val hash = message.hashCode().toString()
        updateLog("deploy_err_$hash", "[ДЕПЛОЙ] $message", 99, true)
    }

    fun addDeploySuccessLog(message: String) {
        val hash = message.hashCode().toString() + System.currentTimeMillis()
        updateLog("deploy_ok_$hash", "[ДЕПЛОЙ] $message", 2, false)
    }

    fun addDeployLog(message: String) {
        val key = "deploy_info_${message.take(48).hashCode()}"
        updateLog(key, "[ДЕПЛОЙ] $message", 50, false)
    }

    fun addVkAuthLog(message: String, isError: Boolean = false, verbose: Boolean = false) {
        if (verbose && !isDetailedLogsEnabled && !isError) return
        val key = "vk_auth_dbg_${message.hashCode()}_${System.nanoTime()}"
        updateLog(key, "[VK Auth] $message", 5, isError)
    }

    fun addNetworkLog(message: String) {
        updateLog("network_event", message, 2, false)
        runCatching { com.wdtt.client.lite.RawLog.add(message) }
    }

    /**
     * Подробная диагностика подъёма Raw TUN (см. RawTunVpnService/RawTunEngine).
     * В отличие от addNetworkLog — каждый вызов отдельная строка, не схлопывается
     * с предыдущей: нужна полная последовательность шагов для разбора отказов
     * на конкретных устройствах/версиях Android, а не только последний шаг.
     *
     * В обычном (не подробном) режиме в UI-лог НЕ идёт вообще — иначе экран
     * логов забивается десятками уникальных строк на каждое подключение
     * (ключ включает System.nanoTime(), так что дедупликация updateLog их
     * никогда не схлопывает). Каждый вызывающий (RawTunEngine/RawTunVpnService/
     * TunFdBridge) уже пишет то же сообщение напрямую в android.util.Log
     * отдельно от этого метода — так что для logcat/кнопки "Поделиться" эти
     * строки всё равно доступны независимо от режима. isError всегда
     * показываем — реальная ошибка должна быть видна сразу, не только при
     * включённом подробном режиме.
     */
    fun addRawDiagLog(message: String, isError: Boolean = false) {
        if (!isDetailedLogsEnabled && !isError) return
        val key = "raw_diag_${message.hashCode()}_${System.nanoTime()}"
        updateLog(key, "[RAW-DIAG ${formatRawDiagTime()}] $message", 3, isError)
    }

    // HH:mm:ss.SSS — нужна именно миллисекундная точность, чтобы сопоставлять
    // моменты Android-стороны (TunFdBridge.sendOnce) с моментами go_client
    // (recvTunFD, свои [RAW-DIAG]-строки в stdout) при разборе таймлайна
    // подъёма Raw TUN на устройствах, где он подвисает. Новый Calendar на
    // каждый вызов — SimpleDateFormat не потокобезопасен, а этот лог зовут
    // и из RawTunEngine (Dispatchers.IO), и из RawTunVpnService.
    private fun formatRawDiagTime(): String {
        val c = java.util.Calendar.getInstance()
        return String.format(
            java.util.Locale.US, "%02d:%02d:%02d.%03d",
            c.get(java.util.Calendar.HOUR_OF_DAY),
            c.get(java.util.Calendar.MINUTE),
            c.get(java.util.Calendar.SECOND),
            c.get(java.util.Calendar.MILLISECOND)
        )
    }

    private fun updateLog(key: String, message: String, priority: Int, isError: Boolean = false) {
        if (isError) {
            val list = logs.value
            if (list.none { it.key == key }) {
                unreadErrorCount.value++
            }
        }
        logs.update { currentList ->
            val current = currentList.toMutableList()
            val index = current.indexOfFirst { it.key == key }

            if (index != -1) {
                // Обновляем текст и счётчик НА МЕСТЕ
                val entry = current[index]
                current[index] = entry.copy(count = entry.count + 1, message = message, priority = priority, isError = isError)
            } else {
                // Новая запись
                current.add(LogEntry(key, message, 1, priority, isError))
            }

            // Сортировка: по приоритету (наименьший сверху), затем ошибки
            // Приоритеты: Основной=1, Капча=5, Готов=10, Статы=100, Ошибки=200
            val sorted = current.sortedWith(compareBy({ it.priority }, { if (it.isError) 1 else 0 }, { it.key }))

            // Лимит 100 записей
            if (sorted.size > 100) sorted.take(100) else sorted
        }
    }

    fun start(context: Context, params: TunnelParams, isSwitching: Boolean = false, forceStart: Boolean = false, session: Long? = null) {
        val mySession = session ?: sessionGen.get()
        android.util.Log.d("WDTT", "TunnelManager.start() called. isSwitching=$isSwitching, forceStart=$forceStart, running=${running.value}, connecting=${isConnecting.value}")
        synchronized(startGate) {
            if (running.value && !isSwitching) return
            // Повторный START (сервис/UI) не должен убивать текущий вход в звонок.
            if (!isSwitching && startJob?.isActive == true) {
                android.util.Log.d("WDTT", "start() ignored: connect already in progress")
                return
            }
        }
        
        val appContext = context.applicationContext // Защита от Memory Leak
        
        if (!isSwitching) {
            clearLogs()
            lastFatalError.value = null
            stopNotice.value = null
            resetVkWait()
            restartGate.clear()
            zombieRestarts = 0
            resetEngineRecovery()
            recoveryCounter.reset()
            metrics.start()
            lastSummaryAtMs = System.currentTimeMillis()
            diagnostics.value = DiagnosticsState(requested = pendingManualDiag)
            // Флаг обновится в startJob через first()/collect; пока — кэш.
            currentParams = params
            resetConnectionPipeline()
            config.value = null
            connectingStartedAtMs = System.currentTimeMillis()
            isConnecting.value = true
            trackConnection()
            stats.value = "Подключение…"
            
            detailedLogsJob?.cancel()
            detailedLogsJob = scope.launch {
                launch {
                    SettingsStore(appContext).detailedLogs.collect {
                        isDetailedLogsEnabled = it
                    }
                }
                launch {
                    SettingsStore(appContext).connectionPipelineEnabled.collect { enabled ->
                        isConnectionPipelineEnabled = enabled
                        if (!enabled) hideConnectionPipeline()
                    }
                }
            }
            currentHashErrorCount = 0
            deadCallHandled = false
            teamsFallbackHandled = false
            wrapAuthTimeoutCount = 0
            processStartedAtMs = 0L
            lastActiveAtMs = 0L
            lastStatsReceivedAtMs = 0L
            resetTransportTrafficHealth()
            keepWireGuardOnNextConfig = false
            preservedWireGuardConfig = null
            activeHashIndex = 0
            lastContext = java.lang.ref.WeakReference(appContext)
            forceRegenerateUA = false
            currentCaptchaMode = params.captchaMode
            currentCaptchaSolveMethod = params.captchaSolveMethod
            activeProfileId = ""
            lastSavedTrafficMb = 0.0
            lastSessionTrafficMb = 0.0
        }
        
        wgHelper = WireGuardHelper(appContext)

        synchronized(startGate) {
            if (!isSwitching && startJob?.isActive == true) {
                android.util.Log.d("WDTT", "start() ignored after prepare: already in progress")
                return
            }
            startJob = scope.launch {
            try {
                // Дожидаемся завершения фонового teardown от предыдущего stop()
                // (см. stop(): он больше не блокирует вызывающий поток через
                // runBlocking, а запускает teardown в stopJob асинхронно) —
                // иначе новый старт может поднять WireGuard/Raw поверх ещё не
                // до конца погашенного предыдущего интерфейса.
                stopJob?.join()
                isDetailedLogsEnabled = runCatching {
                    SettingsStore(appContext).detailedLogs.first()
                }.getOrDefault(false)
                if (!isSwitching) {
                    isConnectionPipelineEnabled = runCatching {
                        SettingsStore(appContext).connectionPipelineEnabled.first()
                    }.getOrDefault(true)
                    if (!isConnectionPipelineEnabled) {
                        hideConnectionPipeline()
                    } else if (!connectionPipeline.value.visible) {
                        resetConnectionPipeline()
                    }
                }

                if (!isSwitching) {
                    try {
                        activeProfileId = SettingsStore(appContext).currentProfileId.first()
                    } catch (_: Exception) {
                        activeProfileId = ""
                    }
                }
                val targetHash = if (activeHashIndex == 0) params.vkHashes else params.secondaryVkHash
                val authMode = SettingsStore.normalizeVkAuthMode(params.vkAuthMode)
                val teamsMode = authMode == SettingsStore.VK_AUTH_TEAMS
                val accountMode = authMode == SettingsStore.VK_AUTH_ACCOUNT

                // Robust hash parsing: split by comma, newline, or whitespace.
                // VK Teams: no call link, the engine creates its calls itself.
                val hashList = if (teamsMode) listOf(SettingsStore.VK_TEAMS_PLACEHOLDER) else targetHash
                    .split(Regex("[,\\s\\n]+"))
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .take(SettingsStore.MAX_VK_HASHES)

                if (hashList.isEmpty()) {
                    updateLog("hash_error", "Ошибка: Хеш не указан", 99, true)
                    abortStart(isSwitching, mySession, "Хеш не указан")
                    return@launch
                }
                if (params.connectionPassword.isBlank()) {
                    updateLog("password_error", "Ошибка: пароль подключения не указан", 99, true)
                    abortStart(isSwitching, mySession, "Пароль не указан")
                    return@launch
                }
                if (
                    SettingsStore.normalizeConnectionMode(params.connectionMode) == SettingsStore.CONNECTION_MODE_SOCKS &&
                    params.socksAuthEnabled &&
                    (params.socksUsername.isBlank() || params.socksPassword.isBlank() ||
                        params.socksUsername.toByteArray().size > 255 || params.socksPassword.toByteArray().size > 255)
                ) {
                    updateLog("socks_auth_error", "Ошибка: заполните корректные логин и пароль SOCKS5", 99, true)
                    abortStart(isSwitching, mySession, "Не заполнены данные авторизации SOCKS5")
                    return@launch
                }

                val hashCount = hashList.size.coerceIn(1, SettingsStore.MAX_VK_HASHES)
                val maxWorkers = when {
                    accountMode -> hashCount * SettingsStore.VK_ACCOUNT_WORKERS_PER_CALL
                    teamsMode -> SettingsStore.VK_TEAMS_MAX_CALLS * SettingsStore.VK_ACCOUNT_WORKERS_PER_CALL
                    else -> SettingsStore.maxAnonymousWorkers(hashCount)
                }
                val totalWorkers = params.workersPerHash.coerceIn(1, maxWorkers)
                
                val hashMode = if (activeHashIndex == 0) "Основной" else "Запасной"
                updateLog(
                    "config_info",
                    if (teamsMode) "[VK Teams] Потоков=$totalWorkers" else "[$hashMode] Хешей=$hashCount, Потоков=$totalWorkers",
                    1,
                )


                // CRITICAL FIX: Use nativeLibraryDir with extractNativeLibs="true"
                val binaryPath = context.applicationInfo.nativeLibraryDir + "/libclient.so"
                val binaryFile = File(binaryPath)
                
                if (!binaryFile.exists()) {
                    updateLog("binary_error", "Ошибка: Бинарный файл не найден", 99, true)
                    abortStart(isSwitching, mySession, "Бинарный файл не найден")
                    return@launch
                }

                withContext(Dispatchers.IO) {
                    ensureTransportStopped(params.port)
                    VkCaptchaProfile.writeForGo(appContext)
                }

                val cmd = mutableListOf(
                    binaryPath,
                    "-peer", params.peer,
                    "-vk", hashList.joinToString(","),
                    "-n", totalWorkers.toString(),
                    "-listen", "127.0.0.1:${params.port}"
                )
                // Account and VK Teams: one group of streams per call, 8 each (see SettingsStore).
                if (accountMode || teamsMode) {
                    cmd.add("-account-per-hash")
                    cmd.add(SettingsStore.VK_ACCOUNT_WORKERS_PER_CALL.toString())
                }

                val androidId = android.provider.Settings.Secure.getString(context.contentResolver, android.provider.Settings.Secure.ANDROID_ID) ?: "unknown"
                cmd.add("-device-id")
                cmd.add(androidId)

                cmd.add("-password")
                cmd.add(params.connectionPassword)

                // Captcha mode: wv или rjs
                cmd.add("-captcha-mode")
                cmd.add(params.captchaMode)

                cmd.add("-vk-auth")
                cmd.add(authMode)

                if (!accountMode) {
                    if (!teamsMode) {
                        cmd.add("-vk-anon-path")
                        cmd.add(params.vkAnonPath)
                        updateLog("vk_anon_path", "[КЛИЕНТ] Режим VK: ${params.vkAnonPath}", 1, false)
                    }
                    // TURN-креды между запусками — только для той же сети (go_client/creds_store.go).
                    cmd.add("-creds-cache")
                    cmd.add(File(context.filesDir, VK_TURN_CACHE_FILE).absolutePath)
                    cmd.add("-net-key")
                    cmd.add(currentNetworkKey(context))
                }

                cmd.add("-go-dns")
                cmd.add(params.goDnsArg)
                // DNS текущей сети (оператор или роутер Wi-Fi): запасной, если
                // выбранный DNS не отвечает, и основной для «Операторского».
                val networkDns = NetworkDns.current(appContext)
                if (networkDns.isNotEmpty()) {
                    cmd.add("-dns-fallback")
                    cmd.add(networkDns.joinToString(","))
                }

                cmd.add("-obfs")
                cmd.add(SettingsStore.normalizeObfsMode(params.obfsMode))
                updateLog(
                    "obfs_mode",
                    "[СЕТЬ] Маскировка: ${SettingsStore.obfsModeDisplay(params.obfsMode)}",
                    1,
                    false
                )

                if (params.noDtls) {
                    cmd.add("-notls")
                    updateLog(
                        "no_dtls",
                        "[СЕТЬ] Транспорт: без DTLS (RTP-obfs напрямую, нужен сервер с -listen-direct)",
                        1,
                        false
                    )
                }

                val turnTransport = SettingsStore.normalizeTurnTransport(params.turnTransport)
                cmd.add("-turn-transport")
                cmd.add(turnTransport)
                val turnHosts = params.turnHosts.trim()
                if (turnHosts.isNotEmpty()) {
                    cmd.add("-turn")
                    cmd.add(turnHosts)
                }
                updateLog(
                    "turn_transport",
                    "[СЕТЬ] TURN: ${turnTransport.uppercase()}" +
                        if (turnHosts.isNotEmpty()) ", свои адреса: $turnHosts" else "",
                    1,
                    false
                )

                // Проверка соединения через VK: сама, если туннель не
                // поднимается, и по кнопке (файл-триггер, Go опрашивает его раз в секунду).
                val triggerFile = java.io.File(appContext.cacheDir, "diag.trigger")
                diagTriggerFile = triggerFile
                if (pendingManualDiag) {
                    pendingManualDiag = false
                    runCatching { triggerFile.writeText("1") }
                } else {
                    runCatching { triggerFile.delete() }
                }
                cmd.add("-diag-trigger")
                cmd.add(triggerFile.absolutePath)
                if (params.diagPorts.isNotBlank()) {
                    cmd.add("-diag-ports")
                    cmd.add(params.diagPorts)
                }
                if (params.diagKey.isNotBlank()) {
                    cmd.add("-diag-key")
                    cmd.add(params.diagKey)
                }

                val mode = SettingsStore.normalizeConnectionMode(params.connectionMode)
                cmd.add("-mode")
                when {
                    // rawtun: go_client понимает "-mode rawtun", TUN-fd прилетит позже через unix-сокет.
                    mode == SettingsStore.CONNECTION_MODE_RAWTUN -> {
                        cmd.add("rawtun")
                        rawTunSockName = TunFdBridge.newSocketName()
                        cmd.add("-tun-fd-sock")
                        cmd.add(TunFdBridge.goSockPath(rawTunSockName))
                        // Requests to the server API go through the tunnel (see go_client/api_tunnel.go).
                        val apiTarget = PeerAddress.host(params.peer) + ":" + com.wdtt.client.lite.ProfileStatusClient.API_PORT
                        cmd += listOf("-api-proxy", com.wdtt.client.lite.ProfileStatusClient.TUNNEL_PROXY, "-api-target", apiTarget)
                        // Update checks and downloads go through the tunnel too (go_client/release_proxy.go).
                        cmd += listOf("-release-proxy", com.wdtt.client.lite.AppUpdate.TUNNEL_PROXY)
                        com.wdtt.client.lite.AppUpdate.tunnelReady = false
                        com.wdtt.client.lite.ProfileStatusClient.tunnelHost = PeerAddress.host(params.peer)
                        com.wdtt.client.lite.ProfileStatusClient.tunnelReady = false
                        updateLog("conn_mode", "[СЕТЬ] Режим: VPN (raw-IP, без WireGuard)", 1, false)
                    }
                    mode == SettingsStore.CONNECTION_MODE_VPN -> {
                        cmd.add("vpn")
                        updateLog("conn_mode", "[СЕТЬ] Режим: VPN (WireGuard)", 1, false)
                    }
                    else -> {
                        cmd.add("socks")
                        val socks = params.socksListenAddress
                        cmd.add("-socks")
                        cmd.add(socks)
                        if (params.socksAuthEnabled) {
                            cmd.add("-socks-auth")
                            cmd.add("-socks-user")
                            cmd.add(params.socksUsername)
                            cmd.add("-socks-pass")
                            cmd.add(params.socksPassword)
                        }
                        val authLabel = if (params.socksAuthEnabled) ", с авторизацией" else ""
                        updateLog("conn_mode", "[СЕТЬ] Режим: SOCKS5 ($socks$authLabel), без VPN", 1, false)
                    }
                }

                setConnectionPipelineCurrent(ConnectionStep.DNS)
                var dnsProbe = GoDnsProbe.check(params.goDnsArg, networkDns = networkDns)
                if (isSwitching && !dnsProbe.reachable) {
                    for (attempt in 2..4) {
                        updateLog(
                            "go_dns_reconnect_wait",
                            "[СЕТЬ] DNS ещё не готов после смены сети. Повторяем проверку ($attempt/4)...",
                            50,
                            false,
                        )
                        delay(2_000)
                        dnsProbe = GoDnsProbe.check(params.goDnsArg, networkDns = networkDns)
                        if (dnsProbe.reachable) break
                    }
                }
                if (!dnsProbe.reachable) {
                    // Запасной вариант: для обычного выбора — DNS сети, для
                    // «Операторского» — Яндекс. Go-клиент переключается так же.
                    val isOperator = params.goDnsArg.trim().equals("operator", ignoreCase = true)
                    val fallback = when {
                        isOperator -> GoDnsProbe.check("yandex")
                        networkDns.isNotEmpty() -> GoDnsProbe.checkServers("DNS сети", networkDns)
                        else -> null
                    }
                    if (fallback?.reachable == true) {
                        updateLog(
                            "go_dns_fallback",
                            "[СЕТЬ] ${dnsProbe.title} не отвечает — используем ${fallback.title} (${fallback.okHosts.joinToString(", ")})",
                            50,
                            false
                        )
                        dnsProbe = fallback
                    } else if (fallback != null) {
                        updateLog(
                            "go_dns_fallback_fail",
                            "[СЕТЬ] Запасной ${fallback.title} тоже недоступен: ${fallback.statusText}",
                            50,
                            true
                        )
                    }
                }
                if (!dnsProbe.reachable) {
                    runCatching { com.wdtt.client.lite.RawLog.add("[СЕТЬ] DNS недоступен (${dnsProbe.title})") }
                    updateLog(
                        "go_dns_precheck_fail",
                        "[СЕТЬ] DNS недоступен: ${dnsProbe.statusText}",
                        50,
                        true
                    )
                    failConnectionPipeline(ConnectionStep.DNS)
                    updateLog(
                        "go_dns_tip",
                        "[СЕТЬ] Не удалось определить адрес сервера.",
                        50,
                        true
                    )
                    abortStart(isSwitching, mySession, "DNS недоступен")
                    return@launch
                } else {
                    updateLog("go_dns_precheck_ok", "[СЕТЬ] DNS доступен: ${dnsProbe.statusText}", 1, false)
                    advanceConnectionPipeline(ConnectionStep.DNS, ConnectionStep.VK)
                }

                if (accountMode) {
                    try {
                        stats.value = "VK: вход в звонок…"
                        updateLog("vk_auth_start", "[VK Auth] Вход в звонок…", 5, false)
                        setConnectionPipelineCurrent(ConnectionStep.VK)
                        val credsByHash = VkAuthWebViewManager.authenticateAll(appContext, hashList)
                        val credsFile = VkAuthWebViewManager.writeCredsFile(appContext, credsByHash)
                        cmd.add("-vk-creds-file")
                        cmd.add(credsFile.absolutePath)
                        stats.value = "Запуск туннеля…"
                        updateLog("vk_auth_ok", "[VK Auth] TURN OK (${credsByHash.size})", 5, false)
                        advanceConnectionPipeline(ConnectionStep.VK, ConnectionStep.WRAP)
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        val msg = e.message ?: e::class.java.simpleName
                        updateLog("vk_auth_fail", "Ошибка авторизации VK: $msg", 99, true)
                        failConnectionPipeline(ConnectionStep.VK)
                        abortStart(isSwitching, mySession, msg)
                        return@launch
                    }
                }

                if (!isActive) {
                    abortStart(isSwitching, mySession, "Подключение прервано")
                    return@launch
                }

                val pb = ProcessBuilder(cmd)
                pb.directory(context.filesDir) // Устанавливаем рабочую директорию
                pb.redirectErrorStream(true)
                
                // Set LD_LIBRARY_PATH
                val env = pb.environment()
                env["LD_LIBRARY_PATH"] = context.applicationInfo.nativeLibraryDir

                com.wdtt.client.lite.RawLog.marker("запуск клиента: режим ${params.connectionMode}, потоков ${params.workersPerHash}")
                val startedProcess = pb.start()
                val published = synchronized(processLock) {
                    if (sessionGen.get() != mySession) return@synchronized false
                    processGeneration.incrementAndGet()
                    process = startedProcess
                    processStartedAtMs = System.currentTimeMillis()
                    downCounter.engineRestarted(); upCounter.engineRestarted(); totalCounter.engineRestarted()
                    resetEngineRecovery()
                    wrapAuthTimeoutCount = 0
                    lastActiveAtMs = 0L
                    lastStatsReceivedAtMs = System.currentTimeMillis()
                    if (!isSwitching) {
                        transportRestartInProgress = false
                    }
                    isConnecting.value = false
                    trackConnection()
                    softRetryStep = 0
                    // Under the same lock as stop(): a stop between the check and this line
                    // cannot be followed by running = true.
                    markRunning(true)
                    true
                }
                if (!published) {
                    // stop() came between the checks and the launch: this process is nobody's.
                    stopGoProcess(startedProcess)
                    return@launch
                }
                // Outside processLock: a write may block, stop() must not wait for it. The
                // process is already published, so a setNetMobile() after this reaches it too.
                synchronized(goStdinLock) {
                    if (process === startedProcess) {
                        if (!screenOn) writeGoCommand("SCREEN_OFF")
                        sendNetMobile()
                    }
                }
                stats.value = "Ожидание данных..."
                startLogReader()
                startWatchdog(appContext, params)

            } catch (e: kotlinx.coroutines.CancellationException) {
                if (!isSwitching) {
                    updateLog("start_cancelled", "Подключение отменено", 50, false)
                    finishConnectingFailed()
                }
                throw e
            } catch (e: Exception) {
                if (isSwitching) {
                    handleSwitchingStartFailed("Критическая ошибка: ${e.message}", mySession)
                } else {
                    updateLog("critical_start_error", "Критическая ошибка запуска: ${e.message}", 99, true)
                    e.printStackTrace()
                    finishConnectingFailed()
                }
            }
        }
        }
    }

    private fun abortStart(isSwitching: Boolean, session: Long, message: String) {
        if (isSwitching) {
            handleSwitchingStartFailed(message, session)
        } else {
            finishConnectingFailed()
        }
    }

    private fun finishConnectingFailed() {
        transportRestartInProgress = false
        isConnecting.value = false
        trackConnection()
        markRunning(false)
        interruptDiagnostics()
        if (stats.value == "Подключение…" ||
            stats.value.startsWith("VK:") ||
            stats.value == "Запуск туннеля…"
        ) {
            stats.value = "Ожидание данных..."
        }
    }

    /**
     * Останавливает raw-VPN, если текущая (ещё не сброшенная) сессия была в
     * этом режиме — синхронно (blocking), чтобы к моменту возврата из stop()
     * TUN/VpnService уже были закрыты. Раньше это запускалось fire-and-forget
     * в отдельной корутине и не дожидалось завершения — при быстром
     * переключении режима (Raw -> VPN) новый go_client мог начать
     * подниматься раньше, чем предыдущая Raw-сессия успевала освободить
     * ресурсы, что иногда приводило к "WireGuard start failed" на новом
     * старте. stopLocked() внутри RawTunEngine.stop() лёгкая (closeTun +
     * stopService), так что runBlocking здесь не создаёт заметной задержки.
     */
    private fun stopRawTunIfNeeded() {
        if (currentParams?.isRawTunMode != true) return
        val ctx = lastContext?.get() ?: return
        runBlocking { runCatching { RawTunEngine.stop(ctx) } }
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
            vkWait.value = false
            vkWaitJob = null
            updateLog("vk_wait", "[ВК] Ограничение запросов снято, подключение продолжается", 2, false)
            return
        }
        if (!vkWait.value) metrics.vkLimit()
        vkWait.value = true
        // Пока движок выжидает, шаг схемы не считается зависшим; после паузы
        // (с запасом) таймаут шага снова в силе.
        cancelPipelineStepTimeout()
        updateLog("vk_wait", "[ВК] VK ограничил запросы — повтор через $seconds с", 2, false)
        vkWaitJob = scope.launch {
            delay(seconds * 1000L + 15_000L)
            vkWait.value = false
            val current = connectionPipeline.value
            if (current.visible && current.failed == null) armPipelineStepTimeout(current.current)
        }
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
        netChangedUntil = GenerationDeadline(
            processGeneration.get(),
            android.os.SystemClock.elapsedRealtime() + NET_CHANGED_NOISE_MS,
        )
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
        if (generation > 0L) retiringGenerations[generation] = true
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
        val now = android.os.SystemClock.elapsedRealtime()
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
            com.wdtt.client.lite.RawLog.add("[Восстановление] движок: состояние ${state.wire} (epoch ${signal.epoch})")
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
        if (state != engineRecoveryState) {
            engineRecoverySinceMs = System.currentTimeMillis()
        }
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
                updateLog("restart_limit", "[Восстановление] перезапуск ограничен по частоте, ожидание ${(wait + 999) / 1000} с", 2, false)
                runCatching {
                    com.wdtt.client.lite.RawLog.add("[Восстановление] перезапуск ($reason) ограничен по частоте, ожидание ${(wait + 999) / 1000} с")
                }
            }
            delay(wait)
        }
        if (running.value && valid()) restartTransport(reason, force = true)
    }

    private fun resetVkWait() {
        vkWaitJob?.cancel()
        vkWaitJob = null
        vkWait.value = false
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
        com.wdtt.client.lite.RawLog.add("[RAW] VPN передан другому приложению — подключение остановлено")
        val ctx = lastContext?.get() ?: run { stop(force = true); return }
        runCatching {
            ctx.startService(Intent(ctx, TunnelService::class.java).apply { action = TunnelService.ACTION_STOP_REVOKED })
        }.onFailure { stop(force = true) }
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
            com.wdtt.client.lite.RawLog.add(ReconnectPolicy.LIMIT_LINE)
            stopLikeUser(context)
            return false
        }
        if (counts) com.wdtt.client.lite.RawLog.add(ReconnectPolicy.attemptLine(step.attempt, reason))
        return true
    }

    /** The usual stop, through the service so that the notification goes too. */
    private fun stopLikeUser(context: Context) {
        runCatching {
            context.startService(Intent(context, TunnelService::class.java).apply { action = TunnelService.ACTION_STOP_REVOKED })
        }.onFailure { stop(force = true) }
    }

    private fun handleReconnectFailed(reason: String) {
        transportRestartInProgress = false
        isReconnecting.value = false
        trackConnection()
        updateLog("reconnect_fail", "❌ Переподключение не удалось: $reason", 99, true)
        scope.launch(Dispatchers.Main) {
            wgHelper?.stopTunnel()
            stop(force = true)
        }
    }

    private fun handleSwitchingStartFailed(reason: String, session: Long) {
        // The user disconnected meanwhile: a restart of the old session reports nothing.
        if (!isCurrent(session)) return
        if (!preserveVpnDuringReconnect) {
            handleReconnectFailed(reason)
            return
        }
        transportRestartInProgress = false
        isReconnecting.value = false
        trackConnection()
        isConnecting.value = false
        trackConnection()
        val kept = synchronized(processLock) {
            if (!isCurrent(session)) return@synchronized false
            markRunning(true)
            true
        }
        if (!kept) return
        updateLog("soft_reconnect_fail", "⚠ Мягкое восстановление не удалось: $reason", 99, true)
        scheduleSoftRestartRetry(reason, session)
    }

    private var softRetryJob: Job? = null
    private var softRetryStep = 0

    /**
     * The engine is stopped and the new one did not start, while the VPN is kept: nothing
     * else would bring it back (the watchdog went with the old process). Retry with a
     * growing pause, after the end of a phone call if one goes on.
     */
    private fun scheduleSoftRestartRetry(reason: String, session: Long) {
        softRetryJob?.cancel()
        val pause = SoftRestartRetry.delayMs(softRetryStep++)
        runCatching { com.wdtt.client.lite.RawLog.add(SoftRestartRetry.failLine(reason, pause)) }
        softRetryJob = scope.launch {
            delay(pause)
            var callNoted = false
            while (running.value && process == null) {
                val ctx = lastContext?.get() ?: return@launch
                if (!com.wdtt.client.lite.Whitelists.inCall(ctx)) break
                if (!callNoted) {
                    callNoted = true
                    runCatching { com.wdtt.client.lite.RawLog.add(SoftRestartRetry.CALL_LINE) }
                }
                delay(SoftRestartRetry.CALL_POLL_MS)
            }
            if (!running.value || process != null || currentParams == null) return@launch
            if (waitingNetwork) {
                runCatching {
                    com.wdtt.client.lite.RawLog.add("[Восстановление] повтор запуска отложен до появления сети")
                }
                return@launch
            }
            if (trustedPause.value != null || !isCurrent(session)) return@launch
            restartTransport(SoftRestartRetry.REASON, force = true)
        }
    }

    @SuppressLint("StaticFieldLeak")
    private fun startLogReader() {
        val observedProcess = process ?: return
        val readerGeneration = processGeneration.get()
        val job = scope.launch {
            var collectingConfig = false
            val configBuilder = StringBuilder()
            var collectingRawConfig = false
            val rawConfigBuilder = StringBuilder()
            val echoes = WorkerEchoes()

            try {
                val reader = observedProcess.inputStream.bufferedReader()
                var lastResetTime = System.currentTimeMillis()

                reader.forEachLine { line ->
                    val monotonicNow = android.os.SystemClock.elapsedRealtime()
                    val expected = isExpected(
                        line,
                        transitionSnapshot(readerGeneration),
                        monotonicNow,
                    ) || echoes.isEcho(line, monotonicNow)
                    echoes.observe(line, expected, monotonicNow)
                    com.wdtt.client.lite.RawLog.add(
                        if (expected) TRANSITION_PREFIX + line else line
                    )
                    if (line.contains("[API] Запросы к серверу через туннель")) {
                        com.wdtt.client.lite.ProfileStatusClient.tunnelReady = true
                    }
                    if (line.contains("[UPDATE] Проверка обновлений через туннель")) {
                        com.wdtt.client.lite.AppUpdate.tunnelReady = true
                        // Once per session: look for a new version through the tunnel and tell with a notification only.
                        if (updateCheckAfterConnect.compareAndSet(false, true)) {
                            lastContext?.get()?.let { ctx ->
                                scope.launch {
                                    runCatching {
                                        com.wdtt.client.lite.UpdateNoticeWorker.checkAndNotify(ctx, onlyIfDue = true)
                                    }
                                }
                            }
                        }
                    }
                    // Периодический сброс счетчиков ошибок (раз в 60 сек)
                    val now = System.currentTimeMillis()
                    if (now - lastResetTime > 60000) {
                        currentHashErrorCount = 0
                        lastResetTime = now
                    }

                    // Чистим лог от даты из Go (например, "2023/10/24 12:34:56.123456 [ВОРКЕР...")
                    val msgPrefixReplaced = line.replace(LOG_TIME_PREFIX, "")
                    val lineTrim = msgPrefixReplaced.trim()

                    // SOCKS IPv6: туннель только IPv4 — клиент сам уйдёт на A-запись.
                    if (ErrorHints.isBenignSocksIpv6Noise(lineTrim)) {
                        return@forEachLine
                    }

                    // Проверка соединения: машинные события и её же строки лога
                    // разбираем здесь, до эвристик ниже (в тексте шагов бывают
                    // «timeout», «refused» и т.п., которые не должны их запускать).
                    if (lineTrim.startsWith(ConnectionDiagnostics.LINE_PREFIX)) {
                        onDiagnosticsEvent(lineTrim)
                        return@forEachLine
                    }
                    if (lineTrim.startsWith("[ДИАГ]")) {
                        logDiagnosticsLine(lineTrim, expected)
                        return@forEachLine
                    }

                    val isError = !expected && (lineTrim.contains("Ошибка", true) || lineTrim.contains("error", true) || lineTrim.contains("FAIL", true) || lineTrim.contains("timeout", true) || lineTrim.contains("refused", true) || lineTrim.contains("FATAL_AUTH", true))

                    // 0. FATAL AUTH — мгновенная остановка (пароль / срок / устройство)
                    if (lineTrim.contains("FATAL_AUTH")) {
                        val reason = when {
                            // The client appends a generic hint to every reason, so the
                            // specific reasons are checked before the generic one.
                            lineTrim.contains("другому устройству") -> "Пароль привязан к другому устройству"
                            lineTrim.contains("срок действия пароля истёк") -> "Срок действия пароля истёк"
                            lineTrim.contains("неверный пароль") -> "Неверный пароль подключения"
                            else -> "Ошибка авторизации"
                        }
                        handleCriticalError("\uD83D\uDD12 $reason. Воркеры остановлены.", "$reason.")
                        return@forEachLine
                    }

                    // 0a. WRAP auth timeout — не фатально для отдельного воркера.
                    // Критичным считаем только ситуацию, когда за стартовое окно не поднялся ни один поток.
                    if (lineTrim.contains("WRAP_AUTH_TIMEOUT", true)) {
                        if (activeWorkers.value > 0) {
                            wrapAuthTimeoutCount = 0
                            updateLog(
                                "wrap_timeout_recovered",
                                "[WRAP] Один поток не прошёл handshake, активных=${activeWorkers.value}; повторяем",
                                50,
                                true
                            )
                        } else {
                            wrapAuthTimeoutCount++
                            updateLog(
                                "wrap_timeout_wait",
                                wrapHandshakeWaitMessage(wrapAuthTimeoutCount),
                                50,
                                true
                            )
                            updateLog(
                                "wrap_timeout_hint",
                                "[ПОДСКАЗКА] " + ErrorHints.hint("WRAP_AUTH_TIMEOUT", com.wdtt.client.lite.Whitelists.shownFor(
                                    com.wdtt.client.lite.DefaultNetwork.info.value.network)),
                                50,
                                true
                            )
                            if (activeWorkers.value <= 0) {
                                failConnectionPipeline(ConnectionStep.DTLS)
                            }
                        }
                        return@forEachLine
                    }

                    // 0b. CAPTCHA_SOLVE — запрос от Go для WBV-режима.
                    if (lineTrim.startsWith("CAPTCHA_SOLVE|")) {
                        val payload = lineTrim.substringAfter("CAPTCHA_SOLVE|")
                        val parts = payload.split("|", limit = 3)
                        when (parts.size) {
                            3 -> {
                                val requestMode = parts[0]
                                val redirectUri = parts[1]
                                val sessionToken = parts[2]
                                scope.launch {
                                    handleCaptchaSolve(requestMode, redirectUri, sessionToken)
                                }
                            }
                            2 -> {
                                val redirectUri = parts[0]
                                val sessionToken = parts[1]
                                scope.launch {
                                    handleCaptchaSolve("selected", redirectUri, sessionToken)
                                }
                            }
                            else -> {
                                writeCaptchaResult("error:invalid CAPTCHA_SOLVE format")
                            }
                        }
                        return@forEachLine
                    }

                    // 0c. VK_AUTH_REQUIRED — обновление TURN через аккаунт VK
                    if (lineTrim.startsWith("VK_AUTH_REQUIRED|")) {
                        val hash = lineTrim.substringAfter("VK_AUTH_REQUIRED|").trim()
                        if (hash.isNotEmpty()) {
                            scope.launch {
                                handleVkAuthRequired(hash)
                            }
                        }
                        return@forEachLine
                    }

                    // 0d. VK_WAIT — движок выжидает ограничение VK и повторит сам.
                    EngineSignals.vkWaitSeconds(lineTrim)?.let { seconds ->
                        onEngineVkWait(seconds)
                        return@forEachLine
                    }
                    // 0e. RECOVERY — состояние координатора восстановления движка.
                    EngineSignals.recovery(lineTrim)?.let { signal ->
                        onEngineRecovery(signal, readerGeneration)
                        return@forEachLine
                    }
                    // Настоящий вход в звонок (креды из кэша или прошлого запуска так не пишутся).
                    if (lineTrim.contains("[VK Auth] Success")) metrics.join()

                    // 1. ПРЕДОХРАНИТЕЛЬ (Circuit Breaker)
                    // Ограничения VK (flood control), ip mismatch после смены сети и
                    // таймауты больше не останавливают подключение: движок сам выжидает
                    // ограничение (VK_WAIT), берёт свежие креды и повторяет потоки.
                    // Остановка — только там, где повтор не поможет: неверный пароль
                    // (FATAL_AUTH выше) и недоступный звонок (ниже).
                    // The engine found the call itself gone (VK 951/954/9xxx): no retry helps,
                    // every group stops. Handled once for the run, not for each group.
                    // VK closed anonymous joining (02.12.2026): a call link without the
                    // account cannot connect, no retry helps.
                    if (lineTrim.startsWith("VK_ANON_DISABLED")) {
                        if (!deadCallHandled) {
                            deadCallHandled = true
                            handleCriticalError(
                                "VK отключил анонимный вход в звонки",
                                "Подключение по ссылке на звонок без входа в аккаунт VK недоступно.",
                            )
                        }
                        return@forEachLine
                    }
                    // VK Teams gave no access (go_client/creds_teams.go).
                    if (lineTrim.startsWith("VK_TEAMS_UNAVAILABLE")) {
                        if (!teamsFallbackHandled) {
                            teamsFallbackHandled = true
                            fallBackToAccount()
                        }
                        return@forEachLine
                    }
                    if (lineTrim.contains("Звонок недоступен")) {
                        if (!deadCallHandled) {
                            deadCallHandled = true
                            handleHashError()
                        }
                        return@forEachLine
                    }
                    if (isError) {
                        when {
                            lineTrim.contains("9000") || lineTrim.contains("Call not found", true) -> {
                                currentHashErrorCount++
                                // Нужно больше попыток, так как 1 воркер может спамить
                                if (currentHashErrorCount >= 10) {
                                    handleHashError()
                                    return@forEachLine
                                }
                            }
                        }
                    }

                    // 1. Статистика (Обновляемая строка)
                    if (lineTrim.contains("[СТАТИСТИКА]")) {
                        val msg = lineTrim.substringAfter("[СТАТИСТИКА]").trim()
                        stats.value = msg
                        lastStatsReceivedAtMs = now

                        val match = ACTIVE_WORKERS.find(msg)
                        if (match != null) {
                            val active = match.groupValues[1].toIntOrNull() ?: 0
                            activeWorkers.value = active
                            if (active > 0) {
                                lastActiveAtMs = now
                                wrapAuthTimeoutCount = 0
                                if (connectionPipeline.value.failed == null) {
                                    finishConnectionPipeline()
                                }
                            }
                        }

                        // Парсинг и инкрементальное сохранение трафика для активного профиля
                        val matchTraffic = STATS_TRAFFIC.find(msg)
                        val currentTraffic = matchTraffic?.groupValues?.getOrNull(1)?.replace(",", ".")?.toDoubleOrNull()
                            ?.let { totalCounter.add(it) }
                        if (currentTraffic != null) {
                            lastSessionTrafficMb = currentTraffic
                            val profId = activeProfileId
                            if (profId.isNotEmpty()) {
                                val diff = currentTraffic - lastSavedTrafficMb
                                if (diff >= 1.0) { // Каждые 1 МБ трафика
                                    val toSave = diff
                                    scope.launch {
                                        try {
                                            val ctx = lastContext?.get() ?: return@launch
                                            ProfilesStore(ctx).incrementProfileTraffic(profId, toSave)
                                        } catch (_: Exception) {}
                                    }
                                    lastSavedTrafficMb = currentTraffic
                                }
                            }
                        }

                        val rawDownMb = STATS_DOWN.find(msg)
                            ?.groupValues?.getOrNull(1)?.replace(",", ".")?.toDoubleOrNull()
                        pingMs.value = STATS_PING.find(msg)
                            ?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
                        val rawUpMb = STATS_UP.find(msg)
                            ?.groupValues?.getOrNull(1)?.replace(",", ".")?.toDoubleOrNull()
                        val downlinkMb = rawDownMb?.let { downCounter.add(it) }
                        val uplinkMb = rawUpMb?.let { upCounter.add(it) }
                        if (downlinkMb != null) {
                            val prev = trafficDownMb.value
                            downActive.value = prev != null && downlinkMb - prev >= ACTIVITY_MB
                            trafficDownMb.value = downlinkMb
                        }
                        if (uplinkMb != null) {
                            val prev = trafficUpMb.value
                            upActive.value = prev != null && uplinkMb - prev >= ACTIVITY_MB
                            trafficUpMb.value = uplinkMb
                        }
                        history.record(Sample(
                            android.os.SystemClock.elapsedRealtime(),
                            trafficDownMb.value ?: 0.0, trafficUpMb.value ?: 0.0,
                            if (activeWorkers.value == 0) 0L else pingMs.value,
                        ))
                        // Transport health compares the engine's own counters (reset with each process).
                        if (rawDownMb != null && rawUpMb != null) {
                            if (rawDownMb > lastDownlinkMb) lastDownlinkChangedAtMs = now
                            if (rawUpMb > lastUplinkMb) lastUplinkChangedAtMs = now
                            lastDownlinkMb = rawDownMb
                            lastUplinkMb = rawUpMb
                        }

                        updateLog("stats", "[СТАТИСТИКА] $msg", 3, false)
                        return@forEachLine
                    }

                    // 2. Этапы подключения и Ошибки
                    when {

                        // ═══ Авто-оркестратор капчи ═══
                        lineTrim.contains("[КАПЧА] AUTO:") -> {
                            var text = lineTrim.substringAfter("[КАПЧА] AUTO:").trim()
                            text = text.replace(Regex("\\s*\\([^)]+\\)\\s*"), " ").trim()

                            val isErr = text.contains("ошибка", true) ||
                                text.contains("timeout", true) ||
                                text.contains("не решил", true)
                            val stableKey = when {
                                text.contains("старт") -> "captcha_auto_1"
                                text.contains("Go v2") && text.contains("2 попыт") -> "captcha_auto_2"
                                text.contains("WBV Auto попытка") -> "captcha_auto_3"
                                text.contains("финальная") -> "captcha_auto_4"
                                text.contains("ручной WebView") -> "captcha_auto_5"
                                text.contains("решил") || text.contains("решила") -> "captcha_auto_done"
                                else -> "captcha_auto_${text.take(18).hashCode()}"
                            }
                            updateLog(stableKey, "[КАПЧА AUTO] $text", 5, isErr)
                        }

                        // ═══ RJS капча логи: [КАПЧА RJS] со стабильными ключами-шагами ═══
                        lineTrim.contains("[КАПЧА] RJS:") -> {
                            // Удаляем тайминги и лишние скобки: (123мс), (diff=2), (общее время...)
                            var text = lineTrim.substringAfter("[КАПЧА] RJS:").trim()
                            text = text.replace(Regex("\\s*\\([^)]+\\)\\s*"), " ").trim()
                            
                            val stableKey = when {
                                text.contains("Загрузка") || text.contains("fetch") -> "captcha_rjs_1"
                                text.contains("PoW") -> "captcha_rjs_2"
                                text.contains("осматривает") || text.contains("человек") -> "captcha_rjs_3"
                                text.contains("captchaNotRobot") || text.contains("Отправка") -> "captcha_rjs_4"
                                text.contains("endSession") -> "captcha_rjs_5"
                                text.contains("решена") -> "captcha_rjs_6"
                                else -> "captcha_rjs_${text.take(15).hashCode()}"
                            }
                            updateLog(stableKey, "[КАПЧА RJS] $text", 5, false)
                        }

                        // ═══ WV капча логи от Go: [КАПЧА WBV] со стабильными ключами ═══
                        lineTrim.contains("[КАПЧА] WBV:") -> {
                            var text = lineTrim.substringAfter("[КАПЧА] WBV:").trim()
                            text = text.replace(Regex("\\s*\\([^)]+\\)\\s*"), " ").trim()
                            
                            val isErr = text.contains("Ошибка")
                            val stableKey = when {
                                text.contains("Запрос") -> "captcha_wv_step_2" // Step 2 (после создания WV)
                                text.contains("Токен") -> "captcha_wv_step_5"  // Step 5 (перед уничтожением)
                                isErr -> "captcha_wv_err"
                                else -> "captcha_wv_go_other"
                            }
                            updateLog(stableKey, "[КАПЧА WBV] $text", 5, isErr)
                        }

                        lineTrim.contains("Старт") || lineTrim.contains("Ожидайте") -> {
                            updateLog("creds_start", "[ВК] Получение учетных данных...", 2, false)
                            setConnectionPipelineCurrent(ConnectionStep.VK)
                        }
                        lineTrim.contains("Креды получены") ->
                            updateLog("creds_lifetime", lineTrim, 2, false)
                        lineTrim.contains("Креды OK") || lineTrim.contains("Первые креды") -> {
                            updateLog("creds_ok", "[ВК] Учетные данные проверены ✓", 2, false)
                            advanceConnectionPipeline(ConnectionStep.VK, ConnectionStep.WRAP)
                        }
                        lineTrim.contains("Решаю VK Smart Captcha") -> {
                            metrics.captcha()
                            updateLog("captcha_start", "[КАПЧА] Решение капчи...", 5, false)
                            markConnectionPipelineCaptchaRequired()
                        }
                        lineTrim.contains("Smart Captcha решена") -> {
                            updateLog("captcha_done", "[КАПЧА] Капча решена ✓", 5, false)
                            advanceConnectionPipeline(ConnectionStep.CAPTCHA, ConnectionStep.WRAP)
                        }
                        lineTrim.contains("капча не решена") || lineTrim.contains("ошибка решения капчи") -> {
                            updateLog("captcha_failed", "[КАПЧА] Ошибка решения капчи", 5, true)
                            failConnectionPipeline(ConnectionStep.CAPTCHA)
                        }
                        lineTrim.contains("DNS для VK:") -> {
                            // Не дублируем выбор DNS в ленте — достаточно precheck OK/fail.
                        }
                        lineTrim.contains("[WRAP]") -> {
                            val text = lineTrim.substringAfter("[WRAP]").trim()
                            updateLog("wrap_status", "[WRAP] $text", 1, false)
                            markConnectionPipelineCompleted(ConnectionStep.WRAP)
                            if (connectionPipeline.value.current?.order == ConnectionStep.WRAP.order) {
                                setConnectionPipelineCurrent(ConnectionStep.TURN)
                            }
                        }
                        lineTrim.contains("[TURN]") -> {
                            val text = lineTrim.substringAfter("[TURN]").trim()
                            val turnError = text.contains("Ошибка", true) ||
                                text.contains("не удалось", true) ||
                                text.contains("неполный ответ", true)
                            if (!(expected && turnError)) {
                                updateLog("turn_${text.take(32).hashCode()}", "[TURN] $text", 2, turnError)
                                if (turnError) {
                                    failConnectionPipeline(ConnectionStep.TURN)
                                } else {
                                    markConnectionPipelineCompleted(ConnectionStep.TURN)
                                    if ((connectionPipeline.value.current?.order ?: 0) <= ConnectionStep.TURN.order) {
                                        setConnectionPipelineCurrent(ConnectionStep.TURN)
                                    }
                                }
                            }
                        }
                        lineTrim.contains("Relay:") -> {
                            advanceConnectionPipeline(ConnectionStep.TURN, ConnectionStep.DTLS)
                        }
                        lineTrim.contains("[ПРЯМОЙ]") -> {
                            // Raw/no-DTLS: RTP-obfs AEAD напрямую поверх TURN, без DTLS вообще —
                            // шаг DTLS в пайплайне мгновенно завершается, а не показывает хендшейк,
                            // которого в этом режиме реально нет (см. session.go, ветка NoDTLS/RawMode).
                            advanceConnectionPipeline(ConnectionStep.DTLS, ConnectionStep.WORKERS)
                        }
                        lineTrim.contains("[DTLS] Рукопожатие") -> {
                            updateLog("dtls_start", "[DTLS] Рукопожатие (Handshake)...", 1, false)
                        }
                        lineTrim.contains("DTLS ОК") -> {
                            updateLog("dtls_ok", "[DTLS] Соединение установлено ✓", 1, false)
                            advanceConnectionPipeline(ConnectionStep.DTLS, ConnectionStep.WORKERS)
                        }
                        lineTrim.contains("[READY]") -> {
                            advanceConnectionPipeline(ConnectionStep.WORKERS, transportPipelineStep())
                        }
                        
                        // Ошибки (в конец). [RAW-DIAG] строки исключены: это диагностика
                        // локальной fd-передачи (recvTunFD и т.п.), не сеть до сервера — их
                        // текст ("connection refused" к unix-сокету go_client<->Android,
                        // "FAILED") ложно триггерил ErrorHints с подсказкой
                        // "Сервер временно недоступен.", хотя сервер тут вообще не при чём.
                        isError && !lineTrim.contains("[RAW-DIAG") -> {
                            val pipeParts = lineTrim.split(" | ", limit = 2)
                            val mainLine = pipeParts[0]
                            // Формируем уникальный ключ ошибки на основе её типа (группируем по типу ошибки)
                            val errorKey = when {
                                mainLine.contains("lookup login.vk.ru", true) -> "err_vk_dns"
                                mainLine.contains("connection refused", true) -> "err_conn_refused"
                                mainLine.contains("timeout", true) || mainLine.contains("context canceled", true) -> "err_timeout"
                                mainLine.contains("кредов", true) -> "err_creds"
                                mainLine.contains("DTLS", true) -> "err_dtls"
                                mainLine.contains("[TURN]", true) -> "err_turn"
                                mainLine.contains("[ВОРКЕР", true) -> "err_worker"
                                else -> "general_error_" + mainLine.take(15).hashCode()
                            }
                            val errorMessage = when (errorKey) {
                                "err_vk_dns" ->
                                    "[СЕТЬ] Не удалось определить адрес VK."
                                "err_dtls", "err_worker" -> shortenWorkerError(mainLine)
                                else -> mainLine
                            }
                            updateLog(errorKey, errorMessage, 99, true)
                            val restricted = com.wdtt.client.lite.Whitelists.shownFor(
                                com.wdtt.client.lite.DefaultNetwork.info.value.network
                            )
                            val hint = ErrorHints.hint(mainLine, restricted)
                            if (hint != null) {
                                updateLog("${errorKey}_hint", "[ПОДСКАЗКА] $hint", 99, true)
                            }
                            if (errorKey == "err_vk_dns") {
                                failConnectionPipeline(ConnectionStep.DNS)
                            } else if (errorKey == "err_dtls" || errorKey == "err_worker" || errorKey == "err_timeout") {
                                failConnectionPipeline(ConnectionStep.DTLS)
                            }
                        }
                    }

                    // 3. Обработка конфига (Скрываем от пользователя)
                    if (line.contains("╔") && line.contains("WireGuard")) {
                        collectingConfig = true
                        configBuilder.clear()
                        setConnectionPipelineCurrent(transportPipelineStep())
                        return@forEachLine
                    } else if (line.contains("╔") && line.contains("RAW Конфиг")) {
                        collectingRawConfig = true
                        rawConfigBuilder.clear()
                        setConnectionPipelineCurrent(transportPipelineStep())
                        return@forEachLine
                    } else if (collectingRawConfig) {
                        if (line.contains("╚")) {
                            collectingRawConfig = false
                            val raw = rawConfigBuilder.toString().trim()
                            // Строки вида "IP = 10.70.x.y", "DNS = ...", "MTU = ..."
                            val fields = raw.lines().associate { l ->
                                val (k, v) = l.split("=", limit = 2).map { it.trim() }.let {
                                    (it.getOrElse(0) { "" }) to (it.getOrElse(1) { "" })
                                }
                                k to v
                            }
                            val ip = fields["IP"].orEmpty()
                            val dnsCsv = fields["DNS"].orEmpty()
                            val mtu = fields["MTU"]?.toIntOrNull() ?: 1280
                            val rawParams = currentParams
                            val rawCtx = lastContext?.get()
                            if (ip.isEmpty() || rawCtx == null) {
                                failConnectionPipeline(ConnectionStep.RAW)
                                updateLog("rawtun_conf_error", "[RAW] Некорректный конфиг от сервера или нет контекста", 99, true)
                            } else {
                                scope.launch(Dispatchers.Main) {
                                    try {
                                        RawTunEngine.start(rawCtx, ip, dnsCsv, mtu, rawTunSockName)
                                        markConnectionPipelineCompleted(ConnectionStep.RAW)
                                        finishConnectionPipeline()
                                        stats.value = "RAW $ip"
                                    } catch (e: Exception) {
                                        failConnectionPipeline(ConnectionStep.RAW)
                                        val msg = "Ошибка запуска raw-VPN: ${e.readableMessage()}"
                                        updateLog("rawtun_start_error", msg, 99, true)
                                        lastFatalError.value = "Не удалось запустить VPN."
                                    }
                                }
                            }
                        } else if (line.contains("║")) {
                            val content = line.replace("║", "").trim()
                            if (content.isNotEmpty()) {
                                rawConfigBuilder.appendLine(content)
                            }
                        }
                        return@forEachLine
                    } else if (lineTrim.contains("[SOCKS] listening")) {
                        val isRaw = currentParams?.isRawTunMode == true
                        updateLog(
                            "socks_ready",
                            "[SOCKS] listening ${currentParams?.socksListenAddress ?: lineTrim.substringAfter("listening").trim()}",
                            1,
                            false
                        )
                        // Raw использует тот же локальный Go-listener (userspace WG/
                        // SOCKS-обвязка), что и настоящий SOCKS5-режим, но это не
                        // финальный шаг для Raw — дальше идёт RAW-конфиг (см. блок
                        // collectingRawConfig выше), поэтому здесь его не завершаем.
                        if (!isRaw) {
                            markConnectionPipelineCompleted(ConnectionStep.SOCKS)
                            finishConnectionPipeline()
                        }
                        stats.value = if (isRaw) {
                            "Ожидание данных..."
                        } else {
                            currentParams?.socksListenAddress?.let { "SOCKS $it" } ?: "SOCKS активен"
                        }
                        return@forEachLine
                    } else if (!expected && (lineTrim.contains("[SOCKS] Ошибка") || lineTrim.contains("[SOCKS] Сервер остановлен"))) {
                        failConnectionPipeline(transportPipelineStep())
                        updateLog("socks_error", lineTrim, 99, true)
                        return@forEachLine
                    } else if (collectingConfig) {
                        if (line.contains("╚")) {
                            collectingConfig = false
                            val configStr = configBuilder.toString().trim()
                            config.value = configStr

                            if (currentParams?.isSocksMode == true) {
                                // Userspace WG + SOCKS поднимает Go; Android VPN не трогаем.
                                updateLog("socks_wg_conf", "[SOCKS] Конфиг получен, ждём локальный прокси…", 1, false)
                            } else {
                                scope.launch(Dispatchers.Main) {
                                    try {
                                        val keepExisting = keepWireGuardOnNextConfig &&
                                            preservedWireGuardConfig == configStr &&
                                            wgHelper?.watchdogState() == WireGuardHelper.WatchdogState.UP
                                        keepWireGuardOnNextConfig = false
                                        preservedWireGuardConfig = null
                                        if (!keepExisting) {
                                            wgHelper?.startTunnel(configStr)
                                        } else {
                                            updateLog("network_wg_kept", "[VPN] WireGuard-интерфейс сохранён при перезапуске транспорта", 1, false)
                                        }
                                        markConnectionPipelineCompleted(ConnectionStep.VPN)
                                        finishConnectionPipeline()
                                    } catch (e: Exception) {
                                        failConnectionPipeline(ConnectionStep.VPN)
                                        val msg = "Ошибка запуска VPN: ${e.readableMessage()}"
                                        updateLog("vpn_start_error", msg, 99, true)
                                        lastFatalError.value = "Не удалось запустить VPN."
                                    }
                                }
                            }
                        } else if (line.contains("║")) {
                            val content = line.replace("║", "").trim()
                            if (content.isNotEmpty()) {
                                configBuilder.appendLine(content)
                            }
                        }
                        return@forEachLine
                    } else if (lineTrim.isNotEmpty() && !lineTrim.contains("ВОРКЕР") && !lineTrim.contains("ПИНГ") && !lineTrim.contains("Байт/сек")) {
                        // Если строка вообще ни подо что не подошла (например, panic или linker error)
                        // [RAW-DIAG] из go_client (см. rawDiagf в go_client/raw_diag.go) — в обычном
                        // (не подробном) режиме в UI-лог НЕ идут, только в logcat (см. ниже), иначе
                        // экран логов забивается десятками технических строк на каждое подключение.
                        // Реальный "немой зависон" всё равно будет виден: recvTunFD/readLoop таймауты
                        // в итоге приводят к isError-строкам (FATAL_AUTH, таймауты пайплайна и т.п.),
                        // которые показываются всегда независимо от режима.
                        val isRawDiag = lineTrim.contains("[RAW-DIAG")
                        if (isRawDiag) {
                            // go_client's stdout не идёт через android.util.Log сам по
                            // себе — без явного вызова здесь эти строки были бы видны
                            // только в UI-логе приложения, но не в реальном logcat,
                            // который тянет кнопка "Поделиться" на экране логов.
                            if (isError) android.util.Log.w("Go", lineTrim) else android.util.Log.i("Go", lineTrim)
                        }
                        if (isDetailedLogsEnabled || isError) {
                            updateLog("go_unhandled_${lineTrim.hashCode()}", "[Go] $lineTrim", 3, isError)
                        }
                    }
                }
            } catch (e: Exception) {
                if (isRetiring(readerGeneration)) {
                    com.wdtt.client.lite.RawLog.add(TRANSITION_PREFIX + "Процесс остановлен: ${e.message}")
                } else if (!transportRestartInProgress) {
                    updateLog("sys_error", "Процесс остановлен: ${e.message}", -1, true)
                }
            } finally {
                // Если процесс умер сам, ловим код выхода
                try {
                    val exitCode = observedProcess.exitValue()
                    com.wdtt.client.lite.RawLog.marker("клиент завершился, код $exitCode")
                    // Its local entrances into the tunnel closed with it.
                    com.wdtt.client.lite.ProfileStatusClient.tunnelReady = false
                    com.wdtt.client.lite.AppUpdate.tunnelReady = false
                    if (exitCode != 0) {
                        if (isRetiring(readerGeneration)) {
                            com.wdtt.client.lite.RawLog.add(TRANSITION_PREFIX + "Процесс завершился с кодом $exitCode")
                        } else if (!transportRestartInProgress) {
                            updateLog("sys_exit", "Процесс крашнулся с кодом $exitCode", 99, true)
                        }
                    }
                } catch (_: IllegalThreadStateException) {
                    if (!transportRestartInProgress) {
                        observedProcess.destroy()
                    }
                }
                if (process === observedProcess) {
                    process = null
                    interruptDiagnostics()
                    if (!transportRestartInProgress) {
                        markRunning(false)
                    }
                }
            }
        }
        readerJob = job
        job.invokeOnCompletion { retiringGenerations.remove(readerGeneration) }
    }

    private fun onDiagnosticsEvent(line: String) {
        val next = ConnectionDiagnostics.apply(diagnostics.value, line) ?: return
        diagnostics.value = next
        if (next.running || next.verdict == null) return
        // Сервер прямо ответил, что пароль не подходит, — воркеры будут
        // биться впустую. Останавливаемся с понятной причиной.
        if (next.isFatalPasswordVerdict && activeWorkers.value <= 0) {
            handleCriticalError("\uD83D\uDD12 ${next.verdict.title}. Воркеры остановлены.", sentence(next.verdict.title))
        }
    }

    private fun logDiagnosticsLine(line: String, expected: Boolean = false) {
        val text = line.removePrefix("[ДИАГ]").trim()
        val key = when {
            text.startsWith("═") -> "diag_head"
            text.startsWith("Итог:") -> "diag_result"
            else -> "diag_" + text.drop(2).substringBefore(':').trim().hashCode()
        }
        val isError = !expected && (
            text.startsWith("✗") ||
                (key == "diag_result" && diagnostics.value.verdict?.severity == DiagSeverity.ERROR)
        )
        updateLog(key, "[ДИАГ] $text", 3, isError)
    }

    /**
     * Запустить проверку соединения. Если Go-процесс работает — сразу (через
     * файл-триггер); если нет — вернёт false, и проверка стартует вместе со
     * следующим подключением.
     */
    fun requestDiagnostics(): Boolean {
        val proc = process
        val trigger = diagTriggerFile
        if (proc != null && proc.isAlive && trigger != null) {
            val ok = runCatching { trigger.writeText("1") }.isSuccess
            if (ok) diagnostics.value = diagnostics.value.copy(requested = true)
            return ok
        }
        pendingManualDiag = true
        diagnostics.value = DiagnosticsState(requested = true)
        return false
    }

    /** Go-процесс ушёл посреди проверки — события `end` уже не будет. */
    private fun interruptDiagnostics() {
        pendingManualDiag = false
        val d = diagnostics.value
        if (!d.running && !d.requested) return
        diagnostics.value = if (d.steps.isEmpty() && d.verdict == null) {
            DiagnosticsState()
        } else {
            d.copy(
                running = false,
                requested = false,
                finishedAtMs = System.currentTimeMillis(),
                steps = d.steps.map {
                    if (it.state == DiagStepState.RUNNING) it.copy(state = DiagStepState.SKIP, text = "прервано") else it
                },
            )
        }
    }

    fun dismissDiagnostics() {
        if (diagnostics.value.running) return
        pendingManualDiag = false
        diagnostics.value = DiagnosticsState()
    }

    /**
     * Stops the tunnel: [message] (with technical details) goes to the log, [shown] is what
     * the user sees, written by the interface text rules (a fact, no technical terms).
     */
    private fun handleCriticalError(message: String, shown: String) {
        com.wdtt.client.lite.RawLog.marker("приложение остановило туннель: $message")
        lastFatalError.value = shown
        updateLog("circuit_breaker", "[СТОП] $message", -1, true)
        stop()
    }

    /** A title as a sentence for the user: capital first letter, a full stop at the end. */
    private fun sentence(text: String): String {
        val t = text.trim().removePrefix("\uD83D\uDD12").trim()
        if (t.isEmpty()) return "Подключение остановлено."
        val cap = t.replaceFirstChar { it.uppercase() }
        return if (cap.last() in ".!?") cap else "$cap."
    }

    /**
     * VK Teams gave no access and nothing works yet: with the VK account signed in, this
     * connection goes on through the account's calls (the VPN stays up); the next one tries
     * VK Teams again. Without the account, or with streams already up, the engine keeps trying.
     */
    private fun fallBackToAccount() {
        val params = currentParams ?: return
        val context = lastContext?.get() ?: return
        if (SettingsStore.normalizeVkAuthMode(params.vkAuthMode) != SettingsStore.VK_AUTH_TEAMS) return
        val session = sessionGen.get()
        scope.launch {
            val signedIn = runCatching {
                withContext(Dispatchers.Main) { com.wdtt.client.vkauth.VkSession.hasSessionCookie() }
            }.getOrDefault(false)
            if (!signedIn || activeWorkers.value > 0) {
                com.wdtt.client.lite.RawLog.add("[VK Teams] доступ не получен, движок повторяет попытки")
                return@launch
            }
            if (!isCurrent(session)) return@launch
            com.wdtt.client.lite.RawLog.add("[VK Teams] доступ не получен — подключение через аккаунт VK")
            updateLog("vk_teams_fallback", "[VK Teams] Доступ не получен. Подключение через аккаунт VK…", 50, true)
            stopOnlyProcess()
            val problem = com.wdtt.client.lite.TunnelActions.prepareAccount(context)
            if (!isCurrent(session)) return@launch
            if (problem != null) {
                handleCriticalError(
                    "VK Teams: доступ не получен; аккаунт VK: ${com.wdtt.client.lite.TunnelActions.problemText(problem)}",
                    "Не удалось подключиться через VK Teams и аккаунт VK.",
                )
                return@launch
            }
            val store = SettingsStore(context)
            val accountParams = params.copy(
                vkAuthMode = SettingsStore.VK_AUTH_ACCOUNT,
                vkHashes = store.vkHashes.first(),
                secondaryVkHash = "",
                workersPerHash = store.workersPerHash.first(),
            )
            if (!isCurrent(session)) return@launch
            activeHashIndex = 0
            start(context, accountParams, isSwitching = true, session = session)
        }
    }

    private fun handleHashError() {
        val params = currentParams ?: return
        val context = lastContext?.get() ?: return
        val session = sessionGen.get()

        currentHashErrorCount = 0
        forceRegenerateUA = true // Перегенерируем UA при следующих ошибках

        if (params.secondaryVkHash.isNotEmpty() && activeHashIndex == 0) {
            updateLog("hash_switch", "Основной хеш мертв. Переключение на запасной...", 50, true)
            activeHashIndex = 1
            stopOnlyProcess()
            start(context, params, isSwitching = true, session = session)
        } else {
            val msg = if (activeHashIndex == 1) "Запасной хеш тоже мертв. Отключение." else "Хеш умер, запасного нет. Отключение."
            recreateCallLinkOrStop(context, params, msg)
        }
    }

    /**
     * «Пересоздавать ссылку на звонок» (on by default, needs the VK account): the dead link
     * is replaced by a new call and the engine starts again on it, the VPN staying up.
     * Once in 10 minutes at most, so a new link that dies at once does not go round.
     * Otherwise, or when VK does not give a new call, the connection stops as before.
     */
    private fun recreateCallLinkOrStop(context: Context, params: TunnelParams, msg: String) {
        val notice = "Ссылка на звонок VK не работает. Подключение остановлено."
        val now = System.currentTimeMillis()
        if (now - callLinkRecreatedAtMs < 10 * 60_000L) {
            handleCriticalError(msg, notice)
            return
        }
        val session = sessionGen.get()
        scope.launch {
            // With the VK account the app keeps its calls itself: a call gone is always
            // replaced. With a call link it is the switch «Пересоздавать ссылку на звонок».
            val accountMode = !params.vkAuthMode.equals("anonymous", ignoreCase = true)
            val on = accountMode || runCatching { com.wdtt.client.lite.LiteSettings(context).recreateCallLink.first() }.getOrDefault(false)
            val signedIn = on && runCatching {
                withContext(Dispatchers.Main) { com.wdtt.client.vkauth.VkSession.hasSessionCookie() }
            }.getOrDefault(false)
            if (!isCurrent(session)) return@launch
            if (!signedIn) {
                handleCriticalError(msg, notice)
                return@launch
            }
            callLinkRecreatedAtMs = System.currentTimeMillis()
            com.wdtt.client.lite.RawLog.add("[VK] ссылка на звонок недействительна — создаётся новая")
            updateLog("call_link_recreate", "Ссылка на звонок недействительна. Создаётся новая…", 50, true)
            stopOnlyProcess()
            val made = com.wdtt.client.lite.TunnelActions.recreateDeadCallLink(context)
            val hashes = runCatching { SettingsStore(context).vkHashes.first() }.getOrDefault("")
            if (!isCurrent(session)) return@launch
            if (made.isFailure || hashes.isBlank()) {
                handleCriticalError("$msg Новая ссылка не создана.", "Ссылка на звонок VK не работает, новая ссылка не создана. Подключение остановлено.")
                return@launch
            }
            com.wdtt.client.lite.RawLog.add("[VK] новая ссылка на звонок создана, подключение повторяется")
            activeHashIndex = 0
            start(context, params.copy(vkHashes = hashes, secondaryVkHash = ""), isSwitching = true, session = session)
        }
    }

    // ==================== WATCHDOG ====================
    // Проверяет, жив ли Go-процесс. Если умер — перезапускает.
    // Если процесс жив, но 0 воркеров уже 30 сек — тоже перезапуск (зомби).
    private fun startWatchdog(context: Context, params: TunnelParams) {
        watchdogJob?.cancel()
        watchdogJob = scope.launch {
            var zeroWorkersSince = 0L
            // Since when the streams are alive without a break (0 — not alive now).
            var aliveSince = 0L
            delay(10_000) // Даём 10 сек на старт
            while (isActive && running.value) {
                val proc = process
                if (proc == null || !proc.isAlive) {
                    // Go-процесс мёртв! применяем экспоненциальный бэкофф перед перезапуском
                    val backoffMs = min(maxRestartBackoffSec * 1000L, (1000.0 * 2.0.pow(restartAttempts.toDouble())).toLong())
                    updateLog("watchdog", "⚠ Процесс упал. Перезапуск... (попытка ${restartAttempts + 1}, задержка ${backoffMs / 1000}s)", 50, true)
                    activeWorkers.value = 0
                    forceRegenerateUA = true
                    delay(backoffMs)
                    if (running.value) {
                        restartAttempts = (restartAttempts + 1).coerceAtMost(6)
                        if (takeRecoveryAttempt(context, "процесс упал")) reconnectAll("процесс упал")
                    }
                    return@launch // startWatchdog будет перезапущен из start()
                }

                // Детекция зомби: процесс жив, но 0 воркеров
                val workers = activeWorkers.value
                if (workers <= 0) {
                    aliveSince = 0L
                    // Пока движок выжидает ограничение VK, отсутствие потоков ожидаемо.
                    if (zeroWorkersSince == 0L || vkWait.value) {
                        zeroWorkersSince = System.currentTimeMillis()
                    } else if (
                        wrapAuthTimeoutCount >= 3 &&
                        processStartedAtMs > 0L &&
                        System.currentTimeMillis() - processStartedAtMs > 30_000 &&
                        lastActiveAtMs == 0L &&
                        !ManlCaptchaWebViewManager.isCaptchaPending
                    ) {
                        // Если проверка соединения уже назвала причину — говорим её,
                        // а не гадаем про пароль.
                        val diagVerdict = diagnostics.value.verdict
                        val known = diagVerdict != null && diagVerdict.severity != DiagSeverity.OK
                        val reason = if (known) {
                            "${diagVerdict!!.title}. Воркеры остановлены."
                        } else {
                            "\uD83D\uDD12 Неверный пароль подключения или несовместимый WRAP. Воркеры остановлены."
                        }
                        handleCriticalError(
                            reason,
                            if (known) sentence(diagVerdict!!.title) else "Неверный пароль подключения.",
                        )
                        return@launch
                    } else if (
                        System.currentTimeMillis() - zeroWorkersSince > EngineSignals.zombieRestartDelayMs(zombieRestarts) &&
                        !EngineSignals.zombieSuppressed(engineRecoveryState, engineRecoverySinceMs, System.currentTimeMillis()) &&
                        !ManlCaptchaWebViewManager.isCaptchaPending
                    ) {
                        val waitedSec = EngineSignals.zombieRestartDelayMs(zombieRestarts) / 1000
                        zombieRestarts = (zombieRestarts + 1).coerceAtMost(10)
                        updateLog("watchdog", "⚠ Нет активных потоков ${waitedSec} с. Перезапуск (${zombieRestarts}-й подряд)...", 50, true)
                        forceRegenerateUA = true
                        if (takeRecoveryAttempt(context, "зомби-процесс")) reconnectAll("зомби-процесс")
                        return@launch
                    }
                } else {
                    zeroWorkersSince = 0L
                    zombieRestarts = 0
                    // Успешная активность — сбрасываем счётчик попыток рестарта
                    restartAttempts = 0
                    // A recovery counts as a success once the streams have lived a minute.
                    val now = System.currentTimeMillis()
                    aliveSince = ReconnectPolicy.aliveSince(aliveSince, now, lastStatsReceivedAtMs)
                    if (aliveSince > 0L && ReconnectPolicy.recovered(now - aliveSince)) recoveryCounter.reset()
                    if (
                        processStartedAtMs > 0L &&
                        now - processStartedAtMs > HEALTH_CHECK_GRACE_MS &&
                        lastStatsReceivedAtMs > 0L &&
                        now - lastStatsReceivedAtMs > STALE_STATS_MS &&
                        !ManlCaptchaWebViewManager.isCaptchaPending
                    ) {
                        updateLog(
                            "health_stale",
                            "⚠ Нет статистики от воркеров ${STALE_STATS_MS / 1000}с — переподключение...",
                            50,
                            true
                        )
                        if (takeRecoveryAttempt(context, "зависшее соединение")) reconnectAll("зависшее соединение")
                        return@launch
                    }

                }

                // Раз в час — итог сессии в журнал: долгую сессию видно и без отключения.
                val nowMs = System.currentTimeMillis()
                if (metrics.active && nowMs - lastSummaryAtMs > 3_600_000L) {
                    lastSummaryAtMs = nowMs
                    logMetrics(metrics.summary())
                }
                delay(5_000)
            }
        }
    }

    fun restartTransport(reason: String = "смена сети", force: Boolean = false) {
        reconnectAll(reason, force = force, preserveVpn = true)
    }

    fun isRawTunModeActive(): Boolean = currentParams?.isRawTunMode == true

    fun hasRecentTransportActivity(maxAgeMs: Long = 25_000L): Boolean {
        val now = System.currentTimeMillis()
        return running.value &&
            activeWorkers.value > 0 &&
            lastStatsReceivedAtMs > 0L &&
            now - lastStatsReceivedAtMs <= maxAgeMs
    }

    fun hasDownlinkTrafficSince(sinceMs: Long): Boolean = lastDownlinkChangedAtMs >= sinceMs

    fun hasHealthyRestartSince(sinceMs: Long, unansweredGraceMs: Long = 10_000L): Boolean {
        val now = System.currentTimeMillis()
        val transportReady = running.value &&
            activeWorkers.value > 0 &&
            lastActiveAtMs >= sinceMs &&
            lastStatsReceivedAtMs >= sinceMs
        if (!transportReady) return false
        val unansweredTraffic = lastUplinkChangedAtMs >= sinceMs &&
            lastDownlinkChangedAtMs < lastUplinkChangedAtMs &&
            now - lastUplinkChangedAtMs >= unansweredGraceMs
        return !unansweredTraffic
    }

    fun reconnectAll(reason: String, force: Boolean = false, preserveVpn: Boolean = false) {
        val params = currentParams ?: return
        val context = lastContext?.get() ?: return
        val session = sessionGen.get()

        scope.launch {
            reconnectMutex.withLock {
                // Queued behind another restart: the user may have disconnected, or the
                // network may have gone again (pause()) — then there is nothing to restart.
                if (!isCurrent(session) || currentParams !== params) return@launch
                if (waitingNetwork) {
                    runCatching {
                        com.wdtt.client.lite.RawLog.add("[Восстановление] перезапуск ($reason) пропущен: ожидание сети")
                    }
                    return@launch
                }
                val now = System.currentTimeMillis()
                if (!force && now - lastReconnectAtMs < MIN_RECONNECT_INTERVAL_MS) {
                    updateLog("reconnect_skip", "Переподключение уже выполняется…", 50, false)
                    return@launch
                }
                lastReconnectAtMs = now
                metrics.reconnect(reason)

                isReconnecting.value = true
                trackConnection()
                transportRestartInProgress = true
                preserveVpnDuringReconnect = preserveVpn
                updateLog("reconnect", "🔄 Переподключение ($reason)...", 50, false)
                // The raw journal is what users send: the reason must be in it, otherwise
                // a restart looks like the connection dropped on its own.
                runCatching {
                    com.wdtt.client.lite.RawLog.marker(
                        "приложение перезапускает подключение: $reason" + if (preserveVpn) ", VPN сохраняется" else ""
                    )
                }
                try {
                    val previousWireGuardConfig = config.value?.trim()
                    keepWireGuardOnNextConfig = false
                    preservedWireGuardConfig = null
                    withContext(Dispatchers.IO) {
                        if (!isCurrent(session)) return@withContext
                        ensureTransportStopped(params.port)
                        if (params.isRawTunMode) {
                            if (preserveVpn) {
                                RawTunEngine.prepareForTransportRestart()
                            } else {
                                RawTunEngine.prepareForReconnect()
                            }
                        } else if (!params.isSocksMode) {
                            if (preserveVpn) {
                                keepWireGuardOnNextConfig = true
                                preservedWireGuardConfig = previousWireGuardConfig
                            } else {
                                keepWireGuardOnNextConfig = false
                                preservedWireGuardConfig = null
                                wgHelper?.stopTunnel()
                            }
                        }
                    }
                    if (!isCurrent(session)) return@withLock
                    activeWorkers.value = 0
                    processStartedAtMs = 0L
                    lastActiveAtMs = 0L
                    lastStatsReceivedAtMs = 0L
                    resetTransportTrafficHealth()
                    markRunning(false)
                    config.value = null
                    start(context, params, isSwitching = true, session = session)
                    startJob?.join()
                    if (currentParams == null || process == null) return@withLock
                    if (params.isRawTunMode) {
                        awaitRawTunReady()
                    } else if (!params.isSocksMode) {
                        awaitWireGuardReady()
                    }
                } catch (e: CancellationException) {
                    transportRestartInProgress = false
                    throw e
                } catch (e: Exception) {
                    handleSwitchingStartFailed(e.message ?: e::class.java.simpleName, session)
                } finally {
                    preserveVpnDuringReconnect = false
                    transportRestartInProgress = false
                    isReconnecting.value = false
                    trackConnection()
                }
            }
        }
    }

    fun pause() {
        if (!running.value) return
        killProcess() // Не ставим running=false, чтоб сервис не умер
        restartGate.pause()
        activeWorkers.value = 0
    }

    fun resume() {
        // Cleared here, not at the next successful launch: if that launch fails (DNS right
        // after a call), the retries must not take the connection for still waiting.
        restartGate.clear()
        restartTransport("сеть появилась", force = true)
    }

    /**
     * The network is back: called only after the service has a validated underlying network
     * and is not paused. Clears the wait before the limited transport restart.
     */
    suspend fun resumeAfterNetworkReturn(reason: String) {
        restartGate.clear()
        restartTransportLimited(reason)
    }

    /** The service has a validated network while the tunnel is running: allow a restart. */
    fun networkConfirmed() {
        restartGate.networkConfirmed(running.value)
    }

    private fun resetTransportTrafficHealth() {
        lastUplinkMb = 0.0
        lastDownlinkMb = 0.0
        lastUplinkChangedAtMs = 0L
        lastDownlinkChangedAtMs = 0L
    }

    private suspend fun awaitRawTunReady(timeoutMs: Long = 20_000L) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (RawTunEngine.running) return
            val proc = process
            if (proc == null || !proc.isAlive) {
                error("RAW: go_client завершился до подъёма TUN")
            }
            delay(100)
        }
        error("RAW TUN не поднялся за ${timeoutMs / 1000} с")
    }

    private suspend fun awaitWireGuardReady(timeoutMs: Long = 20_000L) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            when (wgHelper?.watchdogState()) {
                WireGuardHelper.WatchdogState.UP,
                WireGuardHelper.WatchdogState.DISABLED_BY_EMPTY_WHITELIST -> return
                else -> Unit
            }
            val proc = process
            if (proc == null || !proc.isAlive) {
                error("WireGuard: go_client завершился до подъёма VPN")
            }
            delay(100)
        }
        error("WireGuard VPN не поднялся за ${timeoutMs / 1000} с")
    }

    // Убивает процесс без изменения running
    private fun killProcess() {
        retireCurrentGeneration()
        watchdogJob?.cancel()
        readerJob?.cancel()
        stopGoProcessGracefully()
    }

    private fun stopGoProcessGracefully() {
        val proc = synchronized(processLock) { process.also { process = null } }
        stopGoProcess(proc)
    }

    private fun stopGoProcess(proc: Process?) {
        if (proc == null) return
        try {
            proc.outputStream.write("STOP\n".toByteArray(Charsets.UTF_8))
            proc.outputStream.flush()
        } catch (_: Exception) {
        }
        try {
            proc.waitFor(400, TimeUnit.MILLISECONDS)
        } catch (_: Exception) {
        }
        if (proc.isAlive) {
            try {
                proc.destroy()
            } catch (_: Exception) {
            }
            try {
                proc.waitFor(800, TimeUnit.MILLISECONDS)
            } catch (_: Exception) {
            }
        }
        if (proc.isAlive) {
            try {
                proc.destroyForcibly()
            } catch (_: Exception) {
            }
            try {
                proc.waitFor(1500, TimeUnit.MILLISECONDS)
            } catch (_: Exception) {
            }
        }
    }

    private fun canBindUdpPort(port: Int): Boolean {
        return try {
            DatagramSocket(null).use { socket ->
                socket.reuseAddress = true
                socket.bind(InetSocketAddress("127.0.0.1", port))
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    private suspend fun waitForUdpPortFree(port: Int, timeoutMs: Long = 6000L) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (canBindUdpPort(port)) return
            delay(100)
        }
        updateLog(
            "port_wait_warn",
            "Порт $port занят дольше обычного, пробуем запуск…",
            50,
            true
        )
    }

    private suspend fun ensureTransportStopped(port: Int) {
        killProcess()
        waitForUdpPortFree(port)
    }

    private fun saveRemainingTraffic() {
        val id = activeProfileId
        val total = lastSessionTrafficMb
        val saved = lastSavedTrafficMb
        val diff = total - saved
        val context = lastContext?.get()
        if (id.isNotEmpty() && diff > 0.0 && context != null) {
            val appContext = context.applicationContext
            scope.launch {
                try {
                    ProfilesStore(appContext).incrementProfileTraffic(id, diff)
                } catch (_: Exception) {}
            }
        }
        activeProfileId = ""
        lastSavedTrafficMb = 0.0
        lastSessionTrafficMb = 0.0
    }

    private fun stopOnlyProcess() {
        saveRemainingTraffic()
        killProcess()
        markRunning(false)
        isConnecting.value = false
        trackConnection()
    }

    private fun log(message: String) {
        updateLog("internal_${message.hashCode()}", message, 50, false)
    }

    fun stop(force: Boolean = false) {
        if (!force && isConnecting.value && !running.value) {
            val age = System.currentTimeMillis() - connectingStartedAtMs
            if (age in 0 until CONNECT_STOP_GRACE_MS) {
                android.util.Log.w("WDTT", "Ignoring STOP during connect grace (${age}ms)")
                return
            }
        }
        saveRemainingTraffic()
        retireCurrentGeneration()
        val procSnapshot = synchronized(processLock) {
            sessionGen.incrementAndGet()
            process.also { process = null }
        }
        restartGate.clear()
        startJob?.cancel()
        startJob = null
        try {
            VkAuthWebViewManager.notifyCancelled()
        } catch (_: Exception) {
        }
        // Мгновенно отражаем "выключено" в UI — кнопка не должна казаться
        // зависшей, пока где-то внутри backend.setState()/RawTunEngine.stop()
        // или stopGoProcessGracefully() (до 2.7с синхронных waitFor на
        // SIGTERM/SIGKILL, если Go-процесс не отвечает на STOP) идёт
        // медленный (или подвисший) системный вызов. Реальный teardown уходит
        // в фоновую корутину (stopJob); следующий start() дожидается именно
        // stopJob, а не блокирует вызывающий (обычно главный) поток.
        watchdogJob?.cancel()
        softRetryJob?.cancel()
        softRetryStep = 0
        readerJob?.cancel()
        resetVkWait()
        metrics.stop()?.let { logMetrics(it) }
        markRunning(false)
        isConnecting.value = false
        trackConnection()
        activeWorkers.value = 0
        interruptDiagnostics()
        // При ошибке шага оставляем схему с крестиком; иначе прячем.
        if (connectionPipeline.value.failed == null) {
            hideConnectionPipeline()
        } else {
            cancelPipelineStepTimeout()
        }
        ManlCaptchaWebViewManager.cancelCaptcha()

        val paramsSnapshot = currentParams
        val wgHelperSnapshot = wgHelper
        currentParams = null
        // One teardown after another: an earlier one finishing late would otherwise
        // stop the VPN of a connection started after the later stop().
        val previousStop = stopJob
        stopJob = scope.launch(Dispatchers.IO) {
            previousStop?.join()
            runCatching { stopGoProcess(procSnapshot) }
            if (paramsSnapshot?.isRawTunMode == true) {
                val ctx = lastContext?.get()
                if (ctx != null) {
                    runCatching { RawTunEngine.stop(ctx) }
                }
            }
            runCatching { wgHelperSnapshot?.stopTunnel() }
        }
    }

    /** Режим работающего туннеля (vpn / rawtun / socks) или null, если туннеля нет. */
    fun currentConnectionMode(): String? =
        currentParams?.connectionMode?.let { SettingsStore.normalizeConnectionMode(it) }

    fun reloadWireGuard() {
        if (running.value && currentParams?.isSocksMode != true) {
            scope.launch {
                wgHelper?.reloadTunnel()
            }
        }
    }

    // ==================== CAPTCHA SOLVER (WebView Mode) ====================

    /**
     * Вызывается при получении CAPTCHA_SOLVE от Go-процесса.
     * auto: одна короткая скрытая попытка для Go-оркестратора.
     * manual: сразу видимый WebView.
     * selected: старое поведение из UI, когда пользователь сам выбрал режим.
     * Результат ВСЕГДА отправляется обратно в Go через writeCaptchaResult.
     */
    private suspend fun handleCaptchaSolve(requestMode: String, redirectUri: String, sessionToken: String) {
        val ctx = lastContext?.get() ?: run {
            writeCaptchaResult("error:context is null")
            return
        }
        val mode = requestMode.lowercase()

        try {
            if (mode == "manual") {
                VkWebViewCookies.clearCaptchaCookies()
            }
            val token = when (mode) {
                "auto" -> solveSingleAutoWebViewCaptcha(redirectUri, sessionToken)
                "manual" -> {
                    updateLog("captcha_wv_step_1", "[КАПЧА WBV] Создание ручного WebView...", 5, false)
                    ManlCaptchaWebViewManager.solveCaptchaAsync(ctx, redirectUri, sessionToken)
                }
                else -> {
                    if (currentCaptchaSolveMethod == "auto") {
                        solveAutoWebViewCaptcha(ctx, redirectUri, sessionToken)
                    } else {
                        updateLog("captcha_wv_step_1", "[КАПЧА WBV] Создание ручного WebView...", 5, false)
                        ManlCaptchaWebViewManager.solveCaptchaAsync(ctx, redirectUri, sessionToken)
                    }
                }
            }
            updateLog("captcha_wv_step_4", "[КАПЧА WBV] Капча решена ✓", 5, false)
            writeCaptchaResult(token)
        } catch (e: IllegalStateException) {
            val errorMsg = e.message ?: "WV state error"
            updateLog("captcha_wv_err", "[КАПЧА WBV] $errorMsg", 5, true)
            writeCaptchaResult("error:$errorMsg")
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            updateLog("captcha_wv_err", "[КАПЧА WBV] Таймаут WebView", 5, true)
            writeCaptchaResult("error:timeout")
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            updateLog("captcha_wv_err", "[КАПЧА WBV] Отменено", 5, true)
            writeCaptchaResult("error:cancelled")
        } catch (e: Exception) {
            val errorMsg = e.message ?: "${e::class.simpleName}"
            if (errorMsg != "tunnel stopped") {
                updateLog("captcha_wv_err", "[КАПЧА WBV] Ошибка — $errorMsg", 5, true)
            }
            writeCaptchaResult("error:$errorMsg")
        }

        // WebView уничтожен в finally блоке соответствующего менеджера.
        updateLog("captcha_wv_step_6", "[КАПЧА WBV] WebView уничтожен", 5, false)
    }

    private suspend fun solveSingleAutoWebViewCaptcha(
        redirectUri: String,
        sessionToken: String
    ): String {
        updateLog("captcha_wv_step_1", "[КАПЧА WBV] Авто WebView попытка 10с...", 5, false)
        return CaptchaWebViewManager.solveCaptchaAsync(redirectUri, sessionToken) { step ->
            updateLog("captcha_wv_auto_step", "[КАПЧА WBV] $step", 5, false)
        }
    }

    private suspend fun solveAutoWebViewCaptcha(
        ctx: Context,
        redirectUri: String,
        sessionToken: String
    ): String {
        for (attempt in 1..2) {
            updateLog("captcha_wv_step_1", "[КАПЧА WBV] Авто WebView попытка $attempt/2...", 5, false)
            try {
                return CaptchaWebViewManager.solveCaptchaAsync(redirectUri, sessionToken) { step ->
                    updateLog("captcha_wv_auto_step", "[КАПЧА WBV] $step", 5, false)
                }
            } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
                updateLog("captcha_wv_timeout_$attempt", "[КАПЧА WBV] Авто таймаут 10с ($attempt/2)", 5, attempt == 2)
                if (attempt == 2) {
                    updateLog("captcha_wv_fallback", "[КАПЧА WBV] 2 таймаута авто, открыт ручной WebView", 5, false)
                    return ManlCaptchaWebViewManager.solveCaptchaAsync(ctx, redirectUri, sessionToken)
                }
            } catch (e: IllegalStateException) {
                if (e.message == CaptchaWebViewManager.ERROR_SLIDER_DETECTED) {
                    updateLog("captcha_wv_fallback", "[КАПЧА WBV] Обнаружен слайдер, открыт ручной WebView", 5, false)
                    return ManlCaptchaWebViewManager.solveCaptchaAsync(ctx, redirectUri, sessionToken)
                }
                throw e
            }
        }
        return ManlCaptchaWebViewManager.solveCaptchaAsync(ctx, redirectUri, sessionToken)
    }

    /**
     * Записывает результат решения капчи в stdin Go-процесса.
     */
    private fun writeCaptchaResult(result: String) {
        if (!writeGoCommand("CAPTCHA_RESULT|$result")) {
            updateLog("captcha_write_err", "[КАПЧА] Ошибка записи в процесс", 200, true)
        }
    }

    /** Одна строка-команда в stdin Go-процесса. false — процесса нет или запись не удалась. */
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

    private fun writeGoCommand(command: String): Boolean {
        val proc = process
        if (proc == null || !proc.isAlive) return false
        return synchronized(goStdinLock) {
            runCatching {
                proc.outputStream.write("$command\n".toByteArray(Charsets.UTF_8))
                proc.outputStream.flush()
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

    private suspend fun handleVkAuthRequired(hash: String) {
        val ctx = lastContext?.get()
        if (ctx == null) {
            writeTurnCredsError()
            return
        }
        updateLog("vk_auth_refresh", "[VK Auth] Обновление TURN для ${hash.take(8)}…", 5, false)
        try {
            val result = VkAuthWebViewManager.authenticate(ctx, hash)
            val creds = result.getOrElse {
                writeTurnCredsError()
                updateLog("vk_auth_refresh_fail", "[VK Auth] Ошибка: ${it.message}", 99, true)
                return
            }
            writeTurnCreds(hash, creds)
            updateLog("vk_auth_refresh_ok", "[VK Auth] TURN обновлены", 5, false)
        } catch (e: Exception) {
            writeTurnCredsError()
            updateLog("vk_auth_refresh_fail", "VK auth: ${e.message}", 99, true)
        }
    }

    private fun writeTurnCreds(hash: String, creds: VkTurnCreds) {
        val proc = process
        if (proc == null || !proc.isAlive) return
        try {
            val line = VkAuthWebViewManager.encodeTurnCredsPayload(hash, creds)
            proc.outputStream.write(line.toByteArray(Charsets.UTF_8))
            proc.outputStream.flush()
        } catch (e: Exception) {
            updateLog("vk_auth_write_err", "Ошибка записи TURN: ${e.message}", 200, true)
        }
    }

    private fun writeTurnCredsError() {
        val proc = process
        if (proc == null || !proc.isAlive) return
        try {
            proc.outputStream.write("TURN_CREDS|error:cancelled\n".toByteArray(Charsets.UTF_8))
            proc.outputStream.flush()
        } catch (_: Exception) {
        }
    }

    fun clearLogs() {
        logs.value = emptyList()
        activeWorkers.value = 0
    }

    fun startCooldown(seconds: Int) {
        cooldownJob?.cancel()
        cooldownSeconds.value = seconds
        cooldownJob = scope.launch(Dispatchers.Main) {
            while (cooldownSeconds.value > 0) {
                delay(1000)
                cooldownSeconds.update { it - 1 }
            }
        }
    }

    private fun Throwable.readableMessage(): String {
        val text = message ?: localizedMessage
        return if (text.isNullOrBlank()) this::class.java.simpleName else "${this::class.java.simpleName}: $text"
    }

    private fun resetConnectionPipeline() {
        pipelineHideJob?.cancel()
        pipelineHideJob = null
        cancelPipelineStepTimeout()
        if (!isConnectionPipelineEnabled) {
            connectionPipeline.value = ConnectionPipelineState()
            return
        }
        connectionPipeline.value = ConnectionPipelineState(
            current = ConnectionStep.DNS,
            completed = emptySet(),
            visible = true,
            transportKind = when {
                currentParams?.isRawTunMode == true -> ConnectionTransportKind.RAW
                currentParams?.isSocksMode == true -> ConnectionTransportKind.SOCKS
                else -> ConnectionTransportKind.VPN
            },
            // Raw и Direct(noDtls) идут напрямую RTP-obfs AEAD, без DTLS —
            // шаг DTLS в схеме имеет смысл показывать только для
            // классического VPN-режима.
            dtlsUsed = currentParams?.let { !it.noDtls && !it.isRawTunMode } ?: true,
        )
        armPipelineStepTimeout(ConnectionStep.DNS)
    }

    private fun transportPipelineStep(): ConnectionStep = when {
        currentParams?.isRawTunMode == true -> ConnectionStep.RAW
        currentParams?.isSocksMode == true -> ConnectionStep.SOCKS
        else -> ConnectionStep.VPN
    }

    fun isSocksModeActive(): Boolean = currentParams?.isSocksMode == true

    fun activeSocksListenAddress(): String? =
        currentParams?.takeIf { it.isSocksMode && !it.isRawTunMode }?.socksListenAddress

    /**
     * Сводка текущего режима/настроек подключения без секретов (пароли, VK-
     * хеши, adminPassword и т.п. намеренно не включены) — для кнопки
     * "Поделиться" на экране логов. peer — это адрес сервера, не секрет.
     */
    fun connectionDiagnosticsSummary(): String {
        val p = currentParams ?: return "Нет активного/последнего подключения"
        val mode = when {
            p.isRawTunMode -> "Raw"
            p.isSocksMode -> "SOCKS5"
            else -> "VPN (WireGuard)"
        }
        return buildString {
            appendLine("Режим: $mode")
            appendLine("Сервер (peer): ${p.peer}")
            appendLine("Протокол: ${p.protocol}")
            appendLine("Воркеров на хеш: ${p.workersPerHash}")
            appendLine("Маскировка: ${p.obfsMode}")
            appendLine("VK auth: ${p.vkAuthMode} (${p.vkAnonPath})")
            appendLine("Captcha: ${p.captchaMode}/${p.captchaSolveMethod}")
            appendLine("DNS: ${p.goDnsArg}")
            appendLine("Без DTLS: ${p.noDtls}")
            appendLine("TURN-транспорт: ${p.turnTransport}")
            appendLine("Свои TURN-адреса: ${p.turnHosts.ifBlank { "нет" }}")
            append("Подробные логи: ${p.detailedLogs}")
        }
    }

    private fun hideConnectionPipeline() {
        pipelineHideJob?.cancel()
        pipelineHideJob = null
        cancelPipelineStepTimeout()
        connectionPipeline.value = ConnectionPipelineState()
    }

    private fun scheduleHideConnectionPipeline() {
        pipelineHideJob?.cancel()
        pipelineHideJob = scope.launch {
            delay(PIPELINE_HIDE_AFTER_SUCCESS_MS)
            val state = connectionPipeline.value
            if (state.visible && state.failed == null && state.current == ConnectionStep.DONE) {
                connectionPipeline.value = ConnectionPipelineState()
            }
        }
    }

    private fun cancelPipelineStepTimeout() {
        pipelineStepTimeoutJob?.cancel()
        pipelineStepTimeoutJob = null
    }

    private fun isAccountVkAuthActive(): Boolean =
        SettingsStore.normalizeVkAuthMode(currentParams?.vkAuthMode) == SettingsStore.VK_AUTH_ACCOUNT

    private fun pipelineTimeoutFor(step: ConnectionStep): Long = when (step) {
        ConnectionStep.VK -> PIPELINE_VK_STEP_TIMEOUT_MS
        ConnectionStep.RAW -> PIPELINE_RAW_STEP_TIMEOUT_MS
        else -> PIPELINE_STEP_TIMEOUT_MS
    }

    private fun armPipelineStepTimeout(step: ConnectionStep?) {
        cancelPipelineStepTimeout()
        if (step == null || step == ConnectionStep.DONE) return
        // Много потоков поднимаются постепенно; капча / вход по аккаунту VK ждут пользователя.
        if (step == ConnectionStep.WORKERS || step == ConnectionStep.CAPTCHA) return
        // Движок выжидает ограничение VK и повторит сам (VK_WAIT).
        if (vkWait.value) return
        if (step == ConnectionStep.VK && isAccountVkAuthActive()) return

        val timeoutMs = pipelineTimeoutFor(step)
        pipelineStepTimeoutJob = scope.launch {
            delay(timeoutMs)
            val state = connectionPipeline.value
            if (!state.visible || state.failed != null || state.current != step) return@launch
            onPipelineStepTimeout(step, timeoutMs)
        }
    }

    private fun onPipelineStepTimeout(step: ConnectionStep, timeoutMs: Long = pipelineTimeoutFor(step)) {
        cancelPipelineStepTimeout()
        pipelineHideJob?.cancel()
        pipelineHideJob = null
        connectionPipeline.update { state ->
            if (!state.visible) {
                state
            } else {
                state.copy(failed = step, timedOut = true, current = step, timeoutSec = (timeoutMs / 1000L).toInt())
            }
        }
        updateLog(
            "pipeline_timeout",
            "[СХЕМА] Шаг «${step.label}» не завершился за ${timeoutMs / 1000} с — подключение остановлено",
            99,
            true
        )
        startJob?.cancel()
        startJob = null
        if (running.value || process != null) {
            stopRawTunIfNeeded()
            scope.launch(Dispatchers.Main) {
                wgHelper?.stopTunnel()
            }
            killProcess()
            markRunning(false)
            isConnecting.value = false
            trackConnection()
            activeWorkers.value = 0
            currentParams = null
            runCatching { ManlCaptchaWebViewManager.cancelCaptcha() }
        } else {
            finishConnectingFailed()
        }
    }

    private fun setConnectionPipelineCurrent(step: ConnectionStep) {
        connectionPipeline.update { state ->
            if (!state.visible) state else state.copy(current = step, failed = null, timedOut = false)
        }
        armPipelineStepTimeout(step)
    }

    private fun markConnectionPipelineCompleted(step: ConnectionStep) {
        connectionPipeline.update { state ->
            if (!state.visible) {
                state
            } else {
                state.copy(completed = state.completed + step, failed = null, timedOut = false)
            }
        }
    }

    private fun markConnectionPipelineCaptchaRequired() {
        connectionPipeline.update { state ->
            if (!state.visible) {
                state
            } else {
                state.copy(
                    captchaRequired = true,
                    current = ConnectionStep.CAPTCHA,
                    failed = null,
                    timedOut = false,
                )
            }
        }
        armPipelineStepTimeout(ConnectionStep.CAPTCHA)
    }

    private fun advanceConnectionPipeline(completed: ConnectionStep, next: ConnectionStep) {
        connectionPipeline.update { state ->
            if (!state.visible) {
                state
            } else {
                state.copy(
                    completed = state.completed + completed,
                    current = next,
                    failed = null,
                    timedOut = false,
                )
            }
        }
        armPipelineStepTimeout(next)
    }

    private fun failConnectionPipeline(step: ConnectionStep) {
        pipelineHideJob?.cancel()
        pipelineHideJob = null
        cancelPipelineStepTimeout()
        connectionPipeline.update { state ->
            if (!state.visible) state else state.copy(failed = step, timedOut = false)
        }
    }

    private fun finishConnectionPipeline() {
        metrics.ready()?.let { ms ->
            logMetrics("[МЕТРИКИ] Подключение за ${"%.1f".format(java.util.Locale.ROOT, ms / 1000.0).replace('.', ',')} с")
        }
        var shouldScheduleHide = false
        connectionPipeline.update { state ->
            if (!state.visible) {
                state
            } else if (state.current == ConnectionStep.DONE && state.failed == null) {
                state
            } else {
                shouldScheduleHide = true
                val doneSteps = state.stepsToShow().toSet() + ConnectionStep.DONE
                state.copy(
                    current = ConnectionStep.DONE,
                    completed = doneSteps,
                    failed = null,
                    timedOut = false,
                )
            }
        }
        cancelPipelineStepTimeout()
        if (shouldScheduleHide) {
            scheduleHideConnectionPipeline()
        }
    }

    private fun wrapHandshakeWaitMessage(count: Int): String =
        "[СЕТЬ] Подключение не подтверждено ($count)."

    private fun shortenWorkerError(line: String): String {
        val attempt = Regex("попытка\\s+(\\d+)", RegexOption.IGNORE_CASE)
            .find(line)?.groupValues?.getOrNull(1)
        val worker = Regex("#(\\d+)").find(line)?.groupValues?.getOrNull(1)
        val prefix = buildString {
            append("[ВОРКЕР")
            if (worker != null) append(" #$worker")
            append("] ")
        }
        val lower = line.lowercase()
        val core = when {
            lower.contains("wrap_auth_timeout") || lower.contains("dtls timeout") ->
                "WRAP/DTLS не подтверждён"
            lower.contains("context canceled") ->
                "DTLS handshake прерван"
            lower.contains("connection refused") ->
                "сервер отклонил подключение"
            lower.contains("connection reset") ->
                "сервер сбросил соединение"
            lower.contains("timeout") || lower.contains("deadline") ->
                "таймаут DTLS handshake"
            lower.contains("turn квота") || lower.contains("quota") ->
                "исчерпана квота TURN"
            lower.contains("turn allocate") ->
                "ошибка TURN Allocate"
            lower.contains("[turn]") ->
                line.substringAfter("[TURN]", line).trim().take(96)
            else ->
                line.substringAfter(": ", line).take(96)
        }
        return buildString {
            append(prefix)
            append(core)
            if (attempt != null) append(" (попытка $attempt)")
        }
    }

}

data class TunnelParams(
    val peer: String,
    val vkHashes: String,
    val secondaryVkHash: String = "",
    val workersPerHash: Int,
    val port: Int,
    val sni: String = "",
    val connectionPassword: String = "",
    val protocol: String = "udp",
    val captchaMode: String = "auto", // "auto", "wv" или "rjs"
    val captchaSolveMethod: String = "auto", // "manual" или "auto"
    val vkAuthMode: String = "anonymous", // "account" или "anonymous"
    val vkAnonPath: String = "vkcalls", // "vkcalls" или "legacy" (только anonymous)
    val goDnsArg: String = "yandex", // yandex/cloudflare/google, doh-*, custom:IP, doh:URL
    val obfsMode: String = "unified", // "unified", "audio" or "video"
    val connectionMode: String = SettingsStore.CONNECTION_MODE_VPN, // vpn | socks | box
    val socksPort: Int = SettingsStore.DEFAULT_SOCKS_PORT,
    val socksAuthEnabled: Boolean = false,
    val socksUsername: String = "",
    val socksPassword: String = "",
    /** Экспериментально: RTP-obfs AEAD без DTLS. Нужен сервер с -listen-direct, peer уже должен указывать на direct-порт. */
    val noDtls: Boolean = false,
    /** Транспорт до TURN-relay VK: udp / tcp (TCP — обход UDP-душения, напр. Ростелеком). */
    val turnTransport: String = SettingsStore.TURN_TRANSPORT_UDP,
    /** Свои TURN-адреса вместо адресов VK (IP или IP:порт через запятую), пусто — адреса VK. */
    val turnHosts: String = "",
    val detailedLogs: Boolean = false,
    /** Ключ диагностики сервера (dk= из ссылки), пусто — нет. */
    val diagKey: String = "",
    /** Порты сервера для проверки: "dtls=56000,direct=56002,raw=56003". */
    val diagPorts: String = ""
) {
    /** Go поднимает локальный SOCKS5 (userspace WG) вместо Android GoBackend — верно и для socks, и для rawtun. */
    val isSocksMode: Boolean
        get() = SettingsStore.normalizeConnectionMode(connectionMode) != SettingsStore.CONNECTION_MODE_VPN

    /** rawtun: сырые IP-пакеты напрямую в go_client через TUN-fd, без WireGuard вообще (ни Android, ни userspace). */
    val isRawTunMode: Boolean
        get() = SettingsStore.normalizeConnectionMode(connectionMode) == SettingsStore.CONNECTION_MODE_RAWTUN

    val socksListenAddress: String
        get() = SettingsStore.socksListenAddress(socksPort)
}
