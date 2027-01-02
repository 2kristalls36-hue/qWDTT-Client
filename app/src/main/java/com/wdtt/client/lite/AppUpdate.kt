package com.wdtt.client.lite

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URL
import java.security.MessageDigest

/**
 * Updates from GitHub releases of this repository, as in the original qWDTT:
 * a `v1.2.3` tag builds signed APKs per ABI plus SHA256SUMS.txt, the app reads the
 * latest release, downloads the APK for this device, checks the sum and opens the installer.
 * Android itself refuses an APK signed with another key, so only our builds install.
 */
object AppUpdate {
    const val REPO = "2kristalls36-hue/qWDTT-Client"
    private const val LATEST_URL = "https://api.github.com/repos/$REPO/releases/latest"
    const val RELEASES_PAGE = "https://github.com/$REPO/releases"

    /**
     * Local entrance the Go client opens into the RAW tunnel for GitHub releases only
     * (go_client/release_proxy.go). The app is left out of its own VPN, so without it
     * the check goes directly and fails on networks with whitelists.
     */
    const val TUNNEL_PROXY = "127.0.0.1:9124"

    /** The client reported that the entrance is open. */
    @Volatile var tunnelReady: Boolean = false

    data class Release(
        val version: String,
        val notes: String,
        val apkName: String,
        val apkUrl: String,
        val sumsUrl: String?,
        val pageUrl: String,
    )

    sealed interface Check {
        data class Available(val release: Release) : Check
        data object UpToDate : Check
        data object Failed : Check
    }

    sealed interface Download {
        data class Progress(val fraction: Float) : Download
        data class Done(val file: File) : Download
        data class Error(val message: String) : Download
    }

    /**
     * A newer version found at the start of the app is offered once per run: «Позже» leaves
     * it until the app is started again.
     */
    object LaunchOffer {
        /** How long after the start a version found still counts as found «at the start». */
        const val WINDOW_MS = 30_000L
        @Volatile private var made = false

        /** True the first time in this run of the app. */
        @Synchronized fun claim(): Boolean = if (made) false else { made = true; true }

        @androidx.annotation.VisibleForTesting
        internal fun reset() { made = false }
    }

    /** Newer release found by the last check; the home screen marks the gear with a dot. */
    val available = kotlinx.coroutines.flow.MutableStateFlow<Release?>(null)

    @Volatile private var lastAutoCheckMs = 0L
    @Volatile private var lastAutoCheckOk = false
    private val autoCheckLock = kotlinx.coroutines.sync.Mutex()

    internal const val NO_AUTO_CHECK = "qwdtt.noAutoUpdateCheck"
    private const val REPEAT_AFTER_OK_MS = 6 * 3600_000L
    private const val REPEAT_AFTER_FAIL_MS = 15 * 60_000L

    /** After a good check the next one is due in 6 hours, after a failed one in 15 minutes. */
    internal fun checkDue(now: Long, lastCheckMs: Long, lastOk: Boolean): Boolean =
        lastCheckMs == 0L || now - lastCheckMs >= (if (lastOk) REPEAT_AFTER_OK_MS else REPEAT_AFTER_FAIL_MS)

    /**
     * Background check for the gear dot. The time is kept only after the check has finished,
     * so a failure does not block the next try for hours. Null when it is not due yet.
     */
    suspend fun checkIfDue(context: Context): Check? = autoCheckLock.withLock {
        // Not counted as a check that failed: see [check].
        if (System.getProperty(NO_AUTO_CHECK) == "true") return@withLock null
        if (!checkDue(System.currentTimeMillis(), lastAutoCheckMs, lastAutoCheckOk)) return@withLock null
        val result = check(context)
        lastAutoCheckOk = result !is Check.Failed
        lastAutoCheckMs = System.currentTimeMillis()
        result
    }

    fun installedVersion(context: Context): String =
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()

    suspend fun check(context: Context): Check = withContext(Dispatchers.IO) {
        // Unit tests (build.gradle.kts) never reach GitHub, by the settings screen neither: a real
        // answer came in the middle of the next test and took the place of the release it had set.
        if (System.getProperty(NO_AUTO_CHECK) == "true") return@withContext Check.Failed
        try {
            val release = try {
                parse(JSONObject(get(LATEST_URL))) ?: throw IllegalStateException("no usable release")
            } catch (e: Exception) {
                RawLog.add("[UPDATE] api: ${e.javaClass.simpleName}: ${e.message}, через страницу релиза")
                fromReleasePage()
            }
            RawLog.add("[UPDATE] latest ${release.version}, installed ${installedVersion(context)}")
            if (isNewer(installedVersion(context), release.version)) {
                available.value = release
                NoticeHistory.record(context, NoticeHistory.Kind.Update, release.version)
                Check.Available(release)
            } else {
                available.value = null
                Check.UpToDate
            }
        } catch (e: Exception) {
            RawLog.add("[UPDATE] check failed: ${e.javaClass.simpleName}: ${e.message}")
            Check.Failed
        }
    }

