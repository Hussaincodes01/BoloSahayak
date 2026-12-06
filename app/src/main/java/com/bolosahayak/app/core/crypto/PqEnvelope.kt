package com.bolosahayak.app.core.crypto

import com.bolosahayak.app.data.remote.EnvelopeDto
import com.bolosahayak.app.data.remote.PqKeysDto
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.bouncycastle.crypto.agreement.X25519Agreement
import org.bouncycastle.crypto.digests.SHA256Digest
import org.bouncycastle.crypto.generators.HKDFBytesGenerator
import org.bouncycastle.crypto.params.HKDFParameters
import org.bouncycastle.crypto.params.X25519PrivateKeyParameters
import org.bouncycastle.crypto.params.X25519PublicKeyParameters
import org.bouncycastle.pqc.crypto.mldsa.MLDSAParameters
import org.bouncycastle.pqc.crypto.mldsa.MLDSAPublicKeyParameters
import org.bouncycastle.pqc.crypto.mldsa.MLDSASigner
import org.bouncycastle.pqc.crypto.mlkem.MLKEMGenerator
import org.bouncycastle.pqc.crypto.mlkem.MLKEMParameters
import org.bouncycastle.pqc.crypto.mlkem.MLKEMPublicKeyParameters
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Post-quantum hybrid envelope, the same construction as backend/app/pq.py:
 *
 *   ikm = ML-KEM-768 shared secret ‖ X25519 shared secret
 *   key = HKDF-SHA256(ikm, salt "BS-PQ-v1", info "BS-PQ-v1" ‖ ct_mlkem ‖ eph_x25519_pub ‖ server_x25519_pub)
 *   AES-256-GCM, random 12-byte nonce, AAD "BS-PQ-v1|<purpose>|<install id>"
 *
 * An attacker has to break both ML-KEM (FIPS 203, post-quantum) and X25519 (classical) to read a case, so
 * traffic recorded today stays private even against a future quantum computer.
 */
object PqEnvelope {
    private val LABEL = "BS-PQ-v1".toByteArray()
    private val random = SecureRandom()

    // java.util.Base64 (Android 8+), so this also runs in plain JVM tests.
    private fun b64(b: ByteArray): String = java.util.Base64.getEncoder().encodeToString(b)
    private fun unb64(s: String): ByteArray = java.util.Base64.getDecoder().decode(s)

    fun aad(purpose: String, installId: String): ByteArray = LABEL + "|$purpose|$installId".toByteArray()

    /** Server keys after their ML-DSA-65 signature checked out. */
    class Keys(val kid: String, val mlkem: ByteArray, val x25519: ByteArray)

    /**
     * Checks the ML-DSA-65 signature on `GET /v1/keys` against the key pinned at build time.
     * Returns null (seal nothing, send over TLS only) if the signature is wrong or the keys look malformed.
     */
    fun verify(doc: PqKeysDto, pinnedSigningKey: String): Keys? = runCatching { verifyOrThrow(doc, pinnedSigningKey) }.getOrNull()

    fun verifyOrThrow(doc: PqKeysDto, pinnedSigningKey: String): Keys {
        val mlkem = unb64(doc.mlkem768)
        val x = unb64(doc.x25519)
        require(mlkem.size == 1184 && x.size == 32 && doc.suite == "X25519MLKEM768-HKDF-SHA256-AES256GCM")
        if (pinnedSigningKey.isNotBlank()) {
            // The pin is either the full ML-DSA public key, or "sha256:<base64url>" of it (short enough for a QR code).
            val signerKey = if (pinnedSigningKey.startsWith("sha256:")) {
                val pub = unb64(doc.sigPub)
                val fp = java.util.Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(java.security.MessageDigest.getInstance("SHA-256").digest(pub))
                require(java.security.MessageDigest.isEqual(fp.toByteArray(), pinnedSigningKey.removePrefix("sha256:").toByteArray())) { "signing key does not match the pin" }
                pub
            } else {
                unb64(pinnedSigningKey)
            }
            val signer = MLDSASigner()
            signer.init(false, MLDSAPublicKeyParameters(MLDSAParameters.ml_dsa_65, signerKey))
            val msg = canonical(doc)
            signer.update(msg, 0, msg.size)
            require(signer.verifySignature(unb64(doc.sig))) { "bad signature over ${String(msg)}" }
        }
        return Keys(doc.kid, mlkem, x)
    }

    /** The signed bytes: the document without `sig`, keys sorted, no spaces (same as pq.canonical on the server). */
    fun canonical(doc: PqKeysDto): ByteArray {
        val obj = buildJsonObject {
            // Alphabetical order.
            put("issued_at", JsonPrimitive(doc.issuedAt))
            put("kid", JsonPrimitive(doc.kid))
            put("mlkem768", JsonPrimitive(doc.mlkem768))
            put("sig_alg", JsonPrimitive(doc.sigAlg))
            if (doc.sigPub.isNotEmpty()) put("sig_pub", JsonPrimitive(doc.sigPub))
            put("suite", JsonPrimitive(doc.suite))
            put("x25519", JsonPrimitive(doc.x25519))
        }
        return Json.encodeToString(kotlinx.serialization.json.JsonObject.serializer(), obj).toByteArray()
    }

    fun seal(keys: Keys, plaintext: ByteArray, aad: ByteArray): EnvelopeDto {
        val enc = MLKEMGenerator(random).generateEncapsulated(MLKEMPublicKeyParameters(MLKEMParameters.ml_kem_768, keys.mlkem))
        val ssKem = enc.secret
        val ctKem = enc.encapsulation

        val eph = X25519PrivateKeyParameters(random)
        val ephPub = eph.generatePublicKey().encoded
        val ssX = ByteArray(32)
        X25519Agreement().apply { init(eph) }.calculateAgreement(X25519PublicKeyParameters(keys.x25519, 0), ssX, 0)

        val key = ByteArray(32)
        HKDFBytesGenerator(SHA256Digest()).apply {
            init(HKDFParameters(ssKem + ssX, LABEL, LABEL + ctKem + ephPub + keys.x25519))
        }.generateBytes(key, 0, 32)

        val nonce = ByteArray(12).also { random.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
        cipher.updateAAD(aad)
        val data = cipher.doFinal(plaintext)
        ssKem.fill(0); ssX.fill(0); key.fill(0)
        return EnvelopeDto(v = 1, kid = keys.kid, ct = b64(ctKem), ek = b64(ephPub), n = b64(nonce), d = b64(data))
    }
}
