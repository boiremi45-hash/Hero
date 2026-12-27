package com.example.ui.logs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.local.IntruderLogEntity
import com.example.data.local.TrapDebugLogEntity
import com.example.ui.components.HeroCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.HeroDanger
import com.example.ui.theme.HeroGold
import com.example.ui.theme.HeroGoldBright
import com.example.ui.theme.HeroGoldContainer
import com.example.ui.theme.HeroIvory
import com.example.ui.theme.HeroMutedText
import com.example.ui.theme.HeroSubtleText
import com.example.ui.theme.HeroSuccess
import com.example.ui.theme.HeroSurface
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun IntruderLogScreen(
    logs: List<IntruderLogEntity>,
    debugLogs: List<TrapDebugLogEntity>,
    onClearLogs: () -> Unit,
    onClearDebugLogs: () -> Unit
) {
    var activeTab by remember { mutableIntStateOf(0) } // 0 = Intruders, 1 = Wipe Debug Log
    var confirmClear by remember { mutableStateOf(false) }
    val dateFormat = remember { SimpleDateFormat("MMM dd, yyyy • HH:mm:ss", Locale.getDefault()) }
    val timeFormat = remember { SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault()) }

    val hasItems = if (activeTab == 0) logs.isNotEmpty() else debugLogs.isNotEmpty()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 14.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                Text(
                    text = if (activeTab == 0) "Intruder Log" else "Wipe Debug Log",
                    style = MaterialTheme.typography.headlineLarge,
                    color = HeroIvory
                )
                Text(
                    text = if (activeTab == 0) {
                        "Stored locally (${logs.size} events)"
                    } else {
                        "Accessibility Auto Wipe steps (${debugLogs.size} entries)"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = HeroMutedText
                )
            }
            if (hasItems) {
                IconButton(
                    onClick = { confirmClear = true },
                    modifier = Modifier.testTag("clear_intruder_logs_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.DeleteSweep,
                        contentDescription = "Clear logs",
                        tint = HeroDanger
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FilterChip(
                selected = activeTab == 0,
                onClick = { activeTab = 0 },
                label = { Text("Intruders (${logs.size})") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = HeroGoldContainer,
                    selectedLabelColor = HeroGoldBright
                ),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("tab_intruder_events")
            )
            FilterChip(
                selected = activeTab == 1,
                onClick = { activeTab = 1 },
                label = { Text("Wipe Log (${debugLogs.size})") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.BugReport,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = HeroGoldContainer,
                    selectedLabelColor = HeroGoldBright
                ),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("tab_wipe_debug_log")
            )
        }

        Spacer(Modifier.height(14.dp))

        if (activeTab == 0) {
            if (logs.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize()
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.VerifiedUser,
                            contentDescription = "No intruders",
                            tint = HeroGold.copy(alpha = 0.8f),
                            modifier = Modifier.size(64.dp)
                        )
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = "No intruder attempts",
                            style = MaterialTheme.typography.titleMedium,
                            color = HeroIvory
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Wrong PIN entries and trap activations will appear here with timestamps.",
                            style = MaterialTheme.typography.bodySmall,
                            color = HeroMutedText,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(logs, key = { it.id }) { log ->
                        HeroCard(highlighted = log.trapTriggered) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = if (log.trapTriggered) Icons.Outlined.Shield else Icons.Filled.Warning,
                                        contentDescription = if (log.trapTriggered) "Trap triggered" else "Wrong PIN",
                                        tint = if (log.trapTriggered) HeroGold else HeroDanger,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = log.targetAppName,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = HeroIvory
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                StatusPill(
                                    label = if (log.trapTriggered) "TRAP" else "PIN FAIL",
                                    isActive = false,
                                    isWarning = log.trapTriggered
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = log.targetPackage,
                                style = MaterialTheme.typography.labelSmall,
                                color = HeroSubtleText
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "${log.actionTaken} • Wrong attempts: ${log.wrongAttempts}",
                                style = MaterialTheme.typography.bodySmall,
                                color = HeroIvory
                            )
                            if (log.notes.isNotBlank()) {
                                Text(
                                    text = log.notes,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = HeroMutedText
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = dateFormat.format(Date(log.timestamp)),
                                style = MaterialTheme.typography.labelSmall,
                                color = HeroMutedText
                            )
                        }
                    }
                }
            }
        } else {
            if (debugLogs.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize()
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.BugReport,
                            contentDescription = "No debug logs",
                            tint = HeroGold.copy(alpha = 0.8f),
                            modifier = Modifier.size(64.dp)
                        )
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = "No wipe executions logged",
                            style = MaterialTheme.typography.titleMedium,
                            color = HeroIvory
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Each Accessibility wipe step (App Info, Storage, Clear storage, Confirm, coordinates, or failure reason) will appear here.",
                            style = MaterialTheme.typography.bodySmall,
                            color = HeroMutedText,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(debugLogs, key = { it.id }) { step ->
                        HeroCard(highlighted = step.status == "FALLBACK") {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = step.stepTitle,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = when (step.status) {
                                        "SUCCESS" -> HeroSuccess
                                        "FALLBACK" -> HeroDanger
                                        else -> HeroGoldBright
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(8.dp))
                                StatusPill(
                                    label = step.status,
                                    isActive = step.status == "SUCCESS",
                                    isWarning = step.status == "INFO"
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = step.detail,
                                style = MaterialTheme.typography.bodySmall,
                                color = HeroIvory
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Session ${step.sessionId} • ${timeFormat.format(Date(step.timestamp))}",
                                style = MaterialTheme.typography.labelSmall,
                                color = HeroSubtleText
                            )
                        }
                    }
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            containerColor = HeroSurface,
            title = {
                Text(
                    if (activeTab == 0) "Clear Intruder Log?" else "Clear Wipe Debug Log?",
                    color = HeroIvory
                )
            },
            text = {
                Text(
                    "All locally saved entries in this tab will be permanently deleted.",
                    color = HeroMutedText
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (activeTab == 0) onClearLogs() else onClearDebugLogs()
                    confirmClear = false
                }) {
                    Text("Clear", color = HeroDanger)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) {
                    Text("Cancel", color = HeroIvory)
                }
            }
        )
    }
}
