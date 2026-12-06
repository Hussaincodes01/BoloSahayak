package com.bolosahayak.app.core.crypto

import com.bolosahayak.app.data.remote.Network
import com.bolosahayak.app.data.remote.PqKeysDto
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

/**
 * Test vectors come from the Python server (backend/app/pq.py). The sealed envelope is written to
 * app/build/pq-interop/envelope.json, and CI opens it with the server code (backend/tests/pq_interop.py).
 */
/** Plain JVM test: Robolectric's android-all jar carries an old Bouncy Castle that would hide the app's one. */
class PqEnvelopeTest {
    private val vec: JsonObject = Network.json.parseToJsonElement(
        javaClass.classLoader!!.getResource("pq/vectors.json").readText(),
    ).jsonObject
    private val doc = Network.json.decodeFromJsonElement(PqKeysDto.serializer(), vec["keys"]!!)
    private val pinned = vec["sig_public"]!!.jsonPrimitive.content

    @Test fun signedKeysVerifyAgainstThePinnedKey() {
        assertNotNull(PqEnvelope.verifyOrThrow(doc, pinned))
    }

    @Test fun shortFingerprintPinWorks() {
        val fp = vec["fingerprint"]!!.jsonPrimitive.content
        assertNotNull(PqEnvelope.verifyOrThrow(doc, fp))
        // Someone else's signing key with a valid signature of its own is still rejected by the pin.
        assertNull(PqEnvelope.verify(doc.copy(sigPub = pinned.reversed()), fp))
        assertNull(PqEnvelope.verify(doc, "sha256:AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"))
    }

    @Test fun swappedKeyIsRejected() {
        assertNull(PqEnvelope.verify(doc.copy(kid = "attacker"), pinned))
        assertNull(PqEnvelope.verify(doc.copy(sig = doc.sig.reversed()), pinned))
    }

    @Test fun sealsForTheServer() {
        val keys = PqEnvelope.verify(doc, pinned)!!
        val installId = "test-install-0001"
        val plain = """{"pnr":"452 136 7890"}"""
        val env = PqEnvelope.seal(keys, plain.toByteArray(), PqEnvelope.aad("case", installId))
        assertEquals(1088, java.util.Base64.getDecoder().decode(env.ct).size)
        assertEquals(32, java.util.Base64.getDecoder().decode(env.ek).size)
        val out = File("build/pq-interop").apply { mkdirs() }
        val json = buildJsonObject {
            put("install_id", installId)
            put("expected", Network.json.parseToJsonElement(plain))
            put("envelope", Network.json.encodeToJsonElement(com.bolosahayak.app.data.remote.EnvelopeDto.serializer(), env))
        }
        File(out, "envelope.json").writeText(json.toString())
    }
}
