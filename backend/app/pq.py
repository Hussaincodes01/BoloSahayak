"""Post-quantum cryptography for BoloSahayak.

1. Hybrid envelope (app → server). Case details are sealed on the phone with BOTH X25519 and ML-KEM-768 (FIPS 203).
   The AES-256-GCM key comes from HKDF-SHA256 over both shared secrets, so an attacker must break both:
   today's computers can't break ML-KEM and X25519 is the well-tested classical fallback. This defends against
   "harvest now, decrypt later": recorded traffic stays private even if a quantum computer appears later.

       ikm  = ss_mlkem ‖ ss_x25519
       key  = HKDF-SHA256(ikm, salt="BS-PQ-v1", info="BS-PQ-v1" ‖ ct_mlkem ‖ eph_x25519_pub ‖ server_x25519_pub)
       ct   = AES-256-GCM(key, nonce, plaintext, aad = "BS-PQ-v1|" ‖ purpose ‖ "|" ‖ install_id)

2. Signatures (server → app). The server's public keys are signed with ML-DSA-65 (FIPS 204). The app pins the
   ML-DSA public key at build time, so nobody can swap in their own keys, even with a forged TLS certificate.

3. At rest, data is AES-256-GCM (crypto.py). A 256-bit key keeps about 128-bit strength against Grover's
   algorithm, which is why AES-256 is the recommended choice for the post-quantum era.

The same construction is implemented in the app (PqEnvelope.kt, Bouncy Castle) and checked against test vectors.
"""

from __future__ import annotations

import base64
import hashlib
import json
import os
import time

from cryptography.hazmat.primitives import hashes
from cryptography.hazmat.primitives.asymmetric import mldsa, mlkem, x25519
from cryptography.hazmat.primitives.ciphers.aead import AESGCM
from cryptography.hazmat.primitives.kdf.hkdf import HKDF
from cryptography.hazmat.primitives.serialization import Encoding, PublicFormat

SUITE = "X25519MLKEM768-HKDF-SHA256-AES256GCM"
LABEL = b"BS-PQ-v1"


def b64(b: bytes) -> str:
    return base64.b64encode(b).decode()


def unb64(s: str, max_len: int = 4096) -> bytes:
    if not isinstance(s, str) or len(s) > max_len * 4 // 3 + 4:
        raise ValueError("bad field")
    return base64.b64decode(s, validate=True)


def _derive(ss_kem: bytes, ss_x: bytes, ct_kem: bytes, eph_pub: bytes, srv_pub: bytes) -> bytes:
    return HKDF(algorithm=hashes.SHA256(), length=32, salt=LABEL,
                info=LABEL + ct_kem + eph_pub + srv_pub).derive(ss_kem + ss_x)


def aad_for(purpose: str, install_id: str) -> bytes:
    return LABEL + b"|" + purpose.encode() + b"|" + install_id.encode()


class PQKeys:
    """Server key set. Seeds come from Secret Manager (BS_PQ_KEM_SEED: 96 bytes, BS_PQ_SIG_SEED: 32 bytes, base64).
    Without them (dev) fresh keys are made at start-up."""

    def __init__(self, kem_seed_b64: str | None = None, sig_seed_b64: str | None = None):
        kem_seed = base64.b64decode(kem_seed_b64) if kem_seed_b64 else os.urandom(96)
        sig_seed = base64.b64decode(sig_seed_b64) if sig_seed_b64 else os.urandom(32)
        if len(kem_seed) != 96 or len(sig_seed) != 32:
            raise ValueError("BS_PQ_KEM_SEED must be 96 bytes and BS_PQ_SIG_SEED 32 bytes (base64)")
        self.kem = mlkem.MLKEM768PrivateKey.from_seed_bytes(kem_seed[:64])
        self.x = x25519.X25519PrivateKey.from_private_bytes(kem_seed[64:])
        self.sig = mldsa.MLDSA65PrivateKey.from_seed_bytes(sig_seed)
        self.kem_pub = self.kem.public_key().public_bytes_raw()
        self.x_pub = self.x.public_key().public_bytes(Encoding.Raw, PublicFormat.Raw)
        self.sig_pub = self.sig.public_key().public_bytes_raw()
        self.kid = hashlib.sha256(self.kem_pub + self.x_pub).hexdigest()[:16]
        self._published: dict | None = None

    # ---- published, signed key document (GET /v1/keys)

    def published(self) -> dict:
        if self._published is None:
            body = {"kid": self.kid, "suite": SUITE, "x25519": b64(self.x_pub), "mlkem768": b64(self.kem_pub),
                    "sig_alg": "ML-DSA-65", "sig_pub": b64(self.sig_pub), "issued_at": int(time.time())}
            body["sig"] = b64(self.sig.sign(canonical(body)))
            self._published = body
        return self._published

    def fingerprint(self) -> str:
        """Short pin for the signing key: "sha256:" + base64url(SHA-256(ML-DSA public key)). Fits in a link or QR code."""
        return "sha256:" + base64.urlsafe_b64encode(hashlib.sha256(self.sig_pub).digest()).decode().rstrip("=")

    def sign(self, data: bytes) -> bytes:
        return self.sig.sign(data)

    # ---- envelopes

    def open(self, env: dict, aad: bytes) -> bytes:
        if env.get("v") != 1 or env.get("kid") != self.kid:
            raise ValueError("unknown key")
        ct_kem = unb64(env["ct"])
        eph_pub = unb64(env["ek"])
        nonce = unb64(env["n"])
        data = unb64(env["d"], 64 * 1024)
        if len(ct_kem) != 1088 or len(eph_pub) != 32 or len(nonce) != 12:
            raise ValueError("bad envelope")
        ss_kem = self.kem.decapsulate(ct_kem)
        ss_x = self.x.exchange(x25519.X25519PublicKey.from_public_bytes(eph_pub))
        key = _derive(ss_kem, ss_x, ct_kem, eph_pub, self.x_pub)
        return AESGCM(key).decrypt(nonce, data, aad)


def canonical(body: dict) -> bytes:
    """Bytes that get signed: the document without `sig`, keys sorted, no spaces (the app does the same)."""
    return json.dumps({k: v for k, v in body.items() if k != "sig"}, sort_keys=True, separators=(",", ":")).encode()


def seal(kem_pub: bytes, x_pub: bytes, kid: str, plaintext: bytes, aad: bytes) -> dict:
    """Client-side sealing (the app does this in Kotlin). Here for tests and for server-to-server use."""
    ss_kem, ct_kem = mlkem.MLKEM768PublicKey.from_public_bytes(kem_pub).encapsulate()
    eph = x25519.X25519PrivateKey.generate()
    eph_pub = eph.public_key().public_bytes(Encoding.Raw, PublicFormat.Raw)
    ss_x = eph.exchange(x25519.X25519PublicKey.from_public_bytes(x_pub))
    key = _derive(ss_kem, ss_x, ct_kem, eph_pub, x_pub)
    nonce = os.urandom(12)
    return {"v": 1, "kid": kid, "ct": b64(ct_kem), "ek": b64(eph_pub), "n": b64(nonce),
            "d": b64(AESGCM(key).encrypt(nonce, plaintext, aad))}


def verify(sig_pub: bytes, body: dict) -> bool:
    try:
        mldsa.MLDSA65PublicKey.from_public_bytes(sig_pub).verify(unb64(body["sig"]), canonical(body))
        return True
    except Exception:  # noqa: BLE001
        return False


def new_seeds() -> tuple[str, str]:
    return b64(os.urandom(96)), b64(os.urandom(32))
