package com.example.service

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import com.example.data.HeroRepository
import com.example.data.PermissionChecker
import com.example.data.SessionLockManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Fast, freeze-overlay-protected multi-step Accessibility Auto Wipe Executor.
 *
 * - Immediately displays TrapFreezeOverlay (full-screen black TYPE_APPLICATION_OVERLAY,
 *   consumes all touches/swipes, intercepts Back) so thief cannot see or interrupt the wipe.
 * - Uses 800ms step delay between rescans (total wipe typically under 4 seconds).
 * - ALWAYS prefers node performAction(ACTION_CLICK) on clickable parent/grandparent
 *   because it works cleanly UNDERNEATH the Freeze Overlay.
 * - Only uses dispatchGesture as a last-resort fallback: hides overlay -> 150ms ->
 *   dispatchGesture -> immediately restores overlay.
 * - Anti-escape watchdog: if user presses Home/Recents during wipe, Accessibility detects
 *   Settings is no longer foreground, reopens App Info, logs "User tried to escape, resuming wipe",
 *   and continues wipe steps.
 * - After Delete confirm -> GLOBAL_ACTION_HOME -> keep overlay 500ms -> hide overlay -> clear session.
 * - If Accessibility is OFF -> keep overlay 2000ms -> hide overlay -> return to PIN -> log "Accessibility OFF".
 */
object TrapWipeExecutor {

    private const val STEP_DELAY_MS = 800L
    private const val HOME_OVERLAY_DISMISS_DELAY_MS = 500L
    private const val ACCESSIBILITY_OFF_OVERLAY_MS = 2000L
    private const val ESCAPE_REOPEN_THROTTLE_MS = 1000L
    private const val ESCAPE_GRACE_AFTER_OPEN_MS = 900L
    private const val MAX_RETRIES = 3

    private val mainHandler = Handler(Looper.getMainLooper())
    private val logScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    var isWipeInProgress: Boolean = false
        private set

    private enum class WipeStep {
        FIND_STORAGE,
        FIND_CLEAR_STORAGE,
        FIND_CONFIRM,
        FINISH_HOME
    }

    private data class WipeJob(
        val appContext: Context,
        val repository: HeroRepository,
        val sessionId: String,
        val targetPackage: String,
        val appLabel: String,
        var step: WipeStep = WipeStep.FIND_STORAGE,
        var retryCount: Int = 0,
        var isDummyTest: Boolean = false,
        var lastAppInfoLaunchMs: Long = 0L,
        var lastEscapeReopenMs: Long = 0L,
        var activeSettingsPackage: String? = null
    )

    private var activeJob: WipeJob? = null
    private var activeRunnable: Runnable? = null

    fun cancelActiveWipe() {
        activeRunnable?.let { mainHandler.removeCallbacks(it) }
        activeRunnable = null
        activeJob = null
        isWipeInProgress = false
        TrapFreezeOverlay.hide()
    }

