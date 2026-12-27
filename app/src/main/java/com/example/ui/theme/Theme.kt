package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private val HeroDarkColorScheme = darkColorScheme(
    primary = HeroGold,
    onPrimary = HeroVoidBlack,
    primaryContainer = HeroGoldContainer,
    onPrimaryContainer = HeroGoldBright,
    secondary = HeroIvory,
    onSecondary = HeroVoidBlack,
    secondaryContainer = HeroSurfaceHigh,
    onSecondaryContainer = HeroIvory,
    tertiary = HeroGoldBright,
    onTertiary = HeroVoidBlack,
    background = HeroVoidBlack,
    onBackground = HeroIvory,
    surface = HeroObsidian,
    onSurface = HeroIvory,
    surfaceVariant = HeroSurface,
    onSurfaceVariant = HeroMutedText,
    surfaceContainerLowest = HeroVoidBlack,
    surfaceContainerLow = HeroObsidian,
    surfaceContainer = HeroSurface,
    surfaceContainerHigh = HeroSurfaceHigh,
    surfaceContainerHighest = HeroBorder,
    outline = HeroBorder,
    outlineVariant = HeroBorderGold,
    error = HeroDanger,
    onError = HeroIvory,
    errorContainer = HeroDangerContainer,
    onErrorContainer = HeroDanger
)

val HeroShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun HeroTheme(content: @Composable () -> Unit) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = false
                isAppearanceLightNavigationBars = false
            }
        }
    }

    MaterialTheme(
        colorScheme = HeroDarkColorScheme,
        typography = HeroTypography,
        shapes = HeroShapes,
        content = content
    )
}
