package com.example.service

import android.content.Context
import android.content.Intent
import com.example.data.HeroPreferences
import com.example.data.HeroRepository
import com.example.data.PermissionChecker
import com.example.data.SessionLockManager
import kotlinx.coroutines.delay
import java.util.UUID

data class TrapExecutionResult(
    val sessionId: String,
    val dummyWiped: Boolean,
    val openedAppInfo: Boolean,
    val lockedDevice: Boolean,
    val statusHeadline: String
)

/**
 * Multi-step Trap Mode executor with 1500ms stage delays and full local Room audit logging.
 *
 * Google Play Creator Program Compliance Note:
 * This implementation uses compliant Android APIs (in-app Safe Test vault wipe,
 * zero-permission Settings.ACTION_APPLICATION_DETAILS_SETTINGS redirect for manual
 * confirmation, and optional Device Admin lockNow()) instead of Accessibility Service UI automation.
 */
object TrapExecutor {
    private const val STEP_DELAY_MS = 1500L

    suspend fun executeTrap(
        context: Context,
        repository: HeroRepository,
        targetPackage: String,
        wrongAttempts: Int,
        isDummyTest: Boolean
    ): TrapExecutionResult {
        val sessionId = UUID.randomUUID().toString().take(8).uppercase()
        val settings = repository.settingsFlow.value
        val appLabel = repository.appsProvider.getAppLabel(targetPackage)

        // Step 1: Log intruder & trap activation
        repository.logTrapStep(
            sessionId = sessionId,
            stepNumber = 1,
            stepTitle = "Trap triggered",
            detail = "5th Continue tap confirmed for $appLabel ($targetPackage). Writing local intruder record.",
            status = "INFO"
        )
        repository.logIntruderEvent(
            targetPackage = targetPackage,
            wrongAttempts = wrongAttempts,
            trapTriggered = true,
            actionTaken = if (isDummyTest) "Dummy test vault wiped" else "Trap defense activated",
            notes = "Session $sessionId • ${if (isDummyTest) "Safe Test Mode" else "Live protection"}"
        )

        delay(STEP_DELAY_MS)

        // Step 2: Re-lock target session immediately
        SessionLockManager.forceRelockPackage(targetPackage)
        repository.logTrapStep(
            sessionId = sessionId,
            stepNumber = 2,
            stepTitle = "Session revoked",
            detail = "Removed temporary session token for $targetPackage. App re-locked.",
            status = "SUCCESS"
        )

        delay(STEP_DELAY_MS)

        // Step 3: Compliant data-clear step
        var dummyWiped = false
        var openedAppInfo = false
        if (isDummyTest) {
            val previousCount = settings.dummyAppRecords
            repository.prefs.wipeDummyRecords()
            dummyWiped = true
            repository.logTrapStep(
                sessionId = sessionId,
                stepNumber = 3,
                stepTitle = "Dummy vault cleared",
                detail = "Safe Test Mode wiped $previousCount simulated local records to 0.",
                status = "SUCCESS"
            )
        } else if (settings.autoClearDataEnabled) {
            repository.logTrapStep(
                sessionId = sessionId,
                stepNumber = 3,
                stepTitle = "Opening App Info",
                detail = "Launching Android App Info for $targetPackage (manual Storage & Clear Data confirmation).",
                status = "FALLBACK"
            )
            openedAppInfo = runCatching {
                context.startActivity(PermissionChecker.appDetailsIntent(targetPackage))
                true
            }.getOrDefault(false)
            if (!openedAppInfo) {
                repository.logTrapStep(
                    sessionId = sessionId,
                    stepNumber = 3,
                    stepTitle = "App Info unavailable",
                    detail = "Could not open App Info intent; falling back to lock shield.",
                    status = "FALLBACK"
                )
            }
        } else {
            repository.logTrapStep(
                sessionId = sessionId,
                stepNumber = 3,
                stepTitle = "Auto-clear skipped",
                detail = "Auto-clear setting is disabled. Proceeding to lock fallback.",
                status = "INFO"
            )
        }

        delay(STEP_DELAY_MS)

        // Step 4: Device Admin lock or Home fallback
        var lockedDevice = false
        if (!isDummyTest && PermissionChecker.isDeviceAdminActive(context)) {
            lockedDevice = HeroDeviceAdminReceiver.lockDeviceNow(context)
            repository.logTrapStep(
                sessionId = sessionId,
                stepNumber = 4,
                stepTitle = if (lockedDevice) "Device locked" else "Device lock failed",
                detail = if (lockedDevice) {
                    "Device Admin executed lockNow() immediately."
                } else {
                    "Device Admin lock call declined; keeping HERO Protection Active."
                },
                status = if (lockedDevice) "SUCCESS" else "FALLBACK"
            )
        } else {
            repository.logTrapStep(
                sessionId = sessionId,
                stepNumber = 4,
                stepTitle = "HERO Protection Active",
                detail = if (isDummyTest) {
                    "Safe Test Mode finished without locking your physical screen."
                } else {
                    "Device Admin OFF — keeping target app locked under HERO Protection Active."
                },
                status = if (isDummyTest) "SUCCESS" else "FALLBACK"
            )
        }

        // Step 5: Complete
        val headline = when {
            dummyWiped -> "Test complete: Dummy Vault cleared"
            lockedDevice -> "HERO Protection Active — Device Locked"
            else -> "HERO Protection Active"
        }
        repository.logTrapStep(
            sessionId = sessionId,
            stepNumber = 5,
            stepTitle = "Sequence complete",
            detail = headline,
            status = "SUCCESS"
        )

        return TrapExecutionResult(
            sessionId = sessionId,
            dummyWiped = dummyWiped,
            openedAppInfo = openedAppInfo,
            lockedDevice = lockedDevice,
            statusHeadline = headline
        )
    }

    fun goHome(context: Context) {
        val homeIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        runCatching { context.startActivity(homeIntent) }
    }
}