    /** Without the API (its limit is shared by everyone behind one operator address). */
    private fun fromReleasePage(): Release {
        val location = head("https://github.com/$REPO/releases/latest")
        val tag = tagFromLocation(location) ?: throw IllegalStateException("no release tag")
        val notes = runCatching { get("https://raw.githubusercontent.com/$REPO/$tag/docs/releases/$tag.md") }
            .getOrDefault("")
        return releaseFromTag(tag, notes, Build.SUPPORTED_ABIS.toList())
            ?: throw IllegalStateException("no apk for this device")
    }

    /** `https://github.com/<repo>/releases/tag/v1.4.3` to `v1.4.3`; null for anything else. */
    internal fun tagFromLocation(location: String?): String? {
        val tag = location?.trim()?.substringBefore('?')?.substringAfter("/releases/tag/", "")?.trimEnd('/')
        return tag?.takeIf { Regex("v?\\d+(\\.\\d+)+").matches(it) }
    }

    /** Version from a tag or a `Location` value: `v1.4.3` and `1.4.3` give `1.4.3`; garbage gives null. */
    internal fun versionFromLocation(location: String?): String? {
        val t = tagFromLocation(location) ?: location?.trim()?.takeIf { Regex("v?\\d+(\\.\\d+)+").matches(it) }
        return t?.removePrefix("v")
    }

    private val ABIS = listOf("arm64-v8a", "armeabi-v7a", "x86_64", "universal")

    /** Release built from the tag alone; file names in a release are `qwdtt-client-<version>-<abi>.apk`. */
    internal fun releaseFromTag(tagOrLocation: String, notes: String, deviceAbis: List<String>): Release? {
        val version = versionFromLocation(tagOrLocation) ?: return null
        val tag = tagFromLocation(tagOrLocation) ?: tagOrLocation.trim()
        val name = pickApk(ABIS.map { "qwdtt-client-$version-$it.apk" }, deviceAbis) ?: return null
        val base = "https://github.com/$REPO/releases/download/$tag"
        return Release(
            version = version,
            notes = notes.trim(),
            apkName = name,
            apkUrl = "$base/$name",
            sumsUrl = "$base/SHA256SUMS.txt",
            pageUrl = "https://github.com/$REPO/releases/tag/$tag",
        )
    }

    internal fun parse(json: JSONObject): Release? {
        if (json.optBoolean("draft") || json.optBoolean("prerelease")) return null
        val version = json.optString("tag_name").removePrefix("v").ifBlank { return null }
        val assets = json.optJSONArray("assets") ?: return null
        val apks = mutableListOf<Pair<String, String>>()
        var sums: String? = null
        for (i in 0 until assets.length()) {
            val a = assets.getJSONObject(i)
            val name = a.optString("name")
            val url = a.optString("browser_download_url")
            if (name.endsWith(".apk")) apks += name to url
            if (name == "SHA256SUMS.txt") sums = url
        }
        val apk = pickApk(apks.map { it.first }, Build.SUPPORTED_ABIS.toList())
            ?.let { n -> apks.first { it.first == n } } ?: return null
        return Release(
            version = version,
            notes = json.optString("body").trim(),
            apkName = apk.first,
            apkUrl = apk.second,
            sumsUrl = sums,
            pageUrl = json.optString("html_url").ifBlank { RELEASES_PAGE },
        )
    }

    /** The APK built for the device's preferred ABI, else the universal one. */
    internal fun pickApk(names: List<String>, deviceAbis: List<String>): String? {
        for (abi in deviceAbis) names.firstOrNull { it.contains("-$abi.") || it.contains("-$abi-") }?.let { return it }
        return names.firstOrNull { it.contains("universal") }
    }

    /** Semantic version compare: 1.2.10 > 1.2.9; a release beats its own test build (1.4.0b, 1.1.0-beta1). */
    internal fun isNewer(local: String, remote: String): Boolean {
        fun parts(v: String): Pair<List<Int>, String?> {
            val core = v.takeWhile { it.isDigit() || it == '.' }.trimEnd('.')
            val pre = v.substring(core.length).trimStart('-', '.').ifBlank { null }
            return core.split('.').map { it.toIntOrNull() ?: 0 } to pre
        }
        val (l, lp) = parts(local.trim().removePrefix("v"))
        val (r, rp) = parts(remote.trim().removePrefix("v"))
        for (i in 0 until maxOf(l.size, r.size)) {
            val a = l.getOrElse(i) { 0 }
            val b = r.getOrElse(i) { 0 }
            if (a != b) return b > a
        }
        return lp != null && rp == null
    }

