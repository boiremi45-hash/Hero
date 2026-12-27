package com.example.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Build

data class InstalledAppInfo(
    val packageName: String,
    val appName: String,
    val icon: Drawable?,
    val isLocked: Boolean = false
)

class InstalledAppsProvider(private val context: Context) {

    /**
     * Queries installed launchable apps using the manifest <queries> filter for MAIN/LAUNCHER.
     * Excludes HERO itself, Settings, and the active Home launcher.
     */
    fun loadLaunchableApps(lockedPackages: Set<String>): List<InstalledAppInfo> {
        val pm = context.packageManager
        val excludedPackages = buildExcludedPackages(pm)

        val mainIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }

        val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(
                mainIntent,
                PackageManager.ResolveInfoFlags.of(0L)
            )
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(mainIntent, 0)
        }

        val seen = HashSet<String>()
        val result = ArrayList<InstalledAppInfo>(resolveInfos.size)

        for (info in resolveInfos) {
            val pkg = info.activityInfo?.packageName ?: continue
            if (pkg in excludedPackages || !seen.add(pkg)) continue

            val label = runCatching { info.loadLabel(pm).toString() }.getOrDefault(pkg)
            val icon = runCatching { info.loadIcon(pm) }.getOrNull()
            result.add(
                InstalledAppInfo(
                    packageName = pkg,
                    appName = label,
                    icon = icon,
                    isLocked = pkg in lockedPackages
                )
            )
        }

        return result.sortedWith(
            compareByDescending<InstalledAppInfo> { it.isLocked }
                .thenBy { it.appName.lowercase() }
        )
    }

    fun getAppLabel(packageName: String): String {
        if (packageName == HeroPreferences.DUMMY_PACKAGE_NAME) {
            return HeroPreferences.DUMMY_APP_NAME
        }
        val pm = context.packageManager
        return runCatching {
            val appInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(packageName, 0)
            }
            pm.getApplicationLabel(appInfo).toString()
        }.getOrDefault(packageName)
    }

    fun getAppIcon(packageName: String): Drawable? {
        if (packageName == HeroPreferences.DUMMY_PACKAGE_NAME) return null
        return runCatching { context.packageManager.getApplicationIcon(packageName) }.getOrNull()
    }

    fun getExcludedPackages(): Set<String> = buildExcludedPackages(context.packageManager)

    private fun buildExcludedPackages(pm: PackageManager): Set<String> {
        val excluded = mutableSetOf(
            context.packageName,
            "com.android.settings",
            "com.android.systemui",
            "com.google.android.packageinstaller",
            "com.android.packageinstaller"
        )
        val homeIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
        }
        val homeResolve = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.resolveActivity(homeIntent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
        }
        homeResolve?.activityInfo?.packageName?.let { excluded.add(it) }
        return excluded
    }
}
