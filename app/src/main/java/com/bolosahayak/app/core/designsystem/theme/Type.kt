package com.bolosahayak.app.core.designsystem.theme

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp
import com.bolosahayak.app.R

val PlusJakartaSans = FontFamily(
    Font(R.font.plus_jakarta_sans_regular, FontWeight.Normal),
    Font(R.font.plus_jakarta_sans_medium, FontWeight.Medium),
    Font(R.font.plus_jakarta_sans_semibold, FontWeight.SemiBold),
    Font(R.font.plus_jakarta_sans_bold, FontWeight.Bold),
    Font(R.font.plus_jakarta_sans_extrabold, FontWeight.ExtraBold),
)

private val Trim = LineHeightStyle(
    alignment = LineHeightStyle.Alignment.Center,
    trim = LineHeightStyle.Trim.None,
)

private fun style(weight: FontWeight, size: Int, lineHeight: Int, tracking: Float = 0f) = TextStyle(
    fontFamily = PlusJakartaSans,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = lineHeight.sp,
    letterSpacing = tracking.sp,
    lineHeightStyle = Trim,
)

/** Text styles named exactly as in the Figma text-style library. */
object BsType {
    val Display = style(FontWeight.ExtraBold, 32, 38, -0.6f)
    val Title = style(FontWeight.Bold, 24, 30, -0.4f)
    val Heading = style(FontWeight.Bold, 18, 24, -0.2f)
    val Subheading = style(FontWeight.SemiBold, 16, 22)
    val Body = style(FontWeight.Medium, 14, 20)
    val BodyRegular = style(FontWeight.Regular, 14, 20)
    val Label = style(FontWeight.SemiBold, 13, 18)
    val Caption = style(FontWeight.Medium, 12, 16)
    val Micro = style(FontWeight.SemiBold, 11, 14, 0.2f)
}

private val FontWeight.Companion.Regular get() = Normal
