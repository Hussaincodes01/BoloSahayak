package com.bolosahayak.app.data.remote

import com.bolosahayak.app.data.model.ChatItem
import com.bolosahayak.app.data.model.Language
import com.bolosahayak.app.data.model.SlotStatus
import com.bolosahayak.app.data.model.ToolState
import com.bolosahayak.app.data.model.Topic
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Checks that a backend speaks the app's API contract, using the app's own Retrofit and WebSocket code.
 * Skipped unless BS_API_URL is set, e.g. against the reference server in backend-mock/:
 *
 *   BS_API_URL=http://127.0.0.1:8080/v1/ ./gradlew :app:testDebugUnitTest --tests '*BackendContractTest*'
 */
@RunWith(androidx.test.ext.junit.runners.AndroidJUnit4::class)
@Config(sdk = [35])
class BackendContractTest {
    private val baseUrl: String? = System.getenv("BS_API_URL")?.let { if (it.endsWith("/")) it else "$it/" }
    private val tokens = TokenHolder().apply { installId = "contract-test" }
    private val client by lazy { Network.client(tokens) }
    private val api by lazy { Network.api(client, baseUrl!!) }

    @Before fun needsServer() = assumeTrue("Set BS_API_URL to run against a backend", baseUrl != null)

    @Test fun configHasHelplines() = runBlocking {
        val cfg = api.config("hi")
        assertTrue(cfg.helplines.isNotEmpty())
        assertTrue(cfg.helplines.all { it.number.isNotBlank() })
    }

    @Test fun casesRoundTrip() = runBlocking {
        val dto = CaseUpsertDto(agent = "Fraud", lang = "hi-IN", status = "Open", slots = mapOf("amount" to "₹5,000"), createdAt = 1L, deviceInstallId = "contract-test")
        val id = api.createCase(dto).id
        assertTrue(id.isNotBlank())
        api.updateCase(id, dto.copy(status = "Done"))
        assertEquals("Done", api.getCase(id).status)
        assertTrue(api.document(id, DocumentRequest()).text.isNotBlank())
    }

    /** The case travels in the post-quantum envelope; CI starts the server with the test keys and pins their signer. */
    @Test fun sealedCaseRoundTrip() = runBlocking {
        val pinned = System.getenv("BS_PQ_PINNED").orEmpty()
        val keys = PqKeyStore(api, pinned).get()
        assertTrue("server keys must verify against the pinned ML-DSA key", keys != null)
        val sealed = com.bolosahayak.app.core.crypto.PqEnvelope.seal(
            keys!!, """{"pnr":"452 136 7890"}""".toByteArray(), com.bolosahayak.app.core.crypto.PqEnvelope.aad("case", "contract-test"),
        )
        val id = api.createCase(CaseUpsertDto(agent = "Rail", lang = "hi-IN", status = "Open", sealed = sealed, createdAt = 1L, deviceInstallId = "contract-test")).id
        assertEquals(mapOf("pnr" to "452 136 7890"), api.getCase(id).slots)
    }

    @Test fun draftsArriveAtTheEnd() = runBlocking {
        val session = ProxyAssistantRepository(client, baseUrl!!).open(Topic.Rail, Language.English, opening = null)
        withTimeout(10_000) { session.state.first { it.connected } }
        for (answer in listOf("No water in coach B2", "4521367890", "yes", "B2 34")) {
            if (session.state.value.complete) break
            val before = session.state.value.items.size
            session.send(answer)
            withTimeout(10_000) { session.state.first { !it.agentTyping && it.items.size > before + 1 } }
        }
        val st = withTimeout(10_000) { session.state.first { it.complete } }
        assertTrue(st.items.any { it is ChatItem.Draft && it.channel == "sms" && it.to == "139" })
        session.close()
    }

    @Test fun reportAndLiveToken() = runBlocking {
        api.report(ReportDto("answer", "other", "", "test"))
        assertTrue(api.liveToken(LiveTokenRequest("hi-IN", "Fraud")).token.isNotBlank())
    }

    @Test fun voiceSocketFillsSlotsAndCompletes() = runBlocking {
        val session = ProxyAssistantRepository(client, baseUrl!!).open(Topic.Rail, Language.Hindi, opening = null)
        withTimeout(10_000) { session.state.first { it.connected && it.items.any { i -> i is ChatItem.Agent } } }
        for (answer in listOf("Coach B2 mein paani nahi hai", "4521367890", "B2 34", "haan", "theek hai")) {
            if (session.state.value.complete) break
            val before = session.state.value.items.size
            session.send(answer)
            withTimeout(10_000) { session.state.first { !it.agentTyping && it.items.size > before + 1 } }
        }
        val st = withTimeout(10_000) { session.state.first { it.complete } }
        assertTrue(st.slots.isNotEmpty())
        assertTrue(st.slots.any { it.status == SlotStatus.Filled })
        assertTrue(st.items.any { it is ChatItem.Tool && it.state == ToolState.NeedsYou })
        session.close()
    }

    @Test fun secretsNeverLeaveThePhone() = runBlocking {
        val session = ProxyAssistantRepository(client, baseUrl!!).open(Topic.Fraud, Language.Hindi, opening = null)
        withTimeout(10_000) { session.state.first { it.connected } }
        session.send("mera OTP 482913 hai")
        val st = session.state.value
        assertTrue(st.safetyStop)
        assertTrue(st.items.none { it is ChatItem.User && "482913" in it.text })
        session.close()
    }
}
