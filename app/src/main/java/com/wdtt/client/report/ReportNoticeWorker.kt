package com.wdtt.client.report

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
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
import java.util.concurrent.TimeUnit

class ReportNoticeWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    companion object {
        const val CHANNEL = "report-answers"

        fun schedule(context: Context) {
            if (!ReportSender.available) return
            val work = PeriodicWorkRequestBuilder<ReportNoticeWorker>(24, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            try {
                WorkManager.getInstance(context).enqueueUniquePeriodicWork(CHANNEL, ExistingPeriodicWorkPolicy.KEEP, work)
            } catch (_: IllegalStateException) {
                // WorkManager may be absent in local tests.
            }
        }

        fun cancel(context: Context, n: Int) {
            runCatching { context.getSystemService(NotificationManager::class.java).cancel(CHANNEL, n) }
        }

        /** Never put the report, device details or free-form replies on the lock screen. */
        internal fun show(context: Context, changed: Map<Int, ReportAnswers.Answer>) {
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) return
            val nm = context.getSystemService(NotificationManager::class.java)
            if (!nm.areNotificationsEnabled()) return
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Ответы на отчёты", NotificationManager.IMPORTANCE_DEFAULT))
            for ((n, answer) in changed) {
                val status = when (answer.state) {
                    ReportAnswers.State.Working -> "В работе"
                    ReportAnswers.State.Fixed -> "Исправлено в версии ${answer.version}"
                    ReportAnswers.State.Reviewed -> "Рассмотрен"
                }
                val open = PendingIntent.getActivity(
                    context, n, Intent(context, MainActivity::class.java).setAction(MainActivity.ACTION_OPEN_REPORT)
                        .putExtra("number", n).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
                val notice = NotificationCompat.Builder(context, CHANNEL)
                    .setSmallIcon(R.drawable.ic_stat_connected)
                    .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                    .setContentTitle("Отчёт №$n · $status")
                    .setContentText("Откройте отчёт, чтобы прочитать ответ.")
                    .setContentIntent(open).setAutoCancel(true).build()
                try { nm.notify(CHANNEL, n, notice) } catch (_: SecurityException) { return }
            }
        }
    }

    override suspend fun doWork(): Result {
        if (!ReportSender.available) return Result.success()
        SentReports.load(applicationContext)
        val numbers = SentReports.list.value.map { it.number }.toSet()
        if (numbers.isNotEmpty()) ReportAnswers.refresh(applicationContext, numbers)
        return Result.success()
    }
}
