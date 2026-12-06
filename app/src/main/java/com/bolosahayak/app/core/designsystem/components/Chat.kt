package com.bolosahayak.app.core.designsystem.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.bolosahayak.app.core.designsystem.theme.BsColors
import com.bolosahayak.app.core.designsystem.theme.BsRadius
import com.bolosahayak.app.core.designsystem.theme.BsType
import com.bolosahayak.app.core.designsystem.theme.Tone
import com.bolosahayak.app.core.designsystem.theme.bsShadow

enum class BubbleFrom { Agent, User }

private val AgentShape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomEnd = 18.dp, bottomStart = 6.dp)
private val UserShape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomEnd = 6.dp, bottomStart = 18.dp)

/** Figma component "Chat Bubble" (From = Agent / User). Max width 256dp. */
@Composable
fun ChatBubble(text: String, from: BubbleFrom, modifier: Modifier = Modifier, content: (@Composable () -> Unit)? = null) {
    val isUser = from == BubbleFrom.User
    val shape = if (isUser) UserShape else AgentShape
    Row(modifier.fillMaxWidth(), horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start) {
        var m = Modifier.widthIn(max = 256.dp)
        if (!isUser) m = m.bsShadow(shape, BsColors.ShadowWarm, 0.07f, 3.dp, 6.dp)
        Box(
            m.background(if (isUser) BsColors.BrandPrimary else BsColors.SurfaceCard, shape)
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            if (content != null) content() else Text(
                text,
                style = BsType.Body,
                color = if (isUser) BsColors.TextOnBrand else BsColors.TextPrimary,
            )
        }
    }
}

enum class ToolStatus { Running, Done, NeedsYou }

/**
 * Figma component "Tool Card" — shows the single Sahayak assistant triggering a tool.
 * Running (dashed border + spinner) → Done (green check) → Needs you (brand soft + "Tap").
 */
@Composable
fun ToolCard(
    tool: String,
    action: String,
    status: ToolStatus,
    modifier: Modifier = Modifier,
    icon: BsIcon = BsIcon.Shield,
    tone: Tone = Tone.Red,
    tapLabel: String = "Tap",
    onClick: (() -> Unit)? = null,
) {
    val shape = BsRadius.Md
    val bg by animateColorAsState(if (status == ToolStatus.NeedsYou) BsColors.BrandSoft else BsColors.SurfaceCard, label = "tool-bg")
    val border by animateColorAsState(if (status == ToolStatus.NeedsYou) BsColors.BrandPrimary else BsColors.BorderSubtle, label = "tool-border")
    var m = modifier.fillMaxWidth().height(56.dp).background(bg, shape)
    m = if (status == ToolStatus.Running) {
        m.drawBehind {
            drawRoundRect(
                color = border,
                cornerRadius = CornerRadius(16.dp.toPx()),
                style = Stroke(width = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))),
            )
        }
    } else m.border(BorderStroke(1.dp, border), shape)
    if (onClick != null) m = m.pressable(pressedScale = 0.98f, onClick = onClick)
    Row(
        m.padding(start = 10.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        IconTile(icon, tone, size = 32.dp, iconSize = 16.dp, shape = RoundedCornerShape(8.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(tool, style = BsType.Micro, color = BsColors.TextMuted, maxLines = 1)
            Text(action, style = BsType.Label, color = BsColors.TextPrimary, maxLines = 1)
        }
        AnimatedContent(
            targetState = status,
            transitionSpec = { (fadeIn() + scaleIn(initialScale = 0.6f)) togetherWith (fadeOut() + scaleOut(targetScale = 0.6f)) },
            label = "tool-status",
        ) { s ->
            when (s) {
                ToolStatus.Running -> ArcSpinner(size = 22.dp)
                ToolStatus.Done -> Box(Modifier.size(22.dp).background(BsColors.GreenBg, BsRadius.Pill), contentAlignment = Alignment.Center) {
                    BsIconImage(BsIcon.Check, tint = BsColors.Green, size = 13.dp)
                }
                ToolStatus.NeedsYou -> Box(
                    Modifier.background(BsColors.BrandPrimary, BsRadius.Pill).padding(horizontal = 10.dp, vertical = 4.dp),
                ) { Text(tapLabel, style = BsType.Micro, color = BsColors.TextOnBrand) }
            }
        }
    }
}

enum class SlotState { Filled, Active, Pending }

/** Figma component "Slot Row" (State = Filled / Active / Pending). */
@Composable
fun SlotRow(label: String, value: String, state: SlotState, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val bg by animateColorAsState(if (state == SlotState.Active) BsColors.BrandSoft else Color.Transparent, label = "slot-bg")
    var m = modifier.fillMaxWidth().background(bg, BsRadius.Sm)
    if (onClick != null) m = m.pressable(pressedScale = 0.98f, onClick = onClick)
    Row(
        m.padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = BsType.Caption, color = BsColors.TextSecondary, maxLines = 1)
            Text(value, style = BsType.Label, color = if (state == SlotState.Pending) BsColors.TextMuted else BsColors.TextPrimary, maxLines = 2)
        }
        AnimatedContent(
            targetState = state,
            transitionSpec = { (fadeIn() + scaleIn(initialScale = 0.5f)) togetherWith (fadeOut() + scaleOut(targetScale = 0.5f)) },
            label = "slot-state",
        ) { s ->
            when (s) {
                SlotState.Filled -> Box(Modifier.size(24.dp).background(BsColors.GreenBg, BsRadius.Pill), contentAlignment = Alignment.Center) {
                    BsIconImage(BsIcon.Check, tint = BsColors.Green, size = 14.dp)
                }
                SlotState.Active -> Box(Modifier.size(24.dp).pulse(min = 0.94f, max = 1.06f).background(BsColors.BrandPrimary, BsRadius.Pill), contentAlignment = Alignment.Center) {
                    BsIconImage(BsIcon.Mic, tint = Color.White, size = 13.dp)
                }
                SlotState.Pending -> Box(
                    Modifier.size(24.dp).drawBehind {
                        drawCircle(
                            BsColors.BorderStrong,
                            radius = size.minDimension / 2f - 0.75.dp.toPx(),
                            style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))),
                        )
                    },
                )
            }
        }
    }
}
