package com.bolosahayak.app.feature.assistant

import androidx.compose.runtime.mutableIntStateOf
import com.bolosahayak.app.core.designsystem.components.rememberVoiceLevel
import com.bolosahayak.app.core.designsystem.components.GlassBubble
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import com.bolosahayak.app.core.designsystem.components.ButtonType
import com.bolosahayak.app.core.designsystem.components.CheckLine
import com.bolosahayak.app.core.designsystem.components.IconTile
import com.bolosahayak.app.core.designsystem.components.pulse
import com.bolosahayak.app.data.device.Intents
import com.bolosahayak.app.data.device.Notifications
import com.bolosahayak.app.data.local.VoiceGender
import com.bolosahayak.app.feature.common.ReportAnswerSheet
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.bolosahayak.app.core.designsystem.components.BsBottomSheet
import com.bolosahayak.app.core.designsystem.components.BsButton
import com.bolosahayak.app.core.designsystem.components.BsIcon
import com.bolosahayak.app.core.designsystem.components.BsIconButton
import com.bolosahayak.app.core.designsystem.components.BsIconImage
import com.bolosahayak.app.core.designsystem.components.BsScreen
import com.bolosahayak.app.core.designsystem.components.BsTextField
import com.bolosahayak.app.core.designsystem.components.BubbleFrom
import com.bolosahayak.app.core.designsystem.components.ChatBubble
import com.bolosahayak.app.core.designsystem.components.InputBar
import com.bolosahayak.app.core.designsystem.components.LogoAppIcon
import com.bolosahayak.app.core.designsystem.components.SlotRow
import com.bolosahayak.app.core.designsystem.components.SlotState
import com.bolosahayak.app.core.designsystem.components.StatusPill
import com.bolosahayak.app.core.designsystem.components.ToolCard
import com.bolosahayak.app.core.designsystem.components.ToolStatus
import com.bolosahayak.app.core.designsystem.components.TypingDots
import com.bolosahayak.app.core.designsystem.components.enterAnimation
import com.bolosahayak.app.core.designsystem.components.pressable
import com.bolosahayak.app.core.designsystem.theme.BsColors
import com.bolosahayak.app.core.designsystem.theme.BsRadius
import com.bolosahayak.app.core.designsystem.theme.BsType
import com.bolosahayak.app.core.designsystem.theme.Tone
import com.bolosahayak.app.core.designsystem.theme.panelShadow
import com.bolosahayak.app.data.device.SpeechState
import com.bolosahayak.app.data.device.VoiceSessionService
import com.bolosahayak.app.data.model.ChatItem
import com.bolosahayak.app.data.model.Language
import com.bolosahayak.app.data.model.SessionState
import com.bolosahayak.app.data.model.Slot
import com.bolosahayak.app.data.model.SlotStatus
import com.bolosahayak.app.data.model.ToolState
import com.bolosahayak.app.data.model.Topic
import com.bolosahayak.app.di.ServiceLocator
import com.bolosahayak.app.feature.common.CallConfirmSheet
import com.bolosahayak.app.feature.common.CallRequest
import com.bolosahayak.app.feature.common.cropCall
import com.bolosahayak.app.feature.common.fraudCall
import com.bolosahayak.app.feature.common.hasMic
import com.bolosahayak.app.feature.common.icon
import com.bolosahayak.app.feature.common.railCall
import com.bolosahayak.app.feature.common.rememberMicPermission
import com.bolosahayak.app.feature.common.rememberSpeaker
import com.bolosahayak.app.feature.common.rememberSpeechController
import com.bolosahayak.app.feature.common.tone

