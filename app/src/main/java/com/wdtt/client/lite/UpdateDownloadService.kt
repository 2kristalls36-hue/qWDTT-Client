package com.wdtt.client.lite

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.wdtt.client.MainActivity
import com.wdtt.client.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File

/**
 * The download of an update, kept apart from the screens: it goes on when another tab
 * is opened or the app is put away (a foreground service with a progress notification,
 * so Android does not freeze it). At the end the installer opens if the app is on the
 * screen; otherwise a notification says the update is ready and opens it on a tap.
 */
object UpdateDownload {
    sealed interface State {
        data object Idle : State
        data class Running(val version: String, val fraction: Float) : State
        data class Done(val version: String, val file: File) : State
        data class Failed(val message: String) : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state

    /** The release the service is to download (same process). */
    @Volatile internal var pending: AppUpdate.Release? = null

    /** How the file is fetched; replaced in tests. */
    @Volatile internal var fetch: (Context, AppUpdate.Release) -> Flow<AppUpdate.Download> = AppUpdate::download

    val running: Boolean get() = _state.value is State.Running

    /** Starts the download unless one is already going. */
    fun start(context: Context, release: AppUpdate.Release) {
        if (running) return
        pending = release
        _state.value = State.Running(release.version, 0f)
        val intent = Intent(context, UpdateDownloadService::class.java)
        runCatching { ContextCompat.startForegroundService(context, intent) }
            .onFailure {
                RawLog.add("[UPDATE] download service not started: ${it.javaClass.simpleName}: ${it.message}")
                _state.value = State.Failed("Не удалось скачать обновление.")
            }
    }

    /** The error has been shown: back to the idle state. */
    fun acknowledge() {
        if (_state.value is State.Failed) _state.value = State.Idle
    }

    internal fun set(state: State) { _state.value = state }
}

class UpdateDownloadService : Service() {

    companion object {
        const val CHANNEL_ID = "update_download"
        private const val PROGRESS_ID = 0x5EEE
        const val RESULT_ID = 0x5EEF
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val release = UpdateDownload.pending
        ensureChannel()
        ServiceCompat.startForeground(
            this, PROGRESS_ID, progress(release?.version.orEmpty(), 0f),
            if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0,
        )
        if (release == null || job?.isActive == true) {
            if (release == null) stopSelf()
            return START_NOT_STICKY
        }
        job = scope.launch {
            var lastPercent = -1
            UpdateDownload.fetch(applicationContext, release).collect { d ->
                when (d) {
                    is AppUpdate.Download.Progress -> {
                        UpdateDownload.set(UpdateDownload.State.Running(release.version, d.fraction))
                        val percent = (d.fraction * 100).toInt()
                        if (percent != lastPercent) {
                            lastPercent = percent
                            notifyIfAllowed(PROGRESS_ID, progress(release.version, d.fraction))
                        }
                    }
                    is AppUpdate.Download.Done -> {
                        UpdateDownload.set(UpdateDownload.State.Done(release.version, d.file))
                        finish()
                        if (MainActivity.activeActivities > 0) {
                            runCatching { AppUpdate.install(applicationContext, d.file) }
                        } else {
                            notifyIfAllowed(RESULT_ID, ready(release.version, d.file))
                        }
                    }
                    is AppUpdate.Download.Error -> {
                        UpdateDownload.set(UpdateDownload.State.Failed(d.message))
                        finish()
                        if (MainActivity.activeActivities == 0) notifyIfAllowed(RESULT_ID, failed(d.message))
                    }
                }
            }
            // The flow ended without a result (should not happen): do not stay in the foreground.
            if (UpdateDownload.running) {
                UpdateDownload.set(UpdateDownload.State.Failed("Не удалось скачать обновление."))
                finish()
            }
        }
        return START_NOT_STICKY
    }

    private fun finish() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        // Stopped by the system in the middle: the screen offers the download again.
        if (UpdateDownload.running) UpdateDownload.set(UpdateDownload.State.Failed("Не удалось скачать обновление."))
        super.onDestroy()
    }

    private fun ensureChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Загрузка обновления", NotificationManager.IMPORTANCE_LOW))
        }
    }

    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        this, PROGRESS_ID,
        Intent(this, MainActivity::class.java)
            .setAction(MainActivity.ACTION_OPEN_UPDATES)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun progress(version: String, fraction: Float) = NotificationCompat.Builder(this, CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_stat_connected)
        .setContentTitle("Загрузка обновления")
        .setContentText(if (version.isEmpty()) "" else "Версия $version")
        .setProgress(100, (fraction * 100).toInt().coerceIn(0, 100), fraction <= 0f)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setContentIntent(openApp())
        .build()

    private fun ready(version: String, file: File) = NotificationCompat.Builder(this, CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_stat_connected)
        .setContentTitle("Обновление загружено")
        .setContentText("Версия $version готова к установке.")
        .setContentIntent(
            PendingIntent.getActivity(
                this, RESULT_ID, installIntent(file),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        )
        .setAutoCancel(true)
        .build()

    private fun failed(message: String) = NotificationCompat.Builder(this, CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_stat_connected)
        .setContentTitle("Обновление не загружено")
        .setContentText(message)
        .setContentIntent(openApp())
        .setAutoCancel(true)
        .build()

    private fun installIntent(file: File): Intent {
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        return Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    private fun notifyIfAllowed(id: Int, notification: android.app.Notification) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        runCatching { NotificationManagerCompat.from(this).notify(id, notification) }
    }
}
