"""Storage contract. Two implementations: memory (dev/tests) and Firestore (Google Cloud)."""

from __future__ import annotations

import secrets
from abc import ABC, abstractmethod


def new_case_id() -> str:
    # Human-friendly number the user reads out on the phone. Not a secret: every read checks the owner.
    return f"BS-{secrets.randbelow(900_000) + 100_000}"


class Store(ABC):
    # ---- cases: {agent, lang, status, slots_enc, deadline_at, created_at, updated_at, install_id, user_id}
    @abstractmethod
    async def create_case(self, data: dict) -> str: ...

    @abstractmethod
    async def get_case(self, case_id: str) -> dict | None: ...

    @abstractmethod
    async def update_case(self, case_id: str, data: dict) -> None: ...

    @abstractmethod
    async def delete_case(self, case_id: str) -> None: ...

    @abstractmethod
    async def delete_cases_for(self, install_id: str | None, user_id: str | None) -> int: ...

    # ---- login OTP requests: {phone_lookup, phone_enc, code_hash, expires_at, attempts}
    @abstractmethod
    async def put_otp(self, request_id: str, data: dict) -> None: ...

    @abstractmethod
    async def get_otp(self, request_id: str) -> dict | None: ...

    @abstractmethod
    async def update_otp(self, request_id: str, data: dict) -> None: ...

    @abstractmethod
    async def delete_otp(self, request_id: str) -> None: ...

    @abstractmethod
    async def bump_otp_attempts(self, request_id: str) -> int:
        """Atomically add one attempt and return the new count, so parallel guesses can't skip the limit."""

    # ---- session tokens, keyed by sha256(token): {user_id, expires_at}
    @abstractmethod
    async def put_token(self, token_hash: str, data: dict) -> None: ...

    @abstractmethod
    async def get_token(self, token_hash: str) -> dict | None: ...

    @abstractmethod
    async def delete_token(self, token_hash: str) -> None: ...

    @abstractmethod
    async def delete_tokens_for(self, user_id: str) -> None: ...

    # ---- users: {phone_enc, name_enc, language, state, district, created_at}
    @abstractmethod
    async def get_user(self, user_id: str) -> dict | None: ...

    @abstractmethod
    async def put_user(self, user_id: str, data: dict) -> None: ...

    @abstractmethod
    async def delete_user(self, user_id: str) -> None: ...

    # ---- "Report this answer" (text is scrubbed before it gets here)
    @abstractmethod
    async def add_report(self, data: dict) -> None: ...

    async def stats(self) -> dict:
        return {}
