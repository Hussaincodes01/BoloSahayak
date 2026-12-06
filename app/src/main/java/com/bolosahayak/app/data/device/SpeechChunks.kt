package com.bolosahayak.app.data.device

/**
 * Splits a reply into the pieces the server's voice is made in (backend/app/voice_tts.py `sentences` does the
 * same). Playing piece one while piece two is being made cuts the wait before Sahayak starts talking, and fixed
 * pieces ("Kitne paise gaye?") are already made and cached on the server, so they come back at once.
 * Very short sentences are joined to the next one so the voice doesn't sound choppy.
 */
object SpeechChunks {
    const val MIN_CHUNK = 24
    private val END = Regex("(?<=[.?!।])\\s+")

    fun split(text: String): List<String> {
        val out = mutableListOf<String>()
        var buf = ""
        for (raw in END.split(text.trim().replace(Regex("\\s+"), " "))) {
            val part = raw.trim()
            if (part.isEmpty()) continue
            buf = if (buf.isEmpty()) part else "$buf $part"
            if (buf.length >= MIN_CHUNK) {
                out += buf
                buf = ""
            }
        }
        if (buf.isNotEmpty()) out += buf
        return out
    }
}
