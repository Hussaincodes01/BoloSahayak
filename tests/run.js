'use strict';
/* Run with: npm test  (no dependencies) */
const assert = require('assert');
const NLU = require('../public/js/nlu.js');
const Dialog = require('../public/js/dialog.js');

let passed = 0;
const failures = [];
function test(name, fn) {
  try { fn(); passed++; } catch (e) { failures.push(`✗ ${name}\n   ${e.message}`); }
}
const ex = (agent, text, expected) => NLU.extract(agent, text, expected);

/* ---------------- understanding ---------------- */

test('Hinglish long breath: amount, time, bank, what happened', () => {
  const f = ex('scam', 'Kal shaam 6 baje ek call aaya, bola bank se hai, maine OTP de diya aur SBI se 20,000 kat gaye');
  assert.strictEqual(f.amount, 20000);
  assert.strictEqual(f.bank, 'SBI');
  assert.deepStrictEqual(f.when, { dayOff: -1, period: 'evening', hour: 6 });
  assert.deepStrictEqual(f.method, ['call', 'bank', 'otp']);
});

test('Devanagari with number words', () => {
  const f = ex('scam', 'कल शाम छह बजे एक कॉल आया, मैंने ओटीपी दे दिया और एसबीआई से बीस हज़ार कट गए');
  assert.strictEqual(f.amount, 20000);
  assert.strictEqual(f.bank, 'SBI');
  assert.strictEqual(f.when.hour, 6);
});

test('Amounts said many ways', () => {
  assert.strictEqual(ex('scam', 'बीस हज़ार रुपये कट गए').amount, 20000);
  assert.strictEqual(ex('scam', 'dhai lakh rupaye gaye').amount, 250000);
  assert.strictEqual(ex('scam', 'do lakh pachas hazaar kat gaye').amount, 250000);
  assert.strictEqual(ex('scam', 'twenty thousand rupees').amount, 20000);
  assert.strictEqual(ex('scam', '20k gaye').amount, 20000);
  assert.strictEqual(ex('scam', '₹1,50,000 debit hue').amount, 150000);
  assert.strictEqual(ex('scam', '5000', 'amount').amount, 5000);
});

test('Phone numbers are not mistaken for amounts', () => {
  const f = ex('scam', 'number 9876543210 se call aaya');
  assert.strictEqual(f.amount, undefined);
  assert.strictEqual(f.scammer.phone, '9876543210');
});

test('UTR read digit by digit, in Hindi words, or with "double"', () => {
  assert.strictEqual(ex('scam', '4 5 2 1 8 7 3 9 6 0 1 2', 'txnId').txnId, '452187396012');
  assert.strictEqual(ex('scam', 'चार पांच दो एक आठ सात तीन नौ छह शून्य एक दो', 'txnId').txnId, '452187396012');
  assert.strictEqual(ex('scam', '4 5 double 2 1 8 7 3 9 6 0 1', 'txnId').txnId, '452218739601');
});

test('Pasted bank SMS fills many fields at once', () => {
  const f = ex('scam', 'Rs.20000.00 debited from A/c XX1234 on 22-11-26 to VPA fraud.pay@ybl. UPI Ref No 452187396012. -SBI');
  assert.strictEqual(f.amount, 20000);
  assert.strictEqual(f.txnId, '452187396012');
  assert.strictEqual(f.scammer.upi, 'fraud.pay@ybl');
  assert.strictEqual(f.bank, 'SBI');
  assert.strictEqual(f.mode, 'upi');
});

test('Spoken UPI id ("at the rate")', () => {
  assert.strictEqual(ex('scam', 'UPI ID rahul123 at the rate ybl').scammer.upi, 'rahul123@ybl');
});

test('OTP / PIN / card numbers are blocked, but "I shared the OTP" is not', () => {
  assert.strictEqual(NLU.sensitiveCheck('mera OTP 482913 hai').blocked, true);
  assert.strictEqual(NLU.sensitiveCheck('ओटीपी चार आठ दो नौ एक तीन है').blocked, true);
  assert.strictEqual(NLU.sensitiveCheck('my pin is 1234').blocked, true);
  assert.strictEqual(NLU.sensitiveCheck('card number 4111 1111 1111 1111').blocked, true);
  assert.strictEqual(NLU.sensitiveCheck('maine OTP de diya aur 20000 kat gaye').blocked, false);
  assert.ok(!/\d/.test(NLU.sensitiveCheck('mera OTP 482913 hai').redacted));
});

