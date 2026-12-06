package com.bolosahayak.app.feature.assistant

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bolosahayak.app.core.designsystem.components.BsButton
import com.bolosahayak.app.core.designsystem.components.BsCard
import com.bolosahayak.app.core.designsystem.components.BsIcon
import com.bolosahayak.app.core.designsystem.components.BsIconImage
import com.bolosahayak.app.core.designsystem.components.ButtonType
import com.bolosahayak.app.core.designsystem.components.IconTile
import com.bolosahayak.app.core.designsystem.components.pressable
import com.bolosahayak.app.core.designsystem.theme.BsColors
import com.bolosahayak.app.core.designsystem.theme.BsRadius
import com.bolosahayak.app.core.designsystem.theme.BsType
import com.bolosahayak.app.core.designsystem.theme.Tone
import com.bolosahayak.app.core.templates.DraftTemplates
import com.bolosahayak.app.data.device.Intents
import com.bolosahayak.app.data.model.ChatItem

/**
 * A document the agent prepared from a template. One tap does the last step: dial, open the SMS or mail app with
 * everything filled, or open the official portal with every field ready to copy. Nothing is ever sent for the user.
 */
@Composable
fun DraftCard(draft: ChatItem.Draft, modifier: Modifier = Modifier, onAction: () -> Unit = {}) {
    val context = LocalContext.current
    var expanded by remember(draft.id) { mutableStateOf(false) }
    val (icon, tone) = when (draft.channel) {
        "call" -> BsIcon.Phone to Tone.Red
        "sms" -> BsIcon.Message to Tone.Blue
        "email" -> BsIcon.Send to Tone.Purple
        "web" -> BsIcon.Globe to Tone.Green
        else -> BsIcon.File to Tone.Orange
    }
    val copyText = buildString {
        if (draft.subject.isNotBlank()) append(draft.subject).append("\n\n")
        append(draft.body)
        draft.fields.forEach { append("\n").append(it.label).append(": ").append(it.value) }
    }
    BsCard(modifier.animateContentSize(), padding = androidx.compose.foundation.layout.PaddingValues(14.dp), spacing = 10.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            IconTile(icon, tone, size = 36.dp, iconSize = 18.dp)
            Column(Modifier.weight(1f)) {
                Text(if (draft.primary) "READY · ONE TAP" else "READY", style = BsType.Micro, color = tone.fg)
                Text(draft.title, style = BsType.Subheading, color = BsColors.TextPrimary)
            }
        }
        if (draft.subject.isNotBlank()) Text(draft.subject, style = BsType.Label, color = BsColors.TextPrimary)
        Text(
            draft.body,
            style = BsType.BodyRegular,
            color = BsColors.TextSecondary,
            maxLines = if (expanded) Int.MAX_VALUE else 4,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.pressable(haptic = false) { expanded = !expanded },
        )
        if (draft.fields.isNotEmpty()) {
            Column(
                Modifier.fillMaxWidth().background(BsColors.SurfaceSunken, BsRadius.Md).padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                draft.fields.forEach { f ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .pressable(haptic = true) { Intents.copy(context, f.label, f.value) }
                            .semantics { contentDescription = "Copy ${f.label}" },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(f.label, style = BsType.Micro, color = BsColors.TextMuted)
                            Text(f.value, style = BsType.Body, color = BsColors.TextPrimary, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        }
                        BsIconImage(BsIcon.Copy, tint = BsColors.TextMuted, size = 16.dp)
                    }
                }
            }
        }
        BsButton(
            draft.action,
            icon = icon,
            type = if (draft.primary) ButtonType.Primary else ButtonType.Secondary,
            onClick = {
                onAction()
                // Re-check the destination on the phone too: drafts only ever lead to allow-listed places.
                if (!DraftTemplates.allowed(draft.channel, draft.to)) return@BsButton
                when (draft.channel) {
                    "call" -> Intents.dial(context, draft.to)
                    "sms" -> Intents.sms(context, draft.to, draft.body)
                    "email" -> Intents.emailWithBody(context, draft.subject, draft.body)
                    "web" -> {
                        Intents.copy(context, draft.title, copyText)
                        Intents.openOfficial(context, draft.to)
                    }
                    else -> Intents.share(context, draft.subject.ifBlank { draft.title }, draft.body)
                }
            },
        )
        Row(
            Modifier.fillMaxWidth().pressable(haptic = true) { Intents.copy(context, draft.title, copyText) },
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BsIconImage(BsIcon.Copy, tint = BsColors.TextMuted, size = 14.dp)
            Text("  Copy everything", style = BsType.Caption, color = BsColors.TextMuted)
        }
    }
}
