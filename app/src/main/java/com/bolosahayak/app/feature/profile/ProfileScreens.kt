package com.bolosahayak.app.feature.profile

import android.Manifest
import android.app.Activity
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bolosahayak.app.BuildConfig
import com.bolosahayak.app.core.designsystem.components.BsBottomSheet
import com.bolosahayak.app.core.designsystem.components.BsButton
import com.bolosahayak.app.core.designsystem.components.BsCard
import com.bolosahayak.app.core.designsystem.components.BsDivider
import com.bolosahayak.app.core.designsystem.components.BsIcon
import com.bolosahayak.app.core.designsystem.components.BsIconButton
import com.bolosahayak.app.core.designsystem.components.BsIconImage
import com.bolosahayak.app.core.designsystem.components.BsNote
import com.bolosahayak.app.core.designsystem.components.BsScreen
import com.bolosahayak.app.core.designsystem.components.BsSwitch
import com.bolosahayak.app.core.designsystem.components.BsTopBar
import com.bolosahayak.app.core.designsystem.components.ButtonType
import com.bolosahayak.app.core.designsystem.components.CheckLine
import com.bolosahayak.app.core.designsystem.components.IconButtonStyle
import com.bolosahayak.app.core.designsystem.components.IconTile
import com.bolosahayak.app.core.designsystem.components.LogoMark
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
import com.bolosahayak.app.data.device.Notifications
import com.bolosahayak.app.data.device.Reminders
import com.bolosahayak.app.data.local.AppSettings
import com.bolosahayak.app.di.ServiceLocator
import com.bolosahayak.app.feature.assistant.Sessions
import com.bolosahayak.app.feature.common.ReportAnswerSheet
import com.bolosahayak.app.feature.common.scheduleCaseReminder
import com.bolosahayak.app.feature.handoff.PhotoStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

fun speedLabel(rate: Float): String = when {
    rate < 0.9f -> "Slow"
    rate > 1.1f -> "Fast"
    else -> "Normal"
}

data class ProfileActions(
    val onEdit: () -> Unit,
    val onVoiceLanguage: () -> Unit,
    val onPowerButton: () -> Unit,
    val onNotificationPermission: () -> Unit,
    val onPrivacy: () -> Unit,
    val onDelete: () -> Unit,
    val onSignIn: () -> Unit,
    val onSignedOut: () -> Unit,
)

