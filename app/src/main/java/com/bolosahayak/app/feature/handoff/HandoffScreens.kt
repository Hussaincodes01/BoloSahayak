package com.bolosahayak.app.feature.handoff

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.bolosahayak.app.core.designsystem.components.BsBottomSheet
import com.bolosahayak.app.core.designsystem.components.BsButton
import com.bolosahayak.app.core.designsystem.components.BsDivider
import com.bolosahayak.app.core.designsystem.components.BsIcon
import com.bolosahayak.app.core.designsystem.components.BsIconButton
import com.bolosahayak.app.core.designsystem.components.BsIconImage
import com.bolosahayak.app.core.designsystem.components.BsNote
import com.bolosahayak.app.core.designsystem.components.BsScreen
import com.bolosahayak.app.core.designsystem.components.BsTextField
import com.bolosahayak.app.core.designsystem.components.BsTopBar
import com.bolosahayak.app.core.designsystem.components.ButtonType
import com.bolosahayak.app.core.designsystem.components.IconTile
import com.bolosahayak.app.core.designsystem.components.StatusPill
import com.bolosahayak.app.core.designsystem.components.Waveform
import com.bolosahayak.app.core.designsystem.components.enterAnimation
import com.bolosahayak.app.core.designsystem.components.pressable
import com.bolosahayak.app.core.designsystem.theme.BsColors
import com.bolosahayak.app.core.designsystem.theme.BsRadius
import com.bolosahayak.app.core.designsystem.theme.BsType
import com.bolosahayak.app.core.designsystem.theme.Tone
import com.bolosahayak.app.core.designsystem.theme.bsShadow
import com.bolosahayak.app.core.designsystem.theme.panelShadow
import com.bolosahayak.app.data.device.Intents
import com.bolosahayak.app.data.device.VoiceSessionService
import com.bolosahayak.app.data.model.CaseField
import com.bolosahayak.app.data.model.CaseType
import com.bolosahayak.app.data.model.Language
import com.bolosahayak.app.data.model.Topic
import com.bolosahayak.app.di.ServiceLocator
import com.bolosahayak.app.feature.assistant.Sessions
import com.bolosahayak.app.feature.common.rememberSpeaker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Field list shared by 09 → 10 so edits made on the review screen reach the form. */
object ComplaintDraft {
    val fields = mutableStateListOf<CaseField>()

    fun load(topic: Topic) {
        fields.clear()
        fields.addAll(collectedFields(topic))
    }

    fun update(key: String, value: String) {
        val i = fields.indexOfFirst { it.key == key }
        if (i >= 0) fields[i] = fields[i].copy(value = value)
        Sessions.current?.editSlot(key, value)
    }
}

/* ------------------------------------------------------------------ 09 Check your complaint */

