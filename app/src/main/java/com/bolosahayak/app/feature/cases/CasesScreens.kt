package com.bolosahayak.app.feature.cases

import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bolosahayak.app.core.designsystem.components.ActionRow
import com.bolosahayak.app.core.designsystem.components.BsBottomSheet
import com.bolosahayak.app.core.designsystem.components.BsButton
import com.bolosahayak.app.core.designsystem.components.BsCard
import com.bolosahayak.app.core.designsystem.components.BsChip
import com.bolosahayak.app.core.designsystem.components.BsDivider
import com.bolosahayak.app.core.designsystem.components.BsIcon
import com.bolosahayak.app.core.designsystem.components.BsIconButton
import com.bolosahayak.app.core.designsystem.components.BsIconImage
import com.bolosahayak.app.core.designsystem.components.BsScreen
import com.bolosahayak.app.core.designsystem.components.BsTextField
import com.bolosahayak.app.core.designsystem.components.BsTopBar
import com.bolosahayak.app.core.designsystem.components.ButtonType
import com.bolosahayak.app.core.designsystem.components.IconTile
import com.bolosahayak.app.core.designsystem.components.StatusPill
import com.bolosahayak.app.core.designsystem.components.enterAnimation
import com.bolosahayak.app.core.designsystem.components.pressable
import com.bolosahayak.app.core.designsystem.components.pulse
import com.bolosahayak.app.core.designsystem.theme.BsColors
import com.bolosahayak.app.core.designsystem.theme.BsRadius
import com.bolosahayak.app.core.designsystem.theme.BsType
import com.bolosahayak.app.core.designsystem.theme.Tone
import com.bolosahayak.app.core.designsystem.theme.cardShadow
import com.bolosahayak.app.data.device.Intents
import com.bolosahayak.app.data.model.CaseItem
import com.bolosahayak.app.data.model.CaseStatus
import com.bolosahayak.app.data.model.CaseType
import com.bolosahayak.app.data.model.TimelineStep
import com.bolosahayak.app.data.model.Topic
import com.bolosahayak.app.di.ServiceLocator
import com.bolosahayak.app.feature.common.CallConfirmSheet
import com.bolosahayak.app.feature.common.ReportAnswerSheet
import com.bolosahayak.app.feature.common.cropCall
import com.bolosahayak.app.feature.common.fraudCall
import com.bolosahayak.app.feature.common.fullDate
import com.bolosahayak.app.feature.common.hoursLeft
import com.bolosahayak.app.feature.common.icon
import com.bolosahayak.app.feature.common.isOpen
import com.bolosahayak.app.feature.common.metaLine
import com.bolosahayak.app.feature.common.pill
import com.bolosahayak.app.feature.common.railCall
import com.bolosahayak.app.feature.common.tone
import com.bolosahayak.app.feature.common.topic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

private enum class CaseFilter(val label: String) { All("All"), Open("Open"), Done("Done") }
private enum class CaseSort(val label: String) { Newest("Newest first"), Deadline("Deadline first"), Type("By type") }

