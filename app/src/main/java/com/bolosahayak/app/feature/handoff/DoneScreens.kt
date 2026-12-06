package com.bolosahayak.app.feature.handoff

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bolosahayak.app.core.designsystem.components.BsBottomSheet
import com.bolosahayak.app.core.designsystem.components.BsButton
import com.bolosahayak.app.core.designsystem.components.BsDivider
import com.bolosahayak.app.core.designsystem.components.BsIcon
import com.bolosahayak.app.core.designsystem.components.BsIconButton
import com.bolosahayak.app.core.designsystem.components.BsIconImage
import com.bolosahayak.app.core.designsystem.components.BsScreen
import com.bolosahayak.app.core.designsystem.components.BsTopBar
import com.bolosahayak.app.core.designsystem.components.ButtonType
import com.bolosahayak.app.core.designsystem.components.IconTile
import com.bolosahayak.app.core.designsystem.components.LogoMark
import com.bolosahayak.app.core.designsystem.components.StatusPill
import com.bolosahayak.app.core.designsystem.components.enterAnimation
import com.bolosahayak.app.core.designsystem.components.pressable
import com.bolosahayak.app.core.designsystem.theme.BsColors
import com.bolosahayak.app.core.designsystem.theme.BsRadius
import com.bolosahayak.app.core.designsystem.theme.BsType
import com.bolosahayak.app.core.designsystem.theme.Tone
import com.bolosahayak.app.core.designsystem.theme.cardShadow
import com.bolosahayak.app.core.designsystem.theme.panelShadow
import com.bolosahayak.app.data.device.ComplaintPdf
import com.bolosahayak.app.data.device.Intents
import com.bolosahayak.app.data.device.Reminders
import com.bolosahayak.app.data.model.CaseItem
import com.bolosahayak.app.data.model.CaseType
import com.bolosahayak.app.data.model.Topic
import com.bolosahayak.app.di.ServiceLocator
import com.bolosahayak.app.feature.assistant.Sessions
import com.bolosahayak.app.feature.common.RecentCalls
import com.bolosahayak.app.feature.common.fullDate
import com.bolosahayak.app.feature.common.scheduleCaseReminder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/* ------------------------------------------------------------------ 27 Crop photo review */

private data class Shot(val title: String, val hint: String)

private val shots = listOf(
    Shot("Whole field", "Stand at the edge so the whole field shows"),
    Shot("Close-up of damaged ears", "Hold the phone close to the crop"),
    Shot("Hailstones on the ground", "Or water, silt — whatever caused the damage"),
)

private class PhotoCheck(val bitmap: Bitmap?, val dark: Boolean)

/** Decodes a small thumbnail and checks brightness on the device (nothing is uploaded here). */
@Composable
private fun rememberPhotoCheck(uri: Uri?): PhotoCheck? {
    val context = LocalContext.current
    val state by produceState<PhotoCheck?>(null, uri) {
        value = if (uri == null) null else withContext(Dispatchers.IO) {
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                var sample = 1
                while (bounds.outWidth / sample > 320 || bounds.outHeight / sample > 320) sample *= 2
                val bmp = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
                PhotoCheck(bmp, bmp?.let(::isDark) ?: false)
            }.getOrNull() ?: PhotoCheck(null, false)
        }
    }
    return state
}

private fun isDark(b: Bitmap): Boolean {
    val step = maxOf(1, minOf(b.width, b.height) / 24)
    var sum = 0.0
    var n = 0
    var y = 0
    while (y < b.height) {
        var x = 0
        while (x < b.width) {
            val p = b.getPixel(x, y)
            sum += (0.299 * ((p shr 16) and 0xFF) + 0.587 * ((p shr 8) and 0xFF) + 0.114 * (p and 0xFF)) / 255.0
            n++
            x += step
        }
        y += step
    }
    return n > 0 && sum / n < 0.28
}

/**
 * 27 Crop photo review. Photos come from the Android Photo Picker or the camera app, so the app
 * needs no storage or camera permission. With [caseId] it updates a saved claim; without, it
 * finishes the live crop conversation and files the claim.
 */
