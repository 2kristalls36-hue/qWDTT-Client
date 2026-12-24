package com.wdtt.client

/** Whether the service, restarted by the system, can bring the connection back by itself. */
internal object RestorePolicy {
    /**
     * A server is needed, and the account's calls — except with VK Teams, where the engine creates
     * its calls itself and no link is stored.
     */
    fun canRestore(peer: String, vkHashes: String, vkAuthMode: String?): Boolean =
        peer.isNotEmpty() &&
            (vkHashes.isNotEmpty() || SettingsStore.normalizeVkAuthMode(vkAuthMode) == SettingsStore.VK_AUTH_TEAMS)
}