/** 16 Profile & settings (tab). */
@Composable
fun ProfileTab(actions: ProfileActions) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope { Dispatchers.Main.immediate }
    val profile by ServiceLocator.profile.profile.collectAsStateWithLifecycle()
    val settings by ServiceLocator.settings.settings.collectAsStateWithLifecycle(AppSettings())
    var report by remember { mutableStateOf(false) }
    var signOut by remember { mutableStateOf(false) }
    val guest = profile?.isGuest != false

    Column(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Profile", style = BsType.Title, color = BsColors.TextPrimary, modifier = Modifier.enterAnimation(0))

        Row(
            Modifier
                .fillMaxWidth()
                .enterAnimation(1)
                .cardShadow(BsRadius.Lg)
                .background(BsColors.SurfaceCard, BsRadius.Lg)
                .pressable(pressedScale = 0.98f, onClick = actions.onEdit)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.size(48.dp).background(BsColors.BrandSoft, BsRadius.Pill), contentAlignment = Alignment.Center) {
                if (guest) BsIconImage(BsIcon.User, tint = BsColors.BrandPrimaryStrong, size = 22.dp)
                else Text(profile?.initials ?: "?", style = BsType.Subheading, color = BsColors.BrandPrimaryStrong)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(profile?.name?.ifBlank { null } ?: "Guest", style = BsType.Subheading, color = BsColors.TextPrimary, maxLines = 1)
                Text(
                    if (guest) "Not signed in · cases stay on this phone" else profile?.phone.orEmpty(),
                    style = BsType.Caption, color = BsColors.TextSecondary, maxLines = 1,
                )
            }
            BsIconButton(BsIcon.Edit, onClick = actions.onEdit, style = IconButtonStyle.Soft, contentDescription = "Edit profile")
        }

        MicroLabel("VOICE", Modifier.enterAnimation(2))
        SettingsGroup(Modifier.enterAnimation(2)) {
            SettingRow(BsIcon.Globe, "Language", value = settings.language.english, onClick = actions.onVoiceLanguage)
            BsDivider()
            SettingRow(BsIcon.Volume, "Voice speed", value = speedLabel(settings.speechRate), onClick = actions.onVoiceLanguage)
            BsDivider()
            SettingRow(
                BsIcon.WifiOff, "Save-data mode",
                subtitle = if (settings.saveData) "Shorter replies, less data on slow networks" else null,
                switch = settings.saveData,
                onClick = { scope.launch { ServiceLocator.settings.setSaveData(!settings.saveData) } },
            )
        }

        MicroLabel("ASSISTANT", Modifier.enterAnimation(3))
        SettingsGroup(Modifier.enterAnimation(3)) {
            SettingRow(BsIcon.Mic, "Open with the power button", value = if (settings.powerButton) "On" else "Set up", onClick = actions.onPowerButton)
            BsDivider()
            SettingRow(
                BsIcon.Bell, "Deadline reminders",
                switch = settings.reminders && Notifications.canPost(context),
                onClick = {
                    val on = settings.reminders && Notifications.canPost(context)
                    if (on) {
                        scope.launch { ServiceLocator.settings.setReminders(false) }
                        Reminders.cancelAll(context)
                    } else if (!Notifications.canPost(context)) {
                        actions.onNotificationPermission()
                    } else {
                        scope.launch { ServiceLocator.settings.setReminders(true) }
                        ServiceLocator.cases.cases.value.forEach { scheduleCaseReminder(context, it) }
                    }
                },
            )
        }

        MicroLabel("PRIVACY", Modifier.enterAnimation(4))
        SettingsGroup(Modifier.enterAnimation(4)) {
            SettingRow(BsIcon.Lock, "Privacy policy", onClick = actions.onPrivacy)
            BsDivider()
            SettingRow(BsIcon.Flag, "Report a problem", onClick = { report = true })
            BsDivider()
            SettingRow(BsIcon.Trash, "Delete my data", danger = true, onClick = actions.onDelete)
        }

        if (guest) {
            BsButton("Sign in with phone number", onClick = actions.onSignIn, type = ButtonType.Secondary, icon = BsIcon.Phone, modifier = Modifier.fillMaxWidth().enterAnimation(5))
        }

        Text(
            "BoloSahayak is not affiliated with any government body.",
            style = BsType.Caption, color = BsColors.TextMuted, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().enterAnimation(5),
        )
        if (!guest) {
            Text(
                "Sign out",
                style = BsType.Label, color = BsColors.TextSecondary, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().pressable { signOut = true }.padding(8.dp),
            )
        }
        Text(
            "Version ${BuildConfig.VERSION_NAME}${if (BuildConfig.USE_FAKE_BACKEND) " · demo data" else ""}",
            style = BsType.Micro, color = BsColors.TextMuted, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }

    if (report) ReportAnswerSheet(answer = "", onDismiss = { report = false })
    if (signOut) {
        BsBottomSheet(onDismiss = { signOut = false }) {
            IconTile(BsIcon.User, Tone.Orange, size = 48.dp, iconSize = 24.dp)
            Text("Sign out?", style = BsType.Heading, color = BsColors.TextPrimary)
            Text(
                "Your cases stay on this phone. Sign in again with the same number to see them.",
                style = BsType.BodyRegular, color = BsColors.TextSecondary, textAlign = TextAlign.Center,
            )
            BsButton("Sign out", modifier = Modifier.fillMaxWidth(), onClick = {
                scope.launch {
                    Sessions.end()
                    ServiceLocator.auth.signOut()
                    signOut = false
                    actions.onSignedOut()
                }
            })
            BsButton("Cancel", type = ButtonType.Ghost, modifier = Modifier.fillMaxWidth(), onClick = { signOut = false })
        }
    }
}

