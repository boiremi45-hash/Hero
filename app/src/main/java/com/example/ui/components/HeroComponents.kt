package com.example.ui.components

import android.graphics.drawable.Drawable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import coil.compose.AsyncImage
import com.example.R
import com.example.ui.theme.HeroBorder
import com.example.ui.theme.HeroBorderGold
import com.example.ui.theme.HeroDanger
import com.example.ui.theme.HeroDangerContainer
import com.example.ui.theme.HeroGold
import com.example.ui.theme.HeroGoldBright
import com.example.ui.theme.HeroGoldContainer
import com.example.ui.theme.HeroIvory
import com.example.ui.theme.HeroMutedText
import com.example.ui.theme.HeroObsidian
import com.example.ui.theme.HeroSuccess
import com.example.ui.theme.HeroSuccessContainer
import com.example.ui.theme.HeroSurface
import com.example.ui.theme.HeroSurfaceHigh
import com.example.ui.theme.HeroVoidBlack
import com.example.ui.theme.SpaceGrotesk
import kotlin.math.roundToInt

/** Luxury obsidian backdrop with subtle radial gold ambient lighting. */
@Composable
fun HeroVaultBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(HeroVoidBlack)
            .drawBehind {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            HeroGold.copy(alpha = 0.10f),
                            HeroGold.copy(alpha = 0.02f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.5f, size.height * 0.10f),
                        radius = size.width * 0.85f
                    )
                )
            }
    ) {
        content()
    }
}

/** Brand shield logo loaded asynchronously with Coil from bundled generated artwork. */
@Composable
fun HeroShieldLogo(
    size: Dp = 64.dp,
    showGlowRing: Boolean = true,
    modifier: Modifier = Modifier
) {
    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.ic_hero_shield)
    } else null

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size + if (showGlowRing) 12.dp else 0.dp)
            .then(
                if (showGlowRing) {
                    Modifier
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                listOf(HeroGold.copy(alpha = 0.25f), Color.Transparent)
                            )
                        )
                        .border(1.dp, HeroBorderGold.copy(alpha = 0.7f), CircleShape)
                } else Modifier
            )
    ) {
        AsyncImage(
            model = R.drawable.ic_hero_shield,
            contentDescription = "HERO shield logo",
            placeholder = previewPainter,
            error = previewPainter,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
        )
    }
}

/** Renders an installed app icon safely from its Android Drawable. */
@Composable
fun AppDrawableIcon(
    drawable: Drawable?,
    contentDescription: String,
    size: Dp = 44.dp,
    modifier: Modifier = Modifier
) {
    val bitmap = remember(drawable) {
        drawable?.let {
            runCatching { it.toBitmap(96, 96).asImageBitmap() }.getOrNull()
        }
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = contentDescription,
            modifier = modifier
                .size(size)
                .clip(RoundedCornerShape(12.dp)),
            contentScale = ContentScale.Crop
        )
    } else {
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .size(size)
                .clip(RoundedCornerShape(12.dp))
                .background(HeroGoldContainer)
                .border(1.dp, HeroBorderGold, RoundedCornerShape(12.dp))
        ) {
            Icon(
                imageVector = Icons.Filled.Shield,
                contentDescription = contentDescription,
                tint = HeroGold,
                modifier = Modifier.size(size * 0.55f)
            )
        }
    }
}

@Composable
fun HeroCard(
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val borderColor = if (highlighted) HeroBorderGold else HeroBorder
    val containerColor = if (highlighted) HeroObsidian else HeroSurface

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
            ),
        shape = RoundedCornerShape(20.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        tonalElevation = 0.dp
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            content = content
        )
    }
}

@Composable
fun StatusPill(
    label: String,
    isActive: Boolean,
    isWarning: Boolean = false,
    modifier: Modifier = Modifier
) {
    val bg = when {
        isActive -> HeroSuccessContainer
        isWarning -> HeroGoldContainer
        else -> HeroDangerContainer
    }
    val fg = when {
        isActive -> HeroSuccess
        isWarning -> HeroGoldBright
        else -> HeroDanger
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .border(1.dp, fg.copy(alpha = 0.35f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(fg)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = fg
        )
    }
}

@Composable
fun SectionHeader(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = HeroGold,
            letterSpacing = 1.4.sp
        )
        if (!subtitle.isNullOrBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = HeroMutedText
            )
        }
    }
}

