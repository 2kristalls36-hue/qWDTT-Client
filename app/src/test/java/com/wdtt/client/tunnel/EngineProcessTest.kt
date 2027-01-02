package com.wdtt.client.tunnel

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class EngineProcessTest {
    private fun environment(abi: String) = EngineProcess.environment("/data/app/net.qwdttclient.app-1/lib/$abi")

    @Test fun onlyX86GetsTheClockHint() {
        assertEquals("cpu.rdtscp=off", environment("x86_64")["GODEBUG"])
        assertEquals("cpu.rdtscp=off", environment("x86")["GODEBUG"])
        for (arm in listOf("arm64", "arm")) assertEquals(setOf("LD_LIBRARY_PATH"), environment(arm).keys)
    }

    @Test fun theProcessGetsIt() {
        val libs = File(System.getProperty("java.io.tmpdir"), "lib/x86_64").path
        val p = EngineProcess.builder(listOf("/bin/sh", "-c", "echo \$GODEBUG \$LD_LIBRARY_PATH"), File("/"), libs).start()
        assertEquals("cpu.rdtscp=off $libs", p.inputStream.bufferedReader().readText().trim())
    }

    /** Started past [EngineProcess], the engine would close again on such a device. */
    @Test fun nothingStartsTheEngineByItself() {
        val own = File("src/main/java").walk().filter { it.extension == "kt" && "ProcessBuilder(" in it.readText() }.map { it.name }.toList()
        assertEquals(listOf("EngineProcess.kt"), own)
    }
}
