'use strict';
// Quota tracking per model (and per provider where a limit is shared, e.g. OpenRouter's free cap).
//
// Two kinds of numbers are kept apart and labelled:
//   verified  – what the provider reported in its own response headers (Groq on every response,
//               OpenRouter on a 429), with the time it was read and when it resets;
//   estimated – this instance's own count of requests and approximate tokens. Vercel runs several
//               instances, so it is a lower bound, never shown as the real remaining quota.
// The router blocks a model only on verified numbers; estimates against documented limits only
// lower its rank. Verified numbers are shared between instances through store.js.
const store = require('./store');
const verified = new Map(); // key → { requests, tokens, at }
const counters = new Map(); // ref → { minute, day, reqMin, tokMin, reqDay }

const minuteOf = (now) => Math.floor(now / 60000);
const dayOf = (now) => new Date(now).toISOString().slice(0, 10);

/** Store limits a provider reported. key = ref, or "p:<provider>" when the limit is provider-wide. */
function recordRate(ref, provider, rate, now = Date.now()) {
  if (!rate) return;
  const key = rate.scope === 'provider' ? 'p:' + provider : ref;
  const prev = verified.get(key) || {};
  const merge = (a, b) => (b && (b.remaining !== undefined || b.limit !== undefined) ? { ...a, ...strip(b) } : a);
  verified.set(key, { requests: merge(prev.requests, rate.requests), tokens: merge(prev.tokens, rate.tokens), at: now });
}
const strip = (o) => Object.fromEntries(Object.entries(o).filter(([, v]) => v !== undefined));

/** Count one request (and its approximate tokens) toward this instance's estimate. */
function noteRequest(ref, tokens, now = Date.now()) {
  const m = minuteOf(now), d = dayOf(now);
  let c = counters.get(ref);
  if (!c) { c = { minute: m, day: d, reqMin: 0, tokMin: 0, reqDay: 0 }; counters.set(ref, c); }
  if (c.minute !== m) { c.minute = m; c.reqMin = 0; c.tokMin = 0; }
  if (c.day !== d) { c.day = d; c.reqDay = 0; }
  c.reqMin++; c.tokMin += tokens; c.reqDay++;
}

function fresh(v, now) { return v && v.resetAt ? v.resetAt > now : v && v.at && now - v.at < 60000; }

/**
 * Can this model take a request of about `tokens` tokens now?
 * @returns {{ok:boolean, until?:number, reason?:string, pressure:number, basis:'verified'|'estimated'|'unknown'}}
 */
function check(ref, provider, tokens, docLimits, now = Date.now()) {
  for (const key of [ref, 'p:' + provider]) {
    const v = verified.get(key);
    if (!v) continue;
    const r = v.requests, t = v.tokens;
    if (r && r.remaining === 0 && r.resetAt > now) return { ok: false, until: r.resetAt, reason: `requests per ${r.window || 'window'} used up (reported by provider)`, pressure: 1, basis: 'verified' };
    // Our token count is rough, so a model is blocked only when clearly short; a near miss ranks last.
    if (t && t.remaining !== undefined && t.resetAt > now && t.remaining < tokens / 2) return { ok: false, until: t.resetAt, reason: 'tokens per minute too low for this request (reported by provider)', pressure: 1, basis: 'verified' };
  }
  const v = verified.get(ref) || verified.get('p:' + provider);
  if (v && v.tokens && v.tokens.remaining !== undefined && v.tokens.resetAt > now && v.tokens.remaining < tokens) return { ok: true, pressure: 1, basis: 'verified' };
  if (v && v.requests && v.requests.limit && v.requests.remaining !== undefined && fresh({ ...v.requests, at: v.at }, now)) {
    return { ok: true, pressure: 1 - v.requests.remaining / v.requests.limit, basis: 'verified' };
  }
  const c = counters.get(ref);
  if (docLimits && c) {
    const parts = [];
    if (docLimits.rpm && c.minute === minuteOf(now)) parts.push(c.reqMin / docLimits.rpm);
    if (docLimits.tpm && c.minute === minuteOf(now)) parts.push((c.tokMin + tokens) / docLimits.tpm);
    if (docLimits.rpd && c.day === dayOf(now)) parts.push(c.reqDay / docLimits.rpd);
    if (parts.length) return { ok: true, pressure: Math.min(1, Math.max(...parts)), basis: 'estimated' };
  }
  return { ok: true, pressure: 0, basis: 'unknown' };
}

function snapshot(now = Date.now()) {
  const out = { verified: {}, estimatedThisInstance: {} };
  for (const [k, v] of verified) out.verified[k] = { ...v, ageSec: Math.round((now - v.at) / 1000) };
  for (const [k, c] of counters) out.estimatedThisInstance[k] = { requestsThisMinute: c.minute === minuteOf(now) ? c.reqMin : 0, approxTokensThisMinute: c.minute === minuteOf(now) ? c.tokMin : 0, requestsToday: c.day === dayOf(now) ? c.reqDay : 0 };
  return out;
}

function reset() { verified.clear(); counters.clear(); }

store.register('quota', {
  dump: (k) => verified.get(k),
  load: (k, v) => { const cur = verified.get(k); if (typeof v.at === 'number' && (!cur || v.at > cur.at)) verified.set(k, v); },
});

/** Rough token count for routing decisions (≈3 characters per token for Turkish and English). */
const estimateTokens = (messages) => Math.ceil(messages.reduce((n, m) => n + String(m.content).length, 0) / 3) + 8 * messages.length;

module.exports = { recordRate, noteRequest, check, snapshot, reset, estimateTokens };
