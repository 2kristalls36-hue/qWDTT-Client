package com.wdtt.client.lite

import com.wdtt.client.ui.motion.everyWhileVisible
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL

/**
 * The network the app's own traffic goes through (the app is left out of its own VPN):
 * which one it is and whether it is mobile. Followed while some screen watches it.
 */
object DefaultNetwork {
    data class Info(
        val network: Network? = null,
        val cellular: Boolean = false,
        /** The system found the internet on it (it does not under whitelists). */
        val validated: Boolean = true,
        /** Data stopped for a while (a phone call on a network without data during calls). */
        val suspended: Boolean = false,
    )

    private val state = MutableStateFlow(Info())
    val info: StateFlow<Info> = state

    /** Tests: the network as if the system reported it. */
    @androidx.annotation.VisibleForTesting
    internal var override: Info? = null
        set(value) {
            field = value
            if (value != null) state.value = value
        }

    private var watchers = 0
    private var callback: ConnectivityManager.NetworkCallback? = null

    @Synchronized
    fun watch(context: Context) {
        watchers++
        if (callback != null || override != null) return
        val cm = context.applicationContext.getSystemService(ConnectivityManager::class.java) ?: return
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return
                val cellular = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) &&
                    !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                val next = Info(
                    network, cellular,
                    validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
                    suspended = android.os.Build.VERSION.SDK_INT >= 28 &&
                        !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_SUSPENDED),
                )
                if (next != state.value) state.value = next
            }

            override fun onLost(network: Network) {
                if (state.value.network == network) state.value = Info()
            }
        }
        if (runCatching { cm.registerDefaultNetworkCallback(cb) }.isSuccess) callback = cb
    }

    @Synchronized
    fun unwatch(context: Context) {
        watchers = (watchers - 1).coerceAtLeast(0)
        if (watchers > 0) return
        val cb = callback ?: return
        callback = null
        runCatching { context.applicationContext.getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(cb) }
    }
}

/**
 * Ping of a profile's server without the tunnel: the time a connection to its port takes
 * to open (one round trip), the best of a few tries. Unreachable when none opens, as on a
 * mobile network with whitelists, where the server cannot be reached directly.
 */
object ServerPing {
    sealed interface Result {
        data class Ms(val ms: Long) : Result
        data object Unreachable : Result
    }

    private val state = MutableStateFlow<Map<String, Result>>(emptyMap())
    /** The last result per server host. */
    val results: StateFlow<Map<String, Result>> = state

    private const val TRIES = 3
    private const val TIMEOUT_MS = 2500

    private class Target(val port: Int, val network: Network?) {
        val lock = Mutex()
        var last: Pair<Long, Result>? = null
    }

    private val targets = mutableMapOf<String, Target>()

    /**
     * Measures [host] and keeps the result; one measured a moment ago (two screens asking
     * for the same server) is given as it is.
     */
    suspend fun measure(host: String, port: Int = ProfileStatusClient.API_PORT, network: Network? = DefaultNetwork.info.value.network): Result {
        val target = synchronized(targets) {
            targets[host]?.takeIf { it.port == port && it.network == network }
                ?: Target(port, network).also {
                    if (targets.put(host, it) != null) state.value = state.value - host
                }
        }
        // Share concurrent probes of one endpoint. A new network never waits for the old socket.
        return target.lock.withLock {
            target.last?.let { (at, result) ->
                if (android.os.SystemClock.elapsedRealtime() - at < FRESH_MS) return@withLock result
            }
            val result = withContext(Dispatchers.IO) { probe(host, port, network) }
            target.last = android.os.SystemClock.elapsedRealtime() to result
            synchronized(targets) {
                if (targets[host] === target) state.value = state.value + (host to result)
            }
            result
        }
    }

    private const val FRESH_MS = 5_000L

    internal fun probe(host: String, port: Int, network: Network?): Result {
        if (host.isBlank()) return Result.Unreachable
        // The name is looked up once, outside the time measured.
        val address = runCatching { network?.getByName(host) ?: InetAddress.getByName(host) }.getOrNull()
            ?: return Result.Unreachable
        var best = Long.MAX_VALUE
        repeat(TRIES) {
            val socket = runCatching { network?.socketFactory?.createSocket() ?: Socket() }.getOrNull() ?: return@repeat
            try {
                val start = System.nanoTime()
                socket.connect(InetSocketAddress(address, port), TIMEOUT_MS)
                val ms = (System.nanoTime() - start) / 1_000_000
                if (ms < best) best = ms
            } catch (_: Exception) {
            } finally {
                runCatching { socket.close() }
            }
        }
        return if (best == Long.MAX_VALUE) Result.Unreachable else Result.Ms(best.coerceAtLeast(1))
    }

