package com.bolosahayak.app.data.device

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HumanizeTest {
    @Test fun ellipsisBecomesAPause() {
        val parts = Humanize.plan("Ek second… UTR char-ek-do. Sahi hai?", "hi-IN", 1)
        assertTrue(parts.any { it is Humanize.Part.Pause && it.ms >= 300 })
        assertEquals(3, parts.count { it is Humanize.Part.Say })
    }

    @Test fun sympathySighsFirst() {
        val parts = Humanize.plan("Oh… yeh sunke bura laga. Kitne paise gaye?", "hi-IN", 1)
        assertEquals(Humanize.Part.Sigh, parts.first())
    }

    @Test fun questionsSometimesGetAThinkingSound() {
        val parts = Humanize.plan("Kitne paise gaye?", "hi-IN", 2)
        assertTrue((parts.first() as Humanize.Part.Say).text.startsWith("Hmm") || (parts.first() as Humanize.Part.Say).text.startsWith("Achha") || (parts.first() as Humanize.Part.Say).text.startsWith("Ji"))
    }
}
