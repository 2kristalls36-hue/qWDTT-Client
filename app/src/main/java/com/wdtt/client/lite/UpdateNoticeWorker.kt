package com.wdtt.client.lite

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.wdtt.client.MainActivity
import com.wdtt.client.R
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/**
 * Once a day, with a network: looks for a newer release and says so once per version
 * with a notification; a tap opens «Настройки» → «Обновления». Off with «Сообщать о
 * новых версиях» in that section.
 */
class UpdateNoticeWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    companion object {
        private const val WORK_NAME = "update-notice"
        const val CHANNEL_ID = "updates"
        const val NOTIFICATION_ID = 0x5EED

        const val WHERE = "Установить обновление можно в разделе «Настройки» → «Обновления»."

        fun title(version: String) = "Доступна версия $version"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<UpdateNoticeWorker>(24, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
                .build()
            try {
                WorkManager.getInstance(context)
                    .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
            } catch (_: IllegalStateException) {
                // WorkManager is not initialized (no startup provider, e.g. in JVM tests).
            }
        }

        /** Whether to tell about [available]: on, newer than installed, not told yet. */
        internal fun due(enabled: Boolean, available: String?, toldFor: String?): Boolean =
            enabled && available != null && available != toldFor

        /**
         * Checks for a newer release and tells about it once per version, when the notices are on.
         * Returns the check result, or null when the notices are off or the check is not due yet.
         * Only a notification: nothing is downloaded or installed here.
         */
        suspend fun checkAndNotify(ctx: Context, onlyIfDue: Boolean): AppUpdate.Check? {
            val lite = LiteSettings(ctx)
            val enabled = lite.updateNotices.first()
            if (!enabled) return null
            val result = if (onlyIfDue) AppUpdate.checkIfDue(ctx) ?: return null else AppUpdate.check(ctx)
            val release = (result as? AppUpdate.Check.Available)?.release
            if (due(enabled, release?.version, lite.updateToldFor()) && notify(ctx, release!!)) {
                lite.saveUpdateToldFor(release.version)
            }
            return result
        }

        /** The version is installed (or the notices are off): its notice goes away. */
        fun clear(context: Context) {
            runCatching { NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID) }
        }

        /** Shows the notice; false when notifications are not allowed. */
        internal fun notify(ctx: Context, release: AppUpdate.Release): Boolean {
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) return false
            val nm = ctx.getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL_ID, "Обновления", NotificationManager.IMPORTANCE_DEFAULT)
                )
            }
            val open = PendingIntent.getActivity(
                ctx, NOTIFICATION_ID,
                Intent(ctx, MainActivity::class.java)
                    .setAction(MainActivity.ACTION_OPEN_UPDATES)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            // Expanded: what the version brings, then where to install it.
            val brief = ReleaseNotes.brief(release.notes, limit = 5)
            val big = (brief + WHERE).joinToString("\n")
            val notification = NotificationCompat.Builder(ctx, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_connected)
                .setContentTitle(title(release.version))
                .setContentText(WHERE)
                .setStyle(NotificationCompat.BigTextStyle().bigText(big))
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

    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val result = checkAndNotify(ctx, onlyIfDue = false) ?: return Result.success()
        return if (result is AppUpdate.Check.Failed) Result.retry() else Result.success()
    }
}
