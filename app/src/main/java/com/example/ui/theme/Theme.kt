package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

private val OneUiAmoledColorScheme = darkColorScheme(
    primary = SamsungBlue,
    onPrimary = Color.White,
    primaryContainer = SamsungBlueContainer,
    onPrimaryContainer = SamsungBlueLight,
    secondary = BadgeGreen,
    onSecondary = AmoledBlack,
    secondaryContainer = BadgeGreenContainer,
    onSecondaryContainer = BadgeGreen,
    tertiary = BadgeAmber,
    onTertiary = AmoledBlack,
    tertiaryContainer = BadgeAmberContainer,
    onTertiaryContainer = BadgeAmber,
    background = AmoledBlack,
    onBackground = TextPrimary,
    surface = OneUiSurface,
    onSurface = TextPrimary,
    surfaceVariant = OneUiSurfaceElevated,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = AmoledBlack,
    surfaceContainerLow = OneUiSurface,
    surfaceContainer = OneUiSurfaceElevated,
    surfaceContainerHigh = OneUiSurfaceHighest,
    outline = OneUiOutline,
    outlineVariant = OneUiOutline,
    error = BadgeRed,
    onError = Color.White,
    errorContainer = BadgeRedContainer,
    onErrorContainer = BadgeRed
)

val OneUiShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun DealRadarTheme(
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        MaterialTheme(
            colorScheme = OneUiAmoledColorScheme,
            typography = AppTypography,
            shapes = OneUiShapes,
            content = content
        )
    }
}
