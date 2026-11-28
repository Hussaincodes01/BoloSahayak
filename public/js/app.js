/*
 * BoloSahayak — screen + voice loop.
 * Tap the orb, speak, the agent answers out loud and listens again (hands-free)
 * until the complaint is ready.
 */
(function () {
  'use strict';

  const $ = (id) => document.getElementById(id);
  const L = (hi, en) => ({ hi, en });
  const UI = {
    tap: L('बोलने के लिए टैप करें', 'Tap to speak'),
    listening: L('सुन रहा हूँ… बोलिए (रुकने पर अपने-आप भेज दूँगा)', 'Listening… (I send it when you pause)'),
    thinking: L('समझ रहा हूँ…', 'Understanding…'),
    speaking: L('बोल रहा हूँ — बीच में बोलना हो तो टैप करें', 'Speaking — tap to interrupt'),
    placeholder: L('या यहाँ लिखें / बैंक का SMS पेस्ट करें', 'Or type here / paste your bank SMS'),
    typeField: (label) => L(`${label} यहाँ लिखें`, `Type the ${label} here`),
    asking: L('पूछ रहे हैं…', 'asking…'),
    empty: L('—', '—'),
    edit: L('बदलें', 'Edit'),
    save: L('ठीक', 'Save'),
    newCase: L('नया केस', 'New case'),
    view: L('शिकायत देखें →', 'View complaint →'),
    noMic: L('इस ब्राउज़र में बोलकर इस्तेमाल नहीं हो सकता। Android या कंप्यूटर पर Chrome में खोलें — या नीचे लिखकर इस्तेमाल करें।',
      "Voice input isn't supported in this browser. Open it in Chrome on Android or desktop — or type below."),
    insecure: L('माइक के लिए यह पेज https या localhost पर खुलना चाहिए। अभी नीचे लिखकर इस्तेमाल करें।',
      'The microphone needs this page on https or localhost. You can type below for now.'),
    micDenied: L('माइक की अनुमति नहीं मिली। ब्राउज़र सेटिंग में माइक चालू करें — या नीचे लिखें।', 'Microphone permission was denied. Allow the mic in browser settings — or type below.'),
    network: L('आवाज़ पहचानने के लिए इंटरनेट चाहिए। नीचे लिखकर भी चला सकते हैं।', 'Speech recognition needs internet. You can also type below.'),
    voiceOn: L('आवाज़ चालू', 'Voice on'),
    voiceOff: L('आवाज़ नहीं — लिखकर चलाएं', 'No voice — type instead'),
    aiOff: L('ऑफ़लाइन मोड (AI key नहीं)', 'Offline mode (no AI key)'),
    aiOn: L('ऑफ़लाइन + Gemini', 'Offline + Gemini'),
    safety: L('OTP/PIN कभी न बताएं', 'Never share OTP/PIN'),
    ready: { scam: L('शिकायत तैयार है', 'Complaint ready'), crop: L('नुकसान रिपोर्ट तैयार है', 'Loss report ready'), rail: L('शिकायत तैयार है', 'Complaint ready') },
    copy: L('सारांश कॉपी करें', 'Copy summary'),
    copied: L('कॉपी हो गया ✓', 'Copied ✓'),
    wa: L('WhatsApp पर भेजें', 'Share on WhatsApp'),
    formToggle: L('ऑफ़िशियल फ़ॉर्म के लिए तैयार जानकारी', 'Details ready for the official form'),
    demoNote: L('डेमो: यह ऐप कुछ भी सबमिट नहीं करता। ऑफ़िशियल साइट खोलकर ये जानकारी कॉपी करके भरें — OTP या कैप्चा आप खुद डालें।',
      'Demo: this app does not submit anything. Open the official site and copy these details in — you enter any OTP or captcha yourself.'),
    copyField: L('कॉपी', 'Copy'),
    editDetails: L('जानकारी बदलें', 'Edit details'),
    ref: (r) => L(`केस नंबर ${r}`, `Case ${r}`),
    scamMeta: (m) => (m != null && m >= 1 && m <= 24 * 60
      ? L(`फ्रॉड को लगभग ${m < 60 ? m + ' मिनट' : Math.round(m / 60) + ' घंटे'} हुए — जितनी जल्दी कॉल, उतना अच्छा`, `About ${m < 60 ? m + ' min' : Math.round(m / 60) + ' h'} since the fraud — the sooner you call, the better`)
      : L('साइबर फ्रॉड हेल्पलाइन · 24×7', 'Cyber fraud helpline · 24×7')),
    cropMeta: (h) => (h == null
      ? L('नुकसान 72 घंटे के अंदर बताना होता है', 'Report the loss within 72 hours')
      : h > 72 ? L('72 घंटे निकल गए — फिर भी आज ही दर्ज कराएं', '72 hours have passed — still report it today')
        : L(`72 घंटे में से लगभग ${Math.max(1, Math.floor(72 - h))} घंटे बचे`, `About ${Math.max(1, Math.floor(72 - h))} of 72 hours left`)),
    railMeta: L('मेडिकल या सुरक्षा इमरजेंसी', 'Medical or safety emergency'),
    chooseScam: L('पैसों का फ्रॉड', 'Money fraud'),
    chooseCrop: L('फ़सल का नुकसान', 'Crop damage'),
    chooseRail: L('ट्रेन में दिक्कत', 'Train problem'),
  };

  const SAMPLES = [
    'Kal shaam 6 baje ek call aaya, bola bank se hai, maine OTP de diya aur SBI se 20,000 kat gaye',
    'कल ओले पड़े, मेरी गेहूं की फ़सल खराब हो गई, तीन बीघा में नुकसान है',
    'Train mein paani nahi hai, PNR 4521873960, coach B3',
    'I lost 5000 rupees on Google Pay this morning after clicking a link',
  ];

  const session = Dialog.createSession({ lang: 'hi' });
  let st = session.greet();
  let lang = st.lang;
  let mode = 'idle';
  let turn = 0;
  let busy = false;
  let emptyStreak = 0;
  let llmOn = false;
  let prevSlots = {};

  const T = (o) => (typeof o === 'string' ? o : o[lang] || o.hi);

  /* ---------------- small helpers ---------------- */

  function setMode(m) {
    mode = m;
    document.body.dataset.state = m;
    const hint = { idle: UI.tap, listening: UI.listening, thinking: UI.thinking, speaking: UI.speaking }[m];
    $('hint').textContent = st.stage === 'done' && m === 'idle' ? '' : T(hint);
    $('orb').setAttribute('aria-label', T(hint));
  }

  function showNotice(o) { $('notice').textContent = T(o); $('notice').hidden = false; }

  function addMsg(role, text) {
    if (!text) return null;
    const el = document.createElement('div');
    el.className = `msg ${role}`;
    el.textContent = text;
    const box = $('convo');
    box.appendChild(el);
    const all = box.querySelectorAll('.msg');
    all.forEach((m, i) => m.classList.toggle('old', i < all.length - 3));
    while (box.children.length > 40) box.removeChild(box.firstChild);
    box.scrollTop = box.scrollHeight;
    return el;
  }

  // Make IDs and websites sound right when spoken.
  function speechFix(text) {
    return String(text || '')
      .replace(/cybercrime\.gov\.in/g, lang === 'en' ? 'cybercrime dot gov dot in' : 'साइबरक्राइम डॉट जी ओ वी डॉट इन')
      .replace(/—/g, ',');
  }

  async function say(text) {
    if (!text || !Voice.canSpeak()) return;
    setMode('speaking');
    await Voice.speak(speechFix(text), lang);
  }

  function needsLLM(text) {
    if (!st.agentId) return !NLU.route(text);
    if (st.stage === 'collecting' && st.expected) {
      const f = NLU.extract(st.agentId, text, st.expected);
      return !(st.expected in f) && !NLU.isDontKnow(text) && !NLU.sensitiveCheck(text).blocked;
    }
    return false;
  }

  async function askLLM(text) {
    const ctrl = new AbortController();
    const timer = setTimeout(() => ctrl.abort(), 3500);
    try {
      const r = await fetch('/api/understand', {
        method: 'POST',
        headers: { 'content-type': 'application/json' },
        body: JSON.stringify({ text, agentId: st.agentId, expected: st.expected, lang }),
        signal: ctrl.signal,
      });
      return r.ok ? await r.json() : null;
    } catch (e) {
      return null;
    } finally {
      clearTimeout(timer);
    }
  }

  /* ---------------- the voice loop ---------------- */

  function startListening() {
    if (!Voice.canListen()) { showNotice(window.isSecureContext ? UI.noMic : UI.insecure); $('typeInput').focus(); return; }
    Voice.cancelSpeech();
    turn++;
    setMode('listening');
    $('interim').textContent = '';
    Voice.listen({
      lang: lang === 'en' ? 'en-IN' : 'hi-IN',
      onInterim: (t) => { $('interim').textContent = t; },
      onFinal: (res) => {
        $('interim').textContent = '';
        if (res.reason === 'error') { setMode('idle'); return; }
        submit({ text: res.text, alternatives: res.alternatives, confidence: res.confidence, voice: true });
      },
      onError: (err) => {
        setMode('idle');
        if (err === 'not-allowed' || err === 'service-not-allowed') showNotice(UI.micDenied);
        else if (err === 'network') showNotice(UI.network);
        else if (err === 'unsupported' || err === 'start-failed') showNotice(UI.noMic);
      },
    });
  }

  async function submit(input) {
    if (busy) return;
    busy = true;
    const myTurn = ++turn;
    const text = String(input.text || '').trim();
    const userEl = text ? addMsg('user', text) : null;
    setMode('thinking');

    let llm = null;
    if (llmOn && text && needsLLM(text)) llm = await askLLM(text);

    const r = session.handle({ text, alternatives: input.alternatives, confidence: input.confidence, llm });
    if (r.ui.redacted && userEl) userEl.textContent = r.ui.redacted;
    if (r.ui.reset) { $('convo').innerHTML = ''; prevSlots = {}; }
    if (r.ui.langChanged) setLang(r.ui.langChanged, false);
    st = r;
    render();
    addMsg('bot', r.say);
    busy = false;
    emptyStreak = text ? 0 : emptyStreak + 1;

    await say(r.speech || r.say);
    if (myTurn !== turn) return; // the user tapped the orb and took over

    if (r.stage === 'done') { setMode('idle'); openSheet(); return; }
    if (r.ui.keypad) { setMode('idle'); focusKeypad(); return; }
    if (input.voice && emptyStreak < 2 && document.visibilityState === 'visible') startListening();
    else setMode('idle');
  }

  /* ---------------- rendering ---------------- */

  function render() {
    const ag = st.agentId ? AGENTS.get(st.agentId) : null;
    document.body.classList.toggle('has-agent', !!ag);
    $('newBtn').hidden = !ag;
    $('chooser').hidden = !(st.ui && st.ui.chooseAgent) || !!ag;
    $('samples').hidden = !!ag;
    renderUrgent(ag);
    renderCard(ag);
    renderComposer(ag);
  }

  function renderUrgent(ag) {
    const bar = $('urgent');
    if (!ag) { bar.hidden = true; return; }
    let show = false, calm = false, meta = '';
    if (ag.id === 'scam') { show = true; meta = T(UI.scamMeta(st.flags.minutesSince)); }
    if (ag.id === 'rail' && st.flags.emergency) { show = true; meta = T(UI.railMeta); }
    if (ag.id === 'crop') { show = true; calm = true; meta = T(UI.cropMeta(st.flags.hoursSince)); }
    bar.hidden = !show;
    bar.classList.toggle('calm', calm);
    bar.href = `tel:${ag.helpline.number}`;
    $('urgentLabel').textContent = T(ag.helpline.label);
    $('urgentMeta').textContent = meta;
  }

  function renderCard(ag) {
    const card = $('card');
    if (!ag) { card.hidden = true; return; }
    card.hidden = false;
    $('cardAgent').textContent = ag.name;
    $('cardTitle').textContent = T(ag.title);
    $('cardRef').textContent = st.ref || '';
    const rows = $('cardRows');
    rows.innerHTML = '';
    for (const f of ag.fields) {
      const has = f.key in st.slots;
      const v = st.slots[f.key];
      const li = document.createElement('li');
      li.className = 'row';
      const changed = has && JSON.stringify(prevSlots[f.key]) !== JSON.stringify(v);
      if (has && v !== null) li.classList.add('filled');
      if (!changed) li.style.animation = 'none';
      if (st.stage === 'collecting' && st.expected === f.key) li.classList.add('asking');

      const label = document.createElement('span');
      label.className = 'label';
      label.textContent = T(f.label) + (f.optional ? (lang === 'en' ? ' (optional)' : ' (अगर पता हो)') : '');
      const val = document.createElement('span');
      val.className = 'value' + (!has ? ' empty' : v === null ? ' unknown' : '');
      val.textContent = has ? AGENTS.fmt(f.key, v, lang) : '';
      if (!has) val.dataset.asking = st.expected === f.key ? T(UI.asking) : T(UI.empty);
      const edit = document.createElement('button');
      edit.type = 'button';
      edit.className = 'edit';
      edit.textContent = T(UI.edit);
      edit.addEventListener('click', () => openEditor(li, f, v));
      li.append(label, val, edit);
      rows.appendChild(li);
    }
    prevSlots = JSON.parse(JSON.stringify(st.slots));
    const asking = rows.querySelector('.row.asking');
    if (asking && asking.scrollIntoView) setTimeout(() => asking.scrollIntoView({ behavior: 'smooth', block: 'nearest' }), 50);

    const ex = $('cardExtras');
    ex.innerHTML = '';
    const chips = [];
    if (st.slots.app) chips.push(st.slots.app);
    if (st.slots.trainNo) chips.push((lang === 'en' ? 'Train ' : 'ट्रेन ') + st.slots.trainNo);
    (st.slots.method || []).forEach((m) => chips.push(AGENTS.fmt('method', [m], lang)));
    chips.forEach((c) => { const s = document.createElement('span'); s.className = 'chip'; s.textContent = c; ex.appendChild(s); });
    if (st.stage === 'done') {
      const b = document.createElement('button');
      b.type = 'button'; b.className = 'chip'; b.style.color = 'var(--amber)'; b.style.background = 'transparent';
      b.textContent = T(UI.view);
      b.addEventListener('click', openSheet);
      ex.appendChild(b);
    }
  }

  function openEditor(li, f, v) {
    li.querySelector('.edit').hidden = true;
    const form = document.createElement('form');
    const input = document.createElement('input');
    input.value = v == null ? '' : f.key === 'amount' ? String(v) : AGENTS.fmt(f.key, v, lang).replace(/[₹]/g, '');
    if (f.keypad) input.inputMode = f.keypad;
    const btn = document.createElement('button');
    btn.type = 'submit';
    btn.textContent = T(UI.save);
    form.append(input, btn);
    form.addEventListener('submit', (e) => {
      e.preventDefault();
      st = session.editSlot(f.key, input.value);
      render();
      if (!$('sheet').hidden || st.stage === 'done') fillSheet();
    });
    li.appendChild(form);
    input.focus();
    input.select();
  }

  function renderComposer(ag) {
    const ta = $('typeInput');
    const field = ag && st.stage === 'collecting' && st.expected ? ag.fields.find((x) => x.key === st.expected) : null;
    const short = field ? T(field.label).split(' / ')[0] : '';
    ta.placeholder = field ? T(UI.typeField(short)) + (field.key === 'txnId' ? (lang === 'en' ? ' or paste the SMS' : ' या SMS पेस्ट करें') : '') : T(UI.placeholder);
    ta.inputMode = field && field.keypad && field.keypad !== 'text' ? field.keypad : 'text';
    $('typeForm').classList.toggle('keypad', !!(st.ui && st.ui.keypad));
  }

  function focusKeypad() { const ta = $('typeInput'); ta.focus(); }

  /* ---------------- the "complaint ready" sheet ---------------- */

  function fillSheet() {
    const ag = AGENTS.get(st.agentId);
    if (!ag) return;
    const sum = AGENTS.summary(ag, st.slots, lang, st.ref);
    $('sheetTitle').textContent = T(UI.ready[ag.id]);
    $('sheetRef').textContent = T(UI.ref(st.ref));
    $('sheetCall').href = `tel:${ag.helpline.number}`;
    $('sheetCall').textContent = '📞 ' + T(ag.helpline.label);
    $('sheetPortal').href = ag.portal.url;
    $('sheetPortal').textContent = T(ag.portal.label) + ' ↗';
    $('copyBtn').textContent = T(UI.copy);
    $('waBtn').textContent = T(UI.wa);
    $('waBtn').href = 'https://wa.me/?text=' + encodeURIComponent(sum);
    $('summary').textContent = sum;
    $('formToggle').textContent = T(UI.formToggle);
    $('demoNote').textContent = T(UI.demoNote);
    $('editBtn').textContent = T(UI.editDetails);
    $('againBtn').textContent = T(UI.newCase);
    const list = $('formFields');
    list.innerHTML = '';
    for (const [k, v] of ag.form(st.slots)) {
      const li = document.createElement('li');
      const a = document.createElement('span'); a.className = 'fl'; a.textContent = k;
      const b = document.createElement('span'); b.className = 'fv'; b.textContent = v;
      const c = document.createElement('button'); c.type = 'button'; c.textContent = T(UI.copyField);
      c.addEventListener('click', () => copy(v, c));
      li.append(a, b, c);
      list.appendChild(li);
    }
  }

  function openSheet() { fillSheet(); $('sheet').hidden = false; }
  function closeSheet() { $('sheet').hidden = true; }

  async function copy(text, btn) {
    const old = btn.textContent;
    try { await navigator.clipboard.writeText(text); } catch (e) {
      const ta = document.createElement('textarea');
      ta.value = text; document.body.appendChild(ta); ta.select();
      try { document.execCommand('copy'); } catch (e2) { /* ignore */ }
      ta.remove();
    }
    btn.textContent = T(UI.copied);
    setTimeout(() => { btn.textContent = old; }, 1500);
  }

  /* ---------------- language ---------------- */

  function setLang(l, userAction) {
    lang = l === 'en' ? 'en' : 'hi';
    document.documentElement.lang = lang;
    if (userAction) st = session.setLang(lang);
    document.querySelectorAll('#langBtn [data-l]').forEach((s) => s.classList.toggle('on', s.dataset.l === lang));
    document.querySelectorAll('[data-t]').forEach((el) => { el.textContent = T(UI[el.dataset.t]); });
    $('newBtn').textContent = T(UI.newCase);
    $('status').textContent = [Voice.canListen() ? T(UI.voiceOn) : T(UI.voiceOff), T(llmOn ? UI.aiOn : UI.aiOff), T(UI.safety)].join(' · ');
    setMode(mode);
    render();
    if (!$('sheet').hidden) fillSheet();
  }

  /* ---------------- events ---------------- */

  $('orb').addEventListener('click', () => {
    if (mode === 'listening') { Voice.stop(true); return; }
    if (mode === 'thinking') return;
    if (mode === 'speaking') { Voice.cancelSpeech(); turn++; }
    startListening();
  });

  $('langBtn').addEventListener('click', async () => {
    setLang(lang === 'hi' ? 'en' : 'hi', true);
    const r = session.repeatQuestion();
    if (r.say) { addMsg('bot', r.say); const my = ++turn; await say(r.speech || r.say); if (my === turn) setMode('idle'); }
  });

  $('newBtn').addEventListener('click', restart);
  $('againBtn').addEventListener('click', restart);
  $('editBtn').addEventListener('click', closeSheet);
  $('sheet').addEventListener('click', (e) => { if (e.target.id === 'sheet') closeSheet(); });
  $('copyBtn').addEventListener('click', () => copy($('summary').textContent, $('copyBtn')));

  function restart() {
    Voice.stop(false);
    Voice.cancelSpeech();
    turn++;
    closeSheet();
    st = session.restart();
    prevSlots = {};
    $('convo').innerHTML = '';
    addMsg('bot', st.say);
    setMode('idle');
    render();
  }

  $('chooser').addEventListener('click', async (e) => {
    const b = e.target.closest('button[data-agent]');
    if (!b) return;
    st = session.chooseAgent(b.dataset.agent);
    render();
    addMsg('bot', st.say);
    const my = ++turn;
    await say(st.speech || st.say);
    if (my === turn) startListening();
  });

  $('typeForm').addEventListener('submit', (e) => {
    e.preventDefault();
    const ta = $('typeInput');
    const text = ta.value.trim();
    if (!text) return;
    ta.value = '';
    ta.style.height = '';
    Voice.stop(false);
    submit({ text, typed: true });
  });
  $('typeInput').addEventListener('keydown', (e) => {
    if (e.key === 'Enter' && !e.shiftKey) { e.preventDefault(); $('typeForm').requestSubmit(); }
  });
  $('typeInput').addEventListener('input', (e) => {
    e.target.style.height = '';
    e.target.style.height = Math.min(120, e.target.scrollHeight) + 'px';
  });

  const samples = $('samples');
  SAMPLES.forEach((s) => {
    const b = document.createElement('button');
    b.type = 'button';
    b.className = 'sample';
    b.textContent = '“' + s + '”';
    b.title = s;
    b.addEventListener('click', () => { Voice.stop(false); submit({ text: s, sample: true }); });
    samples.appendChild(b);
  });

  document.addEventListener('visibilitychange', () => {
    if (document.visibilityState === 'hidden') { Voice.stop(false); Voice.cancelSpeech(); turn++; setMode('idle'); }
  });

  /* ---------------- start ---------------- */

  if (!Voice.canListen()) showNotice(UI.noMic);
  else if (!window.isSecureContext) showNotice(UI.insecure);

  fetch('/api/config').then((r) => (r.ok ? r.json() : null)).then((c) => {
    llmOn = !!(c && c.llm);
    setLang(lang, false);
  }).catch(() => setLang(lang, false));

  addMsg('bot', st.say);
  setLang('hi', false);
  setMode('idle');
})();