/** 13 My cases (tab) · 36 Empty cases. */
@Composable
fun CasesTab(onOpenCase: (CaseItem) -> Unit, onStartTalking: () -> Unit) {
    val cases by ServiceLocator.cases.cases.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf(CaseFilter.All) }
    var sort by rememberSaveable { mutableStateOf(CaseSort.Newest) }
    var sortSheet by remember { mutableStateOf(false) }

    val shown = remember(cases, filter, sort) {
        cases.filter {
            when (filter) {
                CaseFilter.All -> true
                CaseFilter.Open -> it.isOpen
                CaseFilter.Done -> !it.isOpen
            }
        }.let { list ->
            when (sort) {
                CaseSort.Newest -> list.sortedByDescending { it.createdAt }
                CaseSort.Deadline -> list.sortedWith(compareBy<CaseItem> { it.deadlineAt ?: Long.MAX_VALUE }.thenByDescending { it.createdAt })
                CaseSort.Type -> list.sortedWith(compareBy<CaseItem> { it.type.ordinal }.thenByDescending { it.createdAt })
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp).enterAnimation(0),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("My cases", style = BsType.Title, color = BsColors.TextPrimary)
                if (cases.isNotEmpty()) {
                    Text(
                        "${cases.size} ${if (cases.size == 1) "case" else "cases"} · saved on this phone",
                        style = BsType.Caption, color = BsColors.TextSecondary,
                    )
                }
            }
            if (cases.isNotEmpty()) BsIconButton(BsIcon.Sliders, onClick = { sortSheet = true }, contentDescription = "Sort cases")
        }

        if (cases.isEmpty()) {
            EmptyCases(onStartTalking, Modifier.weight(1f))
            return@Column
        }

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp).enterAnimation(1),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CaseFilter.entries.forEach { f ->
                val count = when (f) {
                    CaseFilter.All -> cases.size
                    CaseFilter.Open -> cases.count { it.isOpen }
                    CaseFilter.Done -> cases.count { !it.isOpen }
                }
                BsChip(if (f == CaseFilter.All) f.label else "${f.label} · $count", selected = filter == f, onClick = { filter = f })
            }
        }

        AnimatedContent(
            targetState = shown.isEmpty(),
            transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(120)) },
            modifier = Modifier.weight(1f),
            label = "cases-list",
        ) { empty ->
            if (empty) {
                Column(
                    Modifier.fillMaxSize().padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
                ) {
                    IconTile(BsIcon.Folder, Tone.Gray, size = 48.dp, iconSize = 24.dp)
                    Text(if (filter == CaseFilter.Open) "Nothing open right now" else "Nothing finished yet", style = BsType.Subheading, color = BsColors.TextPrimary)
                    Text("Switch to All to see every case.", style = BsType.Caption, color = BsColors.TextSecondary)
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp, top = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(shown, key = { it.id }) { item ->
                        CaseCard(item, onClick = { onOpenCase(item) }, modifier = Modifier.animateItem())
                    }
                }
            }
        }
    }

    if (sortSheet) {
        BsBottomSheet(onDismiss = { sortSheet = false }) {
            Text("Sort cases", style = BsType.Heading, color = BsColors.TextPrimary, modifier = Modifier.fillMaxWidth())
            CaseSort.entries.forEach { s ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(if (s == sort) BsColors.BrandSoft else Color.Transparent, BsRadius.Md)
                        .pressable(pressedScale = 0.98f) { sort = s; sortSheet = false }
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(s.label, style = BsType.Body, color = BsColors.TextPrimary, modifier = Modifier.weight(1f))
                    if (s == sort) BsIconImage(BsIcon.Check, tint = BsColors.BrandPrimary, size = 18.dp)
                }
            }
        }
    }
}

/** Figma "Case card": tile, title, type, status pill · divider · clock + meta line. */
@Composable
fun CaseCard(item: CaseItem, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val (pillLabel, pillTone) = item.pill()
    val shape = BsRadius.Lg
    Column(
        modifier
            .fillMaxWidth()
            .cardShadow(shape)
            .background(BsColors.SurfaceCard, shape)
            .pressable(pressedScale = 0.98f, onClickLabel = "Open case", onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconTile(item.type.icon, item.type.tone)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(item.title, style = BsType.Label, color = BsColors.TextPrimary, maxLines = 2)
                Text(item.type.label, style = BsType.Caption, color = BsColors.TextSecondary)
            }
            StatusPill(pillLabel, pillTone)
        }
        BsDivider()
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            BsIconImage(BsIcon.Clock, tint = BsColors.TextMuted, size = 14.dp)
            Text(item.metaLine(), style = BsType.Caption, color = BsColors.TextSecondary, maxLines = 1)
        }
    }
}

