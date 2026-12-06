package com.bolosahayak.app.data.remote

import com.bolosahayak.app.BuildConfig
import com.bolosahayak.app.core.nlu.RuleNlu
import com.bolosahayak.app.data.fake.FakeData
import com.bolosahayak.app.data.local.LocalCasesRepository
import com.bolosahayak.app.data.local.SettingsStore
import com.bolosahayak.app.data.model.CaseItem
import com.bolosahayak.app.data.model.ChatItem
import com.bolosahayak.app.data.model.Helpline
import com.bolosahayak.app.data.model.Language
import com.bolosahayak.app.data.model.OtpTicket
import com.bolosahayak.app.data.model.SessionState
import com.bolosahayak.app.data.model.Slot
import com.bolosahayak.app.data.model.SlotStatus
import com.bolosahayak.app.data.model.ToolState
import com.bolosahayak.app.data.model.Topic
import com.bolosahayak.app.data.model.UserProfile
import com.bolosahayak.app.data.repository.AssistantRepository
import com.bolosahayak.app.data.repository.AssistantSession
import com.bolosahayak.app.data.repository.AuthRepository
import com.bolosahayak.app.data.repository.CaseSync
import com.bolosahayak.app.data.repository.FeedbackRepository
import com.bolosahayak.app.data.repository.HelplineRepository
import com.bolosahayak.app.data.repository.ProfileRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancel
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

/*
 * Production implementations backed by ApiService. Enable with USE_FAKE_BACKEND=false and
 * API_BASE_URL pointing at the Cloud Run service (app/build.gradle.kts).
 */

private suspend fun <T> call(block: suspend () -> T): Result<T> = runCatching { block() }

/**
 * Fetches the server's post-quantum keys once and checks their ML-DSA-65 signature against the key pinned in
 * BuildConfig. If that fails, nothing is sealed (TLS still protects the request) and it is tried again later.
 */
class PqKeyStore(private val api: ApiService, private val pinned: String = BuildConfig.PQ_SIGNING_KEY) {
    @Volatile private var keys: com.bolosahayak.app.core.crypto.PqEnvelope.Keys? = null
    private val lock = kotlinx.coroutines.sync.Mutex()

    suspend fun get(): com.bolosahayak.app.core.crypto.PqEnvelope.Keys? = keys ?: lock.withLock {
        keys ?: call { api.keys() }.getOrNull()?.let { com.bolosahayak.app.core.crypto.PqEnvelope.verify(it, pinned) }?.also { keys = it }
    }
}

class RemoteCaseSync(private val api: ApiService, private val settings: SettingsStore, private val pq: PqKeyStore? = null) : CaseSync {
    private suspend fun dto(case: CaseItem): CaseUpsertDto {
        val installId = settings.installId()
        val slots = case.fields.associate { it.key to it.value }
        // Case details go sealed in the post-quantum envelope whenever the server's signed keys are available.
        val sealed = pq?.get()?.let { keys ->
            val json = Network.json.encodeToString(MapSerializer(String.serializer(), String.serializer()), slots)
            com.bolosahayak.app.core.crypto.PqEnvelope.seal(keys, json.toByteArray(), com.bolosahayak.app.core.crypto.PqEnvelope.aad("case", installId))
        }
        return CaseUpsertDto(
            agent = case.type.name,
            lang = settings.current().language.tag,
            status = case.status.name,
            slots = if (sealed != null) emptyMap() else slots,
            sealed = sealed,
            deadlineAt = case.deadlineAt,
            createdAt = case.createdAt,
            deviceInstallId = installId,
        )
    }

    override suspend fun push(case: CaseItem): Result<String> = call { api.createCase(dto(case)).id }

    // Only cases that reached the server have a remote id; LocalCasesRepository pushes the others first.
    override suspend fun update(case: CaseItem): Result<Unit> =
        case.remoteId?.let { id -> call { api.updateCase(id, dto(case)); Unit } } ?: Result.failure(IllegalStateException("not uploaded yet"))

    override suspend fun delete(remoteId: String): Result<Unit> = call { api.deleteCase(remoteId) }
}

class RemoteProfileRepository(private val api: ApiService, private val tokens: TokenHolder) : ProfileRepository {
    private val _profile = MutableStateFlow<UserProfile?>(null)
    override val profile: StateFlow<UserProfile?> = _profile.asStateFlow()

