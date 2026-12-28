package com.example.data

import java.util.concurrent.ConcurrentHashMap

/**
 * Tracks unlocked packages strictly for the active foreground session.
 *
 * Fixes the double-PIN bug:
 * After markUnlocked(pkg), UsageStatsManager briefly reports HERO's finishing
 * LockScreenActivity before the target app's ACTIVITY_RESUMED event flushes.
 * We grant a 2.5s transition grace period (and require seeing the unlocked app back
 * in foreground before re-locking on navigation away) so entering the correct PIN
 * once ALWAYS opens the app exactly once.
 *
 * Immediately re-locks on:
 * - Leaving the unlocked app (Home / another app / HERO after grace period)
 * - Screen off (ACTION_SCREEN_OFF)
 * - Trap Mode trigger
 */
object SessionLockManager {
    private const val UNLOCK_TRANSITION_GRACE_MS = 2_500L

    private val unlockedPackages = ConcurrentHashMap.newKeySet<String>()

    @Volatile
    var currentLockScreenPackage: String? = null

    @Volatile
    private var lastUnlockedPackage: String? = null

    @Volatile
    private var lastUnlockedAtMs: Long = 0L

    @Volatile
    private var sawUnlockedAppBackInForeground: Boolean = false

    fun markUnlocked(packageName: String) {
        unlockedPackages.clear()
        unlockedPackages.add(packageName)
        lastUnlockedPackage = packageName
        lastUnlockedAtMs = System.currentTimeMillis()
        sawUnlockedAppBackInForeground = false
        if (currentLockScreenPackage == packageName) {
            currentLockScreenPackage = null
        }
    }

    fun isUnlocked(packageName: String): Boolean {
        return unlockedPackages.contains(packageName)
    }

    fun wasJustUnlocked(packageName: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        return packageName == lastUnlockedPackage && (nowMs - lastUnlockedAtMs) < UNLOCK_TRANSITION_GRACE_MS
    }

    /**
     * Immediately re-locks any previously unlocked app once the user genuinely leaves it,
     * WITHOUT falsely wiping the session while LockScreenActivity is still closing.
     */
    fun onForegroundChanged(
        activePackage: String,
        heroPackageName: String,
        homePackage: String?,
        nowMs: Long = System.currentTimeMillis()
    ) {
        if (unlockedPackages.isEmpty()) return

        // If the unlocked app itself is now in the foreground, confirm we landed inside it
        if (unlockedPackages.contains(activePackage)) {
            sawUnlockedAppBackInForeground = true
            return
        }

        // Ignore HERO's own LockScreenActivity while it is displayed or finishing right after unlock
        if (activePackage == heroPackageName) {
            val inGrace = (nowMs - lastUnlockedAtMs) < UNLOCK_TRANSITION_GRACE_MS
            if (currentLockScreenPackage != null || inGrace) {
                return
            }
        }

        // Going Home ALWAYS immediately re-locks (unless inside the tiny initial transition before seeing app)
        if (homePackage != null && activePackage == homePackage) {
            if (sawUnlockedAppBackInForeground || (nowMs - lastUnlockedAtMs) >= 1_200L) {
                clearAllSessions()
            }
            return
        }

        // Switching to a genuinely different app re-locks immediately
        if (sawUnlockedAppBackInForeground || (nowMs - lastUnlockedAtMs) >= UNLOCK_TRANSITION_GRACE_MS) {
            clearAllSessions()
        }
    }

    fun forceRelockPackage(packageName: String) {
        unlockedPackages.remove(packageName)
        if (lastUnlockedPackage == packageName) {
            lastUnlockedPackage = null
            lastUnlockedAtMs = 0L
            sawUnlockedAppBackInForeground = false
        }
    }

    fun clearAllSessions() {
        unlockedPackages.clear()
        currentLockScreenPackage = null
        lastUnlockedPackage = null
        lastUnlockedAtMs = 0L
        sawUnlockedAppBackInForeground = false
    }
}
