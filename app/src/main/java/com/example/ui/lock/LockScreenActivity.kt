package com.example.ui.lock

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.example.HeroApplication
import com.example.data.HeroPreferences
import com.example.data.PermissionChecker
import com.example.data.SessionLockManager
import com.example.service.TrapFreezeOverlay
import com.example.service.TrapWipeExecutor
import com.example.ui.theme.HeroTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Full-screen App Lock & Anti-Theft Trap Activity.
 * Pressing Back or Home never reveals the locked app behind it.
 */
class LockScreenActivity : FragmentActivity() {

    private val app by lazy { application as HeroApplication }
    private val repository by lazy { app.repository }

    private var targetPackage: String = ""
    private var isDummyTest: Boolean = false
    private var enteredPin by mutableStateOf("")
    private var isErrorShake by mutableStateOf(false)
    private var errorSignal by mutableIntStateOf(0)
    private var lockoutRemainingSec by mutableIntStateOf(0)
    private var trapContinueTapCount = 0
    private var sessionWrongAttempts = 0
    private var phase by mutableStateOf<LockScreenPhase>(LockScreenPhase.Locked)
    private var unlockedSuccessfully = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        disableTransitions()

        targetPackage = intent.getStringExtra(EXTRA_TARGET_PACKAGE).orEmpty()
        isDummyTest = intent.getBooleanExtra(EXTRA_IS_DUMMY_TEST, false)

        if (targetPackage.isEmpty()) {
            TrapFreezeOverlay.hideInstantLockCurtain()
            finish()
            return
        }

        // During TrapPending, opening target app MUST NOT show PIN — show freeze overlay & resume trap!
        val pending = repository.prefs.readTrapPending()
        if (!isDummyTest && pending.pending && pending.targetPackage == targetPackage) {
            TrapFreezeOverlay.hideInstantLockCurtain()
            TrapFreezeOverlay.show(applicationContext)
            TrapWipeExecutor.resumePendingTrap(
                context = applicationContext,
                repository = repository,
                reason = "Target app opened during TrapPending"
            )
            finish()
            disableTransitions()
            return
        }

