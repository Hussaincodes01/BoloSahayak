package com.bolosahayak.app.feature.assistant

import com.bolosahayak.app.core.designsystem.components.GlassBubble
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.bolosahayak.app.core.designsystem.components.ActionRow
import com.bolosahayak.app.core.designsystem.components.BsBottomSheet
import com.bolosahayak.app.core.designsystem.components.BsChip
import com.bolosahayak.app.core.designsystem.components.BsIcon
import com.bolosahayak.app.core.designsystem.components.BsIconButton
import com.bolosahayak.app.core.designsystem.components.BsIconImage
import com.bolosahayak.app.core.designsystem.components.BsScreen
import com.bolosahayak.app.core.designsystem.components.StatusPill
import com.bolosahayak.app.core.designsystem.components.Waveform
import com.bolosahayak.app.core.designsystem.components.enterAnimation
import com.bolosahayak.app.core.designsystem.components.pressable
import com.bolosahayak.app.core.designsystem.theme.BsColors
import com.bolosahayak.app.core.designsystem.theme.BsRadius
import com.bolosahayak.app.core.designsystem.theme.BsType
import com.bolosahayak.app.core.designsystem.theme.Tone
import com.bolosahayak.app.core.designsystem.theme.brandShadow
import com.bolosahayak.app.core.designsystem.theme.panelShadow
import com.bolosahayak.app.core.nlu.RuleNlu
import com.bolosahayak.app.data.device.SpeechState
import com.bolosahayak.app.data.device.VoiceSessionService
import com.bolosahayak.app.data.model.Language
import com.bolosahayak.app.data.model.Topic
import com.bolosahayak.app.di.ServiceLocator
import com.bolosahayak.app.feature.common.hasMic
import com.bolosahayak.app.feature.common.pickingLabel
import com.bolosahayak.app.feature.common.rememberSpeechController
import com.bolosahayak.app.feature.common.tone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Demo lines used when the phone has no speech recogniser (or in emulators). */
private fun demoLine(topic: Topic?): String = when (topic) {
    Topic.Crop -> "Kal shaam ole gire, mere gehun ki fasal bichh gayi."
    Topic.Rail -> "Coach B2 mein subah se paani nahi aa raha."
    else -> "Kal raat mere account se paanch hazaar rupaye kat gaye, kisi ne KYC update ka link bheja tha…"
}

/**
 * 06 Listening. Uses Android's on-device recogniser for live partial transcripts; when the user stops
 * (or goes quiet) the rule NLU routes to the right specialist. Falls back to a typed-out demo line
 * when no recogniser is available.
 */