    fun download(context: Context, release: Release): Flow<Download> = flow {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, release.apkName)
        var conn: HttpURLConnection? = null
        try {
            conn = connect(release.apkUrl)
            val total = conn.contentLengthLong
            val digest = MessageDigest.getInstance("SHA-256")
            conn.inputStream.use { input ->
                file.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    var lastEmit = 0f
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        digest.update(buf, 0, n)
                        done += n
                        if (total > 0) {
                            val f = done.toFloat() / total
                            if (f - lastEmit >= 0.01f) { lastEmit = f; emit(Download.Progress(f)) }
                        }
                    }
                }
            }
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            val expected = release.sumsUrl?.let { url ->
                get(url).lines().firstNotNullOfOrNull { line ->
                    val parts = line.trim().split(Regex("\\s+"), limit = 2)
                    if (parts.size == 2 && parts[1].trimStart('*', '.', '/') == release.apkName) parts[0].lowercase() else null
                }
            }
            // A release with a sums file must list this APK: a missing line is treated
            // like a wrong sum. A release without the file is accepted (Android still
            // checks the signature), with a note in the log.
            if (release.sumsUrl == null) RawLog.add("[UPDATE] no SHA256SUMS.txt in the release")
            if (release.sumsUrl != null && expected != actual) {
                file.delete()
                RawLog.add("[UPDATE] checksum mismatch: $actual != ${expected ?: "no line for ${release.apkName}"}")
                emit(Download.Error("Файл обновления повреждён."))
                return@flow
            }
            emit(Download.Done(file))
        } catch (e: Exception) {
            file.delete()
            if (e is kotlinx.coroutines.CancellationException) throw e
            RawLog.add("[UPDATE] download failed: ${e.javaClass.simpleName}: ${e.message}")
            emit(Download.Error("Не удалось скачать обновление."))
        } finally {
            conn?.disconnect()
        }
    }.flowOn(Dispatchers.IO)

    /** False until the user allows this app to install apps (Android 8+). */
    fun canInstall(context: Context): Boolean = context.packageManager.canRequestPackageInstalls()

    fun openInstallPermission(context: Context) {
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    fun install(context: Context, file: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        )
    }

    /** Through the running tunnel first, then directly; without the tunnel — directly. */
    internal fun routes(tunnelUp: Boolean = tunnelReady && com.wdtt.client.TunnelManager.running.value): List<Proxy> {
        if (!tunnelUp) return listOf(Proxy.NO_PROXY)
        val (host, port) = TUNNEL_PROXY.split(':').let { it[0] to it[1].toInt() }
        return listOf(Proxy(Proxy.Type.HTTP, InetSocketAddress(host, port)), Proxy.NO_PROXY)
    }

    /** [url] opened by the first route that answers with 2xx. */
    private fun connect(url: String): HttpURLConnection {
        var last: Exception? = null
        for (route in routes()) {
            val way = if (route == Proxy.NO_PROXY) "directly" else "through the tunnel"
            val conn = open(url, route)
            try {
                val code = conn.responseCode
                if (code in 200..299) {
                    if (route != Proxy.NO_PROXY) RawLog.add("[UPDATE] ${URL(url).host} $way")
                    return conn
                }
                last = IllegalStateException("HTTP $code")
            } catch (e: Exception) {
                last = e
            }
            conn.disconnect()
            RawLog.add("[UPDATE] ${URL(url).host} $way: ${last?.javaClass?.simpleName}: ${last?.message}")
        }
        throw last ?: IllegalStateException("no route")
    }

    private fun open(url: String, route: Proxy): HttpURLConnection =
        (URL(url).openConnection(route) as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 20_000
            instanceFollowRedirects = true
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "qWDTT-Client")
        }

    /** The `Location` of [url] without following it, by the same routes as [connect]. */
    private fun head(url: String): String? {
        var last: Exception? = null
        for (route in routes()) {
            val conn = open(url, route)
            try {
                conn.instanceFollowRedirects = false
                conn.requestMethod = "HEAD"
                val code = conn.responseCode
                val location = conn.getHeaderField("Location")
                if (code in 300..399 && location != null) return location
                last = IllegalStateException("HTTP $code")
            } catch (e: Exception) {
                last = e
            } finally {
                conn.disconnect()
            }
        }
        throw last ?: IllegalStateException("no route")
    }

    /** The text at [url], by the same routes. */
    internal fun get(url: String): String {
        // Unit tests never reach GitHub, see [check].
        check(System.getProperty(NO_AUTO_CHECK) != "true") { "tests" }
        val conn = connect(url)
        try {
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
