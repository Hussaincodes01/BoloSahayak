"""Sahayak's speaking voice: Gemini text-to-speech instead of the phone's built-in voice.

The agent's reply text is turned into natural speech on the server. Pauses ("…") and a soft sigh before
sympathetic lines become the TTS model's expressive tags, and a short style note asks for a warm, calm helper.
Returned as 24 kHz mono 16-bit WAV.

Cost and latency: the app asks for one sentence at a time (it starts playing sentence one while sentence two is
made), and most sentences are fixed phrases ("Kitne paise gaye?"). Those are cached on disk forever and made
once at start-up, so a typical turn needs no TTS call at all. Sentences with digits or names (personal data)
are only kept in a small memory cache, never written to disk.
"""

from __future__ import annotations

import asyncio
import base64
import hashlib
import io
import logging
import re
import struct
from collections import OrderedDict
from pathlib import Path

from .agent.cache import METRICS

log = logging.getLogger("bs.tts")

VOICES = {"female": "Sulafat", "male": "Achird"}   # "Warm" and "Friendly" in Google's voice list
STYLE = {
    "hi": "warm, calm and caring, like a kind helper on a phone call, natural Indian Hindi",
    "en": "warm, calm and caring, like a kind helper on a phone call, natural Indian English",
}
_SYMPATHY = re.compile(r"(?i)(bura laga|sorry|maaf|dukh|nuksaan bahut|ghabraiye mat|don't worry|akeli nahi|not alone)")


def tagged_family(model: str) -> bool:
    """3.8 and newer TTS models take expressive tags and a style annotation through the Interactions API;
    2.5 and 3.1 previews use generate_content."""
    return not ("2.5" in model or "3.1" in model)


def prepare(text: str, tags: bool) -> str:
    t = re.sub(r"\s+", " ", text).strip()[:600]
    if not tags:
        return t
    t = t.replace("...", "…")
    t = re.sub(r"\s*…\s*", " <short pause> ", t)
    if _SYMPATHY.search(t):
        t = "<sigh> " + t
    return t.strip()


_SENTENCE_END = re.compile(r"(?<=[.?!।])\s+")


MIN_CHUNK = 24


def sentences(text: str) -> list[str]:
    """Split a reply where the app splits it (SpeechChunks.kt does the same), so each piece is cached on its
    own and the first one can play while the next is made. Very short sentences are joined to the next one
    so the voice doesn't sound choppy."""
    out, buf = [], ""
    for part in (p.strip() for p in _SENTENCE_END.split(" ".join(text.split()))):
        if not part:
            continue
        buf = f"{buf} {part}" if buf else part
        if len(buf) >= MIN_CHUNK:
            out.append(buf)
            buf = ""
    if buf:
        out.append(buf)
    return out


def wav(pcm: bytes, rate: int = 24000) -> bytes:
    header = b"RIFF" + struct.pack("<I", 36 + len(pcm)) + b"WAVEfmt " + struct.pack("<IHHIIHH", 16, 1, 1, rate, rate * 2, 2, 16)
    return header + b"data" + struct.pack("<I", len(pcm)) + pcm


