package com.example.ui.onboarding

import androidx.biometric.BiometricPrompt
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.example.data.PermissionStatus
import com.example.ui.components.HeroCard
import com.example.ui.components.HeroShieldLogo
import com.example.ui.components.HeroVaultBackdrop
import com.example.ui.components.NumericKeypad
import com.example.ui.components.PinDotsRow
import com.example.ui.permissions.PermissionChecklistCards
import com.example.ui.theme.HeroBorder
import com.example.ui.theme.HeroDanger
import com.example.ui.theme.HeroGold
import com.example.ui.theme.HeroGoldBright
import com.example.ui.theme.HeroGoldContainer
import com.example.ui.theme.HeroIvory
import com.example.ui.theme.HeroMutedText
import com.example.ui.theme.HeroVoidBlack

@Composable
fun OnboardingScreen(
    permissions: PermissionStatus,
    onRefreshPermissions: () -> Unit,
    onFinish: (realPin: String, biometricEnabled: Boolean) -> Unit
) {
    val context = LocalContext.current
    var step by remember { mutableIntStateOf(0) } // 0=create pin, 1=confirm pin, 2=biometric, 3=permissions
    var pinLength by remember { mutableIntStateOf(4) }
    var firstPin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var pinMismatch by remember { mutableStateOf(false) }
    var biometricEnabled by remember { mutableStateOf(false) }
    var biometricStatusMsg by remember { mutableStateOf<String?>(null) }

    HeroVaultBackdrop {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 24.dp, vertical = 16.dp)
                .widthIn(max = 520.dp)
        ) {
            // Subtle progress label
            Text(
                text = "SETUP • STEP ${(step + 1).coerceAtMost(4)} OF 4",
                style = MaterialTheme.typography.labelSmall,
                color = HeroGold
            )
            Spacer(Modifier.height(14.dp))

            AnimatedContent(
                targetState = step,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "onboarding_step"
            ) { currentStep ->
                when (currentStep) {
                    0, 1 -> {
                        val isConfirm = currentStep == 1
                        val currentInput = if (isConfirm) confirmPin else firstPin

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                HeroShieldLogo(size = 64.dp)
                                Spacer(Modifier.height(14.dp))
                                Text(
                                    text = if (isConfirm) "Confirm your Real PIN" else "Create your Real PIN",
                                    style = MaterialTheme.typography.headlineLarge,
                                    color = HeroIvory,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = if (pinMismatch) {
                                        "PINs didn't match. Try again."
                                    } else if (isConfirm) {
                                        "Re-enter your $pinLength-digit owner PIN to verify."
                                    } else {
                                        "Stored locally with SHA-256 hashing. Never leaves your phone."
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (pinMismatch) HeroDanger else HeroMutedText,
                                    textAlign = TextAlign.Center
                                )

                                if (!isConfirm) {
                                    Spacer(Modifier.height(14.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        listOf(4, 5, 6).forEach { len ->
                                            FilterChip(
                                                selected = pinLength == len,
                                                onClick = {
                                                    pinLength = len
                                                    firstPin = ""
                                                    confirmPin = ""
                                                },
                                                label = { Text("$len digits") },
                                                colors = FilterChipDefaults.filterChipColors(
                                                    selectedContainerColor = HeroGoldContainer,
                                                    selectedLabelColor = HeroGoldBright
                                                ),
                                                modifier = Modifier
                                                    .height(48.dp)
                                                    .testTag("pin_length_$len")
                                            )
                                        }
                                    }
                                }

                                Spacer(Modifier.height(24.dp))
                                PinDotsRow(
                                    enteredCount = currentInput.length,
                                    targetLength = pinLength,
                                    isError = pinMismatch
                                )
                            }

                            NumericKeypad(
                                onDigit = { digit ->
                                    pinMismatch = false
                                    if (!isConfirm) {
                                        if (firstPin.length < pinLength) {
                                            firstPin += digit
                                            if (firstPin.length == pinLength) {
                                                step = 1
                                            }
                                        }
                                    } else {
                                        if (confirmPin.length < pinLength) {
                                            confirmPin += digit
                                            if (confirmPin.length == pinLength) {
                                                if (confirmPin == firstPin) {
                                                    step = 2
                                                } else {
                                                    pinMismatch = true
                                                    confirmPin = ""
                                                }
                                            }
                                        }
                                    }
                                },
                                onDelete = {
                                    pinMismatch = false
                                    if (isConfirm && confirmPin.isNotEmpty()) {
                                        confirmPin = confirmPin.dropLast(1)
                                    } else if (!isConfirm && firstPin.isNotEmpty()) {
                                        firstPin = firstPin.dropLast(1)
                                    }
                                }
                            )
                        }
                    }

                    2 -> {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Fingerprint,
                                contentDescription = "Fingerprint unlock",
                                tint = HeroGold,
                                modifier = Modifier.size(84.dp)
                            )
                            Spacer(Modifier.height(20.dp))
                            Text(
                                text = "Enable Fingerprint Unlock",
                                style = MaterialTheme.typography.headlineLarge,
                                color = HeroIvory,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = if (permissions.biometricAvailable) {
                                    "Unlock protected apps instantly with Android BiometricPrompt."
                                } else {
                                    "No biometric sensor or enrolled fingerprint detected on this device. You can enable this later in Settings."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = HeroMutedText,
                                textAlign = TextAlign.Center
                            )
                            if (biometricStatusMsg != null) {
                                Spacer(Modifier.height(12.dp))
                                HeroCard(highlighted = true) {
                                    Text(
                                        text = biometricStatusMsg!!,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = HeroGoldBright,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                            Spacer(Modifier.height(32.dp))
                            if (permissions.biometricAvailable) {
                                Button(
                                    onClick = {
                                        val activity = context as? FragmentActivity
                                        if (activity != null) {
                                            val executor = ContextCompat.getMainExecutor(activity)
                                            val prompt = BiometricPrompt(
                                                activity,
                                                executor,
                                                object : BiometricPrompt.AuthenticationCallback() {
                                                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                                                        biometricEnabled = true
                                                        biometricStatusMsg = "Fingerprint verified and enabled."
                                                        step = 3
                                                    }

                                                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                                                        biometricStatusMsg = errString.toString()
                                                    }
                                                }
                                            )
                                            val info = BiometricPrompt.PromptInfo.Builder()
                                                .setTitle("Enable HERO Biometrics")
                                                .setSubtitle("Verify your fingerprint to unlock apps faster")
                                                .setNegativeButtonText("Skip")
                                                .build()
                                            runCatching { prompt.authenticate(info) }
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = HeroGold,
                                        contentColor = HeroVoidBlack
                                    ),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(52.dp)
                                        .testTag("enable_biometric_button")
                                ) {
                                    Text("Enable Fingerprint", style = MaterialTheme.typography.labelLarge)
                                }
                                Spacer(Modifier.height(12.dp))
                            }
                            OutlinedButton(
                                onClick = { step = 3 },
                                border = BorderStroke(1.dp, HeroBorder),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .testTag("skip_biometric_button")
                            ) {
                                Text("Continue", color = HeroIvory, style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }

                    else -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                        ) {
                            Text(
                                text = "Grant Permissions",
                                style = MaterialTheme.typography.headlineLarge,
                                color = HeroIvory
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Status refreshes automatically when you return from Android Settings.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = HeroMutedText
                            )
                            Spacer(Modifier.height(16.dp))

                            PermissionChecklistCards(
                                status = permissions,
                                onRefresh = onRefreshPermissions
                            )

                            Spacer(Modifier.height(22.dp))
                            Button(
                                onClick = { onFinish(firstPin, biometricEnabled) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = HeroGold,
                                    contentColor = HeroVoidBlack
                                ),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(54.dp)
                                    .testTag("finish_onboarding_button")
                            ) {
                                Text("Enter HERO Vault", style = MaterialTheme.typography.labelLarge)
                            }
                            Spacer(Modifier.height(20.dp))
                        }
                    }
                }
            }
        }
    }
}
