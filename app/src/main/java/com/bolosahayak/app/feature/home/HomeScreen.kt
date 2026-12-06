package com.bolosahayak.app.feature.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bolosahayak.app.core.designsystem.components.ActionRow
import com.bolosahayak.app.core.designsystem.components.BsBottomSheet
import com.bolosahayak.app.core.designsystem.components.BsIcon
import com.bolosahayak.app.core.designsystem.components.BsIconButton
import com.bolosahayak.app.core.designsystem.components.BsIconImage
import com.bolosahayak.app.core.designsystem.components.BsNote
import com.bolosahayak.app.core.designsystem.components.IconTile
import com.bolosahayak.app.core.designsystem.components.InitialsAvatar
import com.bolosahayak.app.core.designsystem.components.InputBar
import com.bolosahayak.app.core.designsystem.components.ListRow
import com.bolosahayak.app.core.designsystem.components.SectionHeader
import com.bolosahayak.app.core.designsystem.components.enterAnimation
import com.bolosahayak.app.core.designsystem.components.pressable
import com.bolosahayak.app.core.designsystem.theme.BsColors
import com.bolosahayak.app.core.designsystem.theme.BsRadius
import com.bolosahayak.app.core.designsystem.theme.BsType
import com.bolosahayak.app.core.designsystem.theme.Tone
import com.bolosahayak.app.core.designsystem.theme.cardShadow
import com.bolosahayak.app.data.model.CaseItem
import com.bolosahayak.app.data.model.Topic
import com.bolosahayak.app.di.ServiceLocator
import com.bolosahayak.app.feature.common.CallConfirmSheet
import com.bolosahayak.app.feature.common.fraudCall
import com.bolosahayak.app.feature.common.hoursLeft

/** Actions the Home screen can trigger; the nav host decides where they go. */
data class HomeActions(
    val onSpeak: () -> Unit,
    val onType: () -> Unit,
    val onTopic: (Topic) -> Unit,
    val onCases: () -> Unit,
    val onHelplines: () -> Unit,
    val onProfile: () -> Unit,
    val onVoiceSettings: () -> Unit,
    val onOpenCase: (CaseItem) -> Unit,
    val onNotificationSettings: () -> Unit,
)

private data class QuickAction(val label: String, val icon: BsIcon, val tone: Tone)