    fun set(user: UserProfile?) {
        _profile.value = user
    }

    /** Signed-in users get their profile from the server (it was never refreshed before). Guests keep the local one. */
    override suspend fun refresh() {
        if (tokens.token == null) return
        call { api.me().toDomain() }.onSuccess { _profile.value = it }
    }

    override suspend fun update(name: String, phone: String, state: String, district: String): Result<UserProfile> {
        val current = _profile.value
        if (current == null || current.isGuest) {
            // No account: keep the profile on the phone only.
            val local = (current ?: FakeData.guestUser).copy(name = name, phone = phone, state = state, district = district)
            _profile.value = local
            return Result.success(local)
        }
        return call { api.updateMe(UpdateProfileDto(name, phone, state, district)).toDomain() }.onSuccess { _profile.value = it }
    }
}

class RemoteAuthRepository(
    private val api: ApiService,
    private val tokens: TokenHolder,
    private val settings: SettingsStore,
    private val profiles: RemoteProfileRepository,
    private val cases: LocalCasesRepository,
) : AuthRepository {
    override suspend fun requestOtp(phone: String): Result<OtpTicket> =
        call { api.requestOtp(OtpRequestDto(phone)).let { OtpTicket(it.requestId, phone, it.resendAfter) } }

    override suspend fun verifyOtp(ticket: OtpTicket, code: String): Result<UserProfile> =
        call { api.verifyOtp(OtpVerifyDto(ticket.requestId, code)) }.map { store(it) }

    /**
     * Google sign-in needs an ID token from Credential Manager (androidx.credentials + googleid,
     * with your web client id); POST it to `auth/google`.
     */
    override suspend fun signInWithGoogle(): Result<UserProfile> =
        Result.failure(UnsupportedOperationException("Google sign-in is not configured yet. Use your mobile number."))

    /** v1 needs no login: the anonymous install id is enough to sync cases and get reminders. */
    override suspend fun continueAsGuest(): Result<UserProfile> {
        profiles.set(FakeData.guestUser)
        settings.setSignedIn(true)
        return Result.success(FakeData.guestUser)
    }

    private suspend fun store(auth: AuthResponse): UserProfile {
        tokens.token = auth.token
        settings.setAuthToken(auth.token)
        settings.setSignedIn(true)
        return auth.user.toDomain().also { profiles.set(it) }
    }

    override suspend fun signOut() {
        call { api.logout() }
        tokens.token = null
        profiles.set(null)
        settings.setAuthToken(null)
        settings.setSignedIn(false)
    }

    override suspend fun deleteAccount(reason: String?): Result<Unit> =
        call { api.deleteMyData(DeleteAccountDto(reason)) }.onSuccess {
            tokens.token = null
            tokens.installId = null // settings.clear() below makes a fresh id; don't keep sending the old one
            profiles.set(null)
            cases.clearAll()
            settings.clear()
        }
}

/** Helplines come from the versioned agent config; the built-in list keeps dialing working offline. */
class RemoteHelplineRepository(private val api: ApiService, private val settings: SettingsStore) : HelplineRepository {
    override suspend fun helplines(): List<Helpline> =
        call { api.config(settings.current().language.tag.substringBefore('-')).helplines.map { it.toDomain() } }
            .getOrNull()?.takeIf { it.isNotEmpty() } ?: FakeData.helplines
}

class RemoteFeedbackRepository(private val api: ApiService) : FeedbackRepository {
    override suspend fun reportAnswer(answer: String, reasonId: String, comment: String): Result<Unit> =
        call { api.report(ReportDto(text = RuleNlu.scrub(answer), reason = reasonId, comment = RuleNlu.scrub(comment), modelVersion = BuildConfig.VERSION_NAME)) }
}

/**
 * Text-level client for the fallback voice proxy (`WS /v1/voice`). The Live engine (phone ↔ Gemini Live
 * with the token from `/v1/live-token`) produces the same events, so both feed the same [SessionState].
 * Server → client: agent, typing, tool, slot, urgent, safety_stop, complete. Client → server: user_text, edit_slot.
 */