@Composable
fun CropPhotosScreen(caseId: String?, onBack: () -> Unit, onClose: () -> Unit, onDone: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope { Dispatchers.Main.immediate }
    var target by remember { mutableStateOf<Int?>(null) }
    var chooser by remember { mutableStateOf<Int?>(null) }
    var pendingCamera by remember { mutableStateOf<Uri?>(null) }
    var busy by remember { mutableStateOf(false) }

    val pickOne = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val i = target
        if (uri != null && i != null) PhotoStore.slots[i] = uri
    }
    val pickMany = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(3)) { uris ->
        if (uris.isNotEmpty()) PhotoStore.addAll(uris)
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val i = target
        val uri = pendingCamera
        if (ok && i != null && uri != null) PhotoStore.slots[i] = uri
    }
    fun takePhoto(i: Int) {
        target = i
        val dir = File(context.cacheDir, "shared/photos").apply { mkdirs() }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", File(dir, "crop_${i}_${System.currentTimeMillis()}.jpg"))
        pendingCamera = uri
        runCatching { camera.launch(uri) }.onFailure { Toast.makeText(context, "No camera app found", Toast.LENGTH_SHORT).show() }
    }
    val count = PhotoStore.count

    BsScreen(
        topBar = { ToolHeader("Crop claim photos", onBack, onClose) },
        footer = {
            BsButton(
                when (count) { 0 -> "Add at least one photo"; 1 -> "Use this photo"; else -> "Use these $count photos" },
                icon = BsIcon.Check, enabled = count > 0, loading = busy, modifier = Modifier.fillMaxWidth(),
                onClick = {
                    busy = true
                    scope.launch {
                        val value = "$count photos"
                        val id = if (caseId != null) {
                            ServiceLocator.cases.updateField(caseId, "photos", "Photos", value)
                            caseId
                        } else {
                            Sessions.current?.editSlot("photos", value)
                            val fields = collectedFields(Topic.Crop).map { if (it.key == "photos") it.copy(value = value) else it }
                            val c = ServiceLocator.cases.fileCase(CaseType.Crop, fields).getOrNull()
                            Sessions.end()
                            c?.let { scheduleCaseReminder(context, it) }
                            c?.id
                        }
                        busy = false
                        if (id != null) onDone(id) else Toast.makeText(context, "Could not save. Try again.", Toast.LENGTH_SHORT).show()
                    }
                },
            )
            Row(
                Modifier.fillMaxWidth().pressable { pickMany.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }.padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BsIconImage(BsIcon.Camera, tint = BsColors.BrandPrimary, size = 18.dp)
                Text("Add from gallery", style = BsType.Subheading, color = BsColors.BrandPrimary)
            }
            Text(
                "Photos are chosen with Android's photo picker. We never see your other photos.",
                style = BsType.Caption, color = BsColors.TextMuted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
            )
        },
        spacing = 12.dp,
    ) {
        Column(Modifier.enterAnimation(0), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Check your photos", style = BsType.Title, color = BsColors.TextPrimary)
            Text("The insurer needs clear proof of the damage.", style = BsType.BodyRegular, color = BsColors.TextSecondary)
        }
        shots.forEachIndexed { i, shot ->
            PhotoRow(i, shot, PhotoStore.slots[i], Modifier.enterAnimation(i + 1)) { chooser = i }
        }
        Row(
            Modifier.fillMaxWidth().enterAnimation(4).background(BsColors.BrandSoft, BsRadius.Md).padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            BsIconImage(BsIcon.Sparkle, tint = BsColors.BrandPrimary, size = 16.dp)
            Text(
                "Tip: take one photo with a landmark, like your tubewell or a tree, so the field can be identified.",
                style = BsType.Caption, color = BsColors.TextPrimary,
            )
        }
    }

    chooser?.let { i ->
        BsBottomSheet(onDismiss = { chooser = null }) {
            Text(shots[i].title, style = BsType.Heading, color = BsColors.TextPrimary)
            Text(shots[i].hint, style = BsType.BodyRegular, color = BsColors.TextSecondary, textAlign = TextAlign.Center)
            BsButton("Take a photo", icon = BsIcon.Camera, modifier = Modifier.fillMaxWidth(), onClick = { chooser = null; takePhoto(i) })
            BsButton("Choose from gallery", type = ButtonType.Secondary, icon = BsIcon.Folder, modifier = Modifier.fillMaxWidth(), onClick = {
                chooser = null
                target = i
                pickOne.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            })
            if (PhotoStore.slots[i] != null) {
                BsButton("Remove photo", type = ButtonType.Ghost, icon = BsIcon.Trash, modifier = Modifier.fillMaxWidth(), onClick = { PhotoStore.slots[i] = null; chooser = null })
            }
        }
    }
}

