package com.wdtt.client

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RestorePolicyTest {
    private val peer = "203.0.113.10:56003"

    @Test fun teamsNeedsNoCallLink() {
        assertTrue(RestorePolicy.canRestore(peer, "", SettingsStore.VK_AUTH_TEAMS))
    }

    @Test fun accountAndLinkNeedCalls() {
        assertFalse(RestorePolicy.canRestore(peer, "", SettingsStore.VK_AUTH_ACCOUNT))
        assertFalse(RestorePolicy.canRestore(peer, "", SettingsStore.VK_AUTH_ANONYMOUS))
        assertTrue(RestorePolicy.canRestore(peer, "abc", SettingsStore.VK_AUTH_ACCOUNT))
    }

    @Test fun noServerNoRestore() {
        assertFalse(RestorePolicy.canRestore("", "", SettingsStore.VK_AUTH_TEAMS))
    }
}