    /** Tests: forget what was measured. */
    @androidx.annotation.VisibleForTesting
    internal fun forget() = synchronized(targets) {
        state.value = emptyMap()
        targets.clear()
    }
}

/**
 * Whitelists of a mobile network: the operator lets through only a list of allowed
 * services. Seen as allowed services answering while others, always up, do not. Wi‑Fi has
 * none: on Wi‑Fi the mobile network is asked of the system for the check (when mobile data
 * is on) and checked over it, at most once in [KEEP_WIFI_MS]. Checked again when the
 * network changes.
 *
 * Shown at once: the last finding for the operator (kept on the device for [REMEMBER_MS])
 * stands until the new check is done; the services are asked all together and the answer
 * is given within [DEADLINE_MS]. A check runs to the end even when the screen is left.
 */
object Whitelists {
    enum class Verdict { None, Detected, NoInternet }

    enum class Badge { Detected, Clear, Unavailable, Unknown }

    internal fun classify(hasSim: Boolean, available: Boolean, verdict: Verdict?): Badge? = when {
        !hasSim -> null
        !available -> Badge.Unavailable
        verdict == Verdict.Detected -> Badge.Detected
        verdict == Verdict.None -> Badge.Clear
        else -> Badge.Unknown
    }

    data class Notice(val badge: Badge, val at: Long, val overWifi: Boolean, val visibleCheck: Job? = null)
    internal val notice = MutableStateFlow<Notice?>(null)
    private data class Attempt(val operator: String, val verdict: Verdict?, val at: Long, val wifi: Boolean)
    @Volatile private var attempt: Attempt? = null
    private var simulated = false