@Composable
fun ComplaintReviewScreen(onBack: () -> Unit, onFillOnline: () -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { if (ComplaintDraft.fields.isEmpty()) ComplaintDraft.load(Topic.Fraud) }
    val fields = ComplaintDraft.fields
    val settings by ServiceLocator.settings.settings.collectAsState(initial = null)
    val language = settings?.language ?: Language.Hindi
    val speaker = rememberSpeaker()
    val speaking by speaker.speaking.collectAsState()
    var editing by remember { mutableStateOf<CaseField?>(null) }
    val readBack = fraudReadBack(fields)

    BsScreen(
        topBar = { BsTopBar("Check your complaint", onBack = onBack) },
        spacing = 10.dp,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
        footer = {
            BsButton("Fill it on cybercrime.gov.in", icon = BsIcon.Link, onClick = { speaker.stop(); onFillOnline() })
            BsButton("Share complaint text", icon = BsIcon.Share, type = ButtonType.Secondary, onClick = {
                Intents.share(context, "Cyber fraud complaint", fraudComplaintText(fields))
            })
        },
    ) {
        Text("Listen or read. Tap any line to fix it before we file.", style = BsType.BodyRegular, color = BsColors.TextSecondary, modifier = Modifier.enterAnimation(0))
        Row(
            Modifier
                .fillMaxWidth()
                .enterAnimation(1)
                .panelShadow(BsRadius.Pill)
                .background(BsColors.SurfaceCard, BsRadius.Pill)
                .pressable(pressedScale = 0.98f) { if (speaking) speaker.stop() else speaker.speak(readBack, language.tag, settings?.speechRate ?: 1f, male = settings?.voiceGender == com.bolosahayak.app.data.local.VoiceGender.Male) }
                .padding(start = 10.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.size(40.dp).background(BsColors.BrandPrimary, BsRadius.Pill), contentAlignment = Alignment.Center) {
                BsIconImage(if (speaking) BsIcon.Stop else BsIcon.Play, tint = Color.White, size = 20.dp)
            }
            Column(Modifier.weight(1f)) {
                Text(if (speaking) "Reading it back…" else "Hear it read back", style = BsType.Label, color = BsColors.TextPrimary)
                Text("${language.english.substringBefore(" +")} · ${readDuration(readBack)}", style = BsType.Caption, color = BsColors.TextSecondary)
            }
            Waveform(scale = 0.4f, animated = speaking, level = if (speaking) 1f else 0.55f)
        }
        Column(
            Modifier.fillMaxWidth().enterAnimation(2).panelShadow(BsRadius.Lg).background(BsColors.SurfaceCard, BsRadius.Lg).padding(horizontal = 16.dp, vertical = 4.dp),
        ) {
            fields.forEachIndexed { i, f ->
                if (i > 0) BsDivider()
                Row(
                    Modifier.fillMaxWidth().pressable(pressedScale = 0.98f, onClickLabel = "Edit ${f.label}") { editing = f }.padding(vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(f.label, style = BsType.Caption, color = BsColors.TextSecondary)
                        Text(f.value, style = BsType.Label, color = BsColors.TextPrimary)
                    }
                    BsIconImage(BsIcon.Edit, tint = BsColors.TextMuted, size = 16.dp)
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().enterAnimation(3).background(BsColors.GreenBg, BsRadius.Md).padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            BsIconImage(BsIcon.Lock, tint = BsColors.Green, size = 18.dp)
            Text("Not collected: OTP, PIN, CVV or card number.", style = BsType.Caption, color = BsColors.TextPrimary)
        }
    }

    editing?.let { f ->
        FieldEditSheet(f, onDismiss = { editing = null }) { v ->
            ComplaintDraft.update(f.key, v)
            editing = null
        }
    }
}

@Composable
fun FieldEditSheet(field: CaseField, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var value by remember(field.key) { mutableStateOf(field.value) }
    BsBottomSheet(onDismiss = onDismiss) {
        Text("Fix ${field.label.lowercase()}", style = BsType.Heading, color = BsColors.TextPrimary, modifier = Modifier.fillMaxWidth())
        BsTextField(field.label, value, { value = it }, singleLine = field.key != "story", minHeight = if (field.key == "story") 96.dp else 52.dp)
        BsNote(Modifier.fillMaxWidth(), background = BsColors.SurfaceSunken) {
            Text("Never type an OTP, PIN or CVV here.", style = BsType.Caption, color = BsColors.TextSecondary)
        }
        BsButton("Save", onClick = { onSave(value.trim()) }, enabled = value.isNotBlank())
    }
}

/* ------------------------------------------------------------------ 10 Web form fill */

private data class WebField(val label: String, val value: String)

@Composable
fun WebFormScreen(onClose: () -> Unit, onSubmitted: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope { Dispatchers.Main.immediate }
    LaunchedEffect(Unit) { if (ComplaintDraft.fields.isEmpty()) ComplaintDraft.load(Topic.Fraud) }
    val fields = ComplaintDraft.fields
    val target = listOf(
        WebField("Amount (₹)", fields.value("amount").filter(Char::isDigit)),
        WebField("Transaction ID / UTR", fields.value("utr").filter(Char::isDigit)),
        WebField("Date of incident", webDate(fields.value("when"))),
    )
    val typed = remember { mutableStateListOf("", "", "") }
    var captcha by remember { mutableStateOf("") }
    var filing by remember { mutableStateOf(false) }
    // The agent "types" each field so the user can watch it happen.
    LaunchedEffect(fields.size) {
        delay(450)
        target.forEachIndexed { i, f ->
            for (n in 1..f.value.length) {
                typed[i] = f.value.take(n)
                delay(28)
            }
            delay(160)
        }
    }
    val filledCount = 4 + typed.count { it.isNotEmpty() }

    BsScreen(
        spacing = 12.dp,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
        topBar = {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BsIconButton(BsIcon.X, onClick = onClose, contentDescription = "Close form")
                Row(
                    Modifier.weight(1f).background(BsColors.SurfaceCard, BsRadius.Pill).padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    BsIconImage(BsIcon.Lock, tint = BsColors.Green, size = 14.dp)
                    Text("cybercrime.gov.in", style = BsType.Label, color = BsColors.TextPrimary, modifier = Modifier.weight(1f), maxLines = 1)
                    StatusPill("Official", Tone.Green)
                }
            }
        },
        bottomBar = {
            Column(
                Modifier
                    .fillMaxWidth()
                    .bsShadow(androidx.compose.foundation.shape.RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp), BsColors.ShadowWarm, 0.1f, (-4).dp, 20.dp)
                    .background(BsColors.SurfaceCard, androidx.compose.foundation.shape.RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                    .navigationBarsPadding()
                    .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconTile(BsIcon.User, Tone.Orange)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Your turn", style = BsType.Label, color = BsColors.TextPrimary)
                        Text("Enter the OTP sent to your phone, type the captcha, then tap Submit on the page.", style = BsType.Caption, color = BsColors.TextSecondary)
                        Text(
                            "Open the official site ↗",
                            style = BsType.Label,
                            color = BsColors.BrandPrimaryStrong,
                            modifier = Modifier.padding(top = 4.dp).pressable(haptic = false) { Intents.openOfficial(context, "https://cybercrime.gov.in/Webform/Accept.aspx") },
                        )
                    }
                }
                BsButton("I tapped Submit", icon = BsIcon.Check, loading = filing, onClick = {
                    filing = true
                    scope.launch {
                        val result = ServiceLocator.cases.fileCase(CaseType.Fraud, fields.toList())
                        filing = false
                        result.onSuccess {
                            VoiceSessionService.stop(context)
                            Sessions.end()
                            ComplaintDraft.fields.clear()
                            onSubmitted(it.id)
                        }
                    }
                })
            }
        },
    ) {
        Row(
            Modifier.fillMaxWidth().enterAnimation(0).background(BsColors.BrandSoft, BsRadius.Md).padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            BsIconImage(BsIcon.Sparkle, tint = BsColors.BrandPrimary, size = 20.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("I filled $filledCount of 9 fields", style = BsType.Label, color = BsColors.BrandPrimaryStrong)
                Text("Check them. The last steps are yours.", style = BsType.Caption, color = BsColors.TextPrimary)
            }
        }
        Column(
            Modifier.fillMaxWidth().enterAnimation(1).panelShadow(BsRadius.Lg).background(BsColors.SurfaceCard, BsRadius.Lg).padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Report financial fraud", style = BsType.Subheading, color = BsColors.TextPrimary)
            target.forEachIndexed { i, f ->
                BsTextField(
                    label = f.label,
                    value = typed[i],
                    onValueChange = { typed[i] = it },
                    agentFilled = typed[i].isNotEmpty(),
                    trailing = if (typed[i].isNotEmpty()) ({ BsIconImage(BsIcon.Sparkle, tint = BsColors.BrandPrimary, size = 18.dp) }) else null,
                )
            }
            BsTextField(
                label = "Captcha · your turn",
                value = captcha,
                onValueChange = { captcha = it.take(8) },
                placeholder = "Type the code shown",
                keyboardType = KeyboardType.Ascii,
            )
        }
    }
}

private fun webDate(value: String): String = runCatching {
    val inFmt = java.text.SimpleDateFormat("d MMM yyyy, h:mm a", java.util.Locale.ENGLISH)
    val outFmt = java.text.SimpleDateFormat("dd/MM/yyyy  HH:mm", java.util.Locale.ENGLISH)
    outFmt.format(inFmt.parse(value.trim())!!)
}.getOrDefault(value)
