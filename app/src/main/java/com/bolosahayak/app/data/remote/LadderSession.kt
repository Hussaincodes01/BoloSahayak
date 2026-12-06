package com.bolosahayak.app.data.remote

import com.bolosahayak.app.data.model.Language
import com.bolosahayak.app.data.model.SessionState
import com.bolosahayak.app.data.model.Topic
import com.bolosahayak.app.data.repository.AssistantSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

/**
 * Low-cost conversation: starts on the standard chat (rules, cached answers, a small model, cached voice) and
 * moves to live voice only when the server sends `escalate` (the user is confused or upset, keeps missing a
 * detail, or has several problems at once). The same session id is used throughout, so the server carries the
 * conversation over and the chat on screen stays as it was.
 */
internal class LadderSession(
    private val client: OkHttpClient,
    private val baseUrl: String,
    topic: Topic,
    private val language: Language,
    opening: String?,
) : AssistantSession {
    private val sessionId = java.util.UUID.randomUUID().toString()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _state = MutableStateFlow(SessionState(topic = topic, language = language, connected = false))
    override val state: StateFlow<SessionState> = _state.asStateFlow()
    private val _natural = MutableStateFlow(false)
    override val naturalVoice: StateFlow<Boolean> = _natural.asStateFlow()
    private val _voice = MutableStateFlow(0f)
    override val voiceLevel: StateFlow<Float> = _voice.asStateFlow()
    private val _mic = MutableStateFlow(false)
    override val micOn: StateFlow<Boolean> = _mic.asStateFlow()

    @Volatile private var current: AssistantSession = ProxyAssistantSession(client, baseUrl, topic, language, opening, sessionId)
    @Volatile private var escalated = false
    @Volatile private var closed = false
    private var follow: Job? = null

    init { follow(current) }

    /** Mirror whichever session is in charge. */
    private fun follow(s: AssistantSession) {
        follow?.cancel()
        follow = scope.launch {
            launch {
                s.state.collect { st ->
                    _state.value = st.copy(escalate = false)
                    if (st.escalate && !escalated) scope.launch { escalate(st) }
                }
            }
            s.naturalVoice?.let { f -> launch { f.collect { _natural.value = it } } } ?: run { _natural.value = false }
            s.voiceLevel?.let { f -> launch { f.collect { _voice.value = it } } }
            s.micOn?.let { f -> launch { f.collect { _mic.value = it } } } ?: run { _mic.value = false }
        }
    }

    @Synchronized
    private fun escalate(seed: SessionState) {
        if (escalated || closed) return
        escalated = true
        val old = current
        old.close()   // the server keeps the conversation under the session id
        val next = LiveAssistantSession(client, baseUrl, seed.topic, language, null, sessionId, seed.copy(escalate = false)) { id, s ->
            // Live voice couldn't start (quota, network): carry on in the standard chat, nothing lost.
            ProxyAssistantSession(client, baseUrl, s.topic, language, null, id, s)
        }
        current = next
        follow(next)
    }

    override fun send(text: String) = current.send(text)
    override fun answerWithSample() = current.answerWithSample()
    override fun editSlot(key: String, value: String) = current.editSlot(key, value)
    override fun dismissSafetyStop() = current.dismissSafetyStop()
    override fun setMicStreaming(on: Boolean) = current.setMicStreaming(on)

    override fun close() {
        closed = true
        current.close()
        scope.cancel()
    }
}
