package com.bolosahayak.app.core.designsystem.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.bolosahayak.app.core.designsystem.theme.BsColors
import com.bolosahayak.app.core.designsystem.theme.BsRadius
import com.bolosahayak.app.core.designsystem.theme.BsType
import com.bolosahayak.app.core.designsystem.theme.cardShadow

enum class FieldState { Default, Focused, AgentFilled, Error }

/**
 * Figma component "Text Field" (State = Default / Focused / Agent filled).
 * Editable; the focused state is derived from real focus, "Agent filled" shows the sparkle.
 */
@Composable
fun BsTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    agentFilled: Boolean = false,
    error: String? = null,
    showValidCheck: Boolean = false,
    readOnly: Boolean = false,
    prefix: String? = null,
    singleLine: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Done,
    onImeAction: () -> Unit = {},
    visualTransformation: VisualTransformation = VisualTransformation.None,
    focusRequester: FocusRequester? = null,
    minHeight: androidx.compose.ui.unit.Dp = 52.dp,
    trailing: (@Composable () -> Unit)? = null,
) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val state = when {
        error != null -> FieldState.Error
        focused -> FieldState.Focused
        agentFilled -> FieldState.AgentFilled
        else -> FieldState.Default
    }
    val borderColor by animateColorAsState(
        when (state) {
            FieldState.Default -> BsColors.BorderSubtle
            FieldState.Focused, FieldState.AgentFilled -> BsColors.BrandPrimary
            FieldState.Error -> BsColors.Red
        },
        label = "field-border",
    )
    val bg by animateColorAsState(if (state == FieldState.AgentFilled) BsColors.BrandSoft else BsColors.SurfaceCard, label = "field-bg")
    val borderWidth by animateDpAsState(if (state == FieldState.Focused || state == FieldState.Error) 1.5.dp else 1.dp, label = "field-bw")
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = BsType.Caption, color = BsColors.TextSecondary)
        Row(
            Modifier
                .fillMaxWidth()
                .then(if (singleLine) Modifier.height(minHeight) else Modifier)
                .background(bg, BsRadius.Md)
                .border(BorderStroke(borderWidth, borderColor), BsRadius.Md)
                .padding(start = 16.dp, end = 14.dp, top = if (singleLine) 0.dp else 14.dp, bottom = if (singleLine) 0.dp else 14.dp),
            verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (prefix != null) Text(prefix, style = BsType.Body, color = BsColors.TextPrimary)
            Box(Modifier.weight(1f)) {
                if (value.isEmpty() && placeholder.isNotEmpty()) {
                    Text(placeholder, style = BsType.Body, color = BsColors.TextMuted)
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    readOnly = readOnly,
                    singleLine = singleLine,
                    textStyle = BsType.Body.copy(color = BsColors.TextPrimary),
                    cursorBrush = SolidColor(BsColors.BrandPrimary),
                    interactionSource = source,
                    visualTransformation = visualTransformation,
                    keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction),
                    keyboardActions = KeyboardActions(onAny = { onImeAction() }),
                    modifier = Modifier.fillMaxWidth().then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier),
                )
            }
            when {
                trailing != null -> trailing()
                state == FieldState.AgentFilled -> BsIconImage(BsIcon.Sparkle, tint = BsColors.BrandPrimary, size = 18.dp)
                showValidCheck -> BsIconImage(BsIcon.Check, tint = BsColors.Green, size = 18.dp)
            }
        }
        if (error != null) Text(error, style = BsType.Caption, color = BsColors.Red)
    }
}

/**
 * Figma component "Input Bar" — the "Bolo ya likho…" pill with a brand mic button.
 * In [editable] mode it's a real text field; the mic turns into Send when text is present.
 */
