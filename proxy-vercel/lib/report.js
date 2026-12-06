'use strict';
// In-app reports about AI answers (Play AI-generated content policy).
// Stored in the KV store (capped list, 90-day expiry) and/or forwarded to an operator webhook.
// Contents are never written to the function log; only id, reason and sizes are.
const crypto = require('crypto');
const C = require('./core');

const REASONS = ['OFFENSIVE', 'HARMFUL', 'SEXUAL', 'MISLEADING', 'OTHER'];
const REPORT = {
  maxNote: 500,
  maxAnswer: 4000,
  perHour: 20,
  keep: 1000,
  ttlSec: 90 * 86400,
  webhook: (process.env.REPORT_WEBHOOK_URL || '').trim(),
};
const LANGS = ['tr', 'en', 'de', 'fr', 'es', 'ar'];

function validateReport(b) {
  if (!b || typeof b !== 'object') return 'Malformed request';
  if (!REASONS.includes(b.reason)) return 'Malformed request';
  const note = b.note == null ? '' : b.note;
  if (typeof note !== 'string') return 'Malformed request';
  if (b.answer != null && typeof b.answer !== 'string') return 'Malformed request';
  if (note.length > REPORT.maxNote) return 'Note too long';
  if ((b.answer || '').length > REPORT.maxAnswer) return 'Answer too long';
  if (b.modelRole != null && (typeof b.modelRole !== 'string' || b.modelRole.length > 16)) return 'Invalid model role';
  if (b.language != null && !LANGS.includes(b.language)) return 'Unsupported language';
  if (b.reason === 'OTHER' && !note.trim() && !(b.answer || '').trim()) return 'Nothing to report';
  return null;
}

const kvConfigured = () => !!(C.CONFIG.kvUrl && C.CONFIG.kvToken);
const reportsConfigured = () => kvConfigured() || /^https:\/\//.test(REPORT.webhook);

function makeRecord(subject, b, now = Date.now()) {
  return {
    id: crypto.randomBytes(6).toString('hex'),
    at: new Date(now).toISOString(),
    subject,
    reason: b.reason,
    note: (b.note || '').trim(),
    answer: (b.answer || '').trim() || null,
    modelRole: b.modelRole || null,
    language: b.language || null,
  };
}

/** Returns true when at least one sink accepted the record. */
async function storeReport(rec) {
  let ok = false;
  if (kvConfigured()) {
    try {
      const r = await fetch(C.CONFIG.kvUrl + '/pipeline', {
        method: 'POST',
        headers: { authorization: 'Bearer ' + C.CONFIG.kvToken, 'content-type': 'application/json' },
        body: JSON.stringify([
          ['LPUSH', 'efai:reports', JSON.stringify(rec)],
          ['LTRIM', 'efai:reports', '0', String(REPORT.keep - 1)],
          ['EXPIRE', 'efai:reports', String(REPORT.ttlSec)],
        ]),
      });
      ok = r.ok || ok;
    } catch (e) { /* fall through to webhook */ }
  }
  if (/^https:\/\//.test(REPORT.webhook)) {
    try {
      const text = `EfAi report ${rec.id} · ${rec.reason} · ${rec.language || '-'} · ${rec.modelRole || '-'}\n` +
        (rec.note ? `Note: ${rec.note}\n` : '') + (rec.answer ? `Answer:\n${rec.answer.slice(0, 1800)}` : '(answer not included)');
      // "content" for Discord, "text" for Slack; extra fields are ignored by both.
      const r = await fetch(REPORT.webhook, {
        method: 'POST', headers: { 'content-type': 'application/json' },
        body: JSON.stringify({ content: text.slice(0, 1990), text, report: rec }),
      });
      ok = r.ok || ok;
    } catch (e) { /* reported below */ }
  }
  return ok;
}

module.exports = { REASONS, REPORT, validateReport, reportsConfigured, makeRecord, storeReport };
