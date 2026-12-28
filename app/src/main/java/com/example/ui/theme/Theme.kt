package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val SonicDarkColorScheme = darkColorScheme(
    primary = SonicPalette.AmberLuminous,
    onPrimary = SonicPalette.ObsidianVoid,
    primaryContainer = SonicPalette.AmberMuted,
    onPrimaryContainer = SonicPalette.WarmWhite,
    secondary = SonicPalette.OrganicGreen,
    onSecondary = SonicPalette.ObsidianVoid,
    secondaryContainer = SonicPalette.OrganicGreenMuted,
    onSecondaryContainer = SonicPalette.WarmWhite,
    tertiary = SonicPalette.MutedCyan,
    onTertiary = SonicPalette.ObsidianVoid,
    background = SonicPalette.GraphiteBase,
    onBackground = SonicPalette.WarmWhite,
    surface = SonicPalette.GraphiteElevated,
    onSurface = SonicPalette.WarmWhite,
    surfaceVariant = SonicPalette.GraphiteCard,
    onSurfaceVariant = SonicPalette.SoftGrey,
    outline = SonicPalette.HairlineBorder,
    outlineVariant = SonicPalette.GraphiteBezel,
    error = SonicPalette.SignalRed,
    onError = SonicPalette.WarmWhite
)

private val SonicShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

@Composable
fun SonicManifoldTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = SonicDarkColorScheme,
        typography = SonicTypography,
        shapes = SonicShapes,
        content = content
    )
}
