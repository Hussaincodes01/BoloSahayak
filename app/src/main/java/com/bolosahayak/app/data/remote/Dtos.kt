package com.bolosahayak.app.data.remote

import com.bolosahayak.app.data.model.Helpline
import com.bolosahayak.app.data.model.HelplineCategory
import com.bolosahayak.app.data.model.Language
import com.bolosahayak.app.data.model.UserProfile
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/*
 * Wire format of the BoloSahayak REST API (see README → "Backend contract").
 * DTOs are kept separate from domain models so the API can evolve independently.
 */

@Serializable data class OtpRequestDto(val phone: String)

@Serializable data class OtpRequestResponse(@SerialName("request_id") val requestId: String, @SerialName("resend_after") val resendAfter: Int = 30)

@Serializable data class OtpVerifyDto(@SerialName("request_id") val requestId: String, val code: String)

@Serializable data class GoogleSignInDto(@SerialName("id_token") val idToken: String)

@Serializable data class AuthResponse(val token: String, val user: UserDto)

@Serializable
data class UserDto(
    val id: String,
    val name: String,
    val phone: String,
    val language: String = "Hindi",
    val state: String = "",
    val district: String = "",
    val guest: Boolean = false,
) {
    fun toDomain() = UserProfile(
        id = id, name = name, phone = phone, state = state, district = district, isGuest = guest,
        language = runCatching { Language.valueOf(language) }.getOrDefault(Language.Hindi),
    )
}

@Serializable data class UpdateProfileDto(val name: String, val phone: String, val state: String, val district: String)

@Serializable data class DeleteAccountDto(val reason: String? = null)

@Serializable data class LiveTokenRequest(val lang: String, val agent: String)

@Serializable
data class LiveTokenDto(
    val token: String,
    val model: String,
    @SerialName("expires_at") val expiresAt: Long,
    @SerialName("ws_url") val wsUrl: String? = null,
)

@Serializable data class SlotSchemaDto(val name: String, val label: String, val type: String = "text", val required: Boolean = true, val pattern: String? = null)

@Serializable data class AgentPackDto(val id: String, val title: String, val helpline: String, val slots: List<SlotSchemaDto> = emptyList())

@Serializable
data class AgentConfigDto(
    val version: String,
    val helplines: List<HelplineDto> = emptyList(),
    val links: Map<String, String> = emptyMap(),
    val agents: List<AgentPackDto> = emptyList(),
)

/** Mirrors Firestore `cases/{caseId}`. Slots are encrypted server-side with Cloud KMS. */
@Serializable
data class CaseUpsertDto(
    val agent: String,
    val lang: String,
    val status: String,
    val slots: Map<String, String>,
    @SerialName("deadline_at") val deadlineAt: Long? = null,
    @SerialName("created_at") val createdAt: Long,
    @SerialName("device_install_id") val deviceInstallId: String,
)

@Serializable data class CaseRefDto(val id: String)

@Serializable data class DocumentRequest(val langs: List<String> = listOf("hi", "en"))

@Serializable data class DocumentDto(val text: String, @SerialName("pdf_url") val pdfUrl: String? = null)

@Serializable
data class HelplineDto(val number: String, val name: String, val description: String, val category: String, val hours: String = "24 × 7") {
    fun toDomain() = Helpline(number, name, description, runCatching { HelplineCategory.valueOf(category) }.getOrDefault(HelplineCategory.Emergency), hours)
}

/** Flagged turn text (personal data removed), reason and model version. */
@Serializable data class ReportDto(val text: String, val reason: String, val comment: String, @SerialName("model_version") val modelVersion: String)

/** Messages on the assistant WebSocket (`WS /v1/voice`). */
@Serializable
data class SessionEventDto(
    val type: String,
    val id: String? = null,
    val text: String? = null,
    val tool: String? = null,
    val action: String? = null,
    val state: String? = null,
    val key: String? = null,
    val label: String? = null,
    val value: String? = null,
)

@Serializable data class ClientTurnDto(val type: String, val text: String? = null, val key: String? = null, val value: String? = null)
