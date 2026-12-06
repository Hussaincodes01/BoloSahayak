#!/usr/bin/env python3
"""Run the BoloSahayak server on your own computer, reachable from your phone over the internet.

    Windows:      double-click START_SERVER.bat
    Mac / Linux:  ./start_server.sh        (or: python3 backend/run_server.py)

What it does, every time:
  1. makes a private Python environment (.venv) and installs what the server needs (first run only);
  2. creates your secret keys once and keeps them in backend/.env.local (field encryption + post-quantum keys);
  3. asks once for your Gemini API key (https://aistudio.google.com/apikey) and checks that it works;
  4. starts the server with a local database (backend/data/bolosahayak.db), so nothing is lost on restart;
  5. opens a free Cloudflare tunnel, so your phone can reach it from anywhere (mobile data or any Wi-Fi);
  6. prints a QR code: scan it with the phone, tap "Open in BoloSahayak", confirm. Done.

Options:
  --gemini-key KEY   set or replace the Gemini key        --no-gemini   run without Gemini
  --port 8080        local port                           --no-tunnel   this computer / emulator only
Press Ctrl+C to stop.
"""

from __future__ import annotations

import argparse
import base64
import hashlib
import os
import platform
import re
import secrets
import shutil
import subprocess
import sys
import tarfile
import threading
import time
import urllib.request
from pathlib import Path

HERE = Path(__file__).resolve().parent
VENV = HERE / ".venv"
ENV_FILE = HERE / ".env.local"
TOOLS = HERE / "tools"
REQS = HERE / "requirements-local.txt"
APP_DOWNLOAD_URL = "https://github.com/Hussaincodes01/BoloSahayak/releases/download/build-v2-11/BoloSahayak-v2.apk"
GEMINI_KEY_PAGE = "https://aistudio.google.com/apikey"
# Natural-voice models, best first. Each is tried with a real 1-second conversation; the first that answers wins.
LIVE_MODELS = ["gemini-3.8-live", "gemini-2.5-flash-native-audio-preview-12-2025", "gemini-3.1-flash-live-preview",
               "gemini-2.5-flash-native-audio-preview-09-2025"]
TTS_MODELS = ["gemini-3.8-flash-tts", "gemini-3.8-flash-lite-tts", "gemini-3.1-flash-tts-preview", "gemini-2.5-flash-preview-tts"]
# Small, fast, cheap first: the agent only asks the model for tiny JSON answers when its rules miss.
TEXT_MODELS = ["gemini-flash-lite-latest", "gemini-3.1-flash-lite", "gemini-2.5-flash-lite", "gemini-flash-latest", "gemini-2.5-flash"]
# Hard conversations (confused, upset, stuck) are handed to this live voice model.
COMPLEX_LIVE_MODELS = ["gemini-3.1-flash-live-preview"]


def say(msg: str = "", color: str = "") -> None:
    codes = {"g": "32", "y": "33", "r": "31", "b": "1", "o": "38;5;208"}
    print(f"\033[{codes[color]}m{msg}\033[0m" if color and sys.stdout.isatty() else msg, flush=True)


# ------------------------------------------------------------------ 1. private Python environment

def venv_python() -> Path:
    return VENV / ("Scripts/python.exe" if os.name == "nt" else "bin/python")


def ensure_venv_and_reexec() -> None:
    if Path(sys.prefix).resolve() == VENV.resolve():
        return
    if sys.version_info < (3, 10):
        say(f"Python 3.10 or newer is needed (you have {platform.python_version()}). Get it from https://www.python.org/downloads/", "r")
        sys.exit(1)
    py = venv_python()
    if not py.exists():
        say("First run: making a private Python environment…", "b")
        subprocess.check_call([sys.executable, "-m", "venv", str(VENV)])
    stamp = VENV / ".installed"
    wanted = hashlib.sha256(b"".join(p.read_bytes() for p in sorted(HERE.glob("requirements*.txt")))).hexdigest()
    if not stamp.exists() or stamp.read_text() != wanted:
        say("Installing the server's packages (a minute or two, first time only)…", "b")
        subprocess.check_call([str(py), "-m", "pip", "install", "-q", "--upgrade", "pip"])
        subprocess.check_call([str(py), "-m", "pip", "install", "-q", "-r", str(REQS)], cwd=HERE)
        stamp.write_text(wanted)
    sys.exit(subprocess.call([str(py), str(Path(__file__).resolve()), *sys.argv[1:]]))


