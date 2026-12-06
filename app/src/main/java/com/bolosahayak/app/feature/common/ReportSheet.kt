package com.bolosahayak.app.feature.common

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.bolosahayak.app.core.designsystem.components.BsBottomSheet
import com.bolosahayak.app.core.designsystem.components.BsButton
import com.bolosahayak.app.core.designsystem.components.BsIcon
import com.bolosahayak.app.core.designsystem.components.BsIconImage
import com.bolosahayak.app.core.designsystem.components.IconTile
import com.bolosahayak.app.core.designsystem.components.pressable
import com.bolosahayak.app.core.designsystem.theme.BsColors
import com.bolosahayak.app.core.designsystem.theme.BsRadius
import com.bolosahayak.app.core.designsystem.theme.BsType
import com.bolosahayak.app.core.designsystem.theme.Tone
import com.bolosahayak.app.data.model.ReportReason
import com.bolosahayak.app.di.ServiceLocator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

val reportReasons = listOf(
    ReportReason("unsafe_advice", "Wrong or unsafe advice"),
    ReportReason("wrong_number", "Wrong helpline number or link"),
    ReportReason("offensive", "Rude or offensive"),
    ReportReason("asked_private", "Asked for private information"),
    ReportReason("other", "Something else"),
)

/**
 * 19 "Report this answer" — available on every agent turn (and from Profile / case detail).
 * Only the answer text is sent (secrets scrubbed by the repository); never the voice.
 */
@Composable
fun ReportAnswerSheet(answer: String, onDismiss: () -> Unit) {
    var reason by rememberSaveable { mutableStateOf(reportReasons.first().id) }
    var details by rememberSaveable { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var sent by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope { Dispatchers.Main.immediate }

    if (sent) LaunchedEffect(Unit) { delay(1600); onDismiss() }

    BsBottomSheet(onDismiss = onDismiss) {
        AnimatedContent(
            targetState = sent,
            transitionSpec = { (fadeIn() + scaleIn(initialScale = 0.92f)) togetherWith fadeOut() },
            label = "report",
        ) { done ->
            if (done) {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(Modifier.size(56.dp).background(BsColors.GreenBg, BsRadius.Pill), contentAlignment = Alignment.Center) {
                        BsIconImage(BsIcon.Check, tint = BsColors.Green, size = 28.dp)
                    }
                    Text("Thank you — report sent", style = BsType.Heading, color = BsColors.TextPrimary)
                    Text(
                        "Our team reads every report and fixes the answer for everyone.",
                        style = BsType.BodyRegular, color = BsColors.TextSecondary, textAlign = TextAlign.Center,
                    )
                }
            } else {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                        IconTile(BsIcon.Flag, Tone.Orange)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(if (answer.isBlank()) "Report a problem" else "Report this answer", style = BsType.Heading, color = BsColors.TextPrimary)
                            Text(
                                if (answer.isBlank()) "Tell us what went wrong. Your voice is never sent."
                                else "The answer text goes to our team. Your voice does not.",
                                style = BsType.Caption, color = BsColors.TextSecondary,
                            )
                        }
                    }
                    if (answer.isNotBlank()) {
                        Text(
                            "“${answer.take(140)}${if (answer.length > 140) "…" else ""}”",
                            style = BsType.Caption, color = BsColors.TextMuted, maxLines = 3,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }
                    reportReasons.forEach { r ->
                        ReasonRow(r.label, selected = r.id == reason) { reason = r.id }
                    }
                    Box(
                        Modifier.fillMaxWidth().heightIn(min = 56.dp).background(BsColors.SurfaceSunken, BsRadius.Md).padding(12.dp),
                    ) {
                        BasicTextField(
                            value = details,
                            onValueChange = { details = it.take(500) },
                            textStyle = BsType.Body.copy(color = BsColors.TextPrimary),
                            cursorBrush = SolidColor(BsColors.BrandPrimary),
                            modifier = Modifier.fillMaxWidth(),
                            decorationBox = { inner ->
                                if (details.isEmpty()) Text("Add details (optional)", style = BsType.Body, color = BsColors.TextMuted)
                                inner()
                            },
                        )
                    }
                    if (failed) Text("Could not send. Check your internet and try again.", style = BsType.Caption, color = BsColors.Red)
                    BsButton(
                        "Send report",
                        icon = BsIcon.Send,
                        loading = sending,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            sending = true; failed = false
                            scope.launch {
                                val r = ServiceLocator.feedback.reportAnswer(answer, reason, details.trim())
                                sending = false
                                if (r.isSuccess) sent = true else failed = true
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ReasonRow(label: String, selected: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(if (selected) BsColors.BrandSoft else BsColors.SurfaceCard, label = "reason-bg")
    val border by animateColorAsState(if (selected) BsColors.BrandPrimary else BsColors.BorderSubtle, label = "reason-border")
    Row(
        Modifier
            .fillMaxWidth()
            .semantics { this.selected = selected }
            .background(bg, BsRadius.Md)
            .border(BorderStroke(if (selected) 1.5.dp else 1.dp, border), BsRadius.Md)
            .pressable(pressedScale = 0.98f, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RadioDot(selected)
        Text(label, style = BsType.Body, color = BsColors.TextPrimary)
    }
}

@Composable
fun RadioDot(selected: Boolean) {
    val ring by animateColorAsState(if (selected) BsColors.BrandPrimary else BsColors.BorderStrong, label = "radio")
    Box(Modifier.size(20.dp).border(BorderStroke(1.5.dp, ring), BsRadius.Pill), contentAlignment = Alignment.Center) {
        androidx.compose.animation.AnimatedVisibility(selected, enter = scaleIn() + fadeIn(), exit = fadeOut()) {
            Box(Modifier.size(10.dp).background(BsColors.BrandPrimary, BsRadius.Pill))
        }
    }
}