class Tts:
    def __init__(self, api_key: str, model: str, timeout_s: float = 20, cache_size: int = 300,
                 cache_dir: str | None = None, client=None):
        if client is None:
            from google import genai

            client = genai.Client(api_key=api_key)
        self._client = client
        self.model = model
        self._timeout = timeout_s
        self._cache: OrderedDict[str, bytes] = OrderedDict()
        self._size = cache_size
        self._dir = Path(cache_dir) if cache_dir else None
        if self._dir:
            self._dir.mkdir(parents=True, exist_ok=True)
        self._inflight: dict[str, asyncio.Future] = {}
        # Only sentences the agent itself always says (questions, greetings…) may go to disk. Anything else
        # could hold what the user said, so it stays in memory only.
        self._fixed: set[str] = set()

    def allow_disk(self, phrases) -> None:
        self._fixed |= {" ".join(t.split()) for t, _ in phrases}

    def _key(self, text: str, lang: str, name: str) -> str:
        norm = " ".join(text.split())
        return hashlib.sha256(f"{self.model}|{name}|{lang}|{norm}".encode()).hexdigest()

    async def speak(self, text: str, lang: str = "hi", voice: str = "female") -> bytes:
        lang = "en" if lang.startswith("en") else "hi"
        name = VOICES.get(voice, VOICES["female"])
        key = self._key(text, lang, name)
        if key in self._cache:
            self._cache.move_to_end(key)
            METRICS.inc("tts_memory")
            return self._cache[key]
        disk = self._dir / f"{key}.wav" if self._dir and " ".join(text.split()) in self._fixed else None
        if disk and disk.exists():
            audio = disk.read_bytes()
            METRICS.inc("tts_disk")
            self._remember(key, audio)
            return audio
        if key in self._inflight:  # the same sentence is already being made (prewarm or another user): share it
            return await asyncio.shield(self._inflight[key])
        fut: asyncio.Future = asyncio.get_running_loop().create_future()
        self._inflight[key] = fut
        try:
            audio = await asyncio.wait_for(self._generate(text, lang, name), timeout=self._timeout)
            METRICS.inc("tts_model")
            fut.set_result(audio)
        except BaseException as e:
            fut.set_exception(e)
            fut.exception()  # mark retrieved
            raise
        finally:
            self._inflight.pop(key, None)
        if disk:
            tmp = disk.with_suffix(".tmp")
            tmp.write_bytes(audio)
            tmp.replace(disk)
        self._remember(key, audio)
        return audio

    def _remember(self, key: str, audio: bytes) -> None:
        self._cache[key] = audio
        if len(self._cache) > self._size:
            self._cache.popitem(last=False)

    async def prewarm(self, phrases: list[tuple[str, str]], voices=("female",), concurrency: int = 2) -> int:
        """Make the fixed phrases once (in the background at start-up). Already-cached ones cost nothing."""
        self.allow_disk(phrases)
        sem = asyncio.Semaphore(concurrency)
        made = 0

        async def one(text: str, lang: str, voice: str):
            nonlocal made
            async with sem:
                try:
                    await self.speak(text, lang, voice)
                    made += 1
                except Exception as e:  # noqa: BLE001 — quota or network: the phrase is made on first use instead
                    log.info("tts prewarm skipped: %s", type(e).__name__)

        await asyncio.gather(*(one(t, lang, v) for t, lang in phrases for v in voices))
        return made

    async def _generate(self, text: str, lang: str, voice: str) -> bytes:
        if tagged_family(self.model):
            interaction = await self._client.aio.interactions.create(
                model=self.model,
                input=[{"type": "user_input", "content": [{
                    "type": "text", "text": prepare(text, tags=True),
                    "annotations": [{"type": "speech_metadata", "style": STYLE[lang]}],
                }]}],
                response_format={"type": "audio"},
                generation_config={"speech_config": [{"voice": voice}]},
            )
            data = interaction.output_audio.data
            raw = base64.b64decode(data) if isinstance(data, str) else bytes(data)
            return raw if raw[:4] == b"RIFF" else wav(raw)
        # Older TTS models: generate_content with a short spoken-style instruction in front of the text.
        resp = await self._client.aio.models.generate_content(
            model=self.model,
            contents=f"Say in a {STYLE[lang]} voice, with natural short pauses: {prepare(text, tags=False)}",
            config={"response_modalities": ["AUDIO"],
                    "speech_config": {"voice_config": {"prebuilt_voice_config": {"voice_name": voice}}}},
        )
        part = resp.candidates[0].content.parts[0].inline_data
        raw = part.data if isinstance(part.data, bytes) else base64.b64decode(part.data)
        rate = 24000
        if part.mime_type and (m := re.search(r"rate=(\d+)", part.mime_type)):
            rate = int(m.group(1))
        return raw if raw[:4] == b"RIFF" else wav(raw, rate)


def duration_s(wav_bytes: bytes) -> float:
    with io.BytesIO(wav_bytes) as f:
        f.seek(24)
        rate = struct.unpack("<I", f.read(4))[0]
    return max(0.0, (len(wav_bytes) - 44) / (rate * 2))