# ------------------------------------------------------------------ 2. keys, stored once

def read_env() -> dict[str, str]:
    env = {}
    if ENV_FILE.exists():
        for line in ENV_FILE.read_text(encoding="utf-8").splitlines():
            if "=" in line and not line.lstrip().startswith("#"):
                k, v = line.split("=", 1)
                env[k.strip()] = v.strip()
    return env


def write_env(env: dict[str, str]) -> None:
    lines = ["# BoloSahayak local server settings. Keep this file private: it holds your keys.",
             "# Losing BS_FIELD_KEY makes saved cases unreadable."]
    lines += [f"{k}={v}" for k, v in env.items()]
    ENV_FILE.write_text("\n".join(lines) + "\n", encoding="utf-8")
    try:
        os.chmod(ENV_FILE, 0o600)
    except OSError:
        pass


def ensure_keys(env: dict[str, str]) -> None:
    b64 = lambda n: base64.b64encode(secrets.token_bytes(n)).decode()  # noqa: E731
    env.setdefault("BS_FIELD_KEY", b64(32))
    env.setdefault("BS_PQ_KEM_SEED", b64(96))
    env.setdefault("BS_PQ_SIG_SEED", b64(32))


# ------------------------------------------------------------------ 3. Gemini

def ask_gemini_key(env: dict[str, str], args) -> None:
    if args.gemini_key:
        env["BS_GEMINI_API_KEY"] = args.gemini_key.strip()
    if args.no_gemini or env.get("BS_GEMINI_API_KEY") or env.get("SKIP_GEMINI") == "1":
        return
    if not sys.stdin.isatty():
        return
    say()
    say("Gemini makes Sahayak understand free speech better and talk in a natural voice.", "b")
    say(f"Get a free key here: {GEMINI_KEY_PAGE}  (sign in → Create API key → copy)")
    key = input("Paste your Gemini API key and press Enter (or just press Enter to skip): ").strip()
    if key:
        env["BS_GEMINI_API_KEY"] = key
    else:
        env["SKIP_GEMINI"] = "1"
        say("Skipped. Run with --gemini-key KEY any time to add it.", "y")


def explain(e: Exception) -> str:
    text = f"{type(e).__name__}: {e}"
    low = text.lower()
    if "api key not valid" in low or "api_key_invalid" in low or "permission" in low and "denied" in low:
        return "the key was refused (copy it again from AI Studio)"
    if "429" in low or "resource_exhausted" in low or "quota" in low:
        return "no free quota for this model on your key right now"
    if "404" in low or "not found" in low or "not supported" in low:
        return "this model isn't available to your key"
    if "location" in low or "region" in low:
        return "not available in your region"
    return text[:160]


def try_live(key: str, model: str) -> str | None:
    """Opens a real Live session with the server's own settings and waits for a spoken reply. None = works."""
    import asyncio
    from types import SimpleNamespace

    from google import genai

    sys.path.insert(0, str(HERE))
    from app.routes.live import live_config

    async def run():
        client = genai.Client(api_key=key)
        cfg = live_config(SimpleNamespace(gemini_live_model=model, gemini_voice="Aoede"), "hi")
        async with client.aio.live.connect(model=model, config=cfg) as session:
            await session.send_realtime_input(text="Just say: namaste.")
            async for msg in session.receive():
                sc = msg.server_content
                if msg.data or (sc and (sc.output_transcription or sc.model_turn)):
                    return
                if sc and sc.turn_complete:
                    return

    try:
        asyncio.run(asyncio.wait_for(run(), timeout=20))
        return None
    except asyncio.TimeoutError:
        return "no answer within 20 seconds"
    except Exception as e:  # noqa: BLE001
        return explain(e)


def try_tts(key: str, model: str) -> str | None:
    """Speaks one short line with this TTS model. None = works."""
    import asyncio

    sys.path.insert(0, str(HERE))
    from app.voice_tts import Tts

    try:
        audio = asyncio.run(Tts(key, model, timeout_s=25).speak("Namaste, main Sahayak hoon.", "hi"))
        return None if len(audio) > 2000 else "empty audio"
    except Exception as e:  # noqa: BLE001
        return explain(e)