fun callFor(state: SessionState): CallRequest {
    val ready = state.slots.filter { it.status == SlotStatus.Filled }.map { it.value }.take(3)
    return when (state.topic) {
        Topic.Crop -> cropCall(ready.ifEmpty { listOf("Crop, date and cause of damage", "Village and policy number") })
        Topic.Rail -> railCall(ready.ifEmpty { listOf("Train number and coach", "What is happening right now") })
        else -> fraudCall(
            listOfNotNull(
                state.slots.firstOrNull { it.key == "amount" && it.status == SlotStatus.Filled }?.let { a ->
                    a.value + (state.slots.firstOrNull { it.key == "when" && it.status == SlotStatus.Filled }?.let { " · ${it.value.lowercase()}" } ?: "")
                },
                (state.slots.firstOrNull { it.key == "method" && it.status == SlotStatus.Filled }?.value ?: "UPI · PhonePe") + " · UTR when you find it",
                state.slots.firstOrNull { it.key == "scammer" && it.status == SlotStatus.Filled }?.let { "Scammer ${it.value}" } ?: "Scammer number +91 70XXX XXX12",
            ),
            fromChat = true,
        )
    }
}

private fun Language.speaking() = "Speaking ${english.substringBefore(" +")} · live"

/**
 * 07 Fraud help chat · 24 Crop claim chat · 25 Rail complaint chat, with the 08 call confirmation sheet.
 * Every slot the agent fills shows up on screen as it is heard (architecture rule 3).
 */
