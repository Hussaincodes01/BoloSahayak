package com.bolosahayak.app.core.designsystem.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bolosahayak.app.core.designsystem.theme.BsColors
import com.bolosahayak.app.core.designsystem.theme.BsRadius
import com.bolosahayak.app.core.designsystem.theme.BsType
import com.bolosahayak.app.core.designsystem.theme.Tone
import com.bolosahayak.app.core.designsystem.theme.cardShadow
import com.bolosahayak.app.core.designsystem.theme.panelShadow

/** White rounded panel (radius/lg, 0 4 16 shadow) used for grouped content. */
@Composable
fun BsCard(
    modifier: Modifier = Modifier,
    shape: Shape = BsRadius.Lg,
    padding: PaddingValues = PaddingValues(16.dp),
    spacing: Dp = 14.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    var m = modifier.fillMaxWidth().panelShadow(shape).background(BsColors.SurfaceCard, shape)
    if (onClick != null) m = m.pressable(pressedScale = 0.98f, onClick = onClick)
    Column(m.padding(padding), verticalArrangement = Arrangement.spacedBy(spacing), content = content)
}

/** Tinted rounded note (e.g. brand-soft safety notes, sunken "have ready" boxes). */
@Composable
fun BsNote(
    modifier: Modifier = Modifier,
    background: Color = BsColors.BrandSoft,
    shape: Shape = BsRadius.Md,
    padding: PaddingValues = PaddingValues(14.dp),
    content: @Composable () -> Unit,
) {
    Box(modifier.fillMaxWidth().background(background, shape).padding(padding)) { content() }
}

/** Figma component "Icon Tile" (Tone = Orange/Yellow/Green/Purple/Blue/Red). */
@Composable
fun IconTile(
    icon: BsIcon,
    tone: Tone,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    iconSize: Dp = 20.dp,
    shape: Shape = BsRadius.Sm,
) {
    Box(modifier.size(size).background(tone.bg, shape), contentAlignment = Alignment.Center) {
        BsIconImage(icon, tint = tone.fg, size = iconSize)
    }
}

/** Figma component "Action Row": tile + title/subtitle + chevron, white card. */
@Composable
fun ActionRow(
    icon: BsIcon,
    tone: Tone,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    val shape = BsRadius.Md
    Row(
        modifier
            .fillMaxWidth()
            .cardShadow(shape)
            .background(BsColors.SurfaceCard, shape)
            .pressable(pressedScale = 0.98f, onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        IconTile(icon, tone)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = BsType.Subheading, color = BsColors.TextPrimary)
            Text(subtitle, style = BsType.Caption, color = BsColors.TextSecondary)
        }
        if (trailing != null) trailing() else BsIconImage(BsIcon.ChevronRight, tint = BsColors.TextMuted, size = 20.dp)
    }
}

/** Settings-style list row inside a card: icon tile, title, optional subtitle and trailing. */
@Composable
fun ListRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: BsIcon? = null,
    tone: Tone = Tone.Orange,
    titleColor: Color = BsColors.TextPrimary,
    onClick: (() -> Unit)? = null,
    trailing: @Composable () -> Unit = { BsIconImage(BsIcon.ChevronRight, tint = BsColors.TextMuted, size = 18.dp) },
) {
    var m = modifier.fillMaxWidth()
    if (onClick != null) m = m.pressable(pressedScale = 0.98f, onClick = onClick)
    Row(
        m.padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (icon != null) IconTile(icon, tone, size = 36.dp, iconSize = 18.dp)
        Column(Modifier.weight(1f)) {
            Text(title, style = BsType.Label, color = titleColor, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, style = BsType.Caption, color = BsColors.TextSecondary)
        }
        trailing()
    }
}

/** Figma component "Chip" (State = Default / Selected). */
@Composable
fun BsChip(
    label: String,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    leading: BsIcon? = null,
) {
    val shape = BsRadius.Pill
    var m = modifier
        .background(if (selected) BsColors.BrandSoft else BsColors.SurfaceCard, shape)
        .border(BorderStroke(1.dp, if (selected) BsColors.BrandPrimary else BsColors.BorderSubtle), shape)
    if (onClick != null) m = m.pressable(pressedScale = 0.94f, onClick = onClick)
    Row(
        m.padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (leading != null) BsIconImage(leading, tint = if (selected) BsColors.BrandPrimaryStrong else BsColors.TextPrimary, size = 16.dp)
        Text(label, style = BsType.Label, color = if (selected) BsColors.BrandPrimaryStrong else BsColors.TextPrimary, maxLines = 1)
    }
}

/** Figma component "Status Pill" (Tone = Orange / Green / Blue / Red / Gray). */
@Composable
fun StatusPill(label: String, tone: Tone, modifier: Modifier = Modifier) {
    val fg = when (tone) {
        Tone.Orange -> BsColors.BrandPrimaryStrong
        else -> tone.fg
    }
    val dot = when (tone) {
        Tone.Orange -> BsColors.BrandPrimary
        else -> tone.fg
    }
    Row(
        modifier.background(tone.bg, BsRadius.Pill).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(6.dp).background(dot, BsRadius.Pill))
        Text(label, style = BsType.Micro, color = fg, maxLines = 1)
    }
}

/** Section title row with an optional trailing link ("See all"). */
@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = BsType.Subheading, color = BsColors.TextPrimary, modifier = Modifier.weight(1f))
        if (action != null) {
            Text(
                action,
                style = BsType.Caption,
                color = BsColors.BrandPrimary,
                modifier = Modifier.pressable(onClick = { onAction?.invoke() }).padding(4.dp),
            )
        }
    }
}

/** Small uppercase-ish label used above grouped content ("Live transcript", "ACCOUNT"). */
@Composable
fun MicroLabel(text: String, modifier: Modifier = Modifier, color: Color = BsColors.TextMuted) {
    Text(text, style = BsType.Micro, color = color, modifier = modifier)
}

/** Horizontal hairline divider in border-subtle. */
@Composable
fun BsDivider(modifier: Modifier = Modifier, color: Color = BsColors.BorderSubtle) {
    Box(modifier.fillMaxWidth().height(1.dp).background(color))
}

/** Bullet line with a check icon, used in "Keep this ready" style lists. */
@Composable
fun CheckLine(text: String, modifier: Modifier = Modifier, color: Color = BsColors.Green, icon: BsIcon = BsIcon.Check) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BsIconImage(icon, tint = color, size = 16.dp)
        Text(text, style = BsType.Caption, color = BsColors.TextPrimary, modifier = Modifier.weight(1f))
    }
}

/** Rounded avatar with initials. */
@Composable
fun InitialsAvatar(initials: String, modifier: Modifier = Modifier, size: Dp = 40.dp, onClick: (() -> Unit)? = null) {
    var m = modifier.size(size).background(BsColors.BrandSoft, BsRadius.Pill)
    if (onClick != null) m = m.pressable(onClick = onClick)
    Box(m, contentAlignment = Alignment.Center) {
        Text(
            initials,
            style = if (size > 48.dp) BsType.Heading else BsType.Label,
            color = BsColors.BrandPrimaryStrong,
        )
    }
}

@Composable
fun VSpace(h: Dp) = Spacer(Modifier.height(h))

val SheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
