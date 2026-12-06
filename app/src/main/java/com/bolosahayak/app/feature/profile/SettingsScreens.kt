package com.bolosahayak.app.feature.profile

import android.app.role.RoleManager
import android.content.Context
import android.graphics.BitmapFactory
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bolosahayak.app.core.designsystem.components.BsButton
import com.bolosahayak.app.core.designsystem.components.BsDivider
import com.bolosahayak.app.core.designsystem.components.BsIcon
import com.bolosahayak.app.core.designsystem.components.BsIconImage
import com.bolosahayak.app.core.designsystem.components.BsScreen
import com.bolosahayak.app.core.designsystem.components.BsSwitch
import com.bolosahayak.app.core.designsystem.components.BsTextField
import com.bolosahayak.app.core.designsystem.components.BsTopBar
import com.bolosahayak.app.core.designsystem.components.ButtonType
import com.bolosahayak.app.core.designsystem.components.LogoMark
import com.bolosahayak.app.core.designsystem.components.MicroLabel
import com.bolosahayak.app.core.designsystem.components.enterAnimation
import com.bolosahayak.app.core.designsystem.components.pressable
import com.bolosahayak.app.core.designsystem.components.pulse
import com.bolosahayak.app.core.designsystem.theme.BsColors
import com.bolosahayak.app.core.designsystem.theme.BsRadius
import com.bolosahayak.app.core.designsystem.theme.BsType
import com.bolosahayak.app.core.designsystem.theme.cardShadow
import com.bolosahayak.app.data.device.Intents
import com.bolosahayak.app.data.local.AppSettings
import com.bolosahayak.app.data.local.VoiceGender
import com.bolosahayak.app.data.model.Language
import com.bolosahayak.app.di.ServiceLocator
import com.bolosahayak.app.feature.common.RadioDot
import com.bolosahayak.app.feature.common.rememberSpeaker
import com.bolosahayak.app.feature.onboarding.sampleRoman
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/* ------------------------------------------------------------------ 31 Power-button setup */

private enum class AssistantChoice { Us, Other, None }

private fun currentAssistant(context: Context): AssistantChoice {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val rm = context.getSystemService(RoleManager::class.java)
        if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_ASSISTANT)) {
            if (rm.isRoleHeld(RoleManager.ROLE_ASSISTANT)) return AssistantChoice.Us
        }
    }
    val raw = runCatching { Settings.Secure.getString(context.contentResolver, "assistant") }.getOrNull()
    return when {
        raw == null -> AssistantChoice.Other
        raw.isBlank() -> AssistantChoice.None
        raw.startsWith(context.packageName) -> AssistantChoice.Us
        else -> AssistantChoice.Other
    }
}

/** 31 Open with the power button: make BoloSahayak the default digital assistant app. */
@Composable
fun PowerButtonScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope { Dispatchers.Main.immediate }
    var choice by remember { mutableStateOf(currentAssistant(context)) }
    LifecycleResumeEffect(Unit) {
        val now = currentAssistant(context)
        if (now == AssistantChoice.Us && choice != AssistantChoice.Us) {
            Toast.makeText(context, "Done! Hold the power button to talk to Sahayak.", Toast.LENGTH_LONG).show()
        }
        choice = now
        scope.launch { ServiceLocator.settings.setPowerButton(now == AssistantChoice.Us) }
        onPauseOrDispose { }
    }
    BsScreen(
        topBar = { BsTopBar("Open with the power button", onBack = onBack) },
        footer = {
            BsButton(
                if (choice == AssistantChoice.Us) "All set — open Settings again" else "Open Settings",
                icon = BsIcon.Link, modifier = Modifier.fillMaxWidth(), onClick = { Intents.assistantSettings(context) },
            )
            BsButton(if (choice == AssistantChoice.Us) "Done" else "Maybe later", type = ButtonType.Ghost, modifier = Modifier.fillMaxWidth(), onClick = onBack)
            Text(
                "You can switch back to another assistant any time.",
                style = BsType.Caption, color = BsColors.TextMuted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
            )
        },
        spacing = 12.dp,
    ) {
        Text(
            "Hold the power button to talk to Sahayak, even when the app is closed.",
            style = BsType.BodyRegular, color = BsColors.TextSecondary, modifier = Modifier.enterAnimation(0),
        )
        SettingsGroup(Modifier.enterAnimation(1)) {
            Column(Modifier.padding(top = 12.dp, bottom = 4.dp)) {
                Text("Settings › Apps › Default apps", style = BsType.Micro, color = BsColors.TextMuted)
                Text("Digital assistant app", style = BsType.Label, color = BsColors.TextPrimary)
            }
            AssistantRow("BoloSahayak", choice == AssistantChoice.Us, logo = true)
            BsDivider()
            AssistantRow("Other assistant", choice == AssistantChoice.Other)
            BsDivider()
            AssistantRow("None", choice == AssistantChoice.None)
        }
        SettingsGroup(Modifier.enterAnimation(2)) {
            listOf("Tap Open Settings below", "Choose \"Digital assistant app\"", "Pick BoloSahayak and come back").forEachIndexed { i, step ->
                Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(22.dp).background(BsColors.BrandSoft, BsRadius.Pill), contentAlignment = Alignment.Center) {
                        Text("${i + 1}", style = BsType.Micro, color = BsColors.BrandPrimaryStrong)
                    }
                    Text(step, style = BsType.Body, color = BsColors.TextPrimary)
                }
            }
        }
    }
}

