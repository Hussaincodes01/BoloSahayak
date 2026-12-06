package com.bolosahayak.app.feature.onboarding

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bolosahayak.app.BuildConfig
import com.bolosahayak.app.core.designsystem.components.BsButton
import com.bolosahayak.app.core.designsystem.components.BsCard
import com.bolosahayak.app.core.designsystem.components.BsDivider
import com.bolosahayak.app.core.designsystem.components.BsIcon
import com.bolosahayak.app.core.designsystem.components.BsIconImage
import com.bolosahayak.app.core.designsystem.components.BsNote
import com.bolosahayak.app.core.designsystem.components.BsScreen
import com.bolosahayak.app.core.designsystem.components.BsTextField
import com.bolosahayak.app.core.designsystem.components.BsTopBar
import com.bolosahayak.app.core.designsystem.components.ButtonType
import com.bolosahayak.app.core.designsystem.components.HeadingBlock
import com.bolosahayak.app.core.designsystem.components.IconTile
import com.bolosahayak.app.core.designsystem.components.LogoAppIcon
import com.bolosahayak.app.core.designsystem.components.MicOrb
import com.bolosahayak.app.core.designsystem.components.OtpInput
import com.bolosahayak.app.core.designsystem.components.Waveform
import com.bolosahayak.app.core.designsystem.components.enterAnimation
import com.bolosahayak.app.core.designsystem.components.pressable
import com.bolosahayak.app.core.designsystem.theme.BsBrushes
import com.bolosahayak.app.core.designsystem.theme.BsColors
import com.bolosahayak.app.core.designsystem.theme.BsRadius
import com.bolosahayak.app.core.designsystem.theme.BsType
import com.bolosahayak.app.core.designsystem.theme.Tone
import com.bolosahayak.app.core.designsystem.theme.cardShadow
import com.bolosahayak.app.core.designsystem.theme.panelShadow
import com.bolosahayak.app.data.device.Speaker
import com.bolosahayak.app.data.model.Language
import com.bolosahayak.app.data.model.OtpTicket
import com.bolosahayak.app.di.ServiceLocator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/* ------------------------------------------------------------------ 00 Splash */

@Composable
fun SplashScreen(onFinished: () -> Unit) {
    val logoScale = remember { Animatable(0.6f) }
    val logoAlpha = remember { Animatable(0f) }
    val textAlpha = remember { Animatable(0f) }
    val glow = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        launch { logoAlpha.animateTo(1f, tween(380)) }
        launch { glow.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
        logoScale.animateTo(1f, com.bolosahayak.app.core.designsystem.components.BsMotion.bouncy())
        textAlpha.animateTo(1f, tween(360))
        delay(650)
        onFinished()
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(BsBrushes.SplashGradient)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars),
    ) {
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .size(150.dp)
                        .graphicsLayer { scaleX = 0.7f + glow.value * 0.3f; scaleY = scaleX; alpha = glow.value * 0.35f }
                        .background(Color.White, BsRadius.Pill),
                )
                LogoAppIcon(Modifier.scale(logoScale.value).alpha(logoAlpha.value), size = 96.dp)
            }
            Spacer(Modifier.height(20.dp))
            Column(Modifier.alpha(textAlpha.value).graphicsLayer { translationY = (1f - textAlpha.value) * 24f }, horizontalAlignment = Alignment.CenterHorizontally) {
                Text("BoloSahayak", style = BsType.Display, color = Color.White)
                Spacer(Modifier.height(6.dp))
                Text("Bolo, hum sambhal lenge.", style = BsType.Subheading, color = Color.White.copy(alpha = 0.9f))
            }
        }
        Row(
            Modifier.align(Alignment.BottomCenter).padding(bottom = 28.dp).alpha(textAlpha.value),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            BsIconImage(BsIcon.Shield, tint = Color.White.copy(alpha = 0.85f), size = 14.dp)
            Text("Not a government app · Made for Bharat", style = BsType.Caption, color = Color.White.copy(alpha = 0.85f))
        }
    }
}

/* ------------------------------------------------------------------ 01 Login */

