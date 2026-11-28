/*
 * BoloSahayak — voice in and voice out, using the browser's built-in
 * speech recognition and speech synthesis (no API key needed).
 *
 * Listening keeps going through short pauses and only ends the turn after
 * ~1.3 s of real silence, so a person who says five things in one breath
 * is not cut off.
 */
(function (root) {
  'use strict';

  const SR = root.SpeechRecognition || root.webkitSpeechRecognition;
  const synth = root.speechSynthesis || null;

  let current = null; // active listening session
  let speakToken = 0;
  let voices = [];

  function loadVoices() { try { voices = synth ? synth.getVoices() : []; } catch (e) { voices = []; } }
  if (synth) { loadVoices(); synth.onvoiceschanged = loadVoices; }

  const canListen = () => !!SR;
  const canSpeak = () => !!synth;

  function listen(opts) {
    stop(false);
    if (!SR) { opts.onError && opts.onError('unsupported'); return; }
    const r = new SR();
    r.lang = opts.lang || 'hi-IN';
    r.continuous = true;
    r.interimResults = true;
    r.maxAlternatives = 3;

    const SILENCE = opts.silenceMs || 1300; // end of turn after this much quiet
    const NO_SPEECH = opts.noSpeechMs || 8000;
    const MAX = opts.maxMs || 45000;
    const t0 = Date.now();
    let finals = [];
    let interim = '';
    let heard = false;
    let done = false;
    let silenceT = null;

    const session = { finish, abort };
    current = session;

    const noSpeechT = setTimeout(() => finish('no-speech'), NO_SPEECH);
    const maxT = setTimeout(() => finish('max'), MAX);

    function text() {
      return (finals.map((f) => f.text).join(' ') + ' ' + interim).replace(/\s+/g, ' ').trim();
    }

    function finish(reason) {
      if (done) return;
      done = true;
      clearTimeout(silenceT); clearTimeout(noSpeechT); clearTimeout(maxT);
      try { r.stop(); } catch (e) { /* already stopped */ }
      if (current === session) current = null;
      // Whole-utterance alternatives: swap in each segment's runner-up guesses.
      const alternatives = [];
      finals.forEach((f, i) => f.alts.forEach((a) => {
        const parts = finals.map((x) => x.text);
        parts[i] = a;
        alternatives.push((parts.join(' ') + ' ' + interim).replace(/\s+/g, ' ').trim());
      }));
      const confs = finals.map((f) => f.conf).filter((c) => c > 0);
      opts.onFinal && opts.onFinal({
        text: text(),
        alternatives: alternatives.slice(0, 4),
        confidence: confs.length ? Math.min.apply(null, confs) : 0,
        reason,
      });
    }

    function abort() {
      if (done) return;
      done = true;
      clearTimeout(silenceT); clearTimeout(noSpeechT); clearTimeout(maxT);
      try { r.abort(); } catch (e) { /* ignore */ }
      if (current === session) current = null;
    }

    r.onresult = (e) => {
      heard = true;
      clearTimeout(noSpeechT);
      const nextFinals = [];
      let nextInterim = '';
      for (let i = 0; i < e.results.length; i++) {
        const res = e.results[i];
        const best = (res[0] && res[0].transcript || '').trim();
        if (!best) continue;
        if (res.isFinal) {
          const alts = [];
          for (let j = 1; j < res.length; j++) { const a = (res[j].transcript || '').trim(); if (a && a !== best) alts.push(a); }
          const prev = nextFinals[nextFinals.length - 1];
          // Some Android builds repeat the growing sentence as new results — keep only the longest.
          if (prev && best.startsWith(prev.text)) nextFinals[nextFinals.length - 1] = { text: best, alts, conf: res[0].confidence };
          else nextFinals.push({ text: best, alts, conf: res[0].confidence });
        } else {
          nextInterim += ' ' + best;
        }
      }
      finals = nextFinals;
      interim = nextInterim.trim();
      const last = finals[finals.length - 1];
      if (last && interim.startsWith(last.text)) interim = interim.slice(last.text.length).trim();
      opts.onInterim && opts.onInterim(text());
      clearTimeout(silenceT);
      silenceT = setTimeout(() => finish('silence'), SILENCE);
    };

    r.onerror = (e) => {
      if (e.error === 'no-speech' || e.error === 'aborted') return;
      opts.onError && opts.onError(e.error);
      finish('error');
    };

    r.onend = () => {
      if (done) return;
      if (heard) { finish('end'); return; }
      // Browser stopped early with nothing heard: quietly restart until our own timeout.
      if (Date.now() - t0 < NO_SPEECH - 500) { try { r.start(); return; } catch (e) { /* fall through */ } }
      finish('end');
    };

    try {
      r.start();
      opts.onStart && opts.onStart();
    } catch (e) {
      done = true;
      current = null;
      opts.onError && opts.onError('start-failed');
    }
  }

  // Finish the current turn now (user tapped the orb again).
  function stop(submit) {
    if (!current) return;
    if (submit) current.finish('user'); else current.abort();
  }

  function pickVoice(lang) {
    if (!voices.length) loadVoices();
    const want = lang === 'en' ? ['en-in', 'en-gb', 'en-us', 'en'] : ['hi-in', 'hi'];
    for (const w of want) {
      const v = voices.find((x) => (x.lang || '').toLowerCase().replace('_', '-').startsWith(w));
      if (v) return v;
    }
    return null;
  }

  // Speak sentence by sentence (long single utterances get cut off in Chrome).
  function speak(text, lang) {
    return new Promise((resolve) => {
      if (!synth || !text) { resolve(); return; }
      const token = ++speakToken;
      try { synth.cancel(); } catch (e) { /* ignore */ }
      const chunks = String(text).split(/(?<=[।?!])\s+|(?<=\.)\s+(?=\S)/).map((c) => c.trim()).filter(Boolean);
      const voice = pickVoice(lang);
      let i = 0;
      const next = () => {
        if (token !== speakToken || i >= chunks.length) { resolve(); return; }
        const chunk = chunks[i++];
        const u = new SpeechSynthesisUtterance(chunk);
        u.lang = lang === 'en' ? 'en-IN' : 'hi-IN';
        if (voice) u.voice = voice;
        u.rate = lang === 'en' ? 1.03 : 1.0;
        let moved = false;
        const go = () => { if (!moved) { moved = true; clearTimeout(guard); next(); } };
        // Safety net: some browsers never fire onend.
        const guard = setTimeout(go, Math.max(2500, chunk.length * 110));
        u.onend = go;
        u.onerror = go;
        synth.speak(u);
      };
      next();
    });
  }

  function cancelSpeech() {
    speakToken++;
    try { synth && synth.cancel(); } catch (e) { /* ignore */ }
  }

  root.Voice = { canListen, canSpeak, listen, stop, speak, cancelSpeech };
})(typeof self !== 'undefined' ? self : this);
