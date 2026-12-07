package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val HavenToneLightColors = lightColorScheme(
    primary = SereneCerulean,
    onPrimary = Color.White,
    primaryContainer = SoftSkyTint,
    onPrimaryContainer = DeepCerulean,
    secondary = WarmLinenBeige,
    onSecondary = DeepSlateNavy,
    secondaryContainer = SoftSandBeige,
    onSecondaryContainer = DeepSlateNavy,
    tertiary = AntiqueGold,
    onTertiary = Color.White,
    tertiaryContainer = ChampagneSand,
    onTertiaryContainer = DeepBronzeGold,
    background = MistBlueBg,
    onBackground = DeepSlateNavy,
    surface = CloudAlabaster,
    onSurface = DeepSlateNavy,
    surfaceVariant = WarmLinenBeige,
    onSurfaceVariant = SoftSlateText,
    outline = HairlineSandBorder,
    outlineVariant = MistBlueWash,
    error = MutedTerracotta,
    onError = Color.White,
    errorContainer = SoftTerracottaBg,
    onErrorContainer = Color(0xFF6B2A25)
)

private val HavenToneDarkColors = darkColorScheme(
    primary = NightCerulean,
    onPrimary = Color(0xFF0E2534),
    primaryContainer = Color(0xFF234157),
    onPrimaryContainer = Color(0xFFD5E9F6),
    secondary = NightWarmSurface,
    onSecondary = NightInk,
    secondaryContainer = Color(0xFF2C3942),
    onSecondaryContainer = NightInk,
    tertiary = NightGold,
    onTertiary = Color(0xFF3A2A08),
    tertiaryContainer = Color(0xFF473718),
    onTertiaryContainer = Color(0xFFF8E5BF),
    background = NightSlateBg,
    onBackground = NightInk,
    surface = NightSlateSurface,
    onSurface = NightInk,
    surfaceVariant = NightWarmSurface,
    onSurfaceVariant = NightMutedInk,
    outline = Color(0xFF33434E),
    outlineVariant = Color(0xFF24323D),
    error = Color(0xFFE08C85),
    onError = Color(0xFF471612),
    errorContainer = Color(0xFF5C2420),
    onErrorContainer = Color(0xFFFCDAD7)
)

val HavenToneShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun HavenToneTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) HavenToneDarkColors else HavenToneLightColors
    MaterialTheme(
        colorScheme = colorScheme,
        typography = HavenToneTypography,
        shapes = HavenToneShapes,
        content = content
    )
}