/** Animated PIN dots indicator with shake offset support. */
@Composable
fun PinDotsRow(
    enteredCount: Int,
    targetLength: Int,
    isError: Boolean = false,
    shakeOffsetPx: Float = 0f,
    modifier: Modifier = Modifier
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.offset { IntOffset(shakeOffsetPx.roundToInt(), 0) }
    ) {
        repeat(targetLength.coerceIn(4, 6)) { index ->
            val filled = index < enteredCount
            val dotSize by animateDpAsState(
                targetValue = if (filled) 16.dp else 13.dp,
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                label = "pin_dot_size"
            )
            val color by animateColorAsState(
                targetValue = when {
                    isError -> HeroDanger
                    filled -> HeroGoldBright
                    else -> HeroBorder
                },
                label = "pin_dot_color"
            )
            Box(
                modifier = Modifier
                    .size(dotSize)
                    .clip(CircleShape)
                    .background(if (filled || isError) color else Color.Transparent)
                    .border(
                        width = if (filled) 0.dp else 1.5.dp,
                        color = if (isError) HeroDanger else if (filled) color else HeroGold.copy(alpha = 0.45f),
                        shape = CircleShape
                    )
            )
        }
    }
}

/** Premium tactile numeric keypad 0-9 with optional biometric trigger and backspace. */
@Composable
fun NumericKeypad(
    onDigit: (String) -> Unit,
    onDelete: () -> Unit,
    enabled: Boolean = true,
    showBiometricButton: Boolean = false,
    onBiometricClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val rows = listOf(
        listOf("1", "2", "3"),
        listOf("4", "5", "6"),
        listOf("7", "8", "9")
    )

    Column(
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.fillMaxWidth()
    ) {
        rows.forEach { row ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                row.forEach { digit ->
                    KeypadCircleButton(
                        label = digit,
                        enabled = enabled,
                        testTag = "keypad_digit_$digit",
                        onClick = { onDigit(digit) }
                    )
                }
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(24.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (showBiometricButton) {
                KeypadIconButton(
                    icon = Icons.Filled.Fingerprint,
                    contentDescription = "Unlock with fingerprint",
                    tint = HeroGold,
                    enabled = enabled,
                    testTag = "keypad_biometric",
                    onClick = onBiometricClick
                )
            } else {
                Spacer(Modifier.size(72.dp))
            }

            KeypadCircleButton(
                label = "0",
                enabled = enabled,
                testTag = "keypad_digit_0",
                onClick = { onDigit("0") }
            )

            KeypadIconButton(
                icon = Icons.AutoMirrored.Filled.Backspace,
                contentDescription = "Delete last digit",
                tint = HeroIvory,
                enabled = enabled,
                testTag = "keypad_delete",
                onClick = onDelete
            )
        }
    }
}

@Composable
private fun KeypadCircleButton(
    label: String,
    enabled: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(72.dp)
            .clip(CircleShape)
            .background(if (enabled) HeroSurfaceHigh.copy(alpha = 0.85f) else HeroSurface.copy(alpha = 0.4f))
            .border(1.dp, if (enabled) HeroBorder else HeroBorder.copy(alpha = 0.4f), CircleShape)
            .clickable(
                enabled = enabled,
                role = Role.Button,
                interactionSource = interaction,
                indication = ripple(bounded = true, color = HeroGold),
                onClick = onClick
            )
            .testTag(testTag)
    ) {
        Text(
            text = label,
            fontFamily = SpaceGrotesk,
            fontWeight = FontWeight.SemiBold,
            fontSize = 26.sp,
            color = if (enabled) HeroIvory else HeroMutedText
        )
    }
}

@Composable
private fun KeypadIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    tint: Color,
    enabled: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(72.dp)
            .clip(CircleShape)
            .background(HeroSurface.copy(alpha = 0.5f))
            .border(1.dp, HeroBorder.copy(alpha = 0.7f), CircleShape)
            .clickable(
                enabled = enabled,
                role = Role.Button,
                interactionSource = interaction,
                indication = ripple(bounded = true, color = HeroGold),
                onClick = onClick
            )
            .testTag(testTag)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (enabled) tint else HeroMutedText.copy(alpha = 0.5f),
            modifier = Modifier.size(28.dp)
        )
    }
}