def check_gemini(env: dict[str, str]) -> bool:
    """Checks the key and picks models this key can really use. Never stops the server: without Gemini it still works."""
    key = env.get("BS_GEMINI_API_KEY")
    if not key:
        return False
    say("Checking your Gemini key…")
    try:
        from google import genai

        client = genai.Client(api_key=key)
        names = {m.name.removeprefix("models/"): m for m in client.models.list()}
    except Exception as e:  # noqa: BLE001
        say(f"  The Gemini key didn't work: {explain(e)}. Running without Gemini.", "y")
        say(f"  Make a new key at {GEMINI_KEY_PAGE} and run: run_server.py --gemini-key NEW_KEY", "y")
        return False

    text = None
    for m in [m for m in TEXT_MODELS if m in names or m.endswith("-latest")]:
        try:
            client.models.generate_content(model=m, contents="Reply with OK", config={"max_output_tokens": 5})
            text = m
            break
        except Exception as e:  # noqa: BLE001
            say(f"  understanding model {m}: {explain(e)}", "y")
    if text:
        env["BS_GEMINI_TEXT_MODEL"] = text

    live_capable = [n for n, m in names.items() if "bidiGenerateContent" in (getattr(m, "supported_actions", None) or [])]
    candidates = [m for m in LIVE_MODELS if m in names] + sorted(set(live_capable) - set(LIVE_MODELS), reverse=True)
    if not candidates:
        say("  Your key lists no Live (voice) models. The phone's own voice will be used.", "y")
    live = None
    for m in candidates:
        say(f"  trying natural voice with {m}…")
        problem = try_live(key, m)
        if problem is None:
            live = m
            break
        say(f"    ✗ {problem}", "y")
    if live:
        env["BS_GEMINI_LIVE_MODEL"] = live
    else:
        env.pop("BS_GEMINI_LIVE_MODEL", None)

    # Voice model for hard conversations only (most turns never reach it).
    complex_live = None
    if live:
        for m in COMPLEX_LIVE_MODELS:
            if m == live:
                complex_live = m
                break
            if m in names or m in live_capable:
                say(f"  trying the hard-conversation voice with {m}…")
                problem = try_live(key, m)
                if problem is None:
                    complex_live = m
                    break
                say(f"    ✗ {problem} (using {live} for hard conversations instead)", "y")
        env["BS_GEMINI_LIVE_MODEL_COMPLEX"] = complex_live or live

    # Natural speaking voice for the normal chat (replaces the phone's built-in voice).
    tts = None
    for m in [m for m in TTS_MODELS if m in names] or TTS_MODELS[:1]:
        say(f"  trying speaking voice with {m}…")
        problem = try_tts(key, m)
        if problem is None:
            tts = m
            break
        say(f"    ✗ {problem}", "y")
    if tts:
        env["BS_GEMINI_TTS_MODEL"] = tts
    else:
        env.pop("BS_GEMINI_TTS_MODEL", None)
    say(f"  Speaking voice: {tts or 'off (phone voice)'}", "g" if tts else "y")
    say(f"  Gemini · understanding: {text or 'off'} · natural voice: {live or 'off (phone voice)'}", "g" if live else "y")
    if live:
        say(f"  Cost saver: rules and cached answers first, {text or 'no model'} when needed, "
            f"{env['BS_GEMINI_LIVE_MODEL_COMPLEX']} only for hard conversations.", "g")
    if not live and candidates:
        say("  Natural voice needs a Live model your key can use. Check https://aistudio.google.com/live with the same", "y")
        say("  Google account; if it works there but not here, send me the lines above.", "y")
    return bool(text or live or tts)


# ------------------------------------------------------------------ 4. the server