@Composable
fun SettingsGroup(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .fillMaxWidth()
            .panelShadow(BsRadius.Lg)
            .background(BsColors.SurfaceCard, BsRadius.Lg)
            .padding(horizontal = 14.dp, vertical = 2.dp),
        content = content,
    )
}

/** Row inside a settings group: icon, label, optional value + chevron, or a switch. */
@Composable
fun SettingRow(
    icon: BsIcon,
    title: String,
    modifier: Modifier = Modifier,
    value: String? = null,
    subtitle: String? = null,
    switch: Boolean? = null,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    Row(
        modifier
            .fillMaxWidth()
            .pressable(pressedScale = 0.98f, role = if (switch != null) Role.Switch else Role.Button, onClick = onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        BsIconImage(icon, tint = if (danger) BsColors.Red else BsColors.TextSecondary, size = 20.dp)
        Column(Modifier.weight(1f)) {
            Text(title, style = BsType.Body, color = if (danger) BsColors.Red else BsColors.TextPrimary)
            if (subtitle != null) Text(subtitle, style = BsType.Caption, color = BsColors.TextSecondary)
        }
        if (switch != null) {
            BsSwitch(checked = switch, onCheckedChange = { onClick() })
        } else {
            if (value != null) Text(value, style = BsType.Caption, color = BsColors.TextSecondary, maxLines = 1)
            BsIconImage(BsIcon.ChevronRight, tint = BsColors.TextMuted, size = 18.dp)
        }
    }
}

/** 17 Delete account. */
@Composable
fun DeleteAccountScreen(onBack: () -> Unit, onDeleted: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope { Dispatchers.Main.immediate }
    val cases by ServiceLocator.cases.cases.collectAsStateWithLifecycle()
    val profile by ServiceLocator.profile.profile.collectAsStateWithLifecycle()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val guest = profile?.isGuest != false

    BsScreen(
        topBar = { BsTopBar(if (guest) "Delete my data" else "Delete account", onBack = onBack) },
        footer = {
            error?.let { Text(it, style = BsType.Caption, color = BsColors.Red, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center) }
            BsButton(
                if (guest) "Delete my data" else "Delete my account",
                type = ButtonType.Danger, icon = BsIcon.Trash, loading = busy,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    busy = true; error = null
                    scope.launch {
                        val r = ServiceLocator.auth.deleteAccount(reason = null)
                        busy = false
                        if (r.isSuccess) {
                            Sessions.end()
                            PhotoStore.clear()
                            Reminders.cancelAll(context)
                            onDeleted()
                        } else error = "Could not delete right now. Check your internet and try again."
                    }
                },
            )
            BsButton(if (guest) "Keep my data" else "Keep my account", onClick = onBack, type = ButtonType.Secondary, enabled = !busy, modifier = Modifier.fillMaxWidth())
            Text(
                "You can also ask for deletion on our website. The link is on our Play Store page.",
                style = BsType.Caption, color = BsColors.TextMuted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
            )
        },
        horizontalAlignment = Alignment.CenterHorizontally,
        spacing = 14.dp,
    ) {
        IconTile(BsIcon.Trash, Tone.Red, size = 56.dp, iconSize = 28.dp, shape = BsRadius.Md, modifier = Modifier.padding(top = 8.dp).enterAnimation(0))
        Text(
            if (guest) "Delete your data?" else "Delete your account?",
            style = BsType.Title, color = BsColors.TextPrimary, textAlign = TextAlign.Center, modifier = Modifier.enterAnimation(1),
        )
        Text(
            "This removes your profile, saved cases and reminders from our servers and from this phone.",
            style = BsType.BodyRegular, color = BsColors.TextSecondary, textAlign = TextAlign.Center, modifier = Modifier.enterAnimation(2),
        )
        BsCard(Modifier.enterAnimation(3), spacing = 10.dp, padding = PaddingValues(14.dp)) {
            Text("What gets deleted", style = BsType.Label, color = BsColors.TextPrimary)
            CheckLine(if (guest) "Your settings and language" else "Your profile and phone number", color = BsColors.Red, icon = BsIcon.Trash)
            CheckLine(
                when (cases.size) {
                    0 -> "Saved cases and their documents"
                    1 -> "1 saved case and its documents"
                    else -> "${cases.size} saved cases and their documents"
                },
                color = BsColors.Red, icon = BsIcon.Trash,
            )
            CheckLine("Reminders and settings", color = BsColors.Red, icon = BsIcon.Trash)
        }
        BsNote(Modifier.enterAnimation(4), background = BsColors.SurfaceSunken) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BsIconImage(BsIcon.Alert, tint = BsColors.Yellow, size = 18.dp)
                Text(
                    "Complaints already filed with 1930, cybercrime.gov.in, your crop insurer or Rail Madad stay with them. Note your acknowledgement numbers first.",
                    style = BsType.Caption, color = BsColors.TextPrimary,
                )
            }
        }
    }
}

