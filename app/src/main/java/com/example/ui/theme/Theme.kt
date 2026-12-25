package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val BlackGraffitiColorScheme = darkColorScheme(
    primary = GraffitiCyan,
    onPrimary = OnGraffitiCyan,
    primaryContainer = GraffitiCyanContainer,
    onPrimaryContainer = OnGraffitiCyanContainer,
    secondary = GraffitiCrimson,
    onSecondary = OnGraffitiCrimson,
    secondaryContainer = GraffitiCrimsonContainer,
    onSecondaryContainer = OnGraffitiCrimsonContainer,
    tertiary = SprayGold,
    onTertiary = OnSprayGold,
    tertiaryContainer = SprayGoldContainer,
    onTertiaryContainer = OnSprayGoldContainer,
    background = ObsidianBlack,
    onBackground = CrispWhiteText,
    surface = CharcoalSurface,
    onSurface = CrispWhiteText,
    surfaceVariant = GunmetalSurfaceHigh,
    onSurfaceVariant = MutedSteelText,
    surfaceContainerLow = GunmetalSurfaceLow,
    surfaceContainer = GunmetalSurface,
    surfaceContainerHigh = GunmetalSurfaceHigh,
    outline = SteelOutline,
    outlineVariant = SteelOutlineVariant,
    error = NeonError,
    onError = OnNeonError,
    errorContainer = NeonErrorContainer,
    onErrorContainer = OnNeonErrorContainer
)

val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun CourtAlertTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = BlackGraffitiColorScheme,
        typography = AppTypography,
        shapes = AppShapes,
        content = content
    )
}
