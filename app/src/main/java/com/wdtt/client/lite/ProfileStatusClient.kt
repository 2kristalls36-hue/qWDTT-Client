package com.wdtt.client.lite

import android.annotation.SuppressLint
import android.content.Context
import android.provider.Settings
import com.wdtt.client.PeerAddress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Asks the qWDTT server about a profile: expiry date and bound devices
 * (`/api/profile/challenge` + `/api/profile/status`, HMAC proof with the profile password).
 */
object ProfileStatusClient {
    /** Port of the server HTTP API (the same TCP port as the server's main listener). */
    const val API_PORT = 56000
    /** Local entrance the Go client opens while the RAW tunnel is up. */
    const val TUNNEL_PROXY = "127.0.0.1:9123"

    /** Server host of the running tunnel, set when the client starts. */
    @Volatile var tunnelHost: String = ""

    /** The client reported that its local entrance into the tunnel is open. */
    @Volatile var tunnelReady: Boolean = false

    /**
     * Where to send API requests for [peer]: through the running tunnel when it leads to
     * the same server (works on networks with whitelists), otherwise directly. With the way
     * in words for the journal: the address of the server does not go there.
     */
    private fun endpoints(peer: String): List<Pair<String, String>> {
        // The API listens on the server's main port; a profile link may carry another
        // port (direct or raw), which must not be used for the API.
        val direct = "http://${PeerAddress.httpEndpoint(PeerAddress.host(peer), API_PORT)}" to "напрямую"
        val viaTunnel = tunnelReady && com.wdtt.client.TunnelManager.running.value &&
            tunnelHost.isNotBlank() && PeerAddress.host(peer) == tunnelHost
        return if (viaTunnel) listOf("http://$TUNNEL_PROXY" to "через туннель", direct) else listOf(direct)
    }

    /** API requests go to the connection log, so a failure can be read there. */
    private fun log(text: String) = RawLog.add("[API] $text")
    private const val TIMEOUT_MS = 5000

    @SuppressLint("HardwareIds")
    fun deviceId(context: Context): String =
        Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: "unknown"

    /** Result of asking the server about a profile before it is added or connected. */
    sealed interface Check {
        data class Ok(val info: SubscriptionInfo, val thisDeviceBound: Boolean) : Check
        /**
         * The server answered but knows no such profile: wrong password, expired — or the main
         * password of the server, which connects but is not in the list this API looks through.
         */
        data object Rejected : Check
        data object Unreachable : Check
    }

    /** How long the card of a new profile waits for the server. */
    private const val CHECK_MS = 5_000L

    /**
     * [ask] within [limitMs]. The API listens on TCP, the tunnel does not need it: with that port
     * closed every address of the name used to wait out its own time limit.
     */
    suspend fun check(context: Context, peer: String, password: String, limitMs: Long = CHECK_MS): Check {
        // Apart from the caller: a request cannot be interrupted, only no longer waited for.
        val answer = kotlinx.coroutines.CoroutineScope(Dispatchers.IO).async { ask(context, peer, password) }
        return withTimeoutOrNull(limitMs) { answer.await() } ?: run {
            log("нет ответа за ${limitMs / 1000} с")
            Check.Unreachable
        }
    }

    private suspend fun ask(context: Context, peer: String, password: String): Check = withContext(Dispatchers.IO) {
        if (peer.isBlank() || password.isBlank()) return@withContext Check.Rejected
        val answer = signed(context, peer, password, "status") ?: return@withContext Check.Unreachable
        when (answer.code) {
            200 -> runCatching {
                val json = JSONObject(answer.body)
                Check.Ok(
                    SubscriptionInfo(
                        expiresAt = json.optLong("expires_at", 0L),
                        maxDevices = json.optInt("max_devices", 1),
                        boundDevices = json.optInt("bound_devices", 0),
                        checkedAt = System.currentTimeMillis(),
                    ),
                    thisDeviceBound = json.optBoolean("is_current_bound", false),
                )
            }.getOrDefault(Check.Unreachable)
            401, 403 -> Check.Rejected
            else -> Check.Unreachable
        }
    }

    /** Subscription term and devices, or null when the server does not say. */
    suspend fun fetch(context: Context, peer: String, password: String): SubscriptionInfo? =
        (ask(context, peer, password) as? Check.Ok)?.info

    /** Frees this device's place on the server. */
    suspend fun unbindThisDevice(context: Context, peer: String, password: String): Boolean = withContext(Dispatchers.IO) {
        peer.isNotBlank() && password.isNotBlank() && signed(context, peer, password, "unbind")?.code == 200
    }

    private class Answer(val code: Int, val body: String)

    /** A request proved with the password: first a nonce from the server, then the request itself. */
    private fun signed(context: Context, peer: String, password: String, action: String): Answer? {
        for ((endpoint, way) in endpoints(peer)) {
            val nonce = post("$endpoint/api/profile/challenge", "", "challenge $way")?.takeIf { it.code == 200 }
                ?.let { runCatching { JSONObject(it.body).optString("nonce") }.getOrNull() }
                ?.ifBlank { null } ?: continue
            return post("$endpoint/api/profile/$action", proofBody(action, password, deviceId(context), nonce), "$action $way")
        }
        return null
    }

    private fun post(url: String, form: String, label: String): Answer? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                useCaches = false
                doOutput = true
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                setRequestProperty("Accept", "application/json")
            }
            conn.outputStream.use { it.write(form.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            log("$label: HTTP $code")
            Answer(code, if (code == 200) conn.inputStream.bufferedReader().use { it.readText() } else "")
        } catch (e: Exception) {
            // The kind of failure only: the message repeats the address of the server.
            log("$label: ${e.javaClass.simpleName}")
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun proofBody(action: String, password: String, deviceId: String, nonce: String): String {
        val keyId = MessageDigest.getInstance("SHA-256")
            .digest(("WDTT-PROFILE-ID-v1\u0000" + password).toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(password.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        val proof = mac.doFinal("$action\n$deviceId\n$nonce".toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
        return "device_id=${URLEncoder.encode(deviceId, "UTF-8")}" +
            "&nonce=${URLEncoder.encode(nonce, "UTF-8")}" +
            "&key_id=$keyId&proof=$proof"
    }
}
