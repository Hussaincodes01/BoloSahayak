package com.bolosahayak.app.feature.assistant

import com.bolosahayak.app.data.model.Language
import com.bolosahayak.app.data.model.Topic
import com.bolosahayak.app.data.repository.AssistantSession
import com.bolosahayak.app.di.ServiceLocator

/**
 * Keeps the one live conversation alive across the chat → review → hand-off screens,
 * so the slots the agent collected are shared by all of them.
 */
object Sessions {
    var current: AssistantSession? = null
        private set

    fun start(topic: Topic, language: Language, opening: String?): AssistantSession {
        current?.close()
        return ServiceLocator.assistant.open(topic, language, opening).also { current = it }
    }

    fun getOrStart(topic: Topic, language: Language): AssistantSession =
        current?.takeIf { it.state.value.topic == topic || topic == Topic.General } ?: start(topic, language, null)

    fun end() {
        current?.close()
        current = null
    }
}
