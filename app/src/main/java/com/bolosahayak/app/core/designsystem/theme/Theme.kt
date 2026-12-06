package com.bolosahayak.app.core.designsystem.theme

import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider

private val LightScheme = lightColorScheme(
    primary = BsColors.BrandPrimary,
    onPrimary = BsColors.TextOnBrand,
    primaryContainer = BsColors.BrandSoft,
    onPrimaryContainer = BsColors.BrandPrimaryStrong,
    secondary = BsColors.BrandPrimaryStrong,
    background = BsColors.SurfacePage,
    onBackground = BsColors.TextPrimary,
    surface = BsColors.SurfaceCard,
    onSurface = BsColors.TextPrimary,
    surfaceVariant = BsColors.SurfaceSunken,
    onSurfaceVariant = BsColors.TextSecondary,
    outline = BsColors.BorderStrong,
    outlineVariant = BsColors.BorderSubtle,
    error = BsColors.Red,
    errorContainer = BsColors.RedBg,
    scrim = BsColors.Scrim,
)

private val BsTypography = Typography(
    displayLarge = BsType.Display,
    headlineMedium = BsType.Title,
    titleLarge = BsType.Heading,
    titleMedium = BsType.Subheading,
    bodyLarge = BsType.Body,
    bodyMedium = BsType.BodyRegular,
    labelLarge = BsType.Label,
    bodySmall = BsType.Caption,
    labelSmall = BsType.Micro,
)

@Composable
fun BoloSahayakTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = LightScheme, typography = BsTypography) {
        CompositionLocalProvider(
            LocalTextSelectionColors provides TextSelectionColors(
                handleColor = BsColors.BrandPrimary,
                backgroundColor = BsColors.BrandPrimary.copy(alpha = 0.3f),
            ),
            content = content,
        )
    }
}
