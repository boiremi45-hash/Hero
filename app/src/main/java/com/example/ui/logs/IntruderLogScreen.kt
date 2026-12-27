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
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.local.IntruderLogEntity
import com.example.ui.components.HeroCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.HeroDanger
import com.example.ui.theme.HeroGold
import com.example.ui.theme.HeroIvory
import com.example.ui.theme.HeroMutedText
import com.example.ui.theme.HeroSubtleText
import com.example.ui.theme.HeroSurface
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun IntruderLogScreen(
    logs: List<IntruderLogEntity>,
    onClearLogs: () -> Unit
) {
    var confirmClear by remember { mutableStateOf(false) }
    val dateFormat = remember { SimpleDateFormat("MMM dd, yyyy • HH:mm:ss", Locale.getDefault()) }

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
                    text = "Intruder Log",
                    style = MaterialTheme.typography.headlineLarge,
                    color = HeroIvory
                )
                Text(
                    text = "Stored strictly on this device (${logs.size} events)",
                    style = MaterialTheme.typography.bodySmall,
                    color = HeroMutedText
                )
            }
            if (logs.isNotEmpty()) {
                IconButton(
                    onClick = { confirmClear = true },
                    modifier = Modifier.testTag("clear_intruder_logs_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.DeleteSweep,
                        contentDescription = "Clear intruder logs",
                        tint = HeroDanger
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))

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
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            containerColor = HeroSurface,
            title = { Text("Clear Intruder Log?", color = HeroIvory) },
            text = { Text("All locally saved intruder events will be permanently deleted.", color = HeroMutedText) },
            confirmButton = {
                TextButton(onClick = {
                    onClearLogs()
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
