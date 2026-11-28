'use strict';
/*
 * BoloSahayak server — serves the app and (optionally) a smarter fallback
 * understanding step through Gemini. No npm dependencies.
 *
 *   node server.js                     -> works fully offline, no keys
 *   GEMINI_API_KEY=... node server.js  -> also uses Gemini when the
 *                                         offline rules can't understand a reply
 */
const http = require('http');
const fs = require('fs');
const path = require('path');
const NLU = require('./public/js/nlu.js');

const PORT = Number(process.env.PORT) || 8080;
const KEY = (process.env.GEMINI_API_KEY || '').trim();
const MODEL = (process.env.GEMINI_MODEL || 'gemini-2.5-flash').trim();
const PUBLIC = path.join(__dirname, 'public');

const TYPES = {
  '.html': 'text/html; charset=utf-8',
  '.js': 'text/javascript; charset=utf-8',
  '.css': 'text/css; charset=utf-8',
  '.json': 'application/json; charset=utf-8',
  '.svg': 'image/svg+xml',
  '.png': 'image/png',
  '.ico': 'image/x-icon',
  '.webmanifest': 'application/manifest+json',
};

const SECURITY_HEADERS = {
  'X-Content-Type-Options': 'nosniff',
  'Referrer-Policy': 'no-referrer',
  'Permissions-Policy': 'microphone=(self)',
  'Content-Security-Policy': "default-src 'self'; img-src 'self' data:; style-src 'self' 'unsafe-inline'; script-src 'self'; connect-src 'self'",
};

const FIELDS = {
  scam: 'amount (number, INR), when (short text), bank, mode (one of: upi, card, netbanking, other), txnId (UTR or transaction id), scammer (phone number or UPI id)',
  crop: 'crop (one of: wheat, paddy, mustard, cotton, bajra, gram, soybean, maize, sugarcane, potato, barley, groundnut, guar, moong, jowar), cause (one of: hail, cloudburst, flood, landslide, fire, storm, rain, frost, pest, drought), when (short text), village, area (e.g. "3 bigha"), khasra, name',
  rail: 'issue (one of: medical, security, water, cleanliness, food, electrical, other), pnr (10 digits), coach, berth',
};

function send(res, code, body, type, extra) {
  res.writeHead(code, Object.assign({ 'Content-Type': type || 'application/json; charset=utf-8' }, SECURITY_HEADERS, extra || {}));
  res.end(typeof body === 'string' || Buffer.isBuffer(body) ? body : JSON.stringify(body));
}

function readJson(req, limit) {
  return new Promise((resolve, reject) => {
    let size = 0;
    const chunks = [];
    req.on('data', (c) => {
      size += c.length;
      if (size > (limit || 16384)) { reject(new Error('too large')); req.destroy(); return; }
      chunks.push(c);
    });
    req.on('end', () => { try { resolve(JSON.parse(Buffer.concat(chunks).toString('utf8') || '{}')); } catch (e) { reject(e); } });
    req.on('error', reject);
  });
}

// Tiny per-IP rate limit so a public deployment can't burn the API key.
const hits = new Map();
function limited(ip) {
  const now = Date.now();
  const list = (hits.get(ip) || []).filter((t) => now - t < 60e3);
  list.push(now);
  hits.set(ip, list);
  if (hits.size > 5000) hits.clear();
  return list.length > 30;
}