test('Router picks the right agent', () => {
  assert.strictEqual(NLU.route('mere paise kat gaye'), 'scam');
  assert.strictEqual(NLU.route('kal ole pade meri gehun ki fasal kharab ho gayi'), 'crop');
  assert.strictEqual(NLU.route('train mein mere saath wale ki tabiyat kharab hai'), 'rail');
  assert.strictEqual(NLU.route('hello'), null);
});

test('"बीमार" (sick) is not read as "मार" (violence)', () => {
  assert.strictEqual(ex('rail', 'ट्रेन में एक यात्री बीमार है').issue, 'medical');
});

test('Crop details', () => {
  const f = ex('crop', 'परसों ओले पड़े, मेरी सरसों की फ़सल खराब, गांव रामपुरा जिला अजमेर, खसरा नंबर 123/4, तीन बीघा');
  assert.strictEqual(f.crop, 'mustard');
  assert.strictEqual(f.cause, 'hail');
  assert.strictEqual(f.when.dayOff, -2);
  assert.strictEqual(f.khasra, '123/4');
  assert.strictEqual(f.village, 'रामपुरा, अजमेर');
  assert.deepStrictEqual(f.area, { n: 3, unit: 'bigha' });
});

test('Rail details, including "बी तीन" for coach B3', () => {
  const f = ex('rail', 'PNR 4521873960 coach B3 berth 42, paani nahi hai');
  assert.deepStrictEqual(f, { issue: 'water', pnr: '4521873960', coach: 'B3', berth: '42' });
  assert.strictEqual(ex('rail', 'बी तीन', 'coach').coach, 'B3');
});

test('Language detection, yes/no, don\'t know', () => {
  assert.strictEqual(NLU.detectLang('I lost money yesterday from my account').lang, 'en');
  assert.strictEqual(NLU.detectLang('mere paise kat gaye kal').lang, 'hi');
  assert.strictEqual(NLU.yesNo('haan sahi hai'), 'yes');
  assert.strictEqual(NLU.yesNo('नहीं, 25000 था'), 'no');
  assert.strictEqual(NLU.isDontKnow('पता नहीं'), true);
});

/* ---------------- whole conversations ---------------- */

const NOW = new Date('2026-11-28T10:00:00+05:30').getTime();
function convo(turns, lang) {
  const s = Dialog.createSession({ lang: lang || 'hi', now: () => NOW });
  let r = s.greet();
  for (const t of turns) r = s.handle(typeof t === 'string' ? { text: t } : t);
  return r;
}

test('ScamSOS: one long sentence -> complaint ready in 5 turns', () => {
  const r = convo([
    'Kal shaam 6 baje ek call aaya, bola bank se hai, maine OTP de diya aur SBI se 20,000 kat gaye',
    'PhonePe se gaye the',
    '4 5 2 1 8 7 3 9 6 0 1 2',
    'pata nahi',
    'haan sahi hai',
  ]);
  assert.strictEqual(r.stage, 'done');
  assert.strictEqual(r.slots.amount, 20000);
  assert.strictEqual(r.slots.txnId, '452187396012');
  assert.strictEqual(r.slots.scammer, null);
  assert.strictEqual(r.flags.otpShared, true);
  assert.ok(/OTP/.test(r.say));
});

test('ScamSOS: correction during read-back', () => {
  const r = convo(['मेरे खाते से पैसे कट गए', 'बीस हज़ार', 'आज सुबह', 'एसबीआई', 'यूपीआई', 'नहीं पता', 'नहीं पता', 'नहीं, रकम गलत है', 'पच्चीस हज़ार']);
  assert.strictEqual(r.stage, 'confirm');
  assert.strictEqual(r.slots.amount, 25000);
});

