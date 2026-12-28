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
import android.content.pm.PackageManager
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
 * Foreground Service polling foreground app (500ms normal, 250ms while TrapPending=true).
 * - Handles ACTION_SCREEN_OFF, ACTION_SCREEN_ON, ACTION_USER_PRESENT so locking the phone
 *   NEVER cancels TrapPending and unlocking resumes the trap immediately under Freeze Overlay.
 * - During TrapPending, opening the target app skips PIN and resumes trap immediately.
 */
class HeroLockService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var monitorJob: Job? = null
    private var lastDetectedPackage: String? = null
    private var lastLaunchAttemptMs: Long = 0L

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val app = application as HeroApplication
            val repository = app.repository
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    SessionLockManager.clearAllSessions()
                    TrapFreezeOverlay.hideInstantLockCurtain()
                    lastDetectedPackage = null
                    // Locking phone MUST NOT cancel TrapPending!
                    if (repository.prefs.isTrapPending()) {
                        TrapWipeExecutor.logLifecycleEvent(
                            repository,
                            "Screen locked during trap",
                            "ACTION_SCREEN_OFF received. TrapPending kept active; will resume on unlock."
                        )
                    }
                }

                Intent.ACTION_SCREEN_ON -> {
                    if (repository.prefs.isTrapPending()) {
                        TrapFreezeOverlay.show(this@HeroLockService)
                        TrapWipeExecutor.logLifecycleEvent(
                            repository,
                            "Screen turned on during trap",
                            "ACTION_SCREEN_ON received. Showing freeze overlay."
                        )
                    }
                }

                Intent.ACTION_USER_PRESENT -> {
                    if (repository.prefs.isTrapPending()) {
                        TrapWipeExecutor.logLifecycleEvent(
                            repository,
                            "Screen unlocked, resuming trap",
                            "ACTION_USER_PRESENT received. Immediately showing freeze overlay & resuming trap."
                        )
                        TrapWipeExecutor.resumePendingTrap(
                            context = this@HeroLockService,
                            repository = repository,
                            reason = "Screen unlocked, resuming trap"
                        )
                    }
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        _isRunning.value = true
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        registerReceiver(screenReceiver, filter)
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

        // Auto-resume any persisted TrapPending on service/process restart!
        val app = application as HeroApplication
        if (app.repository.prefs.isTrapPending() && !TrapWipeExecutor.isWipeInProgress) {
            TrapWipeExecutor.resumePendingTrap(
                context = this,
                repository = app.repository,
                reason = "Service restarted with TrapPending=true"
            )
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
                val trapPending = settings.trapPending.pending
                val pollDelay = if (trapPending || TrapWipeExecutor.isWipeInProgress) TRAP_POLL_INTERVAL_MS else POLL_INTERVAL_MS

                if (!settings.protectionEnabled && !trapPending) {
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

                    // During active TrapPending, enforce anti-escape & NEVER show PIN for trapped app!
                    if (trapPending || TrapWipeExecutor.isWipeInProgress) {
                        val targetPkg = settings.trapPending.targetPackage
                        if (foregroundPkg == targetPkg) {
                            TrapFreezeOverlay.show(this@HeroLockService)
                            TrapWipeExecutor.resumePendingTrap(
                                context = this@HeroLockService,
                                repository = repository,
                                reason = "Target app opened during TrapPending"
                            )
                        } else {
                            TrapWipeExecutor.onForegroundPackageObserved(
                                observedPkg = foregroundPkg,
                                contextOverride = this@HeroLockService,
                                repoOverride = repository
                            )
                        }
                        delay(pollDelay)
                        continue
                    }

                    // Normal lock mode: immediately re-lock on genuine exit (double-PIN protected)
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

                delay(pollDelay)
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
                PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong())
            )
        } else {
            @Suppress("DEPRECATION")
            packageManager.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
        }
        return info?.activityInfo?.packageName
    }

    private fun launchLockScreen(targetPackage: String) {
        SessionLockManager.currentLockScreenPackage = targetPackage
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
        runCatching { unregisterReceiver(screenReceiver) }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val POLL_INTERVAL_MS = 500L
        private const val TRAP_POLL_INTERVAL_MS = 250L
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
