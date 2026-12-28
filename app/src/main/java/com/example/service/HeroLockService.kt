package com.example.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.HeroApplication
import com.example.MainActivity
import com.example.R
import com.example.data.PermissionChecker
import com.example.data.SessionLockManager
import com.example.ui.lock.LockScreenActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Foreground Service that monitors the current foreground app every 500ms via UsageStatsManager.
 * Clears all unlocked sessions on screen off and re-locks apps left for > 30 seconds.
 */
class HeroLockService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var monitorJob: Job? = null
    private var lastDetectedPackage: String? = null
    private var lastLaunchAttemptMs: Long = 0L

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                SessionLockManager.clearAllSessions()
                lastDetectedPackage = null
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        _isRunning.value = true
        registerReceiver(screenOffReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        startMonitoringLoop()
        return START_STICKY
    }

    private fun startMonitoringLoop() {
        if (monitorJob?.isActive == true) return

        val app = application as HeroApplication
        val repository = app.repository
        val excludedPackages = repository.appsProvider.getExcludedPackages()
        val homePackage = resolveHomePackage()

        monitorJob = serviceScope.launch {
            while (isActive) {
                val settings = repository.settingsFlow.value
                if (!settings.protectionEnabled) {
                    delay(POLL_INTERVAL_MS)
                    continue
                }

                if (!PermissionChecker.hasUsageAccess(this@HeroLockService)) {
                    delay(1000L)
                    continue
                }

                val foregroundPkg = detectForegroundPackage()
                val now = System.currentTimeMillis()

                if (!foregroundPkg.isNullOrBlank()) {
                    lastDetectedPackage = foregroundPkg

                    // Do not interrupt active Accessibility auto-wipe running inside Settings
                    if (TrapWipeExecutor.isWipeInProgress) {
                        delay(POLL_INTERVAL_MS)
                        continue
                    }

                    // Immediately re-lock any unlocked app once the user genuinely leaves it
                    // (while ignoring finishing LockScreenActivity right after unlock)
                    SessionLockManager.onForegroundChanged(foregroundPkg, packageName, homePackage, now)

                    val isExcluded = foregroundPkg in excludedPackages
                    if (!isExcluded) {
                        val lockedSet = repository.getLockedPackageNames()
                        if (foregroundPkg in lockedSet &&
                            !SessionLockManager.isUnlocked(foregroundPkg) &&
                            !SessionLockManager.wasJustUnlocked(foregroundPkg, now) &&
                            now - lastLaunchAttemptMs > 850L
                        ) {
                            lastLaunchAttemptMs = now
                            launchLockScreen(foregroundPkg)
                        }
                    }
                }

                delay(POLL_INTERVAL_MS)
            }
        }
    }

    private fun detectForegroundPackage(): String? {
        val usm = getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return null
        val endTime = System.currentTimeMillis()
        val beginTime = endTime - 10_000L

        var latestPkg: String? = null
        var latestTime = 0L

        val events = runCatching { usm.queryEvents(beginTime, endTime) }.getOrNull()
        if (events != null) {
            val event = UsageEvents.Event()
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                val isForegroundEvent =
                    event.eventType == UsageEvents.Event.ACTIVITY_RESUMED ||
                        @Suppress("DEPRECATION")
                        (event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND)
                if (isForegroundEvent && event.timeStamp >= latestTime) {
                    latestTime = event.timeStamp
                    latestPkg = event.packageName
                }
            }
        }

        if (latestPkg != null) return latestPkg

        // Fallback using aggregated usage stats
        val stats = runCatching {
            usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, endTime - 60_000L, endTime)
        }.getOrNull()
        val recent = stats?.maxByOrNull { it.lastTimeUsed }
        return recent?.packageName ?: lastDetectedPackage
    }

    private fun resolveHomePackage(): String? {
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.resolveActivity(
                homeIntent,
                android.content.pm.PackageManager.ResolveInfoFlags.of(
                    android.content.pm.PackageManager.MATCH_DEFAULT_ONLY.toLong()
                )
            )
        } else {
            @Suppress("DEPRECATION")
            packageManager.resolveActivity(homeIntent, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
        }
        return info?.activityInfo?.packageName
    }

    private fun launchLockScreen(targetPackage: String) {
        SessionLockManager.currentLockScreenPackage = targetPackage
        // Show instant native black/gold shield curtain to eliminate black transition lag before PIN draws
        TrapFreezeOverlay.showInstantLockCurtain(this)
        val intent = LockScreenActivity.createIntent(this, targetPackage, isDummyTest = false)
        runCatching { startActivity(intent) }
    }

    private fun buildNotification(): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, HeroApplication.CHANNEL_PROTECTION)
            .setSmallIcon(R.drawable.ic_hero_shield)
            .setContentTitle(getString(R.string.protection_notif_title))
            .setContentText(getString(R.string.protection_notif_text))
            .setContentIntent(openAppIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    override fun onDestroy() {
        _isRunning.value = false
        monitorJob?.cancel()
        serviceScope.cancel()
        runCatching { unregisterReceiver(screenOffReceiver) }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val POLL_INTERVAL_MS = 500L
        private const val NOTIFICATION_ID = 1001
        const val ACTION_START = "com.hero.applock.ACTION_START"
        const val ACTION_STOP = "com.hero.applock.ACTION_STOP"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        fun start(context: Context) {
            val intent = Intent(context, HeroLockService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, HeroLockService::class.java).apply {
                action = ACTION_STOP
            }
            context.stopService(intent)
        }
    }
}