@Composable
private fun PhotoRow(index: Int, shot: Shot, uri: Uri?, modifier: Modifier = Modifier, onRetake: () -> Unit) {
    val check = rememberPhotoCheck(uri)
    Row(
        modifier
            .fillMaxWidth()
            .cardShadow(BsRadius.Md)
            .background(BsColors.SurfaceCard, BsRadius.Md)
            .pressable(pressedScale = 0.98f, onClickLabel = if (uri == null) "Add photo" else "Retake photo", onClick = onRetake)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(width = 64.dp, height = 52.dp).clip(BsRadius.Sm).background(if (uri == null) BsColors.SurfaceSunken else Color(0xFF8DB36B)),
            contentAlignment = Alignment.Center,
        ) {
            val bmp = check?.bitmap
            AnimatedContent(bmp, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "thumb-$index") { b ->
                if (b != null) Image(b.asImageBitmap(), contentDescription = shot.title, contentScale = ContentScale.Crop, modifier = Modifier.size(width = 64.dp, height = 52.dp))
                else BsIconImage(BsIcon.Camera, tint = if (uri == null) BsColors.TextMuted else Color.White, size = 20.dp)
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(shot.title, style = BsType.Label, color = BsColors.TextPrimary)
            when {
                uri == null -> Text("Not added yet", style = BsType.Caption, color = BsColors.TextMuted)
                check == null -> Text("Checking…", style = BsType.Caption, color = BsColors.TextMuted)
                check.dark -> Text("A bit dark — retake in daylight", style = BsType.Caption, color = BsColors.BrandPrimaryStrong)
                else -> Text("Looks clear", style = BsType.Caption, color = BsColors.Green)
            }
        }
        Text(if (uri == null) "Add" else "Retake", style = BsType.Label, color = BsColors.BrandPrimary)
    }
}

/* ------------------------------------------------------------------ 30 All done */

private data class NextStep(val icon: BsIcon, val tone: Tone, val title: String, val note: String)

