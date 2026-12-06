package com.bolosahayak.app.core.designsystem.theme

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp

/**
 * CSS-style drop shadow (x, y, blur, color) matching the Figma effect styles.
 * Figma "blur" maps to Compose shadow radius.
 */
fun Modifier.bsShadow(
    shape: Shape,
    color: Color,
    alpha: Float,
    offsetY: Dp,
    blur: Dp,
    spread: Dp = 0.dp,
): Modifier = this.dropShadow(
    shape = shape,
    shadow = Shadow(
        radius = blur,
        spread = spread,
        color = color.copy(alpha = alpha),
        offset = DpOffset(0.dp, offsetY),
    ),
)

/** shadow on white cards: 0 4 8 rgba(153,89,64,0.08) */
fun Modifier.cardShadow(shape: Shape) = bsShadow(shape, BsColors.ShadowWarm, 0.08f, 4.dp, 8.dp)

/** shadow on large cards: 0 4 16 rgba(153,89,64,0.08) */
fun Modifier.panelShadow(shape: Shape) = bsShadow(shape, BsColors.ShadowWarm, 0.08f, 4.dp, 16.dp)

/** shadow on round white icon buttons: 0 4 6 rgba(153,89,64,0.10) */
fun Modifier.iconButtonShadow(shape: Shape) = bsShadow(shape, BsColors.ShadowWarm, 0.10f, 4.dp, 6.dp)

/** shadow under primary buttons: 0 8 10 rgba(242,107,59,0.28) */
fun Modifier.brandShadow(shape: Shape) = bsShadow(shape, BsColors.ShadowBrand, 0.28f, 8.dp, 10.dp)