@Composable
fun ChatScreen(
    topic: Topic,
    opening: String?,
    resume: Boolean,
    onBack: () -> Unit,
    onClose: () -> Unit,
    onReview: (Topic) -> Unit,
    onMicDenied: () -> Unit,
    onPhotos: () -> Unit,
    typing: Boolean = false,
) {
    val context = LocalContext.current
    val settings by ServiceLocator.settings.settings.collectAsState(initial = null)
    val language = settings?.language ?: Language.Hindi
    val session = remember(topic) {
        if (resume) Sessions.getOrStart(topic, language) else Sessions.start(topic, language, opening)
    }
    val state by session.state.collectAsState()
    val speech = rememberSpeechController()
    val speechState by speech.state.collectAsState()
    val speaker = rememberSpeaker()
    var typed by rememberSaveable { mutableStateOf("") }
    var showCall by remember { mutableStateOf(false) }
    var reportText by remember { mutableStateOf<String?>(null) }
    var emergencyShown by rememberSaveable { mutableStateOf(false) }
    var showEmergency by remember { mutableStateOf(false) }
    var typingMode by rememberSaveable { mutableStateOf(typing) }
    val haptic = LocalHapticFeedback.current
    var editing by remember { mutableStateOf<Slot?>(null) }
    val list = rememberLazyListState()

    // Natural voice (server-side Gemini Live): audio streams both ways, no on-device recogniser or TTS.
    val live by (session.naturalVoice ?: remember { kotlinx.coroutines.flow.MutableStateFlow(false) }).collectAsState()
    val liveLevel by (session.voiceLevel ?: remember { kotlinx.coroutines.flow.MutableStateFlow(0f) }).collectAsState()
    val liveMic by (session.micOn ?: remember { kotlinx.coroutines.flow.MutableStateFlow(false) }).collectAsState()
    val listening = if (live) liveMic else speechState is SpeechState.Listening
    val speaking by speaker.speaking.collectAsState()
    val speakerBusy by speaker.busy.collectAsState()
    // Hands-free conversation: after Sahayak finishes talking, the mic opens again by itself. Tapping the mic
    // while it listens pauses this; two silent turns in a row pause it too (so it doesn't listen forever).
    var handsFree by rememberSaveable { mutableStateOf(!typing) }
    var silentTurns by remember { mutableIntStateOf(0) }
    val askMic = rememberMicPermission { granted ->
        if (!granted) { handsFree = false; onMicDenied() }
        else if (live) session.setMicStreaming(true)
        else if (speech.isAvailable) speech.start(language.tag)
        else session.answerWithSample()
    }

    DisposableEffect(Unit) {
        // The microphone foreground service runs only while a spoken conversation is open.
        if (!typing) VoiceSessionService.start(context, topic.label)
        onDispose {
            VoiceSessionService.stop(context)
            speaker.stop()
        }
    }
    LaunchedEffect(Unit) { VoiceSessionService.stopRequests.collect { speech.cancel(); speaker.stop() } }
    LaunchedEffect(speechState) {
        when (val s = speechState) {
            is SpeechState.Final -> { silentTurns = 0; session.send(s.text); speech.reset() }
            is SpeechState.Failed -> {
                speech.reset()
                if (s.noMatch) { if (++silentTurns >= 2) handsFree = false } else session.answerWithSample()
            }
            else -> Unit
        }
    }
    // Turn-taking: listen whenever it's the user's turn (nobody speaking, no reply on its way).
    LaunchedEffect(handsFree, typingMode, live, speakerBusy, state.agentTyping, speechState, state.complete, state.connected, showEmergency) {
        if (!handsFree || typingMode || live || state.complete || !state.connected || showEmergency) return@LaunchedEffect
        if (speakerBusy || state.agentTyping || speechState !is SpeechState.Idle) return@LaunchedEffect
        if (!context.hasMic() || !speech.isAvailable) return@LaunchedEffect
        kotlinx.coroutines.delay(500) // a breath after Sahayak stops, so it never hears its own voice
        if (!speaker.busy.value && !state.agentTyping && speech.state.value is SpeechState.Idle) speech.start(language.tag)
    }
    // Natural voice (Gemini Live) is full duplex: keep the mic open for the whole conversation.
    // Also where a hard conversation was just handed to live voice: free the mic and the speaker for it.
    LaunchedEffect(live, typingMode) {
        if (live) { speech.cancel(); speaker.stop() }
        if (live && !typingMode && handsFree && context.hasMic()) session.setMicStreaming(true)
    }
    // 29 Safety stop: drop the audio, buzz, and show the inline notice the session added.
    LaunchedEffect(state.safetyStop) {
        if (state.safetyStop) {
            speech.cancel()
            speaker.stop()
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            session.dismissSafetyStop()
        }
    }
    // 26 Rail emergency: offer 139 once, before anything else.
    LaunchedEffect(state.urgentBanner) {
        if (state.topic == Topic.Rail && state.urgentBanner != null && !emergencyShown) {
            emergencyShown = true
            speech.cancel()
            showEmergency = true
        }
    }
    // Read new agent turns aloud; scroll to the newest item.
    var spokenCount by remember { mutableStateOf(-1) }
    LaunchedEffect(state.items.size, state.agentTyping, state.complete) {
        val agentTurns = state.items.filterIsInstance<ChatItem.Agent>()
        if (!live && spokenCount >= 0 && agentTurns.size > spokenCount && settings?.readAloud != false) {
            val text = agentTurns.last().text.let { t ->
                // "Read numbers digit by digit" (38): PNR/UTR are spoken one digit at a time.
                if (settings?.readDigits != false) t.replace(Regex("\\d{4,}")) { m -> m.value.toList().joinToString(" ") } else t
            }
            speaker.speak(text, language.tag, settings?.speechRate ?: 1f, male = settings?.voiceGender == VoiceGender.Male)
        }
        spokenCount = agentTurns.size
        val count = list.layoutInfo.totalItemsCount
        if (count > 0) list.animateScrollToItem(count - 1)
    }

    BsScreen(
        scrollable = false,
        contentPadding = PaddingValues(0.dp),
        spacing = 0.dp,
        topBar = {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BsIconButton(BsIcon.ChevronLeft, onClick = onBack, contentDescription = "Back")
                LogoAppIcon(size = 40.dp)
                Column(Modifier.weight(1f)) {
                    Text("Sahayak", style = BsType.Subheading, color = BsColors.TextPrimary)
                    Text(
                        when {
                            !state.connected -> "Reconnecting…"
                            typingMode -> "Typing"
                            else -> language.speaking()
                        },
                        style = BsType.Caption,
                        color = if (state.connected && !typingMode) BsColors.Green else BsColors.TextMuted,
                    )
                }
                BsIconButton(BsIcon.X, onClick = { Sessions.end(); onClose() }, contentDescription = "End conversation")
            }
        },
        footer = {
            // Voice mode: the glass bubble ripples with Sahayak's voice and with the user's microphone.
            val pulse by speaker.pulse.collectAsState()
            val cloudLevel by speaker.level.collectAsState()
            val ttsLevel = rememberVoiceLevel(pulse, speaking && cloudLevel == 0f)
            val voiceLevel = if (live) liveLevel else maxOf(ttsLevel, cloudLevel)
            AnimatedVisibility(
                visible = !typingMode && (live || speaking || listening || state.agentTyping),
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                Box(Modifier.fillMaxWidth().padding(top = 4.dp), contentAlignment = Alignment.Center) {
                    GlassBubble(
                        size = 132.dp,
                        speakLevel = voiceLevel,
                        listenLevel = if (listening) (speechState as? SpeechState.Listening)?.level ?: 0.25f else 0f,
                        thinking = state.agentTyping,
                        // Tap the bubble to interrupt Sahayak; with hands-free on, the mic opens right after.
                        modifier = Modifier.pressable(haptic = true) {
                            if (live) session.setMicStreaming(!liveMic) else { handsFree = true; silentTurns = 0; speaker.stop() }
                        },
                    )
                }
            }
            InputBar(
                value = typed,
                onValueChange = {
                    typed = it
                    // Typing means the user wants to write: pause the hands-free mic until they tap it again.
                    if (it.isNotEmpty() && handsFree && !live) { handsFree = false; speech.cancel() }
                },
                editable = true,
                autoFocus = typingMode,
                placeholder = when {
                    typingMode -> "Type here…"
                    !handsFree && !live -> "Mic paused · tap the mic to talk"
                    else -> "Bolo ya likho…"
                },
                listening = listening,
                level = (speechState as? SpeechState.Listening)?.level ?: 1f,
                onMicClick = {
                    typingMode = false
                    speaker.stop()
                    if (live) { handsFree = !liveMic; if (liveMic) session.setMicStreaming(false) else askMic() }
                    else if (listening) speech.stop() // "I'm done": send what was heard; the mic reopens after the reply
                    else if (context.hasMic() && speech.isAvailable) { handsFree = true; silentTurns = 0; askMic() }
                    else if (context.hasMic() && !speech.isAvailable) session.answerWithSample() else askMic()
                },
                onSend = { text ->
                    session.send(text)
                    typed = ""
                },
            )
        },
    ) {
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            state.urgentBanner?.let { banner ->
                item(key = "urgent") {
                    UrgentBanner(banner, state.topic, Modifier.animateItem()) { if (state.topic == Topic.Rail) showEmergency = true else showCall = true }
                }
            }
            val lastAgent = state.items.lastOrNull { it is ChatItem.Agent }?.id
            items(state.items, key = { it.id }) { item ->
                Box(Modifier.animateItem().enterAnimation(0, distance = 24f)) {
                    when (item) {
                        is ChatItem.Agent -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Box(Modifier.pointerInput(item.id) { detectTapGestures(onLongPress = { reportText = item.text }) }) {
                                ChatBubble(item.text, BubbleFrom.Agent)
                            }
                            if (item.id == lastAgent) {
                                Row(
                                    Modifier
                                        .padding(start = 6.dp)
                                        .pressable(haptic = false) { reportText = item.text }
                                        .semantics { contentDescription = "Report this answer" },
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    BsIconImage(BsIcon.Flag, tint = BsColors.TextMuted, size = 12.dp)
                                    Text("Report", style = BsType.Micro, color = BsColors.TextMuted)
                                }
                            }
                        }
                        is ChatItem.User -> ChatBubble(item.text, BubbleFrom.User)
                        is ChatItem.Tool -> {
                            val (icon, tone) = toolLook(item.tool, state.topic)
                            ToolCard(
                                tool = item.tool,
                                action = item.action,
                                status = when (item.state) { ToolState.Running -> ToolStatus.Running; ToolState.Done -> ToolStatus.Done; ToolState.NeedsYou -> ToolStatus.NeedsYou },
                                icon = icon,
                                tone = tone,
                                onClick = if (item.state == ToolState.NeedsYou) ({ speaker.stop(); onReview(state.topic) }) else null,
                            )
                        }
                        is ChatItem.Photos -> ChatBubble("${item.count} photos added", BubbleFrom.User)
                        is ChatItem.Safety -> SafetyNotice(item.title, item.text)
                        is ChatItem.Draft -> DraftCard(item, onAction = { speaker.stop() })
                    }
                }
            }
            if (state.agentTyping) {
                item(key = "typing") { ChatBubble("", BubbleFrom.Agent, Modifier.animateItem()) { TypingDots() } }
            }
            if (state.slots.any { it.status != SlotStatus.Pending }) {
                item(key = "details") {
                    DetailsCard(state, Modifier.animateItem(), onPhotos = onPhotos) { editing = it }
                }
            }
            if (state.complete) {
                item(key = "done") {
                    Column(Modifier.animateItem().enterAnimation(0), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        BsButton(
                            when (state.topic) { Topic.Crop -> "Add photos and finish"; Topic.Rail -> "Review the 139 SMS"; else -> "Check your complaint" },
                            icon = BsIcon.Check,
                            onClick = { speaker.stop(); onReview(state.topic) },
                        )
                    }
                }
            }
        }
    }

    if (showCall) CallConfirmSheet(callFor(state), onDismiss = { showCall = false }, onCalled = { Notifications.callInProgress(context, callFor(state).number) })
    if (showEmergency) RailEmergencySheet(state, onDismiss = { showEmergency = false })
    reportText?.let { ReportAnswerSheet(it, onDismiss = { reportText = null }) }
    editing?.let { slot ->
        var value by remember(slot.key) { mutableStateOf(slot.value) }
        BsBottomSheet(onDismiss = { editing = null }) {
            Text("Fix ${slot.label.lowercase()}", style = BsType.Heading, color = BsColors.TextPrimary, modifier = Modifier.fillMaxWidth())
            BsTextField(slot.label, value, { value = it }, singleLine = false)
            BsButton("Save", onClick = { session.editSlot(slot.key, value.trim()); editing = null }, enabled = value.isNotBlank())
        }
    }
}