/** 30 All done — what happens next, and the case reference to keep. */
@Composable
fun AllDoneScreen(caseId: String, onViewCase: () -> Unit, onHome: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val case by remember(caseId) { ServiceLocator.cases.case(caseId) }.collectAsStateWithLifecycle(initialValue = null)
    val pop = remember { Animatable(0.3f) }
    LaunchedEffect(Unit) { pop.animateTo(1f, spring(dampingRatio = 0.42f, stiffness = Spring.StiffnessLow)) }
    val followUp = remember {
        Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, 2); set(Calendar.HOUR_OF_DAY, 10); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0) }.timeInMillis
    }
    LaunchedEffect(case?.id) {
        val c = case ?: return@LaunchedEffect
        if (c.type == CaseType.Crop) scheduleCaseReminder(context, c)
        else Reminders.schedule(
            context, c.id,
            if (c.type == CaseType.Fraud) "Talk to your bank today" else "Check Rail Madad's reply",
            if (c.type == CaseType.Fraud) "Ask your bank about the frozen amount. Case ${c.referenceNo}." else "Look for the SMS reply from 139. Case ${c.referenceNo}.",
            deadlineAt = followUp, leadMs = 0, callNumber = if (c.type == CaseType.Fraud) null else "139",
        )
    }
    val steps = case?.let { stepsFor(it, followUp) }.orEmpty()

    BsScreen(
        footer = {
            BsButton("View case", modifier = Modifier.fillMaxWidth(), onClick = onViewCase)
            BsButton("Back to home", type = ButtonType.Ghost, modifier = Modifier.fillMaxWidth(), onClick = onHome)
        },
        horizontalAlignment = Alignment.CenterHorizontally,
        spacing = 14.dp,
    ) {
        Spacer(Modifier.height(16.dp))
        Box(Modifier.size(96.dp).scale(pop.value).background(BsColors.GreenBg, BsRadius.Pill), contentAlignment = Alignment.Center) {
            Box(Modifier.size(60.dp).background(BsColors.Green, BsRadius.Pill), contentAlignment = Alignment.Center) {
                BsIconImage(BsIcon.Check, tint = Color.White, size = 30.dp)
            }
        }
        Text("Done! Here is what happens next", style = BsType.Title, color = BsColors.TextPrimary, textAlign = TextAlign.Center, modifier = Modifier.enterAnimation(1))
        Column(
            Modifier.fillMaxWidth().enterAnimation(2).panelShadow(BsRadius.Lg).background(BsColors.SurfaceCard, BsRadius.Lg).padding(horizontal = 14.dp, vertical = 4.dp),
        ) {
            steps.forEachIndexed { i, s ->
                if (i > 0) BsDivider()
                Row(Modifier.padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconTile(s.icon, s.tone, size = 32.dp, iconSize = 16.dp, shape = BsRadius.Sm)
                    Column(Modifier.weight(1f)) {
                        Text(s.title, style = BsType.Label, color = BsColors.TextPrimary)
                        Text(s.note, style = BsType.Caption, color = BsColors.TextSecondary)
                    }
                }
            }
        }
        case?.let { c ->
            Row(
                Modifier.fillMaxWidth().enterAnimation(3).background(BsColors.BrandSoft, BsRadius.Md).padding(start = 14.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Case saved", style = BsType.Caption, color = BsColors.TextSecondary)
                    Text(c.referenceNo, style = BsType.Heading, color = BsColors.BrandPrimaryStrong)
                }
                BsIconButton(BsIcon.Copy, contentDescription = "Copy case number", onClick = {
                    clipboard.setText(AnnotatedString(c.referenceNo))
                    Toast.makeText(context, "${c.referenceNo} copied", Toast.LENGTH_SHORT).show()
                })
            }
        }
    }
}

private fun stepsFor(c: CaseItem, followUp: Long): List<NextStep> {
    val time = { t: Long -> SimpleDateFormat("h:mm a", Locale.ENGLISH).format(Date(t)) }
    val day = SimpleDateFormat("d MMM, h:mm a", Locale.ENGLISH).format(Date(followUp))
    val called = RecentCalls.lastCall(c.type.helpline)
    val call = if (called != null) NextStep(BsIcon.Phone, Tone.Green, "You called ${c.type.helpline}", "${time(called)} · from BoloSahayak")
    else NextStep(BsIcon.Phone, Tone.Orange, "Call ${c.type.helpline} if you have not", "${c.type.label} helpline")
    return when (c.type) {
        CaseType.Fraud -> listOf(
            call,
            NextStep(BsIcon.File, Tone.Green, "Complaint filed on cybercrime.gov.in", "Acknowledgement by SMS or email"),
            NextStep(BsIcon.Bell, Tone.Yellow, "Reminder: talk to your bank", day),
        )
        CaseType.Crop -> listOf(
            NextStep(BsIcon.Camera, Tone.Green, "Damage photos saved", c.fields.firstOrNull { it.key == "photos" }?.value ?: "With your claim"),
            call,
            NextStep(BsIcon.Bell, Tone.Yellow, "Reminder before the 72-hour window closes", c.deadlineAt?.let { fullDate(it - 24 * 3_600_000L) } ?: day),
        )
        CaseType.Rail -> listOf(
            NextStep(BsIcon.Message, Tone.Green, "SMS sent to 139", "Rail Madad replies by SMS"),
            NextStep(BsIcon.Train, Tone.Blue, "Complaint saved", c.meta.ifBlank { "Train details kept on this phone" }),
            NextStep(BsIcon.Bell, Tone.Yellow, "Reminder: check the reply", day),
        )
    }
}

