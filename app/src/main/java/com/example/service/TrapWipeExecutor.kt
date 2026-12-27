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
 * Real multi-step Accessibility Auto Wipe Executor.
 *
 * Uses Handler.postDelayed(1800ms) between steps and rescans rootInActiveWindow after every step:
 *   Step 1: Open App Info for targetPackage
 *   Step 2: Find & tap "Storage & cache" / "Storage" (up to 3 retries + scroll + gesture fallback)
 *   Step 3: Find & tap "Clear storage" / "Clear data" (up to 3 retries + scroll + gesture fallback)
 *   Step 4: Find & tap confirm "Delete" / "Clear" / "OK" (up to 3 retries + gesture fallback)
 *   Step 5: Go Home, clear unlocked sessions, optionally lock phone via Device Admin AFTER wipe
 *
 * If Accessibility Service is OFF, does NOT pretend to wipe — logs "Accessibility OFF" and stops.
 */
object TrapWipeExecutor {

    private const val STEP_DELAY_MS = 1800L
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
        var retryCount: Int = 0
    )

    private var activeRunnable: Runnable? = null

    fun cancelActiveWipe() {
        activeRunnable?.let { mainHandler.removeCallbacks(it) }
        activeRunnable = null
        isWipeInProgress = false
    }

    /**
     * Entry point invoked immediately after the fake "Unlocking..." screen finishes (<= 2s).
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

        // Always clear unlocked sessions immediately when Trap Mode triggers!
        SessionLockManager.clearAllSessions()

        // Safe Test Mode: wipe HERO's own local dummy vault records without leaving app
        if (isDummyTest) {
            isWipeInProgress = true
            val prevCount = repository.settingsFlow.value.dummyAppRecords
            logStep(repository, sessionId, 1, "Trap triggered (Dummy)", "Safe Test Mode targeting $appLabel ($targetPackage)", "INFO")
            logIntruder(repository, targetPackage, wrongAttempts, true, "Dummy Vault wiped", "Session $sessionId • Safe Test Mode")
            scheduleDelayed {
                repository.prefs.wipeDummyRecords()
                logStep(repository, sessionId, 2, "Dummy vault cleared", "Wiped $prevCount local test records to 0.", "SUCCESS")
                isWipeInProgress = false
                onComplete(true, "Dummy Vault cleared ($prevCount -> 0)")
            }
            return
        }

        // Real target app: verify Accessibility Service is actually ON and connected
        val service = HeroAccessibilityService.instance
        if (service == null || !PermissionChecker.isAccessibilityEnabled(appContext)) {
            logStep(
                repository,
                sessionId,
                1,
                "Accessibility OFF",
                "Cannot auto-wipe $appLabel ($targetPackage): Accessibility Service is OFF. Returning to lock screen.",
                "FALLBACK"
            )
            logIntruder(
                repository,
                targetPackage,
                wrongAttempts,
                true,
                "Accessibility OFF",
                "Session $sessionId • Auto wipe aborted — app kept locked"
            )
            isWipeInProgress = false
            onAccessibilityOff()
            return
        }

        // Auto-clear toggle disabled in settings
        if (!repository.settingsFlow.value.autoClearDataEnabled) {
            logStep(
                repository,
                sessionId,
                1,
                "Auto Wipe disabled",
                "Auto Wipe setting is OFF for $appLabel ($targetPackage). App remains locked.",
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
            isWipeInProgress = false
            onAccessibilityOff()
            return
        }

        // Begin real multi-step Accessibility wipe!
        cancelActiveWipe()
        isWipeInProgress = true

        logIntruder(
            repository,
            targetPackage,
            wrongAttempts,
            true,
            "Auto Wipe started",
            "Session $sessionId • Opening App Info & wiping storage"
        )

        val opened = runCatching {
            val intent = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:$targetPackage")
            ).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_NO_HISTORY
                )
            }
            appContext.startActivity(intent)
            true
        }.getOrDefault(false)

        if (!opened) {
            logStep(
                repository,
                sessionId,
                1,
                "App Info open failed",
                "Failed to launch ACTION_APPLICATION_DETAILS_SETTINGS for $targetPackage",
                "FALLBACK"
            )
            isWipeInProgress = false
            onComplete(false, "Failed to open App Info")
            return
        }

        logStep(
            repository,
            sessionId,
            1,
            "Trap Step 1 App Info opened",
            "Opened App Info for $appLabel ($targetPackage). Rescanning in 1800ms...",
            "SUCCESS"
        )

        val job = WipeJob(
            appContext = appContext,
            repository = repository,
            sessionId = sessionId,
            targetPackage = targetPackage,
            appLabel = appLabel,
            step = WipeStep.FIND_STORAGE,
            retryCount = 0
        )

        scheduleDelayed { runNextStep(job, onComplete) }
    }

    private fun runNextStep(job: WipeJob, onComplete: (Boolean, String) -> Unit) {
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
            finishAndCleanup(job, success = false, summary = "Accessibility disconnected", onComplete = onComplete)
            return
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

                // Device Admin is strictly OPTIONAL to lock the phone AFTER wipe completes
                val lockedScreen = if (PermissionChecker.isDeviceAdminActive(job.appContext)) {
                    HeroDeviceAdminReceiver.lockDeviceNow(job.appContext)
                } else {
                    false
                }

                val detail = if (lockedScreen) {
                    "Returned Home, cleared session & locked device via Device Admin."
                } else {
                    "Returned Home & cleared session. Target app is re-locked."
                }
                logStep(job.repository, job.sessionId, 5, "Step 5 Wipe complete", detail, "SUCCESS")
                finishAndCleanup(job, success = true, summary = "Auto wipe complete", onComplete = onComplete)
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
            // Scroll forward on retries 0 and 1 if allowed (helpful on long App Info screens)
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
        val (nodeClicked, ancestorDepth) = service.clickNodeOrClickableAncestor(node)

        if (nodeClicked) {
            val viaNote = if (ancestorDepth == 0) {
                "direct node click"
            } else {
                "ancestor level $ancestorDepth click"
            }
            logStep(
                job.repository,
                job.sessionId,
                stepNumber,
                successTitle,
                "Tapped \"$matchedLabel\" via $viaNote.",
                "SUCCESS"
            )
            job.step = nextStep
            job.retryCount = 0
            scheduleDelayed { runNextStep(job, onComplete) }
            return
        }

        // Coordinate fallback tap via dispatchGesture using node screen bounds!
        val bounds = service.getNodeBounds(node)
        if (bounds != null) {
            val cx = bounds.centerX().toFloat()
            val cy = bounds.centerY().toFloat()
            val dispatched = service.dispatchTapGesture(cx, cy) { completed ->
                logStep(
                    job.repository,
                    job.sessionId,
                    stepNumber,
                    if (completed) successTitle else "Coordinate tap cancelled",
                    "Coordinate fallback tap at (${cx.toInt()}, ${cy.toInt()}) for \"$matchedLabel\" completed=$completed.",
                    if (completed) "SUCCESS" else "FALLBACK"
                )
            }
            if (dispatched) {
                logStep(
                    job.repository,
                    job.sessionId,
                    stepNumber,
                    "Coordinate fallback sent",
                    "Dispatched gesture tap at (${cx.toInt()}, ${cy.toInt()}) for \"$matchedLabel\" (bounds=$bounds).",
                    "INFO"
                )
                job.step = nextStep
                job.retryCount = 0
                scheduleDelayed { runNextStep(job, onComplete) }
                return
            }
        }

        handleRetryOrFail(
            job = job,
            service = service,
            stepNumber = stepNumber,
            reason = "Matched \"$matchedLabel\" but click & coordinate gesture both failed",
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
                "$reason. Retrying in 1800ms...",
                "INFO"
            )
            scheduleDelayed { runNextStep(job, onComplete) }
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
                job,
                success = false,
                summary = "Step $stepNumber failed: $reason",
                onComplete = onComplete
            )
        }
    }

    private fun finishAndCleanup(
        job: WipeJob,
        success: Boolean,
        summary: String,
        onComplete: (Boolean, String) -> Unit
    ) {
        activeRunnable = null
        isWipeInProgress = false
        SessionLockManager.clearAllSessions()
        onComplete(success, summary)
    }

    private fun scheduleDelayed(block: () -> Unit) {
        val runnable = Runnable {
            activeRunnable = null
            block()
        }
        activeRunnable = runnable
        mainHandler.postDelayed(runnable, STEP_DELAY_MS)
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