/** Icon and tone for a tool card, from its "TOOL · NAME" label. */
fun toolLook(tool: String, topic: Topic): Pair<BsIcon, Tone> {
    val t = tool.uppercase()
    return when {
        "REMINDER" in t -> BsIcon.Bell to Tone.Yellow
        "SMS" in t -> BsIcon.Message to Tone.Blue
        "SAFETY" in t -> BsIcon.Lock to Tone.Green
        "COMPLAINT" in t -> BsIcon.File to Tone.Blue
        "PNR" in t || "RAIL" in t -> BsIcon.Train to Tone.Blue
        "PMFBY" in t || "CROP" in t -> BsIcon.Sprout to Tone.Green
        else -> topic.icon to topic.tone
    }
}

/** 29 "I stopped you" card. */
@Composable
fun SafetyNotice(title: String, text: String, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .background(BsColors.RedBg, BsRadius.Md)
            .border(BorderStroke(1.dp, BsColors.Red.copy(alpha = 0.55f)), BsRadius.Md)
            .padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        BsIconImage(BsIcon.Shield, tint = BsColors.Red, size = 18.dp)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = BsType.Label, color = BsColors.Red)
            Text(text, style = BsType.Caption, color = BsColors.TextPrimary)
        }
    }
}

/** 26 Rail emergency 139 — call first, the SMS can wait. */
@Composable
fun RailEmergencySheet(state: SessionState, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val slot = { key: String -> state.slots.firstOrNull { it.key == key && it.status == SlotStatus.Filled }?.value }
    val trainLine = listOfNotNull(
        slot("train")?.substringBefore(" ·")?.let { "Train $it" },
        slot("coach")?.let { c -> "Coach ${c.substringBefore(" ·")}" + (c.substringAfter("· ", "").takeIf { it.isNotBlank() }?.let { " · Berth $it" } ?: "") },
    ).joinToString(" · ").ifBlank { "Train number and coach" }
    BsBottomSheet(onDismiss = onDismiss) {
        IconTile(BsIcon.Alert, Tone.Red, size = 52.dp, iconSize = 26.dp, shape = BsRadius.Md, modifier = Modifier.pulse(min = 0.96f, max = 1.06f))
        Text("Medical emergency? Call 139 now", style = BsType.Title, color = BsColors.TextPrimary, textAlign = TextAlign.Center)
        Text(
            "A call is the fastest way to get help on the train. I will keep your train details on screen while you talk.",
            style = BsType.BodyRegular, color = BsColors.TextSecondary, textAlign = TextAlign.Center,
        )
        Column(
            Modifier.fillMaxWidth().background(BsColors.SurfaceSunken, BsRadius.Md).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Tell them", style = BsType.Label, color = BsColors.TextPrimary)
            CheckLine(trainLine)
            CheckLine(slot("pnr")?.let { "PNR $it" } ?: "PNR from your ticket SMS")
            CheckLine("What happened, and how the person is now")
        }
        BsButton("Call 139", type = ButtonType.Danger, icon = BsIcon.Phone, modifier = Modifier.fillMaxWidth(), onClick = {
            Intents.dial(context, "139")
            com.bolosahayak.app.feature.common.RecentCalls.record("139")
            Notifications.callInProgress(context, "139")
            onDismiss()
        })
        BsButton("Call 112 instead", type = ButtonType.Secondary, icon = BsIcon.Phone, modifier = Modifier.fillMaxWidth(), onClick = {
            Intents.dial(context, "112")
            onDismiss()
        })
    }
}

