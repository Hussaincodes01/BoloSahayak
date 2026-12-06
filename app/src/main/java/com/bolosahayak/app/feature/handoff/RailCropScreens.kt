package com.bolosahayak.app.feature.handoff

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.bolosahayak.app.core.designsystem.components.BsButton
import com.bolosahayak.app.core.designsystem.components.BsChip
import com.bolosahayak.app.core.designsystem.components.BsIcon
import com.bolosahayak.app.core.designsystem.components.BsIconButton
import com.bolosahayak.app.core.designsystem.components.BsIconImage
import com.bolosahayak.app.core.designsystem.components.BsScreen
import com.bolosahayak.app.core.designsystem.components.ButtonType
import com.bolosahayak.app.core.designsystem.components.LogoAppIcon
import com.bolosahayak.app.core.designsystem.components.SlotRow
import com.bolosahayak.app.core.designsystem.components.SlotState
import com.bolosahayak.app.core.designsystem.components.StatusPill
import com.bolosahayak.app.core.designsystem.components.enterAnimation
import com.bolosahayak.app.core.designsystem.components.pressable
import com.bolosahayak.app.core.designsystem.theme.BsColors
import com.bolosahayak.app.core.designsystem.theme.BsRadius
import com.bolosahayak.app.core.designsystem.theme.BsType
import com.bolosahayak.app.core.designsystem.theme.Tone
import com.bolosahayak.app.core.designsystem.theme.panelShadow
import com.bolosahayak.app.core.nlu.RuleNlu
import com.bolosahayak.app.data.device.Intents
import com.bolosahayak.app.feature.common.scheduleCaseReminder
import com.bolosahayak.app.feature.assistant.RailEmergencySheet
import com.bolosahayak.app.feature.assistant.Sessions
import com.bolosahayak.app.data.model.SessionState
import com.bolosahayak.app.data.model.Language
import com.bolosahayak.app.data.device.VoiceSessionService
import com.bolosahayak.app.data.model.CaseField
import com.bolosahayak.app.data.model.CaseType
import com.bolosahayak.app.data.model.Topic
import com.bolosahayak.app.di.ServiceLocator
import com.bolosahayak.app.feature.common.CallConfirmSheet
import com.bolosahayak.app.feature.common.cropCall
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/** Header shared by the tool screens: back, app icon, "Sahayak · Using … tools", close. */
@Composable
fun ToolHeader(subtitle: String, onBack: () -> Unit, onClose: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        BsIconButton(BsIcon.ChevronLeft, onClick = onBack, contentDescription = "Back")
        LogoAppIcon(size = 40.dp)
        Column(Modifier.weight(1f)) {
            Text("Sahayak", style = BsType.Subheading, color = BsColors.TextPrimary)
            Text(subtitle, style = BsType.Caption, color = BsColors.TextSecondary)
        }
        BsIconButton(BsIcon.X, onClick = onClose, contentDescription = "Close")
    }
}

/* ------------------------------------------------------------------ 11 Rail 139 SMS */

private val chipLabels = mapOf(
    RuleNlu.RailCategory.Medical to "Medical", RuleNlu.RailCategory.Security to "Security", RuleNlu.RailCategory.WomenSafety to "Women safety",
    RuleNlu.RailCategory.Cleanliness to "Cleanliness", RuleNlu.RailCategory.Water to "Water", RuleNlu.RailCategory.Electrical to "Electrical",
    RuleNlu.RailCategory.Linen to "Linen", RuleNlu.RailCategory.Catering to "Catering", RuleNlu.RailCategory.Staff to "Staff",
    RuleNlu.RailCategory.Berth to "Berth", RuleNlu.RailCategory.LostItem to "Lost item",
)

