package com.wdtt.client.lite

import android.content.Context
import com.wdtt.client.ConnectionProfile
import com.wdtt.client.NetworkDns
import com.wdtt.client.PeerAddress
import com.wdtt.client.SettingsStore
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Whether a server takes RAW connections, the only kind the app makes: on a qWDTT server they are
 * switched on separately. The engine asks the server itself, past VK (go_client/raw_check.go).
 */
enum class RawSupport {
    Yes,
    /** The server is there and does not take them. */
    No,
    /** No answer at all: another network, a wrong password, a server that is off. */
    Unknown;

    companion object {
        private const val ANSWER = "RAW_CHECK|"
        /** The engine takes 5 s at most, the name of the server has to be resolved before that. */
        private const val LIMIT_MS = 10_000L
        /** A subscription may bring many servers, each one a process of its own. */
        private val atOnce = Semaphore(4)

        suspend fun ask(context: Context, profile: ConnectionProfile): RawSupport = withContext(Dispatchers.IO) {
            val libs = context.applicationInfo.nativeLibraryDir
            val binary = File(libs, "libclient.so")
            if (!binary.exists() || profile.peer.isBlank() || profile.password.isBlank()) return@withContext Unknown
            try {
                atOnce.withPermit {
                    val command = mutableListOf(
                        binary.path, "-raw-check",
                        "-peer", PeerAddress.withPort(profile.peer, PeerAddress.RAW_PORT),
                        "-diag-ports", PeerAddress.diagPorts(profile.peer),
                        "-password", profile.password,
                        "-go-dns", SettingsStore.resolveGoDnsArg(context),
                    )
                    if (profile.diagKey.isNotBlank()) command += listOf("-diag-key", profile.diagKey)
                    NetworkDns.current(context).takeIf { it.isNotEmpty() }?.let { command += listOf("-dns-fallback", it.joinToString(",")) }
                    run(command, context.filesDir, libs)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                RawLog.add("[Проверка] RAW: ${e.javaClass.simpleName}")
                Unknown
            }
        }

        private suspend fun run(command: List<String>, dir: File, libs: String): RawSupport = coroutineScope {
            val builder = ProcessBuilder(command).directory(dir).redirectErrorStream(true)
            builder.environment()["LD_LIBRARY_PATH"] = libs
            val process = builder.start()
            try {
                val line = async(Dispatchers.IO) {
                    runCatching { process.inputStream.bufferedReader().useLines { all -> all.firstOrNull { it.startsWith(ANSWER) } } }.getOrNull()
                }
                parse(withTimeoutOrNull(LIMIT_MS) { line.await() })
            } finally {
                // Ends the reading too, also when the card has been closed.
                process.destroyForcibly()
            }
        }

        /** `RAW_CHECK|yes|why`; the reason goes to the journal, there is no address in it. */
        internal fun parse(line: String?): RawSupport {
            val parts = line.orEmpty().removePrefix(ANSWER).split('|')
            val answer = when (parts[0]) {
                "yes" -> Yes
                "no" -> No
                else -> Unknown
            }
            val words = when (answer) { Yes -> "принимает"; No -> "не принимает"; Unknown -> "не определено" }
            RawLog.add("[Проверка] RAW: $words (${parts.getOrNull(1)?.trim()?.ifEmpty { null } ?: "нет ответа"})")
            return answer
        }
    }
}
