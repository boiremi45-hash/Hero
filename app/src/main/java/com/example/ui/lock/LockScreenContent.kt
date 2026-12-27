package com.example.ui.lock

import android.graphics.drawable.Drawable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.outlined.Pin
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.ui.components.AppDrawableIcon
import com.example.ui.components.HeroShieldLogo
import com.example.ui.components.HeroVaultBackdrop
import com.example.ui.components.NumericKeypad
import com.example.ui.components.PinDotsRow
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

sealed class LockScreenPhase {
    data object Locked : LockScreenPhase()
    data object TrapDialog : LockScreenPhase()
    data object FakeUnlocking : LockScreenPhase()
    data class ProtectionActive(val headline: String, val isDummyTest: Boolean) : LockScreenPhase()
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LockScreenContent(
    appName: String,
    appIcon: Drawable?,
    pinLength: Int,
    biometricEnabled: Boolean,
    revealPinTrapEnabled: Boolean,
    isDummyTest: Boolean,
    enteredPin: String,
    isErrorShake: Boolean,
    errorSignal: Int,
    lockoutRemainingSec: Int,
    phase: LockScreenPhase,
    onDigit: (String) -> Unit,
    onDelete: () -> Unit,
    onBiometricClick: () -> Unit,
    onRevealPinClick: () -> Unit,
    onAlphaTrapSubmit: (String) -> Unit,
    onTrapContinueTap: () -> Unit,
    onProtectionDone: () -> Unit
) {
    val shakeOffset = remember { Animatable(0f) }
    var showHiddenCodeInput by remember { mutableStateOf(false) }
    var alphaInput by remember { mutableStateOf("") }

    LaunchedEffect(errorSignal) {
        if (errorSignal > 0) {
            shakeOffset.snapTo(0f)
            shakeOffset.animateTo(
                targetValue = 0f,
                animationSpec = keyframes {
                    durationMillis = 360
                    -22f at 60
                    22f at 120
                    -16f at 180
                    16f at 240
                    -8f at 300
                    0f at 360
                }
            )
        }
    }

    HeroVaultBackdrop {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 24.dp, vertical = 16.dp)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 420.dp)
            ) {
                // Top branding strip (long-press toggles hidden alphanumeric trap keyword entry)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .clip(RoundedCornerShape(50))
                        .background(HeroGoldContainer.copy(alpha = 0.7f))
                        .border(1.dp, HeroBorderGold.copy(alpha = 0.6f), RoundedCornerShape(50))
                        .combinedClickable(
                            onClick = {},
                            onLongClick = { showHiddenCodeInput = !showHiddenCodeInput }
                        )
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Shield,
                        contentDescription = "HERO Protected",
                        tint = HeroGold,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (isDummyTest) "HERO Protected • Test Vault" else stringResource(R.string.hero_protected),
                        style = MaterialTheme.typography.labelSmall,
                        color = HeroGoldBright
                    )
                }

                // Target app header + PIN dots
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    AppDrawableIcon(
                        drawable = appIcon,
                        contentDescription = appName,
                        size = 72.dp
                    )
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = appName,
                        style = MaterialTheme.typography.headlineMedium,
                        color = HeroIvory,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (lockoutRemainingSec > 0) {
                            "Too many attempts. Try again in ${lockoutRemainingSec}s"
                        } else {
                            "Enter PIN to unlock"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (lockoutRemainingSec > 0) HeroDanger else HeroMutedText,
                        textAlign = TextAlign.Center
                    )

                    Spacer(Modifier.height(26.dp))

                    PinDotsRow(
                        enteredCount = enteredPin.length,
                        targetLength = pinLength,
                        isError = isErrorShake,
                        shakeOffsetPx = shakeOffset.value
                    )

                    AnimatedVisibility(visible = showHiddenCodeInput) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 18.dp)
                        ) {
                            OutlinedTextField(
                                value = alphaInput,
                                onValueChange = { alphaInput = it },
                                label = { Text("Passphrase") },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(
                                    onDone = {
                                        onAlphaTrapSubmit(alphaInput)
                                        alphaInput = ""
                                    }
                                ),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = HeroGold,
                                    unfocusedBorderColor = HeroBorder,
                                    focusedTextColor = HeroIvory,
                                    unfocusedTextColor = HeroIvory,
                                    cursorColor = HeroGold
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("hidden_passphrase_input")
                            )
                        }
                    }
                }

                // Numeric keypad + bottom Reveal pin action
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    NumericKeypad(
                        onDigit = onDigit,
                        onDelete = onDelete,
                        enabled = lockoutRemainingSec <= 0 && phase is LockScreenPhase.Locked,
                        showBiometricButton = biometricEnabled,
                        onBiometricClick = onBiometricClick
                    )

                    Spacer(Modifier.height(14.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (revealPinTrapEnabled) {
                            TextButton(
                                onClick = onRevealPinClick,
                                modifier = Modifier.testTag("reveal_pin_button")
                            ) {
                                Text(
                                    text = stringResource(R.string.reveal_pin_label),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = HeroMutedText
                                )
                            }
                        } else {
                            Spacer(Modifier.height(48.dp))
                        }

                        // Subtle keyboard option for hidden alphanumeric passphrase entry
                        IconButton(
                            onClick = { showHiddenCodeInput = !showHiddenCodeInput },
                            modifier = Modifier.testTag("toggle_alpha_code_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Keyboard,
                                contentDescription = "Toggle passphrase input",
                                tint = HeroMutedText.copy(alpha = 0.45f),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }

        // Exact Trap Popup — NO cancel, NO close X, NO tap counter shown!
        if (phase is LockScreenPhase.TrapDialog) {
            Dialog(
                onDismissRequest = { /* Intentionally blocked — cannot easily dismiss */ },
                properties = DialogProperties(
                    dismissOnBackPress = false,
                    dismissOnClickOutside = false
                )
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = HeroSurface,
                    border = BorderStroke(1.dp, HeroBorderGold),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("trap_popup_dialog")
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 28.dp)
                    ) {
                        HeroShieldLogo(size = 52.dp, showGlowRing = true)
                        Spacer(Modifier.height(18.dp))
                        Text(
                            text = stringResource(R.string.trap_dialog_message),
                            style = MaterialTheme.typography.bodyLarge,
                            color = HeroIvory,
                            textAlign = TextAlign.Center,
                            lineHeight = 23.sp
                        )
                        Spacer(Modifier.height(26.dp))
                        Button(
                            onClick = onTrapContinueTap,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = HeroGold,
                                contentColor = HeroVoidBlack
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("trap_continue_button")
                        ) {
                            Text(
                                text = stringResource(R.string.trap_dialog_button),
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
            }
        }

        // Fake "Unlocking..." loading screen (shown for 2 seconds on 5th Continue tap)
        AnimatedVisibility(
            visible = phase is LockScreenPhase.FakeUnlocking,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .background(HeroVoidBlack)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(
                        color = HeroGold,
                        trackColor = HeroBorder,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(56.dp)
                    )
                    Spacer(Modifier.height(24.dp))
                    Text(
                        text = stringResource(R.string.unlocking_label),
                        style = MaterialTheme.typography.headlineMedium,
                        color = HeroIvory
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Verifying credentials...",
                        style = MaterialTheme.typography.bodySmall,
                        color = HeroMutedText
                    )
                }
            }
        }

        // Protection Active / Safe Test Result overlay
        if (phase is LockScreenPhase.ProtectionActive) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .background(HeroVoidBlack)
                    .padding(28.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = HeroObsidian,
                    border = BorderStroke(1.dp, if (phase.isDummyTest) HeroSuccess.copy(alpha = 0.5f) else HeroBorderGold),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(28.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(68.dp)
                                .clip(CircleShape)
                                .background(HeroGoldContainer)
                                .border(1.dp, HeroBorderGold, CircleShape)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = "Protection active",
                                tint = if (phase.isDummyTest) HeroSuccess else HeroGoldBright,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                        Spacer(Modifier.height(18.dp))
                        Text(
                            text = phase.headline,
                            style = MaterialTheme.typography.headlineMedium,
                            color = HeroIvory,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = if (phase.isDummyTest) {
                                "Your real apps were untouched. Check Settings > Trap Debug Log to inspect every timed step."
                            } else {
                                "Intruder event recorded locally on this device. App remains locked."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = HeroMutedText,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(24.dp))
                        OutlinedButton(
                            onClick = onProtectionDone,
                            border = BorderStroke(1.dp, HeroGold),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("protection_done_button")
                        ) {
                            Text(
                                text = if (phase.isDummyTest) "Return to Settings" else "Go to Home",
                                color = HeroGoldBright,
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
            }
        }
    }
}
