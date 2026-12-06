package com.bolosahayak.app.data.device

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.flow.MutableStateFlow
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

/** Reads agent replies and the complaint aloud with Android TextToSpeech. */
class Speaker(context: Context) {
    private val _speaking = MutableStateFlow(false)
    val speaking: StateFlow<Boolean> = _speaking.asStateFlow()
    private var ready = false
    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status -> ready = status == TextToSpeech.SUCCESS }

    init {
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                _speaking.value = true
            }

            override fun onDone(utteranceId: String?) {
                _speaking.value = false
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                _speaking.value = false
            }
        })
    }

    /** [male] picks a male on-device voice when one exists, else lowers the pitch (Arjun vs Asha). */
    fun speak(text: String, languageTag: String, rate: Float = 1f, male: Boolean = false) {
        if (!ready) return
        val locale = Locale.forLanguageTag(languageTag)
        if (tts.isLanguageAvailable(locale) >= TextToSpeech.LANG_AVAILABLE) tts.language = locale
        val voice = runCatching {
            tts.voices?.filter { it.locale.language == locale.language && !it.isNetworkConnectionRequired }
                ?.firstOrNull { v -> v.name.contains("male", true) && (male != v.name.contains("female", true)) }
        }.getOrNull()
        if (voice != null) runCatching { tts.voice = voice }
        tts.setPitch(if (male && voice == null) 0.82f else 1f)
        tts.setSpeechRate(rate)
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "bs-${text.hashCode()}")
    }

    fun stop() {
        tts.stop()
        _speaking.value = false
    }

    fun shutdown() {
        tts.stop()
        tts.shutdown()
    }
}
