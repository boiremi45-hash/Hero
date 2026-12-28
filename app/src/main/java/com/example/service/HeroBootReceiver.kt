package com.example.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.HeroPreferences

class HeroBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == Intent.ACTION_BOOT_COMPLETED) {
            val prefs = HeroPreferences(context)
            if (prefs.settingsFlow.value.protectionEnabled || prefs.isTrapPending()) {
                HeroLockService.start(context)
            }
        }
    }
}
