package com.wdtt.client.lite

import android.Manifest
import android.app.Notification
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
import com.wdtt.client.MainActivity
import com.wdtt.client.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File

/**
 * The download of an update, kept apart from the screens: it goes on when another tab is
 * opened, and while the app is put away as long as its process runs (always while the
 * connection is on: the VPN service keeps it). It is done in the app itself, as in 1.2,
 * not in a service of its own: 1.3 test builds that downloaded in a foreground service and
 * opened the installer from it were blocked by Play Protect as harmful, 1.2 was not.
 *
 * The installer is opened only from the screen (UpdateSection), never from here; when the
 * file is ready while the app is away, a notification opens the app at «Обновления».
 */
object UpdateDownload {
    sealed interface State {
        data object Idle : State
        data class Running(val version: String, val fraction: Float) : State
        data class Done(val version: String, val file: File) : State
        data class Failed(val message: String) : State
    }

    const val CHANNEL_ID = "update_download"
    const val RESULT_ID = 0x5EEF

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state

    /** How the file is fetched; replaced in tests. */
    @Volatile internal var fetch: (Context, AppUpdate.Release) -> Flow<AppUpdate.Download> = AppUpdate::download

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val running: Boolean get() = _state.value is State.Running

    /** Starts the download unless one is already going. */
    fun start(context: Context, release: AppUpdate.Release) {
        if (running) return
        val app = context.applicationContext
        _state.value = State.Running(release.version, 0f)
        scope.launch {
            try {
                fetch(app, release).collect { d ->
                    when (d) {
                        is AppUpdate.Download.Progress -> _state.value = State.Running(release.version, d.fraction)
                        is AppUpdate.Download.Done -> {
                            _state.value = State.Done(release.version, d.file)
                            if (MainActivity.activeActivities == 0) notifyIfAllowed(app, ready(app, release.version))
                        }
                        is AppUpdate.Download.Error -> {
                            _state.value = State.Failed(d.message)
                            if (MainActivity.activeActivities == 0) notifyIfAllowed(app, failed(app, d.message))
                        }
                    }
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                RawLog.add("[UPDATE] download: ${e.javaClass.simpleName}: ${e.message}")
            }
            // The flow ended without a result: the screen offers the download again.
            if (running) _state.value = State.Failed("Не удалось скачать обновление.")
        }
    }

    /** The error has been shown: back to the idle state. */
    fun acknowledge() {
        if (_state.value is State.Failed) _state.value = State.Idle
    }

    internal fun set(state: State) { _state.value = state }

    private fun ensureChannel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Загрузка обновления", NotificationManager.IMPORTANCE_LOW))
        }
    }

    /** Opens the app at «Обновления»; the installer is opened from there, on a tap. */
    private fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
        context, RESULT_ID,
        Intent(context, MainActivity::class.java)
            .setAction(MainActivity.ACTION_OPEN_UPDATES)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun ready(context: Context, version: String) = NotificationCompat.Builder(context, CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_stat_connected)
        .setContentTitle("Обновление загружено")
        .setContentText("Версия $version готова к установке.")
        .setContentIntent(openApp(context))
        .setAutoCancel(true)
        .build()

    private fun failed(context: Context, message: String) = NotificationCompat.Builder(context, CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_stat_connected)
        .setContentTitle("Обновление не загружено")
        .setContentText(message)
        .setContentIntent(openApp(context))
        .setAutoCancel(true)
        .build()

    private fun notifyIfAllowed(context: Context, notification: Notification) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        ensureChannel(context)
        runCatching { NotificationManagerCompat.from(context).notify(RESULT_ID, notification) }
    }
}