/** 18 Account deleted. */
@Composable
fun AccountDeletedScreen(onContinueAsGuest: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope { Dispatchers.Main.immediate }
    var busy by remember { mutableStateOf(false) }
    val pop = remember { Animatable(0.4f) }
    LaunchedEffect(Unit) { pop.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessLow)) }

    BsScreen(
        footer = {
            BsButton("Keep using without an account", loading = busy, modifier = Modifier.fillMaxWidth(), onClick = {
                busy = true
                scope.launch {
                    ServiceLocator.auth.continueAsGuest()
                    ServiceLocator.settings.setOnboarded(true)
                    busy = false
                    onContinueAsGuest()
                }
            })
            BsButton("Close", type = ButtonType.Ghost, modifier = Modifier.fillMaxWidth(), onClick = { (context as? Activity)?.finishAndRemoveTask() })
        },
        horizontalAlignment = Alignment.CenterHorizontally,
        scrollable = false,
        spacing = 14.dp,
    ) {
        Spacer(Modifier.height(72.dp))
        Box(Modifier.size(104.dp).scale(pop.value).background(BsColors.GreenBg, BsRadius.Pill), contentAlignment = Alignment.Center) {
            Box(Modifier.size(64.dp).background(BsColors.Green, BsRadius.Pill), contentAlignment = Alignment.Center) {
                BsIconImage(BsIcon.Check, tint = Color.White, size = 32.dp)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text("Your account is deleted", style = BsType.Title, color = BsColors.TextPrimary, textAlign = TextAlign.Center, modifier = Modifier.enterAnimation(1))
        Text(
            "Your data is removed from our servers and this phone. Backup copies are cleared within 30 days.",
            style = BsType.BodyRegular, color = BsColors.TextSecondary, textAlign = TextAlign.Center, modifier = Modifier.enterAnimation(2),
        )
    }
}

/** 21 Notification permission (shown after onboarding and from Profile › Deadline reminders). */
@Composable
fun NotificationPermissionScreen(onDone: (granted: Boolean) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope { Dispatchers.Main.immediate }
    fun finish(granted: Boolean) {
        scope.launch {
            ServiceLocator.settings.setReminders(granted)
            if (granted) ServiceLocator.cases.cases.value.forEach { scheduleCaseReminder(context, it) }
            onDone(granted)
        }
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted && !Notifications.canPost(context)) {
            // Permanently denied: the system will not ask again, so send the user to Settings.
            Intents.notificationSettings(context)
        }
        finish(granted || Notifications.canPost(context))
    }

    BsScreen(
        footer = {
            BsButton("Allow notifications", icon = BsIcon.Bell, modifier = Modifier.fillMaxWidth(), onClick = {
                if (Notifications.canPost(context)) finish(true)
                else if (Build.VERSION.SDK_INT >= 33) launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
                else { Intents.notificationSettings(context); finish(false) }
            })
            BsButton("Not now", type = ButtonType.Ghost, modifier = Modifier.fillMaxWidth(), onClick = { onDone(false) })
        },
        horizontalAlignment = Alignment.CenterHorizontally,
        spacing = 14.dp,
    ) {
        Spacer(Modifier.height(32.dp))
        val bell = remember { Animatable(0f) }
        LaunchedEffect(Unit) {
            repeat(2) {
                bell.animateTo(14f, tween(90)); bell.animateTo(-12f, tween(120)); bell.animateTo(8f, tween(110)); bell.animateTo(0f, tween(120))
                kotlinx.coroutines.delay(500)
            }
        }
        Box(
            Modifier.size(56.dp).background(Tone.Yellow.bg, BsRadius.Md).enterAnimation(0),
            contentAlignment = Alignment.Center,
        ) {
            BsIconImage(BsIcon.Bell, tint = Tone.Yellow.fg, size = 28.dp, modifier = Modifier.rotate(bell.value))
        }
        Text("Get reminded before deadlines", style = BsType.Title, color = BsColors.TextPrimary, textAlign = TextAlign.Center, modifier = Modifier.enterAnimation(1))
        Text(
            "Some claims close fast. A crop loss must be reported within 72 hours. I can remind you in time.",
            style = BsType.BodyRegular, color = BsColors.TextSecondary, textAlign = TextAlign.Center, modifier = Modifier.enterAnimation(2),
        )
        Column(
            Modifier.fillMaxWidth().enterAnimation(3).background(BsColors.SurfaceSunken, BsRadius.Lg).padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            MicroLabel("EXAMPLE", Modifier.padding(start = 4.dp, top = 2.dp))
            NotificationMock(
                appLine = "BoloSahayak · now",
                title = "Crop claim: 24 hours left",
                body = "Report the hail damage before 5 Dec, 6 PM. Tap to call 14447.",
                actions = listOf("Call 14447", "Later"),
            )
        }
        CheckLine("Only deadlines and case updates. Never ads.", modifier = Modifier.enterAnimation(4))
    }
}