/** 36 Empty cases. */
@Composable
private fun EmptyCases(onStartTalking: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        IconTile(BsIcon.Folder, Tone.Purple, size = 64.dp, iconSize = 30.dp, shape = BsRadius.Md, modifier = Modifier.enterAnimation(0).pulse(min = 0.97f, max = 1.03f, durationMs = 1600))
        Text("No cases yet", style = BsType.Heading, color = BsColors.TextPrimary, modifier = Modifier.enterAnimation(1))
        Text(
            "When I help you report something, it shows up here with its deadlines and reference numbers.",
            style = BsType.BodyRegular, color = BsColors.TextSecondary, textAlign = TextAlign.Center,
            modifier = Modifier.enterAnimation(2),
        )
        BsButton("Start talking", onClick = onStartTalking, icon = BsIcon.Mic, modifier = Modifier.padding(top = 8.dp).enterAnimation(3))
        Box(Modifier.height(48.dp))
    }
}

/** 14 Case detail. */
@Composable
fun CaseDetailScreen(
    caseId: String,
    onBack: () -> Unit,
    onFinishCropClaim: (String) -> Unit,
    onPdf: (String) -> Unit,
    onContinue: (Topic) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope { Dispatchers.Main.immediate }
    val case by remember(caseId) { ServiceLocator.cases.case(caseId) }.collectAsStateWithLifecycle(initialValue = null)
    var ackSheet by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf(false) }
    var call by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current

    val item = case
    BsScreen(
        topBar = {
            BsTopBar(
                title = item?.let { "Case ${it.referenceNo}" } ?: "Case",
                onBack = onBack,
                trailingIcon = if (item != null) BsIcon.Share else null,
                onTrailing = { item?.let { Intents.share(context, "Case ${it.referenceNo}", shareText(it)) } },
            )
        },
        footer = if (item == null) null else {
            {
                BsButton(
                    if (item.acknowledgementNo == null) "Add acknowledgement number" else "Change acknowledgement number",
                    onClick = { ackSheet = true },
                    icon = BsIcon.Edit,
                    modifier = Modifier.fillMaxWidth(),
                )
                BsButton(
                    "Report a problem with this answer",
                    onClick = { report = true },
                    type = ButtonType.Ghost,
                    icon = BsIcon.Flag,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        spacing = 12.dp,
    ) {
        if (item == null) {
            Text("This case is no longer on this phone.", style = BsType.Body, color = BsColors.TextSecondary, modifier = Modifier.padding(top = 24.dp))
            return@BsScreen
        }
        val (pillLabel, pillTone) = item.pill()
        BsCard(Modifier.enterAnimation(0), padding = PaddingValues(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                IconTile(item.type.icon, item.type.tone)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(item.title, style = BsType.Subheading, color = BsColors.TextPrimary)
                    Text("${item.type.label} · reported ${fullDate(item.createdAt)}", style = BsType.Caption, color = BsColors.TextSecondary)
                }
                StatusPill(pillLabel, pillTone)
            }
        }

        val deadline = item.deadlineAt
        if (item.type == CaseType.Crop && deadline != null && hoursLeft(deadline) > 0 && item.status != CaseStatus.Filed) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .enterAnimation(1)
                    .background(BsColors.BrandSoft, BsRadius.Md)
                    .border(BorderStroke(1.dp, BsColors.BrandPrimary.copy(alpha = 0.4f)), BsRadius.Md)
                    .pressable(pressedScale = 0.98f) { onFinishCropClaim(item.id) }
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                BsIconImage(BsIcon.Clock, tint = BsColors.BrandPrimaryStrong, size = 20.dp, modifier = Modifier.pulse())
                Column(Modifier.weight(1f)) {
                    Text("${hoursLeft(deadline)} hours left to finish", style = BsType.Label, color = BsColors.BrandPrimaryStrong)
                    Text("Add the last photo and tell 14447", style = BsType.Caption, color = BsColors.TextSecondary)
                }
                BsIconImage(BsIcon.ChevronRight, tint = BsColors.BrandPrimaryStrong, size = 18.dp)
            }
        }

        if (item.timeline.isNotEmpty()) {
            BsCard(Modifier.enterAnimation(2), spacing = 0.dp) {
                Text("What has happened", style = BsType.Subheading, color = BsColors.TextPrimary, modifier = Modifier.padding(bottom = 14.dp))
                item.timeline.forEachIndexed { i, step ->
                    TimelineRow(step, isLast = i == item.timeline.lastIndex, index = i)
                }
            }
        }

        AnimatedVisibility(item.acknowledgementNo != null, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
            BsCard(padding = PaddingValues(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    IconTile(BsIcon.Check, Tone.Green, size = 36.dp, iconSize = 18.dp)
                    Column(Modifier.weight(1f)) {
                        Text("Acknowledgement no.", style = BsType.Caption, color = BsColors.TextSecondary)
                        Text(item.acknowledgementNo.orEmpty(), style = BsType.Subheading, color = BsColors.TextPrimary)
                    }
                    BsIconButton(BsIcon.Copy, onClick = {
                        clipboard.setText(AnnotatedString(item.acknowledgementNo.orEmpty()))
                        Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
                    }, contentDescription = "Copy acknowledgement number")
                }
            }
        }

        if (item.fields.isNotEmpty()) {
            BsCard(Modifier.enterAnimation(3), spacing = 10.dp) {
                Text("Details you gave", style = BsType.Subheading, color = BsColors.TextPrimary)
                item.fields.filter { it.value.isNotBlank() }.forEachIndexed { i, f ->
                    if (i > 0) BsDivider()
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(f.label, style = BsType.Caption, color = BsColors.TextSecondary)
                        Text(f.value, style = BsType.Label, color = BsColors.TextPrimary)
                    }
                }
            }
        }

        Column(Modifier.enterAnimation(4), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (item.status == CaseStatus.Draft) {
                ActionRow(item.type.icon, item.type.tone, "Continue with Sahayak", "Pick up where you stopped", onClick = { onContinue(item.type.topic) })
            }
            if (item.type == CaseType.Fraud && item.status != CaseStatus.Draft) {
                ActionRow(BsIcon.File, Tone.Blue, "Complaint PDF", "Show or share the complaint you filed", onClick = { onPdf(item.id) })
            }
            ActionRow(BsIcon.Phone, Tone.Orange, "Call ${item.type.helpline}", item.type.label + " helpline", onClick = { call = true })
        }

        Text(
            "Delete this case",
            style = BsType.Label,
            color = BsColors.Red,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().pressable { confirmDelete = true }.padding(12.dp),
        )
    }

    if (ackSheet && item != null) {
        AcknowledgementSheet(item.acknowledgementNo.orEmpty(), onDismiss = { ackSheet = false }) { number ->
            scope.launch {
                ServiceLocator.cases.addAcknowledgement(item.id, number)
                ackSheet = false
                Toast.makeText(context, "Saved to case ${item.referenceNo}", Toast.LENGTH_SHORT).show()
            }
        }
    }
    if (report && item != null) ReportAnswerSheet(item.summary.ifBlank { item.title }, onDismiss = { report = false })
    if (call && item != null) {
        val ready = listOf("Case ${item.referenceNo}") + item.fields.take(3).map { "${it.label}: ${it.value}" }
        val req = when (item.type) {
            CaseType.Fraud -> fraudCall(ready, fromChat = false)
            CaseType.Crop -> cropCall(ready)
            CaseType.Rail -> railCall(ready)
        }
        CallConfirmSheet(req, onDismiss = { call = false })
    }
    if (confirmDelete && item != null) {
        BsBottomSheet(onDismiss = { confirmDelete = false }) {
            IconTile(BsIcon.Trash, Tone.Red, size = 48.dp, iconSize = 24.dp)
            Text("Delete this case?", style = BsType.Heading, color = BsColors.TextPrimary)
            Text(
                "It is removed from this phone. A complaint already filed with ${item.type.helpline} stays with them — note the reference number first.",
                style = BsType.BodyRegular, color = BsColors.TextSecondary, textAlign = TextAlign.Center,
            )
            BsButton("Delete case", type = ButtonType.Danger, icon = BsIcon.Trash, modifier = Modifier.fillMaxWidth(), onClick = {
                scope.launch {
                    ServiceLocator.cases.delete(item.id)
                    confirmDelete = false
                    onBack()
                }
            })
            BsButton("Keep it", type = ButtonType.Secondary, modifier = Modifier.fillMaxWidth(), onClick = { confirmDelete = false })
        }
    }
}

