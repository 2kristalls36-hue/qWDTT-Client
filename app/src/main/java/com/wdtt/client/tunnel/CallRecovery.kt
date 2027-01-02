package com.wdtt.client

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.telephony.TelephonyManager
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import com.wdtt.client.lite.Whitelists
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@Suppress("DEPRECATION")
internal fun supportsPhoneCalls(context: Context): Boolean = runCatching {
    if (Build.VERSION.SDK_INT >= 33) context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_CALLING)
    else context.getSystemService(TelephonyManager::class.java)?.isVoiceCapable == true
}.getOrDefault(false)

internal fun hasCallPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED

internal fun phoneBusy(state: String?): Boolean? = when (state) {
    TelephonyManager.EXTRA_STATE_RINGING, TelephonyManager.EXTRA_STATE_OFFHOOK -> true
    TelephonyManager.EXTRA_STATE_IDLE -> false
    else -> null
}

@RequiresApi(31)
private fun listenToAudio(context: Context, changed: (Boolean) -> Unit): (() -> Unit)? {
    val audio = context.getSystemService(AudioManager::class.java) ?: return null
    val listener = AudioManager.OnModeChangedListener { changed(Whitelists.phoneCallMode(it)) }
    audio.addOnModeChangedListener(ContextCompat.getMainExecutor(context), listener)
    return { audio.removeOnModeChangedListener(listener) }
}

/**
 * Collected on Main while a mobile tunnel is active. Both callbacks also run on Main.
 * A phone event takes precedence over transient audio changes (e.g. answering a call).
 * The only extra read from the protected system broadcast is the state.
 */
internal fun callStates(context: Context, precise: Flow<Boolean>): Flow<Boolean> = callbackFlow {
    var phoneActive = false
    fun audioChanged(busy: Boolean) {
        if (phoneActive && !hasCallPermission(context)) phoneActive = false
        if (!phoneActive) trySend(busy)
    }

    val stopAudio = if (Build.VERSION.SDK_INT >= 31) {
        runCatching { listenToAudio(context, ::audioChanged) }.getOrNull()
    } else null
    audioChanged(Whitelists.inCall(context))
    if (stopAudio == null) launch {
        // Android 8–11 has no audio-mode listener. No additional wake lock or alarm.
        while (isActive) {
            delay(2_000)
            audioChanged(Whitelists.inCall(context))
        }
    }
    launch {
        precise.distinctUntilChanged().collectLatest { enabled ->
            if (!enabled || !hasCallPermission(context)) return@collectLatest
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context, intent: Intent) {
                    if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED || !hasCallPermission(ctx)) return
                    phoneActive = phoneBusy(intent.getStringExtra(TelephonyManager.EXTRA_STATE)) ?: return
                    trySend(phoneActive)
                }
            }
            // PHONE_STATE is protected by Android and may come from the privileged phone app.
            val registered = runCatching {
                ContextCompat.registerReceiver(context, receiver, IntentFilter(TelephonyManager.ACTION_PHONE_STATE_CHANGED),
                    ContextCompat.RECEIVER_EXPORTED)
            }.isSuccess
            if (!registered) return@collectLatest
            try {
                awaitCancellation()
            } finally {
                runCatching { context.unregisterReceiver(receiver) }
                phoneActive = false
                audioChanged(Whitelists.inCall(context))
            }
        }
    }
    awaitClose { runCatching { stopAudio?.invoke() } }
}

/** Only a busy → idle transition in the same running engine may trigger a check. */
internal suspend fun recoverAfterCalls(
    states: Flow<Boolean>,
    session: () -> Long?,
    networkReady: () -> Boolean,
    checkTunnel: suspend (Long) -> Unit,
) {
    var started: Long? = null
    states.distinctUntilChanged().collectLatest { busy ->
        if (busy) {
            started = session()
            return@collectLatest
        }
        val original = started ?: return@collectLatest
        started = null
        // Let the modem resume data. A second call cancels this wait automatically.
        delay(3_000)
        repeat(30) {
            if (session() != original) return@collectLatest
            if (networkReady()) {
                checkTunnel(original)
                return@collectLatest
            }
            delay(1_000)
        }
        // A longer outage is handled by the normal network callbacks.
    }
}
