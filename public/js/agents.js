/*
 * BoloSahayak — the three agents.
 * Each agent is plain config: the details it needs, how it asks for them,
 * and what the finished complaint looks like. Add a new agent here.
 */
(function (root, factory) {
  if (typeof module === 'object' && module.exports) module.exports = factory(require('./nlu.js'));
  else root.AGENTS = factory(root.NLU);
})(typeof self !== 'undefined' ? self : this, function (NLU) {
  'use strict';

  const L = (hi, en) => ({ hi, en });

  const MODE = { upi: L('UPI', 'UPI'), card: L('कार्ड', 'Card'), netbanking: L('नेट बैंकिंग', 'Net banking'), other: L('अन्य', 'Other') };
  const METHOD = {
    call: L('ठग का कॉल आया', 'Received a call from the fraudster'),
    bank: L('बैंक या KYC के नाम पर बात की', 'Pretended to be from the bank / KYC'),
    otp: L('OTP बता दिया गया', 'OTP was shared'),
    link: L('लिंक पर क्लिक किया', 'Clicked a link'),
    qr: L('QR कोड स्कैन किया', 'Scanned a QR code'),
    remote: L('स्क्रीन-शेयर ऐप डाउनलोड कराया', 'Was made to install a screen-sharing app'),
    arrest: L('पुलिस या डिजिटल अरेस्ट का डर दिखाया', 'Fake police / digital arrest threat'),
    invest: L('जॉब या निवेश का झांसा', 'Job / investment scam'),
    prize: L('लॉटरी या इनाम का झांसा', 'Lottery / prize scam'),
  };
  const CROP = {
    wheat: L('गेहूं', 'Wheat'), paddy: L('धान', 'Paddy'), mustard: L('सरसों', 'Mustard'), cotton: L('कपास', 'Cotton'),
    bajra: L('बाजरा', 'Bajra'), gram: L('चना', 'Gram'), soybean: L('सोयाबीन', 'Soybean'), maize: L('मक्का', 'Maize'),
    sugarcane: L('गन्ना', 'Sugarcane'), potato: L('आलू', 'Potato'), barley: L('जौ', 'Barley'), groundnut: L('मूंगफली', 'Groundnut'),
    guar: L('ग्वार', 'Guar'), moong: L('मूंग', 'Moong'), jowar: L('ज्वार', 'Jowar'),
  };
  const CAUSE = {
    hail: L('ओलावृष्टि', 'Hailstorm'), cloudburst: L('बादल फटना', 'Cloudburst'), flood: L('बाढ़ या जलभराव', 'Flood or waterlogging'),
    landslide: L('भूस्खलन', 'Landslide'), fire: L('आग या बिजली गिरना', 'Fire or lightning'), storm: L('आंधी-तूफ़ान', 'Storm or cyclone'),
    rain: L('बेमौसम बारिश', 'Unseasonal rain'), frost: L('पाला', 'Frost'), pest: L('कीट या रोग', 'Pests or disease'), drought: L('सूखा', 'Drought'),
  };
  const UNIT = { bigha: L('बीघा', 'bigha'), acre: L('एकड़', 'acre'), hectare: L('हेक्टेयर', 'hectare'), kanal: L('कनाल', 'kanal'), biswa: L('बिस्वा', 'biswa') };
  const ISSUE = {
    medical: L('तबियत खराब', 'Medical help'), security: L('सुरक्षा', 'Safety'), water: L('पानी नहीं', 'No water'),
    cleanliness: L('सफ़ाई', 'Cleanliness'), food: L('खाना', 'Food'), electrical: L('लाइट, पंखा या AC', 'Electrical'), other: L('अन्य', 'Other'),
  };

  const AGENTS = {
    scam: {
      id: 'scam',
      name: 'ScamSOS',
      title: L('पैसों का फ्रॉड', 'Money fraud'),
      helpline: { number: '1930', label: L('1930 पर अभी कॉल करें', 'Call 1930 now') },
      portal: { url: 'https://cybercrime.gov.in', label: L('cybercrime.gov.in खोलें', 'Open cybercrime.gov.in') },
      opener: L(
        'घबराइए मत, मैं आपकी मदद करता हूँ। सबसे पहले — अभी 1930 पर कॉल कीजिए, बटन स्क्रीन पर है। जितनी जल्दी कॉल करेंगे, पैसे रुकने का मौका उतना ज़्यादा।',
        "Don't worry, I'll help you. First — call 1930 right now, the button is on your screen. The sooner you call, the better the chance of stopping the money."
      ),
      fields: [
        { key: 'amount', required: true, critical: true, keypad: 'numeric', label: L('रकम', 'Amount'), ask: L('कितने पैसे गए?', 'How much money was taken?') },
        { key: 'when', label: L('कब', 'When'), ask: L('यह कब हुआ? जैसे — आज सुबह, या कल शाम 6 बजे।', 'When did it happen? For example, this morning, or yesterday at 6 pm.') },
        { key: 'bank', label: L('बैंक', 'Bank'), ask: L('किस बैंक के खाते से पैसे कटे?', 'Which bank account was the money taken from?') },
        { key: 'mode', label: L('तरीका', 'Paid via'), ask: L('पैसे UPI से गए, कार्ड से, या नेट बैंकिंग से?', 'Did the money go through UPI, a card, or net banking?') },
        {
          key: 'txnId', critical: true, keypad: 'numeric', label: L('UTR / ट्रांज़ैक्शन नंबर', 'UTR / Transaction ID'),
          ask: L('बैंक के SMS में 12 अंकों का UTR नंबर होता है। वह बोलिए, या SMS नीचे पेस्ट कर दीजिए। नहीं पता तो बोलिए "नहीं पता"।',
            'Your bank SMS has a 12-digit UTR number. Read it out, or paste the SMS below. If you don\'t have it, say "don\'t know".'),
        },
        {
          key: 'scammer', optional: true, keypad: 'tel', label: L('ठग का नंबर / UPI ID', "Fraudster's number / UPI ID"),
          ask: L('जिसने ठगी की, उसका फ़ोन नंबर या UPI ID पता है? नहीं पता तो बोलिए "नहीं पता"।', 'Do you have the fraudster\'s phone number or UPI ID? If not, say "don\'t know".'),
        },
      ],
      extras: ['app', 'method'],
      done: L(
        'आपकी शिकायत तैयार है। अब 1930 पर कॉल करके यह जानकारी बताइए, या cybercrime.gov.in पर दर्ज कीजिए। याद रखिए — कोई भी असली बैंक या पुलिस कभी OTP नहीं माँगती।',
        'Your complaint is ready. Call 1930 and share these details, or file it on cybercrime.gov.in. Remember — no real bank or police officer ever asks for your OTP.'
      ),
      form(s) {
        const at = s.when ? NLU.whenAt(s.when) : null;
        return [
          ['Complaint category', 'Online financial fraud'],
          ['Date & time of incident (approx.)', at ? new Date(at).toLocaleString('en-IN', { dateStyle: 'medium', timeStyle: 'short' }) : 'Not known'],
          ['Bank / wallet', s.bank || 'Not known'],
          ['Payment mode', s.mode ? MODE[s.mode].en + (s.app ? ` (${s.app})` : '') : 'Not known'],
          ['Transaction ID / UTR', s.txnId || 'Not known'],
          ['Amount lost', s.amount ? NLU.fmtINR(s.amount) : 'Not known'],
          ['Suspect mobile / UPI ID', s.scammer ? [s.scammer.phone, s.scammer.upi].filter(Boolean).join(', ') : 'Not known'],
          ['What happened', (s.method || []).map((m) => METHOD[m].en).join('; ') || 'Money debited without consent'],
        ];
      },
    },

    crop: {
      id: 'crop',
      name: 'FasalClaim AI',
      title: L('फ़सल का नुकसान', 'Crop damage'),
      helpline: { number: '14447', label: L('14447 पर कॉल करें', 'Call 14447') },
      portal: { url: 'https://pmfby.gov.in', label: L('pmfby.gov.in खोलें', 'Open pmfby.gov.in') },
      opener: L(
        'चिंता मत कीजिए। फ़सल के नुकसान की सूचना 72 घंटे के अंदर देनी होती है, तो जल्दी से जानकारी ले लेते हैं।',
        "Don't worry. Crop damage has to be reported within 72 hours, so let's note the details quickly."
      ),
      fields: [
        { key: 'crop', required: true, label: L('फ़सल', 'Crop'), ask: L('कौन सी फ़सल खराब हुई?', 'Which crop was damaged?') },
        { key: 'cause', required: true, label: L('वजह', 'Cause'), ask: L('नुकसान किस वजह से हुआ — ओले, बाढ़ या पानी भरना, या कुछ और?', 'What caused it — hail, flooding, or something else?') },
        { key: 'when', label: L('कब', 'When'), ask: L('नुकसान कब हुआ?', 'When did the damage happen?') },
        { key: 'village', label: L('गाँव / ज़िला', 'Village / district'), ask: L('आपका गाँव और ज़िला क्या है?', 'What is your village and district?') },
        { key: 'area', keypad: 'decimal', label: L('नुकसान वाला खेत', 'Damaged area'), ask: L('कितने खेत में नुकसान हुआ — कितने बीघा या एकड़?', 'How much land was damaged — how many bigha or acres?') },
        { key: 'khasra', optional: true, label: L('खसरा नंबर', 'Khasra / survey no.'), ask: L('खसरा नंबर पता है? नहीं पता तो बोलिए "नहीं पता"।', 'Do you know the khasra or survey number? If not, say "don\'t know".') },
        { key: 'name', label: L('किसान का नाम', "Farmer's name"), ask: L('आख़िर में, आपका नाम क्या है?', 'Lastly, what is your name?') },
      ],
      extras: [],
      done: L(
        'आपकी नुकसान रिपोर्ट तैयार है। 14447 पर कॉल करके दर्ज कराइए, या Crop Insurance ऐप में भरिए। खेत की दो-तीन फ़ोटो भी ले लीजिए।',
        'Your loss report is ready. Call 14447 to register it, or use the Crop Insurance app. Take two or three photos of the field too.'
      ),
      form(s) {
        const at = s.when ? NLU.whenAt(s.when) : null;
        return [
          ['Report type', 'Crop loss intimation (localised calamity)'],
          ['Farmer name', s.name || 'Not known'],
          ['Village / district', s.village || 'Not known'],
          ['Crop', s.crop ? CROP[s.crop].en : 'Not known'],
          ['Cause of loss', s.cause ? CAUSE[s.cause].en : 'Not known'],
          ['Date of loss (approx.)', at ? new Date(at).toLocaleDateString('en-IN', { dateStyle: 'medium' }) : 'Not known'],
          ['Affected area', s.area ? `${s.area.n} ${s.area.unit ? UNIT[s.area.unit].en : ''}`.trim() : 'Not known'],
          ['Khasra / survey number', s.khasra || 'Not known'],
        ];
      },
    },

    rail: {
      id: 'rail',
      name: 'RailBolo',
      title: L('ट्रेन में दिक्कत', 'Train problem'),
      helpline: { number: '139', label: L('139 पर कॉल करें', 'Call 139') },
      portal: { url: 'https://railmadad.indianrailways.gov.in', label: L('RailMadad खोलें', 'Open RailMadad') },
      opener: L('ठीक है, आपकी ट्रेन की शिकायत तैयार करते हैं।', "Okay, let's get your train complaint ready."),
      emergency: L(
        'यह ज़रूरी है — अभी 139 पर कॉल कीजिए, बटन स्क्रीन पर है। PNR बता दीजिए तो साथ में शिकायत भी तैयार कर दूँ।',
        "This is urgent — call 139 right now, the button is on your screen. Tell me your PNR and I'll get the complaint ready too."
      ),
      fields: [
        { key: 'issue', required: true, label: L('दिक्कत', 'Problem'), ask: L('क्या दिक्कत है — सफ़ाई, पानी, खाना, तबियत, या सुरक्षा?', "What's the problem — cleanliness, water, food, a medical issue, or safety?") },
        { key: 'pnr', critical: true, keypad: 'numeric', label: L('PNR', 'PNR'), ask: L('PNR नंबर बताइए — टिकट पर 10 अंकों का होता है।', 'Tell me your PNR — the 10-digit number on your ticket.') },
        { key: 'coach', label: L('कोच', 'Coach'), ask: L('कौन सा कोच? जैसे B3 या S5।', 'Which coach? For example B3 or S5.') },
        { key: 'berth', keypad: 'numeric', label: L('बर्थ', 'Berth'), ask: L('बर्थ नंबर क्या है?', 'What is your berth number?') },
      ],
      extras: ['trainNo'],
      done: L('शिकायत तैयार है। 139 पर कॉल कीजिए या RailMadad पर दर्ज कीजिए।', 'Your complaint is ready. Call 139 or file it on RailMadad.'),
      form(s) {
        return [
          ['Complaint type', s.issue ? ISSUE[s.issue].en : 'Not known'],
          ['PNR', s.pnr || 'Not known'],
          ['Train number', s.trainNo || 'Not known'],
          ['Coach', s.coach || 'Not known'],
          ['Berth', s.berth || 'Not known'],
        ];
      },
    },
  };

  /* ---------------- formatting ---------------- */

  function fmt(key, v, lang) {
    lang = lang === 'en' ? 'en' : 'hi';
    if (v === null) return lang === 'en' ? 'Not known' : 'पता नहीं';
    if (v === undefined) return '';
    switch (key) {
      case 'amount': return NLU.fmtINR(v);
      case 'when': return NLU.whenText(v, lang);
      case 'mode': return MODE[v] ? MODE[v][lang] : String(v);
      case 'txnId': return NLU.groupDigits(v, 4);
      case 'pnr': return String(v).length === 10 ? `${String(v).slice(0, 3)}-${String(v).slice(3)}` : String(v);
      case 'scammer': return [v.phone && NLU.groupDigits(v.phone, 5), v.upi].filter(Boolean).join(' · ');
      case 'method': return v.map((m) => METHOD[m][lang]).join(', ');
      case 'crop': return CROP[v] ? CROP[v][lang] : String(v);
      case 'cause': return CAUSE[v] ? CAUSE[v][lang] : String(v);
      case 'area': return `${v.n} ${v.unit ? UNIT[v.unit][lang] : ''}`.trim();
      case 'issue': return ISSUE[v] ? ISSUE[v][lang] : String(v);
      default: return String(v);
    }
  }

  // How a value is SPOKEN: numbers that matter are read digit by digit.
  function speak(key, v, lang) {
    if (v === null || v === undefined) return fmt(key, v, lang);
    if (key === 'amount') return lang === 'en' ? `${Number(v).toLocaleString('en-IN')} rupees` : `${Number(v).toLocaleString('en-IN')} रुपये`;
    if (key === 'txnId' || key === 'pnr' || key === 'khasra') return NLU.speakDigits(v, 3);
    if (key === 'scammer') return [v.phone && NLU.speakDigits(v.phone, 5), v.upi].filter(Boolean).join(', ');
    return fmt(key, v, lang);
  }

  function get(id) { return AGENTS[id] || null; }

  // "₹20,000, SBI, कल शाम 6 बजे"
  function echo(ag, slots, keys, lang, spoken) {
    const f = spoken ? speak : fmt;
    return keys.slice(0, 4).filter((k) => slots[k] != null).map((k) => f(k, slots[k], lang)).join(', ');
  }

  // Spoken read-back before confirming. IDs get their label so the user knows what is being read.
  function readback(ag, slots, lang, spoken) {
    const parts = [];
    const f2 = spoken ? speak : fmt;
    for (const f of ag.fields) {
      const v = slots[f.key];
      if (v == null) continue;
      const labelled = ['txnId', 'pnr', 'scammer', 'khasra', 'coach', 'berth', 'name', 'village'].includes(f.key);
      const label = f.label[lang].split(' / ')[0];
      parts.push(labelled ? `${label} ${f2(f.key, v, lang)}` : f2(f.key, v, lang));
    }
    return parts.join(', ');
  }

  function summary(ag, slots, lang, ref) {
    lang = lang === 'en' ? 'en' : 'hi';
    const lines = [`${ag.name} — ${ag.title[lang]}${ref ? ` (${ref})` : ''}`];
    for (const f of ag.fields) if (f.key in slots) lines.push(`${f.label[lang]}: ${fmt(f.key, slots[f.key], lang)}`);
    if (slots.app) lines.push(`${lang === 'en' ? 'App' : 'ऐप'}: ${slots.app}`);
    if (slots.trainNo) lines.push(`${lang === 'en' ? 'Train no.' : 'ट्रेन नंबर'}: ${slots.trainNo}`);
    if (slots.method && slots.method.length) lines.push(`${lang === 'en' ? 'What happened' : 'क्या हुआ'}: ${fmt('method', slots.method, lang)}`);
    lines.push(lang === 'en'
      ? `Next step: call ${ag.helpline.number} or file at ${ag.portal.url}`
      : `अगला कदम: ${ag.helpline.number} पर कॉल करें या ${ag.portal.url} पर दर्ज करें`);
    return lines.join('\n');
  }

  return { AGENTS, get, fmt, speak, echo, readback, summary, list: () => Object.values(AGENTS) };
});
