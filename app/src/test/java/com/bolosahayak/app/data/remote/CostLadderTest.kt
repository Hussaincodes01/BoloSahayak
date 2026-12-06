package com.bolosahayak.app.data.remote

import com.bolosahayak.app.data.model.Language
import com.bolosahayak.app.data.model.SessionState
import com.bolosahayak.app.data.model.Topic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CostLadderTest {
    private val start = SessionState(topic = Topic.Fraud, language = Language.entries.first())

    @Test fun escalate_event_marks_the_session_for_live_voice() {
        val s = start.copy(agentTyping = true).applyEvent(SessionEventDto(type = "escalate", id = "escalate"), "escalate")
        assertTrue(s.escalate)
        assertFalse(s.agentTyping)
        assertTrue(s.items.isEmpty())
    }

    @Test fun config_from_an_older_server_keeps_live_voice_from_the_start() {
        val old = Network.json.decodeFromString(AgentConfigDto.serializer(), """{"version":"1","live_voice":true}""")
        assertEquals("always", old.liveMode)
        val now = Network.json.decodeFromString(AgentConfigDto.serializer(), """{"version":"2","live_voice":true,"live_mode":"escalate"}""")
        assertEquals("escalate", now.liveMode)
    }
}
