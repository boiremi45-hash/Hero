package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        LockedAppEntity::class,
        IntruderLogEntity::class,
        TrapDebugLogEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class HeroDatabase : RoomDatabase() {
    abstract fun lockedAppDao(): LockedAppDao
    abstract fun intruderLogDao(): IntruderLogDao
    abstract fun trapDebugLogDao(): TrapDebugLogDao

    companion object {
        @Volatile
        private var INSTANCE: HeroDatabase? = null

        fun getInstance(context: Context): HeroDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    HeroDatabase::class.java,
                    "hero_vault.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
