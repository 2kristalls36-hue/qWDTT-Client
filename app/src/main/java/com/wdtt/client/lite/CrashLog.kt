package com.wdtt.client.lite

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Saves the last crash to a file, so the next launch can show it and the user can copy it. */
object CrashLog {
    private const val FILE = "last_crash.txt"
    /** The end of the journal at the crash: it is kept in memory only and would be lost with the process. */
    private const val JOURNAL = "last_crash_journal.txt"
    private const val JOURNAL_LINES = 800

    fun install(context: Context) {
        if (isCrashProcess(context)) return
        val app = context.applicationContext
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
                val header = buildString {
                    appendLine(SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date()))
                    appendLine(version())
                    appendLine("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}")
                    appendLine("Поток: ${thread.name}")
                }
                File(app.filesDir, FILE).writeText(header + "\n" + trace)
                runCatching { File(app.filesDir, JOURNAL).writeText(RawLog.snapshot().takeLast(JOURNAL_LINES).joinToString("\n")) }
                // Show the report right away, in its own process that survives this one.
                app.startActivity(
                    android.content.Intent(app, CrashActivity::class.java)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)
                )
            } catch (_: Throwable) {
                // Never let the crash logger itself hide the original crash.
            }
            // Kill this process instead of the system «app stopped» dialog: the report is already open.
            android.os.Process.killProcess(android.os.Process.myPid())
            kotlin.system.exitProcess(10)
        }
    }

    fun isCrashProcess(context: Context): Boolean = processName(context).endsWith(":crash")

    /**
     * Name of the current process. Application.getProcessName() exists only on Android 9+;
     * on 8.x it is read from /proc, with ActivityManager as a fallback.
     */
    private fun processName(context: Context): String {
        if (android.os.Build.VERSION.SDK_INT >= 28) return android.app.Application.getProcessName()
        runCatching {
            val raw = File("/proc/self/cmdline").readBytes()
            val end = raw.indexOf(0.toByte()).let { if (it < 0) raw.size else it }
            val name = String(raw, 0, end).trim()
            if (name.isNotEmpty()) return name
        }
        val pid = android.os.Process.myPid()
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
        return am?.runningAppProcesses?.firstOrNull { it.pid == pid }?.processName.orEmpty()
    }

    fun read(context: Context): String? =
        File(context.filesDir, FILE).takeIf { it.exists() }?.readText()?.takeIf { it.isNotBlank() }

    /** The version with the number of the build: test builds of one version differ only by it. */
    internal fun version(name: String = com.wdtt.client.BuildConfig.VERSION_NAME, build: Int = com.wdtt.client.BuildConfig.VERSION_CODE) = "Версия: $name ($build)"

    /**
     * When the crash [text] tells of happened, and whether that was before an update: it is kept
     * until sent or declined, and after an update the old one looked like a crash of the new
     * version (report 6). Null when the time cannot be read. Without a number of the build the
     * record was made by an older version, which did not write it.
     */
    internal fun told(text: String, current: String = version()): String? {
        val lines = text.lines()
        val at = runCatching {
            java.time.LocalDateTime.parse(lines[0].trim(), java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.US))
        }.getOrNull() ?: return null
        val made = lines.firstOrNull { it.startsWith("Версия: ") }?.trim()
        val date = "${at.dayOfMonth} ${MONTHS[at.monthValue - 1]} в ${at.hour}:%02d".format(Locale.US, at.minute)
        return "Сбой произошёл $date" + if (made != null && made != current) ", до обновления приложения." else "."
    }

    private val MONTHS = listOf(
        "января", "февраля", "марта", "апреля", "мая", "июня",
        "июля", "августа", "сентября", "октября", "ноября", "декабря",
    )

    /** When it happened; 0 without one. */
    fun at(context: Context): Long = File(context.filesDir, FILE).lastModified()

    /** The lines of the journal before the crash. */
    fun journal(context: Context): List<String> =
        File(context.filesDir, JOURNAL).takeIf { it.exists() }?.readLines().orEmpty()

    fun clear(context: Context) {
        File(context.filesDir, FILE).delete()
        File(context.filesDir, JOURNAL).delete()
    }
}
