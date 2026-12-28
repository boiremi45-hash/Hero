package com.example.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.HeroSettingsSnapshot
import com.example.data.PermissionStatus
import com.example.data.TrapAction
import com.example.data.local.TrapDebugLogEntity
import com.example.ui.components.HeroCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.TrapActionSegmentedControl
import com.example.ui.components.TrapPendingOwnerBanner
import com.example.ui.theme.HeroBorder
import com.example.ui.theme.HeroBorderGold
import com.example.ui.theme.HeroDanger
import com.example.ui.theme.HeroGold
import com.example.ui.theme.HeroGoldBright
import com.example.ui.theme.HeroIvory
import com.example.ui.theme.HeroMutedText
import com.example.ui.theme.HeroObsidian
import com.example.ui.theme.HeroSubtleText
import com.example.ui.theme.HeroSurface
import com.example.ui.theme.HeroVoidBlack
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SettingsScreen(
    settings: HeroSettingsSnapshot,
    permissions: PermissionStatus,
    debugLogs: List<TrapDebugLogEntity>,
    verifyRealPin: (String) -> Boolean,
    onChangeRealPin: (String) -> Unit,
    onSetTrapPin: (String?) -> Unit,
    onSetTrapKeyword: (String) -> Unit,
    onToggleBiometric: (Boolean) -> Unit,
    onToggleRevealPinTrap: (Boolean) -> Unit,
    onToggleAutoClear: (Boolean) -> Unit,
    onSetTrapAction: (TrapAction) -> Unit,
    onCancelPendingTrap: () -> Unit,
    onToggleSafeTestMode: (Boolean) -> Unit,
    onLaunchDummyTest: () -> Unit,
    onRefillDummyData: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenIntruderLog: () -> Unit,
    onClearDebugLogs: () -> Unit
) {
    var showChangePinDialog by remember { mutableStateOf(false) }
    var showTrapPinDialog by remember { mutableStateOf(false) }
    var showTrapWordDialog by remember { mutableStateOf(false) }
    var showDebugLogDialog by remember { mutableStateOf(false) }
    var showVerifyForTestMode by remember { mutableStateOf(false) }
    var showVerifyForCancelTrap by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp)
    ) {
        Text(
            text = "Security Settings",
            style = MaterialTheme.typography.headlineLarge,
            color = HeroIvory
        )
        Text(
            text = "All secrets and logs remain encrypted/hashed locally.",
            style = MaterialTheme.typography.bodySmall,
            color = HeroMutedText
        )

        if (settings.trapPending.pending) {
            Spacer(Modifier.height(14.dp))
            TrapPendingOwnerBanner(
                pending = settings.trapPending,
                onRequestCancel = { showVerifyForCancelTrap = true }
            )
        }

        Spacer(Modifier.height(18.dp))

        // Authentication section
        SectionHeader(title = "Authentication")
        Spacer(Modifier.height(10.dp))
        HeroCard {
            SettingsActionRow(
                icon = Icons.Filled.Key,
                title = "Change Real PIN",
                subtitle = "Current length: ${settings.realPinLength} digits",
                testTag = "setting_change_real_pin",
                onClick = { showChangePinDialog = true }
            )
            HorizontalDivider(color = HeroBorder, modifier = Modifier.padding(vertical = 12.dp))
            SettingsToggleRow(
                icon = Icons.Filled.Fingerprint,
                title = "Fingerprint Unlock",
                subtitle = if (permissions.biometricAvailable) {
                    "Use Android BiometricPrompt"
                } else {
                    "Biometrics unavailable on this device"
                },
                checked = settings.biometricEnabled,
                enabled = permissions.biometricAvailable,
                testTag = "setting_biometric_toggle",
                onCheckedChange = onToggleBiometric
            )
        }

        Spacer(Modifier.height(18.dp))

        // Anti-Theft Trap section
        SectionHeader(title = "Anti-Theft Trap")
        Spacer(Modifier.height(10.dp))
        HeroCard {
            SettingsToggleRow(
                icon = Icons.Filled.VisibilityOff,
                title = "Reveal Pin Trap",
                subtitle = "Show subtle \"Reveal pin\" button on lock screen",
                checked = settings.revealPinTrapEnabled,
                enabled = true,
                testTag = "setting_reveal_trap_toggle",
                onCheckedChange = onToggleRevealPinTrap
            )
            HorizontalDivider(color = HeroBorder, modifier = Modifier.padding(vertical = 12.dp))
            SettingsToggleRow(
                icon = Icons.Filled.Security,
                title = "Auto Trap Mode",
                subtitle = if (permissions.accessibilityEnabled) {
                    "Accessibility ON — triggers automatically on Reveal pin 5x or 5 wrong PINs"
                } else {
                    "Accessibility OFF — tap Permission Setup below to enable Auto Trap"
                },
                checked = settings.autoClearDataEnabled,
                enabled = true,
                testTag = "setting_auto_clear_toggle",
                onCheckedChange = onToggleAutoClear
            )
            HorizontalDivider(color = HeroBorder, modifier = Modifier.padding(vertical = 12.dp))
            Text(
                text = "Trap Action",
                style = MaterialTheme.typography.titleSmall,
                color = HeroIvory
            )
            Spacer(Modifier.height(8.dp))
            TrapActionSegmentedControl(
                selectedAction = settings.trapAction,
                onSelectAction = onSetTrapAction
            )
            HorizontalDivider(color = HeroBorder, modifier = Modifier.padding(vertical = 12.dp))
            SettingsActionRow(
                icon = Icons.Filled.Warning,
                title = "Secondary Trap PIN",
                subtitle = if (settings.hasTrapPin) "Configured (${settings.trapPinLength} digits)" else "Not set • Tap to configure",
                testTag = "setting_trap_pin",
                onClick = { showTrapPinDialog = true }
            )
            HorizontalDivider(color = HeroBorder, modifier = Modifier.padding(vertical = 12.dp))
            SettingsActionRow(
                icon = Icons.Filled.Key,
                title = "Hidden Trap Code Word",
                subtitle = "Currently: ${settings.secretTrapCode} (type in passphrase input)",
                testTag = "setting_trap_keyword",
                onClick = { showTrapWordDialog = true }
            )
        }

        Spacer(Modifier.height(18.dp))

        // Safe Test Mode section
        SectionHeader(title = "Safe Test Mode")
        Spacer(Modifier.height(10.dp))
        HeroCard(highlighted = settings.safeTestModeEnabled) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Filled.Science,
                    contentDescription = "Safe test mode",
                    tint = HeroGold,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Test Trap on Dummy App",
                        style = MaterialTheme.typography.titleSmall,
                        color = HeroIvory
                    )
                    Text(
                        text = "Requires Real PIN to enable. Safely simulates full trap wipe without touching real apps.",
                        style = MaterialTheme.typography.bodySmall,
                        color = HeroMutedText
                    )
                }
                Switch(
                    checked = settings.safeTestModeEnabled,
                    onCheckedChange = { wantEnable ->
                        if (wantEnable) {
                            showVerifyForTestMode = true
                        } else {
                            onToggleSafeTestMode(false)
                        }
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = HeroVoidBlack,
                        checkedTrackColor = HeroGold,
                        uncheckedThumbColor = HeroMutedText,
                        uncheckedTrackColor = HeroObsidian
                    ),
                    modifier = Modifier.testTag("setting_safe_test_switch")
                )
            }

            if (settings.safeTestModeEnabled) {
                Spacer(Modifier.height(14.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Dummy Vault records: ${settings.dummyAppRecords}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (settings.dummyAppRecords > 0) HeroGoldBright else HeroDanger
                    )
                    StatusPill(
                        label = if (settings.dummyAppRecords > 0) "POPULATED" else "WIPED",
                        isActive = settings.dummyAppRecords > 0
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Button(
                        onClick = onLaunchDummyTest,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = HeroGold,
                            contentColor = HeroVoidBlack
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("launch_dummy_test_button")
                    ) {
                        Text("Test Trap Now", style = MaterialTheme.typography.labelLarge)
                    }
                    OutlinedButton(
                        onClick = onRefillDummyData,
                        border = BorderStroke(1.dp, HeroBorder),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("refill_dummy_data_button")
                    ) {
                        Text("Refill", color = HeroIvory, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }

        Spacer(Modifier.height(18.dp))

        // System & Logs
        SectionHeader(title = "System & Diagnostics")
        Spacer(Modifier.height(10.dp))
        HeroCard {
            SettingsActionRow(
                icon = Icons.Filled.Security,
                title = "Permission Setup",
                subtitle = "Usage Access, Overlay, Notifications & Device Admin",
                testTag = "setting_open_permissions",
                onClick = onOpenPermissions
            )
            HorizontalDivider(color = HeroBorder, modifier = Modifier.padding(vertical = 12.dp))
            SettingsActionRow(
                icon = Icons.Filled.Warning,
                title = "Intruder Attempts Log",
                subtitle = "View wrong PIN attempts and trap history",
                testTag = "setting_open_intruder_log",
                onClick = onOpenIntruderLog
            )
            HorizontalDivider(color = HeroBorder, modifier = Modifier.padding(vertical = 12.dp))
            SettingsActionRow(
                icon = Icons.Filled.BugReport,
                title = "Trap Execution Debug Log",
                subtitle = "${debugLogs.size} recorded step entries",
                testTag = "setting_open_debug_log",
                onClick = { showDebugLogDialog = true }
            )
        }

        Spacer(Modifier.height(24.dp))
    }

    if (showChangePinDialog) {
        ChangePinDialog(
            verifyRealPin = verifyRealPin,
            onDismiss = { showChangePinDialog = false },
            onSave = { newPin ->
                onChangeRealPin(newPin)
                showChangePinDialog = false
            }
        )
    }

    if (showTrapPinDialog) {
        TrapPinDialog(
            hasExisting = settings.hasTrapPin,
            onDismiss = { showTrapPinDialog = false },
            onSave = { pin ->
                onSetTrapPin(pin)
                showTrapPinDialog = false
            }
        )
    }

    if (showTrapWordDialog) {
        TrapWordDialog(
            currentWord = settings.secretTrapCode,
            onDismiss = { showTrapWordDialog = false },
            onSave = { word ->
                onSetTrapKeyword(word)
                showTrapWordDialog = false
            }
        )
    }

    if (showVerifyForTestMode) {
        VerifyPinDialog(
            title = "Confirm Real PIN",
            description = "Enter your Real PIN to enable Safe Test Mode.",
            verifyRealPin = verifyRealPin,
            onDismiss = { showVerifyForTestMode = false },
            onVerified = {
                onToggleSafeTestMode(true)
                showVerifyForTestMode = false
            }
        )
    }

    if (showVerifyForCancelTrap) {
        VerifyPinDialog(
            title = "Cancel Pending Trap",
            description = "Enter your Real PIN to clear TrapPending for ${settings.trapPending.targetAppName.ifBlank { settings.trapPending.targetPackage }}.",
            verifyRealPin = verifyRealPin,
            onDismiss = { showVerifyForCancelTrap = false },
            onVerified = {
                onCancelPendingTrap()
                showVerifyForCancelTrap = false
            }
        )
    }

    if (showDebugLogDialog) {
        DebugLogDialog(
            logs = debugLogs,
            onClear = onClearDebugLogs,
            onDismiss = { showDebugLogDialog = false }
        )
    }
}

@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    testTag: String,
    onClick: () -> Unit
) {
    androidx.compose.material3.Surface(
        onClick = onClick,
        color = androidx.compose.ui.graphics.Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp)
        ) {
            Icon(icon, contentDescription = title, tint = HeroGold, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = HeroIvory)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = HeroMutedText)
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = null,
                tint = HeroMutedText,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun SettingsToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(
            imageVector = icon,
            contentDescription = title,
            tint = if (enabled) HeroGold else HeroMutedText,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = HeroIvory)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = HeroMutedText)
        }
        Spacer(Modifier.width(8.dp))
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = HeroVoidBlack,
                checkedTrackColor = HeroGold,
                uncheckedThumbColor = HeroMutedText,
                uncheckedTrackColor = HeroObsidian
            ),
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun VerifyPinDialog(
    title: String,
    description: String,
    verifyRealPin: (String) -> Boolean,
    onDismiss: () -> Unit,
    onVerified: () -> Unit
) {
    var input by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = HeroSurface,
        title = { Text(title, color = HeroIvory) },
        text = {
            Column {
                Text(description, color = HeroMutedText, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = input,
                    onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) { input = it; error = null } },
                    label = { Text("Real PIN") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    isError = error != null,
                    supportingText = { if (error != null) Text(error!!, color = HeroDanger) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = HeroGold,
                        unfocusedBorderColor = HeroBorder,
                        focusedTextColor = HeroIvory,
                        unfocusedTextColor = HeroIvory
                    )
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (verifyRealPin(input)) onVerified() else error = "Incorrect Real PIN"
            }) {
                Text("Verify", color = HeroGold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = HeroMutedText) }
        }
    )
}

