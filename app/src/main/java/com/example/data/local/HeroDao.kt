package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface LockedAppDao {
    @Query("SELECT * FROM locked_apps ORDER BY appName ASC")
    fun observeLockedApps(): Flow<List<LockedAppEntity>>

    @Query("SELECT packageName FROM locked_apps")
    suspend fun getLockedPackageNames(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLockedApp(app: LockedAppEntity)

    @Query("DELETE FROM locked_apps WHERE packageName = :packageName")
    suspend fun deleteLockedApp(packageName: String)

    @Query("SELECT COUNT(*) FROM locked_apps")
    fun observeLockedCount(): Flow<Int>
}

@Dao
interface IntruderLogDao {
    @Query("SELECT * FROM intruder_logs ORDER BY timestamp DESC")
    fun observeLogs(): Flow<List<IntruderLogEntity>>

    @Query("SELECT COUNT(*) FROM intruder_logs WHERE trapTriggered = 1")
    fun observeTrapCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM intruder_logs")
    fun observeTotalAttemptsCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLog(log: IntruderLogEntity): Long

    @Query("DELETE FROM intruder_logs")
    suspend fun clearAll()
}

@Dao
interface TrapDebugLogDao {
    @Query("SELECT * FROM trap_debug_logs ORDER BY timestamp DESC, id DESC LIMIT 150")
    fun observeDebugLogs(): Flow<List<TrapDebugLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertStep(entry: TrapDebugLogEntity)

    @Query("DELETE FROM trap_debug_logs")
    suspend fun clearAll()
}