/** A system-notification look-alike (used by 21 and 31). */
@Composable
fun NotificationMock(appLine: String, title: String, body: String, actions: List<String> = emptyList(), modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().cardShadow(BsRadius.Md).background(BsColors.SurfaceCard, BsRadius.Md).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            LogoMark(size = 16.dp)
            Text(appLine, style = BsType.Caption, color = BsColors.TextSecondary)
        }
        Text(title, style = BsType.Label, color = BsColors.TextPrimary)
        Text(body, style = BsType.Caption, color = BsColors.TextSecondary)
        if (actions.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp), modifier = Modifier.padding(top = 2.dp)) {
                actions.forEachIndexed { i, a -> Text(a, style = BsType.Label, color = if (i == 0) BsColors.BrandPrimary else BsColors.TextSecondary) }
            }
        }
    }
}

private data class PolicyItem(val icon: BsIcon, val tone: Tone, val title: String, val body: String)

private val privacyItems = listOf(
    PolicyItem(BsIcon.Mic, Tone.Orange, "What we collect", "Your voice only while you talk (processed, not stored). Case details you choose to save. Your phone number if you sign in."),
    PolicyItem(BsIcon.Globe, Tone.Blue, "Who processes it", "Google (Gemini) and Sarvam AI, only to understand you and reply. Data stays in India where possible."),
    PolicyItem(BsIcon.Lock, Tone.Green, "What we never collect", "OTP, PIN, CVV, card numbers, your SMS inbox, call log or contacts."),
    PolicyItem(BsIcon.User, Tone.Purple, "Your rights", "See, correct or delete your data any time in Profile. Write to our grievance officer from the app."),
)

