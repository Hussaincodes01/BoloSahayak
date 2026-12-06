package com.bolosahayak.app.core.crypto

import androidx.test.ext.junit.runners.AndroidJUnit4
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
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

/**
 * Test vectors come from the Python server (backend/app/pq.py). The sealed envelope is written to
 * app/build/pq-interop/envelope.json, and CI opens it with the server code (backend/tests/pq_interop.py).
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class PqEnvelopeTest {
    private val vec: JsonObject = Network.json.parseToJsonElement(
        javaClass.classLoader!!.getResource("pq/vectors.json").readText(),
    ).jsonObject
    private val doc = Network.json.decodeFromJsonElement(PqKeysDto.serializer(), vec["keys"]!!)
    private val pinned = vec["sig_public"]!!.jsonPrimitive.content

    @Test fun signedKeysVerifyAgainstThePinnedKey() {
        assertNotNull(PqEnvelope.verifyOrThrow(doc, pinned))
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
        assertEquals(1088, android.util.Base64.decode(env.ct, android.util.Base64.NO_WRAP).size)
        assertEquals(32, android.util.Base64.decode(env.ek, android.util.Base64.NO_WRAP).size)
        val out = File("build/pq-interop").apply { mkdirs() }
        val json = buildJsonObject {
            put("install_id", installId)
            put("expected", Network.json.parseToJsonElement(plain))
            put("envelope", Network.json.encodeToJsonElement(com.bolosahayak.app.data.remote.EnvelopeDto.serializer(), env))
        }
        File(out, "envelope.json").writeText(json.toString())
    }
}