@Composable
fun InputBar(
    modifier: Modifier = Modifier,
    placeholder: String = "Bolo ya likho…",
    value: String = "",
    onValueChange: (String) -> Unit = {},
    editable: Boolean = false,
    onBarClick: () -> Unit = {},
    onMicClick: () -> Unit = {},
    onSend: (String) -> Unit = {},
    autoFocus: Boolean = false,
    listening: Boolean = false,
    level: Float = 1f,
) {
    val shape = BsRadius.Pill
    val focusRequester = remember { FocusRequester() }
    if (autoFocus) LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }
    var m = modifier
        .fillMaxWidth()
        .height(52.dp)
        .cardShadow(shape)
        .background(BsColors.SurfaceCard, shape)
        .border(BorderStroke(1.dp, BsColors.BorderSubtle), shape)
    if (!editable) m = m.pressable(pressedScale = 0.98f, onClick = onBarClick)
    Row(m.padding(start = 20.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.weight(1f)) {
            if (listening) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Listening…", style = BsType.Body, color = BsColors.BrandPrimaryStrong, maxLines = 1)
                    Waveform(scale = 0.4f, level = level)
                }
            } else if (value.isEmpty()) Text(placeholder, style = BsType.Body, color = BsColors.TextMuted, maxLines = 1)
            if (editable && !listening) {
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = BsType.Body.copy(color = BsColors.TextPrimary),
                    cursorBrush = SolidColor(BsColors.BrandPrimary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { if (value.isNotBlank()) onSend(value) }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                )
            }
        }
        val mode = when {
            listening -> 2
            editable && value.isNotBlank() -> 1
            else -> 0
        }
        AnimatedContent(
            targetState = mode,
            transitionSpec = { (fadeIn() + scaleIn(initialScale = 0.6f)) togetherWith (fadeOut() + scaleOut(targetScale = 0.6f)) },
            label = "mic-send",
        ) { m ->
            BsIconButton(
                icon = when (m) { 1 -> BsIcon.Send; 2 -> BsIcon.Stop; else -> BsIcon.Mic },
                style = IconButtonStyle.Brand,
                contentDescription = when (m) { 1 -> "Send"; 2 -> "Stop listening"; else -> "Speak" },
                modifier = if (m == 2) Modifier.pulse(min = 0.94f, max = 1.06f) else Modifier,
                onClick = { if (m == 1) onSend(value) else onMicClick() },
            )
        }
    }
}

/** Six-box OTP entry (02 Verify OTP). Backed by one hidden text field for IME + SMS autofill. */
@Composable
fun OtpInput(
    code: String,
    onCodeChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    length: Int = 6,
    error: Boolean = false,
    focusRequester: FocusRequester = remember { FocusRequester() },
) {
    BasicTextField(
        value = code,
        onValueChange = { v -> onCodeChange(v.filter(Char::isDigit).take(length)) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
        modifier = modifier.focusRequester(focusRequester),
        decorationBox = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(length) { i ->
                    val char = code.getOrNull(i)
                    val isCursor = i == code.length
                    val border by animateColorAsState(
                        when {
                            error -> BsColors.Red
                            isCursor -> BsColors.BrandPrimary
                            else -> BsColors.BorderSubtle
                        },
                        label = "otp-border",
                    )
                    Box(
                        Modifier
                            .weight(1f)
                            .height(56.dp)
                            .background(BsColors.SurfaceCard, BsRadius.Md)
                            .border(BorderStroke(if (isCursor || error) 2.dp else 1.dp, border), BsRadius.Md),
                        contentAlignment = Alignment.Center,
                    ) {
                        AnimatedContent(
                            targetState = char,
                            transitionSpec = { (fadeIn() + scaleIn(initialScale = 0.4f, animationSpec = BsMotion.bouncy())) togetherWith fadeOut() },
                            label = "otp-char",
                        ) { c ->
                            if (c != null) {
                                Text(c.toString(), style = BsType.Title, color = BsColors.TextPrimary)
                            } else if (isCursor) {
                                Box(Modifier.size(width = 2.dp, height = 24.dp).pulse(min = 0.6f, max = 1f, durationMs = 500).background(BsColors.BrandPrimary))
                            }
                        }
                    }
                }
            }
        },
    )
}

/** Simple on/off switch styled to the brand. */
@Composable
fun BsSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val track by animateColorAsState(if (checked) BsColors.BrandPrimary else BsColors.BorderStrong, label = "sw-track")
    val offset by animateDpAsState(if (checked) 18.dp else 2.dp, animationSpec = BsMotion.bouncy(), label = "sw-thumb")
    Box(
        modifier
            .size(width = 42.dp, height = 26.dp)
            .background(track, BsRadius.Pill)
            .pressable(pressedScale = 0.92f, role = androidx.compose.ui.semantics.Role.Switch) { onCheckedChange(!checked) },
    ) {
        Box(
            Modifier
                .padding(start = offset, top = 3.dp)
                .size(20.dp)
                .background(Color.White, BsRadius.Pill),
        )
    }
}
