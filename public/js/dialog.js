/*
 * BoloSahayak — conversation engine.
 * Pure logic (no browser APIs), so whole conversations can be tested in Node.
 *
 *   const s = Dialog.createSession({ lang: 'hi' });
 *   s.handle({ text: 'mere 20000 kat gaye', alternatives: [...] })
 *     -> { say, stage, agentId, expected, slots, flags, ui }
 */
(function (root, factory) {
  if (typeof module === 'object' && module.exports) module.exports = factory(require('./nlu.js'), require('./agents.js'));
  else root.Dialog = factory(root.NLU, root.AGENTS);
})(typeof self !== 'undefined' ? self : this, function (NLU, A) {
  'use strict';

  const L = (hi, en) => ({ hi, en });
  const C = {
    greet: L('नमस्ते! बोलिए, क्या हुआ? पैसों का फ्रॉड, फ़सल का नुकसान, या ट्रेन में कोई दिक्कत — मैं मदद करूँगा।',
      "Hi! Tell me what happened — money fraud, crop damage, or a problem on a train. I'll help."),
    nothing: L('माफ़ कीजिए, ठीक से सुनाई नहीं दिया। थोड़ा दोबारा बोलिए।', "Sorry, I didn't catch that. Could you say it again?"),
    route: L('बताइए — पैसों का फ्रॉड हुआ है, फ़सल का नुकसान, या ट्रेन में कोई दिक्कत?', 'Is this about money fraud, crop damage, or a problem on a train?'),
    routeTap: L('नीचे से चुन भी सकते हैं।', 'You can also pick one below.'),
    sensitive: L('रुकिए! OTP, PIN या CVV किसी को मत बताइए — मुझे भी नहीं। कोई असली हेल्पलाइन यह नहीं माँगती। मैंने उसे हटा दिया है।',
      "Stop — never share your OTP, PIN or CVV with anyone, not even me. No real helpline asks for it. I've removed it."),
    card: L('रुकिए! पूरा कार्ड नंबर किसी को मत बताइए — मुझे भी नहीं। मैंने उसे हटा दिया है।',
      "Stop — don't share your full card number with anyone, not even me. I've removed it."),
    typeHint: L('कोई बात नहीं — आप नीचे टाइप भी कर सकते हैं।', 'No problem — you can also type it below.'),
    confirmQ: L('सही है?', 'Is that right?'),
    whatWrong: L('क्या ग़लत है? बस वही बताइए।', "What's wrong? Just tell me that part."),
    readPrefix: L('तो —', 'So —'),
    noted: L('नोट किया —', 'Noted —'),
    alreadyDone: L('आपकी शिकायत तैयार है। नया केस शुरू करना हो तो बोलिए "नया केस"।', 'Your complaint is ready. Say "new case" to start another one.'),
    otpTip: L('और आगे से OTP किसी को मत बताइएगा।', 'And never share an OTP with anyone again.'),
    late72: L('72 घंटे निकल चुके हैं, फिर भी आज ही 14447 पर कॉल करके दर्ज कराइए।', 'It has been more than 72 hours, but still register it today by calling 14447.'),
    areaWide: L('सूखे या कीड़ों जैसे नुकसान का आकलन अक्सर पूरे इलाके के लिए होता है, फिर भी दर्ज कराना अच्छा है।',
      'Damage like drought or pests is usually assessed for the whole area, but it is still good to register it.'),
  };
  const ACKS = { hi: ['अच्छा।', 'ठीक है।', 'हाँ, समझ गया।'], en: ['Okay.', 'Got it.', 'Right.'] };
  const FREE_TEXT = ['village', 'name', 'bank', 'khasra', 'coach', 'berth', 'txnId'];

  function createSession(opts) {
    opts = opts || {};
    const now = opts.now || (() => Date.now());
    let s = null;

    function reset(lang) {
      s = {
        lang: lang || (s && s.lang) || opts.lang || 'hi',
        agentId: null, slots: {}, attempts: {}, stage: 'idle', expected: null,
        disamb: null, flags: {}, ref: null, ackI: 0, startedAt: null,
      };
    }
    reset(opts.lang);

    const T = (o) => (typeof o === 'string' ? o : o[s.lang] || o.hi);
    const P = () => (s.lang === 'en' ? '.' : '।');
    const agent = () => A.get(s.agentId);
    const ack = () => { const a = ACKS[s.lang] || ACKS.hi; return a[s.ackI++ % a.length]; };
    const same = (a, b) => JSON.stringify(a) === JSON.stringify(b);

    function snapshot(out) {
      const items = out.say.filter(Boolean);
      return {
        say: items.map((x) => (typeof x === 'string' ? x : x.d)).join(' '),
        speech: items.map((x) => (typeof x === 'string' ? x : x.s)).join(' '),
        ui: out.ui,
        lang: s.lang,
        agentId: s.agentId,
        stage: s.stage,
        expected: s.expected,
        slots: JSON.parse(JSON.stringify(s.slots)),
        flags: Object.assign({}, s.flags),
        ref: s.ref,
        disamb: s.disamb ? JSON.parse(JSON.stringify(s.disamb)) : null,
        startedAt: s.startedAt,
      };
    }

    function startAgent(id, out) {
      s.agentId = id;
      s.stage = 'collecting';
      s.startedAt = now();
      s.ref = 'BS-' + now().toString(36).toUpperCase().slice(-6);
      out.say.push(T(agent().opener));
      out.justStarted = true;
    }

    // Put newly understood details into the case. Returns the visible fields that changed.
    function apply(found) {
      const ag = agent();
      const keys = ag.fields.map((f) => f.key);
      const changed = [];
      for (const k of Object.keys(found)) {
        const v = found[k];
        if (k === 'method') {
          const merged = Array.from(new Set([...(s.slots.method || []), ...v]));
          if (!same(merged, s.slots.method)) s.slots.method = merged;
          continue;
        }
        if (ag.extras.includes(k)) { s.slots[k] = v; continue; }
        if (!keys.includes(k)) continue;
        const nv = k === 'scammer' && v && s.slots.scammer ? Object.assign({}, s.slots.scammer, v) : v;
        if (!(k in s.slots) || !same(s.slots[k], nv)) { s.slots[k] = nv; changed.push(k); }
      }
      return changed;
    }

    // Agent-specific reactions: emergencies, deadlines, safety tips.
    function hooks(out) {
      const ag = agent();
      if (s.agentId === 'scam' && (s.slots.method || []).includes('otp')) s.flags.otpShared = true;
      if (s.agentId === 'rail' && ['medical', 'security'].includes(s.slots.issue) && !s.flags.emergency) {
        s.flags.emergency = true;
        out.say.push(T(ag.emergency));
        out.skipAsk = 'pnr'; // the emergency line already asks for the PNR
      }
      if (s.agentId === 'crop' && s.slots.when) {
        const at = NLU.whenAt(s.slots.when, now());
        if (at) {
          s.flags.hoursSince = Math.max(0, (now() - at) / 3600e3);
          if (s.flags.hoursSince > 72 && !s.flags.lateSaid) { s.flags.lateSaid = true; out.say.push(T(C.late72)); }
        }
      }
      if (s.agentId === 'crop' && ['drought', 'pest'].includes(s.slots.cause) && !s.flags.areaSaid) {
        s.flags.areaSaid = true;
        out.say.push(T(C.areaWide));
      }
      if (s.agentId === 'scam' && s.slots.when) {
        const at = NLU.whenAt(s.slots.when, now());
        if (at) s.flags.minutesSince = Math.max(0, Math.round((now() - at) / 60e3));
      }
    }

    function nextField() {
      for (const f of agent().fields) {
        if (f.key in s.slots) continue;
        const a = s.attempts[f.key] || 0;
        if (f.optional && a >= 1) { s.slots[f.key] = null; continue; }
        if (!f.required && a >= 3) { s.slots[f.key] = null; continue; }
        if (s.agentId === 'rail' && f.key === 'pnr' && s.slots.trainNo && a >= 1) { s.slots.pnr = null; continue; }
        return f;
      }
      return null;
    }

    function askNextOrConfirm(out) {
      const f = nextField();
      if (f) {
        s.stage = 'collecting';
        s.expected = f.key;
        if ((s.attempts[f.key] || 0) >= 2) out.ui.keypad = f.key;
        if (out.skipAsk !== f.key) out.say.push(T(f.ask));
      } else {
        s.stage = 'confirm';
        s.expected = null;
        out.say.push({
          d: `${T(C.readPrefix)} ${A.readback(agent(), s.slots, s.lang, false)}${P()} ${T(C.confirmQ)}`,
          s: `${T(C.readPrefix)} ${A.readback(agent(), s.slots, s.lang, true)}${P()} ${T(C.confirmQ)}`,
        });
      }
      return snapshot(out);
    }

    function finish(out) {
      s.stage = 'done';
      s.expected = null;
      out.say.push(T(agent().done));
      if (s.agentId === 'scam' && s.flags.otpShared) out.say.push(T(C.otpTip));
      out.ui.done = true;
      return snapshot(out);
    }

    // "अच्छा। ₹20,000, SBI।" on screen, "अच्छा। 20,000 रुपये, SBI।" in the voice.
    function echoLine(lead, keys) {
      const d = A.echo(agent(), s.slots, keys, s.lang, false);
      if (!d) return lead;
      return { d: `${lead} ${d}${P()}`, s: `${lead} ${A.echo(agent(), s.slots, keys, s.lang, true)}${P()}` };
    }

    function either(field, a, b) {
      const x = A.speak(field, a, s.lang), y = A.speak(field, b, s.lang);
      return s.lang === 'en' ? `Did you say ${x}, or ${y}?` : `आपने ${x} कहा, या ${y}?`;
    }

    function mergeLLM(found, llm, keys) {
      if (!llm || typeof llm !== 'object') return;
      for (const k of keys) {
        if (k in found || llm[k] == null || llm[k] === '') continue;
        const v = llm[k];
        if (k === 'amount') { const n = Number(String(v).replace(/[^\d.]/g, '')); if (n > 0) found.amount = Math.round(n); }
        else if (k === 'when') found.when = { text: String(v) };
        else if (k === 'mode') { const m = String(v).toLowerCase().replace(/\s/g, ''); if (['upi', 'card', 'netbanking', 'other'].includes(m)) found.mode = m; }
        else if (k === 'scammer') found.scammer = /@/.test(v) ? { upi: String(v) } : { phone: String(v).replace(/\D/g, '').slice(-10) };
        else if (k === 'area') { const n = parseFloat(v); if (n > 0) found.area = { n, unit: /acre|एकड/i.test(v) ? 'acre' : /hect/i.test(v) ? 'hectare' : /bigha|बीघा/i.test(v) ? 'bigha' : null }; }
        else if (['crop', 'cause', 'issue'].includes(k)) { const id = String(v).toLowerCase(); if (A.fmt(k, id, 'en') !== id) found[k] = id; }
        else found[k] = String(v);
      }
    }

    /* ---------------- main entry ---------------- */

    function handle(input) {
      input = typeof input === 'string' ? { text: input } : input || {};
      const out = { say: [], ui: {} };
      let text = String(input.text || '').trim();

      if (!text) {
        s.flags.silence = (s.flags.silence || 0) + 1;
        out.say.push(T(C.nothing));
        if (s.flags.silence >= 2) out.ui.keypad = s.expected || 'any';
        return snapshot(out);
      }
      s.flags.silence = 0;

      const dl = NLU.detectLang(text);
      if (dl.lang && dl.sure && dl.lang !== s.lang && !input.lockLang) { s.lang = dl.lang; out.ui.langChanged = s.lang; }

      const guard = NLU.sensitiveCheck(text);
      if (guard.blocked) {
        out.say.push(T(guard.kind === 'card' ? C.card : C.sensitive));
        out.ui.redacted = guard.redacted;
        text = guard.redacted.replace(/•+/g, ' ');
      }

      if (NLU.isReset(text)) { reset(s.lang); out.ui.reset = true; out.say.push(T(C.greet)); return snapshot(out); }

      if (s.stage === 'done') {
        const r = NLU.route(text);
        if (r && r !== s.agentId) { reset(s.lang); out.ui.reset = true; } else { out.say.push(T(C.alreadyDone)); return snapshot(out); }
      }

      // 1. Which agent?
      if (!s.agentId) {
        const llmIntent = input.llm && ['scam', 'crop', 'rail'].includes(input.llm.intent) ? input.llm.intent : null;
        const r = NLU.route(text) || llmIntent;
        if (!r) {
          s.attempts._route = (s.attempts._route || 0) + 1;
          if (!guard.blocked) out.say.push(T(C.route));
          if (s.attempts._route >= 2) { out.ui.chooseAgent = true; out.say.push(T(C.routeTap)); }
          return snapshot(out);
        }
        startAgent(r, out);
      }
      const ag = agent();
      const keys = ag.fields.map((f) => f.key);

      // 2. Waiting on an either-or answer ("2,000 or 20,000?")
      if (s.disamb) {
        const d = s.disamb;
        const v = NLU.extract(s.agentId, text, d.field)[d.field];
        const t = NLU.normalize(text);
        let pick = null;
        if (v != null) pick = v;
        else if (/(pehla|pahla|पहला|first)/.test(t)) pick = d.options[0];
        else if (/(dusra|doosra|दूसरा|second)/.test(t)) pick = d.options[1];
        if (pick != null) {
          s.slots[d.field] = pick;
          s.disamb = null;
          out.say.push(echoLine(ack(), [d.field]));
          hooks(out);
          return askNextOrConfirm(out);
        }
        s.attempts[d.field] = (s.attempts[d.field] || 0) + 1;
        if (s.attempts[d.field] >= 2) {
          s.disamb = null; s.expected = d.field; out.ui.keypad = d.field; out.say.push(T(C.typeHint));
          return snapshot(out);
        }
        out.say.push(either(d.field, d.options[0], d.options[1]));
        return snapshot(out);
      }

      // 3. Read-back: "yes" finishes, a correction updates, "no" asks what is wrong.
      if (s.stage === 'confirm' || s.stage === 'fix') {
        const yn = NLU.yesNo(text);
        const mention = NLU.fieldMention(keys, text);
        let found = NLU.extract(s.agentId, text, mention || null);
        if (!Object.keys(found).length && yn === 'no' && s.agentId === 'scam') found = NLU.extract('scam', text, 'amount');
        if (input.llm && input.llm.slots) mergeLLM(found, input.llm.slots, keys);
        const changed = apply(found);
        if (changed.length) {
          out.say.push(echoLine(ack(), changed));
          hooks(out);
          return askNextOrConfirm(out);
        }
        if (s.stage === 'confirm' && yn === 'yes') return finish(out);
        if (mention) {
          delete s.slots[mention];
          s.attempts[mention] = 0;
          s.stage = 'collecting';
          s.expected = mention;
          out.say.push(T(ag.fields.find((f) => f.key === mention).ask));
          return snapshot(out);
        }
        s.stage = 'fix';
        out.say.push(T(C.whatWrong));
        return snapshot(out);
      }

      // 4. Collecting details: take EVERYTHING the person said, not just the asked field.
      const found = NLU.extract(s.agentId, text, s.expected);
      if (input.llm && input.llm.slots) mergeLLM(found, input.llm.slots, keys);
      if (s.expected === 'pnr' && found.trainNo && !found.pnr) found.pnr = null;
      const exp = s.expected ? ag.fields.find((f) => f.key === s.expected) : null;
      if (exp && !(exp.key in found) && !exp.required && NLU.isDontKnow(text)) found[exp.key] = null;

      // Speech alternatives disagree on a number that matters -> ask either-or instead of guessing.
      const alts = (input.alternatives || []).filter((a) => a && a !== input.text);
      for (const f of ag.fields.filter((x) => x.critical)) {
        if (found[f.key] == null || !alts.length) continue;
        const other = alts.map((a) => NLU.extract(s.agentId, a, s.expected)[f.key]).find((v) => v != null && !same(v, found[f.key]));
        if (other != null) { s.disamb = { field: f.key, options: [found[f.key], other] }; delete found[f.key]; break; }
      }

      const changed = apply(found);
      if (changed.length) {
        const line = echoLine(out.justStarted ? T(C.noted) : ack(), changed);
        if (!(out.justStarted && typeof line === 'string')) out.say.push(line);
      }
      hooks(out);

      if (exp && !(exp.key in s.slots) && !s.disamb) {
        s.attempts[exp.key] = (s.attempts[exp.key] || 0) + 1;
        if (s.attempts[exp.key] === 2) out.say.push(T(C.typeHint));
      }
      if (s.disamb) {
        s.expected = s.disamb.field;
        out.say.push(either(s.disamb.field, s.disamb.options[0], s.disamb.options[1]));
        return snapshot(out);
      }
      return askNextOrConfirm(out);
    }

    // Manual edit from the case card (tap a field, type a value).
    function editSlot(key, value) {
      const v = String(value || '').trim();
      if (!s.agentId) return snapshot({ say: [], ui: {} });
      if (!v) { delete s.slots[key]; return snapshot({ say: [], ui: {} }); }
      const found = NLU.extract(s.agentId, v, key);
      if (key in found) s.slots[key] = found[key];
      else if (FREE_TEXT.includes(key)) s.slots[key] = key === 'txnId' ? v.toUpperCase() : v;
      const out = { say: [], ui: {} };
      hooks(out);
      if (s.disamb && s.disamb.field === key) s.disamb = null;
      return snapshot(out);
    }

    function chooseAgent(id) {
      const out = { say: [], ui: {} };
      if (s.agentId) reset(s.lang);
      startAgent(id, out);
      return askNextOrConfirm(out);
    }

    function greet() { return snapshot({ say: [T(C.greet)], ui: {} }); }
    function setLang(lang) { s.lang = lang === 'en' ? 'en' : 'hi'; return snapshot({ say: [], ui: {} }); }
    function restart() { reset(s.lang); return greet(); }
    function state() { return snapshot({ say: [], ui: {} }); }
    function repeatQuestion() {
      const out = { say: [], ui: {} };
      if (s.stage === 'collecting' && s.expected) out.say.push(T(agent().fields.find((f) => f.key === s.expected).ask));
      else if (s.stage === 'confirm') return askNextOrConfirm(out);
      else if (!s.agentId) out.say.push(T(C.greet));
      return snapshot(out);
    }

    return { handle, editSlot, chooseAgent, greet, setLang, restart, state, repeatQuestion };
  }

  return { createSession, C };
});
