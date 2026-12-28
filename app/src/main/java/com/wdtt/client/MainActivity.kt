package com.wdtt.client

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.wdtt.client.lite.StartupSettings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import com.wdtt.client.ui.AppRoot
import com.wdtt.client.ui.theme.ArdttTheme

class MainActivity : ComponentActivity() {

    // The battery exemption is asked once, after the first connection (BatteryExemption).
    private val notificationLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    /** VPN consent lives on the Activity so it survives tab switches. */
    @Volatile
    private var pendingAfterVpnGranted: (() -> Unit)? = null

    private val vpnPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        val cont = pendingAfterVpnGranted
        pendingAfterVpnGranted = null
        if (cont == null) return@registerForActivityResult
        if (android.net.VpnService.prepare(this) == null) {
            cont()
        } else {
            TunnelManager.cancelConnectingIfNeeded()
            Toast.makeText(this, "Разрешение на VPN не выдано.", Toast.LENGTH_SHORT).show()
        }
    }

    fun prepareVpnThen(onGranted: () -> Unit) {
        val vpnIntent = android.net.VpnService.prepare(this)
        if (vpnIntent != null) {
            pendingAfterVpnGranted = onGranted
            vpnPermissionLauncher.launch(vpnIntent)
        } else {
            onGranted()
        }
    }

    companion object {
        var activeActivities = 0
        var isForeground: Boolean
            get() = activeActivities > 0
            @Suppress("UNUSED_PARAMETER") set(value) {}

        var currentActivity: MainActivity? = null

        /** Link or file opened from outside (qwdtt://, .qwdtt, .conf), waiting for import. */
        val pendingFileUri = mutableStateOf<Uri?>(null)

        /** The update notification was tapped: «Настройки» → «Обновления». */
        const val ACTION_OPEN_UPDATES = "com.wdtt.client.OPEN_UPDATES"
        val pendingUpdates = mutableStateOf(false)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        when (intent?.action) {
            AppShortcuts.ACTION_START_TUNNEL -> {
                if (!TunnelManager.running.value && !TunnelManager.isConnecting.value) {
                    prepareVpnThen { TunnelControl.startFromSavedSettings(applicationContext) }
                }
            }
            AppShortcuts.ACTION_STOP_TUNNEL -> TunnelControl.stop(applicationContext)
            Intent.ACTION_VIEW -> intent.data?.let { pendingFileUri.value = it }
            ACTION_OPEN_UPDATES -> pendingUpdates.value = true
        }
    }

    override fun onStart() {
        super.onStart()
        activeActivities++
        currentActivity = this
        VkAuthWebViewManager.checkAndShowPendingAuth(this)
    }

    override fun onStop() {
        super.onStop()
        activeActivities--
        if (currentActivity == this) currentActivity = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Phones stay upright (the manifest); a tablet or an unfolded foldable turns with the
        // device, its screens laid out for a wide window (Adaptive).
        if (resources.configuration.smallestScreenWidthDp >= 600) {
            requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_FULL_USER
        }
        enableEdgeToEdge()
        NotificationHelper.ensureTunnelChannel(this)
        // A window put together again (a turned tablet, a return from the recent apps after the
        // process was stopped) brings the intent it was first opened with: already carried out.
        val fromHistory = (intent?.flags ?: 0) and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (savedInstanceState == null && !fromHistory) handleIncomingIntent(intent)

        // The first frame waits for the saved theme, power level and glass (at most three seconds;
        // the window's own background shows meanwhile): the app opens as it was left, without
        // showing the defaults first and jumping to the saved values.
        lifecycleScope.launch {
            StartupSettings.load(applicationContext, opensPlain = intent?.action == Intent.ACTION_MAIN)
            // The question about notifications comes after the welcome film, not over it.
            launch {
                androidx.compose.runtime.snapshotFlow { com.wdtt.client.ui.welcome.WelcomeShow.open }.first { !it }
                requestNotifications()
            }
            // The shapes of the New Year train are worked out aside, not in its first frame.
            val festive = BuildConfig.FESTIVE_PREVIEW ||
                com.wdtt.client.ui.festive.FestiveCalendar.isActive(java.time.LocalDate.now())
            if (festive && StartupSettings.simpleMode != true) {
                launch(kotlinx.coroutines.Dispatchers.Default) { runCatching { com.wdtt.client.ui.festive.SleighTrain.prepare() } }
            }
        }
        val started = android.os.SystemClock.uptimeMillis()
        val content = findViewById<android.view.View>(android.R.id.content)
        content.viewTreeObserver.addOnPreDrawListener(object : android.view.ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                val go = StartupSettings.ready || android.os.SystemClock.uptimeMillis() - started > 3000
                if (go) content.viewTreeObserver.removeOnPreDrawListener(this)
                return go
            }
        })

        setContent {
            val settingsStore = remember { SettingsStore(this) }
            val savedTheme by settingsStore.themeMode.collectAsStateWithLifecycle(initialValue = null)
            val themeMode = savedTheme ?: StartupSettings.themeMode ?: "system"
            androidx.compose.runtime.LaunchedEffect(savedTheme) { StartupSettings.keep(themeMode = savedTheme) }
            ArdttTheme(themeMode = themeMode) {
                AppRoot(settingsStore = settingsStore)
            }
        }
    }

    private fun requestNotifications() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
