package com.example.service

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import com.example.data.HeroPreferences
import com.example.data.HeroRepository
import com.example.data.PermissionChecker
import com.example.data.SessionLockManager
import com.example.data.TrapAction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Persistent Freeze-Overlay Accessibility Trap Executor supporting BOTH:
 *   - TrapAction.WIPE: App Info -> Storage & cache -> Clear storage -> Delete -> Home
 *   - TrapAction.UNINSTALL: App Info -> Uninstall -> Confirm -> wait gone/4s -> Home
 *     (falls back to WIPE automatically if app is a system app or Uninstall isn't found)
 *
 * Anti-escape & lock survival:
 * - Persists TrapPending in SharedPreferences until Wipe/Uninstall finishes OR owner cancels
 *   with Real PIN inside HERO Vault.
 * - Scans accessibilityService.windows list (not just rootInActiveWindow) so Settings works
 *   underneath the touch-blocking FLAG_NOT_FOCUSABLE Freeze Overlay.
 * - Uses ACTION_CLICK on clickable parent first; coordinate gesture fallback only after
 *   3 node failures (hide overlay -> 150ms -> dispatchGesture -> restore overlay immediately).
 * - If user escapes to Home/Recents/other app -> resumes within 250ms and logs escape package.
 */
object TrapWipeExecutor {

    private const val STEP_DELAY_MS = 800L
    private const val ESCAPE_RESUME_DELAY_MS = 220L
    private const val HOME_OVERLAY_DISMISS_DELAY_MS = 500L
    private const val ACCESSIBILITY_OFF_OVERLAY_MS = 2000L
    private const val UNINSTALL_POLL_INTERVAL_MS = 400L
    private const val UNINSTALL_MAX_WAIT_MS = 4000L
    private const val ESCAPE_REOPEN_THROTTLE_MS = 750L
    private const val ESCAPE_GRACE_AFTER_OPEN_MS = 700L
    private const val MAX_NODE_RETRIES = 3

    private val mainHandler = Handler(Looper.getMainLooper())
    private val logScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    var isWipeInProgress: Boolean = false
        private set

    private enum class TrapStep {
        // WIPE steps
        FIND_STORAGE,
        FIND_CLEAR_STORAGE,
        FIND_CONFIRM_WIPE,
        // UNINSTALL steps
        FIND_UNINSTALL,
        FIND_CONFIRM_UNINSTALL,
        WAIT_UNINSTALL_DONE,
        // Common finish step
        FINISH_HOME
    }

    private data class TrapJob(
        val appContext: Context,
        val repository: HeroRepository,
        val sessionId: String,
        val targetPackage: String,
        val appLabel: String,
        var action: TrapAction,
        var step: TrapStep,
        var retryCount: Int = 0,
        var isDummyTest: Boolean = false,
        var lastAppInfoLaunchMs: Long = 0L,
        var lastEscapeReopenMs: Long = 0L,
        var activeSettingsPackage: String? = null,
        var uninstallWaitStartMs: Long = 0L,
        var gestureAttemptedThisStep: Boolean = false
    )

    private var activeJob: TrapJob? = null
    private var activeRunnable: Runnable? = null

    /** Called ONLY when owner enters Real PIN inside HERO Vault to manually cancel TrapPending. */
    fun cancelActiveWipe(prefs: HeroPreferences? = null) {
        activeRunnable?.let { mainHandler.removeCallbacks(it) }
        activeRunnable = null
        activeJob = null
        isWipeInProgress = false
        prefs?.clearTrapPending()
        TrapFreezeOverlay.hide()
    }

    /** Called when AccessibilityService disconnects — keeps TrapPending persisted! */
    fun pauseForServiceDisconnect() {
        activeRunnable?.let { mainHandler.removeCallbacks(it) }
        activeRunnable = null
        isWipeInProgress = false
        TrapFreezeOverlay.hide()
    }

    /**
     * Entry point called on 5th "Continue" tap OR 5 incorrect PIN attempts.
     */
    fun startWipe(
        context: Context,
        repository: HeroRepository,
        targetPackage: String,
        wrongAttempts: Int,
        isDummyTest: Boolean,
        triggerReason: String = "Trap triggered",
        onAccessibilityOff: () -> Unit = {},
        onComplete: (success: Boolean, summary: String) -> Unit = { _, _ -> }
    ) {
        val appContext = context.applicationContext
        val sessionId = UUID.randomUUID().toString().take(8).uppercase()
        val appLabel = repository.appsProvider.getAppLabel(targetPackage)
        val chosenAction = repository.settingsFlow.value.trapAction

        SessionLockManager.clearAllSessions()
        TrapFreezeOverlay.hideInstantLockCurtain()
        TrapFreezeOverlay.show(appContext)

        // Safe Test Mode: wipe HERO's own local dummy vault records cleanly without touching real apps
        if (isDummyTest) {
            isWipeInProgress = true
            val prevCount = repository.settingsFlow.value.dummyAppRecords
            logStep(repository, sessionId, 1, "Trap triggered (Dummy)", "$triggerReason • Action=${chosenAction.name} • Target=$appLabel", "INFO")
            logIntruder(repository, targetPackage, wrongAttempts, true, "Dummy Vault wiped", "Session $sessionId • Safe Test Mode")
            scheduleDelayed(1400L) {
                repository.prefs.wipeDummyRecords()
                logStep(repository, sessionId, 2, "Dummy vault cleared", "Wiped $prevCount local test records to 0.", "SUCCESS")
                TrapFreezeOverlay.hide()
                isWipeInProgress = false
                onComplete(true, "Dummy Vault cleared ($prevCount -> 0)")
            }
            return
        }

        // Check Accessibility Service — if OFF, keep overlay 2s, hide, return to PIN, log "Accessibility OFF"
        val service = HeroAccessibilityService.instance
        if (service == null || !PermissionChecker.isAccessibilityEnabled(appContext)) {
            logStep(
                repository,
                sessionId,
                1,
                "Accessibility OFF",
                "$triggerReason for $appLabel ($targetPackage), but Accessibility Service is OFF.",
                "FALLBACK"
            )
            logIntruder(
                repository,
                targetPackage,
                wrongAttempts,
                true,
                "Accessibility OFF",
                "Session $sessionId • Overlay shown 2s, returned to PIN"
            )
            scheduleDelayed(ACCESSIBILITY_OFF_OVERLAY_MS) {
                TrapFreezeOverlay.hide()
                isWipeInProgress = false
                SessionLockManager.clearAllSessions()
                onAccessibilityOff()
            }
            return
        }

        if (!repository.settingsFlow.value.autoClearDataEnabled) {
            logStep(
                repository,
                sessionId,
                1,
                "Auto Trap disabled",
                "Auto Trap Mode switch is OFF for $appLabel ($targetPackage). Returning to PIN.",
                "FALLBACK"
            )
            scheduleDelayed(ACCESSIBILITY_OFF_OVERLAY_MS) {
                TrapFreezeOverlay.hide()
                isWipeInProgress = false
                onAccessibilityOff()
            }
            return
        }

        val initialStep = if (chosenAction == TrapAction.UNINSTALL) {
            TrapStep.FIND_UNINSTALL
        } else {
            TrapStep.FIND_STORAGE
        }

        // Persist TrapPending in SharedPreferences BEFORE starting!
        repository.prefs.saveTrapPending(
            targetPackage = targetPackage,
            targetAppName = appLabel,
            action = chosenAction,
            currentStep = initialStep.name,
            sessionId = sessionId
        )

        logIntruder(
            repository,
            targetPackage,
            wrongAttempts,
            true,
            "Trap ${chosenAction.name} started",
            "Session $sessionId • $triggerReason"
        )

        val job = TrapJob(
            appContext = appContext,
            repository = repository,
            sessionId = sessionId,
            targetPackage = targetPackage,
            appLabel = appLabel,
            action = chosenAction,
            step = initialStep,
            retryCount = 0,
            isDummyTest = false
        )
        launchOrResumeJob(job, reason = triggerReason, onComplete = onComplete)
    }

    /**
     * Automatically resumes a persisted TrapPending after:
     * - Screen unlock (ACTION_USER_PRESENT)
     * - Accessibility reconnect
     * - HERO process/service restart
     * - User trying to reopen the trapped target app
     */
    fun resumePendingTrap(
        context: Context,
        repository: HeroRepository,
        reason: String
    ) {
        val pending = repository.prefs.readTrapPending()
        if (!pending.pending || pending.targetPackage.isBlank()) return

        val appContext = context.applicationContext
        SessionLockManager.clearAllSessions()
        TrapFreezeOverlay.hideInstantLockCurtain()
        TrapFreezeOverlay.show(appContext)

        // If target app was already uninstalled while we were away, complete cleanly!
        if (pending.action == TrapAction.UNINSTALL && !isPackageInstalled(appContext, pending.targetPackage)) {
            completeUninstallSuccess(
                appContext = appContext,
                repository = repository,
                sessionId = pending.sessionId.ifEmpty { "RESUME" },
                targetPackage = pending.targetPackage,
                appLabel = pending.targetAppName.ifEmpty { pending.targetPackage }
            )
            return
        }

        val service = HeroAccessibilityService.instance
        if (service == null || !PermissionChecker.isAccessibilityEnabled(appContext)) {
            logStep(
                repository,
                pending.sessionId.ifEmpty { "RESUME" },
                1,
                "Resume waiting for Accessibility",
                "$reason • TrapPending=${pending.targetPackage}, waiting for AccessibilityService.",
                "INFO"
            )
            return
        }

        val existing = activeJob
        if (existing != null &&
            existing.targetPackage == pending.targetPackage &&
            isWipeInProgress
        ) {
            val now = System.currentTimeMillis()
            if (now - existing.lastEscapeReopenMs < ESCAPE_REOPEN_THROTTLE_MS) return
            existing.lastEscapeReopenMs = now
            logStep(
                repository,
                existing.sessionId,
                stepNumberFor(existing.step),
                reason,
                "Reopening App Info for ${existing.targetPackage} & continuing ${existing.action.name} (${existing.step.name}).",
                "INFO"
            )
            existing.step = if (existing.action == TrapAction.UNINSTALL) TrapStep.FIND_UNINSTALL else TrapStep.FIND_STORAGE
            existing.retryCount = 0
            existing.gestureAttemptedThisStep = false
            openTargetAppInfo(existing)
            activeRunnable?.let { mainHandler.removeCallbacks(it) }
            scheduleDelayed(STEP_DELAY_MS) { runNextStep(existing) { _, _ -> } }
            return
        }

        val step = runCatching { TrapStep.valueOf(pending.currentStep) }
            .getOrDefault(if (pending.action == TrapAction.UNINSTALL) TrapStep.FIND_UNINSTALL else TrapStep.FIND_STORAGE)

        val job = TrapJob(
            appContext = appContext,
            repository = repository,
            sessionId = pending.sessionId.ifEmpty { UUID.randomUUID().toString().take(8).uppercase() },
            targetPackage = pending.targetPackage,
            appLabel = pending.targetAppName.ifEmpty { repository.appsProvider.getAppLabel(pending.targetPackage) },
            action = pending.action,
            step = if (step == TrapStep.FINISH_HOME) {
                if (pending.action == TrapAction.UNINSTALL) TrapStep.FIND_UNINSTALL else TrapStep.FIND_STORAGE
            } else {
                step
            },
            retryCount = 0,
            isDummyTest = false
        )
        launchOrResumeJob(job, reason = reason) { _, _ -> }
    }

    private fun launchOrResumeJob(
        job: TrapJob,
        reason: String,
        onComplete: (Boolean, String) -> Unit
    ) {
        activeRunnable?.let { mainHandler.removeCallbacks(it) }
        activeJob = job
        isWipeInProgress = true

        val opened = openTargetAppInfo(job)
        if (!opened) {
            logStep(
                job.repository,
                job.sessionId,
                1,
                "App Info open failed",
                "Failed to launch ACTION_APPLICATION_DETAILS_SETTINGS for ${job.targetPackage} ($reason)",
                "FALLBACK"
            )
            scheduleDelayed(STEP_DELAY_MS) { runNextStep(job, onComplete) }
            return
        }

        logStep(
            job.repository,
            job.sessionId,
            1,
            "Trap Step 1 App Info opened (${job.action.name})",
            "$reason • Opened App Info for ${job.appLabel} (${job.targetPackage}). Freeze overlay active.",
            "SUCCESS"
        )
        scheduleDelayed(STEP_DELAY_MS) { runNextStep(job, onComplete) }
    }

    /** Called by Accessibility events OR HeroLockService fast polling when foreground changes. */
    fun onForegroundPackageObserved(observedPkg: String?, contextOverride: Context? = null, repoOverride: HeroRepository? = null) {
        if (observedPkg.isNullOrBlank()) return
        val job = activeJob
        val appCtx = job?.appContext ?: contextOverride?.applicationContext ?: return
        val repo = job?.repository ?: repoOverride ?: return
        val pending = repo.prefs.readTrapPending()

        if (!pending.pending && !isWipeInProgress) return
        if (job != null && (job.isDummyTest || job.step == TrapStep.FINISH_HOME)) return

        val now = System.currentTimeMillis()
        if (job != null && now - job.lastAppInfoLaunchMs < ESCAPE_GRACE_AFTER_OPEN_MS) return

        val lower = observedPkg.lowercase()
        if (observedPkg == appCtx.packageName || lower == "com.android.systemui") return

        if (isSettingsOrInstallerPackage(observedPkg, job?.activeSettingsPackage)) {
            job?.activeSettingsPackage = observedPkg
            return
        }

        // Escape detected! Re-show Freeze Overlay within 300ms, reopen App Info, log escape package!
        if (job != null) {
            if (now - job.lastEscapeReopenMs < ESCAPE_REOPEN_THROTTLE_MS) return
            job.lastEscapeReopenMs = now
        }

        logStep(
            repo,
            pending.sessionId.ifEmpty { job?.sessionId ?: "TRAP" },
            stepNumberFor(job?.step ?: TrapStep.FIND_STORAGE),
            "Escape attempt to $observedPkg, resuming trap",
            "Detected foreground switch to $observedPkg during active trap. Showing overlay & reopening App Info.",
            "INFO"
        )

        TrapFreezeOverlay.show(appCtx)
        activeRunnable?.let { mainHandler.removeCallbacks(it) }
        scheduleDelayed(ESCAPE_RESUME_DELAY_MS) {
            if (job != null) {
                job.step = if (job.action == TrapAction.UNINSTALL) TrapStep.FIND_UNINSTALL else TrapStep.FIND_STORAGE
                job.retryCount = 0
                job.gestureAttemptedThisStep = false
                repo.prefs.updateTrapPendingStep(job.step.name, job.action)
                openTargetAppInfo(job)
                scheduleDelayed(STEP_DELAY_MS) { runNextStep(job) { _, _ -> } }
            } else {
                resumePendingTrap(appCtx, repo, "Escape attempt to $observedPkg, resuming trap")
            }
        }
    }

    fun logLifecycleEvent(repository: HeroRepository, title: String, detail: String, status: String = "INFO") {
        val pending = repository.prefs.readTrapPending()
        if (!pending.pending && !isWipeInProgress) return
        logStep(repository, pending.sessionId.ifEmpty { "TRAP" }, 0, title, detail, status)
    }

    private fun isSettingsOrInstallerPackage(pkg: String, knownSettingsPkg: String?): Boolean {
        if (knownSettingsPkg != null && pkg == knownSettingsPkg) return true
        val lower = pkg.lowercase()
        return lower.contains("settings") ||
            lower.contains("packageinstaller") ||
            lower == "com.miui.securitycenter" ||
            lower == "com.transsion.phonemanager" ||
            lower == "com.coloros.safecenter" ||
            lower == "com.oppo.safe" ||
            lower == "com.vivo.permissionmanager"
    }

    private fun openTargetAppInfo(job: TrapJob): Boolean {
        job.lastAppInfoLaunchMs = System.currentTimeMillis()
        return runCatching {
            val intent = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${job.targetPackage}")
            ).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_NO_HISTORY or
                        Intent.FLAG_ACTIVITY_NO_ANIMATION
                )
            }
            job.appContext.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    private fun runNextStep(job: TrapJob, onComplete: (Boolean, String) -> Unit) {
        if (activeJob !== job || !isWipeInProgress) return
        job.repository.prefs.updateTrapPendingStep(job.step.name, job.action)

        val service = HeroAccessibilityService.instance
        if (service == null) {
            logStep(job.repository, job.sessionId, stepNumberFor(job.step), "Accessibility disconnected", "Waiting for reconnect (TrapPending kept).", "FALLBACK")
            pauseForServiceDisconnect()
            return
        }

        when (job.step) {
            // === UNINSTALL FLOW ===
            TrapStep.FIND_UNINSTALL -> executeFindAndTap(
                job = job,
                service = service,
                stepNumber = 2,
                successTitle = "Step 2 Uninstall tapped",
                candidates = listOf("Uninstall", "Remove app", "Force uninstall"),
                excludePhrases = listOf("Cancel", "Uninstall updates", "Disable"),
                allowScroll = true,
                nextStep = TrapStep.FIND_CONFIRM_UNINSTALL,
                onExhausted = {
                    // System app or Uninstall missing -> fallback to WIPE flow!
                    logStep(
                        job.repository,
                        job.sessionId,
                        2,
                        "Uninstall not available, wiped instead",
                        "No usable Uninstall button found for ${job.targetPackage} after $MAX_NODE_RETRIES retries. Falling back to WIPE flow.",
                        "FALLBACK"
                    )
                    job.action = TrapAction.WIPE
                    job.step = TrapStep.FIND_STORAGE
                    job.retryCount = 0
                    job.gestureAttemptedThisStep = false
                    job.repository.prefs.updateTrapPendingStep(TrapStep.FIND_STORAGE.name, TrapAction.WIPE)
                    scheduleDelayed(STEP_DELAY_MS) { runNextStep(job, onComplete) }
                },
                onComplete = onComplete
            )

            TrapStep.FIND_CONFIRM_UNINSTALL -> executeFindAndTap(
                job = job,
                service = service,
                stepNumber = 3,
                successTitle = "Step 3 Uninstall confirmed",
                candidates = listOf("Uninstall", "OK", "Delete", "Confirm", "Yes"),
                excludePhrases = listOf("Cancel", "Uninstall updates", "Disable"),
                allowScroll = false,
                nextStep = TrapStep.WAIT_UNINSTALL_DONE,
                onExhausted = {
                    // Fallback to WIPE if confirm dialog never appeared
                    logStep(
                        job.repository,
                        job.sessionId,
                        3,
                        "Uninstall not available, wiped instead",
                        "Uninstall confirm dialog failed for ${job.targetPackage}. Falling back to WIPE flow.",
                        "FALLBACK"
                    )
                    job.action = TrapAction.WIPE
                    job.step = TrapStep.FIND_STORAGE
                    job.retryCount = 0
                    job.gestureAttemptedThisStep = false
                    job.repository.prefs.updateTrapPendingStep(TrapStep.FIND_STORAGE.name, TrapAction.WIPE)
                    openTargetAppInfo(job)
                    scheduleDelayed(STEP_DELAY_MS) { runNextStep(job, onComplete) }
                },
                onComplete = onComplete
            )

            TrapStep.WAIT_UNINSTALL_DONE -> {
                if (job.uninstallWaitStartMs == 0L) {
                    job.uninstallWaitStartMs = System.currentTimeMillis()
                }
                val gone = !isPackageInstalled(job.appContext, job.targetPackage)
                val elapsed = System.currentTimeMillis() - job.uninstallWaitStartMs
                if (gone || elapsed >= UNINSTALL_MAX_WAIT_MS) {
                    completeUninstallSuccess(
                        appContext = job.appContext,
                        repository = job.repository,
                        sessionId = job.sessionId,
                        targetPackage = job.targetPackage,
                        appLabel = job.appLabel,
                        confirmedGone = gone
                    )
                    onComplete(true, "Trap Uninstalled ${job.appLabel}")
                } else {
                    scheduleDelayed(UNINSTALL_POLL_INTERVAL_MS) { runNextStep(job, onComplete) }
                }
            }

            // === WIPE FLOW ===
            TrapStep.FIND_STORAGE -> executeFindAndTap(
                job = job,
                service = service,
                stepNumber = 2,
                successTitle = "Step 2 Storage tapped",
                candidates = listOf(
                    "Storage & cache",
                    "Storage and cache",
                    "Storage usage",
                    "Storage & memory",
                    "Storage"
                ),
                excludePhrases = listOf(
                    "Clear storage",
                    "Clear data",
                    "Manage space",
                    "internal storage",
                    "used in internal"
                ),
                allowScroll = true,
                nextStep = TrapStep.FIND_CLEAR_STORAGE,
                onExhausted = { failAndRetryHome(job, service, 2, "Storage button not found", onComplete) },
                onComplete = onComplete
            )

            TrapStep.FIND_CLEAR_STORAGE -> executeFindAndTap(
                job = job,
                service = service,
                stepNumber = 3,
                successTitle = "Step 3 Clear storage tapped",
                candidates = listOf(
                    "Clear storage",
                    "Clear data",
                    "Manage space",
                    "Delete data",
                    "Erase data",
                    "Clear all data"
                ),
                excludePhrases = listOf("Clear cache", "Cache"),
                allowScroll = true,
                nextStep = TrapStep.FIND_CONFIRM_WIPE,
                onExhausted = { failAndRetryHome(job, service, 3, "Clear storage button not found", onComplete) },
                onComplete = onComplete
            )

            TrapStep.FIND_CONFIRM_WIPE -> executeFindAndTap(
                job = job,
                service = service,
                stepNumber = 4,
                successTitle = "Step 4 Confirmed",
                candidates = listOf("Delete", "Clear", "OK", "Confirm", "Yes", "Erase"),
                excludePhrases = listOf("Cancel", "Clear storage", "Clear data", "Clear cache", "Delete app data?"),
                allowScroll = false,
                nextStep = TrapStep.FINISH_HOME,
                onExhausted = { failAndRetryHome(job, service, 4, "Delete confirmation not found", onComplete) },
                onComplete = onComplete
            )

            TrapStep.FINISH_HOME -> {
                SessionLockManager.clearAllSessions()
                job.repository.prefs.clearTrapPending()
                val homeOk = service.goHome()
                if (!homeOk) goHome(job.appContext)

                logIntruder(
                    job.repository,
                    job.targetPackage,
                    wrongAttempts = 0,
                    trapTriggered = true,
                    actionTaken = "Trap Wiped ${job.appLabel} ${job.targetPackage}",
                    notes = "Session ${job.sessionId} • Data cleared & returned Home"
                )
                logStep(
                    job.repository,
                    job.sessionId,
                    5,
                    "Step 5 Wipe complete",
                    "Trap Wiped ${job.appLabel} (${job.targetPackage}). GLOBAL_ACTION_HOME sent; hiding overlay in ${HOME_OVERLAY_DISMISS_DELAY_MS}ms.",
                    "SUCCESS"
                )

                finishAndCleanup(
                    job = job,
                    success = true,
                    summary = "Trap Wiped ${job.appLabel}",
                    delayBeforeHideMs = HOME_OVERLAY_DISMISS_DELAY_MS,
                    lockDeviceAfterIfEnabled = true,
                    onComplete = onComplete
                )
            }
        }
    }

    private fun completeUninstallSuccess(
        appContext: Context,
        repository: HeroRepository,
        sessionId: String,
        targetPackage: String,
        appLabel: String,
        confirmedGone: Boolean = true
    ) {
        SessionLockManager.clearAllSessions()
        repository.prefs.clearTrapPending()
        logScope.launch { repository.removeLockedApp(targetPackage) }

        val service = HeroAccessibilityService.instance
        if (service == null || !service.goHome()) {
            goHome(appContext)
        }

        val outcomeDetail = if (confirmedGone) {
            "Package removed & deleted from Locked Apps."
        } else {
            "4s post-confirm wait elapsed; cleared TrapPending & removed from Locked Apps."
        }

        logIntruder(
            repository,
            targetPackage,
            wrongAttempts = 0,
            trapTriggered = true,
            actionTaken = "Trap Uninstalled $appLabel $targetPackage",
            notes = "Session $sessionId • $outcomeDetail"
        )
        logStep(
            repository,
            sessionId,
            4,
            "Step 4 Uninstall complete",
            "Trap Uninstalled $appLabel ($targetPackage). $outcomeDetail",
            "SUCCESS"
        )

        activeRunnable?.let { mainHandler.removeCallbacks(it) }
        scheduleDelayed(HOME_OVERLAY_DISMISS_DELAY_MS) {
            TrapFreezeOverlay.hide()
            activeRunnable = null
            activeJob = null
            isWipeInProgress = false
            SessionLockManager.clearAllSessions()
        }
    }

    private fun executeFindAndTap(
        job: TrapJob,
        service: HeroAccessibilityService,
        stepNumber: Int,
        successTitle: String,
        candidates: List<String>,
        excludePhrases: List<String>,
        allowScroll: Boolean,
        nextStep: TrapStep,
        onExhausted: () -> Unit,
        onComplete: (Boolean, String) -> Unit
    ) {
        // Scan accessibilityService.windows list FIRST (not just rootInActiveWindow)
        val rootAndPkg = service.getBestSettingsRoot(job.activeSettingsPackage)
        if (rootAndPkg == null) {
            handleRetryOrExhaust(
                job = job,
                service = service,
                stepNumber = stepNumber,
                scannedPkg = "null",
                reason = "No Settings window available in accessibilityService.windows",
                sampleLabels = emptyList(),
                onExhausted = onExhausted,
                onComplete = onComplete
            )
            return
        }

        val (root, scannedPkg) = rootAndPkg
        if (isSettingsOrInstallerPackage(scannedPkg, job.activeSettingsPackage)) {
            job.activeSettingsPackage = scannedPkg
        }

        val match = service.findMatchingNode(root, candidates, excludePhrases)
        if (match == null) {
            val sample = service.collectVisibleLabels(root, limit = 8)
            if (allowScroll && job.retryCount < MAX_NODE_RETRIES - 1) {
                if (service.tryScrollForward(root)) {
                    logStep(
                        job.repository,
                        job.sessionId,
                        stepNumber,
                        "Scrolling [$scannedPkg]",
                        "Retry ${job.retryCount + 1}/$MAX_NODE_RETRIES • Scrolled forward. Visible: ${sample.joinToString(", ")}",
                        "INFO"
                    )
                }
            }
            handleRetryOrExhaust(
                job = job,
                service = service,
                stepNumber = stepNumber,
                scannedPkg = scannedPkg,
                reason = "No node matched ${candidates.joinToString("/")}",
                sampleLabels = sample,
                onExhausted = onExhausted,
                onComplete = onComplete
            )
            return
        }

        val (node, matchedLabel) = match

        // PRIMARY: Accessibility node ACTION_CLICK on clickable parent from Settings window
        val (nodeClicked, ancestorDepth) = service.clickNodeOrClickableAncestor(node)
        if (nodeClicked) {
            val viaNote = if (ancestorDepth == 0) "ACTION_CLICK direct" else "ACTION_CLICK ancestor L$ancestorDepth"
            logStep(
                job.repository,
                job.sessionId,
                stepNumber,
                successTitle,
                "[$scannedPkg] Tapped \"$matchedLabel\" via $viaNote.",
                "SUCCESS"
            )
            job.step = nextStep
            job.retryCount = 0
            job.gestureAttemptedThisStep = false
            job.uninstallWaitStartMs = 0L
            job.repository.prefs.updateTrapPendingStep(nextStep.name, job.action)
            scheduleDelayed(STEP_DELAY_MS) { runNextStep(job, onComplete) }
            return
        }

        // Only use coordinate gesture fallback AFTER 3 node click failures!
        if (job.retryCount < MAX_NODE_RETRIES - 1) {
            handleRetryOrExhaust(
                job = job,
                service = service,
                stepNumber = stepNumber,
                scannedPkg = scannedPkg,
                reason = "ACTION_CLICK failed on \"$matchedLabel\"",
                sampleLabels = service.collectVisibleLabels(root, limit = 6),
                onExhausted = onExhausted,
                onComplete = onComplete
            )
            return
        }

        if (!job.gestureAttemptedThisStep) {
            job.gestureAttemptedThisStep = true
            val bounds = service.getNodeBounds(node)
            if (bounds != null) {
                val cx = bounds.centerX().toFloat()
                val cy = bounds.centerY().toFloat()
                logStep(
                    job.repository,
                    job.sessionId,
                    stepNumber,
                    "Gesture fallback (after 3 node failures)",
                    "[$scannedPkg] Hiding overlay 150ms for tap (${cx.toInt()}, ${cy.toInt()}) on \"$matchedLabel\".",
                    "INFO"
                )
                TrapFreezeOverlay.runWithTemporaryHideForGesture(job.appContext, 150L) { restoreOverlay ->
                    val dispatched = service.dispatchTapGesture(cx, cy) { completed ->
                        restoreOverlay()
                        logStep(
                            job.repository,
                            job.sessionId,
                            stepNumber,
                            if (completed) "$successTitle (gesture)" else "Gesture fallback cancelled",
                            "[$scannedPkg] Gesture tap (${cx.toInt()}, ${cy.toInt()}) completed=$completed; overlay restored.",
                            if (completed) "SUCCESS" else "FALLBACK"
                        )
                        if (activeJob === job && isWipeInProgress) {
                            if (completed) {
                                job.step = nextStep
                                job.retryCount = 0
                                job.gestureAttemptedThisStep = false
                                job.repository.prefs.updateTrapPendingStep(nextStep.name, job.action)
                                scheduleDelayed(STEP_DELAY_MS) { runNextStep(job, onComplete) }
                            } else {
                                onExhausted()
                            }
                        }
                    }
                    if (!dispatched) {
                        restoreOverlay()
                        onExhausted()
                    }
                }
                return
            }
        }

        onExhausted()
    }

    private fun handleRetryOrExhaust(
        job: TrapJob,
        service: HeroAccessibilityService,
        stepNumber: Int,
        scannedPkg: String,
        reason: String,
        sampleLabels: List<String>,
        onExhausted: () -> Unit,
        onComplete: (Boolean, String) -> Unit
    ) {
        if (job.retryCount < MAX_NODE_RETRIES - 1) {
            job.retryCount += 1
            logStep(
                job.repository,
                job.sessionId,
                stepNumber,
                "Rescan retry ${job.retryCount}/$MAX_NODE_RETRIES [$scannedPkg]",
                "$reason. Retrying in ${STEP_DELAY_MS}ms...",
                "INFO"
            )
            scheduleDelayed(STEP_DELAY_MS) { runNextStep(job, onComplete) }
        } else {
            val visibleSummary = if (sampleLabels.isEmpty()) "none" else sampleLabels.joinToString(", ")
            logStep(
                job.repository,
                job.sessionId,
                stepNumber,
                "Step $stepNumber node failure [$scannedPkg]",
                "$reason after $MAX_NODE_RETRIES tries. Visible: [$visibleSummary]",
                "FALLBACK"
            )
            onExhausted()
        }
    }

    private fun failAndRetryHome(
        job: TrapJob,
        service: HeroAccessibilityService,
        stepNumber: Int,
        reason: String,
        onComplete: (Boolean, String) -> Unit
    ) {
        logStep(
            job.repository,
            job.sessionId,
            stepNumber,
            "Step $stepNumber FAILED",
            "$reason for ${job.targetPackage}. Keeping TrapPending=true (clearable only after completion or owner PIN in HERO Vault).",
            "FALLBACK"
        )
        SessionLockManager.clearAllSessions()
        job.repository.prefs.updateTrapPendingStep(TrapStep.FIND_STORAGE.name, job.action)
        if (!service.goHome()) goHome(job.appContext)
        finishAndCleanup(
            job = job,
            success = false,
            summary = reason,
            delayBeforeHideMs = HOME_OVERLAY_DISMISS_DELAY_MS,
            onComplete = onComplete
        )
    }

    private fun finishAndCleanup(
        job: TrapJob,
        success: Boolean,
        summary: String,
        delayBeforeHideMs: Long,
        lockDeviceAfterIfEnabled: Boolean = false,
        onComplete: (Boolean, String) -> Unit
    ) {
        activeRunnable?.let { mainHandler.removeCallbacks(it) }
        scheduleDelayed(delayBeforeHideMs) {
            TrapFreezeOverlay.hide()
            activeRunnable = null
            activeJob = null
            isWipeInProgress = false
            SessionLockManager.clearAllSessions()
            if (lockDeviceAfterIfEnabled && PermissionChecker.isDeviceAdminActive(job.appContext)) {
                HeroDeviceAdminReceiver.lockDeviceNow(job.appContext)
            }
            onComplete(success, summary)
        }
    }

    private fun isPackageInstalled(context: Context, packageName: String): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(packageName, 0)
            }
            true
        }.getOrDefault(false)
    }

    private fun scheduleDelayed(delayMs: Long, block: () -> Unit) {
        val runnable = Runnable {
            activeRunnable = null
            block()
        }
        activeRunnable = runnable
        mainHandler.postDelayed(runnable, delayMs)
    }

    private fun stepNumberFor(step: TrapStep): Int = when (step) {
        TrapStep.FIND_STORAGE, TrapStep.FIND_UNINSTALL -> 2
        TrapStep.FIND_CLEAR_STORAGE, TrapStep.FIND_CONFIRM_UNINSTALL -> 3
        TrapStep.FIND_CONFIRM_WIPE, TrapStep.WAIT_UNINSTALL_DONE -> 4
        TrapStep.FINISH_HOME -> 5
    }

    private fun logStep(
        repository: HeroRepository,
        sessionId: String,
        stepNumber: Int,
        title: String,
        detail: String,
        status: String
    ) {
        logScope.launch {
            repository.logTrapStep(sessionId, stepNumber, title, detail, status)
        }
    }

    private fun logIntruder(
        repository: HeroRepository,
        targetPackage: String,
        wrongAttempts: Int,
        trapTriggered: Boolean,
        actionTaken: String,
        notes: String
    ) {
        logScope.launch {
            repository.logIntruderEvent(targetPackage, wrongAttempts, trapTriggered, actionTaken, notes)
        }
    }

    fun goHome(context: Context) {
        val homeIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        runCatching { context.startActivity(homeIntent) }
    }
}
