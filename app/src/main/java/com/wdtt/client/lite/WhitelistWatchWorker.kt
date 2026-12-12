package com.wdtt.client.lite

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.wdtt.client.MainActivity
import com.wdtt.client.R
import com.wdtt.client.TunnelManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/**
 * Every 30 minutes, with a network, while «Сообщать о белых списках» is on: looks at the
 * mobile network for whitelists and says with a notification when they appear or go away.
 * Only when the connection is not running and the app is not in front, and only on the
 * mobile network as it is (no mobile network is asked for on Wi‑Fi). See [WhitelistWatch].
 */
class WhitelistWatchWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    companion object {
        internal const val WORK_NAME = "whitelist-watch"
        const val CHANNEL_ID = "whitelists"
        const val NOTIFICATION_ID = 0x5EEE
        const val TITLE = "qWDTT Client"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<WhitelistWatchWorker>(WhitelistWatch.QUIET_MS, TimeUnit.MILLISECONDS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            try {
                WorkManager.getInstance(context)
                    .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
            } catch (_: IllegalStateException) {
                // WorkManager is not initialized (no startup provider, e.g. in JVM tests).
            }
        }

        fun cancel(context: Context) {
            try {
                WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
            } catch (_: IllegalStateException) {
            }
        }

        /** The switch was turned on or off, or the app started with it on. */
        fun sync(context: Context, enabled: Boolean) {
            if (enabled) schedule(context) else cancel(context)
        }

        /** The mobile network the device is on, null on Wi‑Fi, a VPN or no network. */
        private fun activeCellular(context: Context): Network? = runCatching {
            val cm = context.getSystemService(ConnectivityManager::class.java) ?: return null
            val network = cm.activeNetwork ?: return null
            val caps = cm.getNetworkCapabilities(network) ?: return null
            network.takeIf {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) &&
                    !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                    !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
            }
        }.getOrNull()

        /** Shows the notice; false when notifications are not allowed. */
        internal fun notify(ctx: Context, notice: WhitelistWatch.Notice): Boolean {
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) return false
            val nm = ctx.getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL_ID, "Белые списки", NotificationManager.IMPORTANCE_DEFAULT)
                )
            }
            val open = PendingIntent.getActivity(
                ctx, NOTIFICATION_ID,
                Intent(ctx, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val notification = NotificationCompat.Builder(ctx, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_connected)
                .setContentTitle(TITLE)
                .setContentText(notice.text)
                .setContentIntent(open)
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .build()
            return try {
                NotificationManagerCompat.from(ctx).notify(NOTIFICATION_ID, notification)
                true
            } catch (_: SecurityException) {
                false
            }
        }
    }

    /** What keeps a look from being made right now; null — nothing. */
    private suspend fun skipReason(ctx: Context, network: Network?): String? = WhitelistWatch.skipReason(
        enabled = LiteSettings(ctx).whitelistWatch.first(),
        tunnelActive = TunnelManager.sessionActive(),
        cellular = network != null,
        inCall = Whitelists.inCall(ctx),
        foreground = MainActivity.isForeground,
    )

    private fun said(v: Whitelists.Verdict) = when (v) {
        Whitelists.Verdict.Detected -> "обнаружены"
        Whitelists.Verdict.None -> "нет"
        Whitelists.Verdict.NoInternet -> "нет интернета"
    }

    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val network = activeCellular(ctx)
        skipReason(ctx, network)?.let {
            // Said once per reason: a skip every half hour would fill the journal.
            if (WhitelistWatch.skipChanged(ctx, it)) RawLog.add("[Белые списки] фоновая проверка: пропуск ($it)")
            return Result.success()
        }
        WhitelistWatch.skipChanged(ctx, null)
        var verdict = Whitelists.probe(network)
        RawLog.add("[Белые списки] фоновая проверка: ${said(verdict)}")
        // A call that came during the look spoils its answer: dropped.
        if (Whitelists.inCall(ctx)) {
            RawLog.add("[Белые списки] фоновая проверка: пропуск (идёт звонок)")
            return Result.success()
        }
        val confirmed = WhitelistWatch.state(ctx).confirmed
        val candidate = WhitelistWatch.candidate(verdict, confirmed)
        if (candidate != null) {
            // A change is taken only when the second look says the same.
            delay(WhitelistWatch.CONFIRM_MS)
            val again = activeCellular(ctx)
            skipReason(ctx, again)?.let {
                RawLog.add("[Белые списки] фоновая проверка: пропуск ($it)")
                return Result.success()
            }
            verdict = Whitelists.probe(again)
            RawLog.add("[Белые списки] фоновая проверка: ${said(verdict)}")
            if (Whitelists.inCall(ctx)) {
                RawLog.add("[Белые списки] фоновая проверка: пропуск (идёт звонок)")
                return Result.success()
            }
            if (WhitelistWatch.candidate(verdict, confirmed) == candidate) {
                WhitelistWatch.confirm(ctx, candidate)
            }
        }
        val state = WhitelistWatch.state(ctx)
        // A look that agrees with the confirmed state is kept as the operator's latest finding.
        if (verdict != Whitelists.Verdict.NoInternet && (verdict == Whitelists.Verdict.Detected) == state.confirmed) {
            Whitelists.noteBackground(ctx, verdict)
        }
        val now = System.currentTimeMillis()
        val notice = WhitelistWatch.decide(state.notifiedState, state.notifiedAt, state.confirmed, now) ?: return Result.success()
        if (notify(ctx, notice)) {
            WhitelistWatch.told(ctx, state.confirmed, now)
            RawLog.add(
                "[Белые списки] уведомление: " +
                    if (notice == WhitelistWatch.Notice.Appeared) "появились" else "пропали"
            )
        }
        return Result.success()
    }
}
