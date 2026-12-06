package com.bolosahayak.app.data.fake

import com.bolosahayak.app.data.model.ChatItem
import com.bolosahayak.app.data.model.Language
import com.bolosahayak.app.data.model.SessionState
import com.bolosahayak.app.data.model.SlotStatus
import com.bolosahayak.app.data.model.ToolState
import com.bolosahayak.app.data.model.Topic
import com.bolosahayak.app.data.repository.AssistantSession
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Plays the scripted conversations end to end, the way the chat screen drives them. */
class FakeAssistantTest {
    private val repo = FakeAssistantRepository()

    private suspend fun AssistantSession.settled(): SessionState = withTimeout(20_000) {
        // A turn is over when the agent has stopped typing and its last message is an agent line.
        state.first { !it.agentTyping && it.items.lastOrNull() is ChatItem.Agent && it.items.none { i -> i is ChatItem.Tool && i.state == ToolState.Running } }
    }

    private suspend fun AssistantSession.reply(text: String): SessionState {
        val before = state.value.items.size
        send(text)
        withTimeout(20_000) { state.first { it.items.size > before } }
        return settled()
    }

    private fun SessionState.lastAgent() = (items.last { it is ChatItem.Agent } as ChatItem.Agent).text

    @Test fun everyTopicCompletesWithDemoAnswers() = runBlocking {
        for (topic in listOf(Topic.Fraud, Topic.Crop, Topic.Rail)) {
            val s = repo.open(topic, Language.Hindi)
            var turns = 0
            while (!s.state.value.complete && turns++ < 12) {
                val before = s.state.value.items.size
                s.answerWithSample()
                withTimeout(20_000) { s.state.first { it.items.size > before } }
                s.settled()
            }
            val state = s.state.value
            assertTrue("$topic did not finish", state.complete)
            val open = state.slots.filter { it.status != SlotStatus.Filled }
            if (topic == Topic.Crop) {
                // Photos are taken on their own screen, never faked in the chat.
                assertEquals(listOf("photos"), open.map { it.key })
                assertEquals(SlotStatus.Active, open.single().status)
                assertTrue(state.items.any { it is ChatItem.Tool && it.tool == "TOOL · CAMERA" && it.state == ToolState.NeedsYou })
            } else {
                assertTrue("$topic left slots empty: $open", open.isEmpty())
            }
            s.close()
        }
    }

    @Test fun talkingAfterTheEndStillGetsAnAnswer() = runBlocking {
        val s = repo.open(Topic.Rail, Language.Hindi, opening = "Coach B2 mein paani nahi hai. PNR 4521367890.")
        s.settled()
        assertTrue(s.reply("haan").complete)
        val st = s.reply("aur kuch?")
        assertFalse(st.agentTyping)
        assertTrue(st.lastAgent().startsWith("Saari details mil gayi"))
        s.close()
    }

    @Test fun missingOpeningDetailsAreAskedNotInvented() = runBlocking {
        val s = repo.open(Topic.Fraud, Language.Hindi, opening = "Mere paise kat gaye")
        val st = s.settled()
        assertEquals(SlotStatus.Active, st.slots.first { it.key == "amount" }.status)
        assertEquals("Kitne paise gaye?", st.lastAgent())
        val afterAmount = s.reply("paanch hazaar")
        assertEquals("₹5,000", afterAmount.slots.first { it.key == "amount" }.value)
        assertEquals(SlotStatus.Active, afterAmount.slots.first { it.key == "when" }.status)
        s.close()
    }

    @Test fun railReadsPnrBackAndAcceptsCorrection() = runBlocking {
        val s = repo.open(Topic.Rail, Language.Hindi, opening = "Coach B2 mein paani nahi hai. PNR 4521367890.")
        var st = s.settled()
        assertEquals("452 136 7890", st.slots.first { it.key == "pnr" }.value)
        assertTrue(st.lastAgent().startsWith("Samajh gaya"))
        assertTrue(st.lastAgent().endsWith("Sahi hai?"))

        st = s.reply("nahi, galat hai")
        assertEquals(SlotStatus.Active, st.slots.first { it.key == "pnr" }.status)

        st = s.reply("teen hai") // not a PNR: asked again, nothing saved
        assertTrue(st.lastAgent().startsWith("PNR 10 number"))

        st = s.reply("4521367891")
        assertEquals("452 136 7891", st.slots.first { it.key == "pnr" }.value)
        assertTrue(st.lastAgent().contains("ek. Sahi hai?"))

        st = s.reply("haan")
        assertTrue(st.complete)
        assertEquals("B2 · 34", st.slots.first { it.key == "coach" }.value)
        assertTrue(st.items.any { it is ChatItem.Tool && it.state == ToolState.NeedsYou && it.tool == "TOOL · SMS" })
        s.close()
    }

    @Test fun secretsAreNeverKept() = runBlocking {
        val s = repo.open(Topic.Fraud, Language.Hindi)
        s.send("mera OTP 482913 hai")
        val st = s.state.value
        assertTrue(st.safetyStop)
        assertFalse(st.items.any { it is ChatItem.User && "482913" in it.text })
        assertTrue(st.items.any { it is ChatItem.Safety })
        s.dismissSafetyStop()
        assertFalse(s.state.value.safetyStop)
        s.close()
    }

    @Test fun cropOpeningIsUnderstood() = runBlocking {
        val s = repo.open(Topic.Crop, Language.Hindi, opening = "Kal shaam ole gire, gehun ki fasal kharab ho gayi.")
        val st = s.settled()
        assertEquals("Wheat · hailstorm", st.slots.first { it.key == "crop" }.value)
        assertTrue(st.slots.first { it.key == "when" }.value.endsWith("evening"))
        assertEquals(SlotStatus.Active, st.slots.first { it.key == "village" }.status)
        s.close()
    }

    @Test fun messagesSentQuicklyAreAllAnswered() = runBlocking {
        val s = repo.open(Topic.Rail, Language.Hindi, opening = "Coach B2 mein paani nahi hai. PNR 4521367890.")
        s.settled()
        s.send("nahi") // no waiting between the two
        s.send("4521367891")
        val st = withTimeout(20_000) { s.state.first { it.slots.first { slot -> slot.key == "pnr" }.value == "452 136 7891" && !it.agentTyping } }
        assertTrue(st.lastAgent().endsWith("Sahi hai?"))
        s.close()
    }
}
