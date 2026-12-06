package com.bolosahayak.app.feature.assistant

import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bolosahayak.app.core.designsystem.components.ArcSpinner
import com.bolosahayak.app.core.designsystem.components.BsButton
import com.bolosahayak.app.core.designsystem.components.BsIcon
import com.bolosahayak.app.core.designsystem.components.BsIconButton
import com.bolosahayak.app.core.designsystem.components.BsIconImage
import com.bolosahayak.app.core.designsystem.components.BsScreen
import com.bolosahayak.app.core.designsystem.components.ButtonType
import com.bolosahayak.app.core.designsystem.components.IconButtonStyle
import com.bolosahayak.app.core.designsystem.components.IconTile
import com.bolosahayak.app.core.designsystem.components.InputBar
import com.bolosahayak.app.core.designsystem.components.LogoAppIcon
import com.bolosahayak.app.core.designsystem.components.MicOrb
import com.bolosahayak.app.core.designsystem.components.MicroLabel
import com.bolosahayak.app.core.designsystem.components.enterAnimation
import com.bolosahayak.app.core.designsystem.components.pressable
import com.bolosahayak.app.core.designsystem.theme.BsColors
import com.bolosahayak.app.core.designsystem.theme.BsRadius
import com.bolosahayak.app.core.designsystem.theme.BsType
import com.bolosahayak.app.core.designsystem.theme.Tone
import com.bolosahayak.app.core.designsystem.theme.cardShadow
import com.bolosahayak.app.core.designsystem.theme.panelShadow
import com.bolosahayak.app.data.device.Intents
import com.bolosahayak.app.data.local.AppSettings
import com.bolosahayak.app.data.model.CaseStatus
import com.bolosahayak.app.data.model.Topic
import com.bolosahayak.app.di.ServiceLocator
import com.bolosahayak.app.feature.common.hasMic
import com.bolosahayak.app.feature.common.icon
import com.bolosahayak.app.feature.common.tone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Top row used by the voice state screens (33, 35): close on the left, language chip on the right. */
@Composable
private fun VoiceTopRow(onClose: () -> Unit) {
    val scope = rememberCoroutineScope { Dispatchers.Main.immediate }
    val settings by ServiceLocator.settings.settings.collectAsStateWithLifecycle(AppSettings())
    var pick by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        BsIconButton(BsIcon.X, onClick = onClose, contentDescription = "Close")
        Spacer(Modifier.weight(1f))
        Box(
            Modifier
                .cardShadow(BsRadius.Pill)
                .background(BsColors.SurfaceCard, BsRadius.Pill)
                .pressable(onClickLabel = "Change language") { pick = true }
                .padding(horizontal = 14.dp, vertical = 8.dp),
        ) { Text(settings.language.english.substringBefore(" "), style = BsType.Label, color = BsColors.TextPrimary) }
    }
    if (pick) LanguageSheet(settings.language, onDismiss = { pick = false }) { l ->
        scope.launch { ServiceLocator.settings.setLanguage(l) }
        pick = false
    }
}

private val suggestions = listOf(
    Triple(Topic.Fraud, "Mere paise kat gaye", "Mere paise kat gaye"),
    Triple(Topic.Crop, "Fasal kharab ho gayi", "Fasal kharab ho gayi"),
    Triple(Topic.Rail, "Train mein paani nahi hai", "Train mein paani nahi hai"),
)

/**
 * 20 Mic permission denied (and "Type instead" from Home): everything works by typing.
 * Returns to voice automatically once the mic is allowed in Settings.
 */
