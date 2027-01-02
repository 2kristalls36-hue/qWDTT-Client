package com.wdtt.client

import android.os.Handler
import android.os.Looper

/** Run on the network callback queue itself, so a queued onAvailable wins over the timeout. */
internal class NetworkLossGrace {
    private var pending: Handler? = null

    @Synchronized
    fun start(onLoss: () -> Unit) {
        cancel()
        val handler = Handler(Looper.myLooper() ?: return onLoss())
        pending = handler
        handler.postDelayed({
            synchronized(this) {
                if (pending !== handler) return@postDelayed
                pending = null
            }
            onLoss()
        }, GAP_MS)
    }

    @Synchronized
    fun cancel() {
        pending?.removeCallbacksAndMessages(null)
        pending = null
    }

    companion object {
        const val GAP_MS = 1_000L
    }
}
