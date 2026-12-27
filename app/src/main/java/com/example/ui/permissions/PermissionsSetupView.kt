package com.example.ui.permissions

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.QueryStats
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.PermissionChecker
import com.example.data.PermissionStatus
import com.example.ui.components.HeroCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.HeroGold
import com.example.ui.theme.HeroIvory
import com.example.ui.theme.HeroMutedText
import com.example.ui.theme.HeroSurfaceHigh
import com.example.ui.theme.HeroVoidBlack

@Composable
fun PermissionChecklistCards(
    status: PermissionStatus,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { onRefresh() }

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        PermissionRowCard(
            icon = Icons.Outlined.QueryStats,
            title = "Usage Access",
            description = "Detects the active foreground app every 500ms so locked apps trigger HERO immediately.",
            isGranted = status.usageAccessGranted,
            isOptional = false,
            buttonLabel = if (status.usageAccessGranted) "Open Settings" else "Grant Access",
            testTag = "perm_usage_access",
            onClick = {
                runCatching { context.startActivity(PermissionChecker.usageAccessIntent()) }
            }
        )

        PermissionRowCard(
            icon = Icons.Outlined.Layers,
            title = "Display Over Other Apps",
            description = "Lets the full-screen HERO lock screen appear smoothly over protected apps.",
            isGranted = status.overlayGranted,
            isOptional = false,
            buttonLabel = if (status.overlayGranted) "Open Settings" else "Allow Overlay",
            testTag = "perm_overlay",
            onClick = {
                runCatching { context.startActivity(PermissionChecker.overlaySettingsIntent(context)) }
            }
        )

        PermissionRowCard(
            icon = Icons.Outlined.NotificationsActive,
            title = "Notifications & Service",
            description = "Keeps the offline Foreground Service active with a persistent status indicator.",
            isGranted = status.notificationsGranted,
            isOptional = false,
            buttonLabel = if (status.notificationsGranted) "Configured" else "Allow",
            testTag = "perm_notifications",
            onClick = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !status.notificationsGranted) {
                    notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    runCatching { context.startActivity(PermissionChecker.notificationSettingsIntent(context)) }
                }
            }
        )

        PermissionRowCard(
            icon = Icons.Outlined.AdminPanelSettings,
            title = "Device Admin (Optional)",
            description = "Allows HERO to lock your device screen immediately if Trap Mode is triggered.",
            isGranted = status.deviceAdminActive,
            isOptional = true,
            buttonLabel = if (status.deviceAdminActive) "Active" else "Enable Admin",
            testTag = "perm_device_admin",
            onClick = {
                if (!status.deviceAdminActive) {
                    runCatching { context.startActivity(PermissionChecker.deviceAdminIntent(context)) }
                }
            }
        )

        // Compliant note explaining why Accessibility Service is omitted in favor of guided App Info flow
        HeroCard(highlighted = false) {
            Row(verticalAlignment = Alignment.Top) {
                Icon(
                    imageVector = Icons.Outlined.Security,
                    contentDescription = "Guided wipe mode",
                    tint = HeroGold,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Guided Wipe Mode",
                            style = MaterialTheme.typography.titleSmall,
                            color = HeroIvory
                        )
                        StatusPill(label = "READY", isActive = false, isWarning = true)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Uses zero-permission App Info redirect and optional Device Admin lock instead of Accessibility Service automation for Play Creator Program compliance.",
                        style = MaterialTheme.typography.bodySmall,
                        color = HeroMutedText
                    )
                }
            }
        }
    }
}

@Composable
private fun PermissionRowCard(
    icon: ImageVector,
    title: String,
    description: String,
    isGranted: Boolean,
    isOptional: Boolean,
    buttonLabel: String,
    testTag: String,
    onClick: () -> Unit
) {
    HeroCard(highlighted = !isGranted && !isOptional) {
        Row(verticalAlignment = Alignment.Top) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = if (isGranted) HeroGold else HeroMutedText,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        color = HeroIvory,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    StatusPill(
                        label = if (isGranted) "ON" else "OFF",
                        isActive = isGranted,
                        isWarning = isOptional && !isGranted
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = HeroMutedText
                )
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = onClick,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isGranted) HeroSurfaceHigh else HeroGold,
                        contentColor = if (isGranted) HeroIvory else HeroVoidBlack
                    ),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag(testTag)
                ) {
                    Text(text = buttonLabel, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}
