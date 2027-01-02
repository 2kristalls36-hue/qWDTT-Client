package com.wdtt.client.tunnel

import java.io.File

/** How the engine (libclient.so) is started, whatever it is started for. */
internal object EngineProcess {
    /** [libs] — the folder of the libraries of this device: `…/lib/arm64`, `…/lib/x86_64`. */
    fun builder(command: List<String>, dir: File, libs: String): ProcessBuilder =
        ProcessBuilder(command).directory(dir).redirectErrorStream(true).also { it.environment() += environment(libs) }

    /**
     * Keep the hint for runtimes that honour GODEBUG early. Android Go 1.26
     * needs the build-time fallback in scripts/build-go-lib.sh as well.
     */
    internal fun environment(libs: String): Map<String, String> = buildMap {
        put("LD_LIBRARY_PATH", libs)
        if (File(libs).name.startsWith("x86")) put("GODEBUG", "cpu.rdtscp=off")
    }
}
