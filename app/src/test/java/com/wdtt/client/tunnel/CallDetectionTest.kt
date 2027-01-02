package com.wdtt.client

import android.Manifest
import android.app.Application
import android.content.Intent
import android.media.AudioManager
import android.os.Looper
import android.telephony.TelephonyManager
import androidx.test.core.app.ApplicationProvider
import com.wdtt.client.lite.Whitelists
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CallDetectionTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val permission = Manifest.permission.READ_PHONE_STATE
    private val enabled = MutableStateFlow(false)
    private val events = mutableListOf<Boolean>()
    private val audio = app.getSystemService(AudioManager::class.java)

    private suspend fun listen() = callStates(app, enabled).distinctUntilChanged().collect { events += it }

    private fun broadcast(state: String) {
        app.sendBroadcast(Intent(TelephonyManager.ACTION_PHONE_STATE_CHANGED)
            .putExtra(TelephonyManager.EXTRA_STATE, state))
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test fun modesAndEventsHaveNoNeedForANumber() {
        assertFalse(Whitelists.phoneCallMode(null))
        assertFalse(Whitelists.phoneCallMode(AudioManager.MODE_NORMAL))
        assertFalse(Whitelists.phoneCallMode(AudioManager.MODE_IN_COMMUNICATION))
        assertTrue(Whitelists.phoneCallMode(AudioManager.MODE_RINGTONE))
        assertTrue(Whitelists.phoneCallMode(AudioManager.MODE_IN_CALL))
        assertTrue(Whitelists.phoneCallMode(AudioManager.MODE_CALL_SCREENING))
        assertNull(phoneBusy(null))
        assertNull(phoneBusy("unexpected"))
    }

    @Config(sdk = [29, 35])
    @Test fun audioWorksWhenDeniedAndIgnoresVoip() = runTest {
        shadowOf(app).denyPermissions(permission)
        enabled.value = true
        backgroundScope.launch { listen() }
        runCurrent()
        for (mode in listOf(AudioManager.MODE_IN_COMMUNICATION, AudioManager.MODE_IN_CALL, AudioManager.MODE_NORMAL)) {
            audio.mode = mode
            shadowOf(Looper.getMainLooper()).idle()
            advanceTimeBy(2_100)
        }
        assertEquals(listOf(false, true, false), events)
    }

    @Test fun onlyExplicitOptInEnablesPhoneEventsAndOptOutStopsThem() = runTest {
        shadowOf(app).grantPermissions(permission)
        val job = backgroundScope.launch { listen() }
        runCurrent()
        broadcast(TelephonyManager.EXTRA_STATE_RINGING)
        runCurrent()
        assertEquals(listOf(false), events)
        enabled.value = true
        runCurrent()
        broadcast(TelephonyManager.EXTRA_STATE_RINGING)
        broadcast(TelephonyManager.EXTRA_STATE_OFFHOOK)
        broadcast("unknown")
        broadcast(TelephonyManager.EXTRA_STATE_IDLE)
        broadcast(TelephonyManager.EXTRA_STATE_IDLE)
        runCurrent()
        assertEquals(listOf(false, true, false), events)
        enabled.value = false
        runCurrent()
        broadcast(TelephonyManager.EXTRA_STATE_OFFHOOK)
        runCurrent()
        assertEquals(listOf(false, true, false), events)
        job.cancelAndJoin()
    }

    @Test fun revocationDuringCallFallsBackToAudio() = runTest {
        shadowOf(app).grantPermissions(permission)
        enabled.value = true
        backgroundScope.launch { listen() }
        runCurrent()
        broadcast(TelephonyManager.EXTRA_STATE_OFFHOOK)
        audio.mode = AudioManager.MODE_IN_CALL
        shadowOf(Looper.getMainLooper()).idle()
        runCurrent()
        shadowOf(app).denyPermissions(permission)
        audio.mode = AudioManager.MODE_NORMAL
        shadowOf(Looper.getMainLooper()).idle()
        broadcast(TelephonyManager.EXTRA_STATE_RINGING)
        runCurrent()
        assertEquals(listOf(false, true, false), events)
    }
}
