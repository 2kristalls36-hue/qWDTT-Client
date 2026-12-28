package com.wdtt.client

import com.wdtt.client.lite.StartupSettings

/** Robolectric takes it instead of [WdttApplication]: no film opens by itself over what a test looks at. */
class TestWdttApplication : WdttApplication() {
    override fun onCreate() { StartupSettings.films = false; super.onCreate() }
}