    private fun updateNotice(
        context: Context, info: DefaultNetwork.Info, needCached: Boolean = false,
    ): Pair<Boolean, Long>? {
        val phone = context.getSystemService(android.telephony.TelephonyManager::class.java)
        val hasSim = simulated || runCatching {
            context.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_TELEPHONY) &&
                phone?.simState == android.telephony.TelephonyManager.SIM_STATE_READY
        }.getOrDefault(false)
        val op = operator(context)
        val last = attempt?.takeIf { simulated || it.operator == op }
        val recent = last?.takeIf { System.currentTimeMillis() - it.at in 0L..REMEMBER_MS }
        val dataEnabled = mobileDataOn(phone) ?: info.cellular
        val cached = if (recent == null || needCached) remembered(context, info, op, dataEnabled) else null
        val result = recent ?: cached?.let { (found, at) ->
            Attempt(op, if (found) Verdict.Detected else Verdict.None, at, !info.cellular)
        }
        val available = info.network != null && (simulated || dataEnabled) &&
            (info.cellular || result == null || result.verdict != null)
        notice.value = classify(hasSim, available, result?.verdict)?.let {
            Notice(it, result?.at ?: last?.at ?: 0L, result?.wifi ?: false)
        }
        return cached
    }

    /** Allowed in every list: if these do not answer either, there is simply no internet. */
    internal val ALLOWED = listOf("https://ya.ru/", "https://vk.com/")
    /** Never in the lists, and up at all times. */
    internal val OUTSIDE = listOf("https://www.google.com/generate_204", "https://cp.cloudflare.com/generate_204")

    private const val TIMEOUT_MS = 3000
    /** What has not answered by then does not answer. */
    internal const val DEADLINE_MS = 3500L
    /** While the screen is in view, the mobile network is checked again after this. */
    internal const val KEEP_MS = 60_000L
    /** During a phone call it is looked at again this often, and checked once it is over. */
    internal const val BUSY_POLL_MS = 2_000L
    /** How long a check waits for a call to end. */
    internal const val BUSY_WAIT_MS = 30 * 60_000L
    /** Whitelists appearing on a network already checked: checked once more after this. */
    internal const val CONFIRM_MS = 2_000L
    /**
     * Nothing answered: asked again this many times, [CONFIRM_MS] apart, before «no internet»
     * is said. Requests can all fail at once for a moment on a network that works (report 5:
     * the badge stood grey for a minute while the tunnel went on over the same network).
     */
    internal const val EMPTY_RETRIES = 2
    /** With no internet found, the open screen looks again this soon instead of [KEEP_MS]. */
    internal const val EMPTY_KEEP_MS = 10_000L
    /** On Wi‑Fi the mobile network is brought up for the check: less often. */
    internal const val KEEP_WIFI_MS = 10 * 60_000L
    /** How long the system is given to bring the mobile network up. */
    private const val CELLULAR_WAIT_MS = 10_000
    /** How long the last finding for an operator is shown before the check is done. */
    internal const val REMEMBER_MS = 6 * 60 * 60_000L
    internal const val PREFS = "whitelists"

    private val state = MutableStateFlow(false)
    /** Whitelists found on the current mobile network. */
    val detected: StateFlow<Boolean> = state
    private val lock = Mutex()
    private var checkedFor: Network? = null
    private var checkedAt = 0L
    /** Whether the system found the internet on the network when it was checked. */
    private var checkedValidated = true
    /** The last check of [checkedFor] found no internet. */
    private var checkedEmpty = false
    /** Why the last request failed (the class of the error only), for the journal. */
    @Volatile private var lastFailure: String? = null
    private var lastLogged: String? = null
    /** The network the last request was for: the remembered finding is shown once per network. */
    private val seenOn = MutableStateFlow<Network?>(null)
    private var seen: Network?
        get() = seenOn.value
        set(value) { seenOn.value = value }

    /**
     * The network whitelists are found on, null — none. [detected] alone does not tell of a
     * move from one mobile network with whitelists to another: it stays true.
     */
    val foundOn: kotlinx.coroutines.flow.Flow<Network?> =
        kotlinx.coroutines.flow.combine(state, seenOn) { found, on -> on.takeIf { found } }.distinctUntilChanged()
    /** When the finding shown was made (wall clock), and whether over Wi‑Fi: for [details]. */
    @Volatile private var foundAt = 0L
    @Volatile private var foundOverWifi = false

    /** What the home screen's card on whitelists says besides the finding itself. */
    data class Details(
        /** The operator's name as the system has it; null when unknown. */
        val operator: String?,
        /** When the finding was made (wall clock); 0 when not known. */
        val checkedAt: Long,
        /** Checked by bringing the mobile network up while on Wi‑Fi. */
        val overWifi: Boolean,
        /** When the app first found the whitelists (wall clock); 0 when not known. */
        val since: Long = 0L,
    )

    /** Longer than this the stored start needs a recent confirming check to be shown. */
    internal const val SINCE_TRUST_MS = 24 * 60 * 60_000L

    /**
     * The start of the whitelists to show: [since] as stored, unless it is older than
     * [SINCE_TRUST_MS] and the last check that confirmed them ([lastFoundAt]) is older than
     * [REMEMBER_MS] (that the whitelists went on all the while is not known). 0: unknown.
     */
    internal fun shownSince(since: Long, lastFoundAt: Long, now: Long): Long {
        if (since <= 0L || since > now) return 0L
        if (now - since > SINCE_TRUST_MS && (lastFoundAt <= 0L || now - lastFoundAt > REMEMBER_MS)) return 0L
        return since
    }

    @Volatile private var foundSince = 0L

    fun details(context: Context): Details = Details(
        operator = runCatching {
            context.getSystemService(android.telephony.TelephonyManager::class.java)?.networkOperatorName
        }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() },
        checkedAt = foundAt,
        overWifi = foundOverWifi,
        since = foundSince.takeIf { it > 0L } ?: storedSince(context),
    )

    private fun storedSince(context: Context): Long = runCatching {
        val op = operator(context).ifBlank { return 0L }
        val p = prefs(context)
        shownSince(p.getLong("$op.since", 0L), p.getLong("$op.at", 0L), System.currentTimeMillis())
    }.getOrDefault(0L)

    /**
     * A confirmed finding changes the start of the whitelists: set when they are first found
     * (and kept while they go on), cleared by a confirmed «none». «No internet» is not passed.
     */
    internal fun markSince(context: Context, detected: Boolean) {
        runCatching {
            val op = operator(context).ifBlank { return }
            val p = prefs(context)
            val e = p.edit()
            if (detected) {
                val now = System.currentTimeMillis()
                val old = shownSince(p.getLong("$op.since", 0L), p.getLong("$op.at", 0L), now)
                if (old == 0L) e.putLong("$op.since", now)
            } else {
                e.remove("$op.since")
                foundSince = 0L
            }
            e.apply()
        }
    }

    /** Checks outlive the screen that asked for them. */
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + kotlinx.coroutines.CoroutineExceptionHandler { _, e ->
            runCatching { RawLog.add("[СЕТЬ] проверка белых списков прервана: ${e.javaClass.simpleName}") }
        }
    )
    private var running: Job? = null
    private var runningFor: DefaultNetwork.Info? = null

    /**
     * The mobile network for [use] while the device is on Wi‑Fi: asked of the system and let
     * go right after; null when there is none (mobile data off, no SIM). Replaced in tests.
     */
    @androidx.annotation.VisibleForTesting
    internal var overCellular: suspend (Context, suspend (Network) -> Verdict) -> Verdict? = { context, use -> withCellular(context, use) }

    /** How the services are asked; replaced in tests. */
    @androidx.annotation.VisibleForTesting
    internal var probe: suspend (Network?) -> Verdict = { network -> probeAll(network) }

    /** An outside service answering: open. Allowed ones only: whitelists. None: no internet. */
    internal fun verdict(allowed: List<Boolean>, outside: List<Boolean>): Verdict = when {
        outside.any { it } -> Verdict.None
        allowed.none { it } -> Verdict.NoInternet
        else -> Verdict.Detected
    }

    /**
     * Asks for a check of [info] and returns at once: the remembered finding for the
     * operator is shown meanwhile. A check of the same network already running is not
     * started again.
     */
    fun request(context: Context, info: DefaultNetwork.Info = DefaultNetwork.info.value): Job? {
        synchronized(this) {
            val changed = seen != info.network
            val cached = updateNotice(context, info, needCached = changed && info.network != null)
            // Tests set the finding with pretend(); a real check would overwrite it.
            if (simulated) return null
            if (running?.isActive == true && runningFor == info) return running
            // Do not let a wait for the old Wi-Fi/cellular path hold the probe mutex
            // for another ten seconds. withCellular releases its callback in finally.
            running?.cancel()
            if (info.network == null) {
                running = null
                runningFor = null
                state.value = false
                seen = null
                return null
            }
            if (changed) {
                // Never attribute the previous operator's result to a new network.
                if (cached == null || !cached.first) state.value = false
                foundOverWifi = !info.cellular
                foundAt = cached?.second ?: 0L
                seen = info.network
                if (cached?.first == true) state.value = true
            }
            runningFor = info
            val app = context.applicationContext
            running = scope.launch { check(app, info) }
            return running
        }
    }

    /**
     * The finding as the notification shows it: only while the device is on the network it
     * was asked for; after a change of network nothing until the next check. On Wi‑Fi the
     * finding is about the mobile network, which the connection does not use.
     */
    fun shownFor(network: Network?): Boolean = synchronized(this) {
        state.value && !foundOverWifi && network != null && seen == network
    }

    /** Checks the mobile network now, unless it was checked a moment ago. */
    suspend fun check(context: Context, info: DefaultNetwork.Info = DefaultNetwork.info.value) {
        if (info.network == null) {
            state.value = false
            return
        }
        if (!info.cellular) {
            checkOverWifi(context, info)
            return
        }
        lock.withLock {
            val now = android.os.SystemClock.elapsedRealtime()
            // A recent check is enough, unless the system's own finding on the network changed.
            val known = checkedFor == info.network
            val keep = if (checkedEmpty) EMPTY_KEEP_MS else KEEP_MS
            if (known && now - checkedAt < keep && checkedValidated == info.validated) return
            // Known to have no internet: one look is enough until something answers.
            val retries = if (known && checkedEmpty) 0 else EMPTY_RETRIES
            var v = probeWhenFree(context) { ask(info.network, retries) { current(info) } } ?: return
            // Whitelists coming up on a network that had none: a short drop of the network
            // looks the same for a moment, so it is checked once more.
            if (v == Verdict.Detected && !state.value && checkedFor == info.network) {
                delay(CONFIRM_MS)
                v = probeWhenFree(context) { probe(info.network) } ?: return
            }
            // Still the network checked (it may have changed meanwhile).
            if (!simulated && current(info)) {
                state.value = v == Verdict.Detected
                checkedFor = info.network
                checkedEmpty = v == Verdict.NoInternet
                checkedAt = android.os.SystemClock.elapsedRealtime()
                checkedValidated = info.validated
                foundAt = System.currentTimeMillis()
                foundOverWifi = false
                attempt = Attempt(operator(context), v, foundAt, false)
                updateNotice(context, info)
                remember(context, v)
                log("[СЕТЬ] мобильная сеть: ${said(v)}", now)
            }
        }
    }

    /** Still the network the check is about. */
    private fun current(info: DefaultNetwork.Info) =
        DefaultNetwork.info.value.network == info.network

    /** The services asked; with no answer at all, asked again up to [retries] times while [wanted]. */
    private suspend fun ask(network: Network?, retries: Int, wanted: () -> Boolean): Verdict {
        var v = probe(network)
        var left = retries
        while (v == Verdict.NoInternet && left-- > 0 && wanted()) {
            delay(CONFIRM_MS)
            v = probe(network)
        }
        return v
    }

    private suspend fun checkOverWifi(context: Context, info: DefaultNetwork.Info) = lock.withLock {
        val now = android.os.SystemClock.elapsedRealtime()
        if (checkedAt != 0L && now - checkedAt < KEEP_WIFI_MS) return@withLock
        var over: Network? = null
        val v = probeWhenFree(context) {
            try {
                overCellular(context) { network ->
                    over = network
                    ask(network, EMPTY_RETRIES) { current(info) }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        } ?: if (inCall(context)) return@withLock else null
        // Still on Wi‑Fi (the device may have moved to the mobile network meanwhile).
        if (!simulated && current(info)) {
            // Done (also without a mobile network): not asked again at once.
            checkedAt = android.os.SystemClock.elapsedRealtime()
            state.value = v == Verdict.Detected
            checkedFor = over
            checkedEmpty = v == Verdict.NoInternet
            if (v != null) {
                foundAt = System.currentTimeMillis()
                foundOverWifi = true
            }
            attempt = Attempt(operator(context), v, System.currentTimeMillis(), true)
            updateNotice(context, info)
            v?.let { remember(context, it) }
            log("[СЕТЬ] мобильная сеть (проверка при Wi‑Fi): ${v?.let(::said) ?: "недоступна"}", now)
        }
    }

    /**
     * A phone call stops mobile data on many networks, or leaves only what is close by
     * answering: services in the lists may answer while the rest do not, as with
     * whitelists. So nothing is checked during a call; the check waits for it to end (up to
     * [BUSY_WAIT_MS]), and a check a call broke into is done again. Null: the call went on.
     */
    private suspend fun probeWhenFree(context: Context, run: suspend () -> Verdict?): Verdict? {
        val until = android.os.SystemClock.elapsedRealtime() + BUSY_WAIT_MS
        var told = false
        while (android.os.SystemClock.elapsedRealtime() < until) {
            if (busy(context)) {
                if (!told) {
                    told = true
                    RawLog.add("[СЕТЬ] проверка белых списков отложена: идёт звонок")
                }
                delay(BUSY_POLL_MS)
                continue
            }
            val v = run()
            if (!busy(context)) return v
        }
        return null
    }

    /** In a phone call, or the mobile network's data stopped. Replaced in tests. */
    @androidx.annotation.VisibleForTesting
    internal var busy: (Context) -> Boolean = { context -> inCall(context) || DefaultNetwork.info.value.suspended }

    /** A phone call rings or goes on (not a call in an app: the data works then). */
    internal fun inCall(context: Context): Boolean = runCatching {
        phoneCallMode(context.getSystemService(android.media.AudioManager::class.java)?.mode)
    }.getOrDefault(false)

    internal fun phoneCallMode(mode: Int?): Boolean =
        mode == android.media.AudioManager.MODE_RINGTONE ||
            mode == android.media.AudioManager.MODE_IN_CALL ||
            mode == 4 /* MODE_CALL_SCREENING */ || mode == 5 /* MODE_CALL_REDIRECT */

    private fun said(v: Verdict) = when (v) {
        Verdict.Detected -> "белые списки"
        Verdict.None -> "без ограничений"
        Verdict.NoInternet -> "нет доступа в интернет"
    }

    /** The same finding is written once, not on every check; with the time the check took. */
    private fun log(line: String, startedAt: Long) {
        if (line == lastLogged) return
        lastLogged = line
        val s = (android.os.SystemClock.elapsedRealtime() - startedAt) / 100 / 10.0
        val why = lastFailure?.takeIf { line.endsWith(said(Verdict.NoInternet)) }?.let { "; $it" }.orEmpty()
        RawLog.add("$line ($s с$why)")
    }

    /** The mobile operator (MCC and MNC), blank when unknown: the findings are kept by it. */
    private fun operator(context: Context): String = runCatching {
        context.getSystemService(android.telephony.TelephonyManager::class.java)?.networkOperator
    }.getOrNull().orEmpty()

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Keeps the finding for the operator: shown at once the next time. */
    private fun remember(context: Context, v: Verdict) {
        if (v == Verdict.NoInternet) return
        // Before the time of the finding is written: the old one decides whether the start stands.
        markSince(context, v == Verdict.Detected)
        val op = operator(context).ifBlank { return }
        runCatching {
            prefs(context).edit()
                .putBoolean("$op.detected", v == Verdict.Detected)
                .putLong("$op.at", System.currentTimeMillis())
                .apply()
        }
    }

    /**
     * The last finding for the operator, if recent; on Wi‑Fi only with mobile data on (the
     * mobile network is not checked otherwise).
     */
    private fun remembered(
        context: Context,
        info: DefaultNetwork.Info,
        op: String,
        dataEnabled: Boolean,
    ): Pair<Boolean, Long>? {
        if ((!info.cellular && !dataEnabled) || op.isBlank()) return null
        val p = runCatching { prefs(context) }.getOrNull() ?: return null
        val at = p.getLong("$op.at", 0L)
        val age = System.currentTimeMillis() - at
        if (at == 0L || age < 0 || age > REMEMBER_MS) return null
        return p.getBoolean("$op.detected", false) to at
    }

    private fun mobileDataOn(phone: android.telephony.TelephonyManager?): Boolean? = try {
        phone?.isDataEnabled
    } catch (_: SecurityException) {
        // Some versions restrict this query. Never request phone access just for the badge.
        null
    } catch (_: RuntimeException) {
        // Radio service unavailable, e.g. while a head unit wakes up.
        null
    }

    private suspend fun withCellular(context: Context, use: suspend (Network) -> Verdict): Verdict? {
        val cm = context.applicationContext.getSystemService(ConnectivityManager::class.java) ?: return null
        val request = android.net.NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        val got = kotlinx.coroutines.CompletableDeferred<Network?>()
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { got.complete(network) }
            override fun onUnavailable() { got.complete(null) }
        }
        if (runCatching { cm.requestNetwork(request, callback, CELLULAR_WAIT_MS) }.isFailure) return null
        return try {
            val network = kotlinx.coroutines.withTimeoutOrNull(CELLULAR_WAIT_MS + 1_000L) { got.await() } ?: return null
            use(network)
        } finally {
            runCatching { cm.unregisterNetworkCallback(callback) }
        }
    }

    /**
     * All services asked at once; an outside one answering settles it without waiting for
     * the rest, and what has not answered within [DEADLINE_MS] counts as not answering.
     */
    private suspend fun probeAll(network: Network?): Verdict {
        val urls = ALLOWED + OUTSIDE
        val results = kotlinx.coroutines.channels.Channel<Pair<String, Boolean>>(urls.size)
        // URLConnection may block past the UI deadline. Do not wait for late responses.
        val jobs = urls.map { url -> scope.launch { results.trySend(url to reaches(url, network)) } }
        val answers = mutableMapOf<String, Boolean>()
        try {
            kotlinx.coroutines.withTimeoutOrNull(DEADLINE_MS) {
                repeat(urls.size) {
                    val (url, ok) = results.receive()
                    answers[url] = ok
                    if (ok && url in OUTSIDE) return@withTimeoutOrNull
                }
            }
        } finally {
            results.cancel()
            jobs.forEach { it.cancel() }
        }
        return verdict(ALLOWED.map { answers[it] == true }, OUTSIDE.map { answers[it] == true })
    }

    private fun reaches(url: String, network: Network?): Boolean {
        var conn: HttpURLConnection? = null
        return try {
            val u = URL(url)
            conn = ((network?.openConnection(u) ?: u.openConnection()) as HttpURLConnection).apply {
                requestMethod = "HEAD"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                instanceFollowRedirects = false
                useCaches = false
            }
            conn.responseCode in 100..599
        } catch (e: Throwable) {
            lastFailure = e.javaClass.simpleName
            // Errors too (seen from the system's own HTTP code): a probe never takes the app down.
            false
        } finally {
            conn?.disconnect()
        }
    }

    /** Tests: as if nothing was checked. */
    @androidx.annotation.VisibleForTesting
    internal fun forget() {
        synchronized(this) {
            running?.cancel()
            running = null
            runningFor = null
            seen = null
        }
        state.value = false
        simulated = false
        attempt = null
        notice.value = null
        checkedFor = null
        checkedAt = 0L
        checkedValidated = true
        checkedEmpty = false
        lastFailure = null
        foundAt = 0L
        foundSince = 0L
        foundOverWifi = false
        lastLogged = null
    }

    /** Tests: as if [network] had just been checked with this result. */
    @androidx.annotation.VisibleForTesting
    internal fun pretend(network: Network, detected: Boolean, at: Long = System.currentTimeMillis(), overWifi: Boolean = false, since: Long = 0L) {
        simulated = true
        attempt = Attempt("", if (detected) Verdict.Detected else Verdict.None, at, overWifi)
        notice.value = Notice(if (detected) Badge.Detected else Badge.Clear, at, overWifi)
        foundSince = since
        state.value = detected
        checkedFor = network
        checkedAt = android.os.SystemClock.elapsedRealtime()
        foundAt = at
        foundOverWifi = overWifi
        seen = network
    }
}