@Composable
fun ListeningScreen(
    topicHint: Topic?,
    onClose: () -> Unit,
    onKeyboard: () -> Unit,
    onHeard: (Topic, String) -> Unit,
    onSecret: (String) -> Unit,
    onError: (String) -> Unit,
    onMicDenied: () -> Unit,
) {
    val context = LocalContext.current
    val settings by ServiceLocator.settings.settings.collectAsState(initial = null)
    val language = settings?.language ?: Language.Hindi
    val speech = rememberSpeechController()
    val state by speech.state.collectAsState()
    val scope = rememberCoroutineScope { Dispatchers.Main.immediate }
    var demoText by remember { mutableStateOf("") }
    var demoMode by remember { mutableStateOf(false) }
    var readAloud by remember(settings?.readAloud) { mutableStateOf(settings?.readAloud ?: true) }
    var chooseTopic by remember { mutableStateOf<String?>(null) }
    var languageSheet by remember { mutableStateOf(false) }
    var finished by remember { mutableStateOf(false) }

    fun finish(text: String) {
        if (finished) return
        finished = true
        speech.cancel()
        when {
            RuleNlu.containsSecret(text) -> onSecret(text)
            else -> {
                val t = topicHint ?: RuleNlu.route(text)
                if (t == Topic.General) {
                    finished = false
                    chooseTopic = text
                } else onHeard(t, text)
            }
        }
    }

    LaunchedEffect(settings != null) {
        if (settings == null) return@LaunchedEffect
        if (!context.hasMic()) {
            onMicDenied()
            return@LaunchedEffect
        }
        VoiceSessionService.start(context, topicHint?.label ?: "Talking to Sahayak")
        if (speech.isAvailable) {
            speech.start(language.tag)
        } else {
            demoMode = true
            val line = demoLine(topicHint)
            delay(600)
            for (i in line.indices step 3) {
                demoText = line.take(i + 3)
                delay(45)
            }
        }
    }
    DisposableEffect(Unit) { onDispose { VoiceSessionService.stop(context) } }
    LaunchedEffect(Unit) { VoiceSessionService.stopRequests.collect { speech.cancel(); onClose() } }

    LaunchedEffect(state) {
        when (val s = state) {
            is SpeechState.Final -> finish(s.text)
            is SpeechState.Failed -> if (!finished) {
                finished = true
                onError(if (s.noMatch) "noMatch" else "engine")
            }
            else -> Unit
        }
    }

    val transcript = when (val s = state) {
        is SpeechState.Listening -> s.partial
        is SpeechState.Final -> s.text
        else -> demoText
    }.ifBlank { if (demoMode) demoText else "" }
    val level = (state as? SpeechState.Listening)?.level ?: if (demoMode) 0.8f else 0.3f
    val routed = if (transcript.length > 8) (topicHint ?: RuleNlu.route(transcript)) else null

    BsScreen(
        scrollable = false,
        horizontalAlignment = Alignment.CenterHorizontally,
        contentPadding = PaddingValues(horizontal = 16.dp),
        topBar = {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                BsIconButton(BsIcon.X, onClick = { speech.cancel(); onClose() }, contentDescription = "Close")
                Spacer(Modifier.weight(1f))
                BsChip(language.english.substringBefore(" +"), onClick = { languageSheet = true })
            }
        },
    ) {
        Spacer(Modifier.weight(0.6f))
        GlassBubble(size = 240.dp, listenLevel = level)
        Spacer(Modifier.height(20.dp))
        Text("Main sun raha hoon…", style = BsType.Title, color = BsColors.TextPrimary, textAlign = TextAlign.Center, modifier = Modifier.enterAnimation(1))
        Text(
            "I'm listening. Speak naturally, take your time.",
            style = BsType.BodyRegular,
            color = BsColors.TextSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.enterAnimation(2),
        )
        Spacer(Modifier.height(4.dp))
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 96.dp)
                .panelShadow(BsRadius.Lg)
                .background(BsColors.SurfaceCard, BsRadius.Lg)
                .padding(16.dp)
                .enterAnimation(3),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(if (demoMode) "Live transcript · demo" else "Live transcript", style = BsType.Caption, color = BsColors.TextMuted)
            AnimatedContent(transcript.isBlank(), transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "transcript") { empty ->
                Text(
                    if (empty) "Bolna shuru kariye…" else "\"$transcript\"",
                    style = BsType.Subheading.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium),
                    color = if (empty) BsColors.TextMuted else BsColors.TextPrimary,
                )
            }
        }
        Box(Modifier.height(32.dp), contentAlignment = Alignment.Center) {
            if (routed != null) StatusPill(routed.pickingLabel, routed.tone)
        }
        Waveform(level = level)
        Spacer(Modifier.weight(1f))
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            BsIconButton(BsIcon.Keyboard, onClick = { speech.cancel(); onKeyboard() }, contentDescription = "Type instead")
            Box(
                Modifier
                    .size(72.dp)
                    .brandShadow(BsRadius.Pill)
                    .background(BsColors.BrandPrimary, BsRadius.Pill)
                    .pressable(onClickLabel = "Stop and continue") {
                        if (demoMode || state !is SpeechState.Listening) finish(transcript.ifBlank { demoLine(topicHint) })
                        else if ((state as SpeechState.Listening).partial.isBlank()) { speech.cancel(); onError("noMatch") } else speech.stop()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(20.dp).background(Color.White, androidx.compose.foundation.shape.RoundedCornerShape(5.dp)))
            }
            BsIconButton(
                BsIcon.Volume,
                onClick = {
                    readAloud = !readAloud
                    scope.launch { ServiceLocator.settings.setReadAloud(readAloud) }
                },
                contentDescription = if (readAloud) "Replies are read aloud. Tap to mute" else "Replies muted. Tap to read aloud",
                tint = if (readAloud) BsColors.TextPrimary else BsColors.TextMuted,
            )
        }
    }

    chooseTopic?.let { heard ->
        BsBottomSheet(onDismiss = { chooseTopic = null; onClose() }) {
            Text("Which one is it?", style = BsType.Heading, color = BsColors.TextPrimary, modifier = Modifier.fillMaxWidth())
            Text("\"$heard\"", style = BsType.Caption, color = BsColors.TextSecondary, modifier = Modifier.fillMaxWidth())
            ActionRow(BsIcon.Shield, Tone.Red, "Money lost to fraud", "I call 1930 and fill the complaint", { chooseTopic = null; onHeard(Topic.Fraud, heard) })
            ActionRow(BsIcon.Sprout, Tone.Green, "Crop damaged", "I start your 72-hour claim", { chooseTopic = null; onHeard(Topic.Crop, heard) })
            ActionRow(BsIcon.Train, Tone.Blue, "Problem on a train", "I write the 139 SMS for you", { chooseTopic = null; onHeard(Topic.Rail, heard) })
        }
    }
    if (languageSheet) {
        LanguageSheet(current = language, onDismiss = { languageSheet = false }) { l ->
            languageSheet = false
            scope.launch {
                ServiceLocator.settings.setLanguage(l)
                if (!demoMode) speech.start(l.tag)
            }
        }
    }
}

@Composable
fun LanguageSheet(current: Language, onDismiss: () -> Unit, onPick: (Language) -> Unit) {
    BsBottomSheet(onDismiss = onDismiss) {
        Text("Speak in", style = BsType.Heading, color = BsColors.TextPrimary, modifier = Modifier.fillMaxWidth())
        Language.entries.forEach { l ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(if (l == current) BsColors.BrandSoft else Color.Transparent, BsRadius.Md)
                    .pressable(pressedScale = 0.98f) { onPick(l) }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(l.native, style = BsType.Subheading, color = BsColors.TextPrimary, modifier = Modifier.weight(1f))
                Text(l.english, style = BsType.Caption, color = BsColors.TextSecondary)
                if (l == current) {
                    Spacer(Modifier.size(10.dp))
                    BsIconImage(BsIcon.Check, tint = BsColors.BrandPrimary, size = 18.dp)
                }
            }
        }
    }
}
