"""In-memory store for local runs and tests. Data is lost on restart."""

from __future__ import annotations

import asyncio
import copy

from .base import Store, new_case_id


class MemoryStore(Store):
    def __init__(self) -> None:
        self.cases: dict[str, dict] = {}
        self.otps: dict[str, dict] = {}
        self.tokens: dict[str, dict] = {}
        self.users: dict[str, dict] = {}
        self.reports: list[dict] = []
        self._lock = asyncio.Lock()

    async def create_case(self, data: dict) -> str:
        async with self._lock:
            while (case_id := new_case_id()) in self.cases:
                pass
            self.cases[case_id] = copy.deepcopy(data)
            return case_id

    async def get_case(self, case_id: str) -> dict | None:
        c = self.cases.get(case_id)
        return copy.deepcopy(c) if c else None

    async def update_case(self, case_id: str, data: dict) -> None:
        self.cases[case_id].update(copy.deepcopy(data))

    async def delete_case(self, case_id: str) -> None:
        self.cases.pop(case_id, None)

    async def delete_cases_for(self, install_id: str | None, user_id: str | None) -> int:
        async with self._lock:
            doomed = [k for k, c in self.cases.items()
                      if (install_id and c.get("install_id") == install_id) or (user_id and c.get("user_id") == user_id)]
            for k in doomed:
                del self.cases[k]
            return len(doomed)

    async def put_otp(self, request_id: str, data: dict) -> None:
        self.otps[request_id] = dict(data)

    async def get_otp(self, request_id: str) -> dict | None:
        o = self.otps.get(request_id)
        return dict(o) if o else None

    async def update_otp(self, request_id: str, data: dict) -> None:
        if request_id in self.otps:
            self.otps[request_id].update(data)

    async def bump_otp_attempts(self, request_id: str) -> int:
        o = self.otps.get(request_id)
        if o is None:
            return 10**6
        o["attempts"] = o.get("attempts", 0) + 1
        return o["attempts"]

    async def delete_otp(self, request_id: str) -> None:
        self.otps.pop(request_id, None)

    async def put_token(self, token_hash: str, data: dict) -> None:
        self.tokens[token_hash] = dict(data)

    async def get_token(self, token_hash: str) -> dict | None:
        t = self.tokens.get(token_hash)
        return dict(t) if t else None

    async def delete_token(self, token_hash: str) -> None:
        self.tokens.pop(token_hash, None)

    async def delete_tokens_for(self, user_id: str) -> None:
        for k in [k for k, t in self.tokens.items() if t.get("user_id") == user_id]:
            del self.tokens[k]

    async def get_user(self, user_id: str) -> dict | None:
        u = self.users.get(user_id)
        return dict(u) if u else None

    async def put_user(self, user_id: str, data: dict) -> None:
        self.users[user_id] = dict(data)

    async def delete_user(self, user_id: str) -> None:
        self.users.pop(user_id, None)

    async def add_report(self, data: dict) -> None:
        self.reports.append(dict(data))

    async def stats(self) -> dict:
        return {"cases": len(self.cases), "reports": len(self.reports), "users": len(self.users)}