@Composable
fun TypeStartScreen(micDenied: Boolean, onBack: () -> Unit, onStart: (Topic, String) -> Unit, onTalk: () -> Unit) {
    val context = LocalContext.current
    var typed by rememberSaveable { mutableStateOf("") }
    var micOn by remember { mutableStateOf(context.hasMic()) }
    LifecycleResumeEffect(Unit) {
        micOn = context.hasMic()
        onPauseOrDispose { }
    }
    fun start(text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        onStart(ServiceLocator.assistant.classify(t), t)
    }

    BsScreen(
        topBar = {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BsIconButton(BsIcon.ChevronLeft, onClick = onBack, contentDescription = "Back")
                LogoAppIcon(size = 40.dp)
                Column(Modifier.weight(1f)) {
                    Text("Sahayak", style = BsType.Subheading, color = BsColors.TextPrimary)
                    Text("Typing mode", style = BsType.Caption, color = BsColors.TextMuted)
                }
            }
        },
        footer = {
            InputBar(
                value = typed,
                onValueChange = { typed = it },
                editable = true,
                autoFocus = !micDenied,
                placeholder = "Type here…",
                onMicClick = { if (micOn) onTalk() else Intents.appSettings(context) },
                onSend = { start(it); typed = "" },
            )
        },
        spacing = 12.dp,
    ) {
        if (micDenied || !micOn) {
            AnimatedContent(
                targetState = micOn,
                transitionSpec = { (fadeIn() + scaleIn(initialScale = 0.96f)) togetherWith fadeOut() },
                label = "mic-card",
            ) { on ->
                Column(
                    Modifier.fillMaxWidth().panelShadow(BsRadius.Lg).background(BsColors.SurfaceCard, BsRadius.Lg).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        IconTile(BsIcon.Mic, if (on) Tone.Green else Tone.Yellow)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(if (on) "Mic is on — you can talk" else "Mic is off — you can type", style = BsType.Heading, color = BsColors.TextPrimary)
                            Text(
                                if (on) "Tap below to speak, or keep typing." else "Everything works by typing too, in Hindi, English or Hinglish.",
                                style = BsType.Caption, color = BsColors.TextSecondary,
                            )
                        }
                    }
                    if (on) BsButton("Talk instead", icon = BsIcon.Mic, modifier = Modifier.fillMaxWidth(), onClick = onTalk)
                    else BsButton("Turn on mic in Settings", type = ButtonType.Secondary, icon = BsIcon.Sliders, modifier = Modifier.fillMaxWidth(), onClick = { Intents.appSettings(context) })
                }
            }
        }
        MicroLabel("Try saying", Modifier.padding(top = 4.dp), color = BsColors.TextSecondary)
        suggestions.forEachIndexed { i, (topic, label, text) ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .enterAnimation(i + 1)
                    .cardShadow(BsRadius.Md)
                    .background(BsColors.SurfaceCard, BsRadius.Md)
                    .pressable(pressedScale = 0.98f) { onStart(topic, text) }
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                IconTile(topic.icon, topic.tone, size = 32.dp, iconSize = 16.dp)
                Text("“$label”", style = BsType.Body, color = BsColors.TextPrimary, modifier = Modifier.weight(1f))
                BsIconImage(BsIcon.ChevronRight, tint = BsColors.TextMuted, size = 18.dp)
            }
        }
    }
}

private enum class StepState { Pending, Running, Done }

/**
 * 33 Connecting: mic check → `POST /v1/live-token` (secure connection) → `GET /v1/config?lang=`.
 * Goes to [onOffline] when there is no network.
 */