@Composable
private fun AssistantRow(label: String, selected: Boolean, logo: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (logo) LogoMark(size = 24.dp) else Box(Modifier.size(24.dp).background(BsColors.SurfaceSunken, BsRadius.Pill))
        Text(label, style = BsType.Body, color = BsColors.TextPrimary, modifier = Modifier.weight(1f))
        RadioDot(selected)
    }
}

/* ------------------------------------------------------------------ 37 Edit profile */

private fun avatarFile(context: Context) = File(context.filesDir, "avatar.jpg")

/** Loads the saved profile photo, if any. */
@Composable
fun rememberAvatar(version: Int): ImageBitmap? {
    val context = LocalContext.current
    return remember(version) {
        avatarFile(context).takeIf { it.exists() }?.let { f -> runCatching { BitmapFactory.decodeFile(f.path)?.asImageBitmap() }.getOrNull() }
    }
}

/** 37 Edit profile. */
@Composable
fun EditProfileScreen(onBack: () -> Unit, onSignIn: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope { Dispatchers.Main.immediate }
    val profile by ServiceLocator.profile.profile.collectAsStateWithLifecycle()
    val settings by ServiceLocator.settings.settings.collectAsStateWithLifecycle(AppSettings())
    val p = profile
    var name by rememberSaveable(p?.id) { mutableStateOf(p?.name?.takeIf { p.isGuest.not() || it != "Guest" }.orEmpty()) }
    var place by rememberSaveable(p?.id) { mutableStateOf(listOf(p?.district, p?.state).filter { !it.isNullOrBlank() }.joinToString(", ")) }
    var busy by remember { mutableStateOf(false) }
    var avatarVersion by remember { mutableStateOf(0) }
    val avatar = rememberAvatar(avatarVersion)
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            withContext(Dispatchers.IO) {
                runCatching {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                    var sample = 1
                    while (bounds.outWidth / sample > 512) sample *= 2
                    val bmp = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
                    avatarFile(context).outputStream().use { bmp?.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, it) }
                }
            }
            avatarVersion++
        }
    }
    val district = place.substringBefore(",").trim()
    val state = place.substringAfter(",", "").trim()
    val changed = p != null && (name.trim() != p.name || district != p.district || state != p.state)
    val initials = name.split(' ').filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() }.ifEmpty { "?" }

    BsScreen(
        topBar = { BsTopBar("Edit profile", onBack = onBack) },
        footer = {
            BsButton("Save changes", loading = busy, enabled = changed && name.isNotBlank(), modifier = Modifier.fillMaxWidth(), onClick = {
                busy = true
                scope.launch {
                    val r = ServiceLocator.profile.update(name.trim(), p?.phone.orEmpty(), state, district)
                    busy = false
                    if (r.isSuccess) {
                        Toast.makeText(context, "Profile saved", Toast.LENGTH_SHORT).show()
                        onBack()
                    } else Toast.makeText(context, "Could not save. Try again.", Toast.LENGTH_SHORT).show()
                }
            })
        },
        spacing = 14.dp,
    ) {
        Box(Modifier.fillMaxWidth().padding(vertical = 6.dp).enterAnimation(0), contentAlignment = Alignment.Center) {
            Box {
                Box(Modifier.size(80.dp).clip(BsRadius.Pill).background(BsColors.BrandSoft), contentAlignment = Alignment.Center) {
                    if (avatar != null) Image(avatar, contentDescription = "Profile photo", contentScale = ContentScale.Crop, modifier = Modifier.size(80.dp))
                    else Text(initials, style = BsType.Title, color = BsColors.BrandPrimaryStrong)
                }
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .offset(x = 4.dp, y = 4.dp)
                        .size(30.dp)
                        .background(BsColors.BrandPrimary, BsRadius.Sm)
                        .border(BorderStroke(2.dp, Color.White), BsRadius.Sm)
                        .pressable(onClickLabel = "Change photo") { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    contentAlignment = Alignment.Center,
                ) { BsIconImage(BsIcon.Camera, tint = Color.White, size = 16.dp) }
            }
        }
        BsTextField("Name", name, { name = it.take(60) }, placeholder = "Your name", modifier = Modifier.enterAnimation(1))
        if (p?.isGuest == false && p.phone.isNotBlank()) {
            BsTextField(
                "Mobile number · verified", p.phone, {}, readOnly = true, showValidCheck = true, modifier = Modifier.enterAnimation(2),
            )
        } else {
            Row(
                Modifier.fillMaxWidth().enterAnimation(2).background(BsColors.SurfaceSunken, BsRadius.Md).pressable(onClick = onSignIn).padding(14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                BsIconImage(BsIcon.Phone, tint = BsColors.BrandPrimary, size = 18.dp)
                Column(Modifier.weight(1f)) {
                    Text("Add your mobile number", style = BsType.Label, color = BsColors.TextPrimary)
                    Text("Sign in with an SMS code to keep cases across phones", style = BsType.Caption, color = BsColors.TextSecondary)
                }
                BsIconImage(BsIcon.ChevronRight, tint = BsColors.TextMuted, size = 18.dp)
            }
        }
        BsTextField("District and state", place, { place = it.take(80) }, placeholder = "e.g. Barabanki, Uttar Pradesh", modifier = Modifier.enterAnimation(3))
        Row(
            Modifier.fillMaxWidth().enterAnimation(4).cardShadow(BsRadius.Md).background(BsColors.SurfaceCard, BsRadius.Md)
                .pressable(pressedScale = 0.98f, role = Role.Switch) { scope.launch { ServiceLocator.settings.setUseDistrict(!settings.useDistrict) } }
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text("Use my district for crop claims", style = BsType.Label, color = BsColors.TextPrimary)
                Text("Fills your village and district automatically.", style = BsType.Caption, color = BsColors.TextSecondary)
            }
            BsSwitch(settings.useDistrict, { v -> scope.launch { ServiceLocator.settings.setUseDistrict(v) } })
        }
    }
}

