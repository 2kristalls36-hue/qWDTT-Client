package com.wdtt.client

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat

/**
 * The connection's notification. Shown: the state and «Отключить» in the shade. Hidden
 * («Уведомление о подключении» off in the settings): Android does not let a running
 * connection go without a notification, so only a silent entry with the app's name is
 * left, on a channel of the least importance (the system keeps it among the silent ones),
 * with no state and no button. As in ARDTT.
 */
internal object TunnelNotification {
    /** The channel of the hidden entry; the shown one is [NotificationHelper.TUNNEL_CHANNEL_ID]. */
    const val HIDDEN_CHANNEL_ID = "wdtt_tunnel_hidden_v1"
    const val HIDDEN_CHANNEL_NAME = "Подключение без уведомления"

    fun ensureHiddenChannel(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(HIDDEN_CHANNEL_ID) != null) return
        nm.createNotificationChannel(
            NotificationChannel(HIDDEN_CHANNEL_ID, HIDDEN_CHANNEL_NAME, NotificationManager.IMPORTANCE_MIN).apply {
                description = "Беззвучная запись на время подключения, когда уведомление о подключении выключено в настройках приложения."
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
                enableLights(false)
                lockscreenVisibility = Notification.VISIBILITY_SECRET
            },
        )
    }

    fun build(
        context: Context,
        text: String,
        shown: Boolean,
        actionName: String = "STOP",
        actionTitle: String = "Отключить",
    ): Notification {
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        if (!shown) {
            ensureHiddenChannel(context)
            return NotificationCompat.Builder(context, HIDDEN_CHANNEL_ID)
                .setContentTitle("qWDTT Client")
                .setSmallIcon(R.drawable.ic_stat_connected)
                .setContentIntent(open)
                .setOngoing(true)
                .setLocalOnly(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setShowWhen(false)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setVisibility(NotificationCompat.VISIBILITY_SECRET)
                .setPriority(NotificationCompat.PRIORITY_MIN)
                // Not shown at all in the first seconds of the start.
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_DEFERRED)
                .build()
        }
        val stop = PendingIntent.getService(
            context, if (actionName == "STOP") 1 else 2,
            Intent(context, TunnelService::class.java).apply { action = actionName },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(context, NotificationHelper.TUNNEL_CHANNEL_ID)
            .setContentTitle("qWDTT")
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_stat_connected)
            .setOngoing(true)
            .setLocalOnly(true)
            .setContentIntent(open)
            .addAction(R.drawable.ic_stop, actionTitle, stop)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_DEFAULT)
            // Public: seen on the lock screen too.
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(true)
            .setUsesChronometer(false)
            .setWhen(System.currentTimeMillis())
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
    }
}
