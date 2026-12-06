package com.bolosahayak.app.data.device

import org.junit.Assert.assertEquals
import org.junit.Test

/** Must split exactly like backend/app/voice_tts.py so the server's cached audio is hit. */
class SpeechChunksTest {
    @Test fun joins_short_sentences_like_the_server() {
        assertEquals(listOf("Namaste! Main Sahayak hoon.", "Batayiye… kya hua?"), SpeechChunks.split("Namaste! Main Sahayak hoon. Batayiye… kya hua?"))
        assertEquals(listOf("Achha… samajh gaya. Kitne paise gaye?"), SpeechChunks.split("Achha… samajh gaya. Kitne paise gaye?"))
    }

    @Test fun keeps_long_sentences_apart_and_trims_spaces() {
        val text = "UTR number bataiye.  Yeh 12 number ka hota hai, payment app ki history mein milega."
        assertEquals(listOf("UTR number bataiye. Yeh 12 number ka hota hai, payment app ki history mein milega."), SpeechChunks.split(text))
        assertEquals(emptyList<String>(), SpeechChunks.split("   "))
    }
}