@Composable
fun UrgentBanner(text: String, topic: Topic, modifier: Modifier = Modifier, onCall: () -> Unit) {
    val (bg, fg) = if (topic == Topic.Crop) BsColors.YellowBg to BsColors.Yellow else BsColors.RedBg to BsColors.Red
    Row(
        modifier.fillMaxWidth().background(bg, BsRadius.Md).padding(start = 14.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        BsIconImage(if (topic == Topic.Crop) BsIcon.Clock else BsIcon.Alert, tint = fg, size = 20.dp)
        Text(text, style = BsType.Caption, color = BsColors.TextPrimary, modifier = Modifier.weight(1f))
        Box(
            Modifier
                .background(fg, BsRadius.Pill)
                .pressable(onClickLabel = "Call helpline", onClick = onCall)
                .padding(horizontal = 14.dp, vertical = 8.dp),
        ) {
            Text("Call", style = BsType.Label, color = Color.White)
        }
    }
}

@Composable
private fun DetailsCard(state: SessionState, modifier: Modifier = Modifier, onPhotos: () -> Unit, onEdit: (Slot) -> Unit) {
    val visible = state.slots.filter { it.status != SlotStatus.Pending }
    Column(
        modifier.fillMaxWidth().panelShadow(BsRadius.Lg).background(BsColors.SurfaceCard, BsRadius.Lg).padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Details so far", style = BsType.Label, color = BsColors.TextPrimary, modifier = Modifier.weight(1f))
            val step = state.filledCount + (if (state.activeSlot != null) 1 else 0)
            val allDone = state.complete && state.filledCount == state.slots.size
            StatusPill(if (allDone) "All ${state.slots.size} done" else "$step of ${state.slots.size}", if (allDone) Tone.Green else Tone.Orange)
        }
        visible.forEach { slot ->
            AnimatedVisibility(true, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                SlotRow(
                    label = slot.label,
                    value = slot.value,
                    state = when (slot.status) { SlotStatus.Filled -> SlotState.Filled; SlotStatus.Active -> SlotState.Active; SlotStatus.Pending -> SlotState.Pending },
                    onClick = when {
                        slot.key == "photos" -> onPhotos
                        slot.status == SlotStatus.Filled -> ({ onEdit(slot) })
                        else -> null
                    },
                )
            }
        }
    }
}
