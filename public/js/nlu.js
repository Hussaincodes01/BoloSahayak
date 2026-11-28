/*
 * BoloSahayak — offline language understanding.
 * Understands Hindi (Devanagari), English and Hinglish (romanised Hindi)
 * without any API key. Runs in the browser and in Node (for tests).
 */
(function (root, factory) {
  if (typeof module === 'object' && module.exports) module.exports = factory();
  else root.NLU = factory();
})(typeof self !== 'undefined' ? self : this, function () {
  'use strict';

  /* ------------------------------------------------------------------ */
  /* Normalisation                                                       */
  /* ------------------------------------------------------------------ */

  const DEV_DIGITS = '०१२३४५६७८९';

  function normalize(input) {
    let t = String(input || '').normalize('NFC');
    t = t.replace(/[०-९]/g, (d) => String(DEV_DIGITS.indexOf(d)));
    t = t.replace(/़/g, '') // nukta: ज़ -> ज, ड़ -> ड
      .replace(/ँ/g, 'ं') // chandrabindu -> anusvara
      .replace(/[​-‍﻿]/g, '');
    t = t.toLowerCase();
    t = t.replace(/(\d),(?=\d)/g, '$1'); // 20,000 -> 20000 ; 1,50,000 -> 150000
    t = t.replace(/[“”"'`’‘]/g, ' ');
    t = t.replace(/\s*(?:at the rate(?: of)?|at rate|एट द रेट|ऐट द रेट|एट दी रेट)\s*/g, '@');
    t = t.replace(/[।|,;!?()[\]{}]/g, ' ');
    t = t.replace(/(\D)\.(\s|$)/g, '$1 '); // drop sentence-ending dots, keep 2.5 and rs.
    t = t.replace(/(^|\s)[-–—]+(?=\S)/g, '$1').replace(/(\S)[-–—]+(?=\s|$)/g, '$1'); // "-SBI" -> "SBI"
    return t.replace(/\s+/g, ' ').trim();
  }

  const K = (arr) => arr.map((k) => (k.endsWith('$') ? normalize(k.slice(0, -1)) + '$' : normalize(k)));

  function toks(t) {
    return t.split(' ').filter(Boolean);
  }

  // Keyword match at the START of a word, so "मार" does not match "बीमार".
  // A trailing "$" means the whole word must match exactly.
  function hasKw(t, kw) {
    if (kw.endsWith('$')) {
      const w = kw.slice(0, -1);
      return (' ' + t + ' ').includes(' ' + w + ' ');
    }
    if (kw.includes(' ')) return (' ' + t + ' ').includes(' ' + kw);
    return toks(t).some((w) => w.startsWith(kw));
  }
  const hasAny = (t, list) => list.some((k) => hasKw(t, k));
  const countAny = (t, list) => list.reduce((n, k) => n + (hasKw(t, k) ? 1 : 0), 0);

  /* ------------------------------------------------------------------ */
  /* Numbers spoken as words                                             */
  /* ------------------------------------------------------------------ */

  const SMALL = {
    zero: 0, shunya: 0, 'शून्य': 0, 'जीरो': 0,
    ek: 1, do: 2, teen: 3, char: 4, chaar: 4, paanch: 5, panch: 5, chhe: 6, chhah: 6, saat: 7, aath: 8, nau: 9, das: 10,
    gyarah: 11, barah: 12, baarah: 12, terah: 13, chaudah: 14, pandrah: 15, solah: 16, satrah: 17, atharah: 18, unnis: 19,
    bees: 20, pachchis: 25, pachees: 25, tees: 30, chalis: 40, chaalis: 40, pachas: 50, pachaas: 50, sattar: 70, assi: 80, nabbe: 90,
    'एक': 1, 'दो': 2, 'तीन': 3, 'चार': 4, 'पांच': 5, 'पाच': 5, 'छह': 6, 'छः': 6, 'छे': 6, 'सात': 7, 'आठ': 8, 'नौ': 9, 'दस': 10,
    'ग्यारह': 11, 'बारह': 12, 'तेरह': 13, 'चौदह': 14, 'पंद्रह': 15, 'पन्द्रह': 15, 'सोलह': 16, 'सत्रह': 17, 'अठारह': 18, 'उन्नीस': 19,
    'बीस': 20, 'पच्चीस': 25, 'तीस': 30, 'पैंतीस': 35, 'चालीस': 40, 'पैंतालीस': 45, 'पचास': 50, 'साठ': 60, 'सत्तर': 70, 'अस्सी': 80, 'नब्बे': 90,
    one: 1, two: 2, three: 3, four: 4, five: 5, six: 6, seven: 7, eight: 8, nine: 9, ten: 10, eleven: 11, twelve: 12,
    thirteen: 13, fourteen: 14, fifteen: 15, sixteen: 16, seventeen: 17, eighteen: 18, nineteen: 19,
    twenty: 20, thirty: 30, forty: 40, fifty: 50, sixty: 60, seventy: 70, eighty: 80, ninety: 90,
  };
  const FRACT = { dhai: 2.5, 'ढाई': 2.5, dedh: 1.5, 'डेढ': 1.5 };
  const MULT = {
    sau: 100, 'सौ': 100, hundred: 100,
    hazaar: 1e3, hazar: 1e3, hajar: 1e3, hajaar: 1e3, 'हजार': 1e3, thousand: 1e3, k: 1e3,
    lakh: 1e5, lac: 1e5, lakhs: 1e5, 'लाख': 1e5, crore: 1e7, karod: 1e7, 'करोड': 1e7,
  };
  const FOLLOWERS = new Set(K([
    'baje', 'bje', 'बजे', 'बजकर', 'o', 'oclock', 'ghante', 'ghanta', 'घंटे', 'घंटा', 'hours', 'hour', 'minute', 'minutes',
    'min', 'मिनट', 'din', 'दिन', 'days', 'day', 'bigha', 'बीघा', 'बीघे', 'acre', 'acres', 'एकड़', 'hectare', 'हेक्टेयर',
    'kanal', 'कनाल', 'rupaye', 'rupees', 'rupee', 'रुपये', 'रुपए', 'रुपया', 'rs',
  ]));
  const SMALLN = {};
  Object.keys(SMALL).forEach((k) => { SMALLN[normalize(k)] = SMALL[k]; });
  const FRACTN = {};
  Object.keys(FRACT).forEach((k) => { FRACTN[normalize(k)] = FRACT[k]; });
  const MULTN = {};
  Object.keys(MULT).forEach((k) => { MULTN[normalize(k)] = MULT[k]; });

  // "बीस हजार" -> "20000", "do lakh pachas hazaar" -> "250000", "छह बजे" -> "6 बजे"
  function numberize(t) {
    const w = toks(t);
    const out = [];
    let i = 0;
    while (i < w.length) {
      const start = i;
      let total = 0, cur = 0, used = 0, hasWord = false, hasMult = false;
      while (i < w.length) {
        const x = w[i];
        if (/^\d+(\.\d+)?$/.test(x)) {
          if (used && !hasMult && cur) break;
          cur += parseFloat(x); used++; i++; continue;
        }
        const km = x.match(/^(\d+(?:\.\d+)?)k$/);
        if (km) { total += parseFloat(km[1]) * 1000; used++; hasMult = true; i++; continue; }
        if (x in SMALLN) { cur += SMALLN[x]; used++; hasWord = true; i++; continue; }
        if (x in FRACTN) { cur += FRACTN[x]; used++; hasWord = true; i++; continue; }
        if (x in MULTN && used) {
          const m = MULTN[x];
          if (m === 100) cur = (cur || 1) * 100;
          else { total += (cur || 1) * m; cur = 0; }
          used++; hasMult = true; i++; continue;
        }
        break;
      }
      if (!used) { out.push(w[i]); i++; continue; }
      const next = w[i] || '';
      const convert = hasMult || (hasWord && (used > 1 || FOLLOWERS.has(next)));
      if (convert) out.push(String(Math.round((total + cur) * 100) / 100));
      else out.push(...w.slice(start, i));
    }
    return out.join(' ');
  }

  // Digits read out one by one: "चार पांच double सात" -> "4577"
  const FILLER = new Set(K([
    'hai', 'है', 'tha', 'था', 'thi', 'थी', 'was', 'is', 'number', 'नंबर', 'no', 'code', 'कोड', 'mera', 'मेरा', 'meri', 'मेरी',
    'my', 'the', 'ka', 'का', 'ki', 'की', 'ke', 'के', 'utr', 'यूटीआर', 'pnr', 'पीएनआर', 'id', 'आईडी', 'and', 'aur', 'और', '-', ':',
  ]));
  function spokenDigits(list, stopAtWord) {
    let s = '';
    for (let i = 0; i < list.length; i++) {
      const x = list[i].replace(/[-:]/g, '');
      if (/^\d+$/.test(x)) { s += x; continue; }
      if (x in SMALLN && SMALLN[x] < 10) { s += String(SMALLN[x]); continue; }
      if ((x === 'double' || x === 'डबल') && list[i + 1]) {
        const n = list[i + 1];
        const d = /^\d$/.test(n) ? n : (n in SMALLN && SMALLN[n] < 10 ? String(SMALLN[n]) : '');
        if (d) { s += d + d; i++; continue; }
      }
      if ((x === 'triple' || x === 'ट्रिपल') && list[i + 1]) {
        const n = list[i + 1];
        const d = /^\d$/.test(n) ? n : (n in SMALLN && SMALLN[n] < 10 ? String(SMALLN[n]) : '');
        if (d) { s += d + d + d; i++; continue; }
      }
      if (FILLER.has(x) || x === '') continue;
      if (stopAtWord) break;
    }
    return s;
  }

  // All digit groups, with neighbours joined: "98765 43210" -> "9876543210"
  function digitRuns(t) {
    const w = toks(t.replace(/(\d)-(?=\d)/g, '$1 '));
    const runs = [];
    let cur = [];
    const flush = () => {
      if (cur.length) {
        runs.push(cur.join(''));
        if (cur.length > 1) {
          runs.push(...cur);
          runs.push(cur.slice(1).join(''));
          runs.push(cur.slice(0, -1).join(''));
        }
      }
      cur = [];
    };
    for (const x of w) {
      const d = x.replace(/^\+/, '');
      if (/^\d+$/.test(d)) cur.push(d); else flush();
    }
    flush();
    return [...new Set(runs)];
  }

  const PHONE_RE = /^(?:91|0)?([6-9]\d{9})$/;

  /* ------------------------------------------------------------------ */
  /* Language detection                                                  */
  /* ------------------------------------------------------------------ */

  const HINGLISH = K(['hai$', 'mere$', 'mera$', 'meri$', 'kal$', 'aaj$', 'paise$', 'paisa$', 'gaye$', 'kat$', 'nahi$', 'nahin$',
    'haan$', 'kya$', 'se$', 'ka$', 'ki$', 'ke$', 'mein$', 'tha$', 'hua$', 'bhai$', 'ji$', 'aur$', 'diya$', 'gaya$', 'hain$', 'karo$', 'kar$', 'raha$', 'baje$', 'wala$']);
  const ENGLISH = K(['the$', 'my$', 'is$', 'was$', 'i$', 'from$', 'money$', 'it$', 'have$', 'has$', 'lost$', 'yesterday$', 'today$',
    'please$', 'got$', 'someone$', 'account$', 'and$', 'to$', 'of$', 'in$', 'train$', 'there$', 'no$', 'yes$', 'help$', 'am$', 'did$', 'what$']);

  function detectLang(text) {
    const raw = String(text || '');
    const dev = (raw.match(/[ऀ-ॿ]/g) || []).length;
    const lat = (raw.match(/[A-Za-z]/g) || []).length;
    const t = normalize(raw);
    const words = toks(t).length;
    if (dev > lat) return { lang: 'hi', sure: words >= 2 };
    if (!lat) return { lang: null, sure: false };
    const h = countAny(t, HINGLISH);
    const e = countAny(t, ENGLISH);
    if (e > h) return { lang: 'en', sure: words >= 3 && e >= 2 };
    return { lang: 'hi', sure: words >= 3 && h >= 2 };
  }

  /* ------------------------------------------------------------------ */
  /* Small intents: yes / no / don't know / start over                   */
  /* ------------------------------------------------------------------ */

  const NO = K(['nahi$', 'nahin$', 'nai$', 'na$', 'no$', 'nope$', 'galat', 'wrong', 'incorrect', 'नहीं$', 'नही$', 'ना$', 'न$', 'गलत']);
  const YES = K(['haan', 'han$', 'ha$', 'haa$', 'yes', 'yeah', 'yep', 'sahi', 'correct', 'right', 'ok', 'okay', 'theek', 'thik',
    'ji$', 'bilkul', 'हां', 'हा$', 'जी$', 'सही', 'ठीक', 'बिलकुल', 'बिल्कुल', 'done', 'confirm']);
  function yesNo(text) {
    const t = normalize(text);
    if (hasAny(t, NO)) return 'no';
    if (hasAny(t, YES)) return 'yes';
    return null;
  }

  const DONT_KNOW = K(['nahi pata', 'nahin pata', 'pata nahi', 'pata nahin', 'नहीं पता', 'पता नहीं', 'malum nahi', 'मालूम नहीं',
    'dont know', 'don t know', 'do not know', 'not sure', 'no idea', 'idk', 'yaad nahi', 'याद नहीं', 'skip', 'chhodo', 'छोड़ो', 'aage badho', 'आगे बढ़ो', 'nahi hai', 'नहीं है', 'not available']);
  const isDontKnow = (text) => hasAny(normalize(text), DONT_KNOW);

  const RESET = K(['naya case', 'नया केस', 'new case', 'start over', 'फिर से शुरू', 'shuru se', 'शुरू से', 'reset']);
  const isReset = (text) => hasAny(normalize(text), RESET);

  /* ------------------------------------------------------------------ */
  /* Safety: never take OTP / PIN / CVV / card numbers                   */
  /* ------------------------------------------------------------------ */

  const SECRET = K(['otp', 'ओटीपी', 'pin', 'पिन', 'mpin', 'एमपिन', 'cvv', 'सीवीवी', 'password', 'पासवर्ड']);
  function sensitiveCheck(text) {
    const t = normalize(text);
    const w = toks(t);
    let blocked = false, kind = null;
    for (let i = 0; i < w.length && !blocked; i++) {
      if (SECRET.some((k) => w[i].startsWith(k))) {
        const d = spokenDigits(w.slice(i + 1, i + 10), true);
        if (d.length >= 4 && d.length <= 8) { blocked = true; kind = 'otp'; }
      }
    }
    if (!blocked) {
      const card = /\b\d{4}[ -]\d{4}[ -]\d{4}[ -]\d{1,7}\b/.test(t) || /\b\d{13,19}\b/.test(t) ||
        (hasAny(t, K(['card', 'कार्ड'])) && digitRuns(t).some((r) => r.length >= 13 && r.length <= 19));
      let singles = 0, maxSingles = 0;
      for (const x of w) {
        if (/^\d$/.test(x) || (x in SMALLN && SMALLN[x] < 10)) { singles++; maxSingles = Math.max(maxSingles, singles); } else singles = 0;
      }
      if (card || maxSingles >= 13) { blocked = true; kind = 'card'; }
    }
    let redacted = String(text);
    if (blocked) {
      redacted = redacted.split(/(\s+)/).map((x) => {
        const nx = normalize(x);
        return /[0-9०-९]/.test(x) || (nx in SMALLN && SMALLN[nx] < 10) ? x.replace(/\S/g, '•') : x;
      }).join('');
    }
    return { blocked, kind, redacted };
  }

  /* ------------------------------------------------------------------ */
  /* Routing: which agent should take this?                              */
  /* ------------------------------------------------------------------ */

  const ROUTE = {
    scam: K(['fraud', 'फ्रॉड', 'scam', 'स्कैम', 'dhokha', 'धोखा', 'धोका', 'thag', 'ठग', 'kat gaye', 'kat gya', 'kat gaya', 'कट गए',
      'कट गये', 'कट गया', 'paise gaye', 'पैसे गए', 'पैसे चले', 'otp', 'ओटीपी', 'upi', 'यूपीआई', 'link', 'लिंक', 'khate se',
      'खाते से', 'account se', 'अकाउंट', 'debit', 'डेबिट', 'digital arrest', 'डिजिटल अरेस्ट', 'kyc', 'केवाईसी', 'lottery', 'लॉटरी',
      'cyber', 'साइबर', 'hack', 'हैक', 'phonepe', 'फोनपे', 'paytm', 'पेटीएम', 'google pay', 'gpay', 'गूगल पे', 'refund', 'रिफंड',
      'money', 'cheat', 'stolen money', 'transaction', 'ट्रांजैक्शन', '1930', 'rupaye', 'रुपये']),
    crop: K(['fasal', 'फसल', 'kheti', 'खेती', 'khet', 'खेत', 'ole$', 'ola$', 'olay', 'ओले', 'ओला', 'ओलावृष्टि', 'barish', 'बारिश',
      'baadh', 'बाढ', 'crop', 'gehun', 'gehu', 'गेहूं', 'गेहू', 'dhan$', 'धान', 'sarson', 'सरसों', 'kapas', 'कपास', 'bajra', 'बाजरा',
      'chana', 'चना', 'soyabean', 'soybean', 'सोयाबीन', 'makka', 'मक्का', 'kisan', 'किसान', 'pmfby', '14447', 'bigha', 'बीघा',
      'acre', 'एकड़', 'khasra', 'खसरा', 'ganna', 'गन्ना', 'farm', 'harvest', 'फसल बीमा', 'hailstorm']),
    rail: K(['train', 'ट्रेन', 'railway', 'रेलवे', 'rail', 'रेल', 'coach', 'कोच', 'berth', 'बर्थ', 'pnr', 'पीएनआर', 'पी एन आर',
      'station', 'स्टेशन', 'tte', 'टीटीई', 'टीसी', 'dibba', 'डिब्बा', 'bogie', 'बोगी', 'platform', 'प्लेटफॉर्म', 'pantry', 'पेंट्री',
      'railmadad', 'रेल मदद', '139', 'yatri', 'यात्री', 'safar', 'सफर', 'irctc', 'आईआरसीटीसी']),
  };

  function route(text) {
    const t = normalize(text);
    const s = { scam: countAny(t, ROUTE.scam), crop: countAny(t, ROUTE.crop), rail: countAny(t, ROUTE.rail) };
    const best = Object.keys(s).sort((a, b) => s[b] - s[a]);
    if (s[best[0]] === 0 || s[best[0]] === s[best[1]]) return null;
    return best[0];
  }

  /* ------------------------------------------------------------------ */
  /* Shared extractors                                                   */
  /* ------------------------------------------------------------------ */

  const TIME_UNITS = new Set(K(['baje', 'bje', 'बजे', 'बजकर', 'ghante', 'ghanta', 'घंटे', 'घंटा', 'hours', 'hour', 'hrs', 'minute',
    'minutes', 'min', 'mins', 'मिनट', 'din', 'दिन', 'days', 'day', 'am', 'pm', 'bigha', 'बीघा', 'acre', 'एकड़', 'hectare', 'saal', 'साल', 'year', 'years']));

  function validAmount(s) {
    const n = parseFloat(s);
    if (!(n > 0 && n < 1e9)) return null;
    const digits = s.split('.')[0];
    if (digits.length >= 10) return null; // looks like a phone number or UTR
    return Math.round(n);
  }

  function extractAmount(t, lenient) {
    const pats = [
      /(?:₹|rs\.?|inr|रु\.?)\s*(\d+(?:\.\d+)?)/,
      /(\d+(?:\.\d+)?)\s*(?:rupaye|rupaiye|rupay|rupees|rupee|rs\b|रुपये|रुपए|रूपये|रुपया|रुपैया|रुपय|bucks)/,
      /(\d+(?:\.\d+)?)\s*(?:ka|के|का)?\s*(?:kat|kaat|कट|काट|gaye|गए|गये|chale|चले|debit|deduct|nikal|निकल|transfer|ट्रांसफर|bhej|भेज|gawa|गंवा|गवा|lost|loot|लूट|udd|उड|chori|चोरी)/,
      /(?:paise|paisa|पैसे|पैसा|amount|रकम|राशि|lost|गंवाए|debited|of)\s*(?:of|के|का)?\s*(\d+(?:\.\d+)?)(?!\s*(?:baje|बजे|ghante|घंटे|minute|मिनट))/,
    ];
    for (const p of pats) {
      const m = t.match(p);
      if (m) { const v = validAmount(m[1]); if (v) return v; }
    }
    if (lenient) {
      const w = toks(t);
      for (let i = 0; i < w.length; i++) {
        if (/^\d+(\.\d+)?$/.test(w[i]) && !TIME_UNITS.has(w[i + 1] || '')) {
          const v = validAmount(w[i]);
          if (v) return v;
        }
      }
    }
    return null;
  }

  const DAY0 = K(['aaj$', 'आज$', 'today', 'this morning', 'this evening', 'tonight']);
  const DAY1 = K(['kal$', 'कल$', 'yesterday', 'last night']);
  const DAY2 = K(['parson', 'परसों', 'परसो', 'day before yesterday']);
  const JUST = K(['abhi abhi', 'अभी अभी', 'just now', 'thodi der pehle', 'थोडी देर पहले', 'abhi thodi der', 'अभी थोडी देर', 'few minutes ago']);
  const PERIODS = {
    morning: K(['subah', 'subha', 'सुबह', 'morning', 'savere', 'सवेरे']),
    afternoon: K(['dopahar', 'dopehar', 'दोपहर', 'afternoon', 'noon']),
    evening: K(['shaam', 'sham$', 'शाम', 'evening']),
    night: K(['raat', 'रात', 'night', 'tonight']),
  };

  function extractWhen(t, lenient) {
    const p = {};
    let found = false;
    const rh = t.match(/(\d+(?:\.\d+)?)\s*(?:ghante|ghanta|घंटे|घंटा|hours?|hrs?)\s*(?:pehle|pahle|पहले|ago|hue|हुए|ho gaye|हो गए|before)/);
    const rm = t.match(/(\d+)\s*(?:minute|minutes|mins?|मिनट)\s*(?:pehle|pahle|पहले|ago|hue|हुए|ho gaye|हो गए|before)/);
    const rd = t.match(/(\d+)\s*(?:din|दिन|days?)\s*(?:pehle|pahle|पहले|ago|hue|हुए|ho gaye|हो गए|before)/);
    if (rh) { p.relH = parseFloat(rh[1]); found = true; }
    if (rm) { p.relM = parseInt(rm[1], 10); found = true; }
    if (hasAny(t, K(['aadha ghanta', 'आधा घंटा', 'half an hour']))) { p.relM = 30; found = true; }
    if (rd) { p.dayOff = -parseInt(rd[1], 10); found = true; }
    if (hasAny(t, JUST) || (lenient && hasAny(t, K(['abhi$', 'अभी$', 'now$'])))) { p.now = true; found = true; }
    if (hasAny(t, DAY2)) { p.dayOff = -2; found = true; } else if (hasAny(t, DAY1)) { p.dayOff = -1; found = true; } else if (hasAny(t, DAY0)) { p.dayOff = 0; found = true; }
    for (const k of Object.keys(PERIODS)) { if (hasAny(t, PERIODS[k])) { p.period = k; found = true; break; } }
    if (hasAny(t, K(['last night']))) p.period = 'night';
    const hm = t.match(/(\d{1,2})(?:[:.](\d{2}))?\s*(?:baje|bje|बजे|बजकर|o clock|oclock|am|pm|a m|p m)/);
    if (hm && parseInt(hm[1], 10) <= 24) {
      p.hour = parseInt(hm[1], 10);
      if (hm[2]) p.min = parseInt(hm[2], 10);
      if (/(?:pm|p m)/.test(hm[0])) p.ampm = 'pm';
      if (/(?:am|a m)/.test(hm[0])) p.ampm = 'am';
      found = true;
    }
    const dm = t.match(/\b(\d{1,2})[-/](\d{1,2})[-/](\d{2,4})\b/); // 22-11-26 in bank SMS
    if (dm && !found) { p.date = [parseInt(dm[1], 10), parseInt(dm[2], 10), parseInt(dm[3], 10)]; found = true; }
    return found ? p : null;
  }

  function when24(p) {
    if (p.hour == null) return null;
    let h = p.hour;
    if (p.ampm === 'pm' && h < 12) h += 12;
    else if (p.ampm === 'am' && h === 12) h = 0;
    else if (!p.ampm) {
      if ((p.period === 'evening' || (p.period === 'night' && h >= 5)) && h < 12) h += 12;
      if (p.period === 'afternoon' && h < 6) h += 12;
    }
    return h;
  }

  function whenAt(p, now) {
    now = now || Date.now();
    if (!p || p.text) return null;
    if (p.relH != null || p.relM != null) return now - ((p.relH || 0) * 3600e3) - ((p.relM || 0) * 60e3);
    if (p.now) return now - 5 * 60e3;
    if (p.date) {
      const [d, m, y] = p.date;
      const yy = y < 100 ? 2000 + y : y;
      return new Date(yy, m - 1, d, 12).getTime();
    }
    const d = new Date(now);
    d.setDate(d.getDate() + (p.dayOff || 0));
    let h = when24(p);
    if (h == null) h = { morning: 9, afternoon: 14, evening: 18, night: 21 }[p.period];
    if (h == null) h = p.dayOff ? 12 : new Date(now).getHours();
    d.setHours(h, p.min || 0, 0, 0);
    let at = d.getTime();
    if (at > now && p.dayOff == null) at -= 24 * 3600e3; // "shaam 6 baje" said in the morning = yesterday
    return Math.min(at, now);
  }

  function whenText(p, lang) {
    if (!p) return '';
    if (p.text) return p.text;
    const hi = lang !== 'en';
    if (p.relH != null || p.relM != null) {
      if (p.relH != null) return hi ? `${p.relH} घंटे पहले` : `${p.relH} hours ago`;
      return hi ? `${p.relM} मिनट पहले` : `${p.relM} minutes ago`;
    }
    if (p.now) return hi ? 'अभी थोड़ी देर पहले' : 'just now';
    if (p.date) return p.date.join('-');
    const parts = [];
    if (p.dayOff === 0) parts.push(hi ? 'आज' : 'today');
    else if (p.dayOff === -1) parts.push(hi ? 'कल' : 'yesterday');
    else if (p.dayOff === -2) parts.push(hi ? 'परसों' : 'day before yesterday');
    else if (p.dayOff != null) parts.push(hi ? `${-p.dayOff} दिन पहले` : `${-p.dayOff} days ago`);
    if (p.period) {
      if (hi) parts.push({ morning: 'सुबह', afternoon: 'दोपहर', evening: 'शाम', night: 'रात' }[p.period]);
      else if (p.dayOff === 0) { parts.pop(); parts.push(p.period === 'night' ? 'tonight' : `this ${p.period}`); }
      else if (p.dayOff === -1 && p.period === 'night') { parts.pop(); parts.push('last night'); }
      else parts.push(p.period);
    }
    if (p.hour != null) {
      const mm = p.min ? `:${String(p.min).padStart(2, '0')}` : '';
      parts.push(hi ? `${p.hour}${mm} बजे` : `at ${p.hour}${mm}${p.ampm ? ' ' + p.ampm : ''}`);
    }
    return parts.join(' ');
  }

  /* ------------------------------------------------------------------ */
  /* ScamSOS                                                             */
  /* ------------------------------------------------------------------ */

  const BANKS = [
    ['Union Bank of India', ['union bank', 'यूनियन बैंक', 'यूनियन']],
    ['Central Bank of India', ['central bank', 'सेंट्रल बैंक']],
    ['Paytm Payments Bank', ['paytm payments', 'पेटीएम पेमेंट्स']],
    ['Airtel Payments Bank', ['airtel', 'एयरटेल']],
    ['India Post Payments Bank', ['india post', 'post office', 'इंडिया पोस्ट', 'पोस्ट ऑफिस', 'डाकघर']],
    ['SBI', ['sbi$', 'state bank', 'एसबीआई', 'एस बी आई', 'स्टेट बैंक']],
    ['HDFC Bank', ['hdfc', 'एचडीएफसी', 'एच डी एफ सी']],
    ['ICICI Bank', ['icici', 'आईसीआईसीआई', 'आई सी आई सी आई']],
    ['Axis Bank', ['axis', 'एक्सिस']],
    ['Punjab National Bank', ['pnb$', 'punjab national', 'पंजाब नेशनल', 'पीएनबी', 'पी एन बी']],
    ['Bank of Baroda', ['baroda', 'bob$', 'बड़ौदा', 'बरोडा', 'बडोदा']],
    ['Kotak Mahindra Bank', ['kotak', 'कोटक']],
    ['Canara Bank', ['canara', 'केनरा', 'कैनरा']],
    ['Bank of India', ['bank of india', 'बैंक ऑफ इंडिया', 'boi$']],
    ['Indian Bank', ['indian bank', 'इंडियन बैंक']],
    ['UCO Bank', ['uco$', 'यूको']],
    ['IDBI Bank', ['idbi', 'आईडीबीआई']],
    ['IndusInd Bank', ['indusind', 'इंडसइंड']],
    ['Yes Bank', ['yes bank', 'यस बैंक']],
    ['IDFC First Bank', ['idfc', 'आईडीएफसी']],
    ['Federal Bank', ['federal bank', 'फेडरल']],
    ['Gramin Bank', ['gramin', 'ग्रामीण']],
  ].map(([name, kws]) => [name, K(kws)]);

  const APPS = [
    ['PhonePe', ['phonepe', 'phone pe', 'फोनपे', 'फोन पे']],
    ['Google Pay', ['google pay', 'gpay', 'g pay', 'गूगल पे', 'जीपे']],
    ['Paytm', ['paytm', 'पेटीएम']],
    ['BHIM', ['bhim', 'भीम']],
    ['Amazon Pay', ['amazon pay', 'अमेजन पे']],
    ['CRED', ['cred$']],
  ].map(([name, kws]) => [name, K(kws)]);

  const MODES = [
    ['netbanking', K(['net banking', 'netbanking', 'internet banking', 'नेट बैंकिंग', 'इंटरनेट बैंकिंग'])],
    ['card', K(['card', 'कार्ड', 'debit card', 'credit card', 'atm', 'एटीएम'])],
    ['upi', K(['upi', 'यूपीआई', 'यू पी आई', 'qr', 'क्यूआर', 'scan', 'स्कैन', 'phonepe', 'फोनपे', 'gpay', 'google pay', 'गूगल पे', 'paytm', 'पेटीएम', 'bhim', 'भीम', 'vpa'])],
    ['other', K(['wallet', 'वॉलेट', 'cash', 'नकद', 'other', 'कुछ और', 'kuch aur'])],
  ];

  const METHODS = {
    call: K(['call aaya', 'call aya', 'call kiya', 'कॉल आया', 'कॉल किया', 'phone aaya', 'फोन आया', 'got a call', 'called me', 'call came']),
    bank: K(['bank se hai', 'बैंक से है', 'bank wala', 'बैंक वाला', 'bank ka', 'बैंक का', 'customer care', 'कस्टमर केयर', 'kyc', 'केवाईसी', 'from the bank', 'bank official']),
    otp: K(['otp de', 'otp bata', 'otp share', 'otp diya', 'ओटीपी दे', 'ओटीपी बता', 'ओटीपी दिया', 'ओटीपी शेयर', 'gave otp', 'gave the otp', 'shared otp', 'shared the otp', 'shared my otp']),
    link: K(['link', 'लिंक']),
    qr: K(['qr', 'क्यूआर', 'scan', 'स्कैन']),
    remote: K(['anydesk', 'teamviewer', 'screen share', 'स्क्रीन शेयर', 'app download', 'ऐप डाउनलोड', 'apk']),
    arrest: K(['digital arrest', 'डिजिटल अरेस्ट', 'police bol', 'पुलिस बोल', 'cbi', 'सीबीआई', 'customs', 'कस्टम']),
    invest: K(['task', 'टास्क', 'investment', 'निवेश', 'trading', 'ट्रेडिंग', 'share market', 'शेयर मार्केट', 'part time job', 'पार्ट टाइम']),
    prize: K(['lottery', 'लॉटरी', 'prize', 'इनाम', 'gift', 'गिफ्ट', 'kbc', 'केबीसी']),
  };

  function firstMatch(t, table) {
    for (const [name, kws] of table) if (hasAny(t, kws)) return name;
    return null;
  }

  function extractUpi(t) {
    const m = t.match(/([a-z0-9][a-z0-9._-]{1,40})@([a-z]{2,20})/);
    return m ? `${m[1]}@${m[2]}` : null;
  }

  const TXN_KW = /(?:utr|rrn|upi ref(?:erence)?|ref(?:erence)?\.?\s*(?:no|number|id)?|transaction\s*(?:id|no|number)?|txn\s*(?:id|no)?|यूटीआर|ट्रांजैक्शन\s*(?:आईडी|नंबर|नम्बर)?|रेफरेंस\s*(?:नंबर)?)\s*[.:#-]?\s*([a-z0-9]{8,22})/;

  function extractScam(raw, expected) {
    const n = normalize(raw);
    const t = numberize(n);
    const f = {};
    const amount = extractAmount(t, expected === 'amount');
    if (amount) f.amount = amount;
    const when = extractWhen(t, expected === 'when');
    if (when) f.when = when;
    const bank = firstMatch(t, BANKS);
    if (bank) f.bank = bank;
    const app = firstMatch(t, APPS);
    if (app) f.app = app;
    let mode = firstMatch(t, MODES);
    if (!mode && app) mode = 'upi';
    if (mode && !(mode === 'other' && expected !== 'mode')) f.mode = mode;
    const methods = Object.keys(METHODS).filter((k) => hasAny(t, METHODS[k]));
    if (methods.length) f.method = methods;

    // transaction id / UTR
    const km = t.match(TXN_KW);
    if (km && /\d/.test(km[1])) f.txnId = km[1].toUpperCase();
    const runs = digitRuns(t);
    if (!f.txnId) {
      const utr = runs.find((r) => r.length === 12 && !(PHONE_RE.test(r) && hasAny(t, K(['number', 'नंबर', 'mobile', 'मोबाइल', 'phone', 'फोन']))));
      if (utr) f.txnId = utr;
    }
    // scammer contact
    const upi = extractUpi(n);
    const phoneRun = runs.find((r) => PHONE_RE.test(r) && r !== f.txnId);
    if (phoneRun || upi) {
      f.scammer = {};
      if (phoneRun) f.scammer.phone = phoneRun.match(PHONE_RE)[1];
      if (upi) f.scammer.upi = upi;
    }

    // lenient reading of the one field we just asked for
    if (expected === 'txnId' && !f.txnId) {
      const d = spokenDigits(toks(n), false);
      if (d.length >= 8 && d.length <= 22) f.txnId = d;
      else {
        const alnum = toks(n).find((w) => /^[a-z0-9]{8,22}$/.test(w) && /\d/.test(w));
        if (alnum) f.txnId = alnum.toUpperCase();
      }
    }
    if (expected === 'scammer' && !f.scammer) {
      const d = spokenDigits(toks(n), false);
      const pm = d.match(PHONE_RE);
      if (pm) f.scammer = { phone: pm[1] };
    }
    if (expected === 'bank' && !f.bank && !isDontKnow(raw)) {
      const w = toks(n).filter((x) => !FILLER.has(x) && !K(['bank', 'बैंक', 'se', 'से', 'से$', 'account', 'खाता', 'खाते']).includes(x));
      if (w.length && w.length <= 4) f.bank = w.join(' ').replace(/\b\w/g, (c) => c.toUpperCase()) + ' Bank';
    }
    return f;
  }

  /* ------------------------------------------------------------------ */
  /* FasalClaim AI                                                       */
  /* ------------------------------------------------------------------ */

  const CROPS = [
    ['groundnut', ['moongfali', 'groundnut', 'peanut', 'मूंगफली']],
    ['wheat', ['gehun', 'gehu', 'gehoon', 'wheat', 'गेहूं', 'गेहू']],
    ['paddy', ['dhan$', 'paddy', 'rice', 'धान', 'चावल']],
    ['mustard', ['sarson', 'mustard', 'सरसों', 'सरसो']],
    ['cotton', ['kapas', 'cotton', 'कपास']],
    ['bajra', ['bajra', 'bajri', 'बाजरा', 'millet']],
    ['gram', ['chana', 'gram$', 'चना', 'चने']],
    ['soybean', ['soyabean', 'soybean', 'सोयाबीन']],
    ['maize', ['makka', 'maize', 'corn', 'मक्का']],
    ['sugarcane', ['ganna', 'sugarcane', 'गन्ना', 'गन्ने']],
    ['potato', ['aloo', 'potato', 'आलू']],
    ['barley', ['jau$', 'barley', 'जौ']],
    ['guar', ['guar', 'ग्वार']],
    ['moong', ['moong', 'मूंग']],
    ['jowar', ['jowar', 'ज्वार']],
  ].map(([k, kws]) => [k, K(kws)]);

  const CAUSES = [
    ['hail', ['ole$', 'ola$', 'olay', 'olon', 'hail', 'ओले', 'ओला', 'ओलों', 'ओलावृष्टि']],
    ['cloudburst', ['badal fat', 'बादल फट', 'cloudburst', 'cloud burst']],
    ['flood', ['baadh', 'badh$', 'flood', 'बाढ', 'paani bhar', 'pani bhar', 'पानी भर', 'jalbhrav', 'जलभराव', 'waterlog', 'inundat', 'डूब']],
    ['landslide', ['landslide', 'भूस्खलन', 'pahad gir', 'पहाड गिर']],
    ['fire', ['aag$', 'आग', 'fire', 'bijli gir', 'बिजली गिर', 'lightning']],
    ['storm', ['aandhi', 'आंधी', 'toofan', 'तूफान', 'storm', 'cyclone', 'चक्रवात']],
    ['rain', ['barish', 'baarish', 'rain', 'बारिश', 'बरसात', 'मावठ']],
    ['frost', ['pala$', 'पाला', 'frost', 'sheetlehar', 'शीतलहर']],
    ['pest', ['keede', 'kide', 'pest', 'कीडे', 'कीट', 'इल्ली', 'सुंडी', 'rog', 'रोग']],
    ['drought', ['sukha', 'सूखा', 'drought']],
  ].map(([k, kws]) => [k, K(kws)]);

  const UNITS = [
    ['bigha', /^(?:bigha|बीघा|बीघे|बिघा)$/],
    ['acre', /^(?:acre|acres|एकड|एकर|ekad|ekar)$/],
    ['hectare', /^(?:hectare|hectares|हेक्टेयर|हैक्टेयर)$/],
    ['kanal', /^(?:kanal|कनाल)$/],
    ['biswa', /^(?:biswa|बिस्वा)$/],
  ];

  const STOP = new Set(K(['hai', 'है', 'ka', 'का', 'ki', 'की', 'ke', 'के', 'me', 'mein', 'में', 'se', 'से', 'mera', 'मेरा', 'meri',
    'मेरी', 'hamara', 'हमारा', 'my', 'is', 'the', 'naam', 'नाम', 'name', 'ji', 'जी', 'gaon', 'gaanv', 'गांव', 'ग्राम', 'village',
    'jila', 'जिला', 'district', 'tehsil', 'तहसील', 'aur', 'और', 'and', 'from', 'in', 'of']));

  function cleanFree(n) {
    return toks(n).filter((w) => !STOP.has(w)).join(' ').trim();
  }
  const title = (s) => s.replace(/(^|\s)([a-z])/g, (m, a, b) => a + b.toUpperCase());

  function extractCrop(raw, expected) {
    const n = normalize(raw);
    const t = numberize(n);
    const f = {};
    const crop = firstMatch(t, CROPS);
    if (crop) f.crop = crop;
    const cause = firstMatch(t, CAUSES);
    if (cause) f.cause = cause;
    const when = extractWhen(t, expected === 'when');
    if (when) f.when = when;
    const w = toks(t);
    for (let i = 0; i < w.length; i++) {
      if (/^\d+(\.\d+)?$/.test(w[i]) && w[i + 1]) {
        const u = UNITS.find(([, re]) => re.test(w[i + 1]));
        if (u) { f.area = { n: parseFloat(w[i]), unit: u[0] }; break; }
      }
    }
    const kh = t.match(/(?:khasra|खसरा|survey|सर्वे)\s*(?:number|नंबर|no|संख्या)?\s*(\d+(?:\s*\/\s*\d+)?)/);
    if (kh) f.khasra = kh[1].replace(/\s/g, '');
    const vg = n.match(/(?:gaon|gaanv|village|गांव|ग्राम)\s+(?!है|hai|का|ka|में|me)([^\s]+)/);
    const vb = n.match(/([^\s]+)\s+(?:gaon|gaanv|village|गांव)/);
    const dt = n.match(/(?:jila|zila|district|जिला)\s+(?!है|hai)([^\s]+)/);
    let village = vg ? vg[1] : (vb && !STOP.has(vb[1]) ? vb[1] : null);
    if (village || dt) f.village = title([village, dt ? dt[1] : null].filter(Boolean).join(', '));

    if (expected === 'area' && !f.area) {
      const num = w.find((x) => /^\d+(\.\d+)?$/.test(x));
      if (num) f.area = { n: parseFloat(num), unit: null };
    }
    if (expected === 'khasra' && !f.khasra) {
      const m = t.match(/\d+\s*\/\s*\d+/);
      const d = m ? m[0].replace(/\s/g, '') : spokenDigits(toks(n), false);
      if (d && d.length <= 12) f.khasra = d;
    }
    if (expected === 'village' && !f.village && !isDontKnow(raw)) {
      const c = cleanFree(n);
      if (c && c.length <= 60) f.village = title(c);
    }
    if (expected === 'name' && !isDontKnow(raw)) {
      const c = cleanFree(n).replace(/\b(?:hoon|हूं|hu|हू)\b/g, '').trim();
      if (c && c.split(' ').length <= 4) f.name = title(c);
    }
    return f;
  }

  /* ------------------------------------------------------------------ */
  /* RailBolo                                                            */
  /* ------------------------------------------------------------------ */

  const ISSUES = [
    ['medical', ['tabiyat', 'tabiat', 'तबियत', 'तबीयत', 'bimar', 'बीमार', 'doctor', 'डॉक्टर', 'medical', 'मेडिकल', 'behosh', 'बेहोश',
      'dard', 'दर्द', 'heart', 'saans', 'सांस', 'bleeding', 'खून', 'chot', 'चोट', 'pregnant', 'प्रेग्नेंट', 'unconscious', 'sick', 'ulti', 'उल्टी', 'chakkar', 'चक्कर']],
    ['security', ['chori', 'चोरी', 'theft', 'stolen', 'chhed', 'छेड', 'harass', 'jhagda', 'झगडा', 'fight', 'maarpeet', 'मारपीट',
      'chaku', 'चाकू', 'dhamki', 'धमकी', 'security', 'सुरक्षा', 'police', 'पुलिस', 'rpf', 'unsafe', 'darr', 'डर', 'nashe', 'नशे']],
    ['water', ['paani', 'pani', 'पानी', 'water', 'nal$', 'नल']],
    ['cleanliness', ['safai', 'सफाई', 'saaf', 'साफ', 'gand', 'गंद', 'kachra', 'कचरा', 'dirty', 'clean', 'toilet', 'टॉयलेट', 'शौचालय',
      'bedroll', 'बेडरोल', 'chadar', 'चादर', 'cockroach', 'कॉकरोच', 'chuhe', 'चूहे', 'smell', 'badbu', 'बदबू']],
    ['food', ['khana', 'खाना', 'food', 'pantry', 'पेंट्री', 'meal', 'chai', 'चाय', 'overcharg', 'jyada paise', 'ज्यादा पैसे']],
    ['electrical', ['light', 'लाइट', 'fan$', 'pankha', 'पंखा', 'पंखे', 'charging', 'चार्जिंग', 'bijli', 'बिजली', 'ac band', 'एसी बंद']],
  ].map(([k, kws]) => [k, K(kws)]);

  const DEV_LETTER = { 'ए': 'A', 'बी': 'B', 'सी': 'C', 'डी': 'D', 'ई': 'E', 'एच': 'H', 'एम': 'M', 'एस': 'S', 'जी': 'G', 'एल': 'L' };

  function extractRail(raw, expected) {
    const n = normalize(raw);
    const t = numberize(n);
    const f = {};
    const issue = firstMatch(t, ISSUES);
    if (issue) f.issue = issue;
    const runs = digitRuns(t);
    const pk = t.match(/(?:pnr|पीएनआर|पी एन आर)\s*(?:number|नंबर|no)?\s*((?:\d\s?){10})/);
    if (pk) f.pnr = pk[1].replace(/\s/g, '');
    else {
      const r10 = runs.find((r) => r.length === 10 && !(PHONE_RE.test(r) && hasAny(t, K(['mobile', 'मोबाइल', 'phone', 'फोन']))));
      if (r10) f.pnr = r10;
    }
    const tn = t.match(/(?:train|ट्रेन|gaadi|गाडी)\s*(?:number|नंबर|no|संख्या)?\s*(\d{5})\b/);
    if (tn) f.trainNo = tn[1];
    const ck = n.match(/(?:coach|कोच|डिब्बा|dibba|bogie|बोगी)\s*(?:number|नंबर|no)?\s*([a-z]{1,2}|ए|बी|सी|डी|एस|एच|एम|जी)?\s*-?\s*(\d{1,2})\b/);
    const cl = n.match(/\b((?:[abcdhms]|sl|cc|ec|ea|ga|gs))(\d{1,2})\b/);
    if (ck && ck[1]) f.coach = ((DEV_LETTER[ck[1]] || ck[1]).toUpperCase() + ck[2]);
    else if (cl) f.coach = cl[1].toUpperCase() + cl[2];
    const bk = t.match(/(?:berth|बर्थ|seat|सीट)\s*(?:number|नंबर|no)?\s*(\d{1,3})\b/);
    if (bk) f.berth = bk[1];

    if (expected === 'pnr' && !f.pnr) {
      const d = spokenDigits(toks(n), false);
      if (d.length === 10) f.pnr = d;
      else if (d.length === 5) f.trainNo = d;
    }
    if (expected === 'coach' && !f.coach) {
      const w = toks(n);
      const L = w.find((x) => DEV_LETTER[x] || /^[a-z]{1,2}$/.test(x));
      const d = w.find((x) => /^\d{1,2}$/.test(x)) || (w.find((x) => x in SMALLN && SMALLN[x] < 20) ? String(SMALLN[w.find((x) => x in SMALLN && SMALLN[x] < 20)]) : null);
      const glued = w.find((x) => /^[a-z]{1,2}\d{1,2}$/.test(x));
      if (glued) f.coach = glued.toUpperCase();
      else if (L && d) f.coach = (DEV_LETTER[L] || L).toUpperCase() + d;
    }
    if (expected === 'berth' && !f.berth) {
      const d = toks(t).find((x) => /^\d{1,3}$/.test(x));
      if (d) f.berth = d;
    }
    return f;
  }

  /* ------------------------------------------------------------------ */
  /* "Which part is wrong?" — map a word to a field                      */
  /* ------------------------------------------------------------------ */

  const FIELD_WORDS = {
    amount: K(['amount', 'रकम', 'राशि', 'paise', 'पैसे', 'rupaye', 'रुपये']),
    when: K(['time', 'samay', 'समय', 'kab$', 'कब$', 'date', 'तारीख', 'din$', 'दिन$', 'waqt', 'वक्त']),
    bank: K(['bank', 'बैंक']),
    mode: K(['upi', 'mode', 'तरीका', 'tarika']),
    txnId: K(['utr', 'transaction', 'ट्रांजैक्शन', 'यूटीआर', 'reference']),
    scammer: K(['thag', 'ठग', 'scammer', 'fraudster', 'upi id']),
    crop: K(['fasal', 'फसल', 'crop']),
    cause: K(['wajah', 'वजह', 'karan', 'कारण', 'reason', 'cause']),
    village: K(['gaon', 'गांव', 'village', 'jila', 'जिला', 'district']),
    area: K(['bigha', 'बीघा', 'acre', 'एकड', 'area', 'zameen', 'जमीन']),
    khasra: K(['khasra', 'खसरा']),
    name: K(['naam', 'नाम', 'name']),
    issue: K(['dikkat', 'दिक्कत', 'problem', 'issue', 'samasya', 'समस्या']),
    pnr: K(['pnr', 'पीएनआर']),
    coach: K(['coach', 'कोच', 'dibba', 'डिब्बा']),
    berth: K(['berth', 'बर्थ', 'seat', 'सीट']),
  };
  function fieldMention(keys, text) {
    const t = normalize(text);
    return keys.find((k) => FIELD_WORDS[k] && hasAny(t, FIELD_WORDS[k])) || null;
  }

  function extract(agentId, text, expected) {
    if (agentId === 'scam') return extractScam(text, expected);
    if (agentId === 'crop') return extractCrop(text, expected);
    if (agentId === 'rail') return extractRail(text, expected);
    return {};
  }

  /* ------------------------------------------------------------------ */
  /* Formatting helpers                                                  */
  /* ------------------------------------------------------------------ */

  const fmtINR = (n) => '₹' + Number(n).toLocaleString('en-IN');
  const groupDigits = (s, g) => String(s).replace(new RegExp(`(.{${g || 4}})(?=.)`, 'g'), '$1 ');
  // "452187396012" -> "4 5 2, 1 8 7, 3 9 6, 0 1 2" so the voice reads digits one by one
  function speakDigits(s, g) {
    g = g || 3;
    const d = String(s).split('');
    const groups = [];
    for (let i = 0; i < d.length; i += g) groups.push(d.slice(i, i + g));
    if (groups.length > 1 && groups[groups.length - 1].length === 1) groups[groups.length - 2].push(...groups.pop());
    return groups.map((x) => x.join(' ')).join(', ');
  }

  return {
    normalize, numberize, spokenDigits, digitRuns, detectLang, yesNo, isDontKnow, isReset, sensitiveCheck, route,
    extract, extractAmount, extractWhen, whenAt, whenText, fieldMention, fmtINR, groupDigits, speakDigits,
  };
});