/** 05 Home — the assistant front door. */
@Composable
fun HomeScreen(actions: HomeActions, contentPadding: PaddingValues) {
    val profile by ServiceLocator.profile.profile.collectAsStateWithLifecycle()
    val cases by ServiceLocator.cases.cases.collectAsStateWithLifecycle()
    var callSheet by remember { mutableStateOf(false) }
    var allTools by remember { mutableStateOf(false) }
    var reminders by remember { mutableStateOf(false) }
    val deadlines = cases.filter { it.deadlineAt != null && hoursLeft(it.deadlineAt!!) > 0 }.sortedBy { it.deadlineAt }

    Column(
        Modifier.fillMaxWidth().padding(contentPadding).padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(Modifier.fillMaxWidth().enterAnimation(0), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            InitialsAvatar(profile?.initials ?: "?", onClick = actions.onProfile)
            Column(Modifier.weight(1f)) {
                Text("Namaste,", style = BsType.Caption, color = BsColors.TextSecondary)
                Text(profile?.name?.takeIf { profile?.isGuest == false } ?: "Friend", style = BsType.Label, color = BsColors.TextPrimary)
            }
            BsIconButton(BsIcon.Bell, onClick = { reminders = true }, contentDescription = "Reminders")
            BsIconButton(BsIcon.Sliders, onClick = actions.onVoiceSettings, contentDescription = "Voice and language settings")
        }
        Column(Modifier.enterAnimation(1), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Aapka Sahayak", style = BsType.Display, color = BsColors.TextPrimary)
            Text("Speak, and I fill the form, set up the call and remind you of deadlines.", style = BsType.BodyRegular, color = BsColors.TextSecondary)
        }
        InputBar(
            placeholder = "Bolo… 'mere paise kat gaye'",
            onBarClick = actions.onType,
            onMicClick = actions.onSpeak,
            modifier = Modifier.enterAnimation(2),
        )
        val quick = listOf(
            QuickAction("Call 1930", BsIcon.Phone, Tone.Red),
            QuickAction("Crop claim", BsIcon.Sprout, Tone.Green),
            QuickAction("Rail 139", BsIcon.Train, Tone.Blue),
            QuickAction("My cases", BsIcon.Folder, Tone.Purple),
        )
        Row(Modifier.fillMaxWidth().enterAnimation(3), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            quick.forEachIndexed { i, q ->
                Column(
                    Modifier
                        .weight(1f)
                        .cardShadow(BsRadius.Md)
                        .background(BsColors.SurfaceCard, BsRadius.Md)
                        .pressable(onClickLabel = q.label) {
                            when (i) {
                                0 -> callSheet = true
                                1 -> actions.onTopic(Topic.Crop)
                                2 -> actions.onTopic(Topic.Rail)
                                else -> actions.onCases()
                            }
                        }
                        .padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    IconTile(q.icon, q.tone)
                    Text(q.label, style = BsType.Caption, color = BsColors.TextPrimary, maxLines = 1, textAlign = TextAlign.Center)
                }
            }
        }
        AnimatedVisibility(deadlines.isNotEmpty(), enter = fadeIn() + expandVertically()) {
            val c = deadlines.firstOrNull()
            if (c != null) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(BsColors.BrandSoft, BsRadius.Md)
                        .pressable(pressedScale = 0.98f) { actions.onOpenCase(c) }
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    BsIconImage(BsIcon.Clock, tint = BsColors.BrandPrimaryStrong, size = 20.dp)
                    Text(
                        "${c.fields.firstOrNull { it.key == "crop" }?.value ?: c.title} claim: ${hoursLeft(c.deadlineAt!!)} h left to report the ${c.fields.firstOrNull { it.key == "cause" }?.value?.lowercase()?.replace("hailstorm", "hail") ?: "crop"} damage",
                        style = BsType.Label,
                        color = BsColors.BrandPrimaryStrong,
                        modifier = Modifier.weight(1f),
                    )
                    BsIconImage(BsIcon.ChevronRight, tint = BsColors.BrandPrimaryStrong, size = 18.dp)
                }
            }
        }
        SectionHeader("Just say it. I pick the right tool.", action = "See all", onAction = { allTools = true }, modifier = Modifier.enterAnimation(5))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ActionRow(BsIcon.Shield, Tone.Red, "Money lost to fraud", "I call 1930 and fill the complaint", { actions.onTopic(Topic.Fraud) }, Modifier.enterAnimation(6))
            ActionRow(BsIcon.Sprout, Tone.Green, "Crop damaged", "I start your 72-hour claim", { actions.onTopic(Topic.Crop) }, Modifier.enterAnimation(7))
            ActionRow(BsIcon.Train, Tone.Blue, "Problem on a train", "I write the 139 SMS for you", { actions.onTopic(Topic.Rail) }, Modifier.enterAnimation(8))
        }
    }

    if (callSheet) {
        CallConfirmSheet(fraudCall(listOf("Amount and time of the payment", "UPI app and UTR number", "Scammer's number or link"), fromChat = false), onDismiss = { callSheet = false })
    }
    if (allTools) {
        BsBottomSheet(onDismiss = { allTools = false }) {
            Text("Everything I can do", style = BsType.Heading, color = BsColors.TextPrimary, modifier = Modifier.fillMaxWidth())
            ActionRow(BsIcon.Mic, Tone.Orange, "Just talk", "Tell me in your words, I pick the tool", { allTools = false; actions.onSpeak() })
            ActionRow(BsIcon.Shield, Tone.Red, "Money lost to fraud", "1930 call + cybercrime.gov.in complaint", { allTools = false; actions.onTopic(Topic.Fraud) })
            ActionRow(BsIcon.Sprout, Tone.Green, "Crop damaged", "PMFBY claim within 72 hours, photos, 14447", { allTools = false; actions.onTopic(Topic.Crop) })
            ActionRow(BsIcon.Train, Tone.Blue, "Problem on a train", "139 SMS or call, Rail Madad", { allTools = false; actions.onTopic(Topic.Rail) })
            ActionRow(BsIcon.Phone, Tone.Purple, "Find a helpline", "Police, women, kisan and more", { allTools = false; actions.onHelplines() })
        }
    }
    if (reminders) {
        BsBottomSheet(onDismiss = { reminders = false }) {
            Text("Reminders", style = BsType.Heading, color = BsColors.TextPrimary, modifier = Modifier.fillMaxWidth())
            if (deadlines.isEmpty()) {
                BsNote(Modifier.fillMaxWidth(), background = BsColors.SurfaceSunken) {
                    Text("No deadlines right now. When you start a crop claim, I remind you before the 72-hour window closes.", style = BsType.Caption, color = BsColors.TextSecondary)
                }
            }
            deadlines.forEach { c ->
                ListRow(
                    title = c.title,
                    subtitle = "${hoursLeft(c.deadlineAt!!)} h left · ${c.referenceNo}",
                    icon = BsIcon.Clock,
                    tone = Tone.Orange,
                    onClick = { reminders = false; actions.onOpenCase(c) },
                )
            }
            ListRow(title = "Notification settings", icon = BsIcon.Bell, tone = Tone.Yellow, onClick = { reminders = false; actions.onNotificationSettings() })
            androidx.compose.foundation.layout.Spacer(Modifier.height(4.dp))
        }
    }
}
