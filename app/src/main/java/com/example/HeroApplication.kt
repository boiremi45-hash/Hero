package com.example

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.example.data.HeroPreferences
import com.example.data.HeroRepository
import com.example.data.InstalledAppsProvider
import com.example.data.local.HeroDatabase

class HeroApplication : Application() {
    lateinit var repository: HeroRepository
        private set

    override fun onCreate() {
        super.onCreate()
        val database = HeroDatabase.getInstance(this)
        val prefs = HeroPreferences(this)
        val appsProvider = InstalledAppsProvider(this)
        repository = HeroRepository(database, prefs, appsProvider)
        createProtectionChannel()
    }

    private fun createProtectionChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_PROTECTION,
                getString(R.string.protection_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.protection_channel_desc)
                setShowBadge(false)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }

    companion object {
        const val CHANNEL_PROTECTION = "hero_protection_channel"
    }
}
