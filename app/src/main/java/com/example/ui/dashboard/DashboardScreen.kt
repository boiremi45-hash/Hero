package com.example.ui.dashboard

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.HeroSettingsSnapshot
import com.example.data.PermissionStatus
import com.example.data.TrapAction
import com.example.ui.components.HeroCard
import com.example.ui.components.HeroShieldLogo
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.TrapActionSegmentedControl
import com.example.ui.components.TrapPendingOwnerBanner
import com.example.ui.theme.HeroBorder
import com.example.ui.theme.HeroBorderGold
import com.example.ui.theme.HeroDanger
import com.example.ui.theme.HeroGold
import com.example.ui.theme.HeroGoldBright
import com.example.ui.theme.HeroGoldContainer
import com.example.ui.theme.HeroIvory
import com.example.ui.theme.HeroMutedText
import com.example.ui.theme.HeroObsidian
import com.example.ui.theme.HeroSuccess
import com.example.ui.theme.HeroSurface
import com.example.ui.theme.HeroVoidBlack
import com.example.ui.theme.SpaceGrotesk

@Composable
fun DashboardScreen(
    settings: HeroSettingsSnapshot,
    permissions: PermissionStatus,
    serviceRunning: Boolean,
    lockedCount: Int,
    totalAttempts: Int,
    trapCount: Int,
    onToggleProtection: (Boolean) -> Unit,
    onSetTrapAction: (TrapAction) -> Unit,
    verifyRealPin: (String) -> Boolean,
    onCancelPendingTrap: () -> Unit,
    onOpenApps: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenLogs: () -> Unit,
    onOpenTestTrap: () -> Unit
) {
    var showCancelTrapPinDialog by remember { mutableStateOf(false) }
    var cancelPinInput by remember { mutableStateOf("") }
    var cancelPinError by remember { mutableStateOf<String?>(null) }

    val missingCorePerms = (!permissions.usageAccessGranted || !permissions.overlayGranted || !permissions.accessibilityEnabled)
    val statusColor by animateColorAsState(
        targetValue = if (settings.protectionEnabled && !missingCorePerms) HeroGold else HeroMutedText,
        label = "shield_status_color"
    )
    val previewBanner = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_hero_banner)
    } else null

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp)
    ) {
        // Brand Hero Card with generated obsidian-gold artwork
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = HeroObsidian,
            border = BorderStroke(1.dp, if (settings.protectionEnabled) HeroBorderGold else HeroBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                AsyncImage(
                    model = R.drawable.img_hero_banner,
                    contentDescription = "HERO security vault backdrop",
                    placeholder = previewBanner,
                    error = previewBanner,
                    contentScale = ContentScale.Crop,
                    alpha = if (settings.protectionEnabled) 0.55f else 0.25f,
                    modifier = Modifier
                        .matchParentSize()
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.Transparent,
                                    HeroVoidBlack.copy(alpha = 0.85f)
                                )
                            )
                        )
                )

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 24.dp)
                ) {
                    HeroShieldLogo(size = 76.dp, showGlowRing = settings.protectionEnabled)
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = "HERO",
                        fontFamily = SpaceGrotesk,
                        fontWeight = FontWeight.Bold,
                        fontSize = 30.sp,
                        letterSpacing = 5.sp,
                        color = HeroIvory
                    )
                    Text(
                        text = "App Lock & Anti-Theft Trap",
                        style = MaterialTheme.typography.bodySmall,
                        color = HeroGoldBright
                    )
                    Spacer(Modifier.height(14.dp))
                    StatusPill(
                        label = when {
                            !settings.protectionEnabled -> "PROTECTION OFF"
                            missingCorePerms -> "SETUP NEEDED"
                            serviceRunning -> "ENGINE ACTIVE • 500MS"
                            else -> "ARMED LOCAL"
                        },
                        isActive = settings.protectionEnabled && !missingCorePerms,
                        isWarning = settings.protectionEnabled && missingCorePerms
                    )
                    Spacer(Modifier.height(20.dp))

                    // Primary Protection Switch Row
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(HeroSurface.copy(alpha = 0.90f))
                            .border(1.dp, statusColor.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Master Protection",
                                style = MaterialTheme.typography.titleSmall,
                                color = HeroIvory
                            )
                            Text(
                                text = if (settings.protectionEnabled) "Lock monitor enabled offline" else "Tap to arm lock monitor",
                                style = MaterialTheme.typography.bodySmall,
                                color = HeroMutedText
                            )
                        }
                        Switch(
                            checked = settings.protectionEnabled,
                            onCheckedChange = onToggleProtection,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = HeroVoidBlack,
                                checkedTrackColor = HeroGold,
                                uncheckedThumbColor = HeroMutedText,
                                uncheckedTrackColor = HeroObsidian
                            ),
                            modifier = Modifier.testTag("protection_master_switch")
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(18.dp))

        // Quick Stats Grid
        SectionHeader(title = "Vault Overview")
        Spacer(Modifier.height(10.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            StatTile(
                label = "Locked Apps",
                value = lockedCount.toString(),
                icon = Icons.Filled.Lock,
                accent = HeroGold,
                modifier = Modifier.weight(1f),
                onClick = onOpenApps
            )
            StatTile(
                label = "Wrong PINs",
                value = totalAttempts.toString(),
                icon = Icons.Filled.Warning,
                accent = if (totalAttempts > 0) HeroDanger else HeroMutedText,
                modifier = Modifier.weight(1f),
                onClick = onOpenLogs
            )
            StatTile(
                label = "Traps Fired",
                value = trapCount.toString(),
                icon = Icons.Filled.Shield,
                accent = if (trapCount > 0) HeroGoldBright else HeroSuccess,
                modifier = Modifier.weight(1f),
                onClick = onOpenLogs
            )
        }

        if (missingCorePerms) {
            Spacer(Modifier.height(16.dp))
            HeroCard(highlighted = true, onClick = onOpenPermissions) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Permissions Needed",
                            style = MaterialTheme.typography.titleSmall,
                            color = HeroGoldBright
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "Grant Usage Access, Overlay, and Accessibility Auto Wipe so HERO locks and protects apps fully.",
                            style = MaterialTheme.typography.bodySmall,
                            color = HeroMutedText
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = "Open permissions",
                        tint = HeroGold
                    )
                }
            }
        }

        if (settings.trapPending.pending) {
            Spacer(Modifier.height(16.dp))
            TrapPendingOwnerBanner(
                pending = settings.trapPending,
                onRequestCancel = {
                    cancelPinInput = ""
                    cancelPinError = null
                    showCancelTrapPinDialog = true
                }
            )
        }

        Spacer(Modifier.height(18.dp))

        // Auto Trap Mode card with segmented control
        val modeLabel = if (settings.trapAction == TrapAction.UNINSTALL) {
            "Auto Trap Mode: Uninstall"
        } else {
            "Auto Trap Mode: Wipe"
        }
        SectionHeader(title = modeLabel)
        Spacer(Modifier.height(10.dp))
        HeroCard(highlighted = settings.trapAction == TrapAction.UNINSTALL) {
            Text(
                text = modeLabel,
                style = MaterialTheme.typography.titleSmall,
                color = HeroIvory
            )
            Spacer(Modifier.height(10.dp))
            TrapActionSegmentedControl(
                selectedAction = settings.trapAction,
                onSelectAction = onSetTrapAction
            )
        }

        Spacer(Modifier.height(18.dp))

        // Quick Actions
        SectionHeader(title = "Quick Actions")
        Spacer(Modifier.height(10.dp))
        HeroCard {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Filled.Security,
                    contentDescription = "Offline protection",
                    tint = HeroGold,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "100% Local & Offline",
                        style = MaterialTheme.typography.titleSmall,
                        color = HeroIvory
                    )
                    Text(
                        text = "Zero accounts, zero cloud, zero internet access.",
                        style = MaterialTheme.typography.bodySmall,
                        color = HeroMutedText
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = onOpenApps,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = HeroGold,
                        contentColor = HeroVoidBlack
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("dashboard_manage_apps_button")
                ) {
                    Text("Lock Apps", style = MaterialTheme.typography.labelLarge)
                }
                OutlinedButton(
                    onClick = onOpenTestTrap,
                    border = BorderStroke(1.dp, HeroBorderGold),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("dashboard_test_trap_button")
                ) {
                    Text(
                        text = if (settings.safeTestModeEnabled) "Run Test Trap" else "Permissions",
                        color = HeroGoldBright,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }

        Spacer(Modifier.height(24.dp))
    }

    if (showCancelTrapPinDialog) {
        AlertDialog(
            onDismissRequest = { showCancelTrapPinDialog = false },
            containerColor = HeroSurface,
            title = { Text("Cancel Pending Trap", color = HeroIvory) },
            text = {
                Column {
                    Text(
                        "Enter owner Real PIN to cancel TrapPending for ${settings.trapPending.targetAppName.ifBlank { settings.trapPending.targetPackage }}.",
                        style = MaterialTheme.typography.bodySmall,
                        color = HeroMutedText
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = cancelPinInput,
                        onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) { cancelPinInput = it; cancelPinError = null } },
                        label = { Text("Real PIN") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        isError = cancelPinError != null,
                        supportingText = { if (cancelPinError != null) Text(cancelPinError!!, color = HeroDanger) }
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (verifyRealPin(cancelPinInput)) {
                        onCancelPendingTrap()
                        showCancelTrapPinDialog = false
                    } else {
                        cancelPinError = "Incorrect Real PIN"
                    }
                }) {
                    Text("Cancel Trap", color = HeroDanger)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCancelTrapPinDialog = false }) {
                    Text("Keep Armed", color = HeroGold)
                }
            }
        )
    }
}

@Composable
private fun StatTile(
    label: String,
    value: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = HeroSurface,
        border = BorderStroke(1.dp, HeroBorder),
        modifier = modifier
    ) {
        Column(
            horizontalAlignment = Alignment.Start,
            modifier = Modifier.padding(14.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(HeroGoldContainer)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = accent,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = value,
                fontFamily = SpaceGrotesk,
                fontWeight = FontWeight.Bold,
                fontSize = 24.sp,
                color = HeroIvory
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = HeroMutedText,
                maxLines = 1
            )
        }
    }
}
