package com.bolosahayak.app.data.device

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale

sealed interface SpeechState {
    data object Idle : SpeechState
    data class Listening(val partial: String = "", val level: Float = 0f) : SpeechState
    data class Final(val text: String) : SpeechState
    data class Failed(val code: Int, val noMatch: Boolean) : SpeechState
}

/**
 * Thin wrapper over Android's on-device [SpeechRecognizer]. Must be used from the main thread.
 * In production the audio would stream to the backend instead; the UI contract stays the same.
 */
class SpeechController(private val context: Context) {
    private val _state = MutableStateFlow<SpeechState>(SpeechState.Idle)
    val state: StateFlow<SpeechState> = _state.asStateFlow()
    private var recognizer: SpeechRecognizer? = null

    val isAvailable: Boolean get() = SpeechRecognizer.isRecognitionAvailable(context)

    fun start(languageTag: String) {
        if (!isAvailable) {
            _state.value = SpeechState.Failed(SpeechRecognizer.ERROR_CLIENT, noMatch = false)
            return
        }
        cancel()
        val r = SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = r
        r.setRecognitionListener(listener)
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2500L)
        _state.value = SpeechState.Listening()
        runCatching { r.startListening(intent) }.onFailure { _state.value = SpeechState.Failed(SpeechRecognizer.ERROR_CLIENT, false) }
    }

    /** Stop listening and deliver what was heard so far. */
    fun stop() {
        recognizer?.stopListening()
    }

    fun cancel() {
        recognizer?.cancel()
        recognizer?.destroy()
        recognizer = null
        _state.value = SpeechState.Idle
    }

    fun reset() {
        _state.value = SpeechState.Idle
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = Unit
        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) {
            val level = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
            _state.update { if (it is SpeechState.Listening) it.copy(level = level) else it }
        }

        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit
        override fun onError(error: Int) {
            val partial = (_state.value as? SpeechState.Listening)?.partial.orEmpty()
            _state.value = if (partial.isNotBlank()) SpeechState.Final(partial)
            else SpeechState.Failed(error, noMatch = error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
        }

        override fun onResults(results: Bundle?) {
            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
            val partial = (_state.value as? SpeechState.Listening)?.partial.orEmpty()
            val best = text.ifBlank { partial }
            _state.value = if (best.isBlank()) SpeechState.Failed(SpeechRecognizer.ERROR_NO_MATCH, true) else SpeechState.Final(best)
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
            if (text.isNotBlank()) _state.update { if (it is SpeechState.Listening) it.copy(partial = text) else it }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }
}

/**
 * Reads agent replies aloud with Android TextToSpeech, paced like a person talking:
 *  - "…" becomes a real pause and sentences get a short breath between them;
 *  - each sentence varies slightly in speed and pitch, so it doesn't sound like one flat line;
 *  - a soft sigh (a short breath sound) comes before sympathetic lines such as "yeh sunke bura laga";
 *  - a light opener ("Hmm…", "Achha…") is added now and then when a reply starts cold.
 * [pulse] ticks on every word so the glass bubble can move with the voice.
 */
class Speaker(context: Context) {
    private val appContext = context.applicationContext
    private val _speaking = MutableStateFlow(false)
    val speaking: StateFlow<Boolean> = _speaking.asStateFlow()
    private val _pulse = MutableStateFlow(0L)
    val pulse: StateFlow<Long> = _pulse.asStateFlow()

    /** True from the moment speak() is called until the reply has finished (including fetching the voice). */
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    /** Real loudness of the Gemini voice (0..1); 0 with the phone's voice, which reports words via [pulse]. */
    private val _level = MutableStateFlow(0f)
    val level: StateFlow<Float> = _level.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var cloudJob: Job? = null
    @Volatile private var cloudPlayer: com.bolosahayak.app.data.remote.PcmPlayer? = null
    private var ready = false
    private var turn = 0
    private var lastUtterance: String? = null
    private val tts: TextToSpeech = TextToSpeech(appContext) { status ->
        ready = status == TextToSpeech.SUCCESS
        if (ready) runCatching { tts.addEarcon(SIGH, sighFile(appContext).path) }
    }

    init {
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                _speaking.value = true
                _pulse.update { it + 1 }
            }

            override fun onDone(utteranceId: String?) {
                if (utteranceId == lastUtterance) {
                    _speaking.value = false
                    _busy.value = false
                }
            }

            override fun onStop(utteranceId: String?, interrupted: Boolean) {
                if (utteranceId == lastUtterance) {
                    _speaking.value = false
                    _busy.value = false
                }
            }

