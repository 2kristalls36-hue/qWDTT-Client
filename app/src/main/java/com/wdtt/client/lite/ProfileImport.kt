package com.wdtt.client.lite

import android.content.Context
import android.net.Uri
import com.wdtt.client.ConnectionProfile
import com.wdtt.client.PeerAddress
import java.io.InputStream
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** What a link, a QR code, a file or a subscription holds, before anything is saved. */
data class ParsedImport(
    val profiles: List<ConnectionProfile>,
    val suggestedName: String? = null,
)

object ProfileImport {
    /** Far more than any list of profiles; a film picked by mistake must not take all the memory. */
    private const val MAX_BYTES = 2 * 1024 * 1024

    /**
     * Links (qwdtt://config, wdtt://), one to a line, a profile or a list of them as JSON, and
     * any of these in Base64.
     */
    fun parse(rawText: String): ParsedImport? {
        val text = rawText.trim().removePrefix("\uFEFF").trim()
        if (text.isEmpty()) return null
        return parsePlain(text) ?: runCatching {
            String(android.util.Base64.decode(text, android.util.Base64.DEFAULT), Charsets.UTF_8).trim()
        }.getOrNull()?.let(::parsePlain)
    }

    private fun parsePlain(text: String): ParsedImport? {
        val json = runCatching {
            when {
                text.startsWith("{") -> JSONObject(text)
                text.startsWith("[") -> JSONArray(text)
                else -> null
            }
        }.getOrNull()
        return when (json) {
            is JSONObject -> {
                val list = json.optJSONArray("profiles") ?: json.optJSONArray("servers")
                if (list != null) fromList(list, json.optString("subscriptionName", json.optString("groupName", "")))
                else fromJson(json)?.let { ParsedImport(listOf(it), it.name) }
            }
            is JSONArray -> fromList(json, json.optJSONObject(0)?.optString("groupName", "").orEmpty())
            else -> {
                val links = text.lines().mapNotNull { fromLink(it.trim()) }
                if (links.isEmpty()) null else ParsedImport(links, links.singleOrNull()?.name)
            }
        }
    }

    private fun fromList(list: JSONArray, name: String): ParsedImport? {
        val profiles = (0 until list.length()).mapNotNull { i -> list.optJSONObject(i)?.let(::fromJson) }
        return if (profiles.isEmpty()) null else ParsedImport(profiles, name.trim().ifEmpty { null })
    }

    private fun fromJson(o: JSONObject): ConnectionProfile? {
        val peer = o.optString("peer", "").trim().ifEmpty { return null }
        return ConnectionProfile(
            id = UUID.randomUUID().toString(),
            name = o.optString("name", "").ifBlank { NO_NAME },
            peer = peer,
            vkHashes = o.optString("hashes", o.optString("vkHashes", "")),
            workersPerHash = o.optInt("workers", o.optInt("workersPerHash", DEFAULT_WORKERS)),
            listenPort = o.optInt("port", o.optInt("listenPort", DEFAULT_LISTEN_PORT)),
            password = o.optString("password", o.optString("pass", "")),
            diagKey = o.optString("diagKey", o.optString("dk", "")).trim(),
        )
    }

    private fun fromLink(link: String): ConnectionProfile? = when {
        // wdtt://ip:dtls:wg:local:password:hash
        link.startsWith("wdtt://") -> link.removePrefix("wdtt://").split(":").takeIf { it.size >= 6 }?.let { parts ->
            ConnectionProfile(
                id = UUID.randomUUID().toString(),
                name = "WDTT ${parts[0]}",
                peer = "${parts[0]}:${parts[1]}",
                vkHashes = parts.drop(5).joinToString(":"),
                workersPerHash = DEFAULT_WORKERS,
                listenPort = parts[3].toIntOrNull() ?: DEFAULT_LISTEN_PORT,
                password = parts[4],
            )
        }
        link.startsWith("qwdtt://config") || link.startsWith("qwdtt:config") -> runCatching {
            val uri = Uri.parse(link.replaceFirst("qwdtt:config", "qwdtt://config"))
            val peer = uri.getQueryParameter("peer")?.trim()?.ifEmpty { null } ?: return@runCatching null
            val port = (uri.getQueryParameter("dtls_port") ?: uri.getQueryParameter("server_port"))?.toIntOrNull()
            ConnectionProfile(
                id = UUID.randomUUID().toString(),
                name = uri.getQueryParameter("name").orEmpty().ifBlank { NO_NAME },
                peer = if (port != null && port in 1..65535) PeerAddress.ensurePort(peer, port) else peer,
                vkHashes = uri.getQueryParameter("hashes").orEmpty(),
                workersPerHash = uri.getQueryParameter("workers")?.toIntOrNull() ?: DEFAULT_WORKERS,
                listenPort = uri.getQueryParameter("port")?.toIntOrNull() ?: DEFAULT_LISTEN_PORT,
                password = uri.getQueryParameter("pass") ?: uri.getQueryParameter("password").orEmpty(),
                diagKey = uri.getQueryParameter("dk").orEmpty().trim(),
            )
        }.getOrNull()
        else -> null
    }

    private const val NO_NAME = "Профиль"
    private const val DEFAULT_WORKERS = 9
    private const val DEFAULT_LISTEN_PORT = 9000

    /** Shown for [isCallLink] instead of asking VK for profiles. */
    const val CALL_LINK = "Это ссылка на звонок VK. Подключение по ней не поддерживается.\nДобавьте профиль сервера."
    private val callLink = Regex("(^|\\s)(https?://)?((m|www)\\.)?vk\\.(com|ru)/call/join/", RegexOption.IGNORE_CASE)

    /**
     * A link to a VK call, alone or in the words of an invitation. Up to 1.5 the app connected
     * through one, so it may still be taken for a profile. A profile that holds a call is not this:
     * ask [parse] first.
     */
    fun isCallLink(text: String): Boolean = callLink.containsMatchIn(text)

    fun looksLikeSubscriptionUrl(text: String): Boolean {
        val t = text.trim()
        return (t.startsWith("http://", true) || t.startsWith("https://", true)) && !t.contains('\n')
    }

    /** Text behind a content/file uri, or the uri itself when it already is a config link. */
    suspend fun readUri(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
        if (uri.scheme == "qwdtt" || uri.scheme == "wdtt") return@withContext uri.toString()
        runCatching { context.contentResolver.openInputStream(uri)?.use(::readText) }.getOrNull()
    }

    /** The text of [input], or null when it is too long to be what the app reads. */
    internal fun readText(input: InputStream): String? {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        while (true) {
            val n = input.read(buf)
            if (n < 0) return out.toString("UTF-8")
            if (out.size() + n > MAX_BYTES) return null
            out.write(buf, 0, n)
        }
    }
}