/**
 * The ping of the server [host] without the tunnel, measured every [periodMs] while
 * [active] (the screen in view, the tunnel off) and again when the network changes;
 * null until measured.
 */
@Composable
fun rememberServerPing(host: String?, active: Boolean, periodMs: Long = 15_000L): ServerPing.Result? {
    val results by ServerPing.results.collectAsState()
    val network by rememberDefaultNetwork(active)
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(host, active, network.network, lifecycle) {
        if (host.isNullOrBlank() || !active) return@LaunchedEffect
        // With the app in front only: the server is not asked while nobody looks.
        lifecycle.everyWhileVisible({ periodMs }) { ServerPing.measure(host) }
    }
    return host?.let { results[it] }
}

/**
 * Whitelists on the mobile network, checked while [active] and on every change of network;
 * on Wi‑Fi over the mobile network, when there is one. Only while the app is in front: the
 * mobile network is not woken in the background.
 */
@Composable
fun rememberWhitelists(active: Boolean): Whitelists.Notice? {
    val context = LocalContext.current
    val notice by Whitelists.notice.collectAsState()
    val network by rememberDefaultNetwork(active)
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    val resumed by lifecycle.currentStateFlow.collectAsState()
    val checking = active && resumed.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
    val visibleCheck = androidx.compose.runtime.remember(checking, network) {
        androidx.compose.runtime.mutableStateOf<Job?>(null)
    }
    LaunchedEffect(checking, network) {
        if (!checking) return@LaunchedEffect
        // Repeated while the screen stays in view; the check itself skips a recent one.
        visibleCheck.value = Whitelists.request(context, network)
        var waited = 0L
        while (network.network != null) {
            val step = if (network.cellular) Whitelists.EMPTY_KEEP_MS else Whitelists.KEEP_WIFI_MS
            delay(step)
            waited += step
            // No internet found: looked for again soon, not left grey for the whole minute.
            val grey = Whitelists.notice.value?.badge == Whitelists.Badge.Unknown
            if (network.cellular && !grey && waited < Whitelists.KEEP_MS) continue
            waited = 0L
            Whitelists.request(context, network)
        }
    }
    return notice.takeIf { active }?.copy(visibleCheck = visibleCheck.value)
}

@Composable
private fun rememberDefaultNetwork(active: Boolean): androidx.compose.runtime.State<DefaultNetwork.Info> {
    val context = LocalContext.current
    DisposableEffect(active) {
        if (active) DefaultNetwork.watch(context)
        onDispose { if (active) DefaultNetwork.unwatch(context) }
    }
    return DefaultNetwork.info.collectAsState()
}
