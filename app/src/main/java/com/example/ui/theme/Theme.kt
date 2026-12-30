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

private val CropDoctorDarkColorScheme = darkColorScheme(
    primary = EmeraldPrimary,
    onPrimary = Color(0xFF04210D),
    primaryContainer = EmeraldContainer,
    onPrimaryContainer = EmeraldOnContainer,
    secondary = HarvestGold,
    onSecondary = Color(0xFF2B1A00),
    secondaryContainer = HarvestGoldContainer,
    onSecondaryContainer = HarvestGoldOnContainer,
    tertiary = EmeraldBright,
    onTertiary = Color(0xFF082614),
    tertiaryContainer = ForestCardElevated,
    onTertiaryContainer = EmeraldBright,
    error = AlertCoral,
    onError = Color(0xFF3E0A06),
    errorContainer = AlertCoralContainer,
    onErrorContainer = AlertCoralOnContainer,
    background = ForestBg,
    onBackground = MintText,
    surface = ForestSurface,
    onSurface = MintText,
    surfaceVariant = ForestCard,
    onSurfaceVariant = SageMuted,
    surfaceContainerLowest = ForestBg,
    surfaceContainerLow = ForestSurface,
    surfaceContainer = ForestCard,
    surfaceContainerHigh = ForestCardElevated,
    surfaceContainerHighest = Color(0xFF234231),
    outline = ForestOutline,
    outlineVariant = ForestOutlineVariant
)

private val CropDoctorLightColorScheme = lightColorScheme(
    primary = FieldGreenPrimary,
    onPrimary = Color.White,
    primaryContainer = FieldGreenContainer,
    onPrimaryContainer = FieldGreenOnContainer,
    secondary = FieldGold,
    onSecondary = Color.White,
    secondaryContainer = FieldGoldContainer,
    onSecondaryContainer = FieldGoldOnContainer,
    tertiary = Color(0xFF287D55),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD6F3E3),
    onTertiaryContainer = Color(0xFF092A1A),
    error = FieldCoral,
    onError = Color.White,
    errorContainer = FieldCoralContainer,
    onErrorContainer = FieldCoralOnContainer,
    background = FieldIvory,
    onBackground = FieldInk,
    surface = FieldWhite,
    onSurface = FieldInk,
    surfaceVariant = FieldSurfaceHigh,
    onSurfaceVariant = FieldInkMuted,
    surfaceContainerLowest = FieldWhite,
    surfaceContainerLow = FieldIvory,
    surfaceContainer = FieldWhite,
    surfaceContainerHigh = FieldSurfaceHigh,
    surfaceContainerHighest = FieldSurfaceHighest,
    outline = FieldOutline,
    outlineVariant = FieldOutlineVariant
)

val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun CropDoctorTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) CropDoctorDarkColorScheme else CropDoctorLightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = AppTypography,
        shapes = AppShapes,
        content = content
    )
}
