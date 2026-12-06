package com.bolosahayak.app.core.designsystem.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/**
 * Design tokens from the Figma "BoloSahayak App Screens" variables collection.
 * Names mirror the Figma variable paths, e.g. text-primary becomes TextPrimary.
 */
object BsColors {
    // text
    val TextPrimary = Color(0xFF1F1A17)
    val TextSecondary = Color(0xFF756B66)
    val TextMuted = Color(0xFFA99E98)
    val TextOnBrand = Color(0xFFFFFFFF)

    // brand
    val BrandPrimary = Color(0xFFF26B3A)
    val BrandPrimaryStrong = Color(0xFFE2551F)
    val BrandSoft = Color(0xFFFFE4D6)
    val BrandGradientStart = Color(0xFFFF9B68)
    val BrandGradientEnd = Color(0xFFE9501C)

    // surfaces
    val SurfaceCard = Color(0xFFFFFFFF)
    val SurfaceSunken = Color(0xFFFBF1EB)
    val SurfacePage = Color(0xFFFFFAF7)

    // borders
    val BorderSubtle = Color(0xFFF0E3DB)
    val BorderStrong = Color(0xFFE3D2C8)

    // tones
    val Red = Color(0xFFE0453A)
    val RedBg = Color(0xFFFFE3E0)
    val Green = Color(0xFF2E9E5B)
    val GreenBg = Color(0xFFE1F5E8)
    val Blue = Color(0xFF3A6FE0)
    val BlueBg = Color(0xFFE2EDFF)
    val Purple = Color(0xFF7A5AE0)
    val PurpleBg = Color(0xFFEEE7FF)
    val Yellow = Color(0xFFD99A00)
    val YellowBg = Color(0xFFFFF2CF)

    // shadows (rgba values from Figma effects)
    val ShadowWarm = Color(0xFF995940)        // rgba(153,89,64,·)
    val ShadowBrand = Color(0xFFF26B3B)       // rgba(242,107,59,·)
    val ShadowDeep = Color(0xFF8C4D33)        // rgba(140,77,51,·)
    val Scrim = Color(0x801F1A17)
}

object BsBrushes {
    /** Page background used by most screens: #FDDCCB → #FFF6F1 (42%) → white. */
    val PageGradient = Brush.verticalGradient(
        0f to Color(0xFFFDDCCB),
        0.42f to Color(0xFFFFF6F1),
        1f to Color.White,
    )

    /** Splash / on-brand surfaces: 127° #FFA16E → #E54D1A (62.5%). */
    val SplashGradient = Brush.linearGradient(
        0f to Color(0xFFFFA16E),
        0.625f to Color(0xFFE54D1A),
        1f to Color(0xFFE54D1A),
    )

    val BrandGradient = Brush.linearGradient(
        listOf(BsColors.BrandGradientStart, BsColors.BrandGradientEnd),
    )
}

/** Semantic tone used by Icon Tile, Status Pill, etc. */
enum class Tone(val fg: Color, val bg: Color) {
    Orange(BsColors.BrandPrimary, BsColors.BrandSoft),
    Yellow(BsColors.Yellow, BsColors.YellowBg),
    Green(BsColors.Green, BsColors.GreenBg),
    Purple(BsColors.Purple, BsColors.PurpleBg),
    Blue(BsColors.Blue, BsColors.BlueBg),
    Red(BsColors.Red, BsColors.RedBg),
    Gray(BsColors.TextSecondary, BsColors.SurfaceSunken),
}