            override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
                _pulse.update { it + 1 }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                _speaking.value = false
                _busy.value = false
            }
        })
    }

    /**
     * Speaks with Sahayak's Gemini voice when the server offers it (natural, warm, real pauses and sighs),
     * otherwise with the best voice installed on the phone. [male] picks the male voice.
     */
    fun speak(text: String, languageTag: String, rate: Float = 1f, male: Boolean = false, natural: Boolean = true) {
        stop()
        _busy.value = true
        val cloud = if (natural) com.bolosahayak.app.di.ServiceLocator.cloudVoice else null
        if (cloud == null) {
            speakOnPhone(text, languageTag, rate, male, natural)
            return
        }
        val myTurn = ++turn
        val chunks = SpeechChunks.split(text)
        if (chunks.isEmpty()) {
            _busy.value = false
            return
        }
        cloudJob = scope.launch {
            // Sentence by sentence: sentence one plays while the next is made, so Sahayak starts talking sooner.
            val parts = chunks.map { c -> async(start = kotlinx.coroutines.CoroutineStart.LAZY) { runCatching { cloud.fetch(c, languageTag, male) }.getOrNull() } }
            parts.take(2).forEach { it.start() }
            for ((i, part) in parts.withIndex()) {
                parts.getOrNull(i + 1)?.start()
                val audio = part.await()
                if (!isActive || turn != myTurn) return@launch
                if (audio == null) {
                    // No network, server busy, quota used up: say the rest with the phone's voice instead of staying silent.
                    parts.forEach { it.cancel() }
                    withContext(Dispatchers.Main) { speakOnPhone(chunks.drop(i).joinToString(" "), languageTag, rate, male, natural) }
                    return@launch
                }
                playCloud(audio.first, audio.second, rate, last = i == parts.lastIndex, myTurn = myTurn)
            }
        }
    }

    private suspend fun playCloud(pcm: ByteArray, sampleRate: Int, rate: Float, last: Boolean, myTurn: Int) {
        val player = com.bolosahayak.app.data.remote.PcmPlayer(sampleRate) { _level.value = it }
        cloudPlayer = player
        try {
            if (rate != 1f) player.setSpeed(rate)
            _speaking.value = true
            val chunk = sampleRate / 10 * 2 // 100 ms
            var i = 0
            while (i < pcm.size) {
                val end = minOf(pcm.size, i + chunk)
                player.play(pcm.copyOfRange(i, end - (end - i) % 2))
                i = end
            }
            val seconds = pcm.size / 2.0 / sampleRate / rate
            kotlinx.coroutines.delay((seconds * 1000).toLong() + if (last) 300 else 120)  // a natural breath between sentences
            while (player.pending) kotlinx.coroutines.delay(50)
        } finally {
            player.release()
            if (cloudPlayer === player) cloudPlayer = null
            // Between sentences the bubble keeps "speaking"; the mic opens only after the last one.
            if (last && turn == myTurn) {   // stop() already reset these for a reply that was cut off
                _level.value = 0f
                _speaking.value = false
                _busy.value = false
            }
        }
    }

    private fun speakOnPhone(text: String, languageTag: String, rate: Float, male: Boolean, natural: Boolean) {
        if (!ready) {
            _busy.value = false
            return
        }
        val locale = Locale.forLanguageTag(languageTag)
        if (tts.isLanguageAvailable(locale) >= TextToSpeech.LANG_AVAILABLE) tts.language = locale
        val voice = runCatching {
            val voices = tts.voices?.filter { it.locale.language == locale.language && "notInstalled" !in it.features }.orEmpty()
            // The best voice the phone has: highest quality first, and Google's network (neural) voices over
            // the older on-device ones when both exist. They fall back to on-device speech when offline.
            voices.filter { v -> v.name.contains("male", true) && (male != v.name.contains("female", true)) }.maxByOrNull { it.quality }
                ?: voices.maxWithOrNull(compareBy({ it.quality }, { if (it.isNetworkConnectionRequired) 1 else 0 }, { -it.latency }))
        }.getOrNull()
        if (voice != null) runCatching { tts.voice = voice }
        val basePitch = if (male && voice == null) 0.82f else 1f
        tts.stop()
        turn++
        val parts = if (natural) Humanize.plan(text, languageTag, turn) else listOf(Humanize.Part.Say(text))
        if (parts.isEmpty()) {
            _busy.value = false
            return
        }
        parts.forEachIndexed { i, part ->
            val id = "bs-$turn-$i"
            if (i == parts.lastIndex) lastUtterance = id
            when (part) {
                is Humanize.Part.Say -> {
                    tts.setSpeechRate(rate * part.rate)
                    tts.setPitch(basePitch * part.pitch)
                    tts.speak(part.text, TextToSpeech.QUEUE_ADD, null, id)
                }
                is Humanize.Part.Pause -> tts.playSilentUtterance(part.ms, TextToSpeech.QUEUE_ADD, id)
                Humanize.Part.Sigh -> tts.playEarcon(SIGH, TextToSpeech.QUEUE_ADD, null, id)
            }
        }
    }

    fun stop() {
        turn++
        cloudJob?.cancel()
        cloudJob = null
        cloudPlayer?.let { it.flush(); it.release() }
        cloudPlayer = null
        tts.stop()
        _level.value = 0f
        _speaking.value = false
        _busy.value = false
    }

    fun shutdown() {
        stop()
        scope.cancel()
        tts.shutdown()
    }

    private companion object {
        const val SIGH = "[sigh]"

        /** A soft exhale, made once on the phone: shaped breathy noise, 0.55 s, quiet. No recording is shipped. */
        fun sighFile(context: Context): java.io.File {
            val f = java.io.File(context.cacheDir, "sigh.wav")
            if (f.exists()) return f
            val rate = 22050
            val n = (rate * 0.55).toInt()
            val rnd = java.util.Random(7)
            val pcm = ShortArray(n)
            var lp = 0.0
            var lp2 = 0.0
            for (i in 0 until n) {
                val t = i.toDouble() / n
                val env = Math.sin(Math.PI * Math.pow(t, 0.6)) * Math.exp(-2.2 * t)   // quick in, long fading out
                val white = rnd.nextGaussian()
                lp += 0.18 * (white - lp)          // two low-pass stages → breathy, not hissy
                lp2 += 0.35 * (lp - lp2)
                pcm[i] = (lp2 * env * 9000).toInt().coerceIn(-32768, 32767).toShort()
            }
            java.io.DataOutputStream(java.io.BufferedOutputStream(java.io.FileOutputStream(f))).use { out ->
                fun le32(v: Int) { out.write(v and 0xff); out.write(v shr 8 and 0xff); out.write(v shr 16 and 0xff); out.write(v shr 24 and 0xff) }
                fun le16(v: Int) { out.write(v and 0xff); out.write(v shr 8 and 0xff) }
                out.writeBytes("RIFF"); le32(36 + n * 2); out.writeBytes("WAVE")
                out.writeBytes("fmt "); le32(16); le16(1); le16(1); le32(rate); le32(rate * 2); le16(2); le16(16)
                out.writeBytes("data"); le32(n * 2)
                pcm.forEach { le16(it.toInt()) }
            }
            return f
        }
    }
}

