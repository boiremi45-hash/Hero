package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.HeroApplication
import com.example.data.HeroSettingsSnapshot
import com.example.data.InstalledAppInfo
import com.example.data.PermissionChecker
import com.example.data.PermissionStatus
import com.example.data.TrapAction
import com.example.data.local.IntruderLogEntity
import com.example.data.local.TrapDebugLogEntity
import com.example.service.HeroLockService
import com.example.service.TrapWipeExecutor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class HeroViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as HeroApplication
    val repository = app.repository

    val settings: StateFlow<HeroSettingsSnapshot> = repository.settingsFlow
    val serviceRunning: StateFlow<Boolean> = HeroLockService.isRunning

    val lockedCount: StateFlow<Int> = repository.lockedCountFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val intruderLogs: StateFlow<List<IntruderLogEntity>> = repository.intruderLogsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val trapCount: StateFlow<Int> = repository.trapCountFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val totalAttempts: StateFlow<Int> = repository.totalAttemptsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val debugLogs: StateFlow<List<TrapDebugLogEntity>> = repository.debugLogsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _permissions = MutableStateFlow(PermissionChecker.checkAll(application))
    val permissions: StateFlow<PermissionStatus> = _permissions.asStateFlow()

    private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppInfo>> = _installedApps.asStateFlow()

    private val _appsLoading = MutableStateFlow(false)
    val appsLoading: StateFlow<Boolean> = _appsLoading.asStateFlow()

    private val _sessionOwnerUnlocked = MutableStateFlow(false)
    val sessionOwnerUnlocked: StateFlow<Boolean> = _sessionOwnerUnlocked.asStateFlow()

    init {
        refreshApps()
        if (settings.value.protectionEnabled && !HeroLockService.isRunning.value) {
            HeroLockService.start(application)
        }
    }

    fun hasRealPin(): Boolean = repository.prefs.hasRealPin()

    fun refreshPermissions() {
        _permissions.value = PermissionChecker.checkAll(getApplication())
    }

    fun refreshApps() {
        viewModelScope.launch {
            _appsLoading.value = true
            _installedApps.value = repository.loadInstalledApps()
            _appsLoading.value = false
        }
    }

    fun toggleAppLock(appInfo: InstalledAppInfo, locked: Boolean) {
        viewModelScope.launch {
            repository.toggleAppLock(appInfo.packageName, appInfo.appName, locked)
            _installedApps.value = _installedApps.value.map {
                if (it.packageName == appInfo.packageName) it.copy(isLocked = locked) else it
            }.sortedWith(
                compareByDescending<InstalledAppInfo> { it.isLocked }
                    .thenBy { it.appName.lowercase() }
            )
        }
    }

    fun setProtectionEnabled(enabled: Boolean) {
        repository.prefs.setProtectionEnabled(enabled)
        if (enabled) {
            HeroLockService.start(getApplication())
        } else {
            HeroLockService.stop(getApplication())
        }
    }

    fun completeOnboarding(realPin: String, biometricEnabled: Boolean) {
        repository.prefs.setRealPin(realPin)
        repository.prefs.setBiometricEnabled(biometricEnabled)
        repository.prefs.setOnboardingDone(true)
        repository.prefs.setProtectionEnabled(true)
        HeroLockService.start(getApplication())
        _sessionOwnerUnlocked.value = true
        refreshPermissions()
    }

    fun verifyRealPin(candidate: String): Boolean = repository.prefs.verifyRealPin(candidate)

    fun changeRealPin(newPin: String) {
        repository.prefs.setRealPin(newPin)
    }

    fun setTrapPin(pin: String?) {
        repository.prefs.setTrapPin(pin)
    }

    fun setSecretTrapCode(code: String) {
        repository.prefs.setSecretTrapCode(code)
    }

    fun setBiometricEnabled(enabled: Boolean) {
        repository.prefs.setBiometricEnabled(enabled)
    }

    fun setRevealPinTrapEnabled(enabled: Boolean) {
        repository.prefs.setRevealPinTrapEnabled(enabled)
    }

    fun setAutoClearDataEnabled(enabled: Boolean) {
        repository.prefs.setAutoClearDataEnabled(enabled)
    }

    fun setTrapAction(action: TrapAction) {
        repository.prefs.setTrapAction(action)
    }

    fun cancelPendingTrapByOwner() {
        val pending = repository.prefs.readTrapPending()
        TrapWipeExecutor.cancelActiveWipe(repository.prefs)
        repository.prefs.resetWrongAttempts()
        if (pending.pending) {
            viewModelScope.launch {
                repository.logTrapStep(
                    sessionId = pending.sessionId.ifEmpty { "OWNER" },
                    stepNumber = 0,
                    stepTitle = "Trap cancelled by owner",
                    detail = "Owner verified Real PIN inside HERO Vault and cleared TrapPending for ${pending.targetAppName}.",
                    status = "INFO"
                )
            }
        }
    }

    fun setSafeTestModeEnabled(enabled: Boolean) {
        repository.prefs.setSafeTestModeEnabled(enabled)
    }

    fun refillDummyVault() {
        repository.prefs.refillDummyRecords(12)
    }

    fun clearIntruderLogs() {
        viewModelScope.launch { repository.clearIntruderLogs() }
    }

    fun clearDebugLogs() {
        viewModelScope.launch { repository.clearDebugLogs() }
    }

    fun markOwnerAuthenticated() {
        _sessionOwnerUnlocked.value = true
    }
}
