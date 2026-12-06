"""Sahayak's speaking voice: Gemini text-to-speech instead of the phone's built-in voice.

The agent's reply text is turned into natural speech on the server. Pauses ("…") and a soft sigh before
sympathetic lines become the TTS model's expressive tags, and a short style note asks for a warm, calm helper.
Returned as 24 kHz mono 16-bit WAV. Replies repeat a lot ("PNR bataiye?"), so audio is cached.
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


def wav(pcm: bytes, rate: int = 24000) -> bytes:
    header = b"RIFF" + struct.pack("<I", 36 + len(pcm)) + b"WAVEfmt " + struct.pack("<IHHIIHH", 16, 1, 1, rate, rate * 2, 2, 16)
    return header + b"data" + struct.pack("<I", len(pcm)) + pcm


class Tts:
    def __init__(self, api_key: str, model: str, timeout_s: float = 20, cache_size: int = 300):
        from google import genai

        self._client = genai.Client(api_key=api_key)
        self.model = model
        self._timeout = timeout_s
        self._cache: OrderedDict[str, bytes] = OrderedDict()
        self._size = cache_size

    async def speak(self, text: str, lang: str = "hi", voice: str = "female") -> bytes:
        lang = "en" if lang.startswith("en") else "hi"
        name = VOICES.get(voice, VOICES["female"])
        key = hashlib.sha256(f"{self.model}|{name}|{lang}|{text}".encode()).hexdigest()
        if key in self._cache:
            self._cache.move_to_end(key)
            return self._cache[key]
        audio = await asyncio.wait_for(self._generate(text, lang, name), timeout=self._timeout)
        self._cache[key] = audio
        if len(self._cache) > self._size:
            self._cache.popitem(last=False)
        return audio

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
