package com.bolosahayak.app.data.repository

import com.bolosahayak.app.data.model.CaseField
import com.bolosahayak.app.data.model.CaseItem
import com.bolosahayak.app.data.model.CaseType
import com.bolosahayak.app.data.model.Helpline
import com.bolosahayak.app.data.model.Language
import com.bolosahayak.app.data.model.OtpTicket
import com.bolosahayak.app.data.model.SessionState
import com.bolosahayak.app.data.model.Topic
import com.bolosahayak.app.data.model.UserProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/*
 * Repository contracts. The UI only ever talks to these interfaces.
 * Two implementations exist for each: `Fake*` (in-memory, design data, used while
 * BuildConfig.USE_FAKE_BACKEND = true) and `Remote*` (Retrofit / WebSocket).
 * Swap is done in ServiceLocator, so wiring a real backend touches no screen code.
 */

interface AuthRepository {
    /** Sends a 6-digit login OTP by SMS. */
    suspend fun requestOtp(phone: String): Result<OtpTicket>

    /** Verifies the OTP; on success the session token is stored and the profile is loaded. */
    suspend fun verifyOtp(ticket: OtpTicket, code: String): Result<UserProfile>

    suspend fun signInWithGoogle(): Result<UserProfile>

    suspend fun continueAsGuest(): Result<UserProfile>

    suspend fun signOut()

    /** Permanently deletes the account and every case, recording and reminder. */
    suspend fun deleteAccount(reason: String?): Result<Unit>
}

interface ProfileRepository {
    val profile: StateFlow<UserProfile?>

    suspend fun refresh()

    suspend fun update(name: String, phone: String, state: String, district: String): Result<UserProfile>
}

interface CasesRepository {
    val cases: StateFlow<List<CaseItem>>

    fun case(id: String): Flow<CaseItem?>

    suspend fun refresh()

    /** Files a new case from the fields the assistant collected. Returns the stored case. */
    suspend fun fileCase(type: CaseType, fields: List<CaseField>): Result<CaseItem>

    suspend fun addAcknowledgement(id: String, number: String): Result<CaseItem>

    /** Sets one field (adds it if missing), e.g. the photo count after the user adds damage photos. */
    suspend fun updateField(id: String, key: String, label: String, value: String): Result<CaseItem>

    suspend fun delete(id: String): Result<Unit>

    suspend fun clearAll()
}

/** Pushes a case the user chose to save to the backend case service. */
interface CaseSync {
    suspend fun push(case: CaseItem): Result<String>

    suspend fun update(case: CaseItem): Result<Unit>

    suspend fun delete(remoteId: String): Result<Unit>
}

interface HelplineRepository {
    suspend fun helplines(): List<Helpline>
}

/** A live voice/text conversation with the assistant. */
interface AssistantSession {
    val state: StateFlow<SessionState>

    /** What the user said (speech already transcribed) or typed. */
    fun send(text: String)

    /** Agent asks for the next value; simulates the user saying the sample answer (demo only). */
    fun answerWithSample()

    fun editSlot(key: String, value: String)

    fun dismissSafetyStop()

    fun close()

    /** True while natural voice is in use (false after it fell back to the standard voice). Null for text sessions. */
    val naturalVoice: StateFlow<Boolean>? get() = null

    /** Natural voice only: loudness of the assistant's voice (0..1). Null for text-and-TTS sessions. */
    val voiceLevel: StateFlow<Float>? get() = null

    /** Natural voice only: the microphone is streaming to the assistant. */
    val micOn: StateFlow<Boolean>? get() = null

    /** Natural voice only: start or stop streaming the microphone (after the permission was granted). */
    fun setMicStreaming(on: Boolean) = Unit
}

interface AssistantRepository {
    /** Starts a conversation. [opening] is what the user already said (from Home or the Listening screen). */
    fun open(topic: Topic, language: Language, opening: String? = null): AssistantSession

    /** Picks the right tool from free speech, e.g. "mere paise kat gaye" → Fraud. */
    fun classify(utterance: String): Topic

    /** True if the utterance contains something that must never be collected (OTP, PIN, CVV, card number). */
    fun containsSecret(utterance: String): Boolean
}

interface FeedbackRepository {
    suspend fun reportAnswer(answer: String, reasonId: String, comment: String): Result<Unit>
}
