package com.wdtt.client.lite

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.wdtt.client.ConnectionProfile
import java.io.File
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The question to the engine, with a shell script in its place. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class RawSupportTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val dir = File(app.cacheDir, "raw").apply { deleteRecursively(); mkdirs() }
    private val profile = ConnectionProfile(
        id = "a", name = "a", peer = "vpn.example.com:56010", vkHashes = "", workersPerHash = 8, listenPort = 9000, password = "secret", diagKey = "KEY",
    )

    private fun engine(body: String) {
        File(dir, "libclient.so").apply { writeText("#!/bin/bash\nprintf '%s\\n' \"$*\" > '${dir.path}/args'\necho $$ > '${dir.path}/pid'\n$body\n"); setExecutable(true) }
    }

    private fun ask(p: ConnectionProfile = profile) = runBlocking { withTimeout(8_000) { RawSupport.ask(app, p) } }

    @Before fun setUp() {
        app.applicationInfo.nativeLibraryDir = dir.path
        RawLog.clear()
    }

    @Test fun theAnswerOfTheEngine() {
        for ((line, want) in listOf("yes|порт RAW ответил" to RawSupport.Yes, "no|RAW на сервере выключен" to RawSupport.No, "unknown|нет ответа" to RawSupport.Unknown)) {
            engine("echo '2026/12/25 [КЛИЕНТ] строка'\necho 'RAW_CHECK|$line'")
            assertEquals(line, want, ask())
        }
        val args = File(dir, "args").readText()
        assertTrue(args, args.startsWith("-raw-check -peer vpn.example.com:56003 -diag-ports dtls=56010,direct=56002,raw=56003 -password secret "))
        assertTrue(args, args.contains(" -diag-key KEY"))
        val journal = RawLog.snapshot().joinToString("\n")
        assertTrue(journal, journal.contains("[Проверка] RAW: не принимает (RAW на сервере выключен)"))
        for (secret in listOf("secret", "vpn.example.com", "KEY")) assertFalse(journal, journal.contains(secret))
    }

    @Test fun anEngineThatSaysNothingMeansNothing() {
        engine("exit 2")
        assertEquals(RawSupport.Unknown, ask())
        File(dir, "libclient.so").delete()
        assertEquals(RawSupport.Unknown, ask())
        engine("echo 'RAW_CHECK|no|x'")
        assertEquals("nothing to ask with", RawSupport.Unknown, ask(profile.copy(password = "")))
    }

    /** The card closed: the process does not stay behind. */
    @Test fun aClosedCardEndsTheProcess() = runBlocking {
        engine("exec sleep 60")
        val job = launch { RawSupport.ask(app, profile) }
        val pid = File(dir, "pid")
        withTimeout(5_000) { while (!pid.exists() || pid.readText().isBlank()) delay(20) }
        val process = File("/proc/${pid.readText().trim()}")
        assertTrue(process.exists())
        withTimeout(3_000) { job.cancelAndJoin() }
        withTimeout(3_000) { while (process.exists()) delay(20) }
    }
}
