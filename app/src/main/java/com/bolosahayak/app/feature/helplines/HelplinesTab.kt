package com.bolosahayak.app.feature.helplines

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.bolosahayak.app.core.designsystem.components.BsDivider
import com.bolosahayak.app.core.designsystem.components.BsIcon
import com.bolosahayak.app.core.designsystem.components.BsIconButton
import com.bolosahayak.app.core.designsystem.components.BsIconImage
import com.bolosahayak.app.core.designsystem.components.IconButtonStyle
import com.bolosahayak.app.core.designsystem.components.IconTile
import com.bolosahayak.app.core.designsystem.components.MicroLabel
import com.bolosahayak.app.core.designsystem.components.enterAnimation
import com.bolosahayak.app.core.designsystem.components.pressable
import com.bolosahayak.app.core.designsystem.theme.BsColors
import com.bolosahayak.app.core.designsystem.theme.BsRadius
import com.bolosahayak.app.core.designsystem.theme.BsType
import com.bolosahayak.app.core.designsystem.theme.cardShadow
import com.bolosahayak.app.data.device.Intents
import com.bolosahayak.app.data.fake.FakeData
import com.bolosahayak.app.data.model.Helpline
import com.bolosahayak.app.di.ServiceLocator
import com.bolosahayak.app.feature.common.icon
import com.bolosahayak.app.feature.common.tone

/**
 * 15 Helplines. Numbers come from `GET /v1/config` (bundled list as fallback), so they update
 * without an app release. The phone button opens the dialer with the number filled in;
 * tapping the card shows what the number is for.
 */
@Composable
fun HelplinesTab() {
    val list by produceState(FakeData.helplines) { value = ServiceLocator.helplines.helplines() }
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    val main = list.take(5)
    val more = list.drop(5)

    Column(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.enterAnimation(0), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Helplines", style = BsType.Title, color = BsColors.TextPrimary)
            Text("Official numbers. Tap to open your dialer.", style = BsType.BodyRegular, color = BsColors.TextSecondary)
        }
        main.forEachIndexed { i, h ->
            HelplineCard(h, expanded == h.number, { expanded = if (expanded == h.number) null else h.number }, Modifier.enterAnimation(i + 1))
        }
        if (more.isNotEmpty()) {
            MicroLabel("MORE HELPLINES", Modifier.padding(top = 4.dp).enterAnimation(main.size + 1))
            more.forEachIndexed { i, h ->
                HelplineCard(h, expanded == h.number, { expanded = if (expanded == h.number) null else h.number }, Modifier.enterAnimation(main.size + 2 + i))
            }
        }
        Row(
            Modifier.fillMaxWidth().enterAnimation(list.size + 2),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top,
        ) {
            BsIconImage(BsIcon.Globe, tint = BsColors.TextMuted, size = 14.dp, modifier = Modifier.padding(top = 1.dp))
            Text(
                "Numbers come from official .gov.in sources and update without an app release.",
                style = BsType.Caption, color = BsColors.TextMuted, modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun HelplineCard(h: Helpline, expanded: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val clipboard = LocalClipboardManager.current
    val shape = BsRadius.Md
    Column(
        modifier
            .fillMaxWidth()
            .cardShadow(shape)
            .background(BsColors.SurfaceCard, shape)
            .pressable(pressedScale = 0.98f, onClickLabel = "Show details", onClick = onToggle)
            .animateContentSize()
            .padding(start = 14.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconTile(h.category.icon, h.category.tone)
            Column(Modifier.weight(1f)) {
                Text(h.number, style = BsType.Heading, color = BsColors.TextPrimary)
                Text(h.name, style = BsType.Caption, color = BsColors.TextSecondary)
            }
            BsIconButton(
                BsIcon.Phone,
                style = IconButtonStyle.Soft,
                contentDescription = "Call ${h.number}, ${h.name}",
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    Intents.dial(context, h.number)
                },
            )
        }
        AnimatedVisibility(expanded, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
            Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BsDivider()
                Text(h.description, style = BsType.Body, color = BsColors.TextPrimary)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BsIconImage(BsIcon.Clock, tint = BsColors.TextMuted, size = 14.dp)
                    Text(h.hours, style = BsType.Caption, color = BsColors.TextSecondary, modifier = Modifier.weight(1f))
                    Row(
                        Modifier.pressable {
                            clipboard.setText(AnnotatedString(h.number))
                            Toast.makeText(context, "${h.number} copied", Toast.LENGTH_SHORT).show()
                        }.padding(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        BsIconImage(BsIcon.Copy, tint = BsColors.BrandPrimary, size = 14.dp)
                        Text("Copy", style = BsType.Label, color = BsColors.BrandPrimary)
                    }
                }
            }
        }
    }
}
