"""Caches that cut cost and latency.

* `TTLCache`: small in-memory LRU with expiry. Used for model answers (slot extraction, routing). Keys are
  SHA-256 hashes of normalised text, values never leave the process, entries expire after 30 minutes.
* Routing answers are cached by the *shape* of a sentence (digits masked), because "5000 gaye" and
  "7000 gaye" need the same route. Extraction answers are cached by exact normalised text only, because
  the values differ.
* `Metrics`: counters for every tier (rules, cache, cheap model, voice model) so the savings are visible.
"""

from __future__ import annotations

import hashlib
import re
import threading
import time
import unicodedata
from collections import Counter, OrderedDict


def normalise(text: str) -> str:
    t = unicodedata.normalize("NFKC", text).lower()
    t = re.sub(r"[^\w\s₹]", " ", t)
    return re.sub(r"\s+", " ", t).strip()


def shape(text: str) -> str:
    """Same sentence with numbers masked: for answers that don't depend on the numbers (routing)."""
    return re.sub(r"\d[\d ,.]*", "#", normalise(text))


def key(*parts: str) -> str:
    return hashlib.sha256("\x1f".join(parts).encode()).hexdigest()


class TTLCache:
    def __init__(self, max_items: int = 2000, ttl_s: float = 1800):
        self.max = max_items
        self.ttl = ttl_s
        self._d: OrderedDict[str, tuple[float, object]] = OrderedDict()
        self._lock = threading.Lock()

    def get(self, k: str):
        with self._lock:
            item = self._d.get(k)
            if item is None:
                return None
            at, value = item
            if time.monotonic() - at > self.ttl:
                del self._d[k]
                return None
            self._d.move_to_end(k)
            return value

    def put(self, k: str, value) -> None:
        with self._lock:
            self._d[k] = (time.monotonic(), value)
            self._d.move_to_end(k)
            while len(self._d) > self.max:
                self._d.popitem(last=False)

    def __len__(self) -> int:
        return len(self._d)


class Metrics:
    """How each turn was served, cheapest first. Shown at / in dev and logged by run_server."""

    def __init__(self):
        self.c: Counter[str] = Counter()
        self._lock = threading.Lock()

    def inc(self, name: str, n: int = 1) -> None:
        with self._lock:
            self.c[name] += n

    def snapshot(self) -> dict:
        with self._lock:
            c = dict(self.c)
        model_calls = c.get("extract_model", 0) + c.get("route_model", 0)
        cache_hits = c.get("extract_cache", 0) + c.get("route_cache", 0)
        tts_total = c.get("tts_memory", 0) + c.get("tts_disk", 0) + c.get("tts_model", 0)
        c["model_calls_saved_by_cache_pct"] = round(100 * cache_hits / (cache_hits + model_calls), 1) if cache_hits + model_calls else 0
        c["tts_cached_pct"] = round(100 * (tts_total - c.get("tts_model", 0)) / tts_total, 1) if tts_total else 0
        return c


METRICS = Metrics()