private fun issueLine(category: RuleNlu.RailCategory, problem: String): String = when (category) {
    RuleNlu.RailCategory.Water -> "No water in toilets of the coach"
    RuleNlu.RailCategory.Cleanliness -> "Toilet not cleaned since boarding"
    RuleNlu.RailCategory.Electrical -> "AC, fan or light not working"
    RuleNlu.RailCategory.Linen -> "Bedroll not given"
    RuleNlu.RailCategory.Catering -> "Charged above MRP for food or water"
    RuleNlu.RailCategory.Staff -> "Staff demanding money"
    RuleNlu.RailCategory.Berth -> "Reserved berth occupied, person refuses to move"
    RuleNlu.RailCategory.LostItem -> "Item left behind under the berth"
    RuleNlu.RailCategory.Medical -> "Passenger unwell, needs doctor at next station"
    RuleNlu.RailCategory.Security -> "Security threat in the coach, please send RPF"
    RuleNlu.RailCategory.WomenSafety -> "Woman alone being harassed by co-passenger"
}.let { default -> if (problem.isNotBlank() && RuleNlu.railCategory(problem) == category && problem.length > 12 && !problem.startsWith("No water in coach")) problem else default }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RailSmsScreen(onBack: () -> Unit, onClose: () -> Unit, onSent: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope { Dispatchers.Main.immediate }
    val fields = remember { collectedFields(Topic.Rail) }
    val profile by ServiceLocator.profile.profile.collectAsState()
    val problem = fields.value("problem")
    var category by remember { mutableStateOf(RuleNlu.railCategory(problem)) }
    val pnr = fields.value("pnr")
    val train = fields.value("train").substringBefore(" ")
    val coach = fields.value("coach").substringBefore(" ·").trim()
    val berth = fields.value("coach").substringAfter("· ", "").trim()
    val mobile = profile?.phone.orEmpty()
    val sms = RuleNlu.railSms(category, pnr, train, coach, berth, issueLine(category, problem), mobile)
        .let { if (mobile.isBlank()) it.substringBefore(". Mob") + "." else it }
    var showCall by remember { mutableStateOf(false) }
    var emergency by remember { mutableStateOf(false) }

    BsScreen(
        topBar = { ToolHeader("Using rail complaint tools", onBack, onClose) },
        spacing = 12.dp,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
        footer = {
            BsButton("Open SMS app", icon = BsIcon.Send, onClick = {
                Intents.sms(context, "139", sms)
                scope.launch {
                    val all = fields + CaseField("sms", "SMS to 139", sms)
                    ServiceLocator.cases.fileCase(CaseType.Rail, all).onSuccess {
                        VoiceSessionService.stop(context)
                        Sessions.end()
                        onSent(it.id)
                    }
                }
            })
            BsButton("Call 139 instead", icon = BsIcon.Phone, type = ButtonType.Secondary, onClick = { if (category.callFirst) emergency = true else showCall = true })
            Text("Opens your SMS app with 139 and the text filled in. You tap Send.", style = BsType.Caption, color = BsColors.TextMuted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        },
    ) {
        Text("What's the problem?", style = BsType.Subheading, color = BsColors.TextPrimary, modifier = Modifier.enterAnimation(0))
        FlowRow(Modifier.fillMaxWidth().enterAnimation(1), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            RuleNlu.RailCategory.entries.forEach { c ->
                BsChip(chipLabels.getValue(c), selected = c == category, onClick = {
                    category = c
                    if (c.callFirst) emergency = true
                })
            }
        }
        Column(Modifier.fillMaxWidth().enterAnimation(2).panelShadow(BsRadius.Lg).background(BsColors.SurfaceCard, BsRadius.Lg).padding(6.dp)) {
            SlotRow("PNR", pnr.ifBlank { "Not given · train and date used instead" }, if (pnr.isBlank()) SlotState.Pending else SlotState.Filled)
            SlotRow("Train · Coach · Berth", listOf(train, coach, berth).filter { it.isNotBlank() }.joinToString(" · "), SlotState.Filled)
        }
        Column(
            Modifier.fillMaxWidth().enterAnimation(3).panelShadow(BsRadius.Lg).background(BsColors.SurfaceCard, BsRadius.Lg).padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BsIconImage(BsIcon.Message, tint = BsColors.Blue, size = 16.dp)
                Text("  SMS to 139", style = BsType.Label, color = BsColors.TextPrimary, modifier = Modifier.weight(1f))
                Text("${sms.length} / 160 · 1 SMS", style = BsType.Caption, color = if (sms.length <= 160) BsColors.Green else BsColors.Red)
            }
            Box(
                Modifier.fillMaxWidth().background(BsColors.BlueBg, RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp, bottomEnd = 14.dp, bottomStart = 4.dp)).padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Text(sms, style = BsType.Body, color = BsColors.TextPrimary)
            }
        }
    }
    if (showCall) {
        CallConfirmSheet(
            com.bolosahayak.app.feature.common.railCall(listOf("PNR $pnr", "Train $train · Coach $coach · Berth $berth")),
            onDismiss = { showCall = false },
        )
    }
    if (emergency) {
        RailEmergencySheet(
            Sessions.current?.state?.value?.takeIf { it.topic == Topic.Rail } ?: SessionState(Topic.Rail, Language.Hindi),
            onDismiss = { emergency = false },
        )
    }
}

/* ------------------------------------------------------------------ 12 Crop claim deadline */