/* ------------------------------------------------------------------ 32 Complaint PDF preview */

/** 32 Complaint PDF preview — the same layout as the generated PDF. */
@Composable
fun PdfPreviewScreen(caseId: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope { Dispatchers.Main.immediate }
    val case by remember(caseId) { ServiceLocator.cases.case(caseId) }.collectAsStateWithLifecycle(initialValue = null)
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        val c = case
        if (uri != null && c != null) scope.launch {
            val ok = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openOutputStream(uri)?.use { ComplaintPdf.write(c, it) } }.isSuccess }
            Toast.makeText(context, if (ok) "Saved to your phone" else "Could not save", Toast.LENGTH_SHORT).show()
        }
    }
    BsScreen(
        topBar = {
            BsTopBar("Complaint preview", onBack = onBack, trailingIcon = BsIcon.Share, onTrailing = { case?.let { ComplaintPdf.share(context, it) } })
        },
        footer = {
            BsButton("Share PDF", icon = BsIcon.Share, modifier = Modifier.fillMaxWidth(), enabled = case != null, onClick = { case?.let { ComplaintPdf.share(context, it) } })
            BsButton("Save to phone", type = ButtonType.Secondary, icon = BsIcon.File, modifier = Modifier.fillMaxWidth(), enabled = case != null, onClick = {
                case?.let { save.launch("${it.referenceNo}-complaint.pdf") }
            })
        },
        horizontalAlignment = Alignment.CenterHorizontally,
        spacing = 12.dp,
    ) {
        val c = case ?: return@BsScreen
        Column(
            Modifier.fillMaxWidth().enterAnimation(0).cardShadow(BsRadius.Sm).background(Color.White, BsRadius.Sm).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                LogoMark(size = 22.dp)
                Column {
                    Text(
                        androidx.compose.ui.text.buildAnnotatedString {
                            append("Bolo")
                            pushStyle(androidx.compose.ui.text.SpanStyle(color = BsColors.BrandPrimary)); append("Sahayak"); pop()
                        },
                        style = BsType.Label, color = BsColors.TextPrimary,
                    )
                    Text("Bolo, hum sambhal lenge.", style = BsType.Micro.copy(fontSize = androidx.compose.ui.unit.TextUnit(7f, androidx.compose.ui.unit.TextUnitType.Sp)), color = BsColors.TextMuted)
                }
            }
            Box(Modifier.fillMaxWidth().height(2.dp).background(BsColors.BrandPrimary))
            Spacer(Modifier.height(4.dp))
            Text(ComplaintPdf.title(c), style = BsType.Subheading, color = BsColors.TextPrimary)
            Text(ComplaintPdf.prepared(c), style = BsType.Caption, color = BsColors.TextSecondary)
            c.fields.filter { it.value.isNotBlank() && it.key != "story" }.forEach { f ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(f.label, style = BsType.Caption, color = BsColors.TextSecondary, modifier = Modifier.width(92.dp))
                    Text(f.value.replace("  ", " "), style = BsType.Caption, color = BsColors.TextPrimary, modifier = Modifier.weight(1f))
                }
            }
            c.acknowledgementNo?.let {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Ack. no.", style = BsType.Caption, color = BsColors.TextSecondary, modifier = Modifier.width(92.dp))
                    Text(it, style = BsType.Caption, color = BsColors.TextPrimary, modifier = Modifier.weight(1f))
                }
            }
            val story = c.fields.firstOrNull { it.key == "story" }?.value ?: c.summary
            if (story.isNotBlank()) {
                Text("What happened", style = BsType.Label, color = BsColors.TextPrimary, modifier = Modifier.padding(top = 4.dp))
                Text(story, style = BsType.Caption, color = BsColors.TextPrimary)
            }
            BsDivider(Modifier.padding(top = 4.dp))
            Text(ComplaintPdf.footer(c), style = BsType.Micro, color = BsColors.TextMuted)
        }
        StatusPill("Page 1 of 1", Tone.Orange, Modifier.enterAnimation(1))
    }
}
