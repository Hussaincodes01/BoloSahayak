"""Firestore store (Google Cloud). Collections: cases, otp, tokens, users, reports.

Free tier (one database per project): 1 GiB stored, 50,000 reads, 20,000 writes and 20,000 deletes a day.
Set a TTL policy on `otp.expires` and `tokens.expires` in the console so expired records are removed for free.
"""

from __future__ import annotations

from datetime import datetime, timezone

from google.api_core.exceptions import AlreadyExists
from google.cloud import firestore

from .base import Store, new_case_id


def _expires(ms: int | None) -> datetime | None:
    return datetime.fromtimestamp(ms / 1000, tz=timezone.utc) if ms else None


class FirestoreStore(Store):
    def __init__(self, project: str | None, database: str = "(default)") -> None:
        self.db = firestore.AsyncClient(project=project, database=database)

    # ---- cases
    async def create_case(self, data: dict) -> str:
        for _ in range(8):
            case_id = new_case_id()
            try:
                await self.db.collection("cases").document(case_id).create(data)
                return case_id
            except AlreadyExists:
                continue
        raise RuntimeError("could not allocate a case id")

    async def get_case(self, case_id: str) -> dict | None:
        snap = await self.db.collection("cases").document(case_id).get()
        return snap.to_dict() if snap.exists else None

    async def update_case(self, case_id: str, data: dict) -> None:
        await self.db.collection("cases").document(case_id).update(data)

    async def delete_case(self, case_id: str) -> None:
        await self.db.collection("cases").document(case_id).delete()

    async def delete_cases_for(self, install_id: str | None, user_id: str | None) -> int:
        n = 0
        for field, value in (("install_id", install_id), ("user_id", user_id)):
            if not value:
                continue
            async for snap in self.db.collection("cases").where(filter=firestore.FieldFilter(field, "==", value)).stream():
                await snap.reference.delete()
                n += 1
        return n

    # ---- otp
    async def put_otp(self, request_id: str, data: dict) -> None:
        await self.db.collection("otp").document(request_id).set(data | {"expires": _expires(data.get("expires_at"))})

    async def get_otp(self, request_id: str) -> dict | None:
        snap = await self.db.collection("otp").document(request_id).get()
        return snap.to_dict() if snap.exists else None

    async def update_otp(self, request_id: str, data: dict) -> None:
        await self.db.collection("otp").document(request_id).update(data)

    async def bump_otp_attempts(self, request_id: str) -> int:
        ref = self.db.collection("otp").document(request_id)
        await ref.update({"attempts": firestore.Increment(1)})
        snap = await ref.get()
        return int((snap.to_dict() or {}).get("attempts", 0))

    async def delete_otp(self, request_id: str) -> None:
        await self.db.collection("otp").document(request_id).delete()

    # ---- tokens
    async def put_token(self, token_hash: str, data: dict) -> None:
        await self.db.collection("tokens").document(token_hash).set(data | {"expires": _expires(data.get("expires_at"))})

    async def get_token(self, token_hash: str) -> dict | None:
        snap = await self.db.collection("tokens").document(token_hash).get()
        return snap.to_dict() if snap.exists else None

    async def delete_token(self, token_hash: str) -> None:
        await self.db.collection("tokens").document(token_hash).delete()

    async def delete_tokens_for(self, user_id: str) -> None:
        async for snap in self.db.collection("tokens").where(filter=firestore.FieldFilter("user_id", "==", user_id)).stream():
            await snap.reference.delete()

    # ---- users
    async def get_user(self, user_id: str) -> dict | None:
        snap = await self.db.collection("users").document(user_id).get()
        return snap.to_dict() if snap.exists else None

    async def put_user(self, user_id: str, data: dict) -> None:
        await self.db.collection("users").document(user_id).set(data)

    async def delete_user(self, user_id: str) -> None:
        await self.db.collection("users").document(user_id).delete()

    # ---- reports
    async def add_report(self, data: dict) -> None:
        await self.db.collection("reports").add(data)
