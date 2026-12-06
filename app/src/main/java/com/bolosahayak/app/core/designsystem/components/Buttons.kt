package com.bolosahayak.app.core.designsystem.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.bolosahayak.app.core.designsystem.theme.BsColors
import com.bolosahayak.app.core.designsystem.theme.BsRadius
import com.bolosahayak.app.core.designsystem.theme.BsType
import com.bolosahayak.app.core.designsystem.theme.brandShadow
import com.bolosahayak.app.core.designsystem.theme.iconButtonShadow

enum class ButtonType { Primary, Secondary, Ghost, Danger }

/** Figma component "Button" (Type = Primary / Secondary / Ghost). 52dp pill. */
@Composable
fun BsButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    type: ButtonType = ButtonType.Primary,
    icon: BsIcon? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    val shape = BsRadius.Pill
    val (bg, fg) = when (type) {
        ButtonType.Primary -> BsColors.BrandPrimary to BsColors.TextOnBrand
        ButtonType.Secondary -> BsColors.SurfaceCard to BsColors.TextPrimary
        ButtonType.Ghost -> Color.Transparent to BsColors.BrandPrimary
        ButtonType.Danger -> BsColors.Red to BsColors.TextOnBrand
    }
    var m = modifier
        .fillMaxWidth()
        .height(52.dp)
    if (enabled && type == ButtonType.Primary) m = m.brandShadow(shape)
    if (enabled && type == ButtonType.Danger) m = m.brandShadow(shape)
    m = m.background(bg, shape)
    if (type == ButtonType.Secondary) m = m.border(BorderStroke(1.dp, BsColors.BorderStrong), shape)
    Box(
        modifier = m
            .alpha(if (enabled) 1f else 0.45f)
            .pressable(enabled = enabled && !loading, onClick = onClick)
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = loading,
            transitionSpec = { (fadeIn() + scaleIn(initialScale = 0.8f)) togetherWith (fadeOut() + scaleOut(targetScale = 0.8f)) },
            label = "btn-loading",
        ) { isLoading ->
            if (isLoading) {
                CircularProgressIndicator(color = fg, strokeWidth = 2.5.dp, modifier = Modifier.size(22.dp))
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (icon != null) BsIconImage(icon, tint = fg, size = 20.dp)
                    Text(label, style = BsType.Subheading, color = fg, maxLines = 1, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

enum class IconButtonStyle { White, Brand, Soft }

/** Figma component "Icon Button" (Style = White / Brand / Soft). 40dp circle. */
@Composable
fun BsIconButton(
    icon: BsIcon,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: IconButtonStyle = IconButtonStyle.White,
    contentDescription: String? = null,
    size: androidx.compose.ui.unit.Dp = 40.dp,
    iconSize: androidx.compose.ui.unit.Dp = 20.dp,
    tint: Color? = null,
) {
    val shape = BsRadius.Pill
    val (bg, fg) = when (style) {
        IconButtonStyle.White -> BsColors.SurfaceCard to BsColors.TextPrimary
        IconButtonStyle.Brand -> BsColors.BrandPrimary to BsColors.TextOnBrand
        IconButtonStyle.Soft -> BsColors.BrandSoft to BsColors.BrandPrimary
    }
    var m = modifier.size(size)
    if (style == IconButtonStyle.White) m = m.iconButtonShadow(shape)
    Box(
        modifier = m
            .background(bg, shape)
            .pressable(pressedScale = 0.9f, onClickLabel = contentDescription, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        BsIconImage(icon, tint = tint ?: fg, size = iconSize, contentDescription = contentDescription)
    }
}
