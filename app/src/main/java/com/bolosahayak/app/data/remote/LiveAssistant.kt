package com.bolosahayak.app.data.remote

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import com.bolosahayak.app.core.nlu.RuleNlu
import com.bolosahayak.app.data.model.ChatItem
import com.bolosahayak.app.data.model.Language
import com.bolosahayak.app.data.model.SessionState
import com.bolosahayak.app.data.model.Topic
import com.bolosahayak.app.data.repository.AssistantSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import java.util.concurrent.LinkedBlockingQueue
import kotlin.math.sqrt

/**
 * Natural voice: the phone streams the microphone to `WS /v1/live` and plays back Sahayak's voice, produced by
 * Gemini's native-audio model on the server (pauses, "hmm", a sympathetic sigh, tone that follows the user's).
 * The chat, slots, tool cards and drafts arrive as the same events as the text socket, plus live transcripts.
 *
 * If the server has no natural voice (closes with 4503) or the connection fails before it opens, the session
 * switches itself to the standard text socket with on-device speech, so the user is never left without help.
 */
class LiveAssistantSession(
    private val client: OkHttpClient,
    private val baseUrl: String,
    topic: Topic,
    private val language: Language,
    private val opening: String?,
    private val sessionId: String = java.util.UUID.randomUUID().toString(),
    seed: SessionState? = null,
    /** The standard chat that takes over (same session id, chat so far) when live voice can't start. */
    private val fallback: (sessionId: String, seed: SessionState) -> AssistantSession,
) : AssistantSession {
    private val _state = MutableStateFlow(seed?.copy(connected = false, escalate = false) ?: SessionState(topic = topic, language = language, connected = false))
    override val state: StateFlow<SessionState> = _state.asStateFlow()
    private val _voice = MutableStateFlow(0f)
    override val voiceLevel: StateFlow<Float> = _voice.asStateFlow()
    private val _natural = MutableStateFlow(true)
    override val naturalVoice: StateFlow<Boolean> = _natural.asStateFlow()
    private val _mic = MutableStateFlow(false)
    override val micOn: StateFlow<Boolean> = _mic.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val player = PcmPlayer(onLevel = { _voice.value = it })
    private var recorder: MicStreamer? = null
    @Volatile private var socket: WebSocket? = null
    @Volatile private var opened = false
    @Volatile private var closed = false
    @Volatile private var delegate: AssistantSession? = null
    private var counter = 0

    init { connect() }

    private fun connect() {
        val url = baseUrl.replaceFirst("http", "ws") + "live?agent=${topic().name}&lang=${language.tag}&session=$sessionId"
        socket = client.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                opened = true
                _state.update { it.copy(connected = true) }
                if (!opening.isNullOrBlank()) send(opening)
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                player.play(bytes.toByteArray())
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val e = runCatching { Network.json.decodeFromString(SessionEventDto.serializer(), text) }.getOrNull() ?: return
                when (e.type) {
                    "interrupted" -> player.flush()   // the user spoke over Sahayak, or a guard stopped the reply
                    "safety_stop" -> player.flush()
                }
                _state.update { it.applyEvent(e, e.id ?: "lv${counter++}") }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                _state.update { it.copy(connected = false, agentTyping = false) }
                if (!opened) switchToStandardVoice()
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                _state.update { it.copy(connected = false) }
                if (code == 4503 || !opened) switchToStandardVoice()
            }
        })
    }

    private fun topic(): Topic = _state.value.topic

    private fun switchToStandardVoice() {
        if (closed || delegate != null) return
        stopMic()
        val d = fallback(sessionId, _state.value)
        delegate = d
        _natural.value = false
        scope.launch { d.state.collect { s -> _state.value = s } }
    }

    override fun send(text: String) {
        delegate?.let { return it.send(text) }
        if (RuleNlu.containsSecret(text)) {
            _state.update {
                it.copy(
                    safetyStop = true,
                    items = it.items + ChatItem.User("lu${counter++}", RuleNlu.scrub(text)) +
                        ChatItem.Safety("ls${counter++}", "I stopped you", "Never share an OTP, PIN, CVV or card number, not even with me. I deleted what you said."),
                )
            }
            return
        }
        _state.update { it.copy(items = it.items + ChatItem.User("lu${counter++}", text), agentTyping = true) }
        socket?.send(Network.json.encodeToString(ClientTurnDto.serializer(), ClientTurnDto("user_text", text = text)))
    }

    override fun answerWithSample() = Unit

    override fun editSlot(key: String, value: String) {
        delegate?.let { return it.editSlot(key, value) }
        socket?.send(Network.json.encodeToString(ClientTurnDto.serializer(), ClientTurnDto("edit_slot", key = key, value = value)))
    }

    override fun dismissSafetyStop() {
        delegate?.dismissSafetyStop()
        _state.update { it.copy(safetyStop = false) }
    }

    override fun setMicStreaming(on: Boolean) {
        if (delegate != null) return
        if (on) startMic() else stopMic()
    }

    private fun startMic() {
        if (recorder != null) return
        recorder = MicStreamer(scope) { chunk -> socket?.send(chunk.toByteString(0, chunk.size)) }.also { it.start() }
        _mic.value = recorder?.running == true
    }

    private fun stopMic() {
        recorder?.stop()
        recorder = null
        _mic.value = false
    }

    override fun close() {
        closed = true
        stopMic()
        player.release()
        delegate?.close()
        socket?.close(1000, "closed by user")
        scope.cancel()
    }
}