@Composable
fun LoginScreen(
    onOtpSent: (OtpTicket) -> Unit,
    onSignedIn: () -> Unit,
    onOpenPrivacy: () -> Unit,
    vm: AuthViewModel = viewModel(),
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    BsScreen(
        contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 16.dp, end = 16.dp, top = 28.dp, bottom = 16.dp),
        footer = {
            val terms = buildAnnotatedString {
                append("By continuing you agree to our ")
                withLink(LinkAnnotation.Clickable("terms", TextLinkStyles(SpanStyle(color = BsColors.TextSecondary))) { onOpenPrivacy() }) { append("Terms") }
                append(" and ")
                withLink(LinkAnnotation.Clickable("privacy", TextLinkStyles(SpanStyle(color = BsColors.TextSecondary))) { onOpenPrivacy() }) { append("Privacy Policy") }
                append(". BoloSahayak is not affiliated with any government body.")
            }
            Text(terms, style = BsType.Caption, color = BsColors.TextMuted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        },
    ) {
        LogoAppIcon(Modifier.enterAnimation(0), size = 64.dp)
        Column(Modifier.enterAnimation(1), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("BoloSahayak", style = BsType.Display, color = BsColors.TextPrimary)
            Text("Bolo, hum sambhal lenge.", style = BsType.Heading, color = BsColors.BrandPrimary)
            Text("Your voice helper for scam help, crop claims and rail complaints.", style = BsType.BodyRegular, color = BsColors.TextSecondary)
        }
        BsCard(Modifier.enterAnimation(2), padding = androidx.compose.foundation.layout.PaddingValues(16.dp), spacing = 12.dp) {
            BsTextField(
                label = "Mobile number",
                value = ui.phoneDigits.let { if (it.length > 5) it.substring(0, 5) + " " + it.substring(5) else it },
                onValueChange = vm::onPhone,
                placeholder = "98765 43210",
                prefix = "+91",
                keyboardType = KeyboardType.Phone,
                imeAction = ImeAction.Done,
                onImeAction = { vm.requestOtp(onOtpSent) },
                error = ui.error.takeIf { ui.busy == AuthBusy.None && it != null && ui.phoneDigits.isNotEmpty() },
                showValidCheck = vm.phoneValid,
            )
            Text("We'll send a 6-digit code by SMS to confirm it's you.", style = BsType.Caption, color = BsColors.TextSecondary)
            BsButton("Get OTP", onClick = { vm.requestOtp(onOtpSent) }, loading = ui.busy == AuthBusy.Otp, enabled = ui.phoneDigits.isNotEmpty())
        }
        Row(Modifier.fillMaxWidth().enterAnimation(3), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BsDivider(Modifier.weight(1f))
            Text("or", style = BsType.Caption, color = BsColors.TextMuted)
            BsDivider(Modifier.weight(1f))
        }
        BsButton("Continue with Google", onClick = { vm.google(onSignedIn) }, type = ButtonType.Secondary, loading = ui.busy == AuthBusy.Google, modifier = Modifier.enterAnimation(4))
        BsButton("Skip, use without an account", onClick = { vm.guest(onSignedIn) }, type = ButtonType.Ghost, loading = ui.busy == AuthBusy.Guest, modifier = Modifier.enterAnimation(5))
        AnimatedVisibility(ui.error != null && ui.phoneDigits.isEmpty(), enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
            BsNote(background = BsColors.RedBg) { Text(ui.error.orEmpty(), style = BsType.Caption, color = BsColors.Red) }
        }
    }
}

/* ------------------------------------------------------------------ 02 Verify OTP */