@Composable
private fun ChangePinDialog(
    verifyRealPin: (String) -> Boolean,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var currentPin by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = HeroSurface,
        title = { Text("Change Real PIN", color = HeroIvory) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = currentPin,
                    onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) { currentPin = it; error = null } },
                    label = { Text("Current PIN") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
                )
                OutlinedTextField(
                    value = newPin,
                    onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) { newPin = it; error = null } },
                    label = { Text("New PIN (4-6 digits)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
                )
                OutlinedTextField(
                    value = confirmPin,
                    onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) { confirmPin = it; error = null } },
                    label = { Text("Confirm New PIN") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
                )
                if (error != null) {
                    Text(error!!, color = HeroDanger, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                when {
                    !verifyRealPin(currentPin) -> error = "Current PIN is incorrect."
                    newPin.length !in 4..6 -> error = "PIN must be 4 to 6 digits."
                    newPin != confirmPin -> error = "New PINs do not match."
                    else -> onSave(newPin)
                }
            }) {
                Text("Save", color = HeroGold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = HeroMutedText) }
        }
    )
}

@Composable
private fun TrapPinDialog(
    hasExisting: Boolean,
    onDismiss: () -> Unit,
    onSave: (String?) -> Unit
) {
    var trapPin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = HeroSurface,
        title = { Text("Secondary Trap PIN", color = HeroIvory) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Entering this PIN on the lock screen silently opens the trap popup instead of unlocking.",
                    style = MaterialTheme.typography.bodySmall,
                    color = HeroMutedText
                )
                OutlinedTextField(
                    value = trapPin,
                    onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) { trapPin = it; error = null } },
                    label = { Text("Trap PIN (4-6 digits)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
                )
                if (error != null) {
                    Text(error!!, color = HeroDanger, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (trapPin.length !in 4..6) {
                    error = "Must be 4 to 6 digits."
                } else {
                    onSave(trapPin)
                }
            }) {
                Text("Save", color = HeroGold)
            }
        },
        dismissButton = {
            Row {
                if (hasExisting) {
                    TextButton(onClick = { onSave(null) }) {
                        Text("Remove", color = HeroDanger)
                    }
                }
                TextButton(onClick = onDismiss) { Text("Cancel", color = HeroMutedText) }
            }
        }
    )
}

