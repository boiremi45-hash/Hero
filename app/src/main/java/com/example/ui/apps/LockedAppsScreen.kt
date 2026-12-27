package com.example.ui.apps

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.InstalledAppInfo
import com.example.ui.components.AppDrawableIcon
import com.example.ui.theme.HeroBorder
import com.example.ui.theme.HeroBorderGold
import com.example.ui.theme.HeroGold
import com.example.ui.theme.HeroGoldBright
import com.example.ui.theme.HeroGoldContainer
import com.example.ui.theme.HeroIvory
import com.example.ui.theme.HeroMutedText
import com.example.ui.theme.HeroObsidian
import com.example.ui.theme.HeroSubtleText
import com.example.ui.theme.HeroSurface
import com.example.ui.theme.HeroVoidBlack

@Composable
fun LockedAppsScreen(
    apps: List<InstalledAppInfo>,
    isLoading: Boolean,
    onToggleLock: (InstalledAppInfo, Boolean) -> Unit,
    onRefresh: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var showOnlyLocked by remember { mutableStateOf(false) }

    val filteredApps by remember(apps, searchQuery, showOnlyLocked) {
        derivedStateOf {
            apps.filter { app ->
                val matchesFilter = !showOnlyLocked || app.isLocked
                val q = searchQuery.trim()
                val matchesQuery = q.isEmpty() ||
                    app.appName.contains(q, ignoreCase = true) ||
                    app.packageName.contains(q, ignoreCase = true)
                matchesFilter && matchesQuery
            }
        }
    }

    val lockedCount = remember(apps) { apps.count { it.isLocked } }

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
                    text = "Locked Apps",
                    style = MaterialTheme.typography.headlineLarge,
                    color = HeroIvory
                )
                Text(
                    text = "$lockedCount protected • ${apps.size} launchable apps",
                    style = MaterialTheme.typography.bodySmall,
                    color = HeroMutedText
                )
            }
            IconButton(
                onClick = onRefresh,
                modifier = Modifier.testTag("refresh_apps_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Refresh,
                    contentDescription = "Refresh app list",
                    tint = HeroGold
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search app name or package...", color = HeroSubtleText) },
            leadingIcon = {
                Icon(Icons.Filled.Search, contentDescription = "Search", tint = HeroMutedText)
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(Icons.Filled.Close, contentDescription = "Clear search", tint = HeroMutedText)
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = HeroGold,
                unfocusedBorderColor = HeroBorder,
                focusedContainerColor = HeroSurface,
                unfocusedContainerColor = HeroSurface,
                focusedTextColor = HeroIvory,
                unfocusedTextColor = HeroIvory,
                cursorColor = HeroGold
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("apps_search_input")
        )

        Spacer(Modifier.height(10.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FilterChip(
                selected = !showOnlyLocked,
                onClick = { showOnlyLocked = false },
                label = { Text("All (${apps.size})") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = HeroGoldContainer,
                    selectedLabelColor = HeroGoldBright
                ),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("filter_all_apps")
            )
            FilterChip(
                selected = showOnlyLocked,
                onClick = { showOnlyLocked = true },
                label = { Text("Locked ($lockedCount)") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.Lock,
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
                    .testTag("filter_locked_apps")
            )
        }

        Spacer(Modifier.height(12.dp))

        if (isLoading && apps.isEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxSize()
            ) {
                CircularProgressIndicator(color = HeroGold)
            }
        } else if (filteredApps.isEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxSize()
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Outlined.LockOpen,
                        contentDescription = "No apps found",
                        tint = HeroMutedText,
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = if (showOnlyLocked) "No locked apps yet" else "No matching apps found",
                        style = MaterialTheme.typography.titleSmall,
                        color = HeroIvory
                    )
                    Text(
                        text = if (showOnlyLocked) {
                            "Switch to All and toggle apps to protect them."
                        } else {
                            "Try a different search keyword."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = HeroMutedText
                    )
                }
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(
                    items = filteredApps,
                    key = { it.packageName }
                ) { app ->
                    AppLockRow(
                        app = app,
                        onToggle = { locked -> onToggleLock(app, locked) }
                    )
                }
            }
        }
    }
}

@Composable
private fun AppLockRow(
    app: InstalledAppInfo,
    onToggle: (Boolean) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (app.isLocked) HeroObsidian else HeroSurface,
        border = BorderStroke(1.dp, if (app.isLocked) HeroBorderGold else HeroBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("app_row_${app.packageName}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            AppDrawableIcon(
                drawable = app.icon,
                contentDescription = app.appName,
                size = 44.dp
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = app.appName,
                    style = MaterialTheme.typography.titleSmall,
                    color = HeroIvory,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = app.packageName,
                    style = MaterialTheme.typography.labelSmall,
                    color = HeroSubtleText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Switch(
                checked = app.isLocked,
                onCheckedChange = onToggle,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = HeroVoidBlack,
                    checkedTrackColor = HeroGold,
                    uncheckedThumbColor = HeroMutedText,
                    uncheckedTrackColor = HeroObsidian
                ),
                modifier = Modifier.testTag("toggle_lock_${app.packageName}")
            )
        }
    }
}
