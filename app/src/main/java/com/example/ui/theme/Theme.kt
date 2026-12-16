package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val ObaDarkColorScheme = darkColorScheme(
    primary = TacticalCyan,
    onPrimary = ObsidianVoid,
    primaryContainer = TacticalCyanDim,
    onPrimaryContainer = TextPrimary,
    secondary = SolarAmber,
    onSecondary = ObsidianVoid,
    tertiary = ShieldEmerald,
    onTertiary = ObsidianVoid,
    error = CrimsonThreat,
    onError = TextPrimary,
    background = ObsidianVoid,
    onBackground = TextPrimary,
    surface = SlateSurface,
    onSurface = TextPrimary,
    surfaceVariant = SlateSurfaceElevated,
    onSurfaceVariant = TextSecondary,
    outline = TitaniumBorder
)

@Composable
fun ObaV2Theme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ObaDarkColorScheme,
        typography = ObaTypography,
        content = content
    )
}
