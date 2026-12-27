'use strict';
// Provider and model health: last outcomes, latency, error rate and rest periods (cooldowns).
// Kept in memory and shared between instances through store.js.
const F = require('./failover');
const store = require('./store');

const models = new Map(); // ref → stats
const providers = new Map(); // name → { until, kind, streak, at }
const ALPHA = 0.3; // weight of the newest sample in moving averages

function stats(ref) {
  let s = models.get(ref);
  if (!s) {
    s = { at: 0, okAt: 0, failAt: 0, lastStatus: null, lastKind: null, ok: 0, fail: 0, errRate: 0, latencyMs: null, firstTokenMs: null, until: 0, kind: null, streak: 0 };
    models.set(ref, s);
  }
  return s;
}
function prov(name) {
  let p = providers.get(name);
  if (!p) { p = { at: 0, until: 0, kind: null, streak: 0 }; providers.set(name, p); }
  return p;
}
const ewma = (prev, v) => (prev == null ? v : Math.round(prev * (1 - ALPHA) + v * ALPHA));

function recordSuccess(ref, provider, { latencyMs, firstTokenMs, status = 200 } = {}, now = Date.now()) {
  const s = stats(ref);
  Object.assign(s, { at: now, okAt: now, lastStatus: status, lastKind: null, streak: 0, until: 0, kind: null, errRate: s.errRate * (1 - ALPHA) });
  s.ok++;
  if (latencyMs != null) s.latencyMs = ewma(s.latencyMs, latencyMs);
  if (firstTokenMs != null) s.firstTokenMs = ewma(s.firstTokenMs, firstTokenMs);
  Object.assign(prov(provider), { at: now, until: 0, kind: null, streak: 0 });
}

/** @returns {{scope:string, until:number}} the rest period applied (until 0 = none) */
function recordFailure(ref, provider, err, now = Date.now()) {
  const none = { scope: 'model', until: 0 };
  if (err.kind === 'aborted') return none; // the user's choice, not a fault
  const s = stats(ref);
  Object.assign(s, { at: now, failAt: now, lastStatus: err.status || 0, lastKind: err.kind });
  if (F.blameless(err.kind)) return none;
  s.fail++;
  s.errRate = s.errRate * (1 - ALPHA) + ALPHA;
  const wide = (err.scope || (F.POLICY[err.kind] || F.POLICY.server).scope) === 'provider';
  const target = wide ? prov(provider) : s;
  const c = F.cooldownFor(err, target.streak, now);
  target.streak++;
  target.at = now;
  if (c.until > target.until) { target.until = c.until; target.kind = err.kind; }
  return c;
}

/** Epoch ms until which this model may not be used (0 = available). */
function restingUntil(ref, provider, now = Date.now()) {
  const s = models.get(ref), p = providers.get(provider);
  const u = Math.max(s ? s.until : 0, p ? p.until : 0);
  return u > now ? u : 0;
}

const view = (ref) => { const s = models.get(ref); return s ? { ...s } : null; };

function snapshot(now = Date.now()) {
  const show = (s) => ({ ...s, restingSec: s.until > now ? Math.ceil((s.until - now) / 1000) : 0 });
  return {
    models: Object.fromEntries([...models].map(([k, s]) => [k, show(s)])),
    providers: Object.fromEntries([...providers].map(([k, s]) => [k, show(s)])),
  };
}

function reset() { models.clear(); providers.clear(); store.reset(); }

// Another instance's record replaces ours only when it is newer.
store.register('health', {
  dump: (k) => (k.startsWith('p:') ? providers.get(k.slice(2)) : models.get(k)),
  load: (k, v) => {
    const map = k.startsWith('p:') ? providers : models;
    const id = k.startsWith('p:') ? k.slice(2) : k;
    const cur = map.get(id);
    if (typeof v.at === 'number' && (!cur || v.at > cur.at)) map.set(id, v);
  },
});

module.exports = { recordSuccess, recordFailure, restingUntil, view, snapshot, reset };