@Composable
private fun TimelineRow(step: TimelineStep, isLast: Boolean, index: Int) {
    val reveal by animateFloatAsState(1f, animationSpec = tween(300, delayMillis = 80 * index), label = "tl")
    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min).alpha(reveal),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.width(22.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
            when {
                step.done -> Box(Modifier.size(22.dp).background(BsColors.Green, BsRadius.Pill), contentAlignment = Alignment.Center) {
                    BsIconImage(BsIcon.Check, tint = Color.White, size = 13.dp)
                }
                step.current -> Box(
                    Modifier.size(22.dp).border(BorderStroke(2.dp, BsColors.BrandPrimary), BsRadius.Pill).background(BsColors.BrandSoft, BsRadius.Pill),
                    contentAlignment = Alignment.Center,
                ) { Box(Modifier.size(8.dp).pulse(min = 0.8f, max = 1.25f).background(BsColors.BrandPrimary, BsRadius.Pill)) }
                else -> Box(Modifier.size(22.dp).background(BsColors.SurfaceCard, BsRadius.Pill).border(BorderStroke(1.5.dp, BsColors.BorderStrong), BsRadius.Pill))
            }
            if (!isLast) {
                Box(
                    Modifier
                        .width(2.dp)
                        .weight(1f)
                        .padding(vertical = 2.dp)
                        .background(if (step.done) BsColors.Green else BsColors.BorderSubtle),
                )
            }
        }
        Column(Modifier.weight(1f).padding(bottom = if (isLast) 0.dp else 16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(step.title, style = BsType.Label, color = if (step.done || step.current) BsColors.TextPrimary else BsColors.TextSecondary)
            if (step.note.isNotBlank()) {
                Text(
                    step.note,
                    style = BsType.Caption,
                    color = when {
                        step.current -> BsColors.BrandPrimaryStrong
                        step.done -> BsColors.TextSecondary
                        else -> BsColors.TextMuted
                    },
                )
            }
        }
    }
}