private val termsItems = listOf(
    PolicyItem(BsIcon.Alert, Tone.Orange, "Not a government service", "BoloSahayak is not affiliated with any government body. It helps you reach official helplines and portals."),
    PolicyItem(BsIcon.Check, Tone.Green, "You stay in control", "Nothing is called, sent or filed until you tap. Check every detail before you submit."),
    PolicyItem(BsIcon.Shield, Tone.Blue, "Help, not legal advice", "Sahayak can make mistakes. For legal or money decisions, confirm with the official helpline."),
    PolicyItem(BsIcon.Flag, Tone.Purple, "Fair use", "Do not file false complaints. If an answer looks wrong, report it with the flag."),
)

/** 22 Privacy & terms. */
@Composable
fun PrivacyScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var tab by rememberSaveable { mutableStateOf(0) }
    BsScreen(
        topBar = { BsTopBar("Privacy & terms", onBack = onBack) },
        footer = {
            BsButton(
                if (tab == 0) "Read the full policy on the web" else "Read the full terms on the web",
                type = ButtonType.Secondary, icon = BsIcon.Link, modifier = Modifier.fillMaxWidth(),
                onClick = { Intents.openUrl(context, if (tab == 0) BuildConfig.PRIVACY_URL else BuildConfig.TERMS_URL) },
            )
            com.bolosahayak.app.di.ServiceLocator.server?.let { server ->
                Text(
                    "Connected to your server ${server.host} · Use demo mode",
                    style = BsType.Caption, color = BsColors.TextMuted, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().pressable {
                        com.bolosahayak.app.core.ServerConfig.clear(context)
                        (context as? android.app.Activity)?.let { com.bolosahayak.app.core.ServerConfig.restart(it) }
                    }.padding(4.dp),
                )
            }
            if (tab == 0) {
                Text(
                    "Grievance officer: ${BuildConfig.GRIEVANCE_EMAIL}",
                    style = BsType.Caption, color = BsColors.TextMuted, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().pressable { Intents.email(context, BuildConfig.GRIEVANCE_EMAIL, "Grievance — BoloSahayak") }.padding(4.dp),
                )
            }
        },
        spacing = 12.dp,
    ) {
        SegmentedTabs(listOf("Privacy", "Terms"), tab, { tab = it })
        Text("In short — last updated 4 Dec 2026", style = BsType.Caption, color = BsColors.TextMuted)
        AnimatedContent(
            targetState = tab,
            transitionSpec = {
                val dir = if (targetState > initialState) 1 else -1
                (slideInHorizontally { it / 6 * dir } + fadeIn()) togetherWith (slideOutHorizontally { -it / 6 * dir } + fadeOut())
            },
            label = "policy",
        ) { t ->
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                (if (t == 0) privacyItems else termsItems).forEachIndexed { i, item ->
                    Row(
                        Modifier.fillMaxWidth().enterAnimation(i).cardShadow(BsRadius.Lg).background(BsColors.SurfaceCard, BsRadius.Lg).padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        IconTile(item.icon, item.tone)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(item.title, style = BsType.Label, color = BsColors.TextPrimary)
                            Text(item.body, style = BsType.Caption, color = BsColors.TextSecondary)
                        }
                    }
                }
            }
        }
    }
}

/** Two-segment pill switcher with a sliding white thumb. */
@Composable
fun SegmentedTabs(labels: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.fillMaxWidth().height(40.dp).background(BsColors.SurfaceSunken, BsRadius.Pill).padding(3.dp)) {
        val w = maxWidth / labels.size
        val x by androidx.compose.animation.core.animateDpAsState(w * selected, animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow), label = "seg")
        Box(Modifier.offset(x = x).width(w).fillMaxHeight().cardShadow(BsRadius.Pill).background(BsColors.SurfaceCard, BsRadius.Pill))
        Row(Modifier.fillMaxWidth().fillMaxHeight()) {
            labels.forEachIndexed { i, l ->
                Box(
                    Modifier.weight(1f).fillMaxHeight().pressable(pressedScale = 0.96f, role = Role.Tab) { onSelect(i) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(l, style = BsType.Label, color = if (i == selected) BsColors.TextPrimary else BsColors.TextSecondary)
                }
            }
        }
    }
}