def start_server(env: dict[str, str], port: int, gemini_ok: bool) -> subprocess.Popen:
    run_env = os.environ.copy()
    run_env.update({k: v for k, v in env.items() if k.startswith("BS_")})
    if not gemini_ok:
        run_env.pop("BS_GEMINI_API_KEY", None)
    if not env.get("BS_GEMINI_LIVE_MODEL"):
        run_env["BS_LIVE_VOICE"] = "false"
    if not env.get("BS_GEMINI_TTS_MODEL"):
        run_env["BS_TTS_VOICE"] = "false"
    run_env.update({
        "BS_ENV": "dev",                  # own-PC mode: no SMS service; login codes are printed in this window
        "BS_DEV_OTP_CODE": "",            # a fresh random code for every login (never a fixed one on the internet)
        "BS_SMS_PROVIDER": "console",
        "BS_STORE": "sqlite",
        "BS_SQLITE_PATH": str(HERE / "data" / "bolosahayak.db"),
        "BS_TTS_CACHE_DIR": str(HERE / "data" / "tts-cache"),   # fixed phrases' audio, made once, reused forever
        "BS_CONNECT_PAGE": "true",
        "BS_APP_DOWNLOAD_URL": APP_DOWNLOAD_URL,
        "BS_REQUIRE_SEALED_CASES": "true",   # cases must arrive post-quantum sealed
        "PYTHONUNBUFFERED": "1",
    })
    cmd = [sys.executable, "-m", "uvicorn", "app.main:app", "--host", "127.0.0.1", "--port", str(port),
           "--proxy-headers", "--forwarded-allow-ips", "127.0.0.1", "--ws-ping-interval", "20", "--log-level", "warning"]
    proc = subprocess.Popen(cmd, cwd=HERE, env=run_env)
    for _ in range(60):
        if proc.poll() is not None:
            say("The server stopped while starting. See the error above.", "r")
            sys.exit(1)
        try:
            urllib.request.urlopen(f"http://127.0.0.1:{port}/healthz", timeout=1)  # noqa: S310 (fixed local URL)
            return proc
        except Exception:  # noqa: BLE001
            time.sleep(0.5)
    say("The server didn't answer in 30 seconds.", "r")
    proc.terminate()
    sys.exit(1)


# ------------------------------------------------------------------ 5. the tunnel

def cloudflared_path() -> Path:
    found = shutil.which("cloudflared")
    if found:
        return Path(found)
    exe = TOOLS / ("cloudflared.exe" if os.name == "nt" else "cloudflared")
    if exe.exists():
        return exe
    machine = platform.machine().lower()
    arch = "arm64" if machine in ("arm64", "aarch64") else "arm" if machine.startswith("arm") else "amd64" if "64" in machine else "386"
    system = platform.system()
    base = "https://github.com/cloudflare/cloudflared/releases/latest/download/"
    name = {"Windows": f"cloudflared-windows-{arch if arch != 'arm64' else 'amd64'}.exe",
            "Linux": f"cloudflared-linux-{arch}",
            "Darwin": f"cloudflared-darwin-{'arm64' if arch == 'arm64' else 'amd64'}.tgz"}.get(system)
    if not name:
        say(f"No tunnel tool for {system}. Install cloudflared yourself, or run with --no-tunnel.", "r")
        sys.exit(1)
    TOOLS.mkdir(exist_ok=True)
    say("Downloading the Cloudflare tunnel tool (first time only)…", "b")
    tmp = TOOLS / (name + ".part")
    urllib.request.urlretrieve(base + name, tmp)  # noqa: S310 (fixed https URL)
    if name.endswith(".tgz"):
        with tarfile.open(tmp) as t:
            member = next(m for m in t.getmembers() if m.name.endswith("cloudflared") and m.isfile())
            member.name = "cloudflared"
            t.extract(member, TOOLS)  # noqa: S202 (single named file from Cloudflare's release)
        tmp.unlink()
    else:
        tmp.replace(exe)
    exe.chmod(0o755)
    return exe


def start_tunnel(port: int) -> tuple[subprocess.Popen, str]:
    exe = cloudflared_path()
    proc = subprocess.Popen([str(exe), "tunnel", "--no-autoupdate", "--url", f"http://127.0.0.1:{port}"],
                            stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, encoding="utf-8", errors="replace")
    found: list[str] = []
    log: list[str] = []

    def read():
        for line in proc.stdout:
            log.append(line)
            # Quick-tunnel addresses are random words with hyphens; this skips api.trycloudflare.com in error lines.
            m = re.search(r"https://[a-z0-9]+(?:-[a-z0-9]+)+\.trycloudflare\.com", line)
            if m and not found:
                found.append(m.group(0))

    threading.Thread(target=read, daemon=True).start()
    for _ in range(90):
        if found:
            break
        if proc.poll() is not None:
            break
        time.sleep(0.5)
    if not found:
        say("Couldn't open the internet tunnel. Last lines from cloudflared:", "r")
        say("".join(log[-8:]))
        say("Is the internet on? A firewall may block it. You can still use --no-tunnel on the same computer.", "y")
        proc.terminate()
        sys.exit(1)
    url = found[0]
    for _ in range(40):  # the new address takes a few seconds to be known on the internet
        try:
            urllib.request.urlopen(url + "/healthz", timeout=4)  # noqa: S310
            break
        except Exception:  # noqa: BLE001
            time.sleep(1.5)
    return proc, url


