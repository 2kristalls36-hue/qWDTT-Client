package com.wdtt.client.report

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.wdtt.client.MainActivity
import com.wdtt.client.R
import com.wdtt.client.ui.home.ReportSource
import com.wdtt.client.ui.home.ReportWindows

/**
 * The recording outside the app: an entry in the shade with «Остановить». On Android 16 it asks
 * for the system's own island (a Live Update: the chip with the running time in the status bar),
 * but only while the app is not on screen: there the app draws its own (RecordingIsland), and
 * there must not be two.
 */
internal object RecordingNotice {
    const val CHANNEL_ID = "app_recording"
    const val NOTIFICATION_ID = 0x5EF0
    const val TITLE = "Запись работы приложения"
    const val TEXT = "Приложение записывает экраны, нажатия и журнал подключения."
    const val STOP = "Остановить"

    /** Whether the app is on screen; set by the interface. */
    @Volatile private var visible = false

    fun visible(context: Context, now: Boolean) {
        if (visible == now) return
        visible = now
        (ReportRecorder.state.value as? ReportRecorder.State.On)?.let { show(context, it.since) }
    }

    fun show(context: Context, since: Long) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, TITLE, NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) },
        )
        runCatching { nm.notify(NOTIFICATION_ID, build(context, since, island = !visible)) }
    }

    fun hide(context: Context) {
        context.getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
    }

    internal fun build(context: Context, since: Long, island: Boolean): android.app.Notification {
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val open = PendingIntent.getActivity(context, NOTIFICATION_ID, Intent(context, MainActivity::class.java), flags)
        val stop = PendingIntent.getBroadcast(context, NOTIFICATION_ID, Intent(context, RecordingStopReceiver::class.java), flags)
        val b = NotificationCompat.Builder(context, CHANNEL_ID)
            .setContentTitle(TITLE)
            .setContentText(TEXT)
            .setSmallIcon(R.drawable.ic_stat_recording)
            .setColor(0xFFE53935.toInt())
            .setOngoing(true)
            .setLocalOnly(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .addAction(R.drawable.ic_stop, STOP, stop)
            // The system runs the time itself, in the shade and in the chip.
            .setWhen(since).setShowWhen(true).setUsesChronometer(true)
            // The recording ends then by itself, even if the process is gone.
            .setTimeoutAfter((since + ReportRecorder.LIMIT_MS - System.currentTimeMillis()).coerceAtLeast(1000))
        if (island) b.addExtras(android.os.Bundle().apply { putBoolean("android.requestPromotedOngoing", true) })
        return b.build()
    }
}

/** «Остановить» in the shade: the report waits when the app is opened. */
class RecordingStopReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        ReportRecorder.stop(context)?.let { ReportWindows.open.value = ReportSource.Recording(it) }
    }
}