@Composable
fun VerifyOtpScreen(
    ticket: OtpTicket,
    onBack: () -> Unit,
    onVerified: () -> Unit,
    vm: AuthViewModel = viewModel(),
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    var current by remember { mutableStateOf(ticket) }
    var secondsLeft by remember { mutableIntStateOf(ticket.resendAfterSeconds) }
    var autoReading by remember { mutableStateOf(BuildConfig.USE_FAKE_BACKEND) }

    LaunchedEffect(current) {
        secondsLeft = current.resendAfterSeconds
        while (secondsLeft > 0) {
            delay(1000)
            secondsLeft--
        }
    }
    // Demo of SMS auto-read (production: SMS User Consent / Retriever API, no READ_SMS permission).
    LaunchedEffect(Unit) {
        if (!autoReading) return@LaunchedEffect
        delay(1400)
        val demo = "482913"
        for (i in 1..demo.length) {
            if (ui.code.length >= i && ui.code != demo.take(ui.code.length)) break
            vm.onCode(demo.take(i))
            delay(160)
        }
        autoReading = false
    }

    BsScreen(
        topBar = { BsTopBar("Verify number", onBack = onBack) },
        footer = {
            BsButton("Verify and continue", onClick = { vm.verify(current, onVerified) }, loading = ui.busy == AuthBusy.Verify, enabled = ui.code.length == 6)
        },
    ) {
        Column(Modifier.enterAnimation(0), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Enter the 6-digit code", style = BsType.Title, color = BsColors.TextPrimary)
            val body = buildAnnotatedString {
                append("Sent by SMS to ${current.phone}. Wrong number? ")
                withLink(LinkAnnotation.Clickable("edit", TextLinkStyles(SpanStyle(color = BsColors.BrandPrimaryStrong))) { onBack() }) { append("Edit") }
            }
            Text(body, style = BsType.BodyRegular, color = BsColors.TextSecondary)
        }
        OtpInput(code = ui.code, onCodeChange = { autoReading = false; vm.onCode(it) }, error = ui.error != null, modifier = Modifier.enterAnimation(1))
        AnimatedVisibility(autoReading || ui.error != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (ui.error != null) {
                    BsIconImage(BsIcon.Alert, tint = BsColors.Red, size = 16.dp)
                    Text(ui.error.orEmpty(), style = BsType.Label, color = BsColors.Red)
                } else {
                    BsIconImage(BsIcon.Sparkle, tint = BsColors.BrandPrimary, size = 16.dp)
                    Text("Reading the code from SMS automatically…", style = BsType.Label, color = BsColors.BrandPrimaryStrong)
                }
            }
        }
        if (secondsLeft > 0) {
            Text("Resend code in 0:%02d".format(secondsLeft), style = BsType.Caption, color = BsColors.TextMuted)
        } else {
            Text(
                if (ui.busy == AuthBusy.Resend) "Sending…" else "Resend code",
                style = BsType.Label,
                color = BsColors.BrandPrimaryStrong,
                modifier = Modifier.pressable { vm.resend(current) { current = it } },
            )
        }
        BsNote(Modifier.enterAnimation(2)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BsIconImage(BsIcon.Lock, tint = BsColors.BrandPrimary, size = 18.dp)
                Text(
                    "This code is only for logging in to BoloSahayak. I will never ask for your bank OTP, PIN or CVV.",
                    style = BsType.Caption,
                    color = BsColors.TextPrimary,
                )
            }
        }
    }
}

/* ------------------------------------------------------------------ 03 Choose language */

@Composable
fun ChooseLanguageScreen(
    onBack: (() -> Unit)?,
    onContinue: () -> Unit,
    title: String = "Language",
) {
    val settings = ServiceLocator.settings
    val scope = rememberCoroutineScope { Dispatchers.Main.immediate }
    val saved by settings.settings.collectAsState(initial = null)
    var selected by remember { mutableStateOf<Language?>(null) }
    val lang = selected ?: saved?.language ?: Language.Hindi
    val context = LocalContext.current
    val speaker = remember { Speaker(context) }
    val speaking by speaker.speaking.collectAsState()
    DisposableEffect(Unit) { onDispose { speaker.shutdown() } }

    BsScreen(
        topBar = { BsTopBar(title, onBack = onBack) },
        footer = {
            BsButton("Continue", onClick = {
                scope.launch {
                    settings.setLanguage(lang)
                    onContinue()
                }
            })
        },
    ) {
        HeadingBlock("Kis bhasha mein baat karein?", "Pick the language I should speak. You can still mix Hindi and English.", Modifier.enterAnimation(0))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Language.entries.chunked(2).forEachIndexed { row, pair ->
                Row(Modifier.fillMaxWidth().enterAnimation(row + 1), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { l ->
                        LanguageCard(l, selected = l == lang, modifier = Modifier.weight(1f)) {
                            selected = l
                            speaker.stop()
                        }
                    }
                }
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .enterAnimation(6)
                .panelShadow(BsRadius.Pill)
                .background(BsColors.SurfaceCard, BsRadius.Pill)
                .pressable { if (speaking) speaker.stop() else speaker.speak(lang.sampleNative, lang.tag) }
                .padding(start = 10.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.size(40.dp).background(BsColors.BrandSoft, BsRadius.Pill), contentAlignment = Alignment.Center) {
                BsIconImage(if (speaking) BsIcon.Stop else BsIcon.Play, tint = BsColors.BrandPrimary, size = 20.dp)
            }
            Column(Modifier.weight(1f)) {
                Text("Hear the ${lang.english.substringBefore(" +")} voice", style = BsType.Label, color = BsColors.TextPrimary)
                Text("\"${lang.sampleRoman}\"", style = BsType.Caption, color = BsColors.TextSecondary)
            }
            Waveform(scale = 0.4f, animated = speaking, level = if (speaking) 1f else 0.6f)
        }
    }
}

