package com.example.data

import java.util.concurrent.ConcurrentHashMap

/**
 * Tracks per-session unlocked packages so owners can use an unlocked app smoothly.
 * Automatically re-locks any package after leaving it for > 30 seconds OR on screen off.
 */
object SessionLockManager {
    private const val RELOCK_AWAY_TIMEOUT_MS = 30_000L

    private val unlockedLastSeenMs = ConcurrentHashMap<String, Long>()
    @Volatile
    var currentLockScreenPackage: String? = null

    fun markUnlocked(packageName: String) {
        unlockedLastSeenMs[packageName] = System.currentTimeMillis()
        if (currentLockScreenPackage == packageName) {
            currentLockScreenPackage = null
        }
    }

    fun isUnlocked(packageName: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        val lastSeen = unlockedLastSeenMs[packageName] ?: return false
        return if (nowMs - lastSeen <= RELOCK_AWAY_TIMEOUT_MS) {
            true
        } else {
            unlockedLastSeenMs.remove(packageName)
            false
        }
    }

    fun touchActivePackage(packageName: String, nowMs: Long = System.currentTimeMillis()) {
        if (unlockedLastSeenMs.containsKey(packageName)) {
            unlockedLastSeenMs[packageName] = nowMs
        }
        // Expire any other unlocked apps that haven't been active for > 30s
        val iterator = unlockedLastSeenMs.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (entry.key != packageName && nowMs - entry.value > RELOCK_AWAY_TIMEOUT_MS) {
                iterator.remove()
            }
        }
    }

    fun forceRelockPackage(packageName: String) {
        unlockedLastSeenMs.remove(packageName)
    }

    fun clearAllSessions() {
        unlockedLastSeenMs.clear()
        currentLockScreenPackage = null
    }
}
