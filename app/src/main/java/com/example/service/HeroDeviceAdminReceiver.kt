package com.example.service

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent

/**
 * Optional Device Admin receiver.
 * Used exclusively to lock the device immediately when Anti-Theft Trap Mode executes.
 */
class HeroDeviceAdminReceiver : DeviceAdminReceiver() {

    override fun onEnabled(context: Context, intent: Intent) {
        super.onEnabled(context, intent)
    }

    override fun onDisabled(context: Context, intent: Intent) {
        super.onDisabled(context, intent)
    }

    companion object {
        fun lockDeviceNow(context: Context): Boolean {
            return runCatching {
                val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
                val component = ComponentName(context, HeroDeviceAdminReceiver::class.java)
                if (dpm.isAdminActive(component)) {
                    dpm.lockNow()
                    true
                } else {
                    false
                }
            }.getOrDefault(false)
        }
    }
}
