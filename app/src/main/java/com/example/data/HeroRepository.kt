package com.example.data

import com.example.data.local.HeroDatabase
import com.example.data.local.IntruderLogEntity
import com.example.data.local.LockedAppEntity
import com.example.data.local.TrapDebugLogEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

class HeroRepository(
    database: HeroDatabase,
    val prefs: HeroPreferences,
    val appsProvider: InstalledAppsProvider
) {
    private val lockedAppDao = database.lockedAppDao()
    private val intruderLogDao = database.intruderLogDao()
    private val debugLogDao = database.trapDebugLogDao()

    val settingsFlow: StateFlow<HeroSettingsSnapshot> = prefs.settingsFlow
    val lockedAppsFlow: Flow<List<LockedAppEntity>> = lockedAppDao.observeLockedApps()
    val lockedCountFlow: Flow<Int> = lockedAppDao.observeLockedCount()
    val intruderLogsFlow: Flow<List<IntruderLogEntity>> = intruderLogDao.observeLogs()
    val trapCountFlow: Flow<Int> = intruderLogDao.observeTrapCount()
    val totalAttemptsFlow: Flow<Int> = intruderLogDao.observeTotalAttemptsCount()
    val debugLogsFlow: Flow<List<TrapDebugLogEntity>> = debugLogDao.observeDebugLogs()

    suspend fun getLockedPackageNames(): Set<String> = withContext(Dispatchers.IO) {
        lockedAppDao.getLockedPackageNames().toSet()
    }

    suspend fun toggleAppLock(packageName: String, appName: String, locked: Boolean) {
        withContext(Dispatchers.IO) {
            if (locked) {
                lockedAppDao.insertLockedApp(LockedAppEntity(packageName, appName))
            } else {
                lockedAppDao.deleteLockedApp(packageName)
                SessionLockManager.forceRelockPackage(packageName)
            }
        }
    }

    suspend fun removeLockedApp(packageName: String) {
        withContext(Dispatchers.IO) {
            lockedAppDao.deleteLockedApp(packageName)
            SessionLockManager.forceRelockPackage(packageName)
        }
    }

    suspend fun loadInstalledApps(): List<InstalledAppInfo> = withContext(Dispatchers.IO) {
        val locked = lockedAppDao.getLockedPackageNames().toSet()
        appsProvider.loadLaunchableApps(locked)
    }

    suspend fun logIntruderEvent(
        targetPackage: String,
        wrongAttempts: Int,
        trapTriggered: Boolean,
        actionTaken: String,
        notes: String = ""
    ) {
        withContext(Dispatchers.IO) {
            val label = appsProvider.getAppLabel(targetPackage)
            intruderLogDao.insertLog(
                IntruderLogEntity(
                    targetPackage = targetPackage,
                    targetAppName = label,
                    wrongAttempts = wrongAttempts,
                    trapTriggered = trapTriggered,
                    actionTaken = actionTaken,
                    notes = notes
                )
            )
        }
    }

    suspend fun logTrapStep(
        sessionId: String,
        stepNumber: Int,
        stepTitle: String,
        detail: String,
        status: String = "INFO"
    ) {
        withContext(Dispatchers.IO) {
            debugLogDao.insertStep(
                TrapDebugLogEntity(
                    sessionId = sessionId,
                    stepNumber = stepNumber,
                    stepTitle = stepTitle,
                    detail = detail,
                    status = status
                )
            )
        }
    }

    suspend fun clearIntruderLogs() = withContext(Dispatchers.IO) {
        intruderLogDao.clearAll()
    }

    suspend fun clearDebugLogs() = withContext(Dispatchers.IO) {
        debugLogDao.clearAll()
    }
}
