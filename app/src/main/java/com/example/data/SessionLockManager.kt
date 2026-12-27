package com.example.data

import java.util.concurrent.ConcurrentHashMap

/**
 * Tracks unlocked packages strictly for the active foreground session.
 * Immediately clears unlocked sessions when:
 * - User leaves the locked app (switches to Home, another app, or HERO)
 * - Screen turns off (ACTION_SCREEN_OFF)
 * - Trap Mode triggers
 */
object SessionLockManager {
    private val unlockedPackages = ConcurrentHashMap.newKeySet<String>()

    @Volatile
    var currentLockScreenPackage: String? = null

    fun markUnlocked(packageName: String) {
        unlockedPackages.clear()
        unlockedPackages.add(packageName)
        if (currentLockScreenPackage == packageName) {
            currentLockScreenPackage = null
        }
    }

    fun isUnlocked(packageName: String): Boolean {
        return unlockedPackages.contains(packageName)
    }

    /**
     * Immediately re-locks any previously unlocked app the moment the foreground moves away from it.
     */
    fun onForegroundChanged(activePackage: String, heroPackageName: String) {
        // Ignore HERO's own LockScreenActivity while it is displayed on top
        if (currentLockScreenPackage != null && activePackage == heroPackageName) {
            return
        }
        if (unlockedPackages.isNotEmpty() && !unlockedPackages.contains(activePackage)) {
            unlockedPackages.clear()
        }
    }

    fun forceRelockPackage(packageName: String) {
        unlockedPackages.remove(packageName)
    }

    fun clearAllSessions() {
        unlockedPackages.clear()
        currentLockScreenPackage = null
    }
}