/* ------------------------------------------------------------------ 38 Voice & language */

private val mainLanguages = listOf(Language.Hindi to "Hindi", Language.English to "English", Language.Hinglish to "Hinglish (mix)")
private val speeds = listOf(0.8f, 1f, 1.25f)

/** 38 Voice & language. */
@Composable
fun VoiceLanguageScreen(onBack: () -> Unit) {
    val scope = rememberCoroutineScope { Dispatchers.Main.immediate }
    val settings by ServiceLocator.settings.settings.collectAsStateWithLifecycle(AppSettings())
    val speaker = rememberSpeaker()
    var more by rememberSaveable { mutableStateOf(settings.language !in mainLanguages.map { it.first }) }
    var speedPos by remember(settings.speechRate) { mutableFloatStateOf(speeds.indexOfFirst { it >= settings.speechRate - 0.05f }.coerceAtLeast(0).toFloat()) }

    fun preview(lang: Language = settings.language, gender: VoiceGender = settings.voiceGender, rate: Float = settings.speechRate) {
        speaker.speak(lang.sampleRoman, lang.tag, rate, male = gender == VoiceGender.Male)
    }

    BsScreen(topBar = { BsTopBar("Voice & language", onBack = onBack) }, spacing = 10.dp) {
        MicroLabel("LANGUAGE", Modifier.enterAnimation(0))
        SettingsGroup(Modifier.enterAnimation(0).animateContentSize()) {
            mainLanguages.forEachIndexed { i, (lang, label) ->
                if (i > 0) BsDivider()
                LanguageRow(label, settings.language == lang) {
                    scope.launch { ServiceLocator.settings.setLanguage(lang) }
                    preview(lang = lang)
                }
            }
            BsDivider()
            Row(
                Modifier.fillMaxWidth().pressable(pressedScale = 0.98f) { more = !more }.padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(if (more) "Fewer languages" else "More languages", style = BsType.Body, color = BsColors.BrandPrimary, modifier = Modifier.weight(1f))
                BsIconImage(BsIcon.ChevronRight, tint = BsColors.BrandPrimary, size = 18.dp, modifier = Modifier.rotate(if (more) 90f else 0f))
            }
            AnimatedVisibility(more, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                Column {
                    Language.entries.filter { l -> mainLanguages.none { it.first == l } }.forEach { lang ->
                        BsDivider()
                        LanguageRow("${lang.english} · ${lang.native}", settings.language == lang) {
                            scope.launch { ServiceLocator.settings.setLanguage(lang) }
                            preview(lang = lang)
                        }
                    }
                }
            }
        }

        MicroLabel("VOICE", Modifier.padding(top = 6.dp).enterAnimation(1))
        Row(Modifier.fillMaxWidth().enterAnimation(1), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            VoiceCard("Asha", "Warm, calm", settings.voiceGender == VoiceGender.Female, Modifier.weight(1f)) {
                scope.launch { ServiceLocator.settings.setVoiceGender(VoiceGender.Female) }
                preview(gender = VoiceGender.Female)
            }
            VoiceCard("Arjun", "Clear, steady", settings.voiceGender == VoiceGender.Male, Modifier.weight(1f)) {
                scope.launch { ServiceLocator.settings.setVoiceGender(VoiceGender.Male) }
                preview(gender = VoiceGender.Male)
            }
        }

        Column(
            Modifier.fillMaxWidth().enterAnimation(2).cardShadow(BsRadius.Lg).background(BsColors.SurfaceCard, BsRadius.Lg).padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Speaking speed", style = BsType.Label, color = BsColors.TextPrimary, modifier = Modifier.weight(1f))
                Text(speedLabel(speeds[speedPos.toInt()]), style = BsType.Label, color = BsColors.BrandPrimary)
            }
            Slider(
                value = speedPos,
                onValueChange = { speedPos = it },
                onValueChangeFinished = {
                    val rate = speeds[speedPos.toInt()]
                    scope.launch { ServiceLocator.settings.setSpeechRate(rate) }
                    preview(rate = rate)
                },
                valueRange = 0f..2f,
                steps = 1,
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = BsColors.BrandPrimary,
                    inactiveTrackColor = BsColors.BrandSoft,
                    activeTickColor = Color.Transparent,
                    inactiveTickColor = Color.Transparent,
                ),
            )
            Row {
                Text("Slow", style = BsType.Caption, color = BsColors.TextSecondary, modifier = Modifier.weight(1f))
                Text("Normal", style = BsType.Caption, color = BsColors.TextSecondary, modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
                Text("Fast", style = BsType.Caption, color = BsColors.TextSecondary, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
            }
        }

        SettingsGroup(Modifier.enterAnimation(3)) {
            ToggleRow("Read numbers digit by digit", "PNR and UTR read one digit at a time", settings.readDigits) {
                scope.launch { ServiceLocator.settings.setReadDigits(it) }
            }
            BsDivider()
            ToggleRow("Save-data mode", "Uses the offline voice. Sounds less natural.", settings.saveData) {
                scope.launch { ServiceLocator.settings.setSaveData(it) }
            }
        }
    }
}

