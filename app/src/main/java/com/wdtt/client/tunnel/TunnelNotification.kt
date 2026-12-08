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

    /** Android 16: asks the system to raise the notification to a Live Update. */
    private const val EXTRA_REQUEST_PROMOTED_ONGOING = "android.requestPromotedOngoing"
    /** Android 16: the status bar chip's text (Notification.EXTRA_SHORT_CRITICAL_TEXT). */
    private const val EXTRA_SHORT_CRITICAL_TEXT = "android.shortCriticalText"

    fun build(context: Context, face: NotificationFace, shown: Boolean): Notification {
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
            context, 1,
            Intent(context, TunnelService::class.java).apply { action = "STOP" },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val icon = iconOf(face.icon)
        // The lock screen shows only the state: no figures, no profile, no network name.
        val public = NotificationCompat.Builder(context, NotificationHelper.TUNNEL_CHANNEL_ID)
            .setContentTitle("qWDTT Client")
            .setContentText(face.title)
            .setSmallIcon(icon)
            .setColor(face.color)
            .build()
        val b = NotificationCompat.Builder(context, NotificationHelper.TUNNEL_CHANNEL_ID)
            .setContentTitle(face.title)
            .setSmallIcon(icon)
            .setColor(face.color)
            .setOngoing(true)
            .setLocalOnly(true)
            .setContentIntent(open)
            .addAction(R.drawable.ic_stop, face.action, stop)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_DEFAULT)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(public)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
        face.text?.let { b.setContentText(it) }
        face.sub?.let { b.setSubText(it) }
        if (face.since != null) {
            // The system runs the time itself: nothing is posted each second for it.
            b.setWhen(face.since).setShowWhen(true).setUsesChronometer(true)
        } else {
            b.setShowWhen(false).setUsesChronometer(false)
        }
        if (face.progress) b.setProgress(0, 0, true)
        if (face.promoted) {
            val extras = android.os.Bundle()
            extras.putBoolean(EXTRA_REQUEST_PROMOTED_ONGOING, true)
            face.chip?.let { extras.putString(EXTRA_SHORT_CRITICAL_TEXT, it) }
            b.addExtras(extras)
        }
        return b.build()
    }

    fun iconOf(icon: NotificationFace.Icon): Int = when (icon) {
        NotificationFace.Icon.On -> R.drawable.ic_stat_on
        NotificationFace.Icon.Connecting -> R.drawable.ic_stat_connected
        NotificationFace.Icon.Paused -> R.drawable.ic_stat_paused
    }

    /**
     * Whether the system lets this app's notifications be raised to Live Updates (Android 16;
     * the user can turn it off per app). Null below Android 16 or when it cannot be asked.
     */
    fun promotionAllowed(context: Context): Boolean? {
        if (Build.VERSION.SDK_INT < 36) return null
        val nm = context.getSystemService(NotificationManager::class.java) ?: return null
        return runCatching { nm.javaClass.getMethod("canPostPromotedNotifications").invoke(nm) as Boolean }.getOrNull()
    }
}