class ProxyAssistantRepository(
    private val client: OkHttpClient,
    private val baseUrl: String = BuildConfig.API_BASE_URL,
) : AssistantRepository {
    /** Set from `GET /v1/config` (`live_voice`): the server can speak with Gemini's natural native-audio voice. */
    @Volatile var liveVoice: Boolean = false

    /** Set from `GET /v1/config` (`live_mode`). "escalate" keeps costs low: live voice only when it's needed. */
    @Volatile var liveMode: String = "always"

    override fun open(topic: Topic, language: Language, opening: String?): AssistantSession = when {
        liveVoice && liveMode == "always" ->
            LiveAssistantSession(client, baseUrl, topic, language, opening) { id, seed ->
                // Live voice never started: the standard chat takes over, with what the user already said.
                ProxyAssistantSession(client, baseUrl, topic, language, if (seed.items.isEmpty()) opening else null, id, seed)
            }
        liveVoice && liveMode == "escalate" -> LadderSession(client, baseUrl, topic, language, opening)
        else -> ProxyAssistantSession(client, baseUrl, topic, language, opening)
    }

    // Routing and the secret guard also run on-device so a secret never leaves the phone.
    override fun classify(utterance: String): Topic = RuleNlu.route(utterance)

    override fun containsSecret(utterance: String): Boolean = RuleNlu.containsSecret(utterance)
}

internal class ProxyAssistantSession(
    private val client: OkHttpClient,
    private val baseUrl: String,
    private val topic: Topic,
    private val language: Language,
    private val opening: String?,
    /** Same id on every reconnect, so the server resumes the conversation instead of starting over. */
    private val sessionId: String = java.util.UUID.randomUUID().toString(),
    /** The chat so far, when this session continues one (after live voice could not start). */
    seed: SessionState? = null,
) : AssistantSession {
    private val _state = MutableStateFlow(seed?.copy(connected = false) ?: SessionState(topic = topic, language = language, connected = false))
    override val state: StateFlow<SessionState> = _state.asStateFlow()
    private var counter = 0

    private val outbox = java.util.concurrent.ConcurrentLinkedQueue<String>()
    private val retryScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)
    @Volatile private var closed = false
    @Volatile private var attempts = 0
    @Volatile private var openedOnce = false
    @Volatile private var socket: WebSocket? = null

    init { connect() }

    private fun connect() {
        if (closed) return
        val url = baseUrl.replaceFirst("http", "ws") + "voice?agent=${topic.name}&lang=${language.tag}&session=$sessionId"
        socket = client.newWebSocket(Request.Builder().url(url).build(), Listener())
    }

    private inner class Listener : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            attempts = 0
            _state.update { it.copy(connected = true) }
            if (!openedOnce) {
                openedOnce = true
                if (!opening.isNullOrBlank()) send(opening)
            }
            // Anything typed while the line was down goes now, in order.
            while (true) { val m = outbox.poll() ?: break; webSocket.send(m) }
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            val e = runCatching { Network.json.decodeFromString(SessionEventDto.serializer(), text) }.getOrNull() ?: return
            apply(e)
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            _state.update { it.copy(connected = false, agentTyping = false) }
            retry(response?.code)
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            _state.update { it.copy(connected = false) }
            // 1000 = we or the server ended it on purpose; 44xx = rejected (bad id, rate limit): don't hammer.
            if (code != 1000 && code !in 4400..4499) retry(null)
        }
    }

    /** Patchy mobile data drops sockets often: retry with backoff (1, 2, 4, 8, 16 s) up to 6 times. */
    private fun retry(httpCode: Int?) {
        if (closed || attempts >= 6 || (httpCode != null && httpCode in 400..499)) return
        val delayMs = 1000L shl attempts.coerceAtMost(4)
        attempts++
        retryScope.launch { kotlinx.coroutines.delay(delayMs); connect() }
    }

    private fun transmit(json: String) {
        val s = socket
        if (s == null || !_state.value.connected || !s.send(json)) outbox.add(json)
    }

    private fun apply(e: SessionEventDto) = _state.update { s -> s.applyEvent(e, e.id ?: "r${counter++}") }

    override fun send(text: String) {
        if (RuleNlu.containsSecret(text)) {
            // SAFETY_STOP happens on the phone: the secret is masked and never sent to the server.
            _state.update {
                it.copy(
                    safetyStop = true,
                    items = it.items +
                        ChatItem.User("u${counter++}", RuleNlu.scrub(text)) +
                        ChatItem.Safety("s${counter++}", "I stopped you", "Never share an OTP, PIN, CVV or card number, not even with me. I deleted what you said."),
                )
            }
            return
        }
        _state.update { it.copy(items = it.items + ChatItem.User("u${counter++}", text), agentTyping = true) }
        transmit(Network.json.encodeToString(ClientTurnDto.serializer(), ClientTurnDto("user_text", text = text)))
    }

    override fun answerWithSample() = Unit

    override fun editSlot(key: String, value: String) {
        _state.update { s -> s.copy(slots = s.slots.map { if (it.key == key) it.copy(value = value, status = SlotStatus.Filled) else it }) }
        transmit(Network.json.encodeToString(ClientTurnDto.serializer(), ClientTurnDto("edit_slot", key = key, value = value)))
    }

    override fun dismissSafetyStop() {
        _state.update { it.copy(safetyStop = false) }
    }

    override fun close() {
        closed = true
        retryScope.cancel()
        outbox.clear()
        socket?.close(1000, "closed by user")
    }
}

