package com.bolosahayak.app.core.designsystem.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bolosahayak.app.core.designsystem.theme.BsColors
import com.bolosahayak.app.core.designsystem.theme.BsRadius
import com.bolosahayak.app.core.designsystem.theme.bsShadow
import androidx.compose.foundation.background
import kotlin.math.PI
import kotlin.math.sin

private val RingFill = Color(0xFFFBC2A6)

/**
 * Figma component "Mic Orb" (Pulse = Rest ↔ Out). Drawn natively so it can breathe:
 * rings grow 94/78/62 → 110/90/70 and the core 48 → 50 (values in the 220dp artboard),
 * scaled to [size]. When [active] is false it rests.
 */
@Composable
fun MicOrb(
    modifier: Modifier = Modifier,
    size: Dp = 220.dp,
    active: Boolean = true,
    coreColor: Color = BsColors.BrandPrimary,
    icon: BsIcon = BsIcon.Mic,
    level: Float = 0f,
) {
    val transition = rememberInfiniteTransition(label = "orb")
    val breath by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "breath",
    )
    val t = if (active) (breath * 0.85f + level.coerceIn(0f, 1f) * 0.15f) else 0f
    val unit = size / 220f
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val c = center
            val px = this.size.minDimension / 220f
            fun lerp(a: Float, b: Float) = a + (b - a) * t
            val rings = listOf(lerp(94f, 110f) to 0.35f, lerp(78f, 90f) to 0.5f, lerp(62f, 70f) to 0.7f)
            rings.forEach { (r, a) ->
                drawCircle(RingFill.copy(alpha = a), radius = r * px, center = c)
                drawCircle(Color.White.copy(alpha = 0.6f), radius = (r - 0.75f) * px, center = c, style = Stroke(1.5f * px))
            }
        }
        val coreDp = unit * (if (active) 96f + 4f * t else 96f)
        Box(
            Modifier
                .size(coreDp)
                .bsShadow(BsRadius.Pill, coreColor, 0.45f, unit * 10f, unit * 24f)
                .background(coreColor, BsRadius.Pill),
            contentAlignment = Alignment.Center,
        ) {
            BsIconImage(icon, tint = Color.White, size = unit * 30f)
        }
    }
}

/** Heights of the 23 bars in Waveform Phase A and Phase B (from Figma). */
private val PhaseA = floatArrayOf(6f, 10f, 16f, 12f, 22f, 30f, 18f, 26f, 36f, 24f, 14f, 30f, 20f, 34f, 26f, 16f, 22f, 12f, 18f, 10f, 8f, 14f, 6f)
private val PhaseB = floatArrayOf(14f, 22f, 8f, 28f, 12f, 18f, 34f, 14f, 22f, 30f, 38f, 16f, 26f, 12f, 32f, 20f, 10f, 26f, 14f, 22f, 16f, 8f, 12f)

/**
 * Figma component "Waveform" (Phase A ↔ B). 23 bars, 4dp wide, 4dp gap, 40dp tall at scale 1.
 * When [animated], bars morph between the two phases with a travelling offset so it feels live.
 */
@Composable
fun Waveform(
    modifier: Modifier = Modifier,
    animated: Boolean = true,
    scale: Float = 1f,
    color: Color = BsColors.BrandPrimary,
    level: Float = 1f,
) {
    val transition = rememberInfiniteTransition(label = "wave")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing)),
        label = "phase",
    )
    val barW = 4f * scale
    val gap = 4f * scale
    val width = (PhaseA.size * barW + (PhaseA.size - 1) * gap)
    Canvas(modifier.size(width = width.dp, height = (40f * scale).dp)) {
        val px = density
        PhaseA.indices.forEach { i ->
            val mix = if (animated) (sin(phase + i * 0.55f) + 1f) / 2f else 0f
            val h0 = PhaseA[i] + (PhaseB[i] - PhaseA[i]) * mix
            val h = (h0 * (0.35f + 0.65f * level.coerceIn(0f, 1f))).coerceAtLeast(3f) * scale * px
            val x = i * (barW + gap) * px
            drawRoundRect(
                color = color,
                topLeft = Offset(x, (size.height - h) / 2f),
                size = Size(barW * px, h),
                cornerRadius = CornerRadius(2f * scale * px),
            )
        }
    }
}

/** Animated three-dot "typing" indicator for agent replies. */
@Composable
fun TypingDots(modifier: Modifier = Modifier, color: Color = BsColors.TextMuted) {
    val transition = rememberInfiniteTransition(label = "dots")
    val p by transition.animateFloat(0f, 3f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "p")
    Canvas(modifier.size(width = 34.dp, height = 10.dp)) {
        repeat(3) { i ->
            val d = ((p - i).mod(3f))
            val lift = if (d < 1f) sin(d * PI.toFloat()) else 0f
            drawCircle(
                color.copy(alpha = 0.45f + 0.55f * lift),
                radius = 3.dp.toPx(),
                center = Offset((5 + i * 12).dp.toPx(), size.height / 2f - lift * 3.dp.toPx()),
            )
        }
    }
}

/** Rotating arc spinner (the "Running" status of Tool Card). */
@Composable
fun ArcSpinner(modifier: Modifier = Modifier, size: Dp = 22.dp, color: Color = BsColors.BrandPrimary, stroke: Dp = 2.25.dp) {
    val transition = rememberInfiniteTransition(label = "spin")
    val angle by transition.animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "a")
    Canvas(modifier.size(size)) {
        drawArc(
            color = color,
            startAngle = angle - 90f,
            sweepAngle = 250f,
            useCenter = false,
            topLeft = Offset(stroke.toPx(), stroke.toPx()),
            size = Size(this.size.width - 2 * stroke.toPx(), this.size.height - 2 * stroke.toPx()),
            style = Stroke(stroke.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round),
        )
    }
}

/** Gentle pulsing scale for attention (e.g. live dot, urgent CTA). */
@Composable
fun Modifier.pulse(enabled: Boolean = true, min: Float = 0.92f, max: Float = 1.06f, durationMs: Int = 900): Modifier {
    if (!enabled) return this
    val transition = rememberInfiniteTransition(label = "pulse")
    val s by transition.animateFloat(min, max, infiniteRepeatable(tween(durationMs, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "s")
    return this.scale(s)
}
