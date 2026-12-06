package com.bolosahayak.app.feature.handoff

import com.bolosahayak.app.core.nlu.RuleNlu
import com.bolosahayak.app.data.fake.FakeData
import com.bolosahayak.app.data.fake.Scripts
import com.bolosahayak.app.data.model.CaseField
import com.bolosahayak.app.data.model.SlotStatus
import com.bolosahayak.app.data.model.Topic
import com.bolosahayak.app.feature.assistant.Sessions
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/** Labels used on the review screens (09) for each slot key. */
private val reviewLabels = mapOf(
    "amount" to "Amount lost", "when" to "Date and time", "method" to "Paid using", "utr" to "UTR number",
    "bank" to "Bank", "scammer" to "Scammer", "story" to "What happened",
    "crop" to "Crop · calamity", "cause" to "What damaged it", "area" to "Area hit", "village" to "Village", "policy" to "PMFBY policy", "photos" to "Photos",
    "problem" to "Problem", "train" to "Train", "coach" to "Coach · berth", "pnr" to "PNR",
)

private val fraudOrder = listOf("amount", "when", "method", "utr", "bank", "scammer", "story")

/** "Yesterday, 10:40 PM" → "4 Dec 2026, 10:40 PM" so the complaint has an absolute date. */
fun absoluteWhen(value: String): String {
    val rel = when {
        value.startsWith("Yesterday", true) -> -1
        value.startsWith("Today", true) -> 0
        else -> return value
    }
    val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, rel) }
    return SimpleDateFormat("d MMM yyyy", Locale.ENGLISH).format(cal.time) + value.substringAfter(",", "").let { if (it.isBlank()) "" else ",$it" }
}

/** Fields the live session collected for [topic], falling back to the design's sample data. */
fun collectedFields(topic: Topic): List<CaseField> {
    val state = Sessions.current?.state?.value
    val fromSession = state?.takeIf { it.topic == topic || (topic == Topic.Fraud && it.topic == Topic.General) }
        ?.slots?.filter { it.status == SlotStatus.Filled }
        ?.map { CaseField(it.key, reviewLabels[it.key] ?: it.label, if (it.key == "when") absoluteWhen(it.value) else it.value) }
    if (!fromSession.isNullOrEmpty()) {
        return if (topic == Topic.Fraud) fromSession.sortedBy { fraudOrder.indexOf(it.key).let { i -> if (i < 0) 99 else i } } else fromSession
    }
    return when (topic) {
        Topic.Crop -> Scripts.crop.let { s -> s.openingFills.map { CaseField(it.key, reviewLabels[it.key] ?: it.label, absoluteWhen(it.demo)) } + s.steps.map { CaseField(it.key, reviewLabels[it.key] ?: it.label, it.sampleValue) } }
        Topic.Rail -> Scripts.rail.let { s -> s.openingFills.map { CaseField(it.key, reviewLabels[it.key] ?: it.label, it.demo) } + s.steps.map { CaseField(it.key, reviewLabels[it.key] ?: it.label, it.sampleValue) } }
        else -> FakeData.fraudFields
    }
}

fun List<CaseField>.value(key: String) = firstOrNull { it.key == key }?.value.orEmpty()

/** English complaint text for cybercrime.gov.in / sharing (architecture: `share_text`). */
fun fraudComplaintText(fields: List<CaseField>): String = buildString {
    appendLine("Complaint: online financial fraud")
    fields.forEach { appendLine("${it.label}: ${it.value.replace("  ", " ")}") }
    appendLine()
    appendLine("I did not share my OTP, PIN or CVV. Please freeze the amount and help recover it.")
    append("Prepared with BoloSahayak (not a government app). File at https://cybercrime.gov.in or call 1930.")
}

/** Spoken read-back in the user's mix of Hindi and English; numbers digit by digit. */
fun fraudReadBack(fields: List<CaseField>): String = buildString {
    append("Aapki shikayat. ")
    fields.value("amount").takeIf { it.isNotBlank() }?.let { append("${it.replace("₹", "")} rupaye gaye. ") }
    fields.value("when").takeIf { it.isNotBlank() }?.let { append("Samay: $it. ") }
    fields.value("method").takeIf { it.isNotBlank() }?.let { append("${it.replace("·", "")} se. ") }
    fields.value("utr").takeIf { it.isNotBlank() }?.let { append("UTR number: ${RuleNlu.readBackDigits(it)}. ") }
    fields.value("bank").takeIf { it.isNotBlank() }?.let { append("Bank: $it. ") }
    fields.value("scammer").takeIf { it.isNotBlank() }?.let { append("Scammer: ${it.replace("XXX", "")}. ") }
    append("Kuch galat ho toh line par tap karke theek kar lijiye.")
}

fun readDuration(text: String): String {
    val seconds = (text.split(' ').size / 2.2).toInt().coerceAtLeast(5)
    return if (seconds >= 60) "${seconds / 60} min ${seconds % 60} s" else "$seconds s"
}