@Composable
private fun TrapWordDialog(
    currentWord: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var word by remember { mutableStateOf(currentWord) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = HeroSurface,
        title = { Text("Hidden Trap Code Word", color = HeroIvory) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Typing this word in the lock screen's hidden passphrase box triggers the trap popup.",
                    style = MaterialTheme.typography.bodySmall,
                    color = HeroMutedText
                )
                OutlinedTextField(
                    value = word,
                    onValueChange = { word = it.uppercase() },
                    label = { Text("Secret Code") },
                    singleLine = true
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(word.ifBlank { "WIPE" }) }) {
                Text("Save", color = HeroGold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = HeroMutedText) }
        }
    )
}

@Composable
private fun DebugLogDialog(
    logs: List<TrapDebugLogEntity>,
    onClear: () -> Unit,
    onDismiss: () -> Unit
) {
    val timeFormat = remember { SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = HeroSurface,
        title = { Text("Trap Debug Log", color = HeroIvory) },
        text = {
            if (logs.isEmpty()) {
                Text(
                    "No trap steps recorded yet. Enable Safe Test Mode and run Test Trap Now to inspect every timed step.",
                    style = MaterialTheme.typography.bodySmall,
                    color = HeroMutedText
                )
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.heightIn(max = 360.dp)
                ) {
                    items(logs, key = { it.id }) { step ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Step ${step.stepNumber}: ${step.stepTitle}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = HeroGoldBright
                                )
                                Text(
                                    text = step.status,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = when (step.status) {
                                        "SUCCESS" -> com.example.ui.theme.HeroSuccess
                                        "FALLBACK" -> HeroDanger
                                        else -> HeroMutedText
                                    }
                                )
                            }
                            Text(
                                text = step.detail,
                                style = MaterialTheme.typography.bodySmall,
                                color = HeroIvory
                            )
                            Text(
                                text = "${step.sessionId} • ${timeFormat.format(Date(step.timestamp))}",
                                style = MaterialTheme.typography.labelSmall,
                                color = HeroSubtleText
                            )
                        }
                        HorizontalDivider(color = HeroBorder)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = HeroGold) }
        },
        dismissButton = {
            if (logs.isNotEmpty()) {
                TextButton(onClick = onClear) { Text("Clear", color = HeroDanger) }
            }
        }
    )
}