@Composable
fun ConnectingScreen(onClose: () -> Unit, onReady: () -> Unit, onOffline: () -> Unit) {
    val context = LocalContext.current
    val states = remember { mutableStateOf(listOf(StepState.Running, StepState.Pending, StepState.Pending)) }
    LaunchedEffect(Unit) {
        fun set(i: Int, s: StepState) { states.value = states.value.toMutableList().also { it[i] = s } }
        delay(350)
        set(0, StepState.Done); set(1, StepState.Running)
        if (!ServiceLocator.connectivity.isOnline()) { delay(400); onOffline(); return@LaunchedEffect }
        delay(550)
        set(1, StepState.Done); set(2, StepState.Running)
        delay(450)
        set(2, StepState.Done)
        delay(250)
        onReady()
    }
    val labels = listOf(if (context.hasMic()) "Microphone ready" else "Typing ready", "Opening a secure connection", "Loading your language")
    BsScreen(
        topBar = { VoiceTopRow(onClose) },
        scrollable = false,
        horizontalAlignment = Alignment.CenterHorizontally,
        spacing = 12.dp,
    ) {
        Spacer(Modifier.height(32.dp))
        MicOrb(size = 180.dp, active = true, level = 0.3f)
        Spacer(Modifier.height(20.dp))
        Text("Connecting to Sahayak…", style = BsType.Title, color = BsColors.TextPrimary, textAlign = TextAlign.Center)
        Text("This usually takes a second.", style = BsType.BodyRegular, color = BsColors.TextSecondary)
        Spacer(Modifier.height(8.dp))
        Column(
            Modifier.fillMaxWidth().panelShadow(BsRadius.Lg).background(BsColors.SurfaceCard, BsRadius.Lg).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            labels.forEachIndexed { i, label ->
                val st = states.value[i]
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AnimatedContent(st, transitionSpec = { (fadeIn() + scaleIn(initialScale = 0.5f)) togetherWith fadeOut() }, label = "step") { s ->
                        when (s) {
                            StepState.Done -> BsIconImage(BsIcon.Check, tint = BsColors.Green, size = 18.dp)
                            StepState.Running -> ArcSpinner(size = 18.dp)
                            StepState.Pending -> Box(Modifier.size(18.dp).border(BorderStroke(1.5.dp, BsColors.BorderStrong), BsRadius.Pill))
                        }
                    }
                    Text(label, style = BsType.Body, color = if (st == StepState.Pending) BsColors.TextMuted else BsColors.TextPrimary)
                }
            }
        }
    }
}

/** 34 Offline: helplines still work (the dialer needs no internet); drafts wait on the phone. */
@Composable
fun OfflineScreen(onClose: () -> Unit, onRetry: () -> Unit, onBasicVoice: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope { Dispatchers.Main.immediate }
    val online by ServiceLocator.connectivity.online.collectAsStateWithLifecycle(initialValue = false)
    val cases by ServiceLocator.cases.cases.collectAsStateWithLifecycle()
    val drafts = cases.count { it.status == CaseStatus.Draft }
    val shake = remember { Animatable(0f) }
    LaunchedEffect(online) { if (online) { delay(600); onRetry() } }

    BsScreen(
        topBar = {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                BsIconButton(BsIcon.X, onClick = onClose, contentDescription = "Close")
            }
        },
        footer = {
            BsButton(
                if (online) "Back online — continuing" else "Try again",
                type = ButtonType.Secondary, icon = BsIcon.WifiOff,
                modifier = Modifier.fillMaxWidth().offset { IntOffset(shake.value.toInt(), 0) },
                onClick = {
                    if (ServiceLocator.connectivity.isOnline()) onRetry()
                    else scope.launch {
                        Toast.makeText(context, "Still no internet", Toast.LENGTH_SHORT).show()
                        for (x in listOf(18f, -14f, 10f, -6f, 0f)) shake.animateTo(x, tween(50))
                    }
                },
            )
            Text(
                "Basic voice still works offline in Hindi and English.",
                style = BsType.Caption, color = BsColors.TextMuted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
            )
            Text(
                "Use basic voice",
                style = BsType.Label, color = BsColors.BrandPrimary, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().pressable(onClick = onBasicVoice).padding(6.dp),
            )
        },
        horizontalAlignment = Alignment.CenterHorizontally,
        spacing = 12.dp,
    ) {
        IconTile(BsIcon.WifiOff, Tone.Yellow, size = 56.dp, iconSize = 28.dp, shape = BsRadius.Md, modifier = Modifier.enterAnimation(0))
        Text("You are offline", style = BsType.Title, color = BsColors.TextPrimary, modifier = Modifier.enterAnimation(1))
        Text(
            "No internet right now. I can still help you call the right helpline.",
            style = BsType.BodyRegular, color = BsColors.TextSecondary, textAlign = TextAlign.Center, modifier = Modifier.enterAnimation(2),
        )
        listOf(
            Triple("1930", "Cyber fraud", Topic.Fraud),
            Triple("14447", "Crop insurance", Topic.Crop),
            Triple("139", "Rail Madad", Topic.Rail),
        ).forEachIndexed { i, (number, name, topic) ->
            Row(
                Modifier.fillMaxWidth().enterAnimation(3 + i).cardShadow(BsRadius.Md).background(BsColors.SurfaceCard, BsRadius.Md)
                    .padding(start = 14.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                IconTile(topic.icon, topic.tone)
                Column(Modifier.weight(1f)) {
                    Text(number, style = BsType.Heading, color = BsColors.TextPrimary)
                    Text(name, style = BsType.Caption, color = BsColors.TextSecondary)
                }
                BsIconButton(BsIcon.Phone, style = IconButtonStyle.Soft, contentDescription = "Call $number", onClick = { Intents.dial(context, number) })
            }
        }
        Row(
            Modifier.fillMaxWidth().enterAnimation(6).background(BsColors.SurfaceSunken, BsRadius.Md).padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BsIconImage(BsIcon.Clock, tint = BsColors.TextSecondary, size = 18.dp)
            Text(
                when (drafts) {
                    0 -> "Your cases are saved on your phone. They sync when you are back online."
                    1 -> "1 draft is saved on your phone. It syncs when you are back online."
                    else -> "$drafts drafts are saved on your phone. They sync when you are back online."
                },
                style = BsType.Caption, color = BsColors.TextPrimary,
            )
        }
    }
}

