package com.wdtt.client.lite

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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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
    data class Info(val network: Network? = null, val cellular: Boolean = false)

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
                val next = Info(network, cellular)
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

    private val measuredAt = java.util.concurrent.ConcurrentHashMap<String, Long>()

    /**
     * Measures [host] and keeps the result; one measured a moment ago (two screens asking
     * for the same server) is given as it is.
     */
    suspend fun measure(host: String, port: Int = ProfileStatusClient.API_PORT, network: Network? = DefaultNetwork.info.value.network): Result {
        val now = android.os.SystemClock.elapsedRealtime()
        val last = measuredAt[host]
        state.value[host]?.let { if (last != null && now - last < FRESH_MS) return it }
        measuredAt[host] = now
        val r = withContext(Dispatchers.IO) { probe(host, port, network) }
        state.value = state.value + (host to r)
        return r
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
    internal fun forget() {
        state.value = emptyMap()
        measuredAt.clear()
    }
}

/**
 * Whitelists of a mobile network: the operator lets through only a list of allowed
 * services. Seen as allowed services answering while others, always up, do not. Wi‑Fi has
 * none: on Wi‑Fi the mobile network is asked of the system for the check (when mobile data
 * is on) and checked over it, at most once in [KEEP_WIFI_MS]. Checked again when the
 * network changes.
 */
object Whitelists {
    enum class Verdict { None, Detected, NoInternet }

    /** Allowed in every list: if these do not answer either, there is simply no internet. */
    internal val ALLOWED = listOf("https://ya.ru/", "https://vk.com/")
    /** Never in the lists, and up at all times. */
    internal val OUTSIDE = listOf("https://www.google.com/generate_204", "https://cp.cloudflare.com/generate_204")

    private const val TIMEOUT_MS = 4000
    private const val KEEP_MS = 3 * 60_000L
    /** On Wi‑Fi the mobile network is brought up for the check: less often. */
    internal const val KEEP_WIFI_MS = 10 * 60_000L
    /** How long the system is given to bring the mobile network up. */
    private const val CELLULAR_WAIT_MS = 10_000

    private val state = MutableStateFlow(false)
    /** Whitelists found on the current mobile network. */
    val detected: StateFlow<Boolean> = state
    private val lock = Mutex()
    private var checkedFor: Network? = null
    private var checkedAt = 0L
    private var lastLogged: String? = null

    /**
     * The mobile network for [use] while the device is on Wi‑Fi: asked of the system and let
     * go right after; null when there is none (mobile data off, no SIM). Replaced in tests.
     */
    @androidx.annotation.VisibleForTesting
    internal var overCellular: suspend (Context, suspend (Network) -> Verdict) -> Verdict? = { context, use -> withCellular(context, use) }

    /** Allowed answer and none of the outside ones: whitelists. */
    internal fun verdict(allowed: List<Boolean>, outside: List<Boolean>): Verdict = when {
        allowed.none { it } -> Verdict.NoInternet
        outside.none { it } -> Verdict.Detected
        else -> Verdict.None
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
            if (checkedFor == info.network && now - checkedAt < KEEP_MS) return
            val v = withContext(Dispatchers.IO) {
                verdict(ALLOWED.map { reaches(it, info.network) }, OUTSIDE.map { reaches(it, info.network) })
            }
            // Still the network checked (it may have changed meanwhile).
            if (DefaultNetwork.info.value.network == info.network || DefaultNetwork.override != null) {
                state.value = v == Verdict.Detected
                checkedFor = info.network
                checkedAt = now
                log("[СЕТЬ] мобильная сеть: ${said(v)}")
            }
        }
    }

    private suspend fun checkOverWifi(context: Context, info: DefaultNetwork.Info) = lock.withLock {
        val now = android.os.SystemClock.elapsedRealtime()
        if (checkedAt != 0L && now - checkedAt < KEEP_WIFI_MS) return@withLock
        // Also when the mobile network is not there: not asked again at once.
        checkedAt = now
        var over: Network? = null
        val v = runCatching {
            overCellular(context) { network ->
                over = network
                withContext(Dispatchers.IO) {
                    verdict(ALLOWED.map { reaches(it, network) }, OUTSIDE.map { reaches(it, network) })
                }
            }
        }.getOrNull()
        // Still on Wi‑Fi (the device may have moved to the mobile network meanwhile).
        if (DefaultNetwork.info.value.network == info.network || DefaultNetwork.override != null) {
            state.value = v == Verdict.Detected
            checkedFor = over
            log("[СЕТЬ] мобильная сеть (проверка при Wi‑Fi): ${v?.let(::said) ?: "недоступна"}")
        }
    }

    private fun said(v: Verdict) = when (v) {
        Verdict.Detected -> "белые списки"
        Verdict.None -> "без ограничений"
        Verdict.NoInternet -> "нет доступа в интернет"
    }

    /** The same finding is written once, not on every check. */
    private fun log(line: String) {
        if (line == lastLogged) return
        lastLogged = line
        RawLog.add(line)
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
        } catch (_: Exception) {
            false
        } finally {
            conn?.disconnect()
        }
    }

    /** Tests: as if nothing was checked. */
    @androidx.annotation.VisibleForTesting
    internal fun forget() {
        state.value = false
        checkedFor = null
        checkedAt = 0L
        lastLogged = null
    }

    /** Tests: as if [network] had just been checked with this result. */
    @androidx.annotation.VisibleForTesting
    internal fun pretend(network: Network, detected: Boolean) {
        state.value = detected
        checkedFor = network
        checkedAt = android.os.SystemClock.elapsedRealtime()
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
    LaunchedEffect(host, active, network.network) {
        if (host.isNullOrBlank() || !active) return@LaunchedEffect
        while (true) {
            ServerPing.measure(host)
            delay(periodMs)
        }
    }
    return host?.let { results[it] }
}

/**
 * Whitelists on the mobile network, checked while [active] and on every change of network;
 * on Wi‑Fi over the mobile network, when there is one.
 */
@Composable
fun rememberWhitelists(active: Boolean): Boolean {
    val context = LocalContext.current
    val detected by Whitelists.detected.collectAsState()
    val network by rememberDefaultNetwork(active)
    LaunchedEffect(active, network) {
        if (!active) return@LaunchedEffect
        // On Wi‑Fi the check is repeated while the screen stays in view.
        while (true) {
            Whitelists.check(context, network)
            if (network.cellular || network.network == null) break
            delay(Whitelists.KEEP_WIFI_MS)
        }
    }
    return active && detected && network.network != null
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