test('ScamSOS: OTP said aloud is blocked and not stored', () => {
  const s = Dialog.createSession({ lang: 'hi', now: () => NOW });
  s.handle('मेरे खाते से पैसे कट गए');
  const r = s.handle('मेरा ओटीपी 482913 है');
  assert.ok(r.ui.redacted);
  assert.ok(!JSON.stringify(r.slots).includes('482913'));
  assert.ok(/OTP/.test(r.say));
});

test('ScamSOS: either-or when speech alternatives disagree', () => {
  const s = Dialog.createSession({ lang: 'hi', now: () => NOW });
  s.handle('mere paise kat gaye');
  let r = s.handle({ text: '20000', alternatives: ['2000'] });
  assert.ok(r.disamb && r.say.includes('2,000'));
  r = s.handle('बीस हज़ार');
  assert.strictEqual(r.slots.amount, 20000);
  assert.strictEqual(r.disamb, null);
});

test('Keypad appears after two failed tries', () => {
  const s = Dialog.createSession({ lang: 'hi', now: () => NOW });
  s.handle('mere paise kat gaye');
  s.handle('kuch samajh nahi aaya');
  const r = s.handle('pata nahi kya bolu');
  assert.strictEqual(r.expected, 'amount');
  assert.strictEqual(r.ui.keypad, 'amount');
});

test('Silence twice -> keypad offered', () => {
  const s = Dialog.createSession({ lang: 'hi', now: () => NOW });
  s.handle('');
  const r = s.handle('');
  assert.ok(r.ui.keypad);
});

test('English conversation switches language automatically', () => {
  const r = convo(['I lost 5000 rupees on Google Pay this morning, someone sent me a link', 'HDFC', '452187396012', 'no I dont know', 'yes']);
  assert.strictEqual(r.lang, 'en');
  assert.strictEqual(r.stage, 'done');
  assert.strictEqual(r.slots.mode, 'upi');
});

test('RailBolo: medical emergency raises 139 immediately', () => {
  const s = Dialog.createSession({ lang: 'hi', now: () => NOW });
  const r = s.handle('train mein mere saath wale yatri ki tabiyat bahut kharab hai');
  assert.strictEqual(r.flags.emergency, true);
  assert.ok(r.say.includes('139'));
});

test('FasalClaim: 72-hour window is tracked', () => {
  const r = convo(['कल ओले पड़े, मेरी गेहूं की फ़सल खराब हो गई', 'गांव रामपुरा, जिला अजमेर', 'तीन बीघा', 'पता नहीं', 'रमेश कुमार', 'हां सही है']);
  assert.strictEqual(r.stage, 'done');
  assert.ok(r.flags.hoursSince > 0 && r.flags.hoursSince < 72);
});

test('Unclear request -> asks, then offers buttons', () => {
  const r = convo(['hello', 'kuch samajh nahi aa raha']);
  assert.strictEqual(r.ui.chooseAgent, true);
});

test('Read-back speaks IDs digit by digit', () => {
  const r = convo(['mere SBI account se UPI se 20000 kat gaye aaj subah', '452187396012', 'pata nahi']);
  assert.strictEqual(r.stage, 'confirm');
  assert.ok(r.speech.includes('4 5 2, 1 8 7, 3 9 6, 0 1 2'));
  assert.ok(r.say.includes('4521 8739 6012'));
});

test('"don\'t know" is never saved as a bank or name', () => {
  assert.strictEqual(ex('scam', 'dont know what', 'bank').bank, undefined);
  assert.strictEqual(ex('crop', 'pata nahi', 'name').name, undefined);
});

test('Train emergency asks for the PNR only once', () => {
  const s = Dialog.createSession({ lang: 'hi', now: () => NOW });
  const r = s.handle('train mein mere saath wale yatri ki tabiyat bahut kharab hai');
  assert.strictEqual((r.say.match(/PNR/g) || []).length, 1);
  assert.strictEqual(r.expected, 'pnr');
});

console.log(`\n${passed} passed, ${failures.length} failed`);
if (failures.length) { console.log('\n' + failures.join('\n')); process.exit(1); }