        // Prevent Back button from revealing the locked app OR dismissing the trap dialog
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when (phase) {
                    is LockScreenPhase.TrapDialog,
                    is LockScreenPhase.FakeUnlocking -> {
                        // Do not allow easy dismissal during trap flow
                    }
                    is LockScreenPhase.ProtectionActive -> {
                        finishAfterTrap()
                    }
                    is LockScreenPhase.Locked -> {
                        if (isDummyTest) {
                            finish()
                        } else {
                            TrapWipeExecutor.goHome(this@LockScreenActivity)
                            finish()
                        }
                    }
                }
            }
        })

        val appName = repository.appsProvider.getAppLabel(targetPackage)
        val appIcon = repository.appsProvider.getAppIcon(targetPackage)

        setContent {
            val settings by repository.settingsFlow.collectAsState()

            LaunchedEffect(settings.lockoutUntilMs) {
                while (true) {
                    val remaining = ((settings.lockoutUntilMs - System.currentTimeMillis()) / 1000L).toInt()
                    lockoutRemainingSec = remaining.coerceAtLeast(0)
                    if (remaining <= 0) break
                    delay(500L)
                }
            }

            HeroTheme {
                LockScreenContent(
                    appName = appName,
                    appIcon = appIcon,
                    pinLength = settings.realPinLength,
                    biometricEnabled = settings.biometricEnabled && PermissionChecker.isBiometricReady(this),
                    revealPinTrapEnabled = settings.revealPinTrapEnabled,
                    isDummyTest = isDummyTest,
                    enteredPin = enteredPin,
                    isErrorShake = isErrorShake,
                    errorSignal = errorSignal,
                    lockoutRemainingSec = lockoutRemainingSec,
                    phase = phase,
                    onDigit = { digit -> handleDigit(digit) },
                    onDelete = {
                        if (enteredPin.isNotEmpty()) {
                            enteredPin = enteredPin.dropLast(1)
                            isErrorShake = false
                        }
                    },
                    onBiometricClick = { launchBiometricPrompt(appName) },
                    onRevealPinClick = { triggerTrapDialog() },
                    onAlphaTrapSubmit = { input -> handleAlphaInput(input) },
                    onTrapContinueTap = { handleTrapContinueTap() },
                    onProtectionDone = { finishAfterTrap() }
                )
            }
        }

        // Automatically offer BiometricPrompt once on launch if enabled
        val settings = repository.settingsFlow.value
        if (settings.biometricEnabled &&
            PermissionChecker.isBiometricReady(this) &&
            System.currentTimeMillis() > settings.lockoutUntilMs
        ) {
            window.decorView.postDelayed({
                if (phase is LockScreenPhase.Locked && !isFinishing) {
                    launchBiometricPrompt(appName)
                }
            }, 250L)
        }
    }

    private fun handleDigit(digit: String) {
        if (lockoutRemainingSec > 0 || phase !is LockScreenPhase.Locked) return
        val settings = repository.settingsFlow.value
        val maxLen = maxOf(settings.realPinLength, if (settings.hasTrapPin) settings.trapPinLength else 4)
        if (enteredPin.length >= maxLen) return

        vibrateLight()
        enteredPin += digit
        isErrorShake = false

        // Check secondary trap PIN first (exact match triggers trap popup silently!)
        if (settings.hasTrapPin && settings.revealPinTrapEnabled && enteredPin.length == settings.trapPinLength) {
            if (repository.prefs.verifyTrapPin(enteredPin)) {
                enteredPin = ""
                triggerTrapDialog()
                return
            }
        }

        // Check Real PIN when length matches
        if (enteredPin.length == settings.realPinLength) {
            if (repository.prefs.verifyRealPin(enteredPin)) {
                unlockApp()
            } else {
                // If a longer trap PIN might still be being typed, keep accepting until maxLen
                if (settings.hasTrapPin && settings.trapPinLength > settings.realPinLength && enteredPin.length < maxLen) {
                    return
                }
                handleWrongPin()
            }
        } else if (enteredPin.length == maxLen) {
            handleWrongPin()
        }
    }

    private fun handleAlphaInput(input: String) {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return

        if (repository.prefs.verifyRealPin(trimmed)) {
            unlockApp()
        } else if (repository.settingsFlow.value.revealPinTrapEnabled &&
            (repository.prefs.matchesTrapKeyword(trimmed) || repository.prefs.verifyTrapPin(trimmed))
        ) {
            triggerTrapDialog()
        } else {
            handleWrongPin()
        }
    }

    private fun handleWrongPin() {
        sessionWrongAttempts += 1
        val (streak, lockoutUntil) = repository.prefs.recordWrongAttempt()
        isErrorShake = true
        errorSignal += 1
        enteredPin = ""
        vibrateError()

        if (lockoutUntil > System.currentTimeMillis()) {
            lockoutRemainingSec = ((lockoutUntil - System.currentTimeMillis()) / 1000L).toInt().coerceAtLeast(1)
        }

        if (streak >= HeroPreferences.MAX_WRONG_ATTEMPTS) {
            lifecycleScope.launch {
                repository.logIntruderEvent(
                    targetPackage = targetPackage,
                    wrongAttempts = sessionWrongAttempts,
                    trapTriggered = true,
                    actionTaken = "5 incorrect PIN attempts — Trap triggered",
                    notes = if (isDummyTest) "Safe Test Mode" else "Live lock screen"
                )
            }
            executeTrapNow("5 incorrect PIN attempts")
            return
        }

        lifecycleScope.launch {
            repository.logIntruderEvent(
                targetPackage = targetPackage,
                wrongAttempts = sessionWrongAttempts,
                trapTriggered = false,
                actionTaken = "Wrong PIN entered",
                notes = if (isDummyTest) "Safe Test Mode" else "Live lock screen"
            )
        }
    }

    override fun onResume() {
        super.onResume()
        // Dismiss the instant native lock curtain once our Compose PIN screen is ready on screen
        window.decorView.post {
            TrapFreezeOverlay.hideInstantLockCurtain()
        }
    }

    private fun unlockApp() {
        unlockedSuccessfully = true
        repository.prefs.resetWrongAttempts()
        SessionLockManager.markUnlocked(targetPackage)
        TrapFreezeOverlay.hideInstantLockCurtain()
        vibrateLight()
        finish()
        disableTransitions()
    }

    private fun triggerTrapDialog() {
        trapContinueTapCount = 0
        enteredPin = ""
        isErrorShake = false
        SessionLockManager.clearAllSessions()
        phase = LockScreenPhase.TrapDialog
    }

    private fun handleTrapContinueTap() {
        trapContinueTapCount += 1
        vibrateLight()
        // Count silently! Do NOT show progress (no 1/5, 2/5). On 5th tap execute trap mode immediately.
        if (trapContinueTapCount >= 5) {
            executeTrapNow("Reveal pin Continue 5x")
        }
    }

    private fun executeTrapNow(triggerReason: String) {
        SessionLockManager.clearAllSessions()
        // Show full-screen WindowManager Freeze Overlay immediately so thief sees Unlocking... and cannot touch anything
        TrapFreezeOverlay.show(applicationContext)
        phase = LockScreenPhase.FakeUnlocking

        TrapWipeExecutor.startWipe(
            context = applicationContext,
            repository = repository,
            targetPackage = targetPackage,
            wrongAttempts = sessionWrongAttempts,
            isDummyTest = isDummyTest,
            triggerReason = triggerReason,
            onAccessibilityOff = {
                // After 2s overlay, Accessibility is OFF — return straight to PIN screen
                runOnUiThread {
                    trapContinueTapCount = 0
                    enteredPin = ""
                    phase = LockScreenPhase.Locked
                }
            },
            onComplete = { _, summary ->
                if (isDummyTest) {
                    runOnUiThread {
                        phase = LockScreenPhase.ProtectionActive(
                            headline = summary,
                            isDummyTest = true
                        )
                    }
                }
            }
        )

        // For real apps with active Accessibility trap, close LockScreenActivity immediately
        // while Freeze Overlay stays on top so Settings runs invisibly underneath.
        if (!isDummyTest && TrapWipeExecutor.isWipeInProgress) {
            finish()
            disableTransitions()
        }
    }

    private fun disableTransitions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    private fun finishAfterTrap() {
        SessionLockManager.clearAllSessions()
        if (!isDummyTest) {
            TrapWipeExecutor.goHome(this)
        }
        finish()
    }

    private fun launchBiometricPrompt(appName: String) {
        val executor = ContextCompat.getMainExecutor(this)
        val prompt = BiometricPrompt(
            this,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    unlockApp()
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("HERO Protected")
            .setSubtitle("Unlock $appName")
            .setNegativeButtonText("Use PIN")
            .build()
        runCatching { prompt.authenticate(info) }
    }

    private fun vibrateLight() {
        val vibrator = getVibrator() ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator.vibrate(VibrationEffect.createOneShot(18L, VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(18L)
        }
    }

    private fun vibrateError() {
        val vibrator = getVibrator() ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 70, 50, 70), -1))
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(longArrayOf(0, 70, 50, 70), -1)
        }
    }

    private fun getVibrator(): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    override fun onDestroy() {
        if (!unlockedSuccessfully && SessionLockManager.currentLockScreenPackage == targetPackage) {
            SessionLockManager.currentLockScreenPackage = null
        }
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_TARGET_PACKAGE = "extra_target_package"
        private const val EXTRA_IS_DUMMY_TEST = "extra_is_dummy_test"

        fun createIntent(
            context: Context,
            targetPackage: String,
            isDummyTest: Boolean
        ): Intent = Intent(context, LockScreenActivity::class.java).apply {
            putExtra(EXTRA_TARGET_PACKAGE, targetPackage)
            putExtra(EXTRA_IS_DUMMY_TEST, isDummyTest)
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_NO_ANIMATION
            )
        }
    }
}