/** Accepts "needs_you", "NEEDS_YOU" or "NeedsYou" for [ToolState.NeedsYou]. */
internal inline fun <reified E : Enum<E>> enumOf(value: String?, default: E): E {
    val wanted = value?.replace("_", "")?.lowercase() ?: return default
    return enumValues<E>().firstOrNull { it.name.lowercase() == wanted } ?: default
}

/** One server event applied to the chat state. Shared by the text socket and the natural-voice socket. */
internal fun SessionState.applyEvent(e: SessionEventDto, id: String): SessionState {
    val s = this
    return when (e.type) {
        "agent" -> s.copy(items = s.items + ChatItem.Agent(id, e.text.orEmpty()), agentTyping = false)
        "typing" -> s.copy(agentTyping = true)
        "tool" -> {
            val st = enumOf(e.state, ToolState.Running)
            val tool = ChatItem.Tool(id, e.tool.orEmpty(), e.action.orEmpty(), st)
            if (s.items.any { it.id == id }) s.copy(items = s.items.map { if (it.id == id) tool else it }) else s.copy(items = s.items + tool)
        }
        "slot" -> {
            val st = enumOf(e.state, SlotStatus.Filled)
            val slot = Slot(e.key.orEmpty(), e.label.orEmpty(), e.value.orEmpty(), st)
            if (s.slots.any { it.key == slot.key }) s.copy(slots = s.slots.map { if (it.key == slot.key) slot else it }) else s.copy(slots = s.slots + slot)
        }
        "urgent" -> s.copy(urgentBanner = e.text)
        "safety_stop" -> s.copy(
            safetyStop = true,
            items = s.items + ChatItem.Safety(id, "I stopped you", e.text ?: "Never share an OTP, PIN, CVV or card number, not even with me."),
        )
        "complete" -> s.copy(complete = true, agentTyping = false)
        // The router moved the chat to another service (one agent, many services).
        "route" -> Topic.entries.firstOrNull { it.name == e.service && it != Topic.General }?.let { s.copy(topic = it) } ?: s
        "draft" -> {
            val d = ChatItem.Draft(
                id = id, template = e.template.orEmpty(), channel = e.channel.orEmpty(), to = e.to.orEmpty(),
                title = e.title.orEmpty(), action = e.action.orEmpty(), subject = e.subject.orEmpty(), body = e.body.orEmpty(),
                fields = e.fields.map { com.bolosahayak.app.data.model.DraftField(it.label, it.value) }, primary = e.primary,
            )
            // Never show a draft that points somewhere outside the allow-list, whatever the server sent.
            if (!com.bolosahayak.app.core.templates.DraftTemplates.allowed(d.channel, d.to)) s
            else if (s.items.any { it.id == id }) s.copy(items = s.items.map { if (it.id == id) d else it })
            else s.copy(items = s.items + d)
        }
        // Natural voice: live transcripts update in place as the words arrive.
        "transcript" -> {
            val item: ChatItem = if (e.role == "user") ChatItem.User(id, e.text.orEmpty()) else ChatItem.Agent(id, e.text.orEmpty())
            if (s.items.any { it.id == id }) s.copy(items = s.items.map { if (it.id == id) item else it }, agentTyping = false)
            else s.copy(items = s.items + item, agentTyping = false)
        }
        "guard" -> s.copy(items = s.items + ChatItem.Safety(id, "Reply stopped", e.text.orEmpty()))
        // Cost ladder: the standard chat hands a hard conversation to live voice (see LadderSession).
        "escalate" -> s.copy(escalate = true, agentTyping = false)
        else -> s
    }
}