@Composable
private fun LanguageRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().pressable(pressedScale = 0.98f, role = Role.RadioButton, onClick = onClick).padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = BsType.Body, color = BsColors.TextPrimary, modifier = Modifier.weight(1f))
        RadioDot(selected)
    }
}

@Composable
private fun VoiceCard(name: String, note: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val bg by animateColorAsState(if (selected) BsColors.BrandSoft else BsColors.SurfaceCard, label = "voice-bg")
    val border by animateColorAsState(if (selected) BsColors.BrandPrimary else BsColors.BorderSubtle, label = "voice-border")
    Row(
        modifier
            .background(bg, BsRadius.Md)
            .border(BorderStroke(if (selected) 1.5.dp else 1.dp, border), BsRadius.Md)
            .pressable(pressedScale = 0.97f, role = Role.RadioButton, onClickLabel = "Choose and play $name", onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier.size(36.dp).then(if (selected) Modifier.pulse(min = 0.96f, max = 1.04f, durationMs = 1400) else Modifier)
                .background(if (selected) BsColors.BrandPrimary else BsColors.BrandSoft, BsRadius.Pill),
            contentAlignment = Alignment.Center,
        ) { BsIconImage(BsIcon.Play, tint = if (selected) Color.White else BsColors.BrandPrimary, size = 16.dp) }
        Column {
            Text(name, style = BsType.Label, color = BsColors.TextPrimary)
            Text(note, style = BsType.Caption, color = BsColors.TextSecondary)
        }
    }
}

@Composable
private fun ToggleRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().pressable(pressedScale = 0.98f, role = Role.Switch) { onChange(!checked) }.padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = BsType.Label, color = BsColors.TextPrimary)
            Text(subtitle, style = BsType.Caption, color = BsColors.TextSecondary)
        }
        BsSwitch(checked, onChange)
    }
}