# ------------------------------------------------------------------ 6. how to connect

def show_connect(url: str, gemini_ok: bool, live: bool, tts: bool = False) -> None:
    connect = url + "/connect"
    say()
    say("━" * 64, "o")
    say("  BoloSahayak server is running", "b")
    say("━" * 64, "o")
    try:
        import qrcode

        qr = qrcode.QRCode(border=2)
        qr.add_data(connect)
        qr.make(fit=True)
        qr.print_ascii(invert=True)
        img = qr.make_image(fill_color="#1F1A17", back_color="white")
        img.save(HERE / "connect-qr.png")
        say(f"  (Same QR saved as {HERE / 'connect-qr.png'})")
    except Exception:  # noqa: BLE001
        pass
    say()
    say("  On your phone:", "b")
    say("   1. Scan the QR code with the camera (or open this link):")
    say(f"      {connect}", "g")
    say("   2. Install the app from that page if you don't have it yet.")
    say('   3. Tap "Open in BoloSahayak" → Connect.')
    say()
    say(f"  API for the app:  {url}/v1/")
    say(f"  Gemini:           {'on' if gemini_ok else 'off'}   ·   speaking voice: {'Gemini' if tts else 'phone'}   ·   live voice: {'on' if live else 'off'}")
    say("  Login codes:      no SMS needed. Use 'Continue as guest', or get the code printed below.")
    say("  The address changes each time you start the server: scan the new QR code then.", "y")
    say("  Stop with Ctrl+C.")
    say("━" * 64, "o")
    say()


def main() -> None:
    ensure_venv_and_reexec()
    if os.name == "nt":
        os.system("")  # noqa: S605,S607 — turns on colours in the Windows console
        try:
            sys.stdout.reconfigure(encoding="utf-8")
        except Exception:  # noqa: BLE001
            pass
    p = argparse.ArgumentParser(description="Run the BoloSahayak server on this computer.")
    p.add_argument("--port", type=int, default=8080)
    p.add_argument("--gemini-key")
    p.add_argument("--no-gemini", action="store_true")
    p.add_argument("--no-tunnel", action="store_true")
    args = p.parse_args()

    env = read_env()
    ensure_keys(env)
    ask_gemini_key(env, args)
    if args.gemini_key:
        env.pop("SKIP_GEMINI", None)
    gemini_ok = False if args.no_gemini else check_gemini(env)
    write_env(env)

    server = start_server(env, args.port, gemini_ok)
    live = gemini_ok and bool(env.get("BS_GEMINI_LIVE_MODEL"))
    tunnel = None
    say(f"AI savings counter (cache hits, model calls): http://127.0.0.1:{args.port}/v1/stats")
    if args.no_tunnel:
        say()
        say(f"Server running at http://127.0.0.1:{args.port}  (this computer only)", "g")
        say(f"Android emulator: open  bolosahayak://server?url=http%3A%2F%2F10.0.2.2%3A{args.port}")
        say(f"  adb shell am start -a android.intent.action.VIEW -d \"bolosahayak://server?url=http%3A%2F%2F10.0.2.2%3A{args.port}\"")
    else:
        tunnel, url = start_tunnel(args.port)
        show_connect(url, gemini_ok, live, bool(env.get('BS_GEMINI_TTS_MODEL')))
    try:
        while True:
            time.sleep(2)
            if server.poll() is not None:
                say("The server stopped. Starting it again…", "y")
                server = start_server(env, args.port, gemini_ok)
            if tunnel is not None and tunnel.poll() is not None:
                say("The tunnel dropped. Opening a new one (the address will change)…", "y")
                tunnel, url = start_tunnel(args.port)
                show_connect(url, gemini_ok, live, bool(env.get('BS_GEMINI_TTS_MODEL')))
    except KeyboardInterrupt:
        say("\nStopping…")
    finally:
        for proc in (tunnel, server):
            if proc is not None and proc.poll() is None:
                proc.terminate()
                try:
                    proc.wait(timeout=5)
                except subprocess.TimeoutExpired:
                    proc.kill()


if __name__ == "__main__":
    main()