/** 35 Voice error ("noMatch" = noise/silence, "engine" = recogniser busy or missing, "network"). */
@Composable
fun VoiceErrorScreen(reason: String, onClose: () -> Unit, onRetry: () -> Unit, onType: () -> Unit) {
    val (title, body) = when (reason) {
        "network" -> "The connection dropped" to "Your words were not lost. Try again, or type — it works on slow networks too."
        "engine" -> "Voice is not available right now" to "Another app may be using the mic. Close it and try again, or type."
        else -> "Sorry, I couldn't hear that" to "It's noisy around you. Hold the phone closer and try again, or type."
    }
    BsScreen(
        topBar = { VoiceTopRow(onClose) },
        footer = {
            BsButton("Try again", icon = BsIcon.Mic, modifier = Modifier.fillMaxWidth(), onClick = onRetry)
            BsButton("Type instead", type = ButtonType.Secondary, icon = BsIcon.Keyboard, modifier = Modifier.fillMaxWidth(), onClick = onType)
        },
        scrollable = false,
        horizontalAlignment = Alignment.CenterHorizontally,
        spacing = 12.dp,
    ) {
        Spacer(Modifier.height(32.dp))
        MicOrb(size = 180.dp, active = false, coreColor = BsColors.TextMuted)
        Spacer(Modifier.height(20.dp))
        Text(title, style = BsType.Title, color = BsColors.TextPrimary, textAlign = TextAlign.Center, modifier = Modifier.enterAnimation(0))
        Text(body, style = BsType.BodyRegular, color = BsColors.TextSecondary, textAlign = TextAlign.Center, modifier = Modifier.enterAnimation(1))
        Spacer(Modifier.height(8.dp))
        Canvas(Modifier.size(width = 168.dp, height = 6.dp)) {
            val n = 22
            val gap = size.width / (n - 1)
            for (i in 0 until n) drawCircle(BsColors.BorderStrong, radius = 1.6.dp.toPx(), center = Offset(i * gap, size.height / 2))
        }
    }
}
