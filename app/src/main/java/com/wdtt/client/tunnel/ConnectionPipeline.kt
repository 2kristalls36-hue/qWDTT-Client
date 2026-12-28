package com.wdtt.client

/** Stages of a connection; [order] is their sequence. What the user sees — ConnectionStages. */
enum class ConnectionStep(val order: Int) {
    DNS(0),
    VK(1),
    WRAP(2),
    TURN(3),
    WORKERS(4),
    RAW(5),
    DONE(6),
}

data class ConnectionPipelineState(
    val current: ConnectionStep? = null,
    val completed: Set<ConnectionStep> = emptySet(),
    val failed: ConnectionStep? = null,
    val visible: Boolean = false,
) {
    fun stepsToShow(): List<ConnectionStep> = ConnectionStep.entries - ConnectionStep.DONE
}
