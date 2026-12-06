package com.bolosahayak.app.core.templates

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The app reads the same templates.json as the server; these mirror backend/tests/test_security.py. */
class DraftTemplatesTest {
    private val templates = DraftTemplates.parse(
        listOf("../backend/app/agent/templates/templates.json", "backend/app/agent/templates/templates.json")
            .map(::File).first { it.exists() }.readText(),
    )

    @Test fun destinationsAreAllowListed() {
        assertTrue(templates.size >= 10)
        assertFalse(DraftTemplates.allowed("call", "9999999999"))
        assertFalse(DraftTemplates.allowed("web", "https://cybercrime.gov.in.evil.xyz"))
        assertFalse(DraftTemplates.allowed("web", "http://cybercrime.gov.in"))
        assertFalse(DraftTemplates.allowed("email", "attacker@evil.xyz"))
        assertTrue(DraftTemplates.allowed("web", "https://cybercrime.gov.in"))
    }

    @Test fun upiAndCardGetDifferentBankLetters() {
        val base = mapOf("amount" to "₹5,000", "story" to "Clicked a link")
        val upi = DraftTemplates.drafts(templates, "Fraud", base + ("method" to "UPI · PhonePe"), "en").map { it.template }
        val card = DraftTemplates.drafts(templates, "Fraud", base + ("method" to "Debit card"), "en").map { it.template }
        assertTrue("fraud_bank_upi_dispute" in upi && "fraud_bank_card_dispute" !in upi)
        assertTrue("fraud_bank_card_dispute" in card && "fraud_bank_upi_dispute" !in card)
        assertEquals("fraud_cybercrime_form", upi.first())
    }

    @Test fun missingDetailsAreDroppedNotLeftAsBlanks() {
        val d = DraftTemplates.drafts(templates, "Fraud", mapOf("amount" to "₹5,000"), "en").first { it.template == "fraud_1930_call" }
        assertEquals("Say: I lost ₹5,000. Please block the money.", d.body)
    }

    @Test fun valuesAreCleaned() {
        assertEquals("SBI [link]", DraftTemplates.clean("bank", "S\u200bBI evil.xyz/pay"))
        assertFalse(DraftTemplates.clean("story", "<script>").contains("<"))
    }
}