@Composable
private fun AcknowledgementSheet(current: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var value by rememberSaveable { mutableStateOf(current) }
    val clean = value.trim()
    val valid = clean.length in 4..30 && clean.all { it.isLetterOrDigit() || it == '-' || it == '/' }
    BsBottomSheet(onDismiss = onDismiss) {
        IconTile(BsIcon.Edit, Tone.Orange, size = 48.dp, iconSize = 24.dp)
        Text("Add acknowledgement number", style = BsType.Heading, color = BsColors.TextPrimary)
        Text(
            "The number you got by SMS, email or from the officer. I keep it with this case so you can follow up.",
            style = BsType.BodyRegular, color = BsColors.TextSecondary, textAlign = TextAlign.Center,
        )
        BsTextField(
            label = "Acknowledgement number",
            value = value,
            onValueChange = { value = it.uppercase().take(30) },
            placeholder = "e.g. 31612240001234",
            keyboardType = KeyboardType.Ascii,
            error = if (clean.isNotEmpty() && !valid) "Use letters, numbers, - or /" else null,
            showValidCheck = valid,
            onImeAction = { if (valid) onSave(clean) },
            modifier = Modifier.fillMaxWidth(),
        )
        BsButton("Save", enabled = valid, icon = BsIcon.Check, modifier = Modifier.fillMaxWidth(), onClick = { onSave(clean) })
    }
}

private fun shareText(c: CaseItem): String = buildString {
    appendLine("${c.type.label} — ${c.title}")
    appendLine("Reference: ${c.referenceNo}")
    c.acknowledgementNo?.let { appendLine("Acknowledgement no.: $it") }
    appendLine("Reported: ${fullDate(c.createdAt)}")
    c.fields.filter { it.value.isNotBlank() }.forEach { appendLine("${it.label}: ${it.value}") }
    append("Helpline: ${c.type.helpline}")
}
