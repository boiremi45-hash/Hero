package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.TrapAction
import com.example.data.TrapPendingState
import com.example.ui.theme.HeroBorder
import com.example.ui.theme.HeroDanger
import com.example.ui.theme.HeroDangerContainer
import com.example.ui.theme.HeroGold
import com.example.ui.theme.HeroGoldBright
import com.example.ui.theme.HeroIvory
import com.example.ui.theme.HeroMutedText
import com.example.ui.theme.HeroObsidian
import com.example.ui.theme.HeroVoidBlack

@Composable
fun TrapActionSegmentedControl(
    selectedAction: TrapAction,
    onSelectAction: (TrapAction) -> Unit,
    modifier: Modifier = Modifier
) {
    val isWipe = selectedAction == TrapAction.WIPE

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(HeroObsidian)
                .border(1.dp, HeroBorder, RoundedCornerShape(14.dp))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            SegmentButton(
                label = "Wipe Data",
                selected = isWipe,
                isDanger = false,
                testTag = "trap_action_wipe",
                onClick = { onSelectAction(TrapAction.WIPE) },
                modifier = Modifier.weight(1f)
            )
            SegmentButton(
                label = "Uninstall App",
                selected = !isWipe,
                isDanger = true,
                testTag = "trap_action_uninstall",
                onClick = { onSelectAction(TrapAction.UNINSTALL) },
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(Modifier.height(8.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                imageVector = if (isWipe) Icons.Filled.Shield else Icons.Filled.DeleteForever,
                contentDescription = null,
                tint = if (isWipe) HeroGoldBright else HeroDanger,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = if (isWipe) {
                    "Clears app data, app stays installed."
                } else {
                    "Deletes the whole app from phone. System apps will be wiped instead."
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (isWipe) HeroMutedText else HeroDanger
            )
        }
    }
}

@Composable
private fun SegmentButton(
    label: String,
    selected: Boolean,
    isDanger: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor = when {
        selected && isDanger -> HeroDanger
        selected -> HeroGold
        else -> HeroObsidian
    }
    val textColor = when {
        selected && isDanger -> HeroIvory
        selected -> HeroVoidBlack
        else -> HeroMutedText
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bgColor)
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = textColor,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
fun TrapPendingOwnerBanner(
    pending: TrapPendingState,
    onRequestCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (!pending.pending) return

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = HeroDangerContainer,
        border = BorderStroke(1.dp, HeroDanger.copy(alpha = 0.6f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.Warning,
                    contentDescription = "Trap pending",
                    tint = HeroDanger,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Trap Pending: ${pending.targetAppName.ifBlank { pending.targetPackage }}",
                    style = MaterialTheme.typography.titleSmall,
                    color = HeroIvory
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Action: ${pending.action.name} • Step: ${pending.currentStep.ifBlank { "STARTING" }}",
                style = MaterialTheme.typography.bodySmall,
                color = HeroMutedText
            )
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = onRequestCancel,
                colors = ButtonDefaults.buttonColors(
                    containerColor = HeroDanger,
                    contentColor = HeroIvory
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("cancel_pending_trap_button")
            ) {
                Text("Cancel Trap (Owner PIN Required)", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
