'use strict';
const C = require('../lib/core');
const R = require('../lib/report');

function readBody(req) {
  if (req.body && typeof req.body === 'object') return req.body;
  if (typeof req.body === 'string') return JSON.parse(req.body);
  return null;
}

module.exports = async (req, res) => {
  if (req.method !== 'POST') return C.sendError(res, 405, 'BAD_REQUEST', 'POST only');
  const auth = String(req.headers.authorization || '');
  const subject = C.verifyToken(auth.startsWith('Bearer ') ? auth.slice(7).trim() : '');
  if (!subject) return C.sendError(res, 401, 'UNAUTHORIZED', 'Session missing or expired');

  const hour = Math.floor(Date.now() / 3600000);
  const n = await C.incr(`rp:${subject}:${hour}`, 3700);
  if (n > R.REPORT.perHour) return C.sendError(res, 429, 'RATE_LIMITED', 'Too many reports', 3600);

  let b;
  try { b = readBody(req); } catch (e) { return C.sendError(res, 400, 'BAD_REQUEST', 'Malformed request'); }
  const bad = R.validateReport(b);
  if (bad) return C.sendError(res, 400, 'BAD_REQUEST', bad);
  if (!R.reportsConfigured()) return C.sendError(res, 503, 'NOT_CONFIGURED', 'Reports are not configured on this server');

  const rec = R.makeRecord(subject, b);
  const ok = await R.storeReport(rec);
  console.log(`report id=${rec.id} reason=${rec.reason} noteChars=${rec.note.length} answerChars=${rec.answer ? rec.answer.length : 0} stored=${ok}`);
  if (!ok) return C.sendError(res, 503, 'UPSTREAM_UNAVAILABLE', 'The report could not be saved. Try again later.');
  return C.sendJson(res, { id: rec.id });
};