/** How a reply is broken into spoken pieces. Pure logic, unit-tested. */
object Humanize {
    sealed interface Part {
        data class Say(val text: String, val rate: Float = 1f, val pitch: Float = 1f) : Part
        data class Pause(val ms: Long) : Part
        data object Sigh : Part
    }

    private val sympathy = Regex("(?i)(bura laga|sorry|maaf|dukh|nuksaan bahut|ghabraiye mat|don't worry|i'm sorry|akeli nahi)")
    private val opener = Regex("(?i)^(hmm|achha|acha|okay|ok|ji|haan|oh|theek|right|alright|namaste|hello)")
    private val openersHi = listOf("Hmm… ", "Achha… ", "Ji… ")
    private val openersEn = listOf("Hmm… ", "Okay… ", "Right… ")

    fun plan(text: String, languageTag: String, turn: Int): List<Part> {
        val out = mutableListOf<Part>()
        var t = text.trim()
        if (t.isEmpty()) return out
        if (sympathy.containsMatchIn(t)) {
            out += Part.Sigh
            out += Part.Pause(120)
        } else if (turn % 3 == 2 && !opener.containsMatchIn(t) && t.contains("?")) {
            // Now and then, on questions, a thinking sound first, like a person would.
            val list = if (languageTag.startsWith("en")) openersEn else openersHi
            t = list[turn % list.size] + t
        }
        // Split on "…" (a pause) and on sentence ends (a breath).
        val chunks = Regex("(?<=…)|(?<=\\.\\.\\.)|(?<=[.?!।])\\s+").split(t).map { it.trim() }.filter { it.isNotEmpty() }
        chunks.forEachIndexed { i, chunk ->
            val clean = chunk.removeSuffix("…").removeSuffix("...").trim()
            if (clean.isNotEmpty()) {
                // Small, deterministic variation per sentence: questions lift slightly at the end of the turn.
                val wobble = ((i * 37 + turn * 11) % 7 - 3) / 100f
                val question = clean.endsWith("?")
                out += Part.Say(clean, rate = 1f + wobble, pitch = if (question) 1.04f else 1f - wobble / 2)
            }
            if (i < chunks.lastIndex) out += Part.Pause(if (chunk.endsWith("…") || chunk.endsWith("...")) 380 else 160)
        }
        return out
    }
}
