package com.bolosahayak.app.data.remote

/**
 * Sahayak's speaking voice from the server (Gemini text-to-speech): warm, natural, with real pauses and a
 * soft sigh where it fits. Much better than the phone's built-in voice. Used only when the server says
 * `tts_voice: true`; any failure falls back to the phone's own voice.
 */
class CloudVoice(private val api: ApiService) {
    /** The last sentences heard, kept in memory only: repeated questions play again with no network call. */
    private val recent = object : LinkedHashMap<String, Pair<ByteArray, Int>>(48, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<ByteArray, Int>>?) = size > 40
    }

    /** Fetches the reply as 24 kHz mono 16-bit PCM (the WAV header is removed). */
    suspend fun fetch(text: String, languageTag: String, male: Boolean): Pair<ByteArray, Int> {
        val key = "$languageTag|$male|$text"
        synchronized(recent) { recent[key] }?.let { return it }
        val wav = api.tts(TtsRequestDto(text.take(600), languageTag, if (male) "male" else "female")).use { it.bytes() }
        return pcmFromWav(wav).also { synchronized(recent) { recent[key] = it } }
    }

    companion object {
        /** Finds the "data" chunk of a WAV file; returns (pcm, sampleRate). */
        fun pcmFromWav(wav: ByteArray): Pair<ByteArray, Int> {
            require(wav.size > 44 && String(wav, 0, 4) == "RIFF" && String(wav, 8, 4) == "WAVE") { "not a WAV file" }
            fun le32(at: Int) = (wav[at].toInt() and 0xff) or ((wav[at + 1].toInt() and 0xff) shl 8) or
                ((wav[at + 2].toInt() and 0xff) shl 16) or ((wav[at + 3].toInt() and 0xff) shl 24)
            var rate = 24_000
            var i = 12
            while (i + 8 <= wav.size) {
                val id = String(wav, i, 4)
                val size = le32(i + 4)
                if (id == "fmt ") rate = le32(i + 12)
                if (id == "data") return wav.copyOfRange(i + 8, minOf(wav.size, i + 8 + size)) to rate
                i += 8 + size + (size and 1)
            }
            error("no audio data")
        }
    }
}
