package com.bolosahayak.app.core.designsystem.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bolosahayak.app.R
import com.bolosahayak.app.core.designsystem.theme.BsBrushes
import com.bolosahayak.app.core.designsystem.theme.BsColors
import com.bolosahayak.app.core.designsystem.theme.BsRadius
import com.bolosahayak.app.core.designsystem.theme.BsType

/**
 * Base screen: page gradient behind the system bars, content below the status bar,
 * optional sticky [footer] that rides above the keyboard and navigation bar.
 */
@Composable
fun BsScreen(
    modifier: Modifier = Modifier,
    background: Brush = BsBrushes.PageGradient,
    topBar: (@Composable () -> Unit)? = null,
    footer: (@Composable ColumnScope.() -> Unit)? = null,
    scrollable: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
    spacing: Dp = 16.dp,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    bottomBar: (@Composable () -> Unit)? = null,
    overlay: (@Composable BoxScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(modifier.fillMaxSize().background(background)) {
        Column(Modifier.fillMaxSize()) {
            Spacer(Modifier.windowInsetsTopHeight(WindowInsets.statusBars))
            topBar?.invoke()
            val body = Modifier.weight(1f).fillMaxWidth()
            Column(
                (if (scrollable) body.verticalScroll(rememberScrollState()) else body).padding(contentPadding),
                verticalArrangement = Arrangement.spacedBy(spacing),
                horizontalAlignment = horizontalAlignment,
                content = content,
            )
            if (footer != null) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .imePadding()
                        .then(if (bottomBar == null) Modifier.navigationBarsPadding() else Modifier)
                        .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    content = footer,
                )
            }
            bottomBar?.invoke()
            if (footer == null && bottomBar == null) Spacer(Modifier.windowInsetsPadding(WindowInsets.navigationBars))
        }
        overlay?.invoke(this)
    }
}

/** Figma component "Top App Bar": round back button, title, optional trailing button. */
@Composable
fun BsTopBar(
    title: String,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    backIcon: BsIcon = BsIcon.ChevronLeft,
    trailingIcon: BsIcon? = null,
    onTrailing: () -> Unit = {},
    trailingContent: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (onBack != null) BsIconButton(backIcon, onClick = onBack, contentDescription = "Back")
        Text(title, style = BsType.Subheading, color = BsColors.TextPrimary, modifier = Modifier.weight(1f), maxLines = 1)
        when {
            trailingContent != null -> trailingContent()
            trailingIcon != null -> BsIconButton(trailingIcon, onClick = onTrailing, contentDescription = if (trailingIcon == BsIcon.X) "Close" else trailingIcon.name)
        }
    }
}

enum class MainTab(val label: String, val icon: BsIcon) {
    Home("Home", BsIcon.Home),
    Cases("Cases", BsIcon.Folder),
    Helplines("Helplines", BsIcon.Phone),
    Profile("Profile", BsIcon.User),
}

/** Figma component "Tab Bar" (Active = Home / Cases / Helplines / Profile). */
@Composable
fun BsTabBar(active: MainTab, onSelect: (MainTab) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().background(BsColors.SurfaceCard)) {
        BsDivider()
        Row(
            Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 10.dp, bottom = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            MainTab.entries.forEach { tab ->
                val isActive = tab == active
                val color by animateColorAsState(if (isActive) BsColors.BrandPrimary else BsColors.TextMuted, label = "tab-color")
                val bump by animateFloatAsState(if (isActive) 1.08f else 1f, animationSpec = BsMotion.bouncy(), label = "tab-bump")
                Column(
                    Modifier
                        .width(64.dp)
                        .semantics { selected = isActive; contentDescription = "${tab.label} tab" }
                        .pressable(pressedScale = 0.88f, role = Role.Tab) { onSelect(tab) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    BsIconImage(tab.icon, tint = color, size = 22.dp, modifier = Modifier.scale(bump))
                    Text(tab.label, style = BsType.Micro, color = color, maxLines = 1)
                }
            }
        }
        Spacer(Modifier.windowInsetsPadding(WindowInsets.navigationBars))
    }
}

/** Figma: Brand / Logo/App Icon. */
@Composable
fun LogoAppIcon(modifier: Modifier = Modifier, size: Dp = 64.dp) {
    Image(painterResource(R.drawable.logo_app_icon), contentDescription = "BoloSahayak", modifier = modifier.size(size))
}

/** Figma: Brand / Logo/Mark. */
@Composable
fun LogoMark(modifier: Modifier = Modifier, size: Dp = 44.dp) {
    Image(painterResource(R.drawable.logo_mark), contentDescription = null, modifier = modifier.size(size))
}

/** Figma: Brand / Logo/Lockup ("Bolo" + brand "Sahayak" + tagline). */
@Composable
fun LogoLockup(modifier: Modifier = Modifier, onBrand: Boolean = false) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        LogoMark(size = 44.dp)
        Column {
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(color = if (onBrand) Color.White else BsColors.TextPrimary)) { append("Bolo") }
                    withStyle(SpanStyle(color = if (onBrand) Color.White.copy(alpha = 0.85f) else BsColors.BrandPrimary)) { append("Sahayak") }
                },
                style = BsType.Display.copy(fontSize = 24.sp, lineHeight = 30.sp, letterSpacing = (-0.5).sp),
            )
            Text("Bolo, hum sambhal lenge.", style = BsType.Caption, color = if (onBrand) Color.White.copy(alpha = 0.85f) else BsColors.TextSecondary)
        }
    }
}

/**
 * Bottom sheet matching the design (white, 28dp top corners, 40×4 handle, scrim #1F1A17 @ 45%).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BsBottomSheet(
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = SheetShape,
        containerColor = BsColors.SurfaceCard,
        scrimColor = BsColors.TextPrimary.copy(alpha = 0.45f),
        dragHandle = {
            Box(Modifier.padding(top = 12.dp).size(width = 40.dp, height = 4.dp).background(BsColors.BorderStrong, BsRadius.Pill))
        },
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
            content = content,
        )
    }
}

/** Big centred heading block used by many screens (title + body, centred). */
@Composable
fun HeadingBlock(
    title: String,
    body: String?,
    modifier: Modifier = Modifier,
    centered: Boolean = false,
    titleStyle: androidx.compose.ui.text.TextStyle = BsType.Title,
) {
    Column(
        modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start,
    ) {
        Text(
            title,
            style = titleStyle,
            color = BsColors.TextPrimary,
            textAlign = if (centered) androidx.compose.ui.text.style.TextAlign.Center else null,
        )
        if (body != null) {
            Text(
                body,
                style = BsType.BodyRegular,
                color = BsColors.TextSecondary,
                textAlign = if (centered) androidx.compose.ui.text.style.TextAlign.Center else null,
            )
        }
    }
}

@Composable
fun FlexSpacer(scope: ColumnScope) = with(scope) { Spacer(Modifier.weight(1f)) }

@Composable
fun HSpace(w: Dp) = Spacer(Modifier.width(w))

@Composable
fun Gap(h: Dp) = Spacer(Modifier.height(h))
