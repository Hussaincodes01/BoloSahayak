package com.bolosahayak.app.core.designsystem.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

/** Corner radius tokens (radius-sm, radius-md, radius-lg, radius-pill). */
object BsRadius {
    val Sm = RoundedCornerShape(10.dp)
    val Md = RoundedCornerShape(16.dp)
    val Lg = RoundedCornerShape(24.dp)
    val Pill = RoundedCornerShape(percent = 50)
}