async function understand({ text, agentId, expected, lang }) {
  const agentLine = agentId && FIELDS[agentId]
    ? `The conversation is with the "${agentId}" agent. Possible slot keys: ${FIELDS[agentId]}.${expected ? ` The assistant just asked for "${expected}".` : ''}`
    : `Decide the intent. scam = money lost to online/UPI/bank fraud; crop = crop damage / crop insurance; rail = a problem on a train. Slot keys by intent: scam: ${FIELDS.scam}; crop: ${FIELDS.crop}; rail: ${FIELDS.rail}.`;
  const prompt = [
    'You extract structured details for an Indian citizen-help voice assistant.',
    'The user text is a speech transcript in Hindi (Devanagari), English, or Hinglish, and may contain recognition errors.',
    agentLine,
    'Return ONLY JSON: {"intent": "scam" | "crop" | "rail" | null, "slots": { ...only keys you are confident about... }}.',
    'Never include OTPs, PINs, CVVs, passwords or card numbers in the output.',
    `User text: ${JSON.stringify(text)}`,
  ].join('\n');

  const ctrl = new AbortController();
  const timer = setTimeout(() => ctrl.abort(), 6000);
  try {
    const r = await fetch(`https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(MODEL)}:generateContent`, {
      method: 'POST',
      headers: { 'content-type': 'application/json', 'x-goog-api-key': KEY },
      body: JSON.stringify({
        contents: [{ role: 'user', parts: [{ text: prompt }] }],
        generationConfig: { responseMimeType: 'application/json', temperature: 0 },
      }),
      signal: ctrl.signal,
    });
    if (!r.ok) throw new Error(`gemini ${r.status}`);
    const data = await r.json();
    const raw = (((data.candidates || [])[0] || {}).content || {}).parts;
    const j = JSON.parse((raw && raw[0] && raw[0].text) || '{}');
    const intent = ['scam', 'crop', 'rail'].includes(j.intent) ? j.intent : null;
    const slots = {};
    if (j.slots && typeof j.slots === 'object') {
      for (const [k, v] of Object.entries(j.slots)) {
        if (!/^[a-zA-Z]{2,12}$/.test(k) || v == null || typeof v === 'object') continue;
        const val = String(v).slice(0, 80);
        if (NLU.sensitiveCheck(val).blocked) continue;
        slots[k] = val;
      }
    }
    return { intent, slots };
  } finally {
    clearTimeout(timer);
  }
}

function serveStatic(req, res, pathname) {
  let rel = decodeURIComponent(pathname);
  if (rel === '/' || rel === '') rel = '/index.html';
  const file = path.normalize(path.join(PUBLIC, rel));
  if (!file.startsWith(PUBLIC + path.sep)) { send(res, 403, 'Forbidden', 'text/plain'); return; }
  fs.stat(file, (err, stat) => {
    if (err || !stat.isFile()) { send(res, 404, 'Not found', 'text/plain; charset=utf-8'); return; }
    const type = TYPES[path.extname(file)] || 'application/octet-stream';
    const cache = type.startsWith('text/html') ? 'no-cache' : 'public, max-age=300';
    res.writeHead(200, Object.assign({ 'Content-Type': type, 'Cache-Control': cache, 'Content-Length': stat.size }, SECURITY_HEADERS));
    if (req.method === 'HEAD') { res.end(); return; }
    fs.createReadStream(file).pipe(res);
  });
}

const server = http.createServer(async (req, res) => {
  const url = new URL(req.url, 'http://localhost');
  try {
    if (url.pathname === '/api/health') return send(res, 200, { ok: true });
    if (url.pathname === '/api/config') return send(res, 200, { llm: Boolean(KEY), model: KEY ? MODEL : null });
    if (url.pathname === '/api/understand') {
      if (req.method !== 'POST') return send(res, 405, { error: 'POST only' });
      if (!KEY) return send(res, 503, { error: 'GEMINI_API_KEY not set — the app is using offline understanding' });
      const ip = req.socket.remoteAddress || 'x';
      if (limited(ip)) return send(res, 429, { error: 'Too many requests' });
      const body = await readJson(req);
      const text = String(body.text || '').slice(0, 1000);
      if (!text.trim()) return send(res, 400, { error: 'text required' });
      const out = await understand({
        text: NLU.sensitiveCheck(text).redacted,
        agentId: ['scam', 'crop', 'rail'].includes(body.agentId) ? body.agentId : null,
        expected: typeof body.expected === 'string' ? body.expected.slice(0, 20) : null,
        lang: body.lang === 'en' ? 'en' : 'hi',
      });
      return send(res, 200, out);
    }
    if (req.method !== 'GET' && req.method !== 'HEAD') return send(res, 405, { error: 'Method not allowed' });
    return serveStatic(req, res, url.pathname);
  } catch (e) {
    return send(res, 502, { error: 'understanding failed' });
  }
});

server.listen(PORT, () => {
  console.log(`BoloSahayak running on http://localhost:${PORT}`);
  console.log(KEY ? `Gemini fallback ON (${MODEL})` : 'GEMINI_API_KEY not set — running with offline understanding only (fully working).');
});
