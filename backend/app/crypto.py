"""Field-level encryption (AES-256-GCM) and hashing helpers.

Case slots (amount, UTR, scammer number, story…), phone numbers and names are encrypted before they reach
the database, so a leaked Firestore export reveals nothing. Tokens and OTP codes are stored only as hashes.
"""

from __future__ import annotations

import base64
import hashlib
import hmac
import json
import logging
import os
import secrets

from cryptography.hazmat.primitives.ciphers.aead import AESGCM

log = logging.getLogger("bs.crypto")


class FieldCrypto:
    PREFIX = "v1:"

    def __init__(self, key_b64: str | None):
        if key_b64:
            key = base64.b64decode(key_b64)
            if len(key) != 32:
                raise ValueError("BS_FIELD_KEY must be 32 bytes, base64-encoded")
        else:
            key = os.urandom(32)
            log.warning("BS_FIELD_KEY not set: using a temporary key (dev only, data is unreadable after restart)")
        self._aead = AESGCM(key)
        self._hmac_key = hashlib.sha256(b"bs-lookup" + key).digest()

    def encrypt(self, value: object) -> str:
        nonce = os.urandom(12)
        data = json.dumps(value, ensure_ascii=False).encode()
        return self.PREFIX + base64.b64encode(nonce + self._aead.encrypt(nonce, data, None)).decode()

    def decrypt(self, token: str | None):
        if not token:
            return None
        if not token.startswith(self.PREFIX):
            raise ValueError("unknown ciphertext version")
        raw = base64.b64decode(token[len(self.PREFIX):])
        return json.loads(self._aead.decrypt(raw[:12], raw[12:], None))

    def lookup(self, value: str) -> str:
        """Deterministic keyed hash (HMAC-SHA256) for finding a record by phone without storing the phone."""
        return hmac.new(self._hmac_key, value.encode(), hashlib.sha256).hexdigest()


def sha256(value: str) -> str:
    return hashlib.sha256(value.encode()).hexdigest()


def new_token() -> str:
    return secrets.token_urlsafe(32)


def new_otp() -> str:
    return f"{secrets.randbelow(1_000_000):06d}"


def same(a: str, b: str) -> bool:
    return hmac.compare_digest(a.encode(), b.encode())
