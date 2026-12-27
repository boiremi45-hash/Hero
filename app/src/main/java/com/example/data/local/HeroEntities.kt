package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "locked_apps")
data class LockedAppEntity(
    @PrimaryKey val packageName: String,
    val appName: String,
    val lockedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "intruder_logs")
data class IntruderLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val timestamp: Long = System.currentTimeMillis(),
    val targetPackage: String,
    val targetAppName: String,
    val wrongAttempts: Int,
    val trapTriggered: Boolean,
    val actionTaken: String,
    val notes: String = ""
)

@Entity(tableName = "trap_debug_logs")
data class TrapDebugLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val timestamp: Long = System.currentTimeMillis(),
    val sessionId: String,
    val stepNumber: Int,
    val stepTitle: String,
    val detail: String,
    val status: String // "INFO", "SUCCESS", "FALLBACK"
)
