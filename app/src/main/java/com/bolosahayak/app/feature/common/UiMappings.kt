package com.bolosahayak.app.feature.common

import com.bolosahayak.app.core.designsystem.components.BsIcon
import com.bolosahayak.app.core.designsystem.theme.Tone
import com.bolosahayak.app.data.model.CaseItem
import com.bolosahayak.app.data.model.CaseStatus
import com.bolosahayak.app.data.model.CaseType
import com.bolosahayak.app.data.model.HelplineCategory
import com.bolosahayak.app.data.model.Topic
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

val CaseType.icon: BsIcon get() = when (this) { CaseType.Fraud -> BsIcon.Shield; CaseType.Crop -> BsIcon.Sprout; CaseType.Rail -> BsIcon.Train }
val CaseType.tone: Tone get() = when (this) { CaseType.Fraud -> Tone.Red; CaseType.Crop -> Tone.Green; CaseType.Rail -> Tone.Blue }
val CaseType.topic: Topic get() = when (this) { CaseType.Fraud -> Topic.Fraud; CaseType.Crop -> Topic.Crop; CaseType.Rail -> Topic.Rail }

val Topic.icon: BsIcon get() = when (this) { Topic.Fraud -> BsIcon.Shield; Topic.Crop -> BsIcon.Sprout; Topic.Rail -> BsIcon.Train; Topic.General -> BsIcon.Sparkle }
val Topic.tone: Tone get() = when (this) { Topic.Fraud -> Tone.Red; Topic.Crop -> Tone.Green; Topic.Rail -> Tone.Blue; Topic.General -> Tone.Orange }
val Topic.caseType: CaseType get() = when (this) { Topic.Crop -> CaseType.Crop; Topic.Rail -> CaseType.Rail; else -> CaseType.Fraud }
val Topic.helpline: String get() = caseType.helpline

/** Status pill for a "routing" moment on the Listening screen. */
val Topic.pickingLabel: String
    get() = when (this) {
        Topic.Fraud -> "Picking cyber fraud tools"
        Topic.Crop -> "Picking crop claim tools"
        Topic.Rail -> "Picking rail complaint tools"
        Topic.General -> "Listening for what you need"
    }

val HelplineCategory.tone: Tone
    get() = when (this) {
        HelplineCategory.Emergency -> Tone.Orange
        HelplineCategory.Money -> Tone.Red
        HelplineCategory.Farm -> Tone.Green
        HelplineCategory.Travel -> Tone.Blue
        HelplineCategory.Women -> Tone.Purple
    }

val HelplineCategory.icon: BsIcon
    get() = when (this) {
        HelplineCategory.Emergency -> BsIcon.Alert
        HelplineCategory.Money -> BsIcon.Shield
        HelplineCategory.Farm -> BsIcon.Sprout
        HelplineCategory.Travel -> BsIcon.Train
        HelplineCategory.Women -> BsIcon.User
    }

fun hoursLeft(deadline: Long, now: Long = System.currentTimeMillis()): Long =
    TimeUnit.MILLISECONDS.toHours((deadline - now).coerceAtLeast(0))

/** Pill label + tone for a case card (13 My cases). */
fun CaseItem.pill(now: Long = System.currentTimeMillis()): Pair<String, Tone> {
    if (deadlineAt != null && status != CaseStatus.Resolved && status != CaseStatus.Filed) {
        val h = hoursLeft(deadlineAt, now)
        return (if (h > 0) "$h h left" else "Window closed") to (if (h > 0) Tone.Orange else Tone.Red)
    }
    val tone = when (status) {
        CaseStatus.Draft -> Tone.Gray
        CaseStatus.ActionNeeded -> Tone.Orange
        CaseStatus.Filed, CaseStatus.Resolved -> Tone.Green
        CaseStatus.InProgress -> Tone.Blue
    }
    return (statusLabel ?: status.label) to tone
}

fun shortDate(epoch: Long): String = SimpleDateFormat("d MMM", Locale.ENGLISH).format(Date(epoch))

fun fullDate(epoch: Long): String = SimpleDateFormat("d MMM, h:mm a", Locale.ENGLISH).format(Date(epoch))

/** Meta line under a case card: "BS-24117 · 3 Dec · 1930 called". Drafts show only their note. */
fun CaseItem.metaLine(): String =
    if (status == CaseStatus.Draft) meta.ifBlank { "Not sent yet · kept on this phone" }
    else listOf(referenceNo, shortDate(createdAt), meta).filter { it.isNotBlank() }.joinToString(" · ")

val CaseItem.isOpen: Boolean get() = status != CaseStatus.Resolved && status != CaseStatus.Filed || timeline.any { it.current }

/** `set_reminder` for a case deadline, 24 h before it closes, with a one-tap call action. */
fun scheduleCaseReminder(context: android.content.Context, c: CaseItem) {
    val deadline = c.deadlineAt ?: return
    if (deadline <= System.currentTimeMillis()) return
    val text = when (c.type) {
        com.bolosahayak.app.data.model.CaseType.Crop -> "Report the damage before ${fullDate(deadline)}. Tap to call ${c.type.helpline}."
        else -> "${c.title} — deadline ${fullDate(deadline)}."
    }
    com.bolosahayak.app.data.device.Reminders.schedule(
        context, c.id, "${c.type.label}: 24 hours left", text, deadline, callNumber = c.type.helpline,
    )
}