@Composable
private fun LanguageCard(language: Language, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = BsRadius.Md
    val bg = if (selected) BsColors.BrandSoft else BsColors.SurfaceCard
    val border = if (selected) BsColors.BrandPrimary else BsColors.BorderSubtle
    Box(
        modifier
            .height(66.dp)
            .background(bg, shape)
            .border(if (selected) 1.5.dp else 1.dp, border, shape)
            .pressable(pressedScale = 0.97f, onClickLabel = language.english, onClick = onClick)
            .semantics { contentDescription = "${language.english}${if (selected) ", selected" else ""}" }
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Column(Modifier.align(Alignment.CenterStart), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(language.native, style = BsType.Heading, color = BsColors.TextPrimary, maxLines = 1)
            Text(language.english, style = BsType.Caption, color = BsColors.TextSecondary, maxLines = 1)
        }
        AnimatedVisibility(selected, modifier = Modifier.align(Alignment.TopEnd), enter = fadeIn() + androidx.compose.animation.scaleIn(), exit = fadeOut() + androidx.compose.animation.scaleOut()) {
            Box(Modifier.size(20.dp).background(BsColors.BrandPrimary, BsRadius.Pill), contentAlignment = Alignment.Center) {
                BsIconImage(BsIcon.Check, tint = Color.White, size = 12.dp)
            }
        }
    }
}

/* ------------------------------------------------------------------ 04 Before we talk */

data class Promise(val icon: BsIcon, val tone: Tone, val title: String, val body: String)

val VoicePromises = listOf(
    Promise(BsIcon.Mic, Tone.Orange, "Mic only when you tap", "I listen only during a conversation you start."),
    Promise(BsIcon.Globe, Tone.Blue, "Who hears your voice", "Google Gemini and Sarvam AI process it to understand you. No recordings are stored."),
    Promise(BsIcon.Lock, Tone.Green, "Never your OTP, PIN or CVV", "If you say one aloud, I stop you and delete it."),
    Promise(BsIcon.Bell, Tone.Yellow, "Deadline reminders", "A nudge before your crop-claim window closes."),
)

@Composable
fun BeforeWeTalkScreen(onAllowMic: () -> Unit, onReadPrivacy: () -> Unit) {
    BsScreen(
        horizontalAlignment = Alignment.CenterHorizontally,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 16.dp),
        footer = {
            BsButton("Allow microphone", onClick = onAllowMic, icon = BsIcon.Mic)
            BsButton("Read privacy policy", onClick = onReadPrivacy, type = ButtonType.Ghost)
        },
    ) {
        MicOrb(Modifier.enterAnimation(0), size = 110.dp, active = true)
        HeadingBlock("Before we talk", "A few promises about your voice and data.", Modifier.enterAnimation(1), centered = true)
        BsCard(Modifier.enterAnimation(2), spacing = 14.dp) {
            VoicePromises.forEachIndexed { i, p ->
                Row(Modifier.enterAnimation(3 + i), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    IconTile(p.icon, p.tone, size = 36.dp, iconSize = 18.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(p.title, style = BsType.Label, color = BsColors.TextPrimary)
                        Text(p.body, style = BsType.Caption, color = BsColors.TextSecondary)
                    }
                }
            }
        }
    }
}