@Composable
fun CropDeadlineScreen(caseId: String, onBack: () -> Unit, onClose: () -> Unit, onPhotos: () -> Unit, onCalled: () -> Unit = {}) {
    val context = LocalContext.current
    val case by remember(caseId) { ServiceLocator.cases.case(caseId) }.collectAsState(initial = null)
    val fields = case?.fields ?: collectedFields(Topic.Crop)
    val deadline = case?.deadlineAt ?: (System.currentTimeMillis() + TimeUnit.HOURS.toMillis(51))
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now = System.currentTimeMillis()
        }
    }
    LaunchedEffect(case?.id) {
        val c = case ?: return@LaunchedEffect
        if (c.deadlineAt != null) scheduleCaseReminder(context, c)
    }
    val remaining = (deadline - now).coerceAtLeast(0)
    val hours = TimeUnit.MILLISECONDS.toHours(remaining)
    val minutes = TimeUnit.MILLISECONDS.toMinutes(remaining) % 60
    val fraction = (remaining.toFloat() / TimeUnit.HOURS.toMillis(72)).coerceIn(0f, 1f)
    val ring = remember { Animatable(0f) }
    LaunchedEffect(fraction) { ring.animateTo(fraction, tween(1100, easing = FastOutSlowInEasing)) }
    val photos = fields.value("photos").filter(Char::isDigit).toIntOrNull() ?: PhotoStore.count
    var showCall by remember { mutableStateOf(false) }
    // "Wheat · hailstorm" (one slot in the chat) or older separate crop/cause fields.
    val cropLine = fields.value("crop").let { c ->
        when {
            c.contains("·") -> c
            c.isNotBlank() -> c + (fields.value("cause").takeIf { it.isNotBlank() }?.let { " · ${it.lowercase()}" } ?: "")
            else -> "Wheat · hailstorm"
        }
    }
    val cause = cropLine.substringAfter("· ", "hailstorm")

    BsScreen(
        topBar = { ToolHeader("Using crop claim tools", onBack, onClose) },
        spacing = 12.dp,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
        footer = {
            BsButton("Call 14447", icon = BsIcon.Phone, onClick = { showCall = true })
            BsButton("Open Crop Insurance app", icon = BsIcon.Link, type = ButtonType.Secondary, onClick = {
                Intents.openAppOrStore(context, "in.farmguide.farmerapp.central", "https://pmfby.gov.in")
            })
        },
    ) {
        Row(
            Modifier.fillMaxWidth().enterAnimation(0).panelShadow(BsRadius.Lg).background(BsColors.SurfaceCard, BsRadius.Lg).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(Modifier.size(88.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(88.dp)) {
                    val stroke = 10.dp.toPx()
                    val inset = stroke / 2
                    val arcSize = Size(size.width - stroke, size.height - stroke)
                    drawArc(BsColors.BrandSoft, 0f, 360f, false, topLeft = Offset(inset, inset), size = arcSize, style = Stroke(stroke))
                    drawArc(BsColors.BrandPrimary, -90f, 360f * ring.value, false, topLeft = Offset(inset, inset), size = arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
                }
                Text("${hours}h", style = BsType.Heading, color = BsColors.TextPrimary)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Report within 72 hours", style = BsType.Subheading, color = BsColors.TextPrimary)
                Text(
                    if (remaining > 0) "$hours h $minutes m left · by ${SimpleDateFormat("d MMM, h:mm a", Locale.ENGLISH).format(Date(deadline))}" else "Window closed · call 14447 anyway",
                    style = BsType.Label,
                    color = BsColors.BrandPrimaryStrong,
                )
                Text("${cause.replaceFirstChar { it.uppercase() }} is a local calamity, so it must be reported soon.", style = BsType.Caption, color = BsColors.TextSecondary)
            }
        }
        Column(Modifier.fillMaxWidth().enterAnimation(1).panelShadow(BsRadius.Lg).background(BsColors.SurfaceCard, BsRadius.Lg).padding(6.dp)) {
            SlotRow("Crop · calamity", cropLine, SlotState.Filled)
            SlotRow("Date of loss", absoluteWhen(fields.value("when")).ifBlank { "2 Dec 2026, around 6 PM" }, SlotState.Filled)
            SlotRow("Village", fields.value("village").ifBlank { "Rampur, Barabanki (UP)" }, SlotState.Filled)
            val policy = fields.value("policy")
            SlotRow("Policy / application no.", policy.ifBlank { "Not asked yet" }, if (policy.isBlank()) SlotState.Pending else SlotState.Filled)
        }
        Column(
            Modifier.fillMaxWidth().enterAnimation(2).panelShadow(BsRadius.Lg).background(BsColors.SurfaceCard, BsRadius.Lg).padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Damage photos", style = BsType.Label, color = BsColors.TextPrimary, modifier = Modifier.weight(1f))
                StatusPill("${photos.coerceAtMost(3)} of 3", if (photos >= 3) Tone.Green else Tone.Orange)
            }
            PhotoSlots(photos, onPhotos)
        }
    }
    if (showCall) {
        CallConfirmSheet(cropCall(listOf(cropLine, "Date of loss and village", "Policy or application number if you have it")), onDismiss = { showCall = false }, onCalled = onCalled)
    }
}

val PhotoShots = listOf("Whole field", "Close-up", "On the ground")

@Composable
fun PhotoSlots(filled: Int, onAdd: () -> Unit) {
    Row(Modifier.fillMaxWidth().pressable(pressedScale = 0.98f, onClickLabel = "Add damage photos", onClick = onAdd), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PhotoShots.forEachIndexed { i, label ->
            val done = i < filled
            var m = Modifier.weight(1f).height(64.dp)
            m = if (done) m.background(BsColors.GreenBg, BsRadius.Sm) else m.border(1.5.dp, BsColors.BorderStrong, BsRadius.Sm)
            Column(m, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) {
                BsIconImage(BsIcon.Camera, tint = if (done) BsColors.Green else BsColors.TextMuted, size = 20.dp)
                Text(if (done || i == filled) (if (done) label else "Add") else label, style = BsType.Micro, color = if (done) BsColors.Green else BsColors.TextMuted)
            }
        }
    }
}
