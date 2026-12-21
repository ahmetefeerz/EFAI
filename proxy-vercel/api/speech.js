'use strict';
const C = require('../lib/core');
const S = require('../lib/speech');

function readBody(req) {
  if (req.body && typeof req.body === 'object') return req.body;
  if (typeof req.body === 'string') return JSON.parse(req.body);
  return null;
}

module.exports = async (req, res) => {
  // Web clients (efeerzurum.com.tr) call this from the browser like /v1/chat, so they need the same CORS answer.
  if (C.cors(req, res)) return;
  if (req.method !== 'POST') return C.sendError(res, 405, 'BAD_REQUEST', 'POST only');
  const auth = String(req.headers.authorization || '');
  const subject = C.verifyToken(auth.startsWith('Bearer ') ? auth.slice(7).trim() : '');
  if (!subject) return C.sendError(res, 401, 'UNAUTHORIZED', 'Session missing or expired');

  const ip = C.clientIp(req), minute = Math.floor(Date.now() / 60000), day = new Date().toISOString().slice(0, 10);
  const [nIp, nUser] = await Promise.all([C.incr(`sip:${ip}:${minute}`, 90), C.incr(`su:${subject}:${minute}`, 90)]);
  if (nIp > S.SPEECH.perMinute * 2 || nUser > S.SPEECH.perMinute) return C.sendError(res, 429, 'RATE_LIMITED', 'Too many requests', 60);

  let b;
  try { b = readBody(req); } catch (e) { return C.sendError(res, 400, 'BAD_REQUEST', 'Malformed request'); }
  const bad = S.validateSpeech(b);
  if (bad) return C.sendError(res, 400, 'BAD_REQUEST', bad);
  if (!S.speechConfigured()) return C.sendError(res, 503, 'NOT_CONFIGURED', 'Natural voice is not configured on this server');

  // Character budgets are charged before the call so parallel requests cannot overshoot the free tier.
  const n = b.text.length;
  const [userChars, allChars] = await Promise.all([C.incr(`sc:${subject}:${day}`, 90000, n), C.incr(`sca:${day}`, 90000, n)]);
  if (userChars > S.SPEECH.perUserDayChars || allChars > S.SPEECH.dailyChars) {
    return C.sendError(res, 429, 'QUOTA_EXHAUSTED', 'Daily natural-voice limit reached', 3600);
  }

  const v = S.voiceFor(b.language, b.voice);
  const t0 = Date.now();
  const ctl = new AbortController();
  const timer = setTimeout(() => ctl.abort(), S.SPEECH.timeoutMs);
  let up;
  try { up = await S.synthesize(b.text, v, ctl.signal); }
  catch (e) {
    clearTimeout(timer);
    console.log(`speech status=0 latencyMs=${Date.now() - t0}`);
    return C.sendError(res, 503, ctl.signal.aborted ? 'TIMEOUT' : 'UPSTREAM_UNAVAILABLE', 'The voice service is unreachable.');
  }
  if (!up.ok) {
    clearTimeout(timer);
    try { await up.text(); } catch (e) { /* drain; never log */ }
    console.log(`speech status=${up.status} latencyMs=${Date.now() - t0}`);
    if (up.status === 429) return C.sendError(res, 429, 'QUOTA_EXHAUSTED', 'The voice service is busy. Try again shortly.', 30);
    if (up.status === 401 || up.status === 403) return C.sendError(res, 503, 'UPSTREAM_AUTH', 'The server could not authenticate with the voice service.');
    if (up.status === 400) return C.sendError(res, 400, 'BAD_REQUEST', 'The voice service rejected the text.');
    return C.sendError(res, 503, 'UPSTREAM_UNAVAILABLE', 'The voice service is temporarily unavailable.');
  }
  let audio;
  try { audio = Buffer.from(await up.arrayBuffer()); }
  catch (e) { clearTimeout(timer); return C.sendError(res, 503, 'UPSTREAM_UNAVAILABLE', 'The audio was interrupted.'); }
  clearTimeout(timer);
  console.log(`speech status=200 chars=${n} latencyMs=${Date.now() - t0}`);
  res.status(200);
  res.setHeader('Content-Type', 'audio/mpeg');
  res.setHeader('Cache-Control', 'no-store');
  res.setHeader('Content-Length', String(audio.length));
  return res.end(audio);
};