/** Microphone → 16 kHz mono 16-bit PCM in 40 ms chunks, with the phone's echo canceller and noise suppressor on. */
private class MicStreamer(private val scope: CoroutineScope, private val onChunk: (ByteArray) -> Unit) {
    @Volatile var running = false
        private set
    private var record: AudioRecord? = null

    @SuppressLint("MissingPermission") // the chat screen asks for RECORD_AUDIO before turning the mic on
    fun start() {
        val rate = 16_000
        val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val r = runCatching {
            AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 6400))
        }.getOrNull() ?: return
        if (r.state != AudioRecord.STATE_INITIALIZED) { r.release(); return }
        if (AcousticEchoCanceler.isAvailable()) runCatching { AcousticEchoCanceler.create(r.audioSessionId)?.enabled = true }
        if (NoiseSuppressor.isAvailable()) runCatching { NoiseSuppressor.create(r.audioSessionId)?.enabled = true }
        record = r
        running = true
        r.startRecording()
        scope.launch {
            val buf = ByteArray(1280) // 40 ms
            while (isActive && running) {
                val n = r.read(buf, 0, buf.size)
                if (n > 0) onChunk(buf.copyOf(n))
            }
        }
    }

    fun stop() {
        running = false
        runCatching { record?.stop() }
        runCatching { record?.release() }
        record = null
    }
}

/** Plays 24 kHz mono 16-bit PCM as it streams in and reports how loud it is, for the glass bubble. */
internal class PcmPlayer(private val rate: Int = 24_000, private val onLevel: (Float) -> Unit) {
    private val queue = LinkedBlockingQueue<ByteArray>()
    private val track: AudioTrack = AudioTrack.Builder()
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
        .setBufferSizeInBytes(maxOf(AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT), rate / 5 * 2))
        .setTransferMode(AudioTrack.MODE_STREAM)
        .build()
    @Volatile private var alive = true
    private val thread = Thread {
        track.play()
        while (alive) {
            val chunk = queue.poll(300, java.util.concurrent.TimeUnit.MILLISECONDS)
            if (chunk == null) { onLevel(0f); continue }
            onLevel(rms(chunk))
            track.write(chunk, 0, chunk.size) // blocks at playback speed, so the level follows the voice
        }
    }.apply { name = "bs-voice"; isDaemon = true; start() }

    fun play(pcm: ByteArray) { if (alive && pcm.size % 2 == 0) queue.offer(pcm) }

    /** True while queued audio is still waiting to be played. */
    val pending: Boolean get() = queue.isNotEmpty()

    fun setSpeed(speed: Float) {
        runCatching { track.playbackParams = track.playbackParams.setSpeed(speed.coerceIn(0.6f, 1.6f)) }
    }

    /** Stop talking now: drop what is queued and what the speaker still holds. */
    fun flush() {
        queue.clear()
        runCatching { track.pause(); track.flush(); track.play() }
        onLevel(0f)
    }

    fun release() {
        alive = false
        queue.clear()
        runCatching { track.stop() }
        runCatching { track.release() }
    }

    private fun rms(pcm: ByteArray): Float {
        var sum = 0.0
        var i = 0
        while (i + 1 < pcm.size) {
            val v = ((pcm[i + 1].toInt() shl 8) or (pcm[i].toInt() and 0xff)).toShort().toDouble()
            sum += v * v
            i += 2
        }
        val r = sqrt(sum / maxOf(1, pcm.size / 2)) / 6000.0
        return r.toFloat().coerceIn(0f, 1f)
    }
}
