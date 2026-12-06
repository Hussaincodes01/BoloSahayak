package com.bolosahayak.app.data.model

import kotlinx.serialization.Serializable

/** Languages the assistant can speak. [tag] is the BCP-47 tag used for speech and TTS. */
@Serializable
enum class Language(val native: String, val english: String, val tag: String) {
    Hindi("हिन्दी", "Hindi", "hi-IN"),
    English("English", "English", "en-IN"),
    Hinglish("Hinglish", "Hindi + English", "hi-IN"),
    Marathi("मराठी", "Marathi", "mr-IN"),
    Bengali("বাংলা", "Bengali", "bn-IN"),
    Tamil("தமிழ்", "Tamil", "ta-IN"),
    Telugu("తెలుగు", "Telugu", "te-IN"),
    Gujarati("ગુજરાતી", "Gujarati", "gu-IN"),
}

@Serializable
data class UserProfile(
    val id: String,
    val name: String,
    val phone: String,
    val language: Language = Language.Hindi,
    val state: String = "",
    val district: String = "",
    val isGuest: Boolean = false,
) {
    val initials: String
        get() = name.split(' ').filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() }.ifEmpty { "?" }
    val firstName: String get() = name.substringBefore(' ')
}

/** The three things Sahayak can file today. */
@Serializable
enum class CaseType(val label: String, val helpline: String) {
    Fraud("Cyber fraud", "1930"),
    Crop("Crop claim", "14447"),
    Rail("Rail complaint", "139"),
}

@Serializable
enum class CaseStatus(val label: String) {
    Draft("Draft"),
    ActionNeeded("Action needed"),
    Filed("Filed"),
    InProgress("In progress"),
    Resolved("Resolved"),
}

@Serializable
data class CaseField(val key: String, val label: String, val value: String)

@Serializable
data class TimelineStep(val title: String, val note: String, val done: Boolean, val current: Boolean = false)

@Serializable
data class CaseItem(
    val id: String,
    val type: CaseType,
    val title: String,
    val referenceNo: String,
    val status: CaseStatus,
    val createdAt: Long,
    val summary: String,
    val fields: List<CaseField> = emptyList(),
    val timeline: List<TimelineStep> = emptyList(),
    /** Epoch millis of the next hard deadline (e.g. 72-hour crop-loss window), if any. */
    val deadlineAt: Long? = null,
    /** Overrides the pill text (e.g. "Complaint filed", "SMS sent"). Crop deadlines render as "51 h left". */
    val statusLabel: String? = null,
    /** Short context shown after the reference and date, e.g. "1930 called" or "Train 12301". */
    val meta: String = "",
    val acknowledgementNo: String? = null,
    /** Server id once the case reached `/v1/cases`; null = saved on the phone only, sync pending. */
    val remoteId: String? = null,
    /** An edit that has not reached the server yet (it failed offline); [refresh] sends it again. */
    val updatePending: Boolean = false,
)

@Serializable
enum class HelplineCategory(val label: String) { Emergency("Emergency"), Money("Money & fraud"), Farm("Farm"), Travel("Travel"), Women("Women & child") }

@Serializable
data class Helpline(
    val number: String,
    val name: String,
    val description: String,
    val category: HelplineCategory,
    val hours: String = "24 × 7",
)

@Serializable
data class Reminder(val id: String, val caseId: String?, val title: String, val dueAt: Long)

/** What the assistant is helping with right now. */
@Serializable
enum class Topic(val label: String) { Fraud("Cyber fraud"), Crop("Crop claim"), Rail("Rail complaint"), General("General") }

enum class SlotStatus { Filled, Active, Pending }

data class Slot(val key: String, val label: String, val value: String = "", val status: SlotStatus = SlotStatus.Pending)

enum class ToolState { Running, Done, NeedsYou }

sealed interface ChatItem {
    val id: String

    data class Agent(override val id: String, val text: String) : ChatItem
    data class User(override val id: String, val text: String) : ChatItem
    data class Tool(override val id: String, val tool: String, val action: String, val state: ToolState) : ChatItem
    data class Photos(override val id: String, val count: Int) : ChatItem

    /** SAFETY_STOP: the user started to share an OTP/PIN/card number; it was removed (29). */
    data class Safety(override val id: String, val title: String, val text: String) : ChatItem

    /**
     * A ready-to-send document the agent prepared from a template: the user is one tap from filing.
     * [channel] is call | sms | email | web | share; [to] is an allow-listed helpline or official site (or empty
     * for email/share, where the user picks the address).
     */
    data class Draft(
        override val id: String,
        val template: String,
        val channel: String,
        val to: String,
        val title: String,
        val action: String,
        val subject: String,
        val body: String,
        val fields: List<DraftField>,
        val primary: Boolean,
    ) : ChatItem
}

data class DraftField(val label: String, val value: String)

/** Snapshot of one live conversation, emitted by [com.bolosahayak.app.data.repository.AssistantSession]. */
data class SessionState(
    val topic: Topic,
    val language: Language,
    val items: List<ChatItem> = emptyList(),
    val slots: List<Slot> = emptyList(),
    val agentTyping: Boolean = false,
    val urgentBanner: String? = null,
    val safetyStop: Boolean = false,
    val complete: Boolean = false,
    val connected: Boolean = true,
    /** The server asked to continue this conversation by live voice (it got hard for the standard chat). */
    val escalate: Boolean = false,
) {
    val filledCount: Int get() = slots.count { it.status == SlotStatus.Filled }
    val activeSlot: Slot? get() = slots.firstOrNull { it.status == SlotStatus.Active }
}

/** Result of sending an OTP. */
data class OtpTicket(val requestId: String, val phone: String, val resendAfterSeconds: Int = 30)

data class ReportReason(val id: String, val label: String)
