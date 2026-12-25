package com.wdtt.client

/** Stages of a connection; [order] is their sequence. What the user sees — ConnectionStages. */
enum class ConnectionStep(val order: Int) {
    DNS(0),
    VK(1),
    WRAP(3),
    TURN(4),
    DTLS(5),
    WORKERS(6),
    RAW(7),
    SOCKS(7),
    DONE(8),
}

enum class ConnectionTransportKind { RAW, SOCKS }

data class ConnectionPipelineState(
    val current: ConnectionStep? = null,
    val completed: Set<ConnectionStep> = emptySet(),
    val failed: ConnectionStep? = null,
    val visible: Boolean = false,
    val transportKind: ConnectionTransportKind = ConnectionTransportKind.RAW,
    /** The DTLS handshake is made only in the SOCKS mode; RAW has no such stage. */
    val dtlsUsed: Boolean = false,
) {
    fun stepsToShow(): List<ConnectionStep> = buildList {
        add(ConnectionStep.DNS)
        add(ConnectionStep.VK)
        add(ConnectionStep.WRAP)
        add(ConnectionStep.TURN)
        if (dtlsUsed) add(ConnectionStep.DTLS)
        add(ConnectionStep.WORKERS)
        add(if (transportKind == ConnectionTransportKind.SOCKS) ConnectionStep.SOCKS else ConnectionStep.RAW)
    }
}