    /**
     * Entry point called immediately on the 5th "Continue" tap.
     * Shows the Freeze Overlay IMMEDIATELY — no extra waiting before lock screen covers Settings!
     */
    fun startWipe(
        context: Context,
        repository: HeroRepository,
        targetPackage: String,
        wrongAttempts: Int,
        isDummyTest: Boolean,
        onAccessibilityOff: () -> Unit = {},
        onComplete: (success: Boolean, summary: String) -> Unit = { _, _ -> }
    ) {
        val appContext = context.applicationContext
        val sessionId = UUID.randomUUID().toString().take(8).uppercase()
        val appLabel = repository.appsProvider.getAppLabel(targetPackage)

        // Immediately clear any unlocked sessions and throw up the Freeze Overlay!
        SessionLockManager.clearAllSessions()
        TrapFreezeOverlay.hideInstantLockCurtain()
        TrapFreezeOverlay.show(appContext)

        // Safe Test Mode: wipe HERO's own local dummy vault records cleanly
        if (isDummyTest) {
            isWipeInProgress = true
            val prevCount = repository.settingsFlow.value.dummyAppRecords
            logStep(repository, sessionId, 1, "Trap triggered (Dummy)", "Safe Test Mode targeting $appLabel ($targetPackage)", "INFO")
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

        // If Accessibility Service is OFF: keep Freeze Overlay 2s, hide, return to PIN, log "Accessibility OFF"
        val service = HeroAccessibilityService.instance
        if (service == null || !PermissionChecker.isAccessibilityEnabled(appContext)) {
            logStep(
                repository,
                sessionId,
                1,
                "Accessibility OFF",
                "Cannot auto-wipe $appLabel ($targetPackage): Accessibility Service is OFF. Returning to PIN.",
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

        // Auto-clear disabled in settings
        if (!repository.settingsFlow.value.autoClearDataEnabled) {
            logStep(
                repository,
                sessionId,
                1,
                "Auto Wipe disabled",
                "Auto Wipe setting is OFF for $appLabel ($targetPackage). Returning to PIN.",
                "FALLBACK"
            )
            logIntruder(
                repository,
                targetPackage,
                wrongAttempts,
                true,
                "Auto Wipe disabled",
                "Session $sessionId • Kept locked"
            )
            scheduleDelayed(ACCESSIBILITY_OFF_OVERLAY_MS) {
                TrapFreezeOverlay.hide()
                isWipeInProgress = false
                onAccessibilityOff()
            }
            return
        }

        // Begin real fast multi-step Accessibility wipe under Freeze Overlay
        activeRunnable?.let { mainHandler.removeCallbacks(it) }
        isWipeInProgress = true

        logIntruder(
            repository,
            targetPackage,
            wrongAttempts,
            true,
            "Auto Wipe started",
            "Session $sessionId • Freeze overlay active"
        )

        val job = WipeJob(
            appContext = appContext,
            repository = repository,
            sessionId = sessionId,
            targetPackage = targetPackage,
            appLabel = appLabel,
            step = WipeStep.FIND_STORAGE,
            retryCount = 0,
            isDummyTest = false
        )
        activeJob = job

        val opened = openTargetAppInfo(job)
        if (!opened) {
            logStep(
                repository,
                sessionId,
                1,
                "App Info open failed",
                "Failed to launch ACTION_APPLICATION_DETAILS_SETTINGS for $targetPackage",
                "FALLBACK"
            )
            finishAndCleanup(job, success = false, summary = "Failed to open App Info", delayBeforeHideMs = 400L, onComplete = onComplete)
            return
        }

        logStep(
            repository,
            sessionId,
            1,
            "Trap Step 1 App Info opened",
            "Freeze overlay active. Opened App Info for $appLabel ($targetPackage). Rescanning in ${STEP_DELAY_MS}ms...",
            "SUCCESS"
        )

        scheduleDelayed(STEP_DELAY_MS) { runNextStep(job, onComplete) }
    }

    /**
     * Called by HeroAccessibilityService.onAccessibilityEvent when foreground window changes.
     * If the user tries to escape via Home/Recents while wipe is active, reopen App Info immediately!
     */
    fun onForegroundPackageObserved(observedPkg: String?) {
        val job = activeJob ?: return
        if (!isWipeInProgress || job.isDummyTest || job.step == WipeStep.FINISH_HOME) return
        if (observedPkg.isNullOrBlank()) return

        val now = System.currentTimeMillis()
        // Wait brief grace period right after opening App Info
        if (now - job.lastAppInfoLaunchMs < ESCAPE_GRACE_AFTER_OPEN_MS) return

        // Ignore SystemUI overlay/status transitions or HERO itself (our Freeze Overlay)
        val lower = observedPkg.lowercase()
        if (observedPkg == job.appContext.packageName ||
            lower == "com.android.systemui"
        ) {
            return
        }

        val isSettingsApp = isSettingsPackage(observedPkg, job.activeSettingsPackage)
        if (isSettingsApp) {
            job.activeSettingsPackage = observedPkg
            return
        }

        // User left Settings during active wipe! Reopen App Info and continue wipe!
        if (now - job.lastEscapeReopenMs < ESCAPE_REOPEN_THROTTLE_MS) return
        job.lastEscapeReopenMs = now

        logStep(
            job.repository,
            job.sessionId,
            stepNumberFor(job.step),
            "User tried to escape, resuming wipe",
            "Detected foreground switch to $observedPkg during ${job.step.name}. Reopening App Info.",
            "INFO"
        )

        TrapFreezeOverlay.show(job.appContext)
        job.step = WipeStep.FIND_STORAGE
        job.retryCount = 0
        openTargetAppInfo(job)

        activeRunnable?.let { mainHandler.removeCallbacks(it) }
        scheduleDelayed(STEP_DELAY_MS) {
            runNextStep(job) { _, _ -> }
        }
    }

    private fun isSettingsPackage(pkg: String, knownSettingsPkg: String?): Boolean {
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

    private fun openTargetAppInfo(job: WipeJob): Boolean {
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

    private fun runNextStep(job: WipeJob, onComplete: (Boolean, String) -> Unit) {
        if (activeJob !== job || !isWipeInProgress) return

        val service = HeroAccessibilityService.instance
        if (service == null) {
            logStep(
                job.repository,
                job.sessionId,
                stepNumberFor(job.step),
                "Accessibility disconnected",
                "HeroAccessibilityService became null during ${job.step.name}.",
                "FALLBACK"
            )
            finishAndCleanup(job, success = false, summary = "Accessibility disconnected", delayBeforeHideMs = 400L, onComplete = onComplete)
            return
        }

        // Remember active Settings package name for anti-escape detection
        val rootPkg = service.getCurrentRoot()?.packageName?.toString()
        if (!rootPkg.isNullOrBlank() && isSettingsPackage(rootPkg, job.activeSettingsPackage)) {
            job.activeSettingsPackage = rootPkg
        }

        when (job.step) {
            WipeStep.FIND_STORAGE -> executeFindAndTap(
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
                nextStep = WipeStep.FIND_CLEAR_STORAGE,
                onComplete = onComplete
            )

            WipeStep.FIND_CLEAR_STORAGE -> executeFindAndTap(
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
                excludePhrases = listOf(
                    "Clear cache",
                    "Cache"
                ),
                allowScroll = true,
                nextStep = WipeStep.FIND_CONFIRM,
                onComplete = onComplete
            )

            WipeStep.FIND_CONFIRM -> executeFindAndTap(
                job = job,
                service = service,
                stepNumber = 4,
                successTitle = "Step 4 Confirmed",
                candidates = listOf(
                    "Delete",
                    "Clear",
                    "OK",
                    "Confirm",
                    "Yes",
                    "Erase"
                ),
                excludePhrases = listOf(
                    "Cancel",
                    "Clear storage",
                    "Clear data",
                    "Clear cache",
                    "Delete app data?"
                ),
                allowScroll = false,
                nextStep = WipeStep.FINISH_HOME,
                onComplete = onComplete
            )

            WipeStep.FINISH_HOME -> {
                SessionLockManager.clearAllSessions()
                val homeOk = service.goHome()
                if (!homeOk) {
                    goHome(job.appContext)
                }

                // Log wipe success in Intruders + Wipe Debug Log
                logIntruder(
                    job.repository,
                    job.targetPackage,
                    wrongAttempts = 0,
                    trapTriggered = true,
                    actionTaken = "Auto Wipe succeeded",
                    notes = "Session ${job.sessionId} • Data cleared & returned Home"
                )
                logStep(
                    job.repository,
                    job.sessionId,
                    5,
                    "Step 5 Wipe complete",
                    "Executed GLOBAL_ACTION_HOME. Removing freeze overlay in ${HOME_OVERLAY_DISMISS_DELAY_MS}ms.",
                    "SUCCESS"
                )

                // Keep Freeze Overlay 500ms after Home is shown, then remove & optionally lock via Device Admin
                finishAndCleanup(
                    job = job,
                    success = true,
                    summary = "Auto wipe complete",
                    delayBeforeHideMs = HOME_OVERLAY_DISMISS_DELAY_MS,
                    lockDeviceAfterIfEnabled = true,
                    onComplete = onComplete
                )
            }
        }
    }

    private fun executeFindAndTap(
        job: WipeJob,
        service: HeroAccessibilityService,
        stepNumber: Int,
        successTitle: String,
        candidates: List<String>,
        excludePhrases: List<String>,
        allowScroll: Boolean,
        nextStep: WipeStep,
        onComplete: (Boolean, String) -> Unit
    ) {
        val root = service.getCurrentRoot()
        if (root == null) {
            handleRetryOrFail(
                job = job,
                service = service,
                stepNumber = stepNumber,
                reason = "rootInActiveWindow was null",
                sampleLabels = emptyList(),
                onComplete = onComplete
            )
            return
        }

        val match = service.findMatchingNode(root, candidates, excludePhrases)
        if (match == null) {
            val sample = service.collectVisibleLabels(root, limit = 8)
            if (allowScroll && job.retryCount < MAX_RETRIES - 1) {
                val scrolled = service.tryScrollForward(root)
                if (scrolled) {
                    logStep(
                        job.repository,
                        job.sessionId,
                        stepNumber,
                        "Scrolling to find target",
                        "Retry ${job.retryCount + 1}/$MAX_RETRIES • Scrolled forward. Visible: ${sample.joinToString(", ")}",
                        "INFO"
                    )
                }
            }
            handleRetryOrFail(
                job = job,
                service = service,
                stepNumber = stepNumber,
                reason = "No node matched ${candidates.joinToString("/")}",
                sampleLabels = sample,
                onComplete = onComplete
            )
            return
        }

        val (node, matchedLabel) = match

        // PRIMARY: performAction(ACTION_CLICK) on node or clickable parent/grandparent.
        // Works cleanly UNDERNEATH the Freeze Overlay without hiding it!
        val (nodeClicked, ancestorDepth) = service.clickNodeOrClickableAncestor(node)
        if (nodeClicked) {
            val viaNote = if (ancestorDepth == 0) {
                "ACTION_CLICK direct"
            } else {
                "ACTION_CLICK ancestor level $ancestorDepth"
            }
            logStep(
                job.repository,
                job.sessionId,
                stepNumber,
                successTitle,
                "Tapped \"$matchedLabel\" via $viaNote under overlay.",
                "SUCCESS"
            )
            job.step = nextStep
            job.retryCount = 0
            scheduleDelayed(STEP_DELAY_MS) { runNextStep(job, onComplete) }
            return
        }

        // FALLBACK ONLY: temporarily hide overlay -> wait 150ms -> dispatchGesture -> restore overlay immediately!
        val bounds = service.getNodeBounds(node)
        if (bounds != null) {
            val cx = bounds.centerX().toFloat()
            val cy = bounds.centerY().toFloat()
            logStep(
                job.repository,
                job.sessionId,
                stepNumber,
                "Overlay temporarily hidden for gesture fallback",
                "ACTION_CLICK failed for \"$matchedLabel\". Hiding overlay 150ms for tap at (${cx.toInt()}, ${cy.toInt()}).",
                "INFO"
            )
            TrapFreezeOverlay.runWithTemporaryHideForGesture(
                context = job.appContext,
                preTapDelayMs = 150L
            ) { restoreOverlay ->
                val dispatched = service.dispatchTapGesture(cx, cy) { completed ->
                    restoreOverlay()
                    logStep(
                        job.repository,
                        job.sessionId,
                        stepNumber,
                        if (completed) successTitle else "Coordinate tap cancelled",
                        "Fallback gesture tap (${cx.toInt()}, ${cy.toInt()}) for \"$matchedLabel\" completed=$completed; overlay restored.",
                        if (completed) "SUCCESS" else "FALLBACK"
                    )
                    if (activeJob === job && isWipeInProgress) {
                        job.step = nextStep
                        job.retryCount = 0
                        scheduleDelayed(STEP_DELAY_MS) { runNextStep(job, onComplete) }
                    }
                }
                if (!dispatched) {
                    restoreOverlay()
                    if (activeJob === job && isWipeInProgress) {
                        handleRetryOrFail(
                            job = job,
                            service = service,
                            stepNumber = stepNumber,
                            reason = "Matched \"$matchedLabel\" but ACTION_CLICK and dispatchGesture both failed",
                            sampleLabels = service.collectVisibleLabels(root, limit = 6),
                            onComplete = onComplete
                        )
                    }
                }
            }
            return
        }

        handleRetryOrFail(
            job = job,
            service = service,
            stepNumber = stepNumber,
            reason = "Matched \"$matchedLabel\" but click failed and bounds were empty",
            sampleLabels = service.collectVisibleLabels(root, limit = 6),
            onComplete = onComplete
        )
    }

    private fun handleRetryOrFail(
        job: WipeJob,
        service: HeroAccessibilityService,
        stepNumber: Int,
        reason: String,
        sampleLabels: List<String>,
        onComplete: (Boolean, String) -> Unit
    ) {
        if (job.retryCount < MAX_RETRIES - 1) {
            job.retryCount += 1
            logStep(
                job.repository,
                job.sessionId,
                stepNumber,
                "Rescan retry ${job.retryCount}/$MAX_RETRIES",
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
                "Step $stepNumber FAILED",
                "$reason after $MAX_RETRIES retries. Visible: [$visibleSummary]",
                "FALLBACK"
            )
            SessionLockManager.clearAllSessions()
            if (!service.goHome()) {
                goHome(job.appContext)
            }
            finishAndCleanup(
                job = job,
                success = false,
                summary = "Step $stepNumber failed: $reason",
                delayBeforeHideMs = HOME_OVERLAY_DISMISS_DELAY_MS,
                onComplete = onComplete
            )
        }
    }

    private fun finishAndCleanup(
        job: WipeJob,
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

    private fun scheduleDelayed(delayMs: Long, block: () -> Unit) {
        val runnable = Runnable {
            activeRunnable = null
            block()
        }
        activeRunnable = runnable
        mainHandler.postDelayed(runnable, delayMs)
    }

    private fun stepNumberFor(step: WipeStep): Int = when (step) {
        WipeStep.FIND_STORAGE -> 2
        WipeStep.FIND_CLEAR_STORAGE -> 3
        WipeStep.FIND_CONFIRM -> 4
        WipeStep.FINISH_HOME -> 5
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
