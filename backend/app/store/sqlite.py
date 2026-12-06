"""SQLite store for running the server on your own PC. One file, survives restarts, no setup.

Every record is a JSON document in one table, keyed by (collection, id), like Firestore. Case details are
already encrypted by the API before they get here (slots_enc), so the file holds no readable personal data.
"""

from __future__ import annotations

import json
import sqlite3
import threading
from pathlib import Path

from .base import Store, new_case_id


class SqliteStore(Store):
    def __init__(self, path: str):
        Path(path).parent.mkdir(parents=True, exist_ok=True)
        self._db = sqlite3.connect(path, check_same_thread=False, isolation_level=None)
        self._db.execute("PRAGMA journal_mode=WAL")
        self._db.execute("CREATE TABLE IF NOT EXISTS docs (coll TEXT NOT NULL, id TEXT NOT NULL, data TEXT NOT NULL, PRIMARY KEY (coll, id))")
        self._db.execute("CREATE TABLE IF NOT EXISTS reports (n INTEGER PRIMARY KEY AUTOINCREMENT, data TEXT NOT NULL)")
        self._lock = threading.Lock()

    # ---- helpers (parameterised SQL only)

    def _get(self, coll: str, id_: str) -> dict | None:
        with self._lock:
            row = self._db.execute("SELECT data FROM docs WHERE coll=? AND id=?", (coll, id_)).fetchone()
        return json.loads(row[0]) if row else None

    def _put(self, coll: str, id_: str, data: dict) -> None:
        with self._lock:
            self._db.execute("INSERT OR REPLACE INTO docs (coll, id, data) VALUES (?, ?, ?)", (coll, id_, json.dumps(data)))

    def _insert(self, coll: str, id_: str, data: dict) -> bool:
        with self._lock:
            try:
                self._db.execute("INSERT INTO docs (coll, id, data) VALUES (?, ?, ?)", (coll, id_, json.dumps(data)))
                return True
            except sqlite3.IntegrityError:
                return False

    def _delete(self, coll: str, id_: str) -> None:
        with self._lock:
            self._db.execute("DELETE FROM docs WHERE coll=? AND id=?", (coll, id_))

    def _where(self, coll: str, field: str, value: str) -> list[str]:
        with self._lock:
            rows = self._db.execute("SELECT id FROM docs WHERE coll=? AND json_extract(data, '$.' || ?) = ?", (coll, field, value)).fetchall()
        return [r[0] for r in rows]

    # ---- cases

    async def create_case(self, data: dict) -> str:
        while True:
            case_id = new_case_id()
            if self._insert("cases", case_id, data):
                return case_id

    async def get_case(self, case_id: str) -> dict | None:
        return self._get("cases", case_id)

    async def update_case(self, case_id: str, data: dict) -> None:
        current = self._get("cases", case_id) or {}
        current.update(data)
        self._put("cases", case_id, current)

    async def delete_case(self, case_id: str) -> None:
        self._delete("cases", case_id)

    async def delete_cases_for(self, install_id: str | None, user_id: str | None) -> int:
        doomed = set()
        if install_id:
            doomed |= set(self._where("cases", "install_id", install_id))
        if user_id:
            doomed |= set(self._where("cases", "user_id", user_id))
        for k in doomed:
            self._delete("cases", k)
        return len(doomed)

    # ---- one-time codes

    async def put_otp(self, request_id: str, data: dict) -> None:
        self._put("otp", request_id, data)

    async def get_otp(self, request_id: str) -> dict | None:
        return self._get("otp", request_id)

    async def update_otp(self, request_id: str, data: dict) -> None:
        if (o := self._get("otp", request_id)) is not None:
            o.update(data)
            self._put("otp", request_id, o)

    async def bump_otp_attempts(self, request_id: str) -> int:
        with self._lock:  # read-modify-write under one lock: parallel guesses each get their own count
            row = self._db.execute("SELECT data FROM docs WHERE coll='otp' AND id=?", (request_id,)).fetchone()
            if not row:
                return 10**6
            o = json.loads(row[0])
            o["attempts"] = o.get("attempts", 0) + 1
            self._db.execute("UPDATE docs SET data=? WHERE coll='otp' AND id=?", (json.dumps(o), request_id))
            return o["attempts"]

    async def delete_otp(self, request_id: str) -> None:
        self._delete("otp", request_id)

    # ---- sign-in tokens and users

    async def put_token(self, token_hash: str, data: dict) -> None:
        self._put("tokens", token_hash, data)

    async def get_token(self, token_hash: str) -> dict | None:
        return self._get("tokens", token_hash)

    async def delete_token(self, token_hash: str) -> None:
        self._delete("tokens", token_hash)

    async def delete_tokens_for(self, user_id: str) -> None:
        for k in self._where("tokens", "user_id", user_id):
            self._delete("tokens", k)

    async def get_user(self, user_id: str) -> dict | None:
        return self._get("users", user_id)

    async def put_user(self, user_id: str, data: dict) -> None:
        self._put("users", user_id, data)

    async def delete_user(self, user_id: str) -> None:
        self._delete("users", user_id)

    async def add_report(self, data: dict) -> None:
        with self._lock:
            self._db.execute("INSERT INTO reports (data) VALUES (?)", (json.dumps(data),))

    async def stats(self) -> dict:
        with self._lock:
            n = dict(self._db.execute("SELECT coll, COUNT(*) FROM docs GROUP BY coll").fetchall())
            r = self._db.execute("SELECT COUNT(*) FROM reports").fetchone()[0]
        return {"cases": n.get("cases", 0), "reports": r, "users": n.get("users", 0)}
