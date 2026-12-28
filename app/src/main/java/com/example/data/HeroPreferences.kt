package com.example.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

enum class TrapAction {
    WIPE,
    UNINSTALL;

    companion object {
        fun fromName(name: String?): TrapAction {
            return if (name.equals(UNINSTALL.name, ignoreCase = true)) UNINSTALL else WIPE
        }
    }
}

data class TrapPendingState(
    val pending: Boolean = false,
    val targetPackage: String = "",
    val targetAppName: String = "",
    val action: TrapAction = TrapAction.WIPE,
    val currentStep: String = "",
    val startTimeMs: Long = 0L,
    val sessionId: String = ""
)

data class HeroSettingsSnapshot(
    val onboardingDone: Boolean = false,
    val realPinLength: Int = 4,
    val hasTrapPin: Boolean = false,
    val trapPinLength: Int = 4,
    val secretTrapCode: String = "WIPE",
    val protectionEnabled: Boolean = false,
    val biometricEnabled: Boolean = false,
    val revealPinTrapEnabled: Boolean = true,
    val autoClearDataEnabled: Boolean = true,
    val trapAction: TrapAction = TrapAction.WIPE,
    val trapPending: TrapPendingState = TrapPendingState(),
    val safeTestModeEnabled: Boolean = false,
    val dummyAppRecords: Int = 12,
    val dummyLastWipedAt: Long = 0L,
    val wrongAttemptsStreak: Int = 0,
    val lockoutUntilMs: Long = 0L
)

class HeroPreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settingsFlow = MutableStateFlow(readSnapshot())
    val settingsFlow: StateFlow<HeroSettingsSnapshot> = _settingsFlow.asStateFlow()

    private fun readSnapshot(): HeroSettingsSnapshot = HeroSettingsSnapshot(
        onboardingDone = prefs.getBoolean(KEY_ONBOARDING_DONE, false),
        realPinLength = prefs.getInt(KEY_REAL_PIN_LENGTH, 4),
        hasTrapPin = !prefs.getString(KEY_TRAP_PIN_HASH, null).isNullOrEmpty(),
        trapPinLength = prefs.getInt(KEY_TRAP_PIN_LENGTH, 4),
        secretTrapCode = prefs.getString(KEY_SECRET_TRAP_CODE, "WIPE") ?: "WIPE",
        protectionEnabled = prefs.getBoolean(KEY_PROTECTION_ENABLED, false),
        biometricEnabled = prefs.getBoolean(KEY_BIOMETRIC_ENABLED, false),
        revealPinTrapEnabled = prefs.getBoolean(KEY_REVEAL_PIN_TRAP, true),
        autoClearDataEnabled = prefs.getBoolean(KEY_AUTO_CLEAR_DATA, true),
        trapAction = TrapAction.fromName(prefs.getString(KEY_TRAP_ACTION, TrapAction.WIPE.name)),
        trapPending = readTrapPending(),
        safeTestModeEnabled = prefs.getBoolean(KEY_SAFE_TEST_MODE, false),
        dummyAppRecords = prefs.getInt(KEY_DUMMY_RECORDS, 12),
        dummyLastWipedAt = prefs.getLong(KEY_DUMMY_WIPED_AT, 0L),
        wrongAttemptsStreak = prefs.getInt(KEY_WRONG_STREAK, 0),
        lockoutUntilMs = prefs.getLong(KEY_LOCKOUT_UNTIL, 0L)
    )

    fun readTrapPending(): TrapPendingState = TrapPendingState(
        pending = prefs.getBoolean(KEY_TRAP_PENDING, false),
        targetPackage = prefs.getString(KEY_TRAP_TARGET_PKG, "") ?: "",
        targetAppName = prefs.getString(KEY_TRAP_TARGET_NAME, "") ?: "",
        action = TrapAction.fromName(prefs.getString(KEY_TRAP_PENDING_ACTION, TrapAction.WIPE.name)),
        currentStep = prefs.getString(KEY_TRAP_CURRENT_STEP, "") ?: "",
        startTimeMs = prefs.getLong(KEY_TRAP_START_TIME, 0L),
        sessionId = prefs.getString(KEY_TRAP_SESSION_ID, "") ?: ""
    )

    fun isTrapPending(): Boolean = prefs.getBoolean(KEY_TRAP_PENDING, false)

    fun saveTrapPending(
        targetPackage: String,
        targetAppName: String,
        action: TrapAction,
        currentStep: String,
        sessionId: String,
        startTimeMs: Long = System.currentTimeMillis()
    ) {
        prefs.edit()
            .putBoolean(KEY_TRAP_PENDING, true)
            .putString(KEY_TRAP_TARGET_PKG, targetPackage)
            .putString(KEY_TRAP_TARGET_NAME, targetAppName)
            .putString(KEY_TRAP_PENDING_ACTION, action.name)
            .putString(KEY_TRAP_CURRENT_STEP, currentStep)
            .putLong(KEY_TRAP_START_TIME, startTimeMs)
            .putString(KEY_TRAP_SESSION_ID, sessionId)
            .apply()
        notifyChanged()
    }

    fun updateTrapPendingStep(stepName: String, actionOverride: TrapAction? = null) {
        val editor = prefs.edit().putString(KEY_TRAP_CURRENT_STEP, stepName)
        if (actionOverride != null) {
            editor.putString(KEY_TRAP_PENDING_ACTION, actionOverride.name)
        }
        editor.apply()
        notifyChanged()
    }

    fun clearTrapPending() {
        prefs.edit()
            .putBoolean(KEY_TRAP_PENDING, false)
            .remove(KEY_TRAP_TARGET_PKG)
            .remove(KEY_TRAP_TARGET_NAME)
            .remove(KEY_TRAP_PENDING_ACTION)
            .remove(KEY_TRAP_CURRENT_STEP)
            .remove(KEY_TRAP_START_TIME)
            .remove(KEY_TRAP_SESSION_ID)
            .apply()
        notifyChanged()
    }

    fun setTrapAction(action: TrapAction) {
        prefs.edit().putString(KEY_TRAP_ACTION, action.name).apply()
        notifyChanged()
    }

    private fun notifyChanged() {
        _settingsFlow.value = readSnapshot()
    }

    fun hasRealPin(): Boolean = !prefs.getString(KEY_REAL_PIN_HASH, null).isNullOrEmpty()

    fun setRealPin(pin: String) {
        val salt = generateSalt()
        val hash = hashWithSalt(pin, salt)
        prefs.edit()
            .putString(KEY_REAL_PIN_SALT, salt)
            .putString(KEY_REAL_PIN_HASH, hash)
            .putInt(KEY_REAL_PIN_LENGTH, pin.length)
            .apply()
        notifyChanged()
    }

    fun verifyRealPin(candidate: String): Boolean {
        val salt = prefs.getString(KEY_REAL_PIN_SALT, null) ?: return false
        val expectedHash = prefs.getString(KEY_REAL_PIN_HASH, null) ?: return false
        return MessageDigest.isEqual(
            hashWithSalt(candidate, salt).toByteArray(),
            expectedHash.toByteArray()
        )
    }

    fun setTrapPin(pin: String?) {
        val editor = prefs.edit()
        if (pin.isNullOrEmpty()) {
            editor.remove(KEY_TRAP_PIN_SALT).remove(KEY_TRAP_PIN_HASH)
        } else {
            val salt = generateSalt()
            val hash = hashWithSalt(pin, salt)
            editor.putString(KEY_TRAP_PIN_SALT, salt)
                .putString(KEY_TRAP_PIN_HASH, hash)
                .putInt(KEY_TRAP_PIN_LENGTH, pin.length)
        }
        editor.apply()
        notifyChanged()
    }

    fun verifyTrapPin(candidate: String): Boolean {
        val salt = prefs.getString(KEY_TRAP_PIN_SALT, null) ?: return false
        val expectedHash = prefs.getString(KEY_TRAP_PIN_HASH, null) ?: return false
        return MessageDigest.isEqual(
            hashWithSalt(candidate, salt).toByteArray(),
            expectedHash.toByteArray()
        )
    }

    fun matchesTrapKeyword(input: String): Boolean {
        val configured = (prefs.getString(KEY_SECRET_TRAP_CODE, "WIPE") ?: "WIPE").trim()
        return configured.isNotEmpty() && input.trim().equals(configured, ignoreCase = true)
    }

    fun setSecretTrapCode(code: String) {
        val clean = code.trim().uppercase().ifEmpty { "WIPE" }
        prefs.edit().putString(KEY_SECRET_TRAP_CODE, clean).apply()
        notifyChanged()
    }

    fun setOnboardingDone(done: Boolean) {
        prefs.edit().putBoolean(KEY_ONBOARDING_DONE, done).apply()
        notifyChanged()
    }

    fun setProtectionEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_PROTECTION_ENABLED, enabled).apply()
        notifyChanged()
    }

    fun setBiometricEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_BIOMETRIC_ENABLED, enabled).apply()
        notifyChanged()
    }

    fun setRevealPinTrapEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_REVEAL_PIN_TRAP, enabled).apply()
        notifyChanged()
    }

    fun setAutoClearDataEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_CLEAR_DATA, enabled).apply()
        notifyChanged()
    }

    fun setSafeTestModeEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SAFE_TEST_MODE, enabled).apply()
        notifyChanged()
    }

    fun refillDummyRecords(count: Int = 12) {
        prefs.edit().putInt(KEY_DUMMY_RECORDS, count).apply()
        notifyChanged()
    }

    fun wipeDummyRecords() {
        prefs.edit()
            .putInt(KEY_DUMMY_RECORDS, 0)
            .putLong(KEY_DUMMY_WIPED_AT, System.currentTimeMillis())
            .apply()
        notifyChanged()
    }

    fun recordWrongAttempt(): Pair<Int, Long> {
        val next = prefs.getInt(KEY_WRONG_STREAK, 0) + 1
        val lockoutUntil = if (next >= MAX_WRONG_ATTEMPTS) {
            System.currentTimeMillis() + LOCKOUT_DURATION_MS
        } else {
            prefs.getLong(KEY_LOCKOUT_UNTIL, 0L)
        }
        prefs.edit()
            .putInt(KEY_WRONG_STREAK, if (next >= MAX_WRONG_ATTEMPTS) 0 else next)
            .putLong(KEY_LOCKOUT_UNTIL, lockoutUntil)
            .apply()
        notifyChanged()
        return next to lockoutUntil
    }

    fun resetWrongAttempts() {
        prefs.edit()
            .putInt(KEY_WRONG_STREAK, 0)
            .putLong(KEY_LOCKOUT_UNTIL, 0L)
            .apply()
        notifyChanged()
    }

    private fun generateSalt(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        return if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            Base64.getEncoder().encodeToString(bytes)
        } else {
            android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
        }
    }

    private fun hashWithSalt(pin: String, salt: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        val input = "$salt::$pin::hero-local-vault".toByteArray(Charsets.UTF_8)
        val digest = md.digest(input)
        return digest.joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val PREFS_NAME = "hero_security_prefs"
        private const val KEY_ONBOARDING_DONE = "onboarding_done"
        private const val KEY_REAL_PIN_SALT = "real_pin_salt"
        private const val KEY_REAL_PIN_HASH = "real_pin_hash"
        private const val KEY_REAL_PIN_LENGTH = "real_pin_length"
        private const val KEY_TRAP_PIN_SALT = "trap_pin_salt"
        private const val KEY_TRAP_PIN_HASH = "trap_pin_hash"
        private const val KEY_TRAP_PIN_LENGTH = "trap_pin_length"
        private const val KEY_SECRET_TRAP_CODE = "secret_trap_code"
        private const val KEY_PROTECTION_ENABLED = "protection_enabled"
        private const val KEY_BIOMETRIC_ENABLED = "biometric_enabled"
        private const val KEY_REVEAL_PIN_TRAP = "reveal_pin_trap"
        private const val KEY_AUTO_CLEAR_DATA = "auto_clear_data"
        private const val KEY_TRAP_ACTION = "trap_action"
        private const val KEY_TRAP_PENDING = "trap_pending"
        private const val KEY_TRAP_TARGET_PKG = "trap_target_pkg"
        private const val KEY_TRAP_TARGET_NAME = "trap_target_name"
        private const val KEY_TRAP_PENDING_ACTION = "trap_pending_action"
        private const val KEY_TRAP_CURRENT_STEP = "trap_current_step"
        private const val KEY_TRAP_START_TIME = "trap_start_time"
        private const val KEY_TRAP_SESSION_ID = "trap_session_id"
        private const val KEY_SAFE_TEST_MODE = "safe_test_mode"
        private const val KEY_DUMMY_RECORDS = "dummy_records"
        private const val KEY_DUMMY_WIPED_AT = "dummy_wiped_at"
        private const val KEY_WRONG_STREAK = "wrong_streak"
        private const val KEY_LOCKOUT_UNTIL = "lockout_until"

        const val MAX_WRONG_ATTEMPTS = 5
        const val LOCKOUT_DURATION_MS = 30_000L
        const val DUMMY_PACKAGE_NAME = "com.hero.applock.dummytest"
        const val DUMMY_APP_NAME = "HERO Dummy Vault (Test)"
    }
}
